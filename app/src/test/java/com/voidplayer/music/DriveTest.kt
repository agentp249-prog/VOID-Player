package com.voidplayer.music
import org.junit.Test
import org.junit.Assert.*

class DriveTest{
    @Test fun driveDenialDoesNotExposeServerDetails(){
        assertTrue(driveDenial("SERVICE_DISABLED").contains("disabled"))
        assertTrue(driveDenial("accessNotConfigured").contains("disabled"))
        assertTrue(driveDenial("domainPolicy").contains("organization"))
        assertTrue(driveDenial("ACCESS_TOKEN_SCOPE_INSUFFICIENT").contains("Reconnect"))
        assertTrue(driveDenial("insufficientFilePermissions").contains("file"))
        assertFalse(driveDenial("private server details").contains("private"))
    }
    val a="a".repeat(64)
    val b="b".repeat(64)
    @Test fun separateAccounts(){
        val id=driveUri(a,b)
        assertTrue(validCloudId(id,a))
        assertFalse(validCloudId(id,b))
        assertFalse(validCloudId(id+"?redirect=true",a))
        assertFalse(validCloudId("voiddrive://$a/../$b",a))
    }
    @Test fun resume(){
        assertEquals(0L,committedBytes(null,1000))
        assertEquals(256L,committedBytes("bytes=0-255",1000))
        assertTrue(runCatching{committedBytes("bytes=0-1000",1000)}.isFailure)
        assertTrue(runCatching{committedBytes("bytes=200-300",1000)}.isFailure)
    }
    @Test fun seeking(){
        assertEquals("bytes=8192-",rangeHeader(8192,-1))
        assertEquals("bytes=128-255",rangeHeader(128,128))
        assertTrue(runCatching{rangeHeader(-1,25)}.isFailure)
    }
    @Test fun hashing(){
        val bytes=ByteArray(300000){it.toByte()}
        assertEquals(digest(bytes),originalHash(bytes.inputStream()))
        val first=originalHash(bytes.inputStream())
        bytes[299999]=42
        assertNotEquals(first,originalHash(bytes.inputStream()))
    }
    @Test fun matchedLocalWins(){
        val one=Track("content://music/1","A")
        val two=Track(driveUri(a,b),"B",kind="Downloaded")
        val merged=mergeLibrary(listOf(one),listOf(one,two,two))
        assertEquals(listOf(one.id,two.id),merged.map{it.id})
        assertEquals("Local + cloud",merged.first().kind)
        assertEquals("Downloaded",merged.last().kind)
    }
    @Test fun mergeWithoutDuplicatingExistingOrder(){
        val initial=listOf("x","x","y")
        val merged=mergeList(initial,listOf("y","z","z"))
        assertEquals(initial+"z",merged)
        assertEquals(merged,mergeList(merged,merged))
    }
}
