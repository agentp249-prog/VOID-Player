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

val homeParts=listOf("Continue listening","Recently played","Favorites","Recently added")
val Prefs.lists get()=keys.filter{it.startsWith("list:")||it.startsWith("rule:")}.sorted()
fun String.label()=substringAfter(':')
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable fun TrackRow(u:Ui,t:Track,checked:Boolean=false,action:()->Unit){
    Row(Modifier.fillMaxWidth().background(if(checked)fg.copy(.14f) else Color.Transparent).combinedClickable(onClick=action,onLongClick={u.detail=t}).padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Cover(t,Modifier.size(50.dp));Titles(t,Modifier.weight(1f))
        if(t.id.isDrive())Icon(painterResource(R.drawable.ic_cloud),if(t.kind=="Downloaded")"Downloaded" else "Cloud",Modifier.size(18.dp))
        Note(if(checked)"✓" else t.duration.clock())
        IconButton(onClick={u.detail=t},Modifier.semantics{contentDescription="Options for "+t.title}){Text("•••")}
    }
}
fun Ui.newList(ids:List<String> = emptyList()){
    ask("Playlist name"){name->if(name.isNotBlank()&&"list:$name" !in p)app.set("list:$name",ids.joinToString("\n").ifBlank{" "}) else info("Choose a unique name")}
}
class ViewCache {
    internal var home:Pair<Shelf,Map<String,List<Track>>>?=null
    fun homeFor(s:Shelf)=home?.takeIf{it.first===s}?.second.orEmpty()
    internal var collection:Pair<ViewKey,ViewRows>?=null
    internal var search:SearchPage?=null
}
internal data class ViewKey(val shelf:Shelf,val category:String,val group:String,val query:String,val order:String)
internal data class SearchPage(val shelf:Shelf,val q:String,val tracks:List<Track>,val groups:Map<String,List<String>>,val suggestions:List<String>)
internal data class ViewRows(
val source:List<Track> = emptyList(),val tracks:List<Track> = emptyList(),
val grouped:Map<String,List<Track>> = emptyMap(),val keys:List<String> = emptyList(),
val positions:List<Int> = emptyList()
)
@Composable fun Collection(u:Ui,route:String="Collection",initial:String="",initialGroup:String=""){
    var section by rememberSaveable{mutableStateOf(initial)}
    var subgroup by rememberSaveable{mutableStateOf(initialGroup)}
    val s=u.shelf;val p=prefs.current
    val root=route=="Library"
    var category by rememberSaveable{mutableStateOf("All songs")}
    var folder by rememberSaveable{mutableStateOf("")}
    val k=when(route){"Playlists"->"Playlists";"Library"->category;else->section}
    val g=if(root)folder else if(route=="Playlists")"" else subgroup
    fun setGroup(name:String){if(root)folder=name else subgroup=name}
    val manual=k.startsWith("list:")
    val ordering=p("sort$k","Original")
    var q by rememberSaveable(k,g){mutableStateOf("")}
    var selecting by rememberSaveable(k){mutableStateOf(false)}
    val ids=remember(k,p[k]){if(manual)p.ids(k)else emptyList()}
    // Keep the same request across playback events unless history affects the rows.
    val historyKey=if(usesPlayHistory(k,ordering))s else null
    val request=remember(s.all,s.p,historyKey,k,g,q,ordering){ViewKey(s,k,g,q,ordering)}
    val cached=u.views.collection?.takeIf{it.first==request}?.second
    val loaded by produceState<Pair<ViewKey,ViewRows>?>(cached?.let{request to it},request){
        if(cached!=null){value=request to cached;return@produceState}
        if(k=="Playlists"){value=request to ViewRows();return@produceState}
        if(q.isNotBlank())delay(95)
        val page=withContext(Dispatchers.Default){
            val source=s.collection(k)
            val grouped=if(k in groups)source.groupBy{it.group(k).norm()} else emptyMap()
            val base=if(g.isEmpty())source else grouped[g.norm()].orEmpty()
            val tracks=if(k in groups&&g=="")emptyList() else s.sort(if(q.isEmpty())base else base.filter{it.matches(q)},ordering)
            ViewRows(source,tracks,grouped,grouped.keys.filter{it.contains(q,true)}.sorted(),
            if(manual)ids.indices.filter{ids[it] in s.byId}else emptyList())
        }
        u.views.collection=request to page
        value=request to page
    }
    // Preserve lazy-list anchors while refreshing history-dependent rankings.
    val previousPage=loaded?.takeIf{(old,_)->
        old.shelf.all===s.all && old.shelf.p===s.p && old.category==k &&
            old.group==g && old.query==q && old.order==ordering
    }?.second
    val data=cached?:loaded?.takeIf{it.first==request}?.second?:previousPage?:ViewRows()
    val loading=loaded?.first!=request&&cached==null
    val source=data.source;val tracks=data.tracks;val grouped=data.grouped
    fun save(ids:List<String>)=u.app.set(k,ids.joinToString("\n").ifBlank{" "})
    var tools by rememberSaveable(k){mutableStateOf(false)}
    var manage by rememberSaveable(k){mutableStateOf(false)}
    val scroll=rememberLazyListState()
    val lesson=LocalGuide.current?.step
    LaunchedEffect(lesson){if(root&&lesson in listOf(4,8)){
        category="All songs";folder="";q="";selecting=false;scroll.scrollToItem(0)
    }}
    var previous by rememberSaveable{mutableStateOf(k+"|"+g)}
    LaunchedEffect(k,g){if(previous!=k+"|"+g){scroll.scrollToItem(0);previous=k+"|"+g}}
    BackHandler(selecting||g!=""){if(selecting){selecting=false;u.selected=emptySet()}else setGroup("")}
    LazyColumn(state=scroll,contentPadding=PaddingValues(horizontal=16.dp,vertical=10.dp)){
        item{
            Row(verticalAlignment=Alignment.CenterVertically){
                if(route=="Collection"||g!="")IconButton(onClick={if(g!="")setGroup("")else u.nav.popBackStack()},Modifier.semantics{contentDescription="Back"}){Text("←",fontSize=24.sp)}
                Text(if(g!="")g else if(root)"Your Library" else k.label(),Modifier.weight(1f).padding(vertical=10.dp),fontFamily=script,fontSize=34.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                if(manual||k.startsWith("rule:"))TextButton(onClick={manage=!manage}){Text("Edit")}
                if(k!="Playlists")IconButton(onClick={tools=!tools},Modifier.semantics{contentDescription="Sort and display"}){Glyph(4)}
            }
            if(root&&g==""){
                val choices=listOf("All songs","Playlists","Artists","Albums","Folders","Favorites")+categories.filterNot{it in listOf("All songs","Artists","Albums","Folders","Favorites","Playlists")}
                Box(Modifier.spot(8)){Options(choices,category){category=it;u.selected=emptySet()}}
                Strip{Pill("VØID Cloud"){u.go("VOID Cloud")};Pill("Downloads"){u.browse("Downloads")}}
            }
        }
        if(k=="Playlists"){
            item{Strip{Pill("New playlist",true){u.newList()};Pill("New smart list"){u.go("Rules")};Pill("Import M3U"){u.open("import")}}}
            items(p.lists+mixes,key={it}){name->
                Row(Modifier.fillMaxWidth().clickable{u.browse(name)}.padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    ListArt(u,name,false)
                    Column{Text(name.label());Note(if(name.startsWith("list:"))"${p.ids(name).size} tracks" else "Smart playlist")}
                }
            }
        }else{
            item{
                if(manual||k.startsWith("rule:")||k in mixes)ListArt(u,k,true)
                if(manage&&(manual||k.startsWith("rule:"))){
                    Strip{
                        if(manual)Pill("Add songs"){section="All songs";subgroup="";u.selected=emptySet();u.info("Select tracks and choose Add to list")}
                        Pill("Rename"){u.ask("Rename",k.label()){n->val dest=k.substringBefore(':')+":"+n
                                if(n.isNotBlank()&&dest !in p){u.app.change(dest to p(k),k to "","cover$dest" to p("cover$k"),"cover$k" to "");section=dest}else u.info("Choose a unique name")}}
                        Pill("Duplicate"){u.newList(source.map{it.id})}
                        Pill("Export M3U8"){u.export(k)}
                        Pill("Cover"){u.open("cover$k")}
                        Pill("Change scene"){u.app.set("cover$k",((p.num("cover$k")+1)%3).toString())}
                        Pill("Delete"){u.confirm("Delete playlist?"){u.app.change(k to "","cover$k" to "");u.nav.popBackStack()}}
                    }
                }
                OutlinedTextField(q,{q=it},Modifier.fillMaxWidth(),placeholder={Text("Search music")},leadingIcon={Glyph(1)},singleLine=true)
                Strip{
                    if(tracks.isNotEmpty()){
                        Pill("Play ${tracks.size}",true){u.play(tracks)};Pill("Shuffle"){u.play(tracks.shuffled())}
                        Pill(if(selecting)"Done" else "Select",selecting){selecting=!selecting;u.selected=emptySet()}
                        if(tools)Pill(if(p.on("grid"))"List" else "Grid"){u.app.toggle("grid")}
                    }
                }
                if(selecting)Strip{
                    Pill("All"){u.selected=tracks.map{it.id}.toSet()}
                    if(u.selected.isNotEmpty()){
                        Pill("Add to list · ${u.selected.size}",true){u.adding=u.selected.toList()}
                        Pill("Queue"){u.c.addMediaItems(u.selected.mapNotNull{s.byId[it]?.media()});u.info("Added to queue")}
                        if(manual)Pill("Remove"){save(ids.filterNot{it in u.selected});u.selected=emptySet()}
                    }}
                if(tools&&(g!=""||k !in groups))Options(listOf("Original")+sorts,ordering){u.app.set("sort$k",it)}
            }
            if(k in groups&&g==""){
                val keys=data.keys
                if(keys.isEmpty())item{Note(if(loading)"Loading…" else "No groups match this filter.")}
                items(keys,key={it}){key->val ts=grouped.getValue(key);val label=ts.first().group(k)
                    Row(Modifier.fillMaxWidth().clickable{setGroup(label);q=""}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        Cover(ts.first(),Modifier.size(60.dp));Text(label,Modifier.weight(1f));Note("${ts.size}  →")
                    }}
            }else{
                if(tracks.isEmpty())item{Note(if(loading)"Loading…" else if(q.isBlank())"No songs in this collection yet." else "No tracks match this filter.")}
                fun tap(i:Int){val id=tracks[i].id;if(selecting)u.selected=if(id in u.selected)u.selected-id else u.selected+id else u.play(tracks,i)}
                if(p.on("grid"))items((tracks.size+1)/2,key={row->if(manual)"row:$row" else "grid:"+tracks[row*2].id}){row->
                    val ts=tracks.subList(row*2,minOf(row*2+2,tracks.size))
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){ts.forEachIndexed{col,t->
                            Column(Modifier.weight(1f).then(if(root&&row==0&&col==0)Modifier.spot(4)else Modifier).clickable{tap(row*2+col)}.padding(vertical=8.dp)){
                                Cover(t,Modifier.fillMaxWidth().aspectRatio(1f));Titles(t);Pill(if(t.id in u.selected)"Selected" else "Options"){u.detail=t}
                            }}
                        if(ts.size==1)Spacer(Modifier.weight(1f))}
                }else itemsIndexed(tracks,key={i,t->if(manual)i.toString() else t.id}){i,t->
                    Box(if(root&&i==0)Modifier.spot(4) else Modifier){TrackRow(u,t,t.id in u.selected){tap(i)}}
                    if(manual&&manage&&q==""&&ordering=="Original"){
                        val ix=data.positions.getOrNull(i)?:-1
                        if(ix>=0)Strip{if(ix>0)Pill("↑ Up"){save(ids.move(ix,ix-1))};if(ix<ids.lastIndex)Pill("↓ Down"){save(ids.move(ix,ix+1))}
                            Pill("Remove"){save(ids.toMutableList().apply{removeAt(ix)})}}
                    }
                }
            }
        }
    }
}
@Composable fun Search(u:Ui){
    var input by rememberSaveable{mutableStateOf("")}
    val q=input.trim()
    val s=u.shelf;val recent=prefs.current.ids("recent")
    val cached=u.views.search?.takeIf{it.shelf===s&&it.q==q}
    val response by produceState<SearchPage?>(cached,q,s){
        if(cached!=null){value=cached;return@produceState}
        if(q.isNotEmpty())delay(90)
        val page=withContext(Dispatchers.Default){
            val matches=if(q.isEmpty())emptyList() else s.all.filterIndexed{index,t->
                if(index%256==0)ensureActive()
                t.matches(q)
            }
            val labels=if(q.isEmpty())emptyMap() else groups.take(6).associateWith{k->
                matches.asSequence().map{it.group(k)}.filter{it.contains(q,true)}.distinct().take(8).toList()
            }
            val suggestions=if(q.isEmpty())s.all.asSequence().map{it.artist}.filter{it.isNotBlank()}.distinct().take(12).toList() else emptyList()
            SearchPage(s,q,matches,labels,suggestions)
        }
        u.views.search=page
        value=page
    }
    val page=response?.takeIf{it.shelf===s&&it.q==q}?:cached
    var filter by rememberSaveable{mutableStateOf("All")}
    val results=remember(page,filter){when(filter){
        "All","Songs"->page?.tracks.orEmpty()
        "Cloud"->page?.tracks.orEmpty().filter{it.id.isDrive()||it.kind=="Local + cloud"}
        else->emptyList()
    }}
    val labelsByGroup=page?.groups.orEmpty()
    val suggestions=page?.suggestions.orEmpty()
    fun save(){if(!u.p.on("private"))u.app.set("recent",(listOf(q)+recent).distinct().take(10).joinToString("\n"))}
    LazyColumn(contentPadding=PaddingValues(18.dp)){
        item{Heading("Search",true)
            OutlinedTextField(input,{input=it},Modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(18.dp),leadingIcon={Glyph(1)},placeholder={Text("Songs, artists, albums…")},
                trailingIcon={if(input.isNotEmpty())IconButton(onClick={input=""},Modifier.semantics{contentDescription="Clear search"}){Text("×",fontSize=24.sp)}})
            Options(listOf("All","Songs","Artists","Albums","Playlists","Cloud"),filter){filter=it}
            if(q==""){
                if(recent.isNotEmpty())Heading("Recent searches");Strip{recent.forEach{Pill(it){input=it}};if(recent.isNotEmpty())Pill("Clear"){u.app.set("recent","")}}
                if(suggestions.isNotEmpty())Heading("Discover");Strip{suggestions.forEach{Pill(it){input=it}}}
            }else{
                val lists=(s.p.lists+mixes).filter{it.contains(q,true)}
                if(filter in listOf("All","Playlists")&&lists.isNotEmpty()){Heading("Playlists");Strip{lists.forEach{Pill(it.label()){save();u.browse(it)}}}}
                groups.take(6).filter{filter=="All"||filter==it}.forEach{k->
                    val labels=labelsByGroup[k].orEmpty()
                    if(labels.isNotEmpty()){Heading(k);Strip{labels.forEach{Pill(it){save();u.browse(k,it)}}}}
                }
                if(page==null)Note("Searching…")
                else if(results.isEmpty()&&(filter !in listOf("All","Playlists")||lists.isEmpty())&&labelsByGroup[filter].isNullOrEmpty())Note("No matches in this view.")
                else if(results.isNotEmpty())Heading("Songs · ${results.size}")
            }}
        itemsIndexed(results,key={_,t->t.id}){i,t->TrackRow(u,t){save();u.play(results,i)}}
    }
}
@Composable fun BuilderScreen(u:Ui){
    var rules by remember{mutableStateOf(listOf<String>())}
    var field by remember{mutableStateOf(fields.first())}
    var op by remember{mutableStateOf("contains")}
    var value by remember{mutableStateOf("")}
    var mode by remember{mutableStateOf("AND")}
    Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)){
        Heading("Smart playlist",true);Options(listOf("AND","OR"),mode){mode=it}
        rules.forEachIndexed{i,line->Pill(line.replace("|"," ")+"   ×"){rules=rules.filterIndexed{j,_->i!=j}}}
        Heading("Add a rule");Options(fields,field){field=it};Options(listOf("contains","=",">","<"),op){op=it}
        OutlinedTextField(value,{value=it},singleLine=true,label={Text(if(field=="Favorite")"true or false" else "Value")})
        if(value.isNotBlank())Pill("Add rule"){rules=rules+"$field|$op|$value";value=""}
        if(rules.isNotEmpty())Pill("Save smart playlist",true){u.ask("Name"){if(it.isNotBlank()&&"rule:$it" !in u.p){u.app.set("rule:$it",(listOf(mode)+rules).joinToString("\n"));u.nav.popBackStack()}else u.info("Choose a unique name")}}
    }
}
