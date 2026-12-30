package com.voidplayer.music

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import java.util.concurrent.TimeUnit

data class ScrollState(val id:String="",val book:Manuscript?=null,val status:String="",val versions:List<Sheet> = emptyList())
class LyricEngine(val app:Ink){
    val store=Archive(app)
    val api=Provider(app)
    val state=MutableStateFlow(ScrollState())
    val activeSync=MutableStateFlow("")
    private var job:Job?=null
    private var generation=0L
    private var playingId=""
    private val locks=List(64){Mutex()}
    private val misses by lazy{app.getSharedPreferences("lyric-misses",0)}
    private fun lock(id:String)=locks[id.hashCode().mod(locks.size)]
    private fun missKey(id:String)=digest(id.toByteArray())
    fun switch(id:String,auto:Boolean=true,force:Boolean=false,variant:String=""){
        generation++
        val stamp=generation
        playingId=id
        job?.cancel()
        state.value=ScrollState(id,status=if(id.isEmpty())"" else "Opening lyrics…")
        if(id.isEmpty())return
        job=app.scope.launch{
            val value=withContext(Dispatchers.IO){
                try{
                    val t=(if(id.isDrive())app.drive.catalog.value.firstOrNull{it.id==id} else app.dao.lookup(listOf(id)).firstOrNull())?:return@withContext ScrollState(id,status="Track unavailable")
                    resolve(t,auto&&app.prefs.value.on("automatic")||force,force,variant){label->
                        app.scope.launch { if(stamp==generation&&id==playingId&&state.value.book==null)state.value=ScrollState(id,status=label) }
                    }
                }catch(e:CancellationException){throw e}
                catch(e:Exception){ScrollState(id,status=e.message?:"Could not open lyrics")}
            }
            if(isActive&&stamp==generation&&id==playingId)state.value=value
        }
    }
    fun forget(ids:Set<String>){
        if(playingId in ids){
            generation++
            job?.cancel()
            state.value=ScrollState(playingId,status="Saved lyrics removed")
        }
    }
    fun reload(id:String,slot:String=""){
        if(playingId==id)switch(id,auto=false,variant=slot)
    }
    fun preferencesChanged(){if(playingId.isNotEmpty())switch(playingId)}
    suspend fun migrate(t:Track){
        val p=app.prefs.value
        val text=p("lyrics"+t.id)
        if(text.isNotBlank()){
            if(store.dao.forSong(t.id).none{it.slot=="imported"})store.save(t,listOf(Draft("imported",text,"V2 import",permission="User authorized")),p.num("offset"+t.id).toLong())
            app.set("lyrics"+t.id,"")
        }
    }
    private fun select(t:Track,rows:List<Sheet>,variant:String):ScrollState{
        val p=app.prefs.value
        val order=listOf(variant,"edited")+rows.filter{it.source=="LRCLIB · selected"}.sortedByDescending{(it.slot=="plain")==p.on("preferPlain")}.map{it.slot}+listOf("imported")+(if(p.on("preferPlain"))listOf("plain","synced")else listOf("synced","plain"))+listOf("translation","romanized")
        val book=rows.filter{it.slot==variant||it.slot !in listOf("translation","romanized")}.sortedBy{order.indexOf(it.slot)}.firstNotNullOfOrNull{store.read(it)}
        return ScrollState(t.id,book,if(book==null)"No saved lyrics" else "",rows)
    }
    private suspend fun local(t:Track,variant:String):ScrollState{
        migrate(t)
        val rows=store.associated(t)
        val result=select(t,rows,variant)
        if(result.book!=null)return result
        val embedded=runCatching{app.contentResolver.openInputStream(Uri.parse(t.id))?.use(::embeddedLyrics)?:if(t.format in listOf("FLAC","OGG","OPUS","M4A","MP4"))app.contentResolver.openInputStream(Uri.parse(t.id))?.use(::additionalTags) else null}.getOrNull()
        val side=store.companion(t)
        val raw=listOfNotNull(side,embedded).filter{it.isNotBlank()}.sortedByDescending{parseLyrics(it).firstOrNull()?.ms?.let{n->n>=0}==true}.firstOrNull()
            ?:return result
        val slot=if(parseLyrics(raw).firstOrNull()?.ms?.let{it>=0}==true)"synced" else "plain"
        val sheets=store.save(t,listOf(Draft(slot,raw,if(raw==side)"LRC sidecar" else "Embedded")),defaultOffset(t))
        return select(t,sheets,variant)
    }
    private fun defaultOffset(t:Track)=app.prefs.value.num("offset"+t.id,app.prefs.value.num("lyricDefault")).toLong()
    private suspend fun commit(t:Track,h:Hit,manual:Boolean):ScrollState{
        val k=missKey(t.id)
        if(h.instrumental){
            misses.edit().putString(k,"Instrumental").putLong("expiry$k",System.currentTimeMillis()+7*86400000L).apply()
            return ScrollState(t.id,status="Instrumental")
        }
        val label=if(manual)"LRCLIB · selected" else "LRCLIB"
        val drafts=buildList{
            if(h.synced.isNotBlank()&&parseLyrics(h.synced).any{it.ms>=0&&it.words.isNotBlank()})add(Draft("synced",h.synced,label,h.id,h.score,"Authorized personal storage"))
            if(h.plain.isNotBlank())add(Draft("plain",h.plain,label,h.id,h.score,"Authorized personal storage"))
        }
        if(drafts.isEmpty())return ScrollState(t.id,status="No usable lyrics")
        val p=app.prefs.value
        require(!p.on("offlineLyrics")){"Offline only"}
        if(!p.on("retainLyrics")){
            val d=drafts.firstOrNull{p.on("preferPlain")&&it.slot=="plain"}?:drafts.first()
            val row=Sheet(t.id,d.slot,"",t.title,t.artist,t.album,t.duration,h.id,"",if(d.slot=="synced")"lrc" else "txt",d.saved,defaultOffset(t),h.score,false,label,"Session only","",0)
            return ScrollState(t.id,Manuscript(row,d.body,parseLyrics(d.body)),"Session only")
        }
        val prior=store.associated(t)
        val saved=store.save(t,drafts,prior.firstOrNull()?.offset?:defaultOffset(t))
        // Never let a stale counterpart of an earlier provider choice win over the new selection.
        store.delete(prior.filter{old->old.providerId>0&&old.slot in listOf("plain","synced")&&saved.none{it.slot==old.slot}})
        misses.edit().remove(k).remove("expiry$k").apply()
        return select(t,store.associated(t),if(p.on("preferPlain"))"plain" else "synced")
    }
    suspend fun resolve(t:Track,online:Boolean,force:Boolean=false,variant:String="",message:(String)->Unit={}):ScrollState=lock(t.id).withLock{
        val local=local(t,variant)
        if(!force&&local.book!=null)return@withLock local
        if(!online)return@withLock local.copy(status="No saved lyrics · import or enable lookup")
        val key=missKey(t.id)
        if(!force&&misses.getLong("expiry$key",0)>System.currentTimeMillis())return@withLock local.copy(status=misses.getString(key,"Lyrics unavailable")!!)
        api.allowed()?.let{return@withLock local.copy(status=it)}
        message("Looking up LRCLIB…")
        try{
            if(!force)delay(450)
            val result=api.match(t)
            currentCoroutineContext().ensureActive()
            if(result==null){
                misses.edit().putLong("expiry$key",System.currentTimeMillis()+86400000).putString(key,"Lyrics unavailable").apply()
                local.copy(status="Lyrics unavailable")
            }else commit(t,result,false)
        }catch(e:CancellationException){throw e}
        catch(e:Exception){local.copy(status=when(e){
            is ProviderError->e.reason
            is java.io.IOException->"Provider or storage unavailable"
            else->e.message?:"Unexpected provider response"
        })}
    }
    suspend fun choose(t:Track,h:Hit):ScrollState=lock(t.id).withLock{
        require(app.prefs.value.on("retainLyrics")){"Enable authorized storage to save this match"}
        val result=t.rank(api.byId(h.id))
        currentCoroutineContext().ensureActive()
        commit(t,result,true)
    }
    suspend fun delete(t:Track,rows:List<Sheet>){
        lock(t.id).withLock{store.delete(rows)}
        app.set("lyrics"+t.id,"")
    }
    fun schedule(){
        val request=OneTimeWorkRequestBuilder<LyricWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
        WorkManager.getInstance(app).enqueueUniqueWork("ink-scroll",ExistingWorkPolicy.REPLACE,request)
    }
    fun pause(){WorkManager.getInstance(app).cancelUniqueWork("ink-scroll");activeSync.value=""}
}
class LyricWorker(ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params){
    override suspend fun doWork():Result=withContext(Dispatchers.IO){
        val app=applicationContext as Ink
        app.ready.first{it}
        val engine=app.lyrics
        val dao=app.db.sheets()
        val start=android.os.SystemClock.elapsedRealtime()
        try{
            while(isActive&&android.os.SystemClock.elapsedRealtime()-start<420000){
                val row=dao.next()?:return@withContext Result.success()
                if(app.prefs.value.on("offlineLyrics")||!app.prefs.value.on("retainLyrics"))return@withContext Result.success()
                if(engine.api.allowed()!=null)return@withContext Result.retry()
                val track=app.dao.lookup(listOf(row.song)).firstOrNull()
                engine.activeSync.value=track?.title.orEmpty()
                val state=try{
                    if(track==null)row.copy(state="Unavailable",message="Missing local file") else{
                        val result=engine.resolve(track,true)
                        val status=result.status
                        if(status.contains("cooldown")||status.contains("busy"))return@withContext Result.retry()
                        val kind=when{
                            result.book!=null->if(result.book.row.format=="lrc")"Synced" else "Plain"
                            status.contains("unavailable")&&!status.startsWith("Provider")||status=="Instrumental"||status.contains("Uncertain")->"Unavailable"
                            else->"Failed"
                        }
                        if(result.book!=null)withContext(Dispatchers.Main){engine.reload(track.id)}
                        row.copy(state=kind,message=status)
                    }
                }catch(e:CancellationException){throw e}
                catch(e:Exception){row.copy(state="Failed",message=e.message.orEmpty())}
                ensureActive()
                dao.add(listOf(state))
            }
            Result.retry()
        }finally{engine.activeSync.value=""}
    }
}

