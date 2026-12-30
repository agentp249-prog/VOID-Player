package com.voidplayer.music

import org.junit.Test
import org.junit.Assert.*

class TimelineTest {
 @Test fun dragBounds(){
  assertEquals(0L,seekMillis(-.4f,10000))
  assertEquals(5001L,seekMillis(.5f,10001))
  assertEquals(50000L,seekMillis(1.2f,50000))
  assertEquals(0L,seekMillis(Float.NaN,200))
  assertEquals(0L,seekMillis(.5f,-1))
 }
 @Test fun clock(){
  val a=Playback("a",1000,5000,true,1.5f,300)
  assertEquals(1150L,a.project(400))
  assertEquals(1360L,a.project(10000))
  assertEquals(1000L,a.copy(playing=false).project(400))
  assertEquals(5000L,a.copy(position=4999).project(400))
  assertEquals(0L,Playback("b",duration=7000).project(400))
 }
 @Test fun times(){
  assertEquals(listOf("Good night","Good morning","Good afternoon","Good evening","Good night"),listOf(0,5,12,17,22).map(::greeting))
 }
 @Test fun unsynced(){
  assertTrue(parseLyrics("First\nSecond").all{it.ms<0&&it.cues.isEmpty()})
  assertTrue(parseLyrics("[00:01]First").single().cues.isEmpty())
  assertEquals(listOf(1000L,1300L),parseLyrics("[00:01]<00:01>First <00:01.30>Second").single().cues.map{it.ms})
 }
}
