package com.voidplayer.music

import java.io.*

private fun ByteArray.uint(pos:Int,little:Boolean=false):Int{
    var n=0
    repeat(4){i->n=n*256+(this[pos+if(little)3-i else i].toInt() and 255)}
    return n
}
private fun ByteArray.findBytes(marker:ByteArray):Int{
    for(i in 0..size-marker.size)if(marker.indices.all{j->this[i+j]==marker[j]})return i
    return -1
}
// SYLT timestamp unit 2 is milliseconds. MPEG frame clocks need an independent frame index.
fun sylt(b:ByteArray):String?=runCatching{
    if(b.size<7||b[4].toInt()!=2)return null
    val encoding=listOf(Charsets.ISO_8859_1,Charsets.UTF_16,Charsets.UTF_16BE,Charsets.UTF_8)[b[0].toInt()]
    val step=if(b[0].toInt() in 1..2)2 else 1
    var i=6
    fun field():String{
        val start=i
        while(i+step<=b.size&&(b[i].toInt()!=0||step==2&&b[i+1].toInt()!=0))i+=step
        val result=String(b,start,i-start,encoding)
        i+=step
        return result
    }
    field()
    val lines=mutableListOf<String>()
    while(i<b.size){
        val text=field()
        if(i+4>b.size)break
        val time=b.uint(i);i+=4
        if(time>=0)lines+=lrcTime(time.toLong())+text.trim('\r','\n')
    }
    lines.joinToString("\n").ifBlank{null}
}.getOrNull()
fun additionalTags(input:InputStream):String?=runCatching{
    val output=ByteArrayOutputStream()
    val block=ByteArray(16384)
    while(output.size()<2097152){
        val n=input.read(block)
        if(n<=0)break
        output.write(block,0,n)
    }
    val b=output.toByteArray()
    val marker=b.findBytes(byteArrayOf(0xa9.toByte(),108,121,114))
    if(marker>=4&&marker+20<b.size&&String(b,marker+8,4,Charsets.US_ASCII)=="data"){
        val n=b.uint(marker+4)-16
        if(n in 1..(b.size-marker-20))return decodeText(b.copyOfRange(marker+20,marker+20+n))
    }
    if(String(b,0,4,Charsets.US_ASCII)!="fLaC"&&String(b,0,4,Charsets.US_ASCII)!="OggS")return null
    for(tag in listOf("SYNCEDLYRICS=","LYRICS=","UNSYNCEDLYRICS=","lyrics=","Lyrics=")){
        val start=b.findBytes(tag.toByteArray())
        if(start<4)continue
        val bytes=b.uint(start-4,true)
        if(bytes in tag.length+1..(b.size-start)){
            val raw=decodeText(b.copyOfRange(start+tag.length,start+bytes))
            if(raw.none{it=='\uFFFD'})return raw
        }
    }
    null
}.getOrNull()
