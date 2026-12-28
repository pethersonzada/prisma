package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class GattReadSequenceTest {
    @Test fun ignoresStaleCompletionAndTracksRemaining() {
        val queue = GattReadSequence<Any>()
        val first = Any()
        val second = Any()
        queue.start(listOf(first, second))
        assertEquals(2, queue.remaining)
        assertFalse(queue.complete(second))
        assertSame(first, queue.current)
        assertTrue(queue.complete(first))
        assertEquals(1, queue.remaining)
        assertEquals(1, queue.completed)
        assertFalse(queue.complete(first))
        assertTrue(queue.complete(second))
        assertTrue(queue.isFinished)
        assertEquals(0, queue.remaining)
    }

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
