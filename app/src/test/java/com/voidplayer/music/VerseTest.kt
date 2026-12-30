package com.voidplayer.music

import org.junit.Assert.*
import org.junit.Test

class VerseTest {
    private val track=Track("uri","Dawn (Official Video)","Studio","Sky",duration=120000)
    private val exact=Hit(43,"Dawn","Studio","Sky",120.0,false,"a","[00:01]a")
    @Test fun clocks() {
        val lines=parseLyrics("[ti:t]\r\n[offset:+250]\n[01:02.3][00:03.04]x\n[00:01.234]y")
        assertEquals(listOf(984L,2790L,62050L),lines.map{it.ms})
        assertEquals(-1,lines.activeAt(983))
        assertEquals(0,lines.activeAt(984))
        assertEquals(2,lines.activeAt(Long.MAX_VALUE))
        assertEquals(1,lines.activeAt(2800))
    }
    @Test fun merge(){
        val lines=parseLyrics("[00:60]invalid\n[00:01]a\n[00:01]a\n[00:01]b\n[00:02]")
        assertEquals(listOf("a\nb",""),lines.map{it.words})
    }
    @Test fun enhanced(){
        val line=parseLyrics("[00:01][00:04]<00:01>朝<00:01.50>日").last()
        assertEquals("朝日",line.words)
        assertEquals(listOf(WordCue(4000,0),WordCue(4500,1)),line.cues)
    }
    @Test fun multilingual(){
        val text="सुबह\nنور\n朝"
        assertEquals(text,decodeText(text.toByteArray(Charsets.UTF_16)))
        assertEquals(text,decodeText(text.toByteArray()))
        assertEquals(-1,parseLyrics(text).activeAt(5000))
    }
    @Test fun syltFrames(){
        val b=byteArrayOf(3,101,110,103,2,1,0,65,0,0,0,3,-24)
        assertEquals("[00:01.000]A",sylt(b))
        b[4]=1
        assertNull(sylt(b))
    }
    @Test fun confidence(){
        assertEquals(100,track.rank(exact).score)
        for(h in listOf(exact.copy(title="Dawn live"),exact.copy(seconds=130.0),exact.copy(artist="Other")))
            assertNull(pick(listOf(track.rank(h))))
    }
    @Test fun ambiguity(){
        val h=track.rank(exact)
        assertNull(pick(listOf(h,h.copy(id=45,synced="other"))))
        assertEquals(h,pick(listOf(h,h)))
        assertTrue(h.copy(instrumental=true,plain="",synced="").usable)
    }
    @Test fun contentNames(){
        assertNotEquals(digest("a".toByteArray()),digest("b".toByteArray()))
        assertEquals(64,digest("a".toByteArray()).length)
    }
    @Test fun filenames(){
        assertEquals("Dawn" to "Studio",Track("uri","",file="02 Studio - Dawn.mp3").queryNames())
    }
}
