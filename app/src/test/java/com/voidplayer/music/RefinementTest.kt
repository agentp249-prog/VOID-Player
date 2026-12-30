package com.voidplayer.music

import org.junit.Assert.*
import org.junit.Test

class RefinementTest {
    @Test fun mergedLinesKeepGenuineCues(){
        val row=parseLyrics("[00:01]<00:01>North\n[00:01]<00:02>South").single()
        assertEquals("North\nSouth",row.words)
        assertEquals(listOf(WordCue(1000L,0),WordCue(2000L,6)),row.cues)
    }
    @Test fun silentBreakAndBackwardSeek(){
        val lines=parseLyrics("[00:02]First\n[00:05]\n[00:12]Last")
        assertEquals(2,lines.activeAt(12670))
        assertEquals("",lines[lines.activeAt(7000)].words)
        assertEquals(0,lines.activeAt(2000))
        assertEquals(-1,lines.activeAt(1999))
    }
    @Test fun plainDoesNotFollowPlayback(){
        val lines=parseLyrics("[02:99]invalid\nUntimed")
        assertEquals(-1,lines.activeAt(999999))
    }
    @Test fun rankedResultsStayStable(){
        val tracks=List(1200){Track("t$it","Song $it",artist="Artist ${it%7}")}
        val shelf=Shelf(tracks,emptyList(),mapOf("favt91" to "1"))
        assertEquals(tracks.sortedByDescending{shelf.score(it)}.take(50),shelf.collection("VØID Mix"))
    }
    @Test fun cacheRejectsReplacedLibrary(){
        val old=Shelf(emptyList(),emptyList(),emptyMap())
        val fresh=Shelf(emptyList(),emptyList(),emptyMap())
        val cache=ViewCache()
        cache.home=old to mapOf("Favorites" to listOf(Track("one","First")))
        assertTrue(cache.homeFor(fresh).isEmpty())
        assertEquals("one",cache.homeFor(old)["Favorites"]?.first()?.id)
    }
}
