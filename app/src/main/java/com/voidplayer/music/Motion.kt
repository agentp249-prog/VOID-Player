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
import androidx.compose.foundation.selection.selectable
import androidx.core.graphics.drawable.toBitmap

private val lightLevel=compositionLocalOf<State<Float>>{mutableFloatStateOf(0f)}
@Composable fun Modifier.lyricLight():Modifier{
    val power=lightLevel.current
    val tint=sky.current
    if(prefs.current.themeName()=="AMOLED")return this
    return drawWithCache{
        val brush=Brush.radialGradient(listOf(tint.copy(.22f),Color.Transparent),Offset(size.width*.75f,size.height*.15f),size.maxDimension*.8f)
        onDrawBehind{drawRect(brush,alpha=.35f+power.value*.64f)}
    }
}
val sky=compositionLocalOf{Color.Gray}
private fun Prefs.enabled(id:String,default:Boolean=true)=this[id]?.let{it=="1"}?:default
@Composable fun MotionSettings(u:Ui){
    val p=prefs.current
    val mode=p("motionMode","Balanced")
    listOf("Off","Minimal","Balanced","Immersive").chunked(2).forEach{pair->
        Row(Modifier.fillMaxWidth().padding(vertical=3.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            pair.forEach{name->
                val selected=mode==name
                Box(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(if(selected)primary else fg.copy(.08f))
                    .clickable{u.app.set("motionMode",name)}.padding(vertical=12.dp),contentAlignment=Alignment.Center){
                    Text(name,color=if(selected)primary.readable() else fg)
                }
            }
        }
    }
    Note("Balanced is recommended. Immersive uses the playing audio to animate the background. Reduced motion and power saving take priority.")
    for((id,label) in listOf("ambient" to "Background animation","stars" to "Particles","react" to "Audio reactivity","ripples" to "Touch ripples","depth" to "Parallax","glass" to "Glass effects","haptic" to "Haptic feedback")){
        val checked=p.enabled(id,when(id){"react"->mode=="Immersive";"haptic"->false;else->true})
        SwitchLine(label,checked){u.app.set(id,if(checked)"0" else "1")}
    }
    SwitchLine("Reduce motion",p.on("reduce")){u.app.toggle("reduce")}
    Heading("Graphics quality")
    Options(listOf("Low","Balanced","High","Ultra"),p("quality","Balanced")){u.app.set("quality",it)}
    Note("Effects scale down during sustained slow frames. Audio and touch input keep their own timing.")
    Adjust("Particle density",p.num("density",75),0,100,"%"){u.app.set("density","$it")}
    Adjust("Motion intensity",p.num("intensity",65),0,100,"%"){u.app.set("intensity","$it")}
}

private suspend fun albumColor(app:Ink,path:String):Color?=withContext(Dispatchers.IO){
    if(path.isBlank())return@withContext null
    try{
        val req=coil.request.ImageRequest.Builder(app).data(path).size(32).allowHardware(false).build()
        val bitmap=coil.Coil.imageLoader(app).execute(req).drawable?.toBitmap(24,24)?:return@withContext null
        var r=0f;var g=0f;var b=0f;var total=0f
        for(y in 0..23)for(x in 0..23){
            val c=Color(bitmap.getPixel(x,y))
            val weight=(maxOf(c.red,c.green,c.blue)-minOf(c.red,c.green,c.blue))*c.alpha
            r+=c.red*weight;g+=c.green*weight;b+=c.blue*weight;total+=weight
        }
        if(total<8f)null else Color(r/total,g/total,b/total)
    }catch(e:CancellationException){throw e}catch(_:Exception){null}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Atmosphere(u:Ui,t:Track?,page:String?,body:@Composable ()->Unit){
    val p=prefs.current
    val mode=p("motionMode","Balanced")
    val move=motion.current
    val rich=move&&mode!="Minimal"
    val lowRam=remember{u.app.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice}
    val requested=listOf("Low","Balanced","High","Ultra").indexOf(p("quality","Balanced")).coerceIn(0,if(lowRam)1 else 3)
    var quality by remember(requested){mutableIntStateOf(requested)}
    val path=t?.let{p("art"+it.album.ifBlank{it.id},it.art)}.orEmpty()
    val hue by produceState<Color?>(null,path){
        value=null
        if(path.isNotBlank()){
            delay(60)
            value=albumColor(u.app,path)
        }
    }
    val tint by animateColorAsState(lerp(highlight,hue?:primary,if(page=="Player").75f else .55f),tween(if(move)580 else 0),label="album light")
    val fx=rich&&p.enabled("ambient")
    val level=animateFloatAsState(if(fx&&u.playing)1f else 0f,tween(if(fx)800 else 0),label="energy")
    val shift=when(page){"Search"->.76f;"Library"->.54f;"Player"->.46f;else->.2f}
    var awake by remember{mutableStateOf(false)}
    val react=fx&&p.enabled("react",mode=="Immersive")&&u.playing
    val dsp=u.app.dsp
    LifecycleResumeEffect(react){
        awake=true;dsp.reactive=react
        onPauseOrDispose{awake=false;dsp.reactive=false}
    }
    val pulse=remember{mutableFloatStateOf(0f)}
    val drift=remember{mutableFloatStateOf(0f)}
    LaunchedEffect(awake,fx,u.playing,react,requested){
        var slow=0;var frames=0;var lastRender=0L;var smoothWindows=0
        if(awake&&fx&&u.playing){
            var previous=0L
            var sample=0L
            while(isActive)withFrameMillis{time->
                if(previous!=0L){
                    if(time-previous>24L)slow++
                    if(++frames>=90){
                        if(slow>18){quality=(quality-1).coerceAtLeast(0);smoothWindows=0}
                        else if(slow<3&&++smoothWindows>=4){quality=(quality+1).coerceAtMost(requested);smoothWindows=0}
                        else if(slow>=3)smoothWindows=0
                        slow=0;frames=0
                    }
                }
                val period=when(quality){0->45;1->30;2->14;else->0}
                if(time-lastRender>=period){
                    drift.floatValue+=((time-lastRender).coerceAtMost(70))*.00032f
                    lastRender=time
                }
                previous=time
                if(react&&time-sample>=65){
                    val peak=dsp.peak
                    pulse.floatValue=pulse.floatValue*.68f+peak.coerceAtMost(1f)*.32f
                    sample=time
                }
            }
        }else pulse.floatValue=0f
    }
    val stars=fx&&p.enabled("stars")
    val particles=(intArrayOf(6,14,24,40)[quality]*p.num("density",75).coerceIn(0,100)/100).let{if(mode=="Immersive")it else it/2}
    val strength=p.num("intensity",65).coerceIn(0,100)/65f
    val depth=p.enabled("depth")
    val base=bg
    val dark=base.luminance()<.18f
    val luminosity=remember{derivedStateOf{level.value*.4f+pulse.floatValue*.6f}}
    CompositionLocalProvider(lightLevel provides luminosity,sky provides tint,LocalRippleConfiguration provides if(p.enabled("ripples")&&move)RippleConfiguration() else null){
        Box(Modifier.fillMaxSize().background(base)){
            if(p.themeName()!="AMOLED")Box(Modifier.matchParentSize().graphicsLayer{}.drawWithCache{
                val radius=size.maxDimension*(if(quality==0).57f else .70f)
                val brush=Brush.radialGradient(listOf(tint.copy(if(dark).23f else .12f),tint.copy(0f)),Offset.Zero,radius)
                onDrawBehind{
                    val power=level.value
                    val phase=drift.floatValue
                    val dx=if(depth)sin(phase)*.1f*power*strength else 0f
                    val dy=cos(phase)*.08f*power*strength
                    translate(size.width*(shift+dx),size.height*(.18f+dy)){
                        drawCircle(brush,radius,Offset.Zero,alpha=.52f+power*.28f+pulse.floatValue*.2f)
                    }
                    translate(size.width*(1-shift-dx),size.height*(1f-dy)){
                        drawCircle(brush,radius,Offset.Zero,alpha=.68f)
                    }
                    if(stars&&power>.01f)repeat(particles){i->
                        drawCircle(tint.copy(.24f*power),1.dp.toPx(),Offset(size.width*((i*41%97)/97f+dx*.2f),size.height*((i*23%89)/89f+dy*.4f)))
                    }
                }
            })
            body()
        }
    }
}

@Composable fun GlassTabs(tab:String,choose:(Int,String)->Unit){
    val p=prefs.current
    val glass=p.enabled("glass")
    val index=tabs.indexOf(tab).toFloat()
    val shape=RoundedCornerShape(32.dp)
    val base=bg
    val tint=sky.current
    val edge=fg.copy(.19f)
    Box(Modifier.padding(horizontal=14.dp,vertical=8.dp).fillMaxWidth().height(64.dp).shadow(if(glass)3.dp else 0.dp,shape)
        .clip(shape).background(if(glass)base.copy(p.num("glassOpacity",67).coerceIn(45,95)/100f) else base).border(1.dp,edge,shape)){
        if(glass)Box(Modifier.matchParentSize()
            .background(Brush.linearGradient(listOf(tint.copy(.24f),base.copy(.35f),tint.copy(.13f)))))
        Row(Modifier.spot(3).fillMaxSize().padding(5.dp).drawBehind{
            val w=size.width/3
            drawRoundRect(tint.copy(.24f),Offset(index*w,0f),Size(w,size.height),CornerRadius(size.height/2))
        }){
            tabs.forEachIndexed{i,name->
                val selected=tab==name
                val color=if(selected)primary.against(lerp(base,tint,.31f)) else fg.copy(.82f)
                Column(Modifier.weight(1f).fillMaxHeight().clip(shape).selectable(selected,interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()},indication=null,role=androidx.compose.ui.semantics.Role.Tab){choose(i,name)},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Icon(painterResource(listOf(R.drawable.ic_house,R.drawable.ic_search,R.drawable.ic_library)[i]),null,Modifier.size(23.dp),tint=color)
                    Text(if(i==2)"Your Library" else name,color=color,fontSize=12.sp,maxLines=1)
                }
            }
        }
    }
}

fun Modifier.origin(u:Ui,key:String)=onGloballyPositioned{u.origins[key]=it.boundsInRoot()}
@Composable fun Modifier.expandFrom(u:Ui,key:String,route:String):Modifier{
    if(!motion.current||prefs.current("motionMode","Balanced")=="Minimal")return this
    val src=remember(key){u.origins[key]}
    val target=remember(key){mutableStateOf<Rect?>(null)}
    val page by u.nav.currentBackStackEntryAsState()
    val open=page?.destination?.route?.startsWith(route)==true
    val q=remember(key){Animatable(0f)}
    LaunchedEffect(open){q.animateTo(if(open)1f else 0f,tween(if(open)330 else 125))}
    return this.onGloballyPositioned{target.value=Rect(it.positionInRoot(),it.size.toSize())}.graphicsLayer{
        val dest=target.value
        val k=1f-q.value
        if(src!=null&&dest!=null&&src.width>0&&dest.width>0&&dest.height>0){
            translationX=(src.center.x-dest.center.x)*k
            translationY=(src.center.y-dest.center.y)*k
            scaleX=1+(src.width/dest.width-1)*k
            scaleY=1+(src.height/dest.height-1)*k
        }else{scaleX=1-.26f*k;scaleY=scaleX}
    }
}
@Composable fun ListArt(u:Ui,name:String,large:Boolean,home:Boolean=false){
    val p=prefs.current
    val path=p("cover"+name)
    val mod=if(large)Modifier.fillMaxWidth().height(142.dp).expandFrom(u,name,"Collection")
        else (if(home)Modifier.fillMaxWidth().height(76.dp) else Modifier.size(66.dp,54.dp)).origin(u,name)
    Box(mod.clip(RoundedCornerShape(12.dp))){
        if(path.startsWith("content:"))coil.compose.AsyncImage(path,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        else Landscape(Modifier.fillMaxSize(),p.num("cover"+name,name.length%3))
    }
}
@Composable fun Panel(index:Int,body:@Composable ()->Unit){
    val moving=motion.current
    val q=remember{Animatable(if(moving)0f else 1f)}
    LaunchedEffect(moving){if(moving)q.animateTo(1f,tween(220,index.coerceAtMost(6)*24)) else q.snapTo(1f)}
    Box(Modifier.padding(vertical=3.dp).graphicsLayer{translationX=(1-q.value)*50.dp.toPx();alpha=.55f+.45f*q.value}.clip(RoundedCornerShape(16.dp)).background(sky.current.copy(.08f))){body()}
}
@Composable fun Favorite(u:Ui,t:Track,compact:Boolean=false){
    val liked=prefs.current.on("fav"+t.id)
    val q=remember(t.id){Animatable(1f)}
    val scope=rememberCoroutineScope()
    val tint=highlight
    val burst=motion.current&&prefs.current.enabled("stars")
    Box(Modifier.drawBehind{
        if(q.value<1f)repeat(8){i->
            val angle=i*PI/4
            drawCircle(tint.copy(1-q.value),2.dp.toPx(),center+Offset(cos(angle).toFloat(),sin(angle).toFloat())*(14+22*q.value).dp.toPx())
        }
    }){
        IconToggleButton(checked=liked,onCheckedChange={checked->
            u.app.set("fav"+t.id,if(checked)"1" else "")
            if(burst&&checked)scope.launch{q.snapTo(0f);q.animateTo(1f,tween(370))}
        },modifier=Modifier.semantics{contentDescription=if(liked)"Unlike" else "Like"}){
            Icon(painterResource(if(liked)R.drawable.ic_heart_filled else R.drawable.ic_heart),null,
                Modifier.size(if(compact)22.dp else 28.dp),tint=if(liked)tint else fg.copy(.86f))
        }
    }
}
