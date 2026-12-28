package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class GattReadSequenceTest {
    @Test fun serializesReadsAndStopsAtEnd() {
        val queue = GattReadSequence<Int>()
        queue.start(listOf(1, 2))
        assertTrue(queue.current == 1)
        queue.advance()
        assertTrue(queue.current == 2)
        queue.advance()
        assertNull(queue.current)
        queue.advance()
        assertNull(queue.current)
    }
    @Test fun cancelDropsPendingOperationsAndStartCopiesInput() {
        val queue = GattReadSequence<Int>()
        val values = mutableListOf(1, 2)
        queue.start(values)
        values.clear()
        assertTrue(queue.current == 1)
        queue.cancel()
        assertNull(queue.current)
        queue.start(listOf(3))
        assertTrue(queue.current == 3)
    }
}
