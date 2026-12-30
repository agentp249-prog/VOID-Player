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

val layouts=listOf("Classic Ink","Ancient Scroll","Moonlight","Manga Panel","Vinyl Ink","Pure Void")
val ink get()= Color(0xff080808)
val paper get()=Color(0xfff2efe6)
val fg @Composable get()=MaterialTheme.colorScheme.onBackground
val bg @Composable get()=MaterialTheme.colorScheme.background
val script=FontFamily(Font(R.font.scroll))
val prefs=compositionLocalOf<Prefs>{emptyMap()}
val motion=compositionLocalOf{true}
val style=compositionLocalOf{"Black Ink"}
@Composable fun Phase(ms:Int):Float{
    if(!motion.current)return 0f
    val phase by rememberInfiniteTransition(label="ink").animateFloat(0f,1f,infiniteRepeatable(tween(ms, easing=LinearEasing)),label="drift")
    return phase
}
private val landscapes=android.util.LruCache<Triple<Color,Color,Int>,ImageBitmap>(6)
@Composable fun Landscape(mod:Modifier=Modifier,variant:Int=prefs.current.num("scene"),drift:Boolean=false){
    val colors=prefs.current.resolve(isSystemInDarkTheme());val f=colors.accent;val b=colors.canvas
    val shift=if(drift)sin(Phase(28000)*2*PI).toFloat()*8 else 0f
    val paletteKey=Triple(f,b,variant)
    val image by produceState(landscapes.get(paletteKey),paletteKey){
        value=landscapes.get(paletteKey)
        if(value==null)value=withContext(Dispatchers.Default){
        val key=Triple(f,b,variant)
        landscapes.get(key) ?: paintScene(variant,f,b).also{landscapes.put(key,it)}
    }
    }
    Canvas(mod.clipToBounds()){
        val width=max(size.width,size.height*2f)
        val left=(size.width-width)*.79f
        drawImage(image?:return@Canvas,dstOffset=IntOffset(left.roundToInt(),0),dstSize=IntSize(width.roundToInt(),size.height.roundToInt()))
        if(drift && shift!=0f)repeat(4){i->
            val x=(.12f+i*.16f+shift*.009f)*size.width
            val y=(.52f+i*.06f)*size.height
            drawOval(Brush.radialGradient(listOf(f.copy(.1f),Color.Transparent),Offset(x,y),size.width*.24f),Offset(x-size.width*.24f,y),Size(size.width*.48f,size.height*.028f))
        }
    }
}
private fun paintScene(variant:Int,f:Color,b:Color):ImageBitmap{
    val bitmap=ImageBitmap(900,390)
    val drawing=run{List(5){layer->
            val rnd=kotlin.random.Random(377+layer+variant*27)
            Path().apply{
                moveTo(-20f,260f)
                var jitter=0f
                for(x in -20..620){
                    jitter=jitter*.84f+rnd.nextFloat()*5-2.5f
                    val y=125+layer*26+sin(x*.016+layer*2.3)*26+cos(x*.033+layer)*9+sin(x*.067)*4-abs(x-300)*.11+jitter
                    lineTo(x.toFloat(),y.toFloat())
                }
                lineTo(620f,260f);close()
            }
        }}
    CanvasDrawScope().draw(Density(1f),LayoutDirection.Ltr,androidx.compose.ui.graphics.Canvas(bitmap),Size(900f,390f)){
        scale(1.5f,1.5f,Offset.Zero){
            val rnd=kotlin.random.Random(42)
            val sun=if(variant==1)315f else 408f
            drawCircle(f,.0f+54f,Offset(sun,78f))
            repeat(60){drawCircle(b.copy(.06f),rnd.nextFloat()*3,Offset(sun+rnd.nextFloat()*64-32,48+rnd.nextFloat()*62))}
            drawing.forEachIndexed{i,p->
                drawPath(p,lerp(b,f,listOf(.33f,.58f,.38f,.22f,.09f)[i]))
                if(i<4)repeat(28){
                    val x=rnd.nextFloat()*640-20
                    val y=127f+i*24+rnd.nextFloat()*23
                    drawLine(f.copy(.12f),Offset(x,y),Offset(x+rnd.nextFloat()*130,y-.8f),rnd.nextFloat()*1.7f)
                }
            }
            fun pine(x:Float,y:Float,h:Float){
                drawLine(b,Offset(x,y),Offset(x,y-h),h*.022f)
                repeat(28){
                    val t=rnd.nextFloat()*.84f
                    val w=(1-t)*h*.22f*(rnd.nextFloat()+.15f)*(if(it%2==0)1 else -1)
                    val a=y-t*h
                    drawLine(b,Offset(x,a-h*.14f),Offset(x+w,a),max(1f,h*.044f))
                    repeat(5){val r=rnd.nextFloat();drawLine(b,Offset(x+w*r,a-(1-r)*h*.14f),Offset(x+w*r+w*.16f,a-(1-r)*h*.14f+h*.064f),h*.024f)}
                }
            }
            for(i in 0..56){val x=rnd.nextFloat()*600;pine(x,256f,14+abs(x-290)*.17f+rnd.nextFloat()*48)}
            pine(580f,250f,193f);pine(36f,259f,136f)
            if(variant!=1){
                val x=if(variant==2)360f else 463f
                for(dx in listOf(-26f,26f))drawLine(b,Offset(x+dx,118f),Offset(x+dx*1.14f,223f),7f)
                drawLine(b,Offset(x-39,143f),Offset(x+39,143f),5f)
                drawLine(b,Offset(x,119f),Offset(x,143f),6f)
                drawPath(Path().apply{moveTo(x-52,107f);quadraticTo(x,121f,x+52,107f);lineTo(x+45,120f);quadraticTo(x,129f,x-45,120f);close()},b)
            }
            repeat(7){val x=330+rnd.nextFloat()*54;val y=27+rnd.nextFloat()*54;val w=4+rnd.nextFloat()*6
                drawPath(Path().apply{moveTo(x-w,y-3);quadraticTo(x-3,y-4,x,y);quadraticTo(x+3,y-6,x+w,y-5);lineTo(x,y+2);close()},f)}
            drawRect(Brush.verticalGradient(listOf(Color.Transparent,b),192f,260f),size=Size(600f,260f))
        }
    }
    bitmap.prepareToDraw()
    return bitmap
}
@Composable fun Seal(size:Dp){
    val f=primary
    Canvas(Modifier.size(size)){
        val rng=kotlin.random.Random(78)
        val r=this.size.width*.415f
        repeat(48){
            val rad=r+rng.nextFloat()*r*.27f-r*.15f
            drawArc(f.copy(rng.nextFloat()*.8f),-50+rng.nextFloat()*40,-260-rng.nextFloat()*75,false,Offset(center.x-rad,center.y-rad),Size(rad*2,rad*2),style=Stroke(r*.038f))
        }
        scale(this.size.width/100,this.size.height/100,Offset.Zero){
            drawPath(Path().apply{moveTo(23f,32f);lineTo(40f,34f);lineTo(51f,61f);lineTo(73f,23f);lineTo(52f,78f);lineTo(47f,74f);close();moveTo(26f,69f);lineTo(76f,33f);lineTo(72f,42f);close()},f)
        }
    }
}
@Composable fun Brand(big:Boolean=false){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Seal(if(big)78.dp else 46.dp)
        Column(horizontalAlignment=Alignment.CenterHorizontally){
            Text("VØID",fontFamily=script,fontSize=if(big)46.sp else 30.sp,lineHeight=if(big)48.sp else 30.sp,letterSpacing=3.sp,fontWeight=FontWeight.Bold)
            Text("PLAYER",fontSize=if(big)12.sp else 9.sp,letterSpacing=if(big)9.sp else 5.sp)
        }
    }
}
@Composable fun Heading(s:String,large:Boolean=false)=Text(s,fontFamily=script,fontWeight=FontWeight.SemiBold,fontSize=if(large)36.sp else 26.sp,lineHeight=if(large)40.sp else 30.sp,modifier=Modifier.padding(vertical=8.dp))
@Composable fun Note(s:String)=Text(s,color=fg.copy(.72f),fontSize=13.sp,lineHeight=19.sp)
@Composable fun Strip(content:@Composable RowScope.()->Unit)=Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically,content=content)
@Composable fun Pill(label:String,active:Boolean=false,click:()->Unit){
    Box(Modifier.heightIn(min=48.dp).clickable(onClick=click),contentAlignment=Alignment.Center){
        Box(Modifier.clip(CircleShape).background(if(active)primary else fg.copy(.075f)).border(1.dp,fg.copy(.18f),CircleShape).padding(horizontal=16.dp,vertical=9.dp)){
            Text(label,color=if(active)primary.readable() else fg,fontSize=14.sp,fontWeight=FontWeight.Medium)
        }}
}
@Composable fun Options(items:List<String>,selected:String,click:(String)->Unit)=Strip{items.forEach{Pill(it,it==selected){click(it)}}}
@Composable fun Cover(t:Track?,mod:Modifier,round:Boolean=false){
    val p=prefs.current
    val path=t?.let{p("art"+it.album.ifBlank{it.id},it.art)}.orEmpty()
    Box(mod.clip(if(round)CircleShape else RoundedCornerShape(p.num("corner",8).dp)).background(fg.copy(.09f)),contentAlignment=Alignment.Center){
        if(path.isBlank()||path.startsWith("/")){
            if(p.on("minimal")||p.on("performance")||style.current=="AMOLED")Text("♪",color=primary,fontSize=22.sp)
            else Landscape(Modifier.fillMaxSize(),(t?.title?.hashCode()?:0).mod(3))
        }
        if(path.isNotBlank())key(path){coil.compose.AsyncImage(path,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,colorFilter=if(p.on("mono"))ColorFilter.colorMatrix(ColorMatrix().apply{setToSaturation(0f)}) else null)}
    }
}
val tabs=listOf("Home","Search","Library")
@Composable fun Glyph(i:Int){
    val f=LocalContentColor.current
    Canvas(Modifier.size(24.dp)){
        scale(size.width/24,size.height/24,Offset.Zero){
            fun line(x:Int,y:Int,a:Int,b:Int)=drawLine(f,Offset(x.toFloat(),y.toFloat()),Offset(a.toFloat(),b.toFloat()),1.8f,StrokeCap.Round)
            when(i){
                0->{line(2,10,12,3);line(12,3,22,10);line(5,11,5,20);line(5,20,19,20);line(19,20,19,11);line(12,15,12,20)}
                1->{drawCircle(f,7f,Offset(10f,10f),style=Stroke(1.8f));line(15,15,21,21)}
                2->{line(4,4,4,20);line(9,4,9,20);line(14,5,20,20);line(3,7,10,7)}
                3->listOf(4,11,7,15,5).forEachIndexed{j,h->line(4+j*4,12-h/2,4+j*4,12+h/2)}
                4->{for(j in 0..2){val y=j*7+5;val x=if(j==1)16 else 8;line(3,y,x-3,y);line(x+3,y,21,y);drawCircle(f,2.4f,Offset(x.toFloat(),y.toFloat()),style=Stroke(1.6f))}}
                9->{line(3,5,18,5);line(3,10,13,10);line(3,15,10,15);line(18,10,18,19);line(18,10,22,11);drawCircle(f,3f,Offset(15f,19f))}
                5->drawPath(Path().apply{moveTo(6f,3f);lineTo(21f,12f);lineTo(6f,21f);close()},f)
                6->{drawRect(f,Offset(6f,4f),Size(4f,16f));drawRect(f,Offset(14f,4f),Size(4f,16f))}
                7,8->rotate(if(i==8)180f else 0f,Offset(12f,12f)){drawPath(Path().apply{moveTo(5f,5f);lineTo(16f,12f);lineTo(5f,19f);close()},f);line(18,5,18,19)}
            }
        }
    }
}
@Composable fun Transport(c:Player,playing:Boolean,big:Boolean=false){
    IconButton(onClick={
        when{
            big->c.seekToPrevious()
            c.hasPreviousMediaItem()->c.seekToPreviousMediaItem()
            c.isCurrentMediaItemSeekable->c.seekTo(0)
        }
    },Modifier.semantics{contentDescription="Previous"}){Glyph(8)}
    IconButton(onClick={c.togglePlay()},Modifier.size(if(big)68.dp else 48.dp).background(primary,CircleShape).semantics{contentDescription=if(playing)"Pause" else "Play"},colors=IconButtonDefaults.iconButtonColors(contentColor=primary.readable())){Glyph(if(playing)6 else 5)}
    IconButton(onClick={c.seekToNext()},Modifier.semantics{contentDescription="Next"}){Glyph(7)}
}
