@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.voidplayer.music

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.os.SystemClock
import androidx.media3.common.*
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.audio.*
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Calendar

fun Track.media()=MediaItem.Builder().setMediaId(id).setUri(id).setMediaMetadata(
MediaMetadata.Builder().apply{if(art.startsWith("content://"))setArtworkUri(android.net.Uri.parse(art))}.setTitle(title).setArtist(artist).setAlbumTitle(album).build()).build()
fun Player.ids()=List(mediaItemCount){getMediaItemAt(it).mediaId}
fun Player.togglePlay(){if(isPlaying)pause() else{if(playbackState==Player.STATE_ENDED)seekTo(0,0);prepare();play()}}
fun Player.start(list:List<Track>,index:Int=0){
    if(list.isEmpty())return
    setMediaItems(list.map{it.media()},index.coerceIn(list.indices),0);prepare();play()
}

class Sound:MediaSessionService(){
    private val app get()=application as Ink
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var session:MediaSession
    lateinit var player:ExoPlayer
    private var loaded=false
    private var restoreCancelled=false
    private var savedState:List<String>?=null
    private var queueChanged=true
    private var current=""
    private var playingSince=0L
    private var elapsed=0L
    private var sent=0
    private var counted=false
    var deadline by androidx.compose.runtime.mutableLongStateOf(0L)
    var after by androidx.compose.runtime.mutableStateOf(false)
    fun timer(minutes:Int){
        deadline=if(minutes>0)SystemClock.elapsedRealtime()+minutes*60000L else 0
        after=minutes<0
        player.setPauseAtEndOfMediaItems(after||app.prefs.value.on("stopEach"))
        player.volume=1f
    }
    override fun onCreate(){
        super.onCreate()
        app.service=this
        setMediaNotificationProvider(androidx.media3.session.DefaultMediaNotificationProvider(this).apply{setSmallIcon(R.drawable.enso)})
        val renderers=object:DefaultRenderersFactory(this){
            override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink=
            DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(app.dsp)).build()
        }
        val source=androidx.media3.datasource.DefaultDataSource.Factory(this,androidx.media3.datasource.DataSource.Factory{DriveSource(app)})
        player=ExoPlayer.Builder(this,renderers).setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(source)).build().apply{
            setAudioAttributes(AudioAttributes.DEFAULT,true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
        session=MediaSession.Builder(this,player).setSessionActivity(android.app.PendingIntent.getActivity(this,0,android.content.Intent(this,MainActivity::class.java),android.app.PendingIntent.FLAG_IMMUTABLE)).build()
        player.addListener(object:Player.Listener{
            override fun onEvents(player:Player,events:Player.Events){if(events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_IS_PLAYING_CHANGED))Widget.refresh(app)}
            override fun onIsPlayingChanged(isPlaying:Boolean){record(false);playingSince=if(isPlaying)SystemClock.elapsedRealtime() else 0;save()}
            override fun onMediaItemTransition(item:MediaItem?,reason:Int){
                record(reason==Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
                current=item?.mediaId.orEmpty();sent=0;elapsed=0;counted=false
                app.lyrics.switch(current)
                save()
            }
            override fun onTimelineChanged(timeline:Timeline,reason:Int){if(reason==Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED){
                queueChanged=true
                if(timeline.isEmpty){
                    restoreCancelled=true
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    getSystemService(android.app.NotificationManager::class.java).cancel(androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
                    stopSelf()
                }
                save()
            }}
            override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int){
                if(after&&!playWhenReady&&reason==Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)timer(0)
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled:Boolean){save()}
            override fun onRepeatModeChanged(repeatMode:Int){save()}
            override fun onPlayerError(error:PlaybackException){
                android.widget.Toast.makeText(this@Sound,if(player.currentMediaItem?.mediaId?.isDrive()==true)"Check your connection or reconnect Drive in VØID Cloud." else "Cannot play this file · "+error.errorCodeName,android.widget.Toast.LENGTH_LONG).show()
            }
        })
        scope.launch{
            val p=app.storage.data.first().asMap().mapKeys{it.key.name}.mapValues{it.value.toString()}
            if(player.mediaItemCount==0){
                val q=withContext(Dispatchers.IO){
                    val ids=p.ids("queue")
                    if(ids.any{it.isDrive()})app.drive.session.value?.let{if(it.connected.value)runCatching{it.load()}}
                    val catalog=(ids.distinct().chunked(750).flatMap{app.dao.lookup(it)}+app.drive.catalog.value).associateBy{it.id}
                    ids.mapNotNull(catalog::get)
                }
                if(q.isNotEmpty()&&player.mediaItemCount==0){
                    val index=p.num("index").takeIf{q.getOrNull(it)?.id==p("current")}?:q.indexOfFirst{it.id==p("current")}.coerceAtLeast(0)
                    val media=withContext(Dispatchers.Default){q.map{it.media()}}
                    if(!restoreCancelled&&player.mediaItemCount==0)player.setMediaItems(media,index,p.num("position").toLong().coerceAtLeast(0))
                }
                player.shuffleModeEnabled=p.on("shuffle");player.repeatMode=p.num("repeat").coerceIn(0,2)
            }
            loaded=true
            if(restoreCancelled)save()
            launch{app.prefs.map{it.num("speed",100) to it.num("pitch",100)}.distinctUntilChanged().collect{(s,f)->
                    player.playbackParameters=PlaybackParameters(s.coerceIn(50,200)/100f,f.coerceIn(50,150)/100f)
                }}
            launch{app.prefs.map{it.on("stopEach")}.distinctUntilChanged().collect{player.setPauseAtEndOfMediaItems(after||it)}}
            var tick=0
            while(isActive){
                delay(1000)
                if(player.isPlaying&&++tick%5==0){
                    if(!counted||tick%60==0)record(false)
                    save()
                }
                if(deadline>0){
                    val remaining=deadline-SystemClock.elapsedRealtime()
                    if(remaining<=0){player.pause();timer(0)}else player.volume=(remaining/15000f).coerceAtMost(1f)
                }
            }
        }
    }
    private fun record(skip:Boolean){
        val now=SystemClock.elapsedRealtime()
        if(playingSince!=0L){elapsed+=now-playingSince;playingSince=now}
        val sec=(elapsed/1000).toInt()
        val delta=sec-sent;sent=sec
        val play=if(!counted&&sec>=5)1 else 0
        if(play>0)counted=true
        val skipped=if(skip&&sec in 1..29)1 else 0
        if(current.isBlank()||app.prefs.value.on("private")||delta+skipped+play==0)return
        val event=Event(current,System.currentTimeMillis(),delta,play,skipped,Calendar.getInstance().get(11))
        app.scope.launch{app.dao.record(event)}
    }
    private fun save(){
        if(!loaded)return
        val state=listOf(player.currentMediaItem?.mediaId.orEmpty(),player.currentMediaItemIndex.toString(),
            player.currentPosition.coerceAtLeast(0).toString(),if(player.shuffleModeEnabled)"1" else "",player.repeatMode.toString())
        if(!queueChanged&&state==savedState)return
        val fields=mutableListOf("current" to state[0],"index" to state[1],"position" to state[2],"shuffle" to state[3],"repeat" to state[4])
        if(queueChanged){fields+="queue" to player.ids().joinToString("\n");queueChanged=false}
        savedState=state
        app.change(*fields.toTypedArray())
    }
    override fun onGetSession(info:MediaSession.ControllerInfo)=session
    override fun onDestroy(){
        record(false);save();loaded=false;app.lyrics.switch("");app.service=null;scope.cancel();session.release();player.release();super.onDestroy()
    }
}
