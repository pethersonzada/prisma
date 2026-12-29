package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class ProductModelsTest {
    @Test fun notificationOptInAndCooldown() {
        val filter=NotificationPolicy()
        val allowed=setOf("app")
        assertFalse(filter.accept("app",allowed,false,false,true,0))
        assertFalse(filter.accept("app",allowed,true,true,true,0))
        assertFalse(filter.accept("other",allowed,true,false,true,0))
        assertTrue(filter.accept("app",allowed,true,false,true,0))
        assertFalse(filter.accept("app",allowed,true,false,true,100))
        assertTrue(filter.accept("app",allowed,true,false,true,15_000))
        assertEquals(80,filter.text("a".repeat(100)).length)
    }
    @Test fun alarmEncoding() {
        val alarm=LocalAlarm(0,"Acordar",7,30,0x3E,true)
        assertEquals("03 02 00 AA 00 07 1E 3E 00",IdoQueries.hex(alarm.packet()))
    }
    @Test fun faceModel() {
        val face=FaceDesign(ratio=1,position=2,zoom=2f)
        assertEquals(250,face.height(200))
        assertTrue(face.has(4))
        assertFalse(face.toggle(4).has(4))
        assertEquals(2f,face.zoom,0f)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsInvalidZoom(){FaceDesign(zoom=5f)}
}
