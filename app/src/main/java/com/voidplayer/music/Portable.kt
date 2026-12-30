package com.voidplayer.music

import androidx.compose.runtime.Composable
import androidx.datastore.preferences.core.*
import androidx.room.withTransaction
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import org.json.*

private val portableKeys=setOf("appearance","theme","mono","glassOpacity","layout","motionMode","classic","typeface","intensity","speed","pitch","balance","lyricStyle","lyricFont","colorPrimary","colorAccent","colorText","colorBackground")

@Composable fun BackupActions(u:Ui,space:DriveSpace){
    Heading("Portable snapshots")
    Note("Back up named playlists, likes and listening history for uploaded tracks, plus appearance and playback settings. Restore merges lists and history and applies the newest snapshot’s settings.")
    Strip{
        Pill("Save snapshot"){u.confirm("Save a private metadata snapshot in Drive? Only uploaded tracks are matched."){space.action{saveSnapshot()}}}
        Pill("Merge latest"){u.confirm("Merge the newest Drive snapshot into this device and apply its settings?"){space.action{mergeSnapshot()}}}
    }
}
private suspend fun DriveSpace.saveSnapshot(){
    refresh()
    val p=app.prefs.value
    val lookup=entries.value.filterNot{it.hidden}.associate{it.playable.id to it.hash}
    val lists=JSONObject()
    p.lists.filter{it.startsWith("list:")}.forEach{k->lists.put(k,JSONArray(p.ids(k).mapNotNull{lookup[it]}))}
    val history=JSONArray()
    app.dao.eventsOnce().forEach{e->lookup[e.song]?.let{history.put(JSONArray(listOf(it,e.stamp,e.seconds,e.plays,e.skips,e.hour)))}}
    val content=JSONObject().put("version",1).put("owner",owner).put("playlists",lists)
        .put("likes",JSONArray(lookup.filterKeys{p.on("fav"+it)}.values.toList())).put("history",history)
        .put("settings",JSONObject(p.filterKeys{it in portableKeys}))
    val meta=JSONObject().put("name","VOID Library "+System.currentTimeMillis()+".json")
        .put("parents",JSONArray(listOf(ensureFolder()))).put("appProperties",properties("snapshot"))
    val body=MultipartBody.Builder().setType("multipart/related".toMediaType()).addPart(meta.jsonBody()).addPart(content.jsonBody()).build()
    send(Request.Builder().url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart").post(body).build()).close()
    message.value="Snapshot saved."
}
private suspend fun DriveSpace.mergeSnapshot(){
    refresh()
    val snapshot=JSONArray(prefs.getString("files","[]")).objects()
        .filter{it.getJSONObject("appProperties").optString("kind")=="snapshot"}.maxByOrNull{it.optString("modifiedTime")}
        ?:throw DriveIssue("No portable snapshot found.")
    val obj=media(snapshot.getString("id")).use{JSONObject(it.body!!.string())}
    require(obj.getInt("version")==1&&obj.getString("owner")==owner)
    val songs=entries.value.filterNot{it.hidden}.associate{it.hash to it.playable.id}
    fun JSONArray.ids()=(0 until length()).mapNotNull{songs[optString(it)]}
    val settings=obj.getJSONObject("settings")
    val lists=obj.getJSONObject("playlists")
    checkOwner()
    app.storage.edit{v->
        checkOwner()
        portableKeys.filter{settings.has(it)}.forEach{key->
            val text=settings.getString(key)
            if(text.length<=100)v[stringPreferencesKey(key)]=text
        }
        for(k in lists.keys())if(k.startsWith("list:")&&k.length<=200){
            val key=stringPreferencesKey(k)
            val merged=mergeList(v[key].orEmpty().lines().filter{it.isNotBlank()},lists.getJSONArray(k).ids())
            if(merged.isNotEmpty())v[key]=merged.joinToString("\n")
        }
        obj.getJSONArray("likes").ids().forEach{v[stringPreferencesKey("fav"+it)]="1"}
    }
    app.db.withTransaction{
        checkOwner()
        val known=app.dao.eventsOnce().mapTo(hashSetOf()){it.copy(key=0)}
        val history=obj.getJSONArray("history")
        for(i in 0 until history.length()){
            val row=history.getJSONArray(i)
            val song=songs[row.getString(0)]?:continue
            val event=Event(song,row.getLong(1),row.getInt(2),row.getInt(3),row.getInt(4),row.getInt(5))
            if(event.seconds>=0&&event.plays in 0..1&&event.skips in 0..1&&event.hour in 0..23&&known.add(event))app.dao.record(event)
        }
    }
    message.value="Snapshot merged. Unmatched songs were skipped."
}

