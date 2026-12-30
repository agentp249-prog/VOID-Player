package com.voidplayer.music
import org.junit.Test
import org.junit.Assert.*

class LibraryPlaybackTest {
    @Test fun stablePagesIgnoreHistory(){
        for(category in groups+listOf("All songs","Favorites","Downloads","list:road"))
            assertFalse(usesPlayHistory(category,"Title A–Z"))
    }
    @Test fun historyPagesStayLive(){
        for(category in listOf("Recently played","Never played","Most played","rule:custom","VØID Mix"))
            assertTrue(usesPlayHistory(category,"Original"))
        for(sort in listOf("Last played","Play count"))assertTrue(usesPlayHistory("All songs",sort))
    }
    @Test fun reuseOnlyIdenticalOrder(){
        val tracks=listOf("a","b","a").map{Track(it,it)}
        assertTrue(sameQueue(tracks,3){tracks[it].id})
        assertFalse(sameQueue(tracks,2){error("length mismatch")})
        assertFalse(sameQueue(tracks,3){listOf("a","a","b")[it]})
    }
    @Test fun largeLibrary(){
        val tracks=List(10000){Track("track$it","Track")}
        assertTrue(sameQueue(tracks,tracks.size){tracks[it].id})
        assertFalse(sameQueue(tracks,tracks.size){if(it==9999)"new" else tracks[it].id})
    }
}

