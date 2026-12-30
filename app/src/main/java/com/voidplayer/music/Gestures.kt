package com.voidplayer.music

import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.layout.ContentScale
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

import androidx.compose.ui.layout.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

fun snapLyrics(position:Float,velocity:Float):Float {
    val projected=(position+velocity.coerceIn(-2.5f,2.5f)*.15f).coerceIn(0f,1f)
    return (projected*2).roundToInt()/2f
}
fun dismissDirection(x:Float,width:Float,v:Float,threshold:Float):Int=when{
    width<=0->0
    abs(v)>threshold->v.sign.toInt()
    abs(x)>width*.36f->x.sign.toInt()
    else->0
}

@Composable fun ImmersiveBars(active:Boolean){
    val view=LocalView.current
    DisposableEffect(active,view){
        val window=(view.context as? MainActivity)?.window
        val controller=window?.let{WindowCompat.getInsetsController(it,view)}
        val old=controller?.systemBarsBehavior
        if(active&&controller!=null){
            controller.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
        onDispose{if(active&&controller!=null){
            controller.show(WindowInsetsCompat.Type.navigationBars())
            if(old!=null)controller.systemBarsBehavior=old
        }}
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun Now(u:Ui,t:Track){
    val moves=motion.current
    val scope=rememberCoroutineScope()
    var anchor by rememberSaveable{mutableFloatStateOf(0f)}
    var extent by remember{mutableFloatStateOf(anchor)}
    var job by remember{mutableStateOf<Job?>(null)}
    fun settle(target:Float,velocity:Float=0f){
        job?.cancel()
        anchor=target
        if(!moves){extent=target;return}
        job=scope.launch{
            animate(extent,target,velocity.coerceIn(-4f,4f),spring(.88f,480f)){v,_->extent=v.coerceIn(0f,1f)}
            extent=target
        }
    }
    BackHandler(anchor>0f){settle(0f)}
    // Android still owns the bottom edge while the navigation bar is hidden.
    val guard=WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding().coerceAtLeast(26.dp)
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom=guard).clipToBounds()){
        val grip=48.dp
        val travel=with(LocalDensity.current){(maxHeight-grip).toPx().coerceAtLeast(1f)}
        val drag=Modifier.draggable(rememberDraggableState{dy->extent=(extent-dy/travel).coerceIn(0f,1f)},Orientation.Vertical,
            onDragStarted={job?.cancel()},onDragStopped={v->settle(snapLyrics(extent,-v/travel),-v/travel)})
        val showing by remember{derivedStateOf{extent>0f}}
        val full by remember{derivedStateOf{extent>.72f}}
        val tint=sky.current
        Box(Modifier.fillMaxSize().padding(bottom=grip)){
            NowContent(u,t,full){settle(1f)}
        }
        if(showing)Box(Modifier.fillMaxSize().graphicsLayer{alpha=extent*.42f}.background(Color.Black)
            .clickable(interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()},indication=null){settle(0f)}.then(drag))
        val shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp)
        Column(Modifier.fillMaxSize().offset{IntOffset(0,(travel*(1f-extent)).roundToInt())}.clip(shape)
            .background(if(showing)lerp(bg,tint,.09f) else Color.Transparent).then(if(showing)Modifier.lyricLight() else Modifier)){
            Box(Modifier.fillMaxWidth().height(grip).spot(7).then(drag).semantics{
                contentDescription="Lyrics";stateDescription=when(anchor){0f->"Closed";1f->"Expanded";else->"Preview"}
            }.clickable{settle(if(anchor==1f)0f else anchor+.5f)},contentAlignment=Alignment.Center){
                Box(Modifier.size(54.dp,5.dp).clip(CircleShape).background(fg.copy(.52f)))
            }
            if(showing)key(t.id){
                if(full)Lyrics(u,t,drag){settle(0f)}
                else Box(Modifier.fillMaxWidth().height((this@BoxWithConstraints.maxHeight-grip)*.5f).padding(horizontal=16.dp),contentAlignment=Alignment.Center){
                    val result by u.app.lyrics.state.collectAsStateWithLifecycle()
                    val state=result.takeIf{it.id==t.id}
                    val book=state?.book
                    if(book!=null)Reading(u,book,if(moves)180 else 0,prefs.current("lyricStyle","Classic Ink"))
                    else Column(horizontalAlignment=Alignment.CenterHorizontally){
                        Note(state?.status?.ifBlank{"No lyrics available"}?:"Opening lyrics…")
                        TextButton(onClick={settle(1f)}){Text("Manage lyrics")}
                    }
                }
            }
        }
    }
}

@Composable fun Dock(u:Ui,t:Track?,active:Boolean,tab:String,choose:(Int,String)->Unit){
    if(active)return
    val ms=if(motion.current)190 else 0
    // Keep the departing artwork only for the exit. Commands run at gesture release.
    val last=remember{mutableStateOf(t)}
    SideEffect{if(t!=null)last.value=t}
    AnimatedVisibility(t!=null,enter=expandVertically(tween(ms))+fadeIn(tween(ms)),
        exit=shrinkVertically(tween(ms))+fadeOut(tween(ms))){
        val track=t?:last.value
        if(track!=null)key(track.id){
            SwipeMini(u,track,t!=null){
                val c=u.c
                if(c.currentMediaItem?.mediaId==track.id){
                    u.playJob?.cancel()
                    u.app.service?.timer(0)
                    c.pause()
                    c.stop()
                    c.clearMediaItems()
                    u.sample()
                }
            }
        }
    }
    GlassTabs(tab,choose)
}
@Composable private fun SwipeMini(u:Ui,t:Track,visible:Boolean,dismiss:()->Unit){
    var x by remember{mutableFloatStateOf(0f)}
    var w by remember{mutableFloatStateOf(1f)}
    var job by remember{mutableStateOf<Job?>(null)}
    val moves=motion.current
    val scope=rememberCoroutineScope()
    val limit=with(LocalDensity.current){850.dp.toPx()}
    val action by rememberUpdatedState(dismiss)
    LaunchedEffect(visible){if(visible){job?.cancel();x=0f}}
    Box(Modifier.padding(horizontal=12.dp).onSizeChanged{w=it.width.toFloat()}
        .graphicsLayer{translationX=x;alpha=(1f-abs(x/w)).coerceIn(0f,1f)}
        .draggable(rememberDraggableState{x=(x+it).coerceIn(-w,w)},Orientation.Horizontal,enabled=visible,
            onDragStarted={job?.cancel()},onDragStopped={v->
                val dir=dismissDirection(x,w,v,limit)
                if(dir!=0)action()
                job=scope.launch{
                    if(moves)animate(x,w*dir,v,spring(.86f,640f)){value,_->x=value}
                    x=w*dir
                }
            }).clip(RoundedCornerShape(19.dp)).background(lerp(bg,sky.current,.16f))){
        Mini(u,t,visible)
    }
}

