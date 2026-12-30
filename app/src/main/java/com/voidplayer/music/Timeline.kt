package com.voidplayer.music

import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.*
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
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.*

import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.lifecycle.repeatOnLifecycle

fun seekMillis(fraction:Float,total:Long):Long =
    if(!fraction.isFinite()||total<=0)0 else (fraction.coerceIn(0f,1f).toDouble()*total).roundToLong()

fun Playback.project(now:Long):Long {
    val elapsed=if(playing)(now-sampled).coerceIn(0L,240L) else 0
    return (position+(elapsed*speed).toLong()).coerceIn(0L,duration.coerceAtLeast(0))
}

@Composable fun Timeline(u:Ui,t:Track,showSpeed:Boolean=false){
    val p=prefs.current
    val total=if(u.id==t.id)u.duration else 0L
    val view=LocalView.current
    val color=highlight.against(bg)
    val rail=fg.copy(.23f)
    val fancy=!p.on("classic") && !p.on("performance")
    val moves=motion.current
    val haptic=p.on("haptic")
    var drag by remember(t.id){mutableFloatStateOf(-1f)}
    val seconds by remember(u,t.id,total){derivedStateOf{(if(drag>=0)seekMillis(drag,total) else u.position.coerceIn(0,total))/1000}}
    val progress by remember(u,total){derivedStateOf{if(total>0)((u.position*1000.0/total).toInt().coerceIn(0,1000)/1000f) else 0f}}
    fun commit(f:Float){
        if(total<=0||u.c.currentMediaItem?.mediaId!=t.id||!u.c.isCurrentMediaItemSeekable)return
        u.c.seekTo(seekMillis(f,total));u.sample()
        if(haptic)view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }
    val active=u.playing && moves && total>0 && drag<0
    val amplitude=animateFloatAsState(if(u.playing&&moves&&fancy)1f else 0f,tween(if(moves)240 else 0),label="wave height")
    val clock=remember(t.id){mutableLongStateOf(0)}
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active,lifecycle){
        if(active)lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED){
            while(isActive)withFrameNanos{clock.longValue=SystemClock.elapsedRealtime()}
        }
    }
    val curve=remember{Path()}
    val wave=remember{FloatArray(360){n->
        val angle=n*PI.toFloat()/180
        .75f*sin(angle)+.25f*sin(2*angle)
    }}
    val thumb=androidx.compose.animation.core.animateFloatAsState(if(drag>=0)9f else 6f,if(moves)androidx.compose.animation.core.spring(.54f,530f) else androidx.compose.animation.core.snap(),label="thumb")
    val stroke=remember(fancy,LocalDensity.current.density){with(view.resources.displayMetrics){
        Stroke((if(fancy)2.6f else 4f)*density,cap=StrokeCap.Round,join=StrokeJoin.Bevel)
    }}
    Canvas(Modifier.fillMaxWidth().height(48.dp).graphicsLayer{}.semantics{
        contentDescription="Seek in "+t.title
        progressBarRangeInfo=ProgressBarRangeInfo(progress,0f..1f)
        if(total>0)setProgress{commit(it);true}else disabled()
    }.pointerInput(t.id,total,haptic){
        if(total>0)awaitEachGesture{
            val down=awaitFirstDown()
            val pad=10.dp.toPx()
            fun fraction(x:Float)=((x-pad)/max(1f,size.width-2*pad)).coerceIn(0f,1f)
            down.consume()
            drag=fraction(down.position.x)
            try{
                while(true){
                    val event=awaitPointerEvent()
                    val change=event.changes.firstOrNull{it.id==down.id}?:break
                    if(change.isConsumed||event.changes.size!=1)break
                    drag=fraction(change.position.x)
                    val up=change.changedToUpIgnoreConsumed()
                    change.consume()
                    if(up){commit(drag);break}
                }
            }finally{drag=-1f}
        }
    }){
        val anchor=u.snapshot()
        val now=clock.longValue
        val f=if(drag>=0)drag else if(anchor.id!=t.id||total<=0)0f else
            (if(active)anchor.project(now) else anchor.position).toFloat().div(total).coerceIn(0f,1f)
        val start=10.dp.toPx();val span=max(1f,size.width-2*start)
        val end=start+span*f;val y=center.y
        val weight=if(fancy)2.6.dp.toPx() else 4.dp.toPx()
        val amp=amplitude.value*6.dp.toPx()
        if(end<start+span)drawLine(rail,Offset(end,y),Offset(start+span,y),weight,StrokeCap.Round)
        if(f>0){
            curve.reset();curve.moveTo(start,y)
            if(amp>.1f&&drag<0){
                val phase=(now%1800/5).toInt()
                val step=span/80f
                for(i in 1..80){
                    val x=start+i*step
                    if(x>=end)break
                    val fade=min(1f,min(x-start,end-x)/(step*4))
                    curve.lineTo(x,y+amp*fade*wave[(360+i*32-phase)%360])
                }
            }
            curve.lineTo(end,y)
            if(fancy)drawLine(color.copy(.09f),Offset(start,y),Offset(end,y),weight*2.4f,StrokeCap.Round)
            drawPath(curve,color,style=stroke)
        }
        if(fancy){
            drawCircle(color.copy(.08f),12.dp.toPx(),Offset(end,y))
            drawCircle(color.copy(.20f),9.dp.toPx(),Offset(end,y))
        }
        drawCircle(color,thumb.value.dp.toPx(),Offset(end,y))
    }
    Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),horizontalArrangement=Arrangement.SpaceBetween){
        Note((seconds*1000).clock())
        if(showSpeed)Note("×"+u.speed)
        Note(if(total>0)"−"+(total-seconds*1000).coerceAtLeast(0L).clock() else "–:––")
    }
}


