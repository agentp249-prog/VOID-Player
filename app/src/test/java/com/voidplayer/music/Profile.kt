package com.voidplayer.music

import org.junit.Test
import org.junit.Assert.*
import kotlin.random.Random

class Profile {
    @Test fun catalogProfile() {
        for (n in listOf(100,1000,10000)) {
            val tracks=List(n){i->Track("content://local/$i","Title $i","Artist ${i%90}","Album ${i%201}",duration=i+20000L,added=i*10L,folder="Music/${i%33}")}.shuffled(Random(22))
            val history=List(n){i->Event(tracks[i].id,i*1000L,5,i%4,0,12)}
            val p=mapOf("fav"+tracks.first().id to "1")
            val s=Shelf(tracks,history,p)
            fun measure(label:String, work:()->Int) {
                repeat(3){assertTrue(work()>0)}
                val times=List(9){
                    val begin=System.nanoTime()
                    assertTrue(work()>0)
                    (System.nanoTime()-begin)/1000
                }.sorted()
                println("PROFILE $n $label median_us=${times[4]} max_us=${times.last()}")
            }
            measure("construct"){Shelf(tracks,history,p).byId.size}
            measure("sort"){s.sort(tracks,"Title A–Z").size}
            measure("search"){tracks.count{it.matches("Artist 7")}}
            measure("group"){tracks.groupBy{it.group("Albums").norm()}.size}
            measure("recent"){s.collection("Recently played").size}
            assertEquals(n,s.byId.size)
            assertEquals(1,s.collection("Favorites").size)
            assertEquals(n-((n+3)/4),s.collection("Most played").size)
            assertEquals(tracks.map{it.title.norm()}.sorted(),s.sort(tracks,"Title A–Z").map{it.title.norm()})
        }
    }
}
