package com.voidplayer.music

import android.text.format.Formatter
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.res.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable fun CloudPage(u:Ui){
    val session by u.app.drive.session.collectAsStateWithLifecycle()
    val space=session
    if(space==null){
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)){
            PageTop(u,"VØID Cloud")
            Landscape(Modifier.fillMaxWidth().aspectRatio(2.1f).clip(RoundedCornerShape(22.dp)),2)
            Heading("Your private library")
            Note("Sign in with a verified account to connect the matching Google Drive. Play local music without connecting. Uploads are optional.")
            Button(onClick={u.go("Account")}){Text("Open account")}
        }
    }else key(space.owner){DrivePanel(u,space)}
}
@Composable private fun DrivePanel(u:Ui,space:DriveSpace){
    val entries by space.entries.collectAsStateWithLifecycle()
    val active by space.connected.collectAsStateWithLifecycle()
    val busy by space.busy.collectAsStateWithLifecycle()
    val message by space.message.collectAsStateWithLifecycle()
    val storage by space.storage.collectAsStateWithLifecycle()
    val tasks by space.tasks.collectAsStateWithLifecycle()
    val sync by space.sync.collectAsStateWithLifecycle()
    val backup by space.backup.collectAsStateWithLifecycle()
    val wifi by space.wifi.collectAsStateWithLifecycle()
    var tab by rememberSaveable{mutableStateOf("Library")}
    var grouping by rememberSaveable{mutableStateOf("Songs")}
    var selection by remember{mutableStateOf(setOf<String>())}
    var query by rememberSaveable{mutableStateOf("")}
    fun size(n:Long)=Formatter.formatFileSize(u.app,n)
    val shelf=u.shelf
    val list=rememberLazyListState()
    LaunchedEffect(tab,grouping){list.scrollToItem(0)}
    LazyColumn(state=list,contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        item{
            PageTop(u,"VØID Cloud")
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(message.isNotBlank())Note(message)
            if(active){
                Note(storage.ifBlank{"Private Google Drive · "+entries.size+" tracks"})
                Options(listOf("Library","Upload","Transfers","Privacy"),tab){tab=it;query=""}
            }
        }
        if(!active||tab=="Privacy"){
            item{
                Heading("Your Drive, your choice")
                Note("Allow VØID to manage the files it creates in your Google Drive. Use the same Google account as your verified sign-in. No Gmail access. Music uploads require your approval.")
                ConnectDrive(space)
                if(active){
                    SwitchLine("Wi-Fi only for uploads",wifi){
                        space.wifi.value=!wifi
                        space.prefs.edit().putBoolean("wifi",space.wifi.value).apply()
                    }
                    SwitchLine("Refresh Drive library automatically",sync){space.setSync(!sync)}
                    Note("Auto refresh reads the catalog. It never uploads audio. Downloads use your device storage.")
                    SwitchLine("Back up future library additions",backup){
                        if(backup)space.action{setBackup(false)}
                        else u.confirm("Automatically upload all newly indexed tracks to this Drive, including future scans? Only enable if you have rights to all additions. Existing tracks are excluded."){
                            space.action{setBackup(true)}
                        }
                    }
                    Note("Checks about every six hours. Turning off stops new selections. Cancel queued files in Transfers.")
                    BackupActions(u,space)
                    Heading("Manage access")
                    Note("Disconnect stops Drive transfers and hides the library here. To revoke Google's grant, remove VØID in your Google Account connections.")
                    Pill("Disconnect Drive"){u.confirm("Disconnect this Drive and stop transfers? Local music stays on this device."){space.disconnect()}}
                    Pill("Delete managed cloud data"){u.confirm("Permanently delete all private VØID audio and music snapshots in this Drive? Originals on your phone are kept."){space.action{setBackup(false);this.tasks.value.filter{it.pending()}.forEach{stop(it,true)};deleteManaged()}}}
                }
            }
        }else if(tab=="Library"){
            item{
                Strip{Pill("Refresh",true){space.action{refresh()}};Pill("Downloads"){u.browse("Downloads")}}
                OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search your Drive")})
                if(entries.isEmpty()&&!busy)Note("No uploaded music yet. Choose Upload or refresh after uploading on another device.")
            }
            val rows=entries.filter{it.track.matches(query)}
            itemsIndexed(rows,key={_,row->row.hash}){i,row->
                Column{
                    if(!row.hidden)TrackRow(u,row.playable){u.play(rows.filterNot{it.hidden}.map{it.playable},rows.take(i).count{!it.hidden})}
                    else Text(row.track.title)
                    Note(if(row.hidden)"Removed from library" else row.label+" · "+size(row.track.size))
                    Strip{
                        if(row.downloaded)Pill("Remove download"){u.confirm("Remove the offline copy only?"){space.action{offline(row.hash).delete();load()}}}
                        else if(row.local==null&&!row.hidden)Pill("Download"){space.queue(listOf(row.track),true);tab="Transfers"}
                        Pill(if(row.hidden)"Restore" else "Hide from library"){space.action{changeRemote(row,false)}}
                        Pill("Delete from Drive"){u.confirm("Permanently delete "+row.track.title+" from Google Drive? This cannot be undone."){space.action{changeRemote(row,true)}}}
                    }
                    HorizontalDivider(color=fg.copy(.1f))
                }
            }
        }else if(tab=="Upload"){
            val local=shelf.all.filterNot{it.id.isDrive()}
            val chosen=local.filter{it.id in selection}
            val total=chosen.sumOf{it.size}
            item{
                Heading("Select local files")
                Options(listOf("Songs","Albums","Playlists"),grouping){grouping=it;query=""}
                Strip{Pill("Entire library"){selection=local.mapTo(hashSetOf()){it.id}};Pill("Clear"){selection=emptySet()}}
                Note(chosen.size.toString()+" selected  ·  "+size(total))
                Button(enabled=chosen.isNotEmpty(),onClick={
                    u.confirm("Upload "+chosen.size+" files ("+size(total)+") to your private Drive? Confirm you have the rights to store this music."){
                        space.action{queue(chosen)};selection=emptySet();tab="Transfers"
                    }
                }){Text("Review upload")}
                OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Filter selection")})
            }
            fun toggle(ids:List<String>){selection=if(ids.all{it in selection})selection-ids.toSet() else selection+ids}
            if(grouping=="Songs"){
                items(local.filter{it.matches(query)},key={it.id}){song->SwitchLine(song.title+" · "+song.artist,song.id in selection){toggle(listOf(song.id))}}
            }else{
                val groups=if(grouping=="Albums")local.groupBy{it.group("Albums")+" · "+it.albumArtist.ifBlank{it.artist}}.mapValues{it.value.map{t->t.id}}
                    else shelf.p.lists.associateWith{k->shelf.collection(k).filterNot{it.id.isDrive()}.map{it.id}}
                items(groups.keys.filter{it.contains(query,true)&&groups[it]!!.isNotEmpty()},key={it}){name->
                    val ids=groups.getValue(name)
                    SwitchLine(name.label()+" · "+ids.size,ids.all{it in selection}){toggle(ids)}
                }
            }
        }else{
            val visible=tasks.filterNot{it.state=="Canceled"}
            val total=visible.sumOf{it.size}
            item{
                val complete=visible.count{it.state=="Complete"}
                Heading("$complete / ${visible.size} complete")
                LinearProgressIndicator({visible.sumOf{it.bytes}.toFloat()/total.coerceAtLeast(1)},Modifier.fillMaxWidth())
                Note("${visible.size-complete} remaining · "+size(total)+if(wifi)" · Wi-Fi uploads" else "")
                if(visible.isEmpty())Note("Select tracks in Upload or download them from your Drive library.")
            }
            items(visible,key={it.key}){t->
                Column(Modifier.padding(vertical=8.dp)){
                    Text(t.title)
                    Note((if(t.down)"Download" else "Upload")+" · "+t.state+" · "+size(t.bytes)+" / "+size(t.size))
                    LinearProgressIndicator({t.bytes.toFloat()/t.size.coerceAtLeast(1)},Modifier.fillMaxWidth())
                    if(t.issue.isNotEmpty())Note(t.issue)
                    if(t.state!="Complete")Strip{
                        if(t.pending())Pill("Pause"){space.stop(t,false)}
                        else Pill(if(t.state=="Paused")"Resume" else "Retry"){space.enqueue(t)}
                        Pill("Cancel"){space.stop(t,true)}
                    }
                }
            }
        }
    }
}

