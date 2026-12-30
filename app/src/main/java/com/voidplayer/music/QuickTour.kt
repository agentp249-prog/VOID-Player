package com.voidplayer.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

class Guide {
    var step by mutableIntStateOf(-1)
    var target by mutableStateOf<Rect?>(null)
}
val LocalGuide=compositionLocalOf<Guide?>{null}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun Modifier.spot(vararg steps:Int):Modifier{
    val guide=LocalGuide.current?:return this
    if(guide.step !in steps)return this
    val requester=remember{BringIntoViewRequester()}
    LaunchedEffect(guide.step){delay(240);requester.bringIntoView()}
    return bringIntoViewRequester(requester).onGloballyPositioned{
        if(it.isAttached&&guide.step in steps){
            val r=it.boundsInRoot()
            if(!r.isEmpty)guide.target=r
        }
    }
}

@Composable fun WelcomeFrame(body:@Composable ColumnScope.()->Unit){
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
        Column(Modifier.widthIn(max=520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=24.dp),
          horizontalAlignment=Alignment.CenterHorizontally){
            Brand(true)
            Text("THE ART OF SOUND",fontSize=11.sp,letterSpacing=3.sp,modifier=Modifier.padding(vertical=8.dp))
            Landscape(Modifier.fillMaxWidth().aspectRatio(2.75f),drift=true)
            Column(Modifier.fillMaxWidth().padding(horizontal=24.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                Heading("Your music, your way")
                Note("Play music on this device without an account. Sign in for optional backups. Google Drive asks for separate permission.")
                Spacer(Modifier.height(3.dp))
                body()
            }
        }
    }
}

fun Ui.enterPlayer()=app.change("intro" to "1","guide" to "1")

private val titles=listOf("Welcome to VØID","Your profile","Add your music","Find your way","Choose a track",
    "Open Now Playing","Dismiss the player","Read along","Likes and playlists","VØID Cloud","Make it yours","Ready to listen")
@Composable fun Guidance(guide:Guide,u:Ui,tab:String,current:Track?,choose:(String)->Unit){
    var step by rememberSaveable{mutableIntStateOf(0)}
    val empty=u.shelf.all.isEmpty()
    val app=u.app
    fun stop(){app.set("guide","")}
    BackHandler{if(step==0)stop() else step--}
    val destination=when(step){4,5,6,7,8->"Library";else->"Home"}
    LaunchedEffect(step,tab){
        if(guide.step!=step)guide.target=null
        guide.step=step
        if(tab!=destination){choose(destination);return@LaunchedEffect}
        withFrameNanos{}
        u.nav.popBackStack(tab,false)
        when(step){
            2->u.go("Storage")
            7->if(current!=null)u.go("Player")
        }
    }
    LaunchedEffect(current?.id,step){
        if(step==7&&current!=null&&tab=="Library"&&u.nav.currentDestination?.route=="Library")u.go("Player")
        if(current==null&&step in 5..7)guide.target=null
    }
    val hint=when(step){
        0->"This is your live Home screen. Try any highlighted control or choose Next. You can replay this guide in Settings."
        1->"Open your profile circle for sign-in, backups and listening history. Return here to continue."
        2->"Choose a folder or allow audio access. Your originals stay on your device. You can do this later."
        3->"Home shows recent music. Search finds songs and artists. Your Library holds albums, playlists and downloads."
        4->if(empty)"No tracks yet. Add files in Storage or connect Drive later. You can finish this tour without music." else "Tap a song to play it. The mini-player will appear above the tabs."
        5->if(current==null)"When a song is playing, tap the small player to open Now Playing." else "Tap the title or artwork to expand. Close Now Playing to keep listening."
        6->if(current==null)"A sideways swipe on the mini-player stops playback and clears the queue." else "Swipe the mini-player sideways only if you want to stop and clear this queue. Choose Next to keep listening."
        7->if(current==null)"Select a track to try lyrics, or continue. In Now Playing, the bottom handle opens the lyrics drawer." else "Drag the handle up for a preview or tap it twice for full lyrics. Tap a timed line to seek. Drag down to close."
        8->"Use the heart on the player to like a song. Choose Playlists here to create a collection or edit its order."
        9->"Open the cloud to connect your own Google Drive. Only upload music you have permission to store."
        10->"Open Settings → VØID Studio for themes and colours. Motion and Atmosphere controls the effects."
        else->"Your library is ready to explore. Open Settings → Replay tutorial if you need a refresher."
    }
    val target=guide.target.takeIf{step==guide.step&&step!=11}
    val accent=primary
    val fade=remember{Animatable(0f)}
    val move=motion.current
    LaunchedEffect(step,move){fade.snapTo(if(move)0f else 1f);if(move)fade.animateTo(1f,tween(170))}
    BoxWithConstraints(Modifier.fillMaxSize()){
        val height=constraints.maxHeight
        val above=target!=null&&target.center.y>height*.52f
        Canvas(Modifier.fillMaxSize().graphicsLayer{compositingStrategy=CompositingStrategy.Offscreen}){
            drawRect(Color.Black.copy(.54f*fade.value))
            if(target!=null){
                val rect=target.inflate(3.dp.toPx())
                drawRoundRect(Color.Transparent,rect.topLeft,rect.size,CornerRadius(16.dp.toPx()),blendMode=BlendMode.Clear)
                drawRoundRect(accent.copy(fade.value),rect.topLeft,rect.size,CornerRadius(16.dp.toPx()),style=Stroke(2.dp.toPx()))
            }
        }
        val maxCard=maxHeight*.49f
        Column(Modifier.align(if(above)Alignment.TopCenter else Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(14.dp).widthIn(max=490.dp)
            .fillMaxWidth().heightIn(max=maxCard.coerceAtLeast(140.dp)).clip(RoundedCornerShape(22.dp))
            .background(bg).border(1.dp,accent.copy(.45f),RoundedCornerShape(22.dp)).padding(horizontal=15.dp,vertical=6.dp)
            .semantics{paneTitle=titles[step]}){
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("${step+1} / 12",color=primary,fontSize=12.sp,fontWeight=FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                LinearProgressIndicator({(step+1)/12f},Modifier.weight(1f))
                TextButton(onClick={stop()}){Text("Skip")}
            }
            Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState())){
                Text(titles[step],fontFamily=script,fontWeight=FontWeight.Bold,fontSize=23.sp)
                Text(hint,fontSize=14.sp,lineHeight=20.sp,color=fg.copy(.87f))
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick={step--},enabled=step>0){Text("Back")}
                Button(onClick={if(step==11)stop() else step++}){Text(if(step==11)"Finish" else "Next")}
            }
        }
        if(target!=null)Canvas(Modifier.fillMaxSize()){
            val x=target.center.x
            val y=if(above)target.top-9.dp.toPx() else target.bottom+9.dp.toPx()
            val d=if(above)-1 else 1
            val length=8.dp.toPx()
            drawPath(Path().apply{moveTo(x,y);lineTo(x-length,y+d*length);lineTo(x+length,y+d*length);close()},accent)
        }
    }
}

