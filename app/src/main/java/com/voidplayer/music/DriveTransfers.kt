package com.voidplayer.music

import android.content.Context
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.work.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.io.*
import java.security.KeyStore
import java.util.UUID
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

data class Transfer(val key:String,val id:String,val title:String,val size:Long,val down:Boolean,
    val state:String="Queued",val bytes:Long=0,val issue:String=""){
    fun encode()=JSONArray(listOf(key,id,title,size,down,state,bytes,issue)).toString()
    fun pending()=state in listOf("Queued","Transferring","Waiting")
}
private fun decodeTransfer(raw:String)=JSONArray(raw).let{
    Transfer(it.getString(0),it.getString(1),it.getString(2),it.getLong(3),it.getBoolean(4),it.getString(5),it.getLong(6),it.getString(7))
}
fun DriveSpace.updateTasks(){
    tasks.value=prefs.all.filterKeys{it.startsWith("task.")}.values.mapNotNull{v->runCatching{decodeTransfer(v.toString())}.getOrNull()}.sortedBy{it.title}
}
private fun DriveSpace.job(key:String)=prefs.getString("task.$key",null)?.let(::decodeTransfer)
private fun DriveSpace.write(t:Transfer){
    prefs.edit().putString("task."+t.key,t.encode()).apply()
    tasks.value=(tasks.value.filterNot{it.key==t.key}+t).sortedBy{it.title}
}
fun DriveSpace.pausePending(){
    val edit=prefs.edit()
    tasks.value=tasks.value.map{t->
        if(t.pending())t.copy(state="Paused").also{edit.putString("task."+it.key,it.encode())} else t
    }
    edit.apply()
}
fun DriveSpace.queue(list:List<Track>,down:Boolean=false){
    if(!connected.value||app.drive.session.value!==this)return
    val existing=tasks.value.filter{it.pending()||it.state=="Paused"}.mapTo(hashSetOf()){it.id}
    val added=list.distinctBy{it.id}.filterNot{it.id in existing}.map{t->
        Transfer(UUID.randomUUID().toString(),t.id,t.title,t.size,down)
    }
    if(added.isEmpty())return
    val edit=prefs.edit()
    added.forEach{edit.putString("task."+it.key,it.encode())}
    edit.apply()
    tasks.value=(tasks.value+added).sortedBy{it.title}
    WorkManager.getInstance(app).enqueue(added.map{request(it)})
}
fun DriveSpace.enqueue(t:Transfer){
    checkOwner()
    write(t.copy(state="Queued",issue=""))
    WorkManager.getInstance(app).cancelAllWorkByTag(t.key)
    WorkManager.getInstance(app).enqueue(request(t))
}
private fun DriveSpace.request(t:Transfer):OneTimeWorkRequest{
    val network=if(!t.down&&wifi.value)NetworkType.UNMETERED else NetworkType.CONNECTED
    val work=OneTimeWorkRequestBuilder<DriveWork>().setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
        .setInputData(workDataOf("owner" to owner,"task" to t.key))
        .addTag("drive-$owner").addTag(t.key).build()
    return work
}
fun DriveSpace.stop(t:Transfer,cancel:Boolean){
    write(t.copy(state=if(cancel)"Canceled" else "Paused"))
    WorkManager.getInstance(app).cancelAllWorkByTag(t.key)
    if(cancel){
        prefs.edit().remove("session."+t.key).apply()
        File(folder,t.key+".part").delete()
    }
}
private object ResumeKey{
    @Synchronized private fun key():SecretKey{
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        val alias="void.drive.resume.v1"
        return store.getKey(alias,null) as? SecretKey?:KeyGenerator.getInstance("AES","AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun seal(value:String,context:String):String{
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,key());c.updateAAD(context.toByteArray())
        return Base64.encodeToString(c.iv+c.doFinal(value.toByteArray()),Base64.NO_WRAP)
    }
    fun open(value:String,context:String):String{
        val b=Base64.decode(value,Base64.NO_WRAP)
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,b,0,12));c.updateAAD(context.toByteArray())
        return String(c.doFinal(b,12,b.size-12),Charsets.UTF_8)
    }
}

private val transferGate=kotlinx.coroutines.sync.Semaphore(1)
class DriveWork(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork():Result=withContext(Dispatchers.IO){
        val app=applicationContext as Ink
        val space=app.drive.session.value?:return@withContext Result.failure()
        if(space.owner!=inputData.getString("owner")||!space.connected.value)return@withContext Result.failure()
        val key=inputData.getString("task")
        if(key==null){
            try{if(space.backup.value)space.backupNew();if(space.sync.value)space.refresh()}catch(_:IOException){return@withContext Result.retry()}
            return@withContext Result.success()
        }
        transferGate.acquire()
        try{space.transfer(key,runAttemptCount)}finally{transferGate.release()}
    }
}

private suspend fun DriveSpace.transfer(key:String,attempt:Int):ListenableWorker.Result{
    val t=job(key)?:return ListenableWorker.Result.failure()
    val ctx=currentCoroutineContext()
    fun validate(){
        ctx.ensureActive()
        checkOwner()
        if(job(key)?.pending()!=true)throw CancellationException()
        if(!t.down&&wifi.value){
            val cm=app.getSystemService(ConnectivityManager::class.java)
            if(cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)!=true)
                throw IOException("Wi-Fi required")
        }
    }
    fun progress(done:Long){validate();write(t.copy(state="Transferring",bytes=done))}
    try{
        validate()
        refresh()
        if(t.down){
            val entry=entries.value.firstOrNull{it.track.id==t.id}?:throw DriveIssue("No longer available.")
            folder.mkdirs()
            val temp=File(folder,key+".part")
            val target=offline(entry.hash)
            if(folder.usableSpace<t.size-temp.length())throw DriveIssue("Not enough device space.")
            if(temp.length()>t.size)temp.delete()
            var done=temp.length()
            if(done<t.size)media(entry.fileId,done).use{r->
                val input=r.body!!.byteStream()
                FileOutputStream(temp,true).use{output->
                    val buffer=ByteArray(128*1024)
                    var last=0L
                    while(true){
                        ctx.ensureActive()
                        val n=input.read(buffer)
                        if(n<0)break
                        output.write(buffer,0,n);done+=n
                        if(done-last>=524288){progress(done);last=done}
                    }
                    output.fd.sync()
                }
            }
            if(temp.length()!=t.size||temp.inputStream().use{originalHash(it){ctx.ensureActive()}}!=entry.hash){
                temp.delete();throw DriveIssue("Incomplete or changed file. Retry download.")
            }
            validate()
            if(!temp.renameTo(target))throw DriveIssue("Could not save download.")
            load()
        }else{
            val track=app.dao.lookup(listOf(t.id)).firstOrNull()?:throw FileNotFoundException()
            if(track.size<=0||track.size!=t.size)throw DriveIssue("Local file changed. Select it again.")
            val hash=localHash(track,true)
            if(entries.value.none{it.hash==hash})upload(track,hash,key,::progress)
            refresh()
        }
        validate();write(t.copy(state="Complete",bytes=t.size))
        prefs.edit().remove("session.$key").apply()
        return ListenableWorker.Result.success()
    }catch(e:CancellationException){throw e}
    catch(e:Exception){
        if(job(key)?.pending()!=true)return ListenableWorker.Result.failure()
        val retry=e is IOException&&e !is DriveIssue&&e !is FileNotFoundException&&attempt<5
        write((job(key)?:t).copy(state=if(retry)"Waiting" else "Failed",issue=e.driveMessage()))
        return if(retry)ListenableWorker.Result.retry() else ListenableWorker.Result.failure()
    }
}
private suspend fun DriveSpace.upload(track:Track,hash:String,key:String,progress:(Long)->Unit){
    val sessionKey="session.$key"
    val binding=owner+key+hash
    val size=track.size
    val empty=byteArrayOf().toRequestBody()
    var session=prefs.getString(sessionKey,null)?.let{runCatching{ResumeKey.open(it,binding)}.getOrNull()}
    var done=0L
    if(session!=null){
        try{
            send(Request.Builder().url(session).put(empty).header("Content-Range","bytes */$size").build(),allow308=true).use{
                if(it.isSuccessful)return
                done=committedBytes(it.header("Range"),size)
            }
        }catch(e:DriveIssue){if(!e.reason.contains("expired"))throw e;session=null}
    }
    if(session==null){
        val parent=ensureFolder()
        val metadata=JSONObject().put("title",track.title).put("artist",track.artist).put("album",track.album).put("duration",track.duration)
        val file=JSONObject().put("name",track.file.substringAfterLast('/').ifBlank{track.title})
            .put("description",metadata.toString()).put("parents",JSONArray(listOf(parent)))
            .put("appProperties",properties("audio").put("hash",hash))
        val type=app.contentResolver.getType(Uri.parse(track.id))?.takeIf{it.startsWith("audio/")}?:"application/octet-stream"
        val req=Request.Builder().url("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,sha256Checksum")
            .post(file.jsonBody()).header("X-Upload-Content-Length",size.toString()).header("X-Upload-Content-Type",type).build()
        session=send(req).use{it.header("Location")?:throw DriveIssue("No Drive upload session.")}
        prefs.edit().putString(sessionKey,ResumeKey.seal(session,binding)).commit()
    }
    progress(done)
    val stream=app.contentResolver.openInputStream(Uri.parse(track.id))?:throw FileNotFoundException()
    stream.use{input->
        var skip=done
        while(skip>0){
            val skipped=input.skip(skip)
            if(skipped==0L){if(input.read()<0)throw EOFException();skip--}else skip-=skipped
        }
        val buffer=ByteArray(1024*1024)
        while(done<size){
            currentCoroutineContext().ensureActive()
            val amount=minOf(buffer.size.toLong(),size-done).toInt()
            DataInputStream(input).readFully(buffer,0,amount)
            val req=Request.Builder().url(session).put(buffer.toRequestBody(null,0,amount))
                .header("Content-Range","bytes $done-${done+amount-1}/$size").build()
            send(req,allow308=true).use{
                if(it.isSuccessful){
                    val sha=JSONObject(it.body!!.string()).optString("sha256Checksum")
                    if(sha.isNotBlank()&&sha!=hash)throw DriveIssue("File changed during transfer. Check Drive.")
                    progress(size);return
                }
                val next=committedBytes(it.header("Range"),size)
                if(next!=done+amount)throw IOException("Resume at acknowledged range")
                done=next;progress(done)
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class DriveSource(private val app:Ink):androidx.media3.datasource.BaseDataSource(true){
    private var stream:InputStream?=null
    private var response:Response?=null
    private var current:Uri?=null
    private var space:DriveSpace?=null
    private var remaining=0L
    override fun getUri()=current
    override fun open(dataSpec:androidx.media3.datasource.DataSpec):Long{
        transferInitializing(dataSpec)
        try{
            val vault=app.drive.session.value?:throw IOException()
            vault.checkOwner()
            val id=dataSpec.uri.toString()
            if(!validCloudId(id,vault.owner))throw IOException()
            val row=vault.entries.value.firstOrNull{it.track.id==id&&!it.hidden}?:throw IOException()
            val file=vault.offline(row.hash)
            val pos=dataSpec.position
            remaining=(row.track.size-pos).coerceAtLeast(0)
            if(dataSpec.length>=0)remaining=minOf(remaining,dataSpec.length)
            stream=when{
                remaining==0L->ByteArrayInputStream(byteArrayOf())
                file.isFile->FileInputStream(file).apply{channel.position(pos)}
                else->{
                    val r=runBlocking{vault.media(row.fileId,pos,dataSpec.length)}
                    response=r;r.body!!.byteStream()
                }
            }
            current=dataSpec.uri;space=vault
            transferStarted(dataSpec)
            return remaining
        }catch(_:Exception){close();throw IOException("Check Drive connection or offline file.")}
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int{
        if(length==0)return 0
        if(remaining==0L)return -1
        if(space!==app.drive.session.value||space?.connected?.value!=true)throw IOException("Account changed")
        val n=stream!!.read(buffer,offset,minOf(length.toLong(),remaining).toInt())
        if(n<0)throw EOFException()
        remaining-=n;bytesTransferred(n)
        return n
    }
    override fun close(){
        runCatching{stream?.close()};response?.close()
        stream=null;response=null;space=null
        if(current!=null){current=null;transferEnded()}
    }
}

