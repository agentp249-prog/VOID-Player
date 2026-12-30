package com.voidplayer.music

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class InkTest {
    private val t=Track("a"," Echo ","Sora",duration=70000,year=1997,file="A.FLAC",hz=96000,bits=24)
    private val b=t.copy(id="b",title="echo",artist=" sora ",duration=71000,year=2004)
    private val e=Event("a",900,8,1,0,12)
    private val s=Shelf(listOf(b,t),listOf(e),mapOf("fav"+"a" to "1","list:test" to "a\nb","rule:test" to "AND\nFavorite|=|true\nYear|<|2000","rule:any" to "OR\nPlays|>|0\nYear|>|2000"),1000,12)
    @Test fun normalize(){assertEquals("a b"," A  B ".norm())}
    @Test fun duplicate(){assertEquals(2,duplicates(s.all).size);assertTrue(duplicates(listOf(t,b.copy(duration=91000))).isEmpty())}
    @Test fun sorting(){assertEquals(b,s.sort(listOf(t,b),"Year").first());assertEquals(t,s.sort(s.all,"Play count").first())}
    @Test fun metadata(){assertTrue(t.hires);assertFalse(t.copy(bits=16).hires);assertEquals("1990s",t.group("Decades"))}
    @Test fun search(){assertTrue(b.matches("OrA"));assertTrue(t.matches("199"));assertFalse(t.matches("1998"))}
    @Test fun lists(){assertEquals(listOf(t,b),s.collection("list:test"))}
    @Test fun smart(){assertEquals(listOf(t),s.collection("rule:test"));assertEquals(2,s.collection("rule:any").size)}
    @Test fun scoring(){assertTrue(s.score(t)>s.score(b));assertEquals(b,s.collection("Never played").single());assertEquals(1,s.plays(t))}
    @Test fun queueMove(){assertEquals(listOf(b,t),listOf(t,b).move(0,1));assertEquals(listOf(t),listOf(t).move(0,-1))}
    @Test fun timing(){assertEquals(listOf(1200L,62345L),parseLyrics("[01:02.345][00:01.2]test").map{it.ms});assertEquals("日本語",parseLyrics("日本語").single().words)}
    @Test fun filters(){assertFalse(visible(t,mapOf("min" to "80")));assertFalse(visible(b.copy(folder="Music/Voice/"),mapOf("exclude" to "voice")))}
    @Test fun signal(){
        val peak=Peak(1000,6,48000,2)
        val output=List(4800){peak.run(sin(2*PI*it/48),0)}
        assertEquals(10.0.pow(.3),output.takeLast(480).max(),.01)
        assertEquals(0.0,peak.run(0.0,1),0.0)
        val bins=spectrum(FloatArray(512){(.1*sin(2*PI*it*7/512)).toFloat()})
        assertEquals(6,bins.indices.maxBy { bins[it] })
    }
    @Test fun embedded(){
        val bytes="ID3".toByteArray()+byteArrayOf(3,0,0,0,0,0,19)+"USLT".toByteArray()+byteArrayOf(0,0,0,9,0,0,3)+"eng".toByteArray()+byteArrayOf(0)+"test".toByteArray()
        assertEquals("test",embeddedLyrics(bytes.inputStream()))
        assertNull(embeddedLyrics(bytes.take(18).toByteArray().inputStream()))
    }
    @Test fun presets(){assertEquals(14,presets.size);assertTrue(presets.values.all{it.split(",").size==10})}
}
