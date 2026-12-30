package com.voidplayer.music

import java.text.Normalizer
import java.util.Locale
import java.nio.ByteBuffer
import kotlin.math.abs

data class WordCue(val ms:Long,val index:Int)
data class Line(val ms:Long,val words:String,val cues:List<WordCue> = emptyList())
private val clockTag=Regex("""\[(\d{1,6}):([0-5]?\d)(?:[.:](\d{1,3}))?]""")
private val wordTag=Regex("""<(\d{1,6}):([0-5]?\d)(?:[.:](\d{1,3}))?>""")
private val shiftTag=Regex("""(?i)\[offset:\s*([+-]?\d+)\s*]""")
private val infoTag=Regex("""(?i)^\s*\[(ar|ti|al|by|offset|length|re|ve|au|tool|id|la):.*]\s*$""")
private fun MatchResult.time()=groupValues[1].toLong()*60000+
    groupValues[2].toLong()*1000+groupValues[3].padEnd(3,'0').toLong()
fun parseLyrics(raw:String):List<Line>{
    val clean=raw.removePrefix("\uFEFF").replace("\r\n","\n").replace('\r','\n')
    val offset=shiftTag.find(clean)?.groupValues?.get(1)?.toIntOrNull()?:0
    val output=ArrayList<Line>()
    val plain=ArrayList<Line>()
    for(text in clean.lineSequence()){
        if(infoTag.matches(text))continue
        val stamps=clockTag.findAll(text).map{it.time()}.distinct().toList()
        if(stamps.isEmpty()){plain+=Line(-1,text);continue}
        val body=clockTag.replace(text,"").removePrefix(" ")
        val words=StringBuilder()
        val cues=mutableListOf<WordCue>()
        var index=0
        for(tag in wordTag.findAll(body)){
            words.append(body,index,tag.range.first)
            cues+=WordCue(tag.time(),words.length)
            index=tag.range.last+1
        }
        words.append(body,index,body.length)
        stamps.forEach{time->
            output+=Line((time-offset).coerceAtLeast(0),words.toString(),
                cues.map{it.copy(ms=(it.ms+time-stamps.first()-offset).coerceAtLeast(0))})
        }
    }
    if(output.isEmpty())return plain
    val sorted=output.distinct().sortedBy{it.ms}
    return buildList<Line>{
        for(line in sorted){
            val prev=lastOrNull()
            if(prev==null||prev.ms!=line.ms)add(line)
            else if(line.words.isNotEmpty()){
                removeAt(lastIndex)
                add(if(prev.words.isBlank())line else Line(line.ms,prev.words+"\n"+line.words,
                    prev.cues+line.cues.map{it.copy(index=it.index+prev.words.length+1)}))
            }
        }
    }
}
fun List<Line>.activeAt(position:Long):Int{
    if(isEmpty()||first().ms<0)return -1
    var lo=0;var hi=size
    while(lo<hi){
        val mid=(lo+hi) ushr 1
        if(this[mid].ms<=position)lo=mid+1 else hi=mid
    }
    return lo-1
}
fun lrcTime(ms:Long):String{
    val v=ms.coerceAtLeast(0)
    return String.format(Locale.ROOT,"[%02d:%02d.%03d]",v/60000,v/1000%60,v%1000)
}
fun decodeText(bytes:ByteArray):String{
    val name=when{
        bytes.size>=2 && bytes[0].toInt()==-1 && bytes[1].toInt()==-2 -> "UTF-16LE"
        bytes.size>=2 && bytes[0].toInt()==-2 && bytes[1].toInt()==-1 -> "UTF-16BE"
        else->"UTF-8"
    }
    val raw=runCatching{charset(name).newDecoder().decode(ByteBuffer.wrap(bytes)).toString()}
        .getOrElse{String(bytes,charset("windows-1252"))}.removePrefix("\uFEFF")
    require(raw.isNotBlank()&&'\u0000' !in raw){"Invalid text file"}
    return raw
}
data class Hit(val id:Long,val title:String,val artist:String,val album:String,val seconds:Double,
    val instrumental:Boolean,val plain:String,val synced:String,val score:Int=0){
    val usable get()=instrumental||plain.isNotBlank()||synced.isNotBlank()
}
private val noise=Regex("""(?i)\s*[\[(](?:official\s*)?(?:music video|audio|video|lyrics?|hd|4k|visualizer|official video)[^)\]]*[)\]]""")
private val guest=Regex("""(?i)\s*[\[(]?\s*\b(?:ft|feat|featuring)\.?\s+.*$""")
private val editions=Regex("""(?i)\b(live|acoustic|remix|instrumental|karaoke|extended|sped up|slowed|demo|radio edit|cover|nightcore|unplugged|version)\b""")
fun String.keyText()=Normalizer.normalize(this,Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    .replace(noise,"").replace(guest,"").replace(Regex("""\b(?:\d{4}\s+)?remaster(?:ed)?(?:\s+\d{4})?\b"""),"")
    .replace(Regex("""[^\p{L}\p{N}]+""")," ").trim()
fun Track.queryNames():Pair<String,String>{
    val base=file.substringBeforeLast('.').replace('_',' ').trim()
    val parts=base.replace(Regex("""^\d{1,2}[.) -]+"""),"").split(Regex("""\s+[-–—]\s+"""),limit=2)
    val inferred=parts.size==2 && (artist.isBlank()||artist.keyText()==parts.first().keyText())
    val useFile=title.isBlank()||title.keyText()==base.keyText()
    return (if(inferred&&useFile)parts.last() else title.ifBlank{base}) to
        artist.takeUnless{it.equals("<unknown>",true)}.orEmpty().ifBlank{if(inferred)parts.first() else ""}
}
private fun similarity(a:String,b:String):Double{
    if(a.isBlank()||b.isBlank())return 0.0
    if(a==b)return 1.0
    val x=a.split(" ").toSet();val y=b.split(" ").toSet()
    return 2.0*x.intersect(y).size/(x.size+y.size)
}
fun Track.rank(hit:Hit):Hit{
    val (song,performer)=queryNames()
    val a=song.keyText();val b=hit.title.keyText()
    val versionA=editions.findAll(a).map{it.value}.toSet()
    val versionB=editions.findAll(b).map{it.value}.toSet()
    val titleScore=similarity(a,b)
    val artistScore=similarity(performer.keyText(),hit.artist.keyText())
    val albumScore=similarity(album.keyText(),hit.album.keyText())
    val delta=abs(duration/1000.0-hit.seconds)
    val points=(45*titleScore+32*artistScore+8*albumScore+when{delta<=2->15;delta<=5->11;else->0}).toInt()
    val reliable=versionA==versionB && titleScore>=.92 && artistScore>=.9 && delta<=5 && duration>0 && hit.seconds>0
    return hit.copy(score=if(reliable)points else minOf(79,points))
}
fun pick(hits:List<Hit>):Hit?{
    val ranked=hits.filter{it.usable&&it.score>=88}.distinctBy{it.id}.sortedByDescending{it.score}
    val first=ranked.firstOrNull()?:return null
    if(ranked.drop(1).any{it.score>=first.score-2 && (it.album!=first.album||it.synced!=first.synced||it.plain!=first.plain||it.instrumental!=first.instrumental)})return null
    return first
}
