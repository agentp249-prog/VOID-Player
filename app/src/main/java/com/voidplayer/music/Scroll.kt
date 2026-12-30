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

import androidx.compose.ui.text.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign

val poemFont=FontFamily(Font(R.font.poetry))
@Composable fun Lyrics(u:Ui,t:Track,handle:Modifier?=null,collapse:()->Unit={u.nav.popBackStack()}){
    val app=u.app
    val p=prefs.current
    val state by app.lyrics.state.collectAsStateWithLifecycle()
    val reading=state.takeIf{it.id==t.id}?:ScrollState(t.id,status="Opening lyrics…")
    val book=reading.book
    val mode=p("lyricStyle","Classic Ink")
    val light=mode=="Ancient Scroll"
    val speed=p("lyricAnimation","Smooth")
    val animate=motion.current&&mode!="Pure Void"&&speed!="Performance"&&p.num("lyricMotion",70)>0
    val duration=if(animate)(if(speed=="Cinematic")6 else 3)*p.num("lyricMotion",70).coerceIn(0,100) else 0
    val view=LocalView.current
    DisposableEffect(view,p.on("lyricAwake")){
        val old=view.keepScreenOn;view.keepScreenOn=p.on("lyricAwake")
        onDispose{view.keepScreenOn=old}
    }
    val accent=highlight.against(if(light)paper else Color.Black)
    val palette=if(light)lightColorScheme(primary=ink,onPrimary=paper,background=paper,onBackground=ink,surface=paper,onSurface=ink)
        else darkColorScheme(primary=accent,onPrimary=accent.readable(),secondary=accent,background=Color.Black,onBackground=Color.White,surface=Color.Black,onSurface=Color.White)
    var drawer by rememberSaveable(t.id){mutableStateOf(false)}
    BackHandler(drawer){drawer=false}
    MaterialTheme(colorScheme=palette){
        CompositionLocalProvider(LocalContentColor provides fg){
            Box(Modifier.fillMaxSize().background(bg).background(sky.current.copy(.08f)).lyricLight()){
                if(!p.on("performance")){
                    if(mode=="Moonlight")Landscape(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(290.dp).alpha(.32f),drift=animate)
                    if(mode=="Album Immersion")Cover(t,Modifier.fillMaxSize().blur(26.dp).alpha(.21f))
                    if(light)Canvas(Modifier.fillMaxSize()){
                        val rng=kotlin.random.Random(10)
                        repeat(950){val x=rng.nextFloat()*size.width;val y=rng.nextFloat()*size.height
                            drawLine(ink.copy(.08f),Offset(x,y),Offset(x+12,y+2),1f)}
                    }
                }
                Column(Modifier.fillMaxSize().padding(horizontal=14.dp)){
                    Row(Modifier.fillMaxWidth().then(handle?:Modifier.pointerInput(t.id){
                        var distance=0f
                        detectVerticalDragGestures(onDragStart={distance=0f},onDragEnd={if(distance>100)u.nav.popBackStack()}){_,dy->distance+=dy}
                    }).padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick=collapse,Modifier.semantics{contentDescription="Collapse lyrics"}){Text("↓",fontSize=24.sp)}
                        Cover(t,Modifier.size(44.dp));Spacer(Modifier.width(9.dp));Titles(t,Modifier.weight(1f))
                        IconButton(onClick={app.toggle("fav"+t.id)},Modifier.semantics{contentDescription="Favorite"}){Text(if(u.shelf.fav(t))"♥" else "♡",fontSize=24.sp)}
                        IconButton(onClick={u.go("Lyrics settings")},Modifier.semantics{contentDescription="Lyrics settings"}){Glyph(4)}
                    }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Text(book?.row?.let{it.source+" · "+if(it.format=="lrc")"Synced" else "Plain"}?:"LYRIC SCROLL PRO",Modifier.weight(1f),fontSize=12.sp,letterSpacing=1.sp,maxLines=1)
                        TextButton(onClick={drawer=!drawer}){Text(if(drawer)"Read" else "Manage")}
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()){
                        if(drawer||book==null){
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                if(book==null){
                                    if(mode!="Pure Void"&&!p.on("performance"))Landscape(Modifier.fillMaxWidth().height(96.dp))
                                    Heading(reading.status.ifBlank{"No lyrics available"})
                                }else{
                                    Heading("Timing & versions")
                                    if(reading.status.isNotEmpty())Note(reading.status)
                                    Options(reading.versions.map{it.slot},book.row.slot){app.lyrics.reload(t.id,it)}
                                    val ms=book.row.offset
                                    Note("Offset $ms ms · positive values show lines earlier")
                                    Strip{listOf(-250,-50,0,50,250).forEach{d->
                                        Pill(if(d==0)"Reset" else if(d>0)"+$d" else "$d"){
                                            u.io{
                                                val amount=if(d==0)0L else ms+d
                                                app.db.sheets().adjust(t.id,amount)
                                                app.set("offset"+t.id,"$amount")
                                                withContext(Dispatchers.Main){app.lyrics.reload(t.id,book.row.slot)}
                                                ""
                                            }
                                        }
                                    }}
                                }
                                Strip{
                                    Pill("Find lyrics",true){u.go("Find lyrics")}
                                    Pill("Refresh"){app.lyrics.switch(t.id,force=true);drawer=false}
                                    Pill("Editor"){u.go("Edit lyrics")}
                                }
                                DocumentActions(u,t,book?.row)
                                Strip{Pill("Lyrics settings"){u.go("Lyrics settings")};Pill("Storage"){u.go("Lyrics storage")}}
                                if(!p.on("retainLyrics"))Note("To keep authorized matches offline, enable saving in Lyrics settings.")
                            }
                        }else key(t.id,book.row.digest,mode){
                            Reading(u,book,duration,mode)
                        }
                    }
                    if(LocalConfiguration.current.screenHeightDp>440||!drawer){
                        Timeline(u,t,true)
                        Row(Modifier.fillMaxWidth().padding(bottom=6.dp),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
                            key(u.revision){
                                IconButton(onClick={u.c.shuffleModeEnabled=!u.c.shuffleModeEnabled},Modifier.semantics{contentDescription="Shuffle"}){Text(if(u.c.shuffleModeEnabled)"Mix ✓" else "Mix",fontSize=12.sp)}
                                Transport(u.c,u.playing,true)
                                IconButton(onClick={u.c.repeatMode=(u.c.repeatMode+1)%3},Modifier.semantics{contentDescription="Repeat"}){Text(listOf("Off","One","All")[u.c.repeatMode],fontSize=13.sp)}
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable fun Reading(u:Ui,book:Manuscript,duration:Int,mode:String){
    val p=prefs.current;val lines=book.lines;val list=rememberLazyListState()
    val i by remember(book){derivedStateOf{lines.activeAt(u.position+book.row.offset)}}
    val word by remember(book){derivedStateOf{
        val position=u.position+book.row.offset
        lines.getOrNull(i)?.cues?.indexOfLast{it.ms<=position}?:-1
    }}
    val sync=lines.firstOrNull()?.ms?.let{it>=0}==true
    var follow by remember(book.row.song,p.on("noScroll")){mutableStateOf(!p.on("noScroll"))}
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging){if(dragging)follow=false}
    val density=LocalDensity.current
    val viewport by remember{derivedStateOf{list.layoutInfo.viewportSize.height}}
    val space=with(density){(viewport/2).toDp()}
    LaunchedEffect(i,follow,viewport,dragging,duration){
        if(sync&&follow&&!dragging&&viewport>0){
            withFrameNanos{}
            val target=i.coerceAtLeast(0)
            if(list.layoutInfo.visibleItemsInfo.none{it.index==target})list.scrollToItem(target)
            val info=list.layoutInfo.visibleItemsInfo.firstOrNull{it.index==target}
            val dy=(info?.offset?:0)+minOf(info?.size?:0,viewport)/2f
            if(duration==0||abs(dy)>viewport)list.scrollBy(dy)
            else list.animateScrollBy(dy,tween(duration))
        }
    }
    val family=when(p("lyricFont")){"Japanese"->poemFont;"Sans"->FontFamily.SansSerif;else->FontFamily.Serif}
    val align=when(p("lyricAlign")){"Start"->TextAlign.Start;"End"->TextAlign.End;else->TextAlign.Center}
    val font=p.num("lyricSize",25).coerceIn(16,48)
    val bright=if(bg.luminance()<.3f)Color.White else Color(0xff17131b)
    val emphasis=bright.against(bg,7f)
    val spacing=p.num("lyricSpacing",14).coerceIn(4,32).dp
    val color=fg
    val accent=highlight.against(bg,5.5f)
    LazyColumn(state=list,contentPadding=PaddingValues(vertical=if(sync)space else 16.dp),modifier=Modifier.fillMaxSize()){
        itemsIndexed(lines){n,line->
            val current=i==n
            val distance=abs(i-n)
            val resting=if(!sync)1f else if(distance<=1).69f else .49f
            val fade=animateFloatAsState(if(current)1f else resting,tween(duration),label="lyric emphasis")
            val content=if(!current||line.cues.isEmpty())AnnotatedString(line.words) else buildAnnotatedString{
                append(line.words)
                val cue=line.cues.getOrNull(word)
                val end=line.cues.getOrNull(word+1)?.index?:length
                if(cue!=null&&cue.index<end)addStyle(SpanStyle(color=accent,fontWeight=FontWeight.Black,textDecoration=androidx.compose.ui.text.style.TextDecoration.Underline),cue.index,end)
            }
            // Reserve the wrapped, enlarged line's height even when it is inactive.
            // Only the paint opacity interpolates, never the measured type size.
            val large=font*1.2f
            val normal=if(p.on("lyricBold")||mode=="Manga")FontWeight.SemiBold else FontWeight.Medium
            Box(Modifier.fillMaxWidth().then(if(current&&mode=="Manga")Modifier.border(2.dp,color)else Modifier)
                .clickable(enabled=sync){if(u.c.currentMediaItem?.mediaId==book.row.song){
                    u.c.seekTo((line.ms-book.row.offset).coerceAtLeast(0));u.sample();follow=!p.on("noScroll")
                }}.padding(horizontal=10.dp,vertical=spacing),contentAlignment=Alignment.Center){
                if(sync&&!current)Text(line.words,Modifier.fillMaxWidth().clearAndSetSemantics{}.drawWithContent{},
                    fontSize=large.sp,lineHeight=(large*1.25f).sp,fontWeight=FontWeight.ExtraBold,fontFamily=family,textAlign=align)
                val size=if(current)large else font.toFloat()
                Text(content,Modifier.fillMaxWidth().graphicsLayer{alpha=if(current)1f else minOf(fade.value,.72f).let{if(sync)it else 1f}},
                    textAlign=align,fontSize=size.sp,lineHeight=(size*1.25f).sp,fontFamily=family,
                    fontWeight=if(current)FontWeight.ExtraBold else normal,color=if(current)emphasis else color)
            }
        }
    }
    if(sync&&!follow&&!p.on("noScroll"))Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter){Pill("Return to current line",true){follow=true}}
}
@Composable fun FindLyrics(u:Ui,t:Track){
    val engine=u.app.lyrics;val scope=rememberCoroutineScope()
    var name by rememberSaveable(t.id){mutableStateOf(t.queryNames().first)}
    var artist by rememberSaveable(t.id){mutableStateOf(t.queryNames().second)}
    var album by rememberSaveable(t.id){mutableStateOf(t.album)}
    var hits by remember(t.id){mutableStateOf(listOf<Hit>())}
    var status by remember(t.id){mutableStateOf("")}
    var busy by remember(t.id){mutableStateOf(false)}
    var preview by remember(t.id){mutableStateOf(0L)}
    fun run(block:suspend ()->Unit){
        if(busy)return
        busy=true;status="Contacting LRCLIB…"
        scope.launch{try{block()}catch(e:CancellationException){throw e}catch(e:Exception){status=e.message?:"Provider unavailable"}finally{busy=false}}
    }
    LazyColumn(contentPadding=PaddingValues(16.dp)){
        item{
            PageTop(u,"Find lyrics")
            Note("Search LRCLIB for this track. Results are previews until selected.")
            OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Song")})
            OutlinedTextField(artist,{artist=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Artist")})
            OutlinedTextField(album,{album=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Album")})
            Strip{
                Pill("Search",true){run{
                    hits=withContext(Dispatchers.IO){engine.api.search(name,artist,album).map{t.rank(it)}.sortedByDescending{it.score}}
                    status=if(hits.isEmpty())"No matches · try fewer fields" else "${hits.size} results"
                }}
                Pill("Settings"){u.go("Lyrics settings")}
            }
            Note(status)
        }
        items(hits,key={it.id}){h->
            Column(Modifier.padding(vertical=10.dp)){
                Text(h.title,fontSize=18.sp);Note("${h.artist} · ${h.album} · ${(h.seconds*1000).toLong().clock()}")
                Note(listOfNotNull(if(h.synced!="")"Synced" else null,if(h.plain!="")"Plain" else null,if(h.instrumental)"Instrumental" else null).joinToString(" / ")+" · ${h.score}% match")
                Strip{
                    Pill("Preview"){preview=if(preview==h.id)0 else h.id}
                    Pill("Select",true){run{
                        val result=withContext(Dispatchers.IO){engine.choose(t,h)}
                        if(result.book!=null&&u.id==t.id){engine.reload(t.id,result.book.row.slot);u.nav.popBackStack()}else status=result.status
                    }}
                }
                if(preview==h.id)Note(h.plain.ifBlank{h.synced}.lines().take(5).joinToString("\n"))
            }
        }
    }
}
@Composable fun Editor(u:Ui,t:Track){
    val state by u.app.lyrics.state.collectAsStateWithLifecycle()
    val book=state.takeIf{it.id==t.id}?.book
    val scope=rememberCoroutineScope()
    val permitted=book==null||book.row.rights=="User authorized"
    val original=if(permitted)book?.raw.orEmpty() else ""
    var text by remember(t.id,original){mutableStateOf(original)}
    var index by remember(t.id){mutableIntStateOf(0)}
    val lines=remember(text){text.lines()}
    val parsed=remember(text){parseLyrics(text)}
    val active=parsed.activeAt(u.position)
    val time=remember{Regex("""^\[\d+:[0-9.:]+]""")}
    fun stamp(i:Int,value:Long){
        text=lines.toMutableList().apply{this[i]=lrcTime(value)+this[i].replaceFirst(time,"")}.joinToString("\n")
    }
    Column(Modifier.padding(14.dp)){
        PageTop(u,"Sync editor")
        Note(if(permitted)"Use your own authorized text. Tap Stamp at the start of each line." else "Protected sources are read-only. You may add your own authorized version.")
        OutlinedTextField(text,{text=it;index=0},Modifier.fillMaxWidth().heightIn(max=140.dp),label={Text("LRC or plain text")})
        Strip{
            Pill(if(u.playing)"Pause" else "Play"){u.c.togglePlay()}
            Pill("Stamp "+u.position.clock(),true){if(index in lines.indices){stamp(index,u.position);index=(index+1).coerceAtMost(lines.lastIndex)}}
            Pill("Reset"){text=original;index=0}
            Pill("Save"){if(text.isNotBlank())u.confirm("Save a local correction and replace any prior edited copy?"){
                scope.launch{
                    try{
                        val store=u.app.lyrics.store
                        withContext(Dispatchers.IO){store.save(t,listOf(Draft("edited",text,"Edited",permission="User authorized")),0,true)}
                        u.app.lyrics.reload(t.id,"edited");u.nav.popBackStack()
                    }catch(e:Exception){u.info(e.message?:"Cannot save")}
                }
            }}
        }
        if(active in parsed.indices)Note("Preview · "+parsed[active].words)
        LazyColumn{itemsIndexed(lines){i,line->
            Row(Modifier.fillMaxWidth().clickable{index=i}.background(if(i==index)fg.copy(.12f)else Color.Transparent).padding(6.dp),verticalAlignment=Alignment.CenterVertically){
                Text(line,Modifier.weight(1f));val ms=parseLyrics(line).firstOrNull()?.ms?:-1
                if(ms>=0){TextButton(onClick={stamp(i,ms-50)}){Text("−50")};TextButton(onClick={stamp(i,ms+50)}){Text("+50")}}
            }
        }}
    }
}
