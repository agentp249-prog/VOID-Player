package com.voidplayer.music

import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.util.AtomicFile
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.*
import java.security.MessageDigest
import java.util.zip.*

private fun ByteArray.hexDigest()=joinToString(""){"%02x".format(it.toInt() and 255)}
fun digest(data:ByteArray)=MessageDigest.getInstance("SHA-256").digest(data).hexDigest()
data class Manuscript(val row:Sheet,val raw:String,val lines:List<Line>)
data class Draft(val slot:String,val body:String,val source:String,val provider:Long=0,val score:Int=100,
    val permission:String="Personal copy",val saved:Long=System.currentTimeMillis())
class Archive(val app:Ink){
    val dao get()=app.db.sheets()
    private val base by lazy {File(app.filesDir,"lyrics").apply{
        listOf("synced","plain","metadata","user_edited").forEach{File(this,it).mkdirs()}
    }}
    private val lock=Mutex()
    private val parsed=android.util.LruCache<String,Manuscript>(6)
    private val fingerprints=android.util.LruCache<String,String>(128)
    private fun location(row:Sheet)=File(base,row.path).also{
        require(it.canonicalPath.startsWith(base.canonicalPath+File.separator))
    }
    // Sample separated regions, including the end, so a common file header alone is insufficient.
    fun identity(t:Track):String{
        val key=t.id+"|"+t.size+"|"+t.modified
        fingerprints.get(key)?.let{return it}
        val hash=MessageDigest.getInstance("SHA-256")
        val result=runCatching{
            app.contentResolver.openFileDescriptor(Uri.parse(t.id),"r")!!.use{fd->
                FileInputStream(fd.fileDescriptor).channel.use{channel->
                    val size=channel.size()
                    require(size>0)
                    hash.update(size.toString().toByteArray())
                    val buffer=java.nio.ByteBuffer.allocate(65536)
                    for(start in listOf(0L,size/2,(size-65536).coerceAtLeast(0)).distinct()){
                        channel.position(start);buffer.clear()
                        while(buffer.hasRemaining()&&channel.read(buffer)>0){}
                        hash.update(buffer.array(),0,buffer.position())
                    }
                }
            }
            hash.digest().hexDigest()
        }.getOrDefault("")
        if(result.isNotEmpty())fingerprints.put(key,result)
        return result
    }
    suspend fun associated(t:Track):List<Sheet> = lock.withLock {
        val rows=dao.forSong(t.id)
        val hash=identity(t)
        if(rows.isNotEmpty()){
            return@withLock rows.filter{
                if(hash.isNotBlank()&&it.fingerprint.isNotBlank())it.fingerprint==hash
                else it.title==t.title&&it.artist==t.artist&&it.duration==t.duration&&it.album==t.album
            }
        }
        if(hash.isBlank())return@withLock emptyList()
        val found=dao.related(hash).filter{it.duration==t.duration&&it.artist.keyText()==t.artist.keyText()}
        val previous=found.map{it.song}.distinct().singleOrNull()?:return@withLock emptyList()
        if(app.dao.lookup(listOf(previous)).isNotEmpty())return@withLock emptyList()
        val moved=found.map{it.copy(song=t.id,title=t.title,album=t.album,artist=t.artist)}
        app.db.withTransaction{dao.remove(found);dao.put(moved)}
        moved
    }
    fun read(row:Sheet):Manuscript?{
        val file=location(row)
        if(!file.isFile||file.length()!=row.bytes)return null
        val bytes=runCatching{file.readBytes()}.getOrNull()?:return null
        if(digest(bytes)!=row.digest)return null
        parsed.get(row.digest)?.let{return it.copy(row=row)}
        val text=String(bytes,Charsets.UTF_8)
        val lines=parseLyrics(text)
        if(lines.none{it.words.isNotBlank()}||row.format=="lrc"&&lines.first().ms<0)return null
        return Manuscript(row,text,lines).also{parsed.put(row.digest,it)}
    }
    private suspend fun prune(rows:List<Sheet>){
        for(row in rows)if(dao.uses(row.path)==0)location(row).delete()
    }
    suspend fun save(t:Track,drafts:List<Draft>,offset:Long,replace:Boolean=false):List<Sheet> = lock.withLock {
        require(drafts.isNotEmpty())
        val hash=identity(t)
        val existing=dao.forSong(t.id)
        require(existing.none{it.fingerprint.isNotBlank()&&hash.isNotBlank()&&it.fingerprint!=hash}){"Track identity changed · check the storage manager"}
        val new=mutableListOf<Sheet>()
        val written=mutableListOf<File>()
        try{
            for(d in drafts.distinctBy{it.slot}){
                require(d.slot in listOf("synced","plain","edited","translation","romanized","imported"))
                val prior=existing.find{it.slot==d.slot}
                val lines=parseLyrics(d.body)
                require(lines.any{it.words.isNotBlank()}&&'\u0000' !in d.body){"Invalid lyrics"}
                val format=if(lines.first().ms>=0)"lrc" else "txt"
                require(d.slot!="synced"||format=="lrc"){"Invalid synchronized lyrics"}
                val bytes=d.body.toByteArray(Charsets.UTF_8)
                val sha=digest(bytes)
                require(prior==null||!prior.edited||replace||prior.digest==sha){"Confirm before replacing local edits"}
                val folder=if(d.slot=="edited")"user_edited" else if(format=="lrc")"synced" else "plain"
                val relative="$folder/$sha.$format"
                val file=File(base,relative)
                if(!file.exists()||file.length()!=bytes.size.toLong()||digest(file.readBytes())!=sha){
                    require(base.usableSpace>bytes.size){"Not enough free space"}
                    val atomic=AtomicFile(file)
                    val stream=atomic.startWrite()
                    try{stream.write(bytes);stream.fd.sync();atomic.finishWrite(stream)}
                    catch(e:Throwable){atomic.failWrite(stream);throw e}
                    written+=file
                    check(digest(file.readBytes())==sha){"Write verification failed"}
                }
                new+=Sheet(t.id,d.slot,hash,t.title,t.artist,t.album,t.duration,d.provider,relative,format,d.saved,offset,
                    d.score,d.slot=="edited",d.source,d.permission,sha,bytes.size.toLong())
            }
            currentCoroutineContext().ensureActive()
            app.db.withTransaction{dao.put(new)}
            prune(existing.filter{old->new.any{it.slot==old.slot}})
            new
        }catch(e:Throwable){
            withContext(NonCancellable){for(f in written)if(dao.uses(f.relativeTo(base).invariantSeparatorsPath)==0)f.delete()}
            throw e
        }
    }
    suspend fun delete(rows:List<Sheet>)=lock.withLock{
        val current=rows.filter{r->dao.forSong(r.song).any{it.slot==r.slot&&it.digest==r.digest}}
        app.db.withTransaction{dao.remove(current)}
        prune(current)
        parsed.evictAll()
    }
    fun bytes()=base.walkTopDown().filter{it.isFile}.sumOf{it.length()}
    fun companion(t:Track):String?=runCatching{
        val uri=Uri.parse(t.id)
        if(!Docs.isTreeUri(uri))return null
        val doc=Docs.getDocumentId(uri)
        val parent=doc.substringBeforeLast('/',"")
        if(parent.isBlank())return null
        val name=t.file.substringBeforeLast('.')+".lrc"
        app.contentResolver.query(Docs.buildChildDocumentsUriUsingTree(uri,parent),arrayOf("document_id","_display_name"),null,null,null)?.use{c->
            while(c.moveToNext())if(name.equals(c.getString(1),true)){
                return app.contentResolver.openInputStream(Docs.buildDocumentUriUsingTree(uri,c.getString(0)))?.use{decodeText(it.readBytes())}
            }
        }
        null
    }.getOrNull()
    suspend fun backup(uri:Uri):Int{
        var count=0
        ZipOutputStream(app.contentResolver.openOutputStream(uri,"wt")!!).use{zip->
            for(row in dao.all().filter{it.rights=="User authorized"}){
                val book=read(row)?:continue
                val json=JSONObject().put("song",row.song).put("fingerprint",row.fingerprint).put("title",row.title)
                    .put("artist",row.artist).put("album",row.album).put("duration",row.duration).put("slot",row.slot)
                    .put("offset",row.offset).put("saved",row.saved).put("digest",row.digest).put("body",book.raw)
                zip.putNextEntry(ZipEntry("scroll-${++count}.json"))
                zip.write(json.toString().toByteArray());zip.closeEntry()
            }
        }
        return count
    }
    suspend fun restore(uri:Uri):Int{
        var count=0
        val all=app.dao.snapshot()
        val byId=all.associateBy{it.id}
        ZipInputStream(app.contentResolver.openInputStream(uri)!!).use{zip->
            while(true){
                val entry=zip.nextEntry?:break
                if(!entry.name.startsWith("scroll-")||entry.isDirectory)continue
                val obj=JSONObject(decodeText(zip.readBytes()))
                val text=obj.getString("body")
                if(digest(text.toByteArray())!=obj.getString("digest"))continue
                val target=byId[obj.getString("song")]?:all.singleOrNull{it.title==obj.optString("title")&&it.artist==obj.optString("artist")&&it.duration==obj.optLong("duration")}?:continue
                val slot=obj.getString("slot")
                if(identity(target).isEmpty()||identity(target)!=obj.optString("fingerprint")||dao.forSong(target.id).any{it.slot==slot})continue
                save(target,listOf(Draft(slot,text,"Restored",permission="User authorized",saved=obj.getLong("saved"))),obj.optLong("offset"))
                count++
            }
        }
        return count
    }
}
