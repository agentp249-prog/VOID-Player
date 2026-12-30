package com.voidplayer.music

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.*
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

class ProviderError(val status:Int,val reason:String):IOException(reason)
class Provider(private val app:Ink){
    private val client=OkHttpClient.Builder().connectTimeout(8,TimeUnit.SECONDS)
        .callTimeout(22,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS)
        .followRedirects(false).retryOnConnectionFailure(false).build()
    private val gate=Mutex()
    private var next=0L
    private val stats by lazy{app.getSharedPreferences("lyric-network",0)}
    val requests get()=stats.getInt("requests",0)
    fun allowed():String?{
        val p=app.prefs.value
        if(p.on("offlineLyrics"))return "Offline only"
        val cm=app.getSystemService(ConnectivityManager::class.java)
        val caps=cm.getNetworkCapabilities(cm.activeNetwork)?:return "No connection"
        if(!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))return "No connection"
        if(p.on("wifiLyrics")&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return "Waiting for Wi-Fi"
        return null
    }
    private suspend fun request(path:String,args:Map<String,String>):String=gate.withLock{
        val url="https://lrclib.net/api/$path".toHttpUrl().newBuilder().also{builder->
            args.filterValues{it.isNotBlank()}.forEach{(k,v)->builder.addQueryParameter(k,v)}
        }.build()
        repeat(3){attempt->
            currentCoroutineContext().ensureActive()
            allowed()?.let{throw ProviderError(0,it)}
            val cooldown=stats.getLong("until",0)-System.currentTimeMillis()
            if(cooldown>0)throw ProviderError(429,"Provider cooldown · retry in ${cooldown/1000+1}s")
            delay((next-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
            val contact=app.prefs.value("lrContact","https://github.com/agentp249-prog/VOID-Player")
                .takeIf{it.length<180&&it.all{ch->ch.code in 33..126}}?:"https://github.com/agentp249-prog/VOID-Player"
            val req=Request.Builder().url(url).header("Accept","application/json")
                .header("User-Agent","VOID Player v6.0.0 ($contact)").build()
            next=android.os.SystemClock.elapsedRealtime()+1500
            stats.edit().putInt("requests",requests+1).apply()
            try{
                val result=suspendCancellableCoroutine<String>{cont->
                    val call=client.newCall(req)
                    cont.invokeOnCancellation{call.cancel()}
                    call.enqueue(object:Callback{
                        override fun onFailure(call:Call,e:IOException){if(cont.isActive)cont.resumeWithException(e)}
                        override fun onResponse(call:Call,response:Response){
                            try{
                                val text=response.use{r->
                                    if(r.code in listOf(429,503)){
                                        val wait=r.header("Retry-After").orEmpty()
                                        val until=wait.toLongOrNull()?.let{System.currentTimeMillis()+it.coerceAtLeast(2)*1000}
                                            ?:runCatching{java.time.ZonedDateTime.parse(wait,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()}.getOrNull()
                                            ?: (System.currentTimeMillis()+60000)
                                        stats.edit().putLong("until",until).apply()
                                        throw ProviderError(r.code,"LRCLIB busy · try later")
                                    }
                                    if(!r.isSuccessful)throw ProviderError(r.code,if(r.code==404)"Lyrics unavailable" else "LRCLIB HTTP ${r.code}")
                                    if(r.header("Content-Type")?.contains("json",true)!=true)throw ProviderError(422,"Unexpected provider response")
                                    r.body?.string()?:throw ProviderError(422,"Missing provider response")
                                }
                                if(cont.isActive)cont.resume(text)
                            }catch(e:Exception){if(cont.isActive)cont.resumeWithException(e)}
                        }
                    })
                }
                return@withLock result
            }catch(e:IOException){
                currentCoroutineContext().ensureActive()
                if(attempt>=2||e is ProviderError&&e.status !in listOf(500,502,504))throw e
                delay(1500L shl attempt)
            }
        }
        throw IOException("Provider unavailable")
    }
    private fun parse(x:JSONObject):Hit{
        fun str(k:String)=if(x.isNull(k))"" else x.optString(k)
        val h=Hit(x.getLong("id"),str("trackName").ifBlank{str("name")},str("artistName"),str("albumName"),
            x.optDouble("duration",0.0),x.optBoolean("instrumental"),str("plainLyrics"),str("syncedLyrics"))
        require(h.id>0&&h.title.isNotBlank()){"Invalid LRCLIB record"}
        return h
    }
    suspend fun byId(id:Long)=parse(JSONObject(request("get/$id",emptyMap()))).also{require(it.id==id)}
    suspend fun search(title:String,artist:String,album:String="",broad:Boolean=false):List<Hit>{
        if(title.isBlank()&&artist.isBlank()&&album.isBlank())return emptyList()
        val fields=if(broad||title.isBlank())mapOf("q" to "$title $artist $album".trim())
            else mapOf("track_name" to title,"artist_name" to artist,"album_name" to album)
        val array=JSONArray(request("search",fields))
        return List(array.length()){i->runCatching{parse(array.getJSONObject(i))}.getOrNull()}.filterNotNull().filter{it.usable}
    }
    suspend fun match(t:Track):Hit?{
        val (name,artist)=t.queryNames()
        if(name.isBlank())return null
        val seconds=(t.duration/1000.0).roundToInt()
        if(artist.isNotBlank()){
            val args=mapOf("track_name" to name,"artist_name" to artist,"album_name" to t.album,
                "duration" to if(seconds in 1..3600)"$seconds" else "")
            try{
                val result=t.rank(parse(JSONObject(request("get",args))))
                if(result.usable&&result.score>=88)return result
            }catch(e:ProviderError){if(e.status !in listOf(400,404))throw e}
        }
        val first=search(name.keyText(),artist.keyText()).map{t.rank(it)}
        pick(first)?.let{return it}
        val alt=if(first.isEmpty())search(name.keyText(),artist.keyText(),broad=true)
            else if(t.album.isNotBlank())search(name,artist,t.album) else emptyList()
        val all=first+alt.map{t.rank(it)}
        return pick(all)?:if(all.isNotEmpty())throw ProviderError(409,"Uncertain match · choose manually") else null
    }
}
