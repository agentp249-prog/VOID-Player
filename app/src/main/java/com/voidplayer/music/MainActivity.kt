package com.voidplayer.music

import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.LifecycleEventObserver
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

class MainActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app=application as Ink
        val future=MediaController.Builder(this,SessionToken(this,android.content.ComponentName(this,Sound::class.java))).buildAsync()
        setContent{
            val ready by app.ready.collectAsStateWithLifecycle()
            var c by remember{mutableStateOf<MediaController?>(null)}
            var error by remember{mutableStateOf(false)}
            DisposableEffect(Unit){
                future.addListener({runCatching{c=future.get()}.onFailure{error=true}},mainExecutor)
                onDispose{MediaController.releaseFuture(future)}
            }
            if(ready&&c!=null)Root(app,c!!) else Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center){if(error)Button(onClick={recreate()}){Text("Retry audio connection")}else CompositionLocalProvider(LocalContentColor provides Color.White){androidx.compose.material3.MaterialTheme(colorScheme=darkColorScheme(background=Color.Black,onBackground=Color.White)){Seal(90.dp)}}}
        }
    }
    override fun onResume(){super.onResume();(application as Ink).let{if(it.ready.value)it.resumeScan()}}
}
data class Playback(val id:String="",val position:Long=0,val duration:Long=0,val playing:Boolean=false,val speed:Float=1f,val sampled:Long=0)
class Ui(val app:Ink,val c:Player,val nav:androidx.navigation.NavHostController){
    val origins=mutableMapOf<String,Rect>()
    val views=ViewCache()
    var shelf by mutableStateOf(Shelf(emptyList(),emptyList(),emptyMap()))
    val p get()=app.prefs.value
    var preview by mutableStateOf<Prefs>(emptyMap())
    var playJob:Job?
        get()=app.playbackSelection
        set(value){app.playbackSelection=value}
    private var frame by mutableStateOf(Playback())
    val id by derivedStateOf{frame.id}
    val playing by derivedStateOf{frame.playing}
    val position get()=frame.position
    val duration by derivedStateOf{frame.duration}
    val speed by derivedStateOf{frame.speed}
    fun snapshot()=frame
    fun sample(){
        val item=c.currentMediaItem?.mediaId.orEmpty()
        val known=shelf.byId[item]?.duration?.takeIf{it>0}
        val duration=if(item.isEmpty())0L else if(c.playbackState==Player.STATE_READY)c.duration.takeIf{it>0}?:known?:0L
            else known?:c.duration.takeIf{it>0}?:0L
        val position=if(item.isEmpty())0L else c.currentPosition.coerceAtLeast(0)
        frame=Playback(item,position,duration,c.isPlaying,c.playbackParameters.speed,SystemClock.elapsedRealtime())
    }
    var revision by mutableIntStateOf(0)
    var selected by mutableStateOf(setOf<String>())
    var detail by mutableStateOf<Track?>(null)
    var popup by mutableStateOf<(@Composable ()->Unit)?>(null)
    var adding by mutableStateOf<List<String>?>(null)
    lateinit var request:()->Unit
    lateinit var folder:()->Unit
    lateinit var open:(String)->Unit
    lateinit var export:(String)->Unit
    fun go(page:String){nav.navigate(page){launchSingleTop=true}}
    fun browse(name:String,g:String=""){
        selected=emptySet()
        nav.navigate("Collection/"+Uri.encode(name)+"?group="+Uri.encode(g))
    }
    fun info(s:String)=android.widget.Toast.makeText(app,s,android.widget.Toast.LENGTH_SHORT).show()
    fun play(items:List<Track>,i:Int=0){
        if(items.isEmpty())return
        playJob?.cancel()
        playJob=app.scope.launch {
            val target=i.coerceIn(items.indices)
            val timeline=c.currentTimeline
            val matches=withContext(Dispatchers.Default){
                val window=androidx.media3.common.Timeline.Window()
                sameQueue(items,timeline.windowCount){index->
                    ensureActive()
                    timeline.getWindow(index,window).mediaItem.mediaId
                }
            }
            if(matches && timeline===c.currentTimeline && c.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM)){
                c.seekTo(target,0L)
                if(c.playbackState==Player.STATE_IDLE)c.prepare()
            }else{
                val media=withContext(Dispatchers.Default){items.map{ensureActive();it.media()}}
                c.setMediaItems(media,target,0)
                c.prepare()
            }
            c.play();sample()
        }
    }
    fun ask(label:String,initial:String="",action:(String)->Unit){
        popup={
            var value by remember{mutableStateOf(initial)}
            AlertDialog(onDismissRequest={popup=null},title={Text(label)},text={OutlinedTextField(value,{value=it},singleLine=true)},confirmButton={TextButton(onClick={popup=null;action(value.trim())}){Text("Save")}},dismissButton={TextButton(onClick={popup=null}){Text("Cancel")}})
        }
    }
    fun confirm(label:String,action:()->Unit){
        popup={AlertDialog(onDismissRequest={popup=null},title={Text(label)},confirmButton={TextButton(onClick={popup=null;action()}){Text("Confirm")}},dismissButton={TextButton(onClick={popup=null}){Text("Cancel")}})}
    }
}
private fun pageForClock(u:Ui)=u.nav.currentDestination?.route in listOf("Player","Lyrics")
@Composable fun Root(app:Ink,c:Player){
    val initial=rememberSaveable{app.prefs.value("start","Home").takeIf{it in tabs}?:"Home"}
    var tab by rememberSaveable{mutableStateOf(initial)}

    val controllers=listOf(rememberNavController(),rememberNavController(),rememberNavController())
    val nav=controllers[tabs.indexOf(tab).coerceAtLeast(0)]
    val sessions=remember(c){controllers.map{Ui(app,c,it).also{ui->ui.sample()}}}
    val u=sessions[tabs.indexOf(tab).coerceAtLeast(0)]
    fun selectTab(index:Int){
        val destination=tabs[index]
        // Close Home subpages as we leave so stale Settings never flashes on return.
        // Library and Search keep their own back stacks and scroll state.
        if(tab=="Home" && destination!="Home" && nav.previousBackStackEntry!=null)
            nav.popBackStack("Home",false)
        val target=controllers[index]
        if((destination=="Home" || tab==destination) && target.previousBackStackEntry!=null)
            target.popBackStack(destination,false)
        tab=destination
    }
    BackHandler(tab!="Home"){selectTab(tabs.indexOf("Home"))}
    val display=remember{val ignored=setOf("position","index","queue","current");app.prefs.map{v->v.filterKeys{it !in ignored}}.distinctUntilChanged().flowOn(Dispatchers.Default)}
    val saved by display.collectAsStateWithLifecycle(initialValue=app.prefs.value)
    val p=remember(saved,u.preview){saved+u.preview}
    val theme=p.themeName()
    val light=p.resolve(isSystemInDarkTheme()).canvas.luminance()>.18f
    DisposableEffect(c){onDispose{app.playbackSelection?.cancel()}}
    val library=remember{
        val filters=app.prefs.map{values->values.filterKeys{k->
                k=="min"||k=="exclude"||k.startsWith("hide")||k.startsWith("tag")||k.startsWith("fav")||k.startsWith("list:")||k.startsWith("rule:")
            }}.distinctUntilChanged()
        val catalog=combine(app.dao.tracks(),filters,app.drive.catalog){tracks,values,cloud->
            val visibleIds=cloud.mapTo(hashSetOf()){it.id}
            val blocked=values.ids("exclude")
            val min=values.num("min")*1000L
            val visible=tracks.filter{t->t.duration>=min&&!values.on("hide"+t.kind)&&blocked.none{t.folder.contains(it,true)}}
            Triple(mergeLibrary(visible,cloud),values,visibleIds)
        }.distinctUntilChanged()
        // Playback history changes independently of the catalog and its ordering.
        combine(catalog,app.dao.events()){(tracks,values,visibleIds),history->
            Shelf(tracks,history.filter{!it.song.isDrive()||it.song in visibleIds},values)
        }.flowOn(Dispatchers.Default)
    }
    val shelf by library.collectAsStateWithLifecycle(initialValue=u.shelf)
    LaunchedEffect(shelf){sessions.forEach{it.shelf=shelf;it.sample()}}
    DisposableEffect(c){
        fun update(){sessions.forEach{it.sample();it.revision++}}
        val listener=object:Player.Listener{override fun onEvents(player:Player,events:Player.Events){update()}}
        c.addListener(listener);update()
        onDispose{c.removeListener(listener)}
    }
    LifecycleResumeEffect(u){
        u.sample()
        val job=app.scope.launch{
            snapshotFlow{u.playing}.collectLatest{running->
                while(running&&isActive){u.sample();delay(if(pageForClock(u))65 else 190)}
            }
        }
        onPauseOrDispose{job.cancel()}
    }
    val access=rememberLauncherForActivityResult(RequestPermission()){if(it)app.scan() else u.info("You can still choose a music folder.")}
    val tree=rememberLauncherForActivityResult(OpenDocumentTree()){uri->if(uri!=null)runCatching{
            app.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            app.set("trees",(p.ids("trees")+uri.toString()).distinct().joinToString("\n"));app.scan(400)
        }.onFailure{u.info("Folder access unavailable")}}
    u.request={access.launch(permission)};u.folder={tree.launch(null)}
    sessions.forEach{ui->key(ui){Files(ui)}}
    val entry by key(nav){nav.currentBackStackEntryAsState()}
    val page=entry?.destination?.route
    val active=nav.previousBackStackEntry?.destination?.route=="Player"||page in listOf("Player","Lyrics","Queue","Lyrics settings","Lyrics storage","Find lyrics","Edit lyrics")
    val move=p("motionMode","Balanced")!="Off"&&android.animation.ValueAnimator.areAnimatorsEnabled()&&!p.on("reduce")&&!p.on("battery")&&theme!="AMOLED"&&!p.on("performance")&&p.num("intensity",65)>0&&!(app.getSystemService(PowerManager::class.java).isPowerSaveMode)
    val current=u.shelf.byId[u.id] ?: c.currentMediaItem?.let{item->
        Track(item.mediaId,item.mediaMetadata.title?.toString().orEmpty(),item.mediaMetadata.artist?.toString().orEmpty(),duration=c.duration.coerceAtLeast(1))
    }
    Palette(p,move){
        CompositionLocalProvider(prefs provides p,motion provides move){
            val view=LocalView.current
            val keyboard=LocalSoftwareKeyboardController.current
            val focus=LocalFocusManager.current
            SideEffect{androidx.core.view.WindowCompat.getInsetsController((view.context as? MainActivity)?.window?:return@SideEffect,view).isAppearanceLightStatusBars=light}
            ImmersiveBars(active)
            AccountIdentity(app){
            val tour=remember{Guide()}
            val touring=p.on("intro")&&p.on("guide")
            CompositionLocalProvider(LocalGuide provides if(touring)tour else null){
            Atmosphere(u,current,page){
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()){
                if(!p.on("intro"))WelcomeAccount(u) else{
                    Box(Modifier.weight(1f)){
                        val duration=if(!move)0 else if(p("motionMode","Balanced")=="Minimal")90 else p.num("intensity",65).coerceIn(0,100)*2

                        tabs.forEachIndexed{i,root->
                        val selected=tab==root
                        var visited by rememberSaveable{mutableStateOf(false)}
                        if(selected||visited){
                        if(!visited)SideEffect{visited=true}
                        val u=sessions[i]
                        val nav=controllers[i]
                        TabSurface(selected){
                        NavHost(nav,startDestination=root,enterTransition={fadeIn(tween(duration))+slideInVertically(tween(duration+duration/2)){if(!move)0 else if(targetState.destination.route=="Player")it/5 else it/14}},exitTransition={fadeOut(tween(duration/2))},popEnterTransition={fadeIn(tween(duration))},popExitTransition={fadeOut(tween(duration))+slideOutVertically(tween(duration)){if(!move)0 else if(initialState.destination.route=="Player")it/5 else it/14}}){
                            composable("Home"){Home(u)}
                            composable("Library"){Collection(u,"Library")}
                            composable("Playlists"){Collection(u,"Playlists")}
                            composable("Collection/{section}?group={group}",arguments=listOf(androidx.navigation.navArgument("group"){defaultValue=""})){entry->
                                Collection(u,initial=entry.arguments?.getString("section").orEmpty(),initialGroup=entry.arguments?.getString("group").orEmpty())
                            }
                            composable("Profile"){ProfilePage(u)}
                            composable("Account"){AccountPage(u,false)}
                            composable("Backup"){CategoryPage(u,"Backup")}
                            for(name in settingRoutes.filter{it !in listOf("Account","Backup","Lyrics settings")})composable(name){CategoryPage(u,name)}
                            composable("Search"){Search(u)}
                            composable("Audio Lab"){Lab(u)}
                            composable("Settings"){Settings(u)}
                            composable("VOID Cloud"){CloudPage(u)}
                            composable("Statistics"){Stats(u)}
                            composable("Player"){if(current!=null)Now(u,current)else Empty(u)}
                            composable("Lyrics"){if(current!=null)key(current.id){Lyrics(u,current)}else Empty(u)}
                            composable("Lyrics settings"){LyricsSettings(u)}
                            composable("Lyrics storage"){StorageManager(u)}
                            composable("Find lyrics"){if(current!=null)key(current.id){FindLyrics(u,current)}else Empty(u)}
                            composable("Edit lyrics"){if(current!=null)key(current.id){Editor(u,current)}else Empty(u)}
                            composable("Queue"){Queue(u)}
                            composable("Rules"){BuilderScreen(u)}
                        }
                        }
                        }
                        }
                    }
                    Dock(u,current,active,tab){i,_->
                        if(p.on("haptic"))view.performHapticFeedback(1)
                        focus.clearFocus();keyboard?.hide()
                        selectTab(i)
                    }
                }
            }
            }
            }
            if(touring)Guidance(tour,u,tab,current){tab=it}
            }
            Dialogs(u)
            u.popup?.invoke()
        }
    }
}
@Composable fun Empty(u:Ui){
    Column(Modifier.fillMaxWidth().padding(18.dp)){
        Heading("No tracks here yet")
        Note("Choose a music folder or check your scan filters in Settings.")
        Strip{if(!u.app.allowed())Pill("Allow music",true,u.request);Pill("Choose folder",click=u.folder);Pill("Rescan"){u.app.scan()}}
    }
}
@Composable fun Titles(t:Track,mod:Modifier=Modifier){
    Column(mod){Text(t.title,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Medium,fontSize=16.sp)
        Text(t.artist.ifBlank{"Unknown artist"},color=fg.copy(.68f),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=13.sp)}
}
@Composable fun Mini(u:Ui,t:Track,enabled:Boolean){
    Column(Modifier.spot(5,6).fillMaxWidth().clickable(enabled=enabled){u.go("Player")}.pointerInput(enabled){if(!enabled)return@pointerInput;var total=0f;detectVerticalDragGestures(onDragStart={total=0f},onDragEnd={if(total< -32.dp.toPx())u.go("Player")}){_,y->total+=y}}){
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start=8.dp,end=4.dp,top=6.dp,bottom=6.dp)){
            val smallCover=maxWidth<345.dp
            val stacked=maxWidth<306.dp || LocalDensity.current.fontScale>1.35f
            Column{
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Cover(t,Modifier.size(if(smallCover)40.dp else 46.dp).origin(u,"mini"))
                    Titles(t,Modifier.weight(1f).padding(start=8.dp))
                    if(enabled)Favorite(u,t,compact=true) else Spacer(Modifier.size(48.dp))
                    if(!stacked){
                        if(enabled)Transport(u.c,u.playing) else Spacer(Modifier.width(144.dp))
                    }
                }
                if(stacked)Row(Modifier.fillMaxWidth().height(48.dp),horizontalArrangement=Arrangement.SpaceEvenly,
                    verticalAlignment=Alignment.CenterVertically){
                    if(enabled)Transport(u.c,u.playing)
                }
            }
        }
        LinearProgressIndicator({(u.position.toFloat()/max(1L,u.duration)).coerceIn(0f,1f)},Modifier.fillMaxWidth().height(2.dp),trackColor=fg.copy(.15f))
    }
}

// Retain only visited stacks. Inactive destinations keep their list and composition
// state but cannot draw, receive input, handle Back or resume lifecycle collectors.
private class StackOwner:LifecycleOwner {
    override val lifecycle=LifecycleRegistry(this).apply{currentState=Lifecycle.State.CREATED}
}
@Composable private fun TabSurface(visible:Boolean,body:@Composable ()->Unit){
    val parent=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val owner=remember(parent){StackOwner()}
    val selected=rememberUpdatedState(visible)
    fun sync(){
        val state=parent.lifecycle.currentState
        owner.lifecycle.currentState=if(selected.value)state else minOf(state,Lifecycle.State.CREATED)
    }
    DisposableEffect(parent){
        val observer=LifecycleEventObserver{_,_->sync()}
        parent.lifecycle.addObserver(observer)
        onDispose{
            parent.lifecycle.removeObserver(observer)
            if(owner.lifecycle.currentState!=Lifecycle.State.INITIALIZED)owner.lifecycle.currentState=Lifecycle.State.DESTROYED
        }
    }
    SideEffect{sync()}
    CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides owner){
        Box(Modifier.fillMaxSize().layout{child,constraints->
            val placeable=child.measure(constraints)
            layout(placeable.width,placeable.height){if(selected.value)placeable.place(0,0)}
        }){body()}
    }
}
