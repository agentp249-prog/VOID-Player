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

@Composable fun NowContent(u:Ui,t:Track,covered:Boolean,openLyrics:()->Unit){
    val p=prefs.current
    val c=u.c
    val layout=p("layout",layouts[0])
    val vinyl=layout=="Vinyl Ink"
    val pure=layout=="Pure Void"
    val moon=layout=="Moonlight"
    val spin=if(!covered&&vinyl&&u.playing&&motion.current)rememberInfiniteTransition(label="vinyl").animateFloat(0f,360f,infiniteRepeatable(tween(22000,easing=LinearEasing)),label="turn") else null
    val moving=motion.current
    val screen=LocalConfiguration.current
    val compact=screen.screenHeightDp<680||screen.screenWidthDp<345
    val coverSize=if(compact)(screen.screenHeightDp-425).coerceIn(124,245).dp else (screen.screenHeightDp*.39f).coerceIn(175f,390f).dp
    val accent=primary
    val revision=u.revision
    var timer by rememberSaveable{mutableStateOf(false)}
    Box(Modifier.fillMaxSize()){
        if(moon&&!p.on("performance"))Landscape(Modifier.fillMaxWidth().height(380.dp).alpha(.5f))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=if(compact)12.dp else 20.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(onClick={u.nav.popBackStack()}){Text("↓ Close")}
                Text("NOW PLAYING",letterSpacing=2.sp,fontSize=11.sp,color=highlight)
                TextButton(onClick={u.detail=t}){Text("Info")}
            }
            Spacer(Modifier.height(if(compact)3.dp else 12.dp))
            Box(Modifier.widthIn(max=coverSize).fillMaxWidth(if(moon).86f else 1f).aspectRatio(1f).pointerInput(t){
                var delta=Offset.Zero
                detectDragGestures(onDragStart={delta=Offset.Zero},onDragEnd={
                    when{delta.y< -120&&abs(delta.y)>abs(delta.x)->openLyrics();delta.y>120->u.nav.popBackStack();delta.x< -100->c.seekToNext();delta.x>100->c.seekToPrevious()}
                }){change,amount->change.consume();delta+=amount}
            }.then(if(layout=="Manga Panel")Modifier.border(5.dp,fg).padding(10.dp).border(2.dp,fg).padding(4.dp)else Modifier),contentAlignment=Alignment.Center){
                if(vinyl){
                    Canvas(Modifier.fillMaxSize()){
                        drawCircle(Color(0xff141414))
                        repeat(39){drawCircle(Color.White.copy(.14f),size.width*(.23f+it*.0066f),style=Stroke(1f))}
                        drawArc(accent,-90f,360f*(u.position.toFloat()/u.duration.coerceAtLeast(1)).coerceIn(0f,1f),false,style=Stroke(6f))}
                }
                Crossfade(t,Modifier.fillMaxSize(if(vinyl).53f else 1f).expandFrom(u,"mini","Player").graphicsLayer{rotationZ=spin?.value?:0f},animationSpec=tween(if(moving)145 else 0),label="cover"){art->Cover(art,Modifier.fillMaxSize(),vinyl)}
                if(vinyl)Box(Modifier.size(16.dp).background(bg,CircleShape))
            }
            Spacer(Modifier.height(if(compact)8.dp else 18.dp))
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text(t.title,fontSize=if(compact)21.sp else 25.sp,lineHeight=if(compact)24.sp else 29.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                    Text(listOf(t.artist,t.album).filter{it.isNotBlank()}.joinToString("  /  ").ifBlank{"Unknown artist"},
                        fontSize=14.sp,color=fg.copy(.76f),maxLines=if(compact)1 else 2,overflow=TextOverflow.Ellipsis)
                }
                Favorite(u,t)
            }
            if(!covered)key(t.id){Timeline(u,t)} else Spacer(Modifier.height(76.dp))
            key(revision){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick={c.shuffleModeEnabled=!c.shuffleModeEnabled},Modifier.weight(1f).semantics{contentDescription="Shuffle";stateDescription=if(c.shuffleModeEnabled)"On" else "Off"},contentPadding=PaddingValues(0.dp)){Text(if(compact)"Mix" else "Shuffle",maxLines=1,fontSize=12.sp,color=if(c.shuffleModeEnabled)primary else fg.copy(.72f),fontWeight=if(c.shuffleModeEnabled)FontWeight.Bold else FontWeight.Normal)}
                    Transport(c,u.playing,true)
                    TextButton(onClick={c.repeatMode=(c.repeatMode+1)%3},Modifier.weight(1f).semantics{contentDescription="Repeat";stateDescription=listOf("Off","One","All")[c.repeatMode]},contentPadding=PaddingValues(0.dp)){
                        Text(listOf(if(compact)"Off" else "Repeat","One","All")[c.repeatMode],fontSize=12.sp,maxLines=1,color=if(c.repeatMode==0)fg.copy(.72f) else primary)
                    }
                }}
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                TextButton(onClick={u.go("Queue")}){Text("Queue")}
                TextButton(onClick={u.go("Audio Lab")}){Text("EQ")}
                TextButton(onClick={timer=!timer}){Text("Sleep")}
            }
            val service=u.app.service
            if(timer&&service!=null){
                val left=(service.deadline-SystemClock.elapsedRealtime()).coerceAtLeast(0)
                Strip{
                    if(service.after||left>0)Pill(if(service.after)"Cancel stop" else "Cancel · "+left.clock(),true){service.timer(0)}
                    else{Note("Sleep");Pill("End of track"){service.timer(-1)};listOf(10,20,30,60,90).forEach{Pill("$it min"){service.timer(it)}}}
                }}

            if(!covered&&!pure&&p("visual","Off")!="Off")Visualizer(u)
            Spacer(Modifier.height(22.dp))
        }
    }
}
@Composable fun Queue(u:Ui){
    val c=u.c
    val ids=remember(u.revision){c.ids()}
    val s=u.shelf
    LazyColumn(contentPadding=PaddingValues(16.dp)){
        item{Pill("← Back"){u.nav.popBackStack()};Heading("Play queue",true)
            if(ids.isNotEmpty())Strip{Pill("Save playlist",true){u.newList(ids)};Pill("Shuffle",c.shuffleModeEnabled){c.shuffleModeEnabled=!c.shuffleModeEnabled};Pill("Clear"){u.confirm("Clear queue?"){c.clearMediaItems();u.nav.popBackStack()}}}
            Note("Drag the handle to reorder. Swipe a row to remove it.")}
        itemsIndexed(ids){i,id->
            val px=LocalDensity.current.density
            var swipe by remember(ids,i){mutableFloatStateOf(0f)}
            Row(Modifier.fillMaxWidth().height(76.dp).offset{IntOffset(swipe.roundToInt(),0)}.draggable(rememberDraggableState{swipe+=it},Orientation.Horizontal,onDragStopped={v->
                if((abs(swipe)>110f*px||abs(v)>1050f*px)&&i<c.mediaItemCount&&c.getMediaItemAt(i).mediaId==id)c.removeMediaItem(i)
                swipe=0f
            }).background(if(i==c.currentMediaItemIndex)fg.copy(.12f) else Color.Transparent),verticalAlignment=Alignment.CenterVertically){
                var drag by remember{mutableFloatStateOf(0f)}
                Text("☰",Modifier.offset(y=drag.dp).pointerInput(ids){detectDragGesturesAfterLongPress(onDragEnd={
                        val target=(i+(drag/76).roundToInt()).coerceIn(ids.indices);drag=0f;c.moveMediaItem(i,target)
                    },onDragCancel={drag=0f}){change,d->change.consume();drag+=d.y/density}}.padding(14.dp))
                Column(Modifier.weight(1f).clickable{c.seekToDefaultPosition(i);c.prepare();c.play()}){s.byId[id]?.let{Titles(it)}?:Note("Unavailable")}
                if(i>0)TextButton(onClick={c.moveMediaItem(i,i-1)}){Text("↑")}
                TextButton(onClick={c.removeMediaItem(i)}){Text("×")}
            }
        }
    }
}
@Composable fun Visualizer(u:Ui){
    if(!motion.current){Note("Visualizers pause while motion is reduced.");return}
    val engine=u.app.dsp;val mode=prefs.current("visual","Off")
    val f=fg
    var data by remember{mutableStateOf(FloatArray(0))}
    LifecycleResumeEffect(u.playing,mode){
        val job=if(u.playing&&mode!="Off")u.app.scope.launch{engine.capture=true;while(isActive){data=engine.wave;delay(50)}}else null
        onPauseOrDispose{job?.cancel();engine.capture=false}
    }
    if(!u.playing||data.isEmpty()){Note("Play PCM audio to see the signal.");return}
    val signalPath=remember{Path()}
    Canvas(Modifier.fillMaxWidth().height(150.dp)){
        if(mode in listOf("Ink Wave","Audio Waveform","Flowing Ink")){
            val path=signalPath.apply{reset()}
            data.forEachIndexed{i,v->val x=i*size.width/data.size;val y=center.y*(1+v)
                if(i==0)path.moveTo(x,y)else path.lineTo(x,y)}
            drawPath(path,f,style=Stroke(if(mode=="Ink Wave")5f else 2f))
            if(mode=="Flowing Ink"){path.lineTo(size.width,size.height);path.lineTo(0f,size.height);drawPath(path,f.copy(.2f))}
        }else{
            val bins=spectrum(data)
            val r=size.height*.22f
            if(mode=="Moonlight Pulse")drawCircle(f,r*(1+data.maxOf{abs(it)}))
            else bins.forEachIndexed{i,v->
                if(mode=="Frequency Bars"){val w=size.width/32;drawRect(f,Offset(i*w,size.height*(1-v)),Size(w*.68f,size.height*v))}
                else rotate(i*360f/32){val base=if(mode=="Manga Pulse")size.height*.48f else r
                    drawLine(f,Offset(center.x,center.y-base),Offset(center.x,center.y-base+(if(mode=="Manga Pulse")1 else -1)*v*r),if(mode=="Enso Spectrum")8f else 3f)}
            }
        }
    }
}
val visuals=listOf("Off","Ink Wave","Enso Spectrum","Frequency Bars","Circular Spectrum","Manga Pulse","Audio Waveform","Flowing Ink","Moonlight Pulse")
@Composable fun Adjust(name:String,value:Int,min:Int,max:Int,unit:String="",set:(Int)->Unit){
    var local by remember{mutableStateOf<Int?>(null)}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(name,Modifier.width(88.dp),fontSize=13.sp)
        Slider((local?:value).toFloat().coerceIn(min.toFloat(),max.toFloat()),{local=it.roundToInt();set(it.roundToInt())},Modifier.weight(1f).semantics{contentDescription=name},valueRange=min.toFloat()..max.toFloat(),onValueChangeFinished={local=null})
        Text("${local?:value}$unit",Modifier.width(60.dp),textAlign=TextAlign.End,fontSize=13.sp)
    }
}
@Composable fun Lab(u:Ui){
    val p=prefs.current;val app=u.app;val bands=levels(p)
    val f=fg
    Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)){
        Heading("VØID Sound Lab",true)
        Note("Use the low bands for bass. Virtualization and crossfade are unavailable on this playback path.")
        Note("TEN-BAND PARAMETRIC EQ   /   PCM 16")
        Strip{Pill(if(p.on("eq"))"EQ on" else "Enable EQ",p.on("eq")){app.toggle("eq")}
            Pill("Reset"){app.change("bands" to "","gain" to "","balance" to "","preset" to "Flat")}}
        Canvas(Modifier.fillMaxWidth().height(104.dp)){
            repeat(5){drawLine(f.copy(.18f),Offset(0f,size.height*it/4),Offset(size.width,size.height*it/4))}
            fun point(i:Int)=Offset(8+(size.width-16)*i/9,center.y*(1-bands[i]/10f))
            bands.indices.forEach{i->if(i>0)drawLine(f,point(i-1),point(i),3f);drawCircle(f,6f,point(i))}
        }
        val custom=p.keys.filter{it.startsWith("preset:")}
        val name=p("preset","Flat")
        Options(presets.keys.toList()+custom,name){app.change("bands" to (presets[it]?:p(it)),"preset" to it,"eq" to "1")}
        Strip{Pill("Save preset"){u.ask("Preset name"){if(it!=""&&"preset:$it" !in p)app.change("preset:$it" to bands.joinToString(","),"preset" to "preset:$it")else u.info("Choose a unique name")}}
            if(name in custom){Pill("Rename"){u.ask("Name",name.label()){if(it.isNotBlank()&&"preset:$it" !in p)app.change(name to "","preset:$it" to p(name),"preset" to "preset:$it")}}
                Pill("Delete"){app.change(name to "","preset" to "Custom")}}}
        Note("Positive boosts reserve headroom. Bands above half the source sample rate are bypassed.")
        frequencies.forEachIndexed{i,hz->
            Adjust("$hz Hz",bands[i],-9,9," dB"){v->app.change("bands" to bands.toMutableList().apply{set(i,v)}.joinToString(","),"preset" to "Custom","eq" to "1")}
        }
        Adjust("Preamp",p.num("gain"),-18,3," dB"){app.change("gain" to "$it","eq" to "1")}
        Adjust("Balance",p.num("balance"),-100,100){app.change("balance" to "$it","eq" to "1")}
        Heading("Playback")
        Adjust("Speed",p.num("speed",100),50,200,"%"){app.set("speed","$it")}
        Adjust("Pitch",p.num("pitch",100),50,150,"%"){app.set("pitch","$it")}
        Pill("Normal speed & pitch"){app.change("pitch" to "","speed" to "")}
        Heading("Live signal")
        Options(visuals,p("visual","Off")){app.set("visual",it)}
        if(p("visual","Off")!="Off")Visualizer(u)
        Note("Live PCM signal from the player. Crossfade, spatialization and ReplayGain are unavailable.")
    }
}
