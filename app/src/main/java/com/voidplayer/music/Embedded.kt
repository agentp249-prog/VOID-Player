package com.voidplayer.music

import java.io.DataInputStream
import java.io.InputStream

// Read only bounded ID3v2.3 / 2.4 uncompressed, unsynchronized lyrics frames.
fun embeddedLyrics(stream:InputStream):String? = runCatching {
    val input=DataInputStream(stream)
    fun bytes(n:Int)=ByteArray(n).also{input.readFully(it)}
    fun length(sync:Boolean):Int=bytes(4).fold(0){total,v->
        val b=v.toInt() and 255
        require(!sync||b<128)
        (total shl if(sync)7 else 8) or b
    }
    if(String(bytes(3))!="ID3")return null
    val version=input.readUnsignedByte()
    input.readUnsignedByte()
    if(version !in 3..4||input.readUnsignedByte() and 0xc0 !=0)return null
    var left=length(true)
    if(left !in 10..16777216)return null
    while(left>=10){
        val name=String(bytes(4))
        val n=length(version==4)
        val flags=input.readUnsignedShort()
        if(n !in 1..left-10)return null
        if(name=="SYLT"&&flags==0&&n>6){sylt(bytes(n))?.let{return it};left-=10+n;continue}
        if(name=="USLT"&&flags==0&&n in 5..300000){
            val data=bytes(n)
            val encoding=listOf(Charsets.ISO_8859_1,Charsets.UTF_16,Charsets.UTF_16BE,Charsets.UTF_8).getOrNull(data[0].toInt())?:return null
            return String(data,4,n-4,encoding).substringAfter('\u0000',"").trim('\u0000','\uFEFF',' ').ifBlank{null}
        }
        var skip=n
        while(skip>0){val done=input.skipBytes(skip);if(done==0)return null;skip-=done}
        left-=10+n
    }
    null
}.getOrNull()

