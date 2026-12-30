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

import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions

data class Swatch(val main:Color,val accent:Color,val canvas:Color,val text:Color)
private fun rgb(hex:String)=Color(0xff000000.toInt() or hex.removePrefix("#").toInt(16))
private fun Color.hex()="%06X".format(toArgb() and 0xffffff)
private fun swatch(a:String,b:String,c:String,d:String)=Swatch(rgb(a),rgb(b),rgb(c),rgb(d))
val schemes=linkedMapOf(
"VOID Original" to swatch("FFFFFF","D3D3D3","080808","FAFAF7"),
"Crimson" to swatch("FF5363","FF9D94","10080A","FFF4F2"),
"Infinity" to swatch("469AFF","82DFFF","060A13","EDF5FF"),
"Sakura" to swatch("A33965","903B65","FFF4F7","381928"),
"Shadow" to swatch("B790FF","E5BEFF","0D0913","F6EEFF"),
"Emerald" to swatch("52CD94","A4E6B9","04130E","EFFBF5"),
"Golden Dawn" to swatch("F2BD54","FFE598","100E08","FFF8E8"),
"Arctic" to swatch("116491","196891","EFFAFF","102837"),
"AMOLED" to swatch("FFFFFF","FFFFFF","000000","FFFFFF"),
"Custom" to swatch("F5C390","FCE8D2","14100E","FFFAF4")
)
val themes=listOf("Shadow")+schemes.keys.filterNot{it=="Shadow"}
val colorFields=listOf("Primary","Accent","Background","Text")
fun Prefs.themeName()=when(val name=invoke("theme")){
    "White Scroll","Manga"->"Arctic"
    "Pure Void"->"AMOLED"
    "Ancient Parchment"->"Golden Dawn"
    "Moonlight"->"Infinity"
    else->if(name in themes)name else "Shadow"
}
fun Prefs.appearance()=invoke("appearance",when{
    on("system")->"System"
    invoke("theme") in listOf("White Scroll","Manga","Ancient Parchment")->"Light"
    else->"Theme"
})
fun Color.contrast(other:Color):Float{
    val a=luminance()+.05f;val b=other.luminance()+.05f
    return max(a,b)/min(a,b)
}
fun Color.readable()=if(contrast(Color.Black)>contrast(Color.White))Color.Black else Color.White
fun Color.against(base:Color,minRatio:Float=4.5f):Color{
    if(contrast(base)>=minRatio)return this
    val target=base.readable()
    for(i in 1..20){val c=lerp(this,target,i/20f);if(c.contrast(base)>=minRatio)return c}
    return target
}
fun Prefs.colors(name:String=themeName()):Swatch{
    val base=schemes.getValue(name)
    if(name!="Custom")return base
    val values=listOf(base.main,base.accent,base.canvas,base.text).mapIndexed{i,c->
        runCatching{rgb(invoke("color"+colorFields[i],c.hex()))}.getOrDefault(c)
    }
    return Swatch(values[0],values[1],values[2],values[3])
}
fun Prefs.resolve(systemDark:Boolean):Swatch{
    val raw=colors()
    val dark=when(appearance()){"System"->systemDark;"Dark"->true;"Light"->false;else->raw.canvas.luminance()<.18f}
    val canvas=if(dark==(raw.canvas.luminance()<.18f))raw.canvas else if(dark)lerp(Color.Black,raw.main,.055f) else lerp(Color.White,raw.main,.06f)
    return Swatch(raw.main.against(canvas),raw.accent.against(canvas),canvas,raw.text.against(canvas))
}
val primary @Composable get()=MaterialTheme.colorScheme.primary
val highlight @Composable get()=MaterialTheme.colorScheme.secondary
@Composable fun Palette(p:Prefs,move:Boolean,body:@Composable ()->Unit){
    val (m,a,canvas,textColor)=p.resolve(isSystemInDarkTheme())
    val ms=if(move)280 else 0
    val b=androidx.compose.animation.animateColorAsState(canvas,androidx.compose.animation.core.tween(ms),label="surface").value
    val f=textColor.against(b)
    val main=androidx.compose.animation.animateColorAsState(m,androidx.compose.animation.core.tween(ms),label="ink").value.against(b)
    val accent=androidx.compose.animation.animateColorAsState(a,androidx.compose.animation.core.tween(ms),label="accent").value.against(b)
    val scheme=(if(b.luminance()<.18f)darkColorScheme() else lightColorScheme()).copy(
    background=b,onBackground=f,surface=b,onSurface=f,primary=main,onPrimary=main.readable(),
    secondary=accent,onSecondary=accent.readable(),outline=f.copy(.48f),surfaceVariant=lerp(b,f,.12f),
    onSurfaceVariant=f,surfaceContainerHigh=lerp(b,f,.065f),secondaryContainer=main,onSecondaryContainer=main.readable(),
    surfaceTint=b,primaryContainer=lerp(b,main,.16f),onPrimaryContainer=f)
    CompositionLocalProvider(style provides p.themeName(),LocalContentColor provides f){
        val original=MaterialTheme.typography
        val family=when(p("typeface")){"Serif"->androidx.compose.ui.text.font.FontFamily.Serif;"Sans"->androidx.compose.ui.text.font.FontFamily.SansSerif;else->null}
        val typography=if(family==null)original else original.copy(bodyLarge=original.bodyLarge.copy(fontFamily=family),bodyMedium=original.bodyMedium.copy(fontFamily=family),labelLarge=original.labelLarge.copy(fontFamily=family))
        MaterialTheme(colorScheme=scheme,typography=typography,content=body)
    }
}
@Composable fun ThemeRail(u:Ui){
    val p=prefs.current
    LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        items(themes){name->
            val s=p.colors(name)
            val active=name==p.themeName()
            Column(Modifier.width(118.dp).clip(RoundedCornerShape(15.dp)).background(s.canvas)
            .border(if(active)2.dp else 1.dp,if(active)primary else fg.copy(.23f),RoundedCornerShape(15.dp))
            .clickable{u.app.change("theme" to name,"system" to "")}.padding(12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.size(20.dp).background(s.main,CircleShape))
                    Box(Modifier.offset(x=(-4).dp).size(14.dp).background(s.accent,CircleShape))
                    Spacer(Modifier.weight(1f))
                    if(active)Text("✓",color=s.text.against(s.canvas))
                }
                Spacer(Modifier.height(7.dp))
                Text(name,color=s.text.against(s.canvas),fontSize=13.sp,maxLines=1)
            }
        }
    }
}
@Composable fun ThemeEditor(u:Ui){
    val p=prefs.current
    ThemeRail(u)
    Options(listOf("Theme","Light","Dark","System"),p.appearance()){u.app.change("appearance" to it,"system" to "")}
    var editor by remember{mutableIntStateOf(-1)}
    if(p.themeName()!="Custom"){
        Pill("Customize colors"){
            val s=p.colors()
            val initial=listOf(s.main,s.accent,s.canvas,s.text)
            val pairs=colorFields.mapIndexed{i,name->"color$name" to p("color$name",initial[i].hex())}
            u.app.change("theme" to "Custom",*pairs.toTypedArray())
        }
    }else{
        val raw=p.colors()
        val colors=listOf(raw.main,raw.accent,raw.canvas,raw.text)
        for(row in 0..1)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            repeat(2){j->
                val i=row*2+j
                Row(Modifier.weight(1f).heightIn(min=60.dp).clickable{editor=i},verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.size(28.dp).background(colors[i],CircleShape).border(1.dp,fg.copy(.4f),CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Column{Text(colorFields[i],fontSize=14.sp);Note("#"+colors[i].hex())}
                }
            }
        }
        Note("Theme uses your exact background. Low-contrast text and controls adjust for readability.")
        if(editor>=0){
            val key="color"+colorFields[editor]
            var value by remember(editor){mutableStateOf(colors[editor].hex())}
            fun update(v:String){
                value=v.removePrefix("#").filter{it.digitToIntOrNull(16)!=null}.take(6).uppercase()
                if(value.length==6)u.preview=mapOf(key to value)
            }
            fun cancel(){editor=-1;u.preview=emptyMap()}
            Dialog(onDismissRequest={cancel()}){
                Column(Modifier.clip(RoundedCornerShape(20.dp)).background(bg).verticalScroll(rememberScrollState()).padding(20.dp)){
                    Heading(colorFields[editor])
                    Row(Modifier.fillMaxWidth().height(64.dp).background(fg.copy(.08f),RoundedCornerShape(14.dp)).padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(48.dp).background(colors[editor],CircleShape).border(1.dp,fg,CircleShape))
                        Spacer(Modifier.width(12.dp));Text("VØID",fontFamily=script,fontSize=24.sp,color=primary);Spacer(Modifier.weight(1f));Text("♥",color=highlight,fontSize=23.sp)
                    }
                    OutlinedTextField(value,::update,Modifier.fillMaxWidth(),label={Text("HEX   #RRGGBB")},singleLine=true,isError=value.length!=6,keyboardOptions=KeyboardOptions(capitalization=KeyboardCapitalization.Characters))
                    listOf("Red","Green","Blue").forEachIndexed{i,name->
                        val shift=(2-i)*8
                        val bits=colors[editor].toArgb()
                        Adjust(name,(bits shr shift) and 255,0,255){v->
                            update(Color((bits and (255 shl shift).inv()) or (v shl shift)).hex())
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                        TextButton(onClick={cancel()}){Text("Cancel")}
                        Button(enabled=value.length==6,onClick={u.app.set(key,value);cancel()}){Text("Apply")}
                    }
                }
            }
        }
    }
    Adjust("Motion",p.num("intensity",65),0,100,"%"){u.app.set("intensity","$it")}
}
