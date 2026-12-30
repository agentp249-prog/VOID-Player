package com.voidplayer.music

import androidx.lifecycle.repeatOnLifecycle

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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector

fun greeting(h:Int)=when(h){in 5..11->"Good morning";in 12..16->"Good afternoon";in 17..21->"Good evening";else->"Good night"}
val accountName=compositionLocalOf{"Guest"}
val accountPhoto=compositionLocalOf{""}
val settingRoutes=listOf("Account","Playback","Appearance","Audio quality","Lyrics settings","Storage","Privacy","Backup","About","Motion and Atmosphere")
val icons=listOf(R.drawable.ic_user_round,R.drawable.ic_audio_lines,R.drawable.ic_palette,R.drawable.ic_headphones,R.drawable.ic_music_2,R.drawable.ic_hard_drive,R.drawable.ic_shield_check,R.drawable.ic_cloud,R.drawable.ic_circle_help,R.drawable.ic_audio_lines)
@Composable fun LinkRow(name:String,icon:Int,fn:()->Unit){
 Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).clickable(onClick=fn).heightIn(min=60.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(15.dp)){
  Icon(painterResource(icon),null,tint=primary)
  Text(name,Modifier.weight(1f))
  Icon(painterResource(R.drawable.ic_chevron_right),null,tint=fg.copy(.5f))
 }
}
@Composable fun Avatar(u:Ui,size:Int,fn:()->Unit){
 val p=prefs.current
 val photo=p("avatar").ifBlank{accountPhoto.current}
 Box(Modifier.size(size.dp).then(if(size==90)Modifier.expandFrom(u,"avatar","Profile") else Modifier.origin(u,"avatar")).clip(CircleShape).background(primary).clickable(onClick=fn).semantics{contentDescription="Profile"},contentAlignment=Alignment.Center){
  Text(p("profile",accountName.current).take(1).uppercase(),color=primary.readable(),fontSize=(size/2).sp)
  if(photo.startsWith("content://")||photo.startsWith("https://"))coil.compose.AsyncImage(photo,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
 }
}
@Composable fun Home(u:Ui){
 val p=prefs.current;val s=u.shelf
 var filter by rememberSaveable{mutableStateOf("All")}
 val drawer=rememberDrawerState(DrawerValue.Closed)
 val scope=rememberCoroutineScope()
 fun open(k:String){scope.launch{drawer.close();if(k=="Recently played")u.browse(k) else u.go(k)}}
 val sections by produceState(u.views.homeFor(s),s){
  if(value.isEmpty()||u.views.homeFor(s).isEmpty()){
    val cards=withContext(Dispatchers.Default){listOf("Recently played","Favorites","VØID Mix","Recently added").associateWith{s.collection(it).take(10)}}
    u.views.home=s to cards
    value=cards
  }
 }
 val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
 val hour by produceState(Calendar.getInstance().get(11),lifecycle){
    lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED){
      while(isActive){value=Calendar.getInstance().get(11);delay(60000)}
    }
 }
 ModalNavigationDrawer(drawerState=drawer,gesturesEnabled=drawer.isOpen,drawerContent={
  ModalDrawerSheet(drawerContainerColor=bg,drawerContentColor=fg,modifier=Modifier.fillMaxWidth(.86f)){
   Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)){
    Avatar(u,68){open("Profile")};Heading(p("profile",accountName.current))
    listOf("Profile","Account","Recently played","Statistics","Lyrics storage","Backup","Settings").forEachIndexed{i,k->
     LinkRow(if(i==4)"Lyrics downloads" else if(k=="Statistics")"VØID Rewind" else k,listOf(icons[0],icons[6],R.drawable.ic_history,R.drawable.ic_chart_no_axes_column,R.drawable.ic_download,icons[7],R.drawable.ic_settings_2)[i]){open(k)}
    }
    Logout(u)
   }
  }
 }){
 BackHandler(drawer.isOpen){scope.launch{drawer.close()}}
 val homeList=rememberLazyListState()
 val lesson=LocalGuide.current?.step
 LaunchedEffect(lesson){if(lesson in listOf(0,1,9,10))homeList.scrollToItem(0)}
 LazyColumn(Modifier.fillMaxSize(),state=homeList,contentPadding=PaddingValues(bottom=18.dp)){
  item{
   Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(primary.copy(.14f),bg)))){
    if(!p.on("minimal")&&!p.on("performance")&&style.current!="AMOLED")Landscape(Modifier.align(Alignment.TopEnd).width(158.dp).height(132.dp).alpha(.46f))
    Column(Modifier.padding(horizontal=18.dp,vertical=14.dp)){
     Row(verticalAlignment=Alignment.CenterVertically){
      Box(Modifier.spot(1)){Avatar(u,48){scope.launch{drawer.open()}}}
      Text("VØID",Modifier.padding(start=12.dp).weight(1f),fontFamily=script,fontSize=25.sp,letterSpacing=3.sp)
      IconButton(onClick={u.go("VOID Cloud")},Modifier.spot(9)){Icon(painterResource(R.drawable.ic_cloud),"VØID Cloud",tint=primary)}
      IconButton(onClick={u.go("Settings")},Modifier.spot(10).background(bg.copy(.84f),CircleShape)){Icon(painterResource(R.drawable.ic_settings_2),"Settings")}
     }
     Box(Modifier.spot(0)){Heading(greeting(hour),true)}
     Options(listOf("All","Music","Playlists"),filter){filter=it}
    }
   }
  }
  if(s.all.isEmpty())item{Empty(u)}
  if(filter!="Playlists"&&s.all.isNotEmpty()){
   val quick=listOf("Favorites","Recently played","Albums","Recently added")
   items(quick.chunked(2)){pair->
    Row(Modifier.padding(horizontal=16.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
     pair.forEach{k->
      Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(primary.copy(.12f)).clickable{u.browse(k)}.heightIn(min=60.dp).padding(11.dp),verticalAlignment=Alignment.CenterVertically){
       Icon(painterResource(listOf(R.drawable.ic_heart,R.drawable.ic_history,R.drawable.ic_library,R.drawable.ic_music_2)[quick.indexOf(k)]),null,tint=primary)
       Text(if(k=="Favorites")"Liked songs" else k,Modifier.padding(start=8.dp),fontSize=13.sp,maxLines=2)
      }
     }
    }
   }
   val current=s.byId[u.id]
   if(current!=null&&!p.on("offContinue listening"))item{Column(Modifier.padding(horizontal=17.dp)){Heading("Continue listening");TrackRow(u,current){u.go("Player")}}}
   items(sections.keys.filter{!p.on("off"+it)&&sections[it].orEmpty().isNotEmpty()&&(it!="VØID Mix"||s.history.isNotEmpty())},key={it}){k->
    val tracks=sections.getValue(k)
    Column(Modifier.padding(start=17.dp,top=6.dp)){
     Row(verticalAlignment=Alignment.CenterVertically){Heading(when(k){"VØID Mix"->"Made for you";"Favorites"->"Liked songs";else->k});Spacer(Modifier.weight(1f));TextButton(onClick={u.browse(k)}){Text("See all")}}
     LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp)){itemsIndexed(tracks,key={_,track->track.id}){i,t->Column(Modifier.width(134.dp).clickable{u.play(tracks,i)}){Cover(t,Modifier.size(134.dp));Titles(t)}}}
    }
   }
  }
  if(filter!="Music"&&s.all.isNotEmpty())item{
   Column(Modifier.padding(horizontal=16.dp)){
    Heading("Playlists")
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
     (p.lists+mixes).take(2).forEach{k->Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(primary.copy(.08f)).clickable{u.browse(k)}){
      if(!p.on("minimal")&&!p.on("performance"))ListArt(u,k,false,true)
      Text(k.label(),Modifier.padding(12.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
     }}
    };TextButton(onClick={u.go("Playlists")}){Text("All playlists →")}
   }
  }
 }
 }
}
@Composable fun ProfilePage(u:Ui){
 val p=prefs.current;val s=u.shelf
 val totals by produceState("",s){value=withContext(Dispatchers.Default){"${s.history.sumOf{it.seconds.toLong()}/60} min listened   ·   ${s.all.count{s.fav(it)}} liked"}}
 Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)){
  PageTop(u,"Profile");Avatar(u,90){u.open("avatar")};Heading(p("profile",accountName.current));Note(totals)
  Strip{Pill("Edit name"){u.ask("Local display name",p("profile")){u.app.set("profile",it.take(48))}};Pill("Photo"){u.open("avatar")};if("avatar" in p)Pill("Remove photo"){u.app.set("avatar","")}}
  LinkRow("Account",icons[0]){u.go("Account")}
  LinkRow("VØID Cloud",R.drawable.ic_cloud){u.go("VOID Cloud")}
  LinkRow("VØID Rewind",R.drawable.ic_chart_no_axes_column){u.go("Statistics")}
  LinkRow("Liked songs",R.drawable.ic_heart){u.browse("Favorites")}
  LinkRow("Recently played",R.drawable.ic_history){u.browse("Recently played")}
  LinkRow("Playlists",R.drawable.ic_list_music){u.go("Playlists")}
 }
}
@Composable fun Settings(u:Ui){
 LazyColumn(contentPadding=PaddingValues(16.dp)){
  item{PageTop(u,"Settings")}
  item{LinkRow("Replay tutorial",R.drawable.ic_circle_help){u.app.set("guide","1")}}
  item{LinkRow("VØID Cloud",R.drawable.ic_cloud){u.go("VOID Cloud")}}
  itemsIndexed(settingRoutes){i,k->Panel(i){LinkRow(listOf("Account","Playback","VØID Studio","Audio quality","Lyrics","Storage & downloads","Privacy & security","Backup & sync","About VØID","Motion and Atmosphere")[i],icons[i]){u.go(k)}}}
 }
}
@Composable fun About(u:Ui){
 val version=remember(u.app){u.app.packageManager.getPackageInfo(u.app.packageName,0).versionName.orEmpty()}
 Brand(false);Heading("VØID PLAYER   /   "+version)
 Note("Local music for Android · MIT License")
 fun visit(extra:String){runCatching{u.app.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/agentp249-prog/VOID-Player"+extra)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.onFailure{u.info("Browser unavailable")}}
 Strip{Pill("GitHub"){visit("")};Pill("Report a bug"){visit("/issues/new")}}
 var file by remember{mutableStateOf("LICENSE")}
 Options(listOf("LICENSE","THIRD_PARTY_LICENSES.md","Lucide.txt","OFL.txt","Noto-OFL.txt","Apache-2.0.txt"),file){file=it}
 val body by produceState("",file){value=withContext(Dispatchers.IO){u.app.assets.open(file).bufferedReader().use{it.readText()}}}
 Note(body)
}
interface AuthorizedCatalogue { suspend fun search(query:String):List<Track> }


