package com.voidplayer.music

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.Locale

@Entity(indices=[Index("artist"),Index("album"),Index("title")])
data class Track(@PrimaryKey val id:String,val title:String,val artist:String="",val album:String="",
val albumArtist:String="",val genre:String="",val year:Int=0,val number:Int=0,val disc:Int=0,
val duration:Long=0,val size:Long=0,val added:Long=0,val modified:Long=0,val folder:String="",
val file:String="",val bitrate:Int=0,val hz:Int=0,val bits:Int=0,val channels:Int=0,val art:String="",
val kind:String="") {
    val format get()=file.substringAfterLast('.',"").uppercase()
    val hires get()=hz>48000 && bits>=24 && format in listOf("FLAC","WAV","ALAC")
    @Ignore val titleKey=title.norm()
    @Ignore val artistKey=artist.norm()
    @Ignore val albumKey=album.norm()
    fun matches(q:String)=q.isEmpty()||title.contains(q,true)||artist.contains(q,true)||
    album.contains(q,true)||albumArtist.contains(q,true)||genre.contains(q,true)||
    folder.contains(q,true)||file.contains(q,true)||year.toString().contains(q,true)
}
@Entity(indices=[Index("song"),Index("stamp")])
data class Event(val song:String,val stamp:Long,val seconds:Int,val plays:Int,val skips:Int,val hour:Int,
@PrimaryKey(autoGenerate=true) val key:Long=0)
@Dao interface Catalog {
    @Query("SELECT * FROM Track ORDER BY title COLLATE NOCASE") fun tracks():Flow<List<Track>>
    @Query("SELECT * FROM Event ORDER BY stamp DESC") fun events():Flow<List<Event>>
    @Query("SELECT * FROM Event") suspend fun eventsOnce():List<Event>
    @Query("SELECT * FROM Track") suspend fun snapshot():List<Track>
    @Query("SELECT * FROM Track WHERE id IN (:ids)") suspend fun lookup(ids:List<String>):List<Track>
    @Query("SELECT id FROM Track") suspend fun keys():List<String>
    @Query("DELETE FROM Track WHERE id IN (:ids)") suspend fun removeKeys(ids:List<String>)
    @Upsert suspend fun put(t:List<Track>)
    @Delete suspend fun remove(t:List<Track>)
    @Insert suspend fun record(e:Event)
    @Query("DELETE FROM Event") suspend fun clear()
}
@Database(entities=[Track::class,Event::class,Sheet::class,TaskRow::class],version=2)
abstract class Vault:RoomDatabase(){ abstract fun catalog():Catalog; abstract fun sheets():Sheets }

typealias Prefs=Map<String,String>
operator fun Prefs.invoke(key:String,default:String="")=get(key)?:default
fun Prefs.on(key:String)=get(key)=="1"
fun Prefs.num(key:String,d:Int=0)=get(key)?.toIntOrNull()?:d
fun Prefs.ids(key:String)=invoke(key).lines().filter{it.isNotBlank()}
private val gaps=Regex("\\s+")
fun String.norm():String {
    val key=trim().lowercase(Locale.ROOT)
    return if("  " in key || key.any{it<' '})gaps.replace(key," ") else key
}
fun Long.clock()="%d:%02d".format(this/60000,this/1000%60)
fun <T> List<T>.move(i:Int,j:Int)=toMutableList().apply{if(i in indices && j in indices)add(j,removeAt(i))}
fun duplicates(list:List<Track>)=list.groupBy{it.titleKey to it.artistKey}.values.flatMap{group->
    group.sortedBy{it.duration}.zipWithNext().filter{it.second.duration-it.first.duration<=2000}.flatMap{listOf(it.first,it.second)}
}.distinct()
val groups=listOf("Artists","Album artists","Albums","Genres","Folders","Years","Decades","Formats")
val categories=listOf("All songs","Playlists","Favorites","Recently added","Recently played","Most played","Never played","Frequently skipped","High resolution","Possible duplicates")+groups
val mixes=listOf("VØID Mix","Daily Mix","On repeat","Forgotten favorites","Rediscover","Late night","Artist mix","Genre mix","Decade mix","Anime OST")
val sorts=listOf("Title A–Z","Title Z–A","Artist","Album","Track number","Year","Date added","Date modified","Duration","Size","Play count","Last played","Bitrate")
val fields=listOf("Artist","Album","Genre","Year","Seconds","Favorite","Plays","Skips","Added days ago","Played days ago","Format","Tag")
fun Track.group(k:String)=when(k){
    "Artists"->artist;"Album artists"->albumArtist.ifBlank{artist};"Albums"->album;"Genres"->genre
    "Folders"->folder;"Years"->if(year>0)"$year" else "";"Decades"->if(year>0)"${year/10}0s" else ""
    else->format
}.ifBlank{"Unknown"}

class Shelf(val all:List<Track>,val history:List<Event>,val p:Prefs,val now:Long=System.currentTimeMillis(),val hour:Int=java.util.Calendar.getInstance().get(11)){
    val byId=all.associateBy{it.id}
    val logs=history.groupBy{it.song}
    fun events(t:Track)=logs[t.id].orEmpty()
    fun plays(t:Track)=events(t).sumOf{it.plays}
    fun last(t:Track)=events(t).firstOrNull()?.stamp?:0L
    fun skips(t:Track)=events(t).sumOf{it.skips}
    fun fav(t:Track)=p.on("fav"+t.id)
    private val artists by lazy {all.groupBy{it.artistKey}.mapValues{it.value.sumOf(::plays)}}
    private val genres by lazy {all.groupBy{it.genre.norm()}.mapValues{it.value.sumOf(::plays)}}
    fun score(t:Track):Double=(if(fav(t))5.0 else 0.0)+plays(t)*2-skips(t)*3+
    events(t).sumOf{it.seconds}/300.0+(artists[t.artistKey]?:0)*0.3+(genres[t.genre.norm()]?:0)*0.1+
    events(t).count{it.hour==hour}-(if(now-last(t)<86400000)2 else 0)
    fun rule(t:Track,line:String):Boolean{
        val r=line.split("|",limit=3)
        if(r.size!=3)return false
        val value=when(r[0]){
            "Artist"->t.artist;"Album"->t.album;"Genre"->t.genre;"Year"->t.year;"Seconds"->t.duration/1000
            "Favorite"->fav(t);"Plays"->plays(t);"Skips"->skips(t);"Added days ago"->(now-t.added)/86400000
            "Played days ago"->if(last(t)==0L)return false else (now-last(t))/86400000
            "Format"->t.format;else->p("tag"+t.id)
        }.toString()
        val n=value.toDoubleOrNull();val v=r[2].toDoubleOrNull()
        return when(r[1]){"contains"->value.contains(r[2],true);">"->n!=null&&v!=null&&n>v;"<"->n!=null&&v!=null&&n<v;else->value.equals(r[2],true)}
    }
    fun collection(k:String):List<Track>{
        val ranked by lazy{
            // Score once per song, preserving the original tie order.
            all.map{it to score(it)}.sortedByDescending{it.second}.map{it.first}
        }
        return when(k){
            "Downloads"->all.filter{it.kind=="Downloaded"}
            "Favorites"->all.filter(::fav)
            "Recently added"->all.sortedByDescending{it.added}
            "Recently played"->all.filter{last(it)>0}.sortedByDescending(::last)
            "Most played","On repeat"->all.filter{plays(it)>0}.sortedByDescending(::plays)
            "Never played"->all.filter{plays(it)==0}
            "Frequently skipped"->all.filter{skips(it)>0}.sortedByDescending(::skips)
            "High resolution"->all.filter{it.hires}
            "Possible duplicates"->duplicates(all)
            "Forgotten favorites"->all.filter{fav(it)&&now-last(it)>2592000000L}
            "Rediscover"->all.filter{last(it)>0&&now-last(it)>1209600000L}.sortedBy(::last)
            "Late night"->all.filter{events(it).any{e->e.hour>=22||e.hour<5}||p("tag"+it.id).contains("night",true)}
            "Anime OST"->all.filter{Regex("(?i)anime|アニメ").containsMatchIn(it.genre+" "+it.album+" "+p("tag"+it.id))}
            "VØID Mix"->ranked.take(50)
            "Daily Mix"->ranked.take(100).shuffled(kotlin.random.Random(now/86400000)).take(30)
            "Artist mix","Genre mix","Decade mix"->{val key=when(k){"Artist mix"->"Artists";"Genre mix"->"Genres";else->"Decades"}
                val seed=ranked.firstOrNull{it.group(key)!="Unknown"};ranked.filter{it.group(key)==seed?.group(key)}}
            else->if(k.startsWith("list:"))p.ids(k).mapNotNull(byId::get) else if(k.startsWith("rule:")){
                val rules=p.ids(k);all.filter{t->if(rules.firstOrNull()=="OR")rules.drop(1).any{rule(t,it)} else rules.drop(1).all{rule(t,it)}}
            }else all
        }}
    fun sort(items:List<Track>,order:String)=when(order){
        sorts[0]->items.sortedBy{it.titleKey};sorts[1]->items.sortedByDescending{it.titleKey}
        "Artist"->items.sortedBy{it.artistKey};"Album"->items.sortedBy{it.albumKey}
        "Track number"->items.sortedBy{it.disc*1000+it.number};"Year"->items.sortedByDescending{it.year}
        "Date added"->items.sortedByDescending{it.added};"Date modified"->items.sortedByDescending{it.modified}
        "Duration"->items.sortedByDescending{it.duration};"Size"->items.sortedByDescending{it.size}
        "Play count"->items.sortedByDescending(::plays);"Last played"->items.sortedByDescending(::last)
        "Bitrate"->items.sortedByDescending{it.bitrate};else->items
    }
}


internal fun usesPlayHistory(category:String,order:String):Boolean =
    order=="Play count" || order=="Last played" ||
        !(category in groups || category.startsWith("list:") || category in listOf(
            "All songs","Playlists","Favorites","Recently added","Downloads",
            "High resolution","Possible duplicates","Anime OST"))

internal inline fun sameQueue(tracks:List<Track>,count:Int,idAt:(Int)->String):Boolean =
    tracks.size==count && tracks.indices.all{tracks[it].id==idAt(it)}
