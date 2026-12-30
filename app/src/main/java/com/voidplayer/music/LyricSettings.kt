package com.voidplayer.music

import android.content.Intent
import android.net.Uri
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.*
import androidx.media3.common.Player
import androidx.media3.session.*
import androidx.navigation.compose.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.*
import java.util.Calendar

import androidx.room.withTransaction
import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.compose.ui.layout.ContentScale

val lyricLayouts=listOf("Classic Ink","Ancient Scroll","Moonlight","Manga","Album Immersion","Pure Void")
@Composable fun PageTop(u:Ui,title:String){
    Row(verticalAlignment=Alignment.CenterVertically){
        IconButton(onClick={u.nav.popBackStack()},Modifier.semantics{contentDescription="Back"}){Text("←",fontSize=24.sp)}
        Heading(title)
    }
}
fun Ui.io(block:suspend ()->String){
    app.scope.launch{
        try{val result=withContext(Dispatchers.IO){block()};if(result.isNotBlank())info(result)}
        catch(e:CancellationException){throw e}
        catch(e:Exception){info(e.message?:"Operation failed")}
    }
}
fun Ui.changeLyricOption(key:String){
    val enable=!p.on(key)
    fun apply(){
        app.set(key,if(enable)"1" else "")
        app.scope.launch{
            app.prefs.first{it.on(key)==enable}
            app.lyrics.preferencesChanged()
        }
    }
    when{
        enable&&key=="retainLyrics"->confirm("Save LRCLIB results for personal use only where you have permission to retain them?"){apply()}
        enable&&key=="automatic"->confirm("Send missing tracks’ title, artist, album and duration to LRCLIB during playback?"){apply()}
        else->apply()
    }
}
@Composable fun LyricsSettings(u:Ui){
    val app=u.app;val p=prefs.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)){
        PageTop(u,"Lyrics settings")
        Pill("Lyrics Storage Manager",true){u.go("Lyrics storage")}
        Heading("Source")
        Note("Saved files always open first. LRCLIB receives matching metadata only. No audio is uploaded.")
        mapOf("retainLyrics" to "Save authorized lyrics offline","automatic" to "Automatic LRCLIB lookup",
            "offlineLyrics" to "Offline only","wifiLyrics" to "Wi-Fi only","preferPlain" to "Prefer plain text").forEach{(k,title)->
            SwitchLine(title,p.on(k)){u.changeLyricOption(k)}
        }
        if(!p.on("retainLyrics"))Note("Online results are session-only until you confirm storage rights.")
        Pill("Developer contact · "+if(p("lrContact").isEmpty())"GitHub project" else "configured"){
            u.ask("Public project URL or developer email",p("lrContact")){v->
                if(v.isEmpty()||((v.startsWith("https://")||'@' in v)&&v.all{it.code in 33..126}&&v.length<180))app.set("lrContact",v)
                else u.info("Enter a valid public contact")
            }
        }
        Note("Optional contact is sent in the request header. Use only a public developer contact. LRCLIB is independent and does not grant lyric rights.")
        Strip{listOf("Terms" to "developers/terms","API" to "docs").forEach{(label,url)->Pill(label){
            runCatching{app.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://lrclib.net/$url")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.onFailure{u.info("No browser available")}
        }}}
        Heading("Reading")
        Options(lyricLayouts,p("lyricStyle",lyricLayouts[0])){app.set("lyricStyle",it)}
        Options(listOf("Serif","Sans","Japanese"),p("lyricFont","Serif")){app.set("lyricFont",it)}
        Options(listOf("Start","Center","End"),p("lyricAlign","Center")){app.set("lyricAlign",it)}
        Options(listOf("Cinematic","Smooth","Performance"),p("lyricAnimation","Smooth")){app.set("lyricAnimation",it)}
        Adjust("Size",p.num("lyricSize",25),16,48," sp"){app.set("lyricSize","$it")}
        Adjust("Spacing",p.num("lyricSpacing",14),4,32," dp"){app.set("lyricSpacing","$it")}
        Adjust("Motion",p.num("lyricMotion",70),0,100,"%"){app.set("lyricMotion","$it")}
        Pill("Default offset · "+p("lyricDefault","0")+" ms"){
            u.ask("New lyrics offset in ms",p("lyricDefault","0")){v->v.toIntOrNull()?.let{app.set("lyricDefault","$it")}}
        }
        SwitchLine("Bold text",p.on("lyricBold")){app.toggle("lyricBold")}
        SwitchLine("Automatic scrolling",!p.on("noScroll")){app.toggle("noScroll")}
        SwitchLine("Keep screen awake",p.on("lyricAwake")){app.toggle("lyricAwake")}
        SwitchLine("Monochrome album art",p.on("mono")){app.toggle("mono")}
    }
}
@Composable fun DocumentActions(u:Ui,t:Track?,row:Sheet?=null){
    val app=u.app;val engine=app.lyrics;val store=engine.store
    var what by rememberSaveable{mutableStateOf("")}
    var song by rememberSaveable{mutableStateOf("")}
    var targetSlot by rememberSaveable{mutableStateOf("")}
    val open=rememberLauncherForActivityResult(OpenDocument()){uri->
        if(uri!=null){
            val id=song;val op=what
            u.io{
                if(op=="restore"){
                    val n=store.restore(uri)
                    withContext(Dispatchers.Main){engine.reload(u.id)}
                    "Restored $n files · conflicts skipped"
                }else{
                    val track=app.dao.lookup(listOf(id)).single()
                    val text=app.contentResolver.openInputStream(uri)!!.use{decodeText(it.readBytes())}
                    if(op=="imported"&&text.contains("[")&&Regex("""\[\d+:""").containsMatchIn(text)&&parseLyrics(text).none{it.ms>=0})error("Invalid LRC timing")
                    val offset=store.associated(track).firstOrNull()?.offset?:app.prefs.value.num("lyricDefault").toLong()
                    store.save(track,listOf(Draft(op,text,"Local import",permission="User authorized")),offset,true)
                    withContext(Dispatchers.Main){engine.reload(id,op)}
                    "Saved privately"
                }
            }
        }
    }
    val save=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")){uri->
        if(uri!=null){
            val op=what;val id=song;val slot=targetSlot
            u.io{
                if(op=="backup")"Backed up ${store.backup(uri)} authorized files"
                else{
                    val r=store.dao.forSong(id).first{it.slot==slot&&it.rights=="User authorized"}
                    val book=store.read(r)?:error("File unavailable")
                    app.contentResolver.openOutputStream(uri,"wt")!!.use{it.write(book.raw.toByteArray())}
                    "Exported"
                }
            }
        }
    }
    if(t==null)Strip{
        Pill("Backup"){what="backup";save.launch("VOID-lyrics.zip")}
        Pill("Restore"){what="restore";open.launch(arrayOf("*/*"))}
    }else Strip{
        listOf("imported" to "Import LRC / TXT","translation" to "Translation","romanized" to "Romanization").forEach{(type,label)->
            Pill(label){
                u.confirm("Import an authorized file? This replaces only the $type version for this song."){
                    song=t.id;what=type;open.launch(arrayOf("*/*"))
                }
            }
        }
        if(row?.rights=="User authorized")Pill("Export"){song=t.id;targetSlot=row.slot;what="export";save.launch(t.title+"."+row.format)}
    }
}
@Composable fun StorageManager(u:Ui){
    val s=u.shelf;val engine=u.app.lyrics;val store=engine.store;val db=u.app.db
    val p=prefs.current
    val rows by store.dao.observe().collectAsStateWithLifecycle(initialValue=emptyList())
    val tasks by store.dao.tasks().collectAsStateWithLifecycle(initialValue=emptyList())
    val current by engine.activeSync.collectAsStateWithLifecycle()
    val work=remember{WorkManager.getInstance(u.app).getWorkInfosForUniqueWorkFlow("ink-scroll")}
    val jobs by work.collectAsStateWithLifecycle(initialValue=emptyList())
    val running=jobs.any{!it.state.isFinished}
    val index=remember(rows){rows.groupBy{it.song}}
    val count=remember(rows,s){s.byId.keys.count{it in index}}
    val timed=remember(rows,s){index.count{it.key in s.byId&&it.value.any{r->r.format=="lrc"}}}
    val plain=remember(rows,s){index.count{it.key in s.byId&&it.value.any{r->r.format=="txt"}}}
    val usage by produceState(0L,rows){value=withContext(Dispatchers.IO){store.bytes()}}
    var q by rememberSaveable{mutableStateOf("")}
    var expanded by rememberSaveable{mutableStateOf("")}
    val filtered by produceState(s.all,q,s){value=withContext(Dispatchers.Default){s.all.filter{it.matches(q)}}}
    val done=tasks.count{it.state !in listOf("Pending","Cancelled")}
    val pending=tasks.count{it.state=="Pending"}
    fun start(missing:Boolean){
        if(!p.on("retainLyrics")||p.on("offlineLyrics")){u.info("Enable authorized storage and turn off Offline only");return}
        u.confirm("Send metadata to LRCLIB for missing songs? Saved lyrics are reused."){
            u.io{
                val tracks=s.all.filter{!missing||it.id !in index}
                db.withTransaction{store.dao.reset();store.dao.add(tracks.map{TaskRow(it.id,"Pending","")})}
                engine.schedule()
                "Queued ${tracks.size} tracks"
            }
        }
    }
    LazyColumn(contentPadding=PaddingValues(16.dp)){
        item{
            PageTop(u,"Lyrics storage")
            Text("$count of ${s.all.size} songs saved",fontSize=23.sp,fontWeight=FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator({count.toFloat()/maxOf(1,s.all.size)},Modifier.fillMaxWidth())
            Note("$timed synced   ·   $plain plain   ·   ${s.all.size-count} missing")
            Note("$usage bytes in private files   ·   ${engine.api.requests} LRCLIB requests")
            Note("Files survive cache cleanup. Uninstalling or clearing app data can erase them. Backups include only authorized local imports and original edits.")
            DocumentActions(u,null)
            Heading("Sync Lyric Library")
            SwitchLine("Wi-Fi only",p.on("wifiLyrics")){u.changeLyricOption("wifiLyrics")}
            if(!p.on("retainLyrics")||p.on("offlineLyrics"))Pill("Configure lyrics access"){u.go("Lyrics settings")}
            if(!running)Strip{Pill("Sync entire library",true){start(false)};Pill("Download missing"){start(true)}}
            if(tasks.isNotEmpty()){
                val pct=100*done/tasks.size
                Note("$pct%   ·   $done / ${tasks.size}   ·   "+current.ifBlank{if(running)"Queued" else if(pending>0)"Paused" else if(tasks.any{it.state=="Cancelled"})"Cancelled" else "Finished"})
                LinearProgressIndicator({done.toFloat()/tasks.size},Modifier.fillMaxWidth())
                Note(listOf("Synced","Plain","Unavailable","Failed").joinToString("   "){k->"$k ${tasks.count{it.state==k}}"})
                Strip{
                    if(pending>0){
                        Pill(if(running)"Pause" else "Resume"){if(running)engine.pause() else engine.schedule()}
                        Pill("Cancel"){engine.pause();u.io{store.dao.cancel();"Cancelled"}}
                    }
                    if(!running&&tasks.any{it.state=="Failed"})Pill("Retry failed"){u.io{store.dao.retry();engine.schedule();"Retry scheduled"}}
                }
            }
            if(rows.isNotEmpty())Pill("Clear saved lyrics"){u.confirm("Delete all saved lyrics, including local edits? This cannot be undone."){
                engine.pause();engine.forget(rows.map{it.song}.toSet());u.app.set("automatic","")
                u.io{store.dao.cancel();store.delete(store.dao.all());"Saved lyrics cleared"}
            }}
            Heading("Manage tracks")
            OutlinedTextField(q,{q=it},Modifier.fillMaxWidth(),placeholder={Text("Find song or artist")},singleLine=true)
        }
        items(filtered,key={it.id}){t->
            val copies=index[t.id].orEmpty()
            Row(Modifier.fillMaxWidth().clickable{expanded=if(expanded==t.id)"" else t.id}.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
                Titles(t,Modifier.weight(1f));Note(if(copies.isEmpty())"Missing" else if(copies.any{it.format=="lrc"})"Synced" else "Plain")
            }
            if(expanded==t.id){
                copies.forEach{r->
                    Note("${r.slot} · ${r.source} · ${r.bytes} B · ${r.offset} ms")
                    Note("files/lyrics/"+r.path+"\n"+java.util.Date(r.saved).toString())
                    if(r.providerId>0)Note("LRCLIB #${r.providerId}  /  ${r.confidence}% match  /  ${r.rights}")
                }
                DocumentActions(u,t,copies.firstOrNull{it.rights=="User authorized"})
                Strip{
                    Pill("Play"){u.play(listOf(t))}
                    Pill("Refresh"){if(!p.on("retainLyrics"))u.info("Enable authorized storage first")else u.io{
                        val result=engine.resolve(t,true,true)
                        withContext(Dispatchers.Main){engine.reload(t.id)}
                        result.status.ifBlank{"Saved"}
                    }}
                    if(copies.isNotEmpty())Pill("Delete"){u.confirm("Delete all lyric versions for ${t.title}?"){
                        engine.forget(setOf(t.id));u.io{engine.delete(t,copies);"Removed"}
                    }}
                }
            }
        }
    }
}

