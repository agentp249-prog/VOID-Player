package com.voidplayer.music

import android.app.Application
import android.content.*
import android.database.ContentObserver
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import android.provider.DocumentsContract as Docs
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

val Context.storage by preferencesDataStore("ink")
val permission get()=if(Build.VERSION.SDK_INT>=33)"android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_EXTERNAL_STORAGE"
class Ink:Application(){
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    val db by lazy{Room.databaseBuilder(this,Vault::class.java,"vault.db").addMigrations(upgradeLyrics).build()}
    val dao get()=db.catalog()
    val prefs by lazy{storage.data.map{v->v.asMap().mapKeys{it.key.name}.mapValues{it.value.toString()}}.stateIn(scope,SharingStarted.Eagerly,emptyMap())}
    val status=MutableStateFlow("")
    val ready=MutableStateFlow(false)
    val dsp=Engine()
    val drive by lazy{DriveLibrary(this)}
    val lyrics by lazy { LyricEngine(this) }
    var service:Sound?=null
    var pending:Job?=null
    var playbackSelection:Job?=null
    fun change(vararg pairs:Pair<String,String>){scope.launch{storage.edit{v->pairs.forEach{(key,value)->
                    val k=stringPreferencesKey(key);if(value=="")v.remove(k) else v[k]=value
                }}}}
    fun set(key:String,value:String)=change(key to value)
    fun toggle(key:String)=set(key,if(prefs.value.on(key))"" else "1")
    fun allowed()=checkSelfPermission(permission)==android.content.pm.PackageManager.PERMISSION_GRANTED
    override fun onCreate(){
        super.onCreate()
        startDriveIdentity(this)
        scope.launch{
            val initial=storage.data.first().asMap().mapKeys{it.key.name}.mapValues{it.value.toString()}
            prefs.first{it==initial || it.isNotEmpty()}
            ready.value=true
            scan(full=initial("trees").isNotEmpty())
            if(initial.keys.any{it.startsWith("lyricscontent:")})launch(Dispatchers.IO){
                val ids=initial.keys.filter{it.startsWith("lyricscontent:")}.map{it.removePrefix("lyrics")}
                for(chunk in ids.chunked(750))for(track in dao.lookup(chunk))runCatching{lyrics.migrate(track)}
            }
            prefs.collect{dsp.update(it)}}
        runCatching{contentResolver.registerContentObserver(Media.EXTERNAL_CONTENT_URI,true,object:ContentObserver(Handler(mainLooper)){
                override fun onChange(selfChange:Boolean){scan(900,false)}
            })}
    }
    private var accessAtScan=false
    private var lastCheck=0L
    private val markers by lazy{getSharedPreferences("volume-generation",MODE_PRIVATE)}
    fun resumeScan(){
        if(pending?.isActive==true)return
        if(allowed()!=accessAtScan || SystemClock.elapsedRealtime()-lastCheck>60000)scan(300,false)
    }
    private suspend fun incremental():Boolean {
        if(Build.VERSION.SDK_INT<30||!allowed())return false
        val volumes=MediaStore.getExternalVolumeNames(this).sorted()
        if(markers.getString("volumes","")!=volumes.joinToString())return false
        val revisions=volumes.associateWith{MediaStore.getGeneration(this,it)}
        if(volumes.any{markers.getString(it,null)!=MediaStore.getVersion(this,it)})return false
        val changed=volumes.filter{markers.getLong("g"+it,-1L)!=revisions[it]}
        if(changed.isEmpty()){status.value="Library up to date";return true}
        val keys=dao.keys()
        for(volume in changed){
            val uri=Media.getContentUri(volume)
            val old=markers.getLong("g"+volume,-1L)
            if(old<0||old>revisions.getValue(volume))return false
            val missing=keys.filterTo(hashSetOf()){it.startsWith("$uri/")}
            contentResolver.query(uri,arrayOf("_id"),null,null,null)?.use{c->
                while(c.moveToNext())missing.remove(ContentUris.withAppendedId(uri,c.getLong(0)).toString())
            }?:return false
            val updates=mutableListOf<Track>()
            contentResolver.query(uri,null,"generation_modified > ?",arrayOf(old.toString()),null)?.use{c->
                while(c.moveToNext()){
                    currentCoroutineContext().ensureActive()
                    val item=enrich(c.toTrack(uri))
                    if(item.duration>0)updates+=item else missing+=item.id
                }
            }?:return false
            db.withTransaction {
                missing.chunked(750).forEach{dao.removeKeys(it)}
                if(updates.isNotEmpty())dao.put(updates)
            }
            markers.edit().putLong("g"+volume,revisions.getValue(volume)).apply()
        }
        status.value="Library updated"
        return true
    }
    fun scan(wait:Long=0,full:Boolean=true){
        pending?.cancel()
        pending=scope.launch(Dispatchers.IO){
            delay(wait)
            status.value="Reading local audio…"
            try{
                accessAtScan=allowed()
                lastCheck=SystemClock.elapsedRealtime()
                if(!full&&runCatching{incremental()}.getOrDefault(false))return@launch
                val volumes=if(accessAtScan)MediaStore.getExternalVolumeNames(this@Ink).sorted() else emptyList()
                val generations=if(Build.VERSION.SDK_INT>=30)volumes.associateWith{MediaStore.getGeneration(this@Ink,it)} else emptyMap()
                val p=storage.data.first().asMap().mapKeys{it.key.name}.mapValues{it.value.toString()}
                val old=dao.snapshot().associateBy{it.id}
                val found=linkedMapOf<String,Track>()
                var failed=0
                fun accept(t:Track){
                    val cached=old[t.id]
                    val item=if(cached!=null&&cached.size==t.size&&cached.modified==t.modified&&t.modified>0&&(cached.art.isEmpty()||java.io.File(cached.art).exists()))cached.copy(folder=t.folder,file=t.file) else enrich(t)
                    if(item.duration>0)found[t.id]=item
                    if(found.size%25==0)status.value="Indexed ${found.size} tracks…"
                }
                if(allowed()){
                    for(volume in volumes){
                        val uri=Media.getContentUri(volume)
                        contentResolver.query(uri,null,null,null,null)?.use{c->
                            while(c.moveToNext()){
                                ensureActive()
                                accept(c.toTrack(uri))
                            }
                        }
                    }
                }
                val media=found.values.groupBy{it.file to it.size}
                val seen=mutableSetOf<String>()
                suspend fun tree(root:Uri,parent:String,path:String){
                    if(!seen.add(root.toString()+parent)||path.length>2000)return
                    contentResolver.query(Docs.buildChildDocumentsUriUsingTree(root,parent),arrayOf("document_id","_display_name","mime_type","_size","last_modified"),null,null,null)?.use{c->
                        while(c.moveToNext()){
                            currentCoroutineContext().ensureActive()
                            val doc=c.getString(0);val name=c.getString(1)?:"";val type=c.getString(2)?:""
                            if(type==Docs.Document.MIME_TYPE_DIR)tree(root,doc,path+name+"/")
                            else if(type.startsWith("audio/")||name.substringAfterLast('.').lowercase() in listOf("flac","aac","m4a","mp3","ogg","opus","wav","alac")){
                                val id=Docs.buildDocumentUriUsingTree(root,doc).toString()
                                if(media[name to c.getLong(3)].orEmpty().none{it.folder.endsWith(path)}){
                                    accept(Track(id,name.substringBeforeLast('.'),size=c.getLong(3),modified=c.getLong(4),added=old[id]?.added?:System.currentTimeMillis(),folder=path,file=name))}
                            }
                        }
                    }
                }
                p.ids("trees").forEach{u->try{val root=Uri.parse(u);val doc=Docs.getTreeDocumentId(root);tree(root,doc,doc.substringAfter(':').substringAfterLast('/')+"/")}catch(e:Exception){ensureActive();failed++}}
                ensureActive()
                db.withTransaction{
                    dao.put(found.values.filter{it!=old[it.id]})
                    dao.remove(old.values.filter{it.id !in found})
                }
                val edit=markers.edit().clear().putString("volumes",volumes.joinToString())
                if(Build.VERSION.SDK_INT>=30)for((volume,generation) in generations){
                    edit.putLong("g"+volume,generation).putString(volume,MediaStore.getVersion(this@Ink,volume))
                }
                edit.apply()
                status.value="${found.size} tracks indexed"+if(failed>0)" · $failed folders inaccessible" else ""
            }catch(e:Exception){ensureActive();status.value="Scan failed · ${e.message}"}
        }
    }
    private fun android.database.Cursor.toTrack(uri:Uri):Track{
        val c=this
        fun str(k:String)=c.getColumnIndex(k).takeIf{it>=0}?.let{c.getString(it)}.orEmpty().takeUnless{it=="<unknown>"}.orEmpty()
        fun long(k:String)=str(k).toLongOrNull()?:0L
        val name=str("_display_name")
        val folder=str("relative_path")
        val kind=when{long("is_ringtone")==1L->"Ringtones";long("is_notification")==1L->"Notifications"
            long("is_recording")==1L||folder.contains("recordings",true)->"Recordings";else->""}
        return Track(ContentUris.withAppendedId(uri,long("_id")).toString(),str("title").ifBlank{name.substringBeforeLast('.')},str("artist"),str("album"),str("album_artist"),str("genre"),long("year").toInt(),long("track").toInt()%1000,long("disc_number").toInt(),long("duration"),long("_size"),long("date_added")*1000,long("date_modified")*1000,folder,name,long("bitrate").toInt(),kind=kind)
    }
    private fun enrich(t:Track):Track{
        val u=Uri.parse(t.id)
        val m=MediaMetadataRetriever()
        var hz=0;var bits=0;var channels=0
        return try{
            m.setDataSource(this,u)
            fun meta(k:Int)=m.extractMetadata(k).orEmpty()
            fun int(k:Int)=meta(k).substringBefore('/').toIntOrNull()?:0
            val ex=MediaExtractor()
            try{ex.setDataSource(this,u,null)
                for(i in 0 until ex.trackCount){
                    val f=ex.getTrackFormat(i)
                    if(f.getString("mime")?.startsWith("audio/")==true){
                        hz=f.getInteger("sample-rate",0);bits=f.getInteger("bits-per-sample",0);channels=f.getInteger("channel-count",0);break
                    }
                }}catch(_:Exception){}finally{ex.release()}
            val art=runCatching{m.embeddedPicture?.let{bytes->
                    val file=java.io.File(cacheDir,"cover-"+java.util.UUID.nameUUIDFromBytes(t.id.toByteArray())+"-"+t.modified)
                    file.writeBytes(bytes);file.absolutePath
                }}.getOrNull().orEmpty()
            t.copy(title=meta(7).ifBlank{t.title},artist=meta(2).ifBlank{t.artist},album=meta(1).ifBlank{t.album},
            albumArtist=meta(13).ifBlank{t.albumArtist},genre=meta(6).ifBlank{t.genre},year=int(8).takeIf{it>0}?:t.year,
            number=int(0).takeIf{it>0}?:t.number,disc=int(14).takeIf{it>0}?:t.disc,duration=meta(9).toLongOrNull()?:t.duration,
            bitrate=int(20).takeIf{it>0}?:t.bitrate,hz=maxOf(hz,int(38)),bits=maxOf(bits,int(39)),channels=channels,art=art)
        }catch(_:Exception){t}finally{runCatching{m.release()}}
    }
}
fun visible(t:Track,p:Prefs)=t.duration>=p.num("min")*1000L && (t.kind.isBlank()||!p.on("hide"+t.kind)) && p.ids("exclude").none{t.folder.contains(it,true)}

