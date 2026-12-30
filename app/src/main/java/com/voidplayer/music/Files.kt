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

import androidx.datastore.preferences.core.*
import androidx.room.withTransaction
import org.json.*

@Composable fun Dialogs(u:Ui){
    val a=u.app;val p=prefs.current
    u.detail?.let{t->
        AlertDialog(onDismissRequest={u.detail=null},title={Text(t.title,maxLines=2)},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                Note(listOf(t.artist,t.album,t.albumArtist,t.genre,t.year.takeIf{it>0}?.toString().orEmpty()).filter{it!=""}.joinToString("  ·  "))
                Note(listOf(t.format,t.duration.clock(),"${t.size/1024} KiB",if(t.hz>0)"${t.hz} Hz" else "",if(t.bits>0)"${t.bits} bit" else "",if(t.channels>0)"${t.channels} ch" else "",if(t.bitrate>0)"${t.bitrate/1000} kbps" else "").filter{it!=""}.joinToString(" · "))
                Note(t.folder+t.file);Note("${u.shelf.plays(t)} plays  /  ${u.shelf.skips(t)} skips")
                Strip{Pill(if(u.shelf.fav(t))"Unfavorite" else "Favorite"){a.toggle("fav"+t.id)}
                    Pill("Add to list"){u.detail=null;u.adding=listOf(t.id)}}
                Strip{Pill("Play next"){u.c.addMediaItem((u.c.currentMediaItemIndex+1).coerceAtMost(u.c.mediaItemCount),t.media());u.detail=null}
                    Pill("Queue"){u.c.addMediaItem(t.media());u.detail=null}}
                Pill("Tags · "+p("tag"+t.id,"Edit")){u.ask("Tags",p("tag"+t.id)){a.set("tag"+t.id,it)}}
                Pill("Choose album art"){u.open("art"+t.album.ifBlank{t.id})}
                if(!t.id.isDrive())Pill("Share audio"){runCatching{
                        val send=Intent(Intent.ACTION_SEND).setType("audio/*").putExtra(Intent.EXTRA_STREAM,Uri.parse(t.id)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        a.startActivity(Intent.createChooser(send,"Share audio").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure{u.info("This provider cannot share the file")}}
            }
        },confirmButton={TextButton(onClick={u.detail=null}){Text("Done")}})
    }
    u.adding?.let{ids->
        AlertDialog(onDismissRequest={u.adding=null},title={Text("Add ${ids.size} to playlist")},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                Pill("New playlist",true){u.adding=null;u.newList(ids)}
                p.lists.filter{it.startsWith("list:")}.forEach{k->Pill(k.label()){
                        val old=p.ids(k);val unique=ids.distinct().filterNot{it in old};if(unique.isEmpty())u.info("Already in this playlist") else a.set(k,(old+unique).joinToString("\n"));u.adding=null
                    }}
            }
        },confirmButton={TextButton(onClick={u.adding=null}){Text("Cancel")}})
    }
}
fun encodeHistory(events:List<Event>)=JSONArray().apply{events.forEach{e->put(JSONArray(listOf(e.song,e.stamp,e.seconds,e.plays,e.skips,e.hour)))}}
suspend fun restore(app:Ink,raw:String){
    val obj=JSONObject(raw)
    require(obj.getInt("version")==1)
    val p=obj.getJSONObject("settings")
    val rows=obj.getJSONArray("events")
    val events=List(rows.length()){i->val r=rows.getJSONArray(i)
        Event(r.getString(0),r.getLong(1),r.getInt(2),r.getInt(3),r.getInt(4),r.getInt(5))}
    app.db.withTransaction{app.dao.clear();events.forEach{app.dao.record(it)}}
    app.storage.edit{v->p.keys().forEach{k->
            val x=p.getString(k)
            if(k !in listOf("trees","queue","position","index","current","intro","lrContact","retainLyrics","automatic")&&(!k.startsWith("art")&&!k.startsWith("cover")||x.startsWith("content://")||x.toIntOrNull() in 0..2)&&
            (k!="start"||x in tabs)&& (k !in listOf("blur","corner","animation","min","texture")||x.toIntOrNull() in 0..1000))v[stringPreferencesKey(k)]=x
        }}
}
@Composable fun Files(u:Ui){
    var key by rememberSaveable{mutableStateOf("")}
    val app=u.app;val resolver=app.contentResolver
    val scope=rememberCoroutineScope()
    val reader=rememberLauncherForActivityResult(OpenDocument()){uri->
        if(uri!=null)scope.launch{
            try{
                if(key=="avatar"||key.startsWith("art")||key.startsWith("cover")){
                    resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);app.set(key,uri.toString())
                }else{
                    val data=withContext(Dispatchers.IO){resolver.openInputStream(uri)!!.bufferedReader().use{it.readText()}.removePrefix("\uFEFF")}
                    when(key){
                        "restore"->u.confirm("Merge settings and replace listening history?"){
                            scope.launch{runCatching{withContext(Dispatchers.IO){restore(app,data)}}.onSuccess{u.info("Backup restored")}.onFailure{u.info("Invalid backup")}}
                        }
                        "import"->{
                            val result=withContext(Dispatchers.Default){data.lines().filterNot{it.startsWith("#")}.mapNotNull{line->
                                    val file=line.replace('\\','/').substringAfterLast('/')
                                    u.shelf.byId[line]?.id?:u.shelf.all.singleOrNull{it.file.equals(file,true)}?.id}}
                            if(result.isEmpty())u.info("No unique matches in this library") else u.newList(result)
                        }
                        else->{require(data.length<=300000);app.set(key,data)}
                    }
                }
            }catch(e:Exception){u.info("Cannot import this file")}
        }}
    val writer=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")){uri->
        if(uri!=null)scope.launch{
            runCatching{withContext(Dispatchers.IO){
                    val s=u.shelf
                    val data=when(key){
                        "backup"->JSONObject().put("version",1).put("settings",JSONObject(app.prefs.value.filterKeys{it !in listOf("queue","position","index","current","lrContact","retainLyrics","automatic")})).put("events",encodeHistory(s.history)).toString()
                        "history"->encodeHistory(s.history).toString()
                        else->"#EXTM3U\n"+s.collection(key).joinToString("\n"){it.id}
                    }
                    resolver.openOutputStream(uri,"wt")!!.bufferedWriter().use{it.write(data)}
                }}.onSuccess{u.info("Saved")}.onFailure{u.info("Export failed")}
        }}
    u.open={key=it;reader.launch(arrayOf(if(it=="avatar"||it.startsWith("art")||it.startsWith("cover"))"image/*" else "*/*"))}
    u.export={key=it;writer.launch(if(it=="backup"||it=="history")"VOID-$it.json" else it.label()+".m3u8")}
}
@Composable fun SwitchLine(title:String,value:Boolean,click:()->Unit){
    Row(Modifier.fillMaxWidth().clickable(onClick=click).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        Text(title,Modifier.weight(1f));Switch(value,{click()},colors=SwitchDefaults.colors(checkedTrackColor=primary,checkedThumbColor=primary.readable()))
    }
}
@OptIn(coil.annotation.ExperimentalCoilApi::class)
@Composable fun CategoryPage(u:Ui,more:String){
    val a=u.app;val p=prefs.current
    val scan by a.status.collectAsStateWithLifecycle()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)){
        PageTop(u,if(more=="Appearance")"VØID Studio" else more)
        if(more=="Appearance"){
            ThemeEditor(u)
            Heading("Typography")
            Options(listOf("Original","Serif","Sans"),p("typeface","Original")){a.set("typeface",it)}
            Adjust("Glass",p.num("glassOpacity",67),45,95,"%"){a.set("glassOpacity","$it")}
            LinkRow("Motion and Atmosphere",R.drawable.ic_audio_lines){u.go("Motion and Atmosphere")}
            Pill("Reset appearance"){u.confirm("Reset colours, typography, artwork layout and motion?"){
                a.change(*(listOf("typeface","glassOpacity","theme","appearance","layout","intensity","density","motionMode","scene","corner","system","glass","stars","depth","ambient","react","quality","mono")+colorFields.map{"color"+it}).map{it to ""}.toTypedArray())
            }}
            SwitchLine("Minimal artwork",p.on("minimal")){a.toggle("minimal")}
            SwitchLine("Performance mode",p.on("performance")){a.toggle("performance")}
        }
        if(more=="Motion and Atmosphere")MotionSettings(u)
        if(more=="Playback"){
            Heading("Player controls")
            LinkRow("Audio Lab",R.drawable.ic_audio_lines){u.go("Audio Lab")}
            SwitchLine("Waveform progress",!p.on("classic")){a.toggle("classic")}
            SwitchLine("Seek and navigation haptics",p.on("haptic")){a.toggle("haptic")}
            SwitchLine("Autoplay next track",!p.on("stopEach")){a.toggle("stopEach")}
            Note("Media3 plays compatible gapless files in sequence. Crossfade and loudness normalization are unavailable.")
        }
        if(more=="Audio quality"){
            Note("Local files play at their source quality through the Android audio mixer. Lossless decoding depends on the format and device. EQ processes 16-bit PCM.")
            Pill("High resolution tracks"){u.browse("High resolution")}
            Pill("Equalizer & balance"){u.go("Audio Lab")}
        }
        if(more=="About")About(u)
        if(more=="Storage"){
            val usage by produceState("",u.shelf){value=withContext(Dispatchers.IO){"${u.shelf.all.sumOf{it.size}/1048576} MB of indexed audio · ${a.lyrics.store.bytes()} bytes of lyrics"}}
            Heading("On this device")
            Note(usage)
            Note("Lyrics are stored privately. Choose export destinations in the Android file picker.")
            LinkRow("Lyrics downloads",R.drawable.ic_download){u.go("Lyrics storage")}
            Pill("Clear artwork cache"){u.io{coil.Coil.imageLoader(a).diskCache?.clear();coil.Coil.imageLoader(a).memoryCache?.clear();"Artwork cache cleared"}}
        
            Note(scan)
            Box(Modifier.spot(2)){Strip{if(!a.allowed())Pill("Allow audio",true,u.request);Pill("Add folder",click=u.folder);Pill("Rescan"){a.scan()}}}
            p.ids("trees").forEach{tree->TextButton(onClick={u.confirm("Remove this folder from scans?"){
                        a.set("trees",(p.ids("trees")-tree).joinToString("\n"));runCatching{a.contentResolver.releasePersistableUriPermission(Uri.parse(tree),Intent.FLAG_GRANT_READ_URI_PERMISSION)};a.scan(300)
                    }}){Text("Remove · "+Uri.decode(tree.substringAfterLast('/')))}}
            Adjust("Minimum",p.num("min"),0,180," s"){a.set("min","$it")}
            listOf("Ringtones","Notifications","Recordings").forEach{SwitchLine("Exclude $it",p.on("hide$it")){a.toggle("hide$it")}}
            Pill("Exclude folder by path"){u.ask("Path contains"){if(it!="")a.set("exclude",(p.ids("exclude")+it).joinToString("\n"))}}
            p.ids("exclude").forEach{Pill("Include again · $it"){a.set("exclude",(p.ids("exclude")-it).joinToString("\n"))}}
        }
        if(more=="Appearance"){
            Options(layouts,p("layout",layouts.first())){a.set("layout",it)}
            mapOf("mono" to "Monochrome covers","reduce" to "Reduce motion","battery" to "Save battery","haptic" to "Navigation haptics").forEach{(k,label)->SwitchLine(label,p.on(k)){a.toggle(k)}}
            Options(listOf("Gate","Pines","Dusk"),listOf("Gate","Pines","Dusk").getOrNull(p.num("scene")).orEmpty()){a.set("scene",listOf("Gate","Pines","Dusk").indexOf(it).toString())}
            Adjust("Corners",p.num("corner",8),0,48," dp"){a.set("corner","$it")}
            Heading("Start screen");Options(tabs,p("start","Home")){a.set("start",it)}
            Heading("Home sections")
            homeParts.forEach{SwitchLine(it,!p.on("off"+it)){a.toggle("off"+it)}}
        }
        if(more=="Privacy"){
            var policy by rememberSaveable{mutableStateOf(false)}
            Pill(if(policy)"Close privacy policy" else "Privacy policy"){policy=!policy}
            if(policy){
                val notice by produceState("Loading…",a){
                    value=withContext(Dispatchers.IO){a.assets.open("privacy.txt").bufferedReader().use{it.readText()}}
                }
                Note(notice)
            }
            Heading("Listening history")
            Note("Listening activity stays local unless you export it or save a Drive snapshot.")
            Pill("Clear search history"){a.set("recent","")}
            SwitchLine("Record listening activity",!p.on("private")){a.toggle("private")}
            Strip{Pill("Statistics"){u.go("Statistics")};Pill("Export history"){u.export("history")}
                Pill("Clear history"){u.confirm("Erase listening history?"){a.scope.launch{a.dao.clear()}}}}
            Pill("Export personal data"){u.export("backup")}
        }
        if(more=="Backup"){
            AccountPage(u,true)
            Heading("Local backup")
            Strip{Pill("Save backup"){u.export("backup")};Pill("Restore backup"){u.open("restore")}}
            Note("Settings backups include playlists and history. Use Lyrics Storage for lyrics. Keep them private. Music files and permission grants stay on this device.")
        }
        Spacer(Modifier.height(22.dp))
        if(more!="About")Note("VØID PLAYER    /    6.0.0")
    }
}
@Composable fun Stats(u:Ui){
    val s=u.shelf
    var period by rememberSaveable{mutableStateOf("Month")}
    val cal=Calendar.getInstance().apply{
        set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
        when(period){"Week"->add(Calendar.DAY_OF_MONTH,-6);"Month"->set(Calendar.DAY_OF_MONTH,1)}
    }
    val rows=if(period=="All")s.history else s.history.filter{it.stamp>=cal.timeInMillis}
    val seconds=rows.sumOf{it.seconds.toLong()}
    val fmt=java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.ROOT)
    val days=rows.groupBy{fmt.format(java.util.Date(it.stamp))}.mapValues{it.value.sumOf{e->e.seconds}}
    val f=fg
    LazyColumn(contentPadding=PaddingValues(18.dp)){
        item{Heading("VØID Rewind",true);Options(listOf("Day","Week","Month","All"),period){period=it}
            Landscape(Modifier.fillMaxWidth().height(128.dp))
            Heading("${seconds/3600} h  ${seconds/60%60} min  ${seconds%60} s")
            Note("${rows.sumOf{it.plays}} plays    ·    ${rows.sumOf{it.skips}} early skips")
            if(days.isNotEmpty()){
                Heading("Active days")
                days.entries.take(31).forEach{(date,v)->Row(verticalAlignment=Alignment.CenterVertically){
                        Note(date);Spacer(Modifier.width(10.dp));Box(Modifier.weight(1f)){Box(Modifier.fillMaxWidth(v.toFloat()/maxOf(1,days.values.max())).height(6.dp).background(f))};Note("  ${v/60}m")}}
            }
            listOf("Songs","Artists","Albums","Genres").forEach{k->
                val top=rows.groupBy{e->s.byId[e.song]?.let{if(k=="Songs")it.title else it.group(k)}?:"Unavailable"}.mapValues{it.value.sumOf{e->e.seconds}}.entries.sortedByDescending{it.value}.take(5)
                if(top.isNotEmpty()){Heading(k);top.forEach{Text(it.key+"   ·   "+it.value/60+" min")}}
            }
            Heading("Most played")
            rows.groupBy{it.song}.mapValues{it.value.sumOf{e->e.plays}}.filterValues{it>0}.entries.sortedByDescending{it.value}.take(5).forEach{(id,count)->s.byId[id]?.let{Text(it.title+"  ·  "+count)}}
            if(rows.isEmpty())Note("Listen to a track for five seconds to start your summary.")
            Heading("First heard")
            val ids=rows.mapTo(hashSetOf()){it.song}
            s.history.asReversed().asSequence().filter{it.plays>0}.distinctBy{it.song}.filter{it.song in ids&&(period=="All"||it.stamp>=cal.timeInMillis)}.toList().takeLast(5).reversed().forEach{e->s.byId[e.song]?.let{Note(it.title+"  ·  "+it.artist)}}
            Pill("Clear history"){u.confirm("Clear listening history on this device?"){u.app.scope.launch{u.app.dao.clear()}}}
            Heading("History");Note("A play counts after five seconds. A manual track change in the first 30 seconds counts as an early skip.")
        }
        items(rows.filter{it.plays>0}){row->s.byId[row.song]?.let{t->Note(java.util.Date(row.stamp).toString());TrackRow(u,t){u.play(listOf(t))}}}
    }
}

