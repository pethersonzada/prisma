package br.com.xwatch.xs1
import org.junit.Assert.*
import org.junit.Test
class IdoNotificationsTest {
    @Test fun bytesAndAckPerChunk(){
        val frames=IdoNotifications.message(8,"Nome","Texto de teste maior")
        assertEquals(2,frames.size)
        assertEquals("05 03 02 01 08 14 00 04",IdoQueries.hex(frames[0].copyOf(8)))
        val exchange=IdoNotifications.Exchange(frames,true)
        assertFalse(exchange.response(byteArrayOf(5,3,2,2)))
        assertFalse(exchange.response(byteArrayOf(5,3,2,1)))
        assertTrue(exchange.acknowledge())
        assertFalse(exchange.response(byteArrayOf(5,3,2,1)))
        assertFalse(exchange.acknowledge())
        assertTrue(exchange.response(byteArrayOf(5,3,2,2)))
        assertTrue(exchange.done)
    }
    @Test fun limitsUtf8WithoutSplittingCodepoint(){
        val frames=IdoNotifications.message(1,"","😀".repeat(10))
        assertEquals(20,frames[0][5].toInt())
        assertEquals(2,frames.size)
    }
}
