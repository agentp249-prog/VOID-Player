package com.voidplayer.music

import android.net.Uri
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.io.*
import java.util.concurrent.TimeUnit

class DriveIssue(val reason:String):IOException(reason)
const val DRIVE_API="https://www.googleapis.com/drive/v3"
private val jsonMime="application/json; charset=UTF-8".toMediaType()
internal val httpDrive=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .connectTimeout(15,TimeUnit.SECONDS).readTimeout(45,TimeUnit.SECONDS).writeTimeout(60,TimeUnit.SECONDS).build()
fun Throwable.driveMessage()=when(this){
    is DriveIssue->reason
    is FileNotFoundException->"File unavailable. Check music access and refresh."
    is IOException->"Transfer interrupted. Check internet access and available storage."
    else->"Could not complete this operation. Refresh Drive and retry."
}
data class CloudEntry(val fileId:String,val hash:String,val track:Track,val local:Track?,val downloaded:Boolean,val hidden:Boolean){
    val playable get()=local?:track
    val label get()=when{local!=null->"Local + cloud";downloaded->"Downloaded";else->"Cloud only"}
}
class DriveLibrary(val app:Ink){
    val session=MutableStateFlow<DriveSpace?>(null)
    val catalog=MutableStateFlow<List<Track>>(emptyList())
    @Synchronized fun switchTo(owner:String?){
        if(owner==session.value?.owner)return
        val old=session.value
        session.value=null
        old?.disconnect()
        catalog.value=emptyList()
        if(owner!=null){
            val next=DriveSpace(app,owner)
            session.value=next
            next.action{
                load()
                if(connected.value&&sync.value)refresh()
            }
        }
    }
}
internal fun JSONArray.objects()=(0 until length()).map{getJSONObject(it)}
internal fun JSONObject.jsonBody()=toString().toRequestBody(jsonMime)
private val validRemote=Regex("[a-zA-Z0-9_-]+")
fun checkedRemote(id:String)=id.also{require(validRemote.matches(it))}
class DriveSpace(val app:Ink,val owner:String){
    internal val prefs=app.getSharedPreferences("drive-$owner",0)
    val folder=File(app.filesDir,"drive/$owner")
    val connected=MutableStateFlow(prefs.getBoolean("connected",false))
    val sync=MutableStateFlow(prefs.getBoolean("sync",false))
    val backup=MutableStateFlow(prefs.getBoolean("backup",false))
    val wifi=MutableStateFlow(prefs.getBoolean("wifi",true))
    val entries=MutableStateFlow<List<CloudEntry>>(emptyList())
    val message=MutableStateFlow("")
    val storage=MutableStateFlow("")
    val busy=MutableStateFlow(false)
    val tasks=MutableStateFlow<List<Transfer>>(emptyList())
    val lock=Mutex()
    private val actions=Mutex()
    fun checkOwner(requireConnected:Boolean=true){
        if(app.drive.session.value!==this||driveOwner(app)!=owner||(requireConnected&&!connected.value))throw DriveIssue("Sign in and reconnect Drive.")
    }
    fun action(block:suspend DriveSpace.()->Unit){
        app.scope.launch(Dispatchers.IO){
            actions.withLock{
                busy.value=true;message.value=""
                try{checkOwner(false);block()}catch(e:CancellationException){throw e}
                catch(e:Exception){message.value=e.driveMessage()}
                finally{busy.value=false}
            }
        }
    }
    fun connect(){
        checkOwner(false)
        prefs.edit().putBoolean("connected",true).apply()
        connected.value=true
    }
    @Synchronized fun disconnect(){
        connected.value=false;sync.value=false;backup.value=false
        pausePending()
        prefs.edit().putBoolean("connected",false).putBoolean("backup",false).putBoolean("sync",false).apply()
        WorkManager.getInstance(app).cancelAllWorkByTag("drive-$owner")
        entries.value=emptyList()
        if(app.drive.session.value===this)app.drive.catalog.value=emptyList()
        app.service?.player?.let{p->
            for(i in p.mediaItemCount-1 downTo 0)if(p.getMediaItemAt(i).mediaId.isDrive())p.removeMediaItem(i)
        }
    }
    fun setSync(enabled:Boolean){
        sync.value=enabled;prefs.edit().putBoolean("sync",enabled).apply()
        val wm=WorkManager.getInstance(app)
        val key="refresh-$owner"
        if(!enabled&&!backup.value)wm.cancelUniqueWork(key)
        else wm.enqueueUniquePeriodicWork(key,ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DriveWork>(6,TimeUnit.HOURS).setInputData(workDataOf("owner" to owner))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .addTag("drive-$owner").build())
    }
    suspend fun setBackup(enabled:Boolean){
        val known=if(enabled)app.dao.snapshot().mapTo(hashSetOf()){it.id} else emptySet<String>()
        synchronized(this){
            checkOwner()
            prefs.edit().putBoolean("backup",enabled).putStringSet("known",known).apply()
            backup.value=enabled
            setSync(sync.value)
        }
    }
    suspend fun backupNew(){
        val known=prefs.getStringSet("known",emptySet()).orEmpty()
        val new=app.dao.snapshot().filter{it.id !in known&&it.size>0&&!it.id.isDrive()}
        synchronized(this){
            checkOwner()
            if(!backup.value||new.isEmpty())return
            queue(new)
            prefs.edit().putStringSet("known",known+new.map{it.id}).apply()
        }
    }
    fun offline(hash:String):File{
        require(validCloudId(driveUri(owner,hash),owner))
        return File(folder,hash)
    }
    suspend fun send(req:Request,initial:String?=null,allow308:Boolean=false):Response{
        require(req.url.isHttps&&req.url.host=="www.googleapis.com"&&req.url.port==443)
        var token=initial?:freshToken()
        repeat(2){n->
            checkOwner(initial==null)
            val response=httpDrive.newCall(req.newBuilder().header("Authorization","Bearer $token").build()).execute()
            if(response.isSuccessful||allow308&&response.code==308){
                try{checkOwner(initial==null)}catch(e:Exception){response.close();throw e}
                return response
            }
            val code=response.code
            val reason=response.use{it.body?.string().orEmpty()}
            when{
                code==401&&n==0&&initial==null->{expire(token);token=freshToken()}
                code==401->throw DriveIssue("Reconnect Drive to renew access.")
                code==429||code>=500||reason.contains("RateLimit")||reason.contains("rateLimit")->throw IOException("Retry later")
                reason.contains("storageQuotaExceeded")||code==507->throw DriveIssue("Drive is full. Free space before retrying.")
                code==403->throw DriveIssue(driveDenial(reason))
                code==404||code==410->throw DriveIssue("Drive item or upload session expired.")
                else->throw DriveIssue("Drive request failed ($code).")
            }
        }
        throw DriveIssue("Reconnect Drive.")
    }
    suspend fun json(req:Request,token:String?=null)=send(req,token).use{JSONObject(it.body!!.string())}
    suspend fun about(token:String?=null):JSONObject{
        val obj=json(Request.Builder().url("$DRIVE_API/about?fields=storageQuota,user(emailAddress)").build(),token)
        val q=obj.optJSONObject("storageQuota")
        val limit=q?.optLong("limit")?:0L
        storage.value=if(limit>0)"Available on Drive · "+android.text.format.Formatter.formatFileSize(app,(limit-q!!.optLong("usage")).coerceAtLeast(0)) else "Storage limit not reported"
        return obj
    }
    private suspend fun listFiles():List<JSONObject>{
        val rows=mutableListOf<JSONObject>()
        var page=""
        do{
            val url="$DRIVE_API/files".toHttpUrl().newBuilder()
                .addQueryParameter("q","trashed=false and 'me' in owners and appProperties has { key='voidOwner' and value='$owner' }")
                .addQueryParameter("spaces","drive").addQueryParameter("pageSize","500")
                .addQueryParameter("fields","nextPageToken,files(id,name,description,size,sha256Checksum,appProperties,modifiedTime,shared)")
            if(page.isNotEmpty())url.addQueryParameter("pageToken",page)
            val obj=json(Request.Builder().url(url.build()).build())
            rows+=obj.getJSONArray("files").objects().filter{!it.optBoolean("shared")&&it.optJSONObject("appProperties")?.optString("voidOwner")==owner}
            page=obj.optString("nextPageToken")
        }while(page.isNotEmpty())
        return rows
    }
    fun properties(kind:String)=JSONObject().put("voidOwner",owner).put("kind",kind)
    suspend fun ensureFolder():String{
        val existing=listFiles().firstOrNull{it.getJSONObject("appProperties").optString("kind")=="folder"}
        if(existing!=null)return checkedRemote(existing.getString("id"))
        val meta=JSONObject().put("name","VOID Music").put("mimeType","application/vnd.google-apps.folder").put("appProperties",properties("folder"))
        return checkedRemote(json(Request.Builder().url("$DRIVE_API/files").post(meta.jsonBody()).build()).getString("id"))
    }
    suspend fun load(){
        updateTasks()
        if(connected.value)publish(JSONArray(prefs.getString("files","[]")).objects(),false)
    }
    suspend fun refresh()=lock.withLock{
        checkOwner()
        val rows=listFiles()
        checkOwner()
        prefs.edit().putString("files",JSONArray(rows).toString()).apply()
        publish(rows,true)
        about()
    }
    suspend fun localHash(t:Track,verify:Boolean=false):String{
        require(!t.id.isDrive())
        val key="local."+digest((t.id+"|"+t.modified+"|"+t.size).toByteArray())
        if(!verify&&t.modified>0)prefs.getString(key,null)?.let{return it}
        val ctx=currentCoroutineContext()
        val hash=app.contentResolver.openInputStream(Uri.parse(t.id))?.use{originalHash(it){ctx.ensureActive();checkOwner()}}?:throw FileNotFoundException()
        prefs.edit().putString(key,hash).apply()
        return hash
    }
    suspend fun publish(rows:List<JSONObject>,match:Boolean){
        val audio=rows.filter{it.getJSONObject("appProperties").optString("kind")=="audio"}
        val sizes=audio.map{it.optLong("size")}.toSet()
        val local=mutableMapOf<String,Track>()
        if(audio.isNotEmpty())for(t in app.dao.snapshot()){
            if(t.size !in sizes)continue
            val hash=if(match)try{localHash(t)}catch(_:IOException){continue}
                else prefs.getString("local."+digest((t.id+"|"+t.modified+"|"+t.size).toByteArray()),null)?:continue
            local[hash]=t
        }
        val items=audio.mapNotNull{item->
            val props=item.getJSONObject("appProperties")
            val hash=props.optString("hash")
            val id=driveUri(owner,hash)
            if(!validCloudId(id,owner)||item.optString("sha256Checksum",hash)!=hash)return@mapNotNull null
            val meta=runCatching{JSONObject(item.getString("description"))}.getOrNull()?:return@mapNotNull null
            val downloaded=offline(hash).let{it.isFile&&it.length()==item.optLong("size")}
            val file=checkedRemote(item.getString("id"))
            val t=Track(id,meta.optString("title"),meta.optString("artist"),meta.optString("album"),
                duration=meta.optLong("duration"),size=item.optLong("size"),file=item.optString("name"),
                kind=if(downloaded)"Downloaded" else "Cloud only")
            CloudEntry(file,hash,t,local[hash],downloaded,props.optString("hidden")=="1")
        }.distinctBy{it.hash}
        synchronized(app.drive){
        checkOwner()
        entries.value=items
        app.drive.catalog.value=items.filterNot{it.hidden}.map{it.local?.copy(kind="Local + cloud")?:it.track}
        }
    }
    suspend fun changeRemote(entry:CloudEntry,delete:Boolean){
        val url="$DRIVE_API/files/"+checkedRemote(entry.fileId)
        val req=Request.Builder().url(url)
        if(delete)req.delete() else req.patch(JSONObject().put("appProperties",properties("audio").put("hash",entry.hash).put("hidden",if(entry.hidden)"0" else "1")).jsonBody())
        send(req.build()).close()
        refresh()
    }
    suspend fun deleteManaged(){
        val assets=listFiles()
        for(row in assets){
            if(row.getJSONObject("appProperties").optString("kind") in listOf("audio","snapshot")){
                send(Request.Builder().url("$DRIVE_API/files/"+checkedRemote(row.getString("id"))).delete().build()).close()
            }
        }
        refresh()
    }
    suspend fun media(id:String,position:Long=0,length:Long=-1):Response{
        val req=Request.Builder().url("$DRIVE_API/files/"+checkedRemote(id)+"?alt=media")
        if(position>0||length>=0)req.header("Range",rangeHeader(position,length))
        val r=send(req.build())
        if(position>0&&(r.code!=206||r.header("Content-Range")?.startsWith("bytes $position-")!=true)){
            r.close();throw DriveIssue("Drive did not return the requested range.")
        }
        return r
    }
}

