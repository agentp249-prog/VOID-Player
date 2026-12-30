package com.voidplayer.music

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews
import androidx.media3.session.*
import kotlinx.coroutines.*

class Widget:AppWidgetProvider(){
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){refresh(context.applicationContext as Ink)}
    override fun onReceive(context:Context,intent:Intent){
        super.onReceive(context,intent)
        val action=intent.action?:return
        if(action !in listOf("previous","toggle","next"))return
        val result=goAsync()
        val a=context.applicationContext as Ink
        val f=MediaController.Builder(a,SessionToken(a,ComponentName(a,Sound::class.java))).buildAsync()
        f.addListener({a.scope.launch{
                try{
                    val c=f.get()
                    withTimeoutOrNull(3500){while(c.mediaItemCount==0)delay(100)}
                    if(c.mediaItemCount==0){a.startActivity(Intent(a,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
                    else when(action){"next"->c.seekToNext();"previous"->c.seekToPrevious();else->c.togglePlay()}
                }finally{MediaController.releaseFuture(f);result.finish()}
            }},a.mainExecutor)
    }
    companion object{
        fun refresh(a:Ink){
            val manager=AppWidgetManager.getInstance(a)
            val component=ComponentName(a,Widget::class.java)
            if(manager.getAppWidgetIds(component).isEmpty())return
            val v=RemoteViews(a.packageName,R.layout.widget)
            val p=a.service?.player
            v.setTextViewText(R.id.song,p?.currentMediaItem?.mediaMetadata?.title?:"VØID PLAYER")
            v.setTextViewText(R.id.toggle,if(p?.isPlaying==true)"Ⅱ" else "▶")
            v.setOnClickPendingIntent(R.id.song,PendingIntent.getActivity(a,0,Intent(a,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE))
            mapOf(R.id.previous to "previous",R.id.toggle to "toggle",R.id.next to "next").forEach{(id,action)->
                v.setOnClickPendingIntent(id,PendingIntent.getBroadcast(a,id,Intent(a,Widget::class.java).setAction(action),PendingIntent.FLAG_IMMUTABLE))
            }
            manager.updateAppWidget(component,v)
        }
    }
}
