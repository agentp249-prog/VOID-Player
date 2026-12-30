package com.voidplayer.music

import org.junit.Test
import org.junit.Assert.*

class GesturesTest {
    @Test fun snapToNearestAnchor(){
        assertEquals(0f,snapLyrics(.19f,0f))
        assertEquals(.5f,snapLyrics(.37f,0f))
        assertEquals(1f,snapLyrics(.8f,0f))
    }
    @Test fun quickFlickAndReversal(){
        assertEquals(.5f,snapLyrics(.1f,2f))
        assertEquals(.5f,snapLyrics(.9f,-2f))
        assertEquals(0f,snapLyrics(.44f,-2f))
    }
    @Test fun clampOvershoot(){
        assertEquals(1f,snapLyrics(1f,15f))
        assertEquals(0f,snapLyrics(0f,-15f))
    }
    @Test fun shortSwipeReturns(){
        assertEquals(0,dismissDirection(-44f,480f,120f,850f))
        assertEquals(0,dismissDirection(100f,0f,1500f,850f))
    }
    @Test fun dismissEitherSide(){
        for(dir in listOf(-1,1)){
            assertEquals(dir,dismissDirection(dir*212f,480f,0f,850f))
            assertEquals(dir,dismissDirection(dir*44f,480f,dir*1000f,850f))
        }
    }
}
