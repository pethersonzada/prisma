package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class BleTimeoutsTest {
    @Test fun replacedAndCancelledCallbacksCannotFire() {
        val scheduled = mutableListOf<Runnable>()
        val timeouts = BleTimeouts({ task, _ -> scheduled.add(task) }, { })
        var count = 0
        timeouts.start(BleTimeouts.Kind.READ, 1) { count++ }
        timeouts.start(BleTimeouts.Kind.READ, 1) { count += 10 }
        scheduled[0].run()
        assertEquals(0, count)
        scheduled[1].run()
        scheduled[1].run()
        assertEquals(10, count)
        timeouts.start(BleTimeouts.Kind.CONNECTION, 1) { count++ }
        timeouts.cancelAll()
        scheduled[2].run()
        assertEquals(10, count)
    }
    @Test fun independentDeadlinesDoNotCancelEachOther() {
        val scheduled = mutableListOf<Runnable>()
        val timeouts = BleTimeouts({ task, _ -> scheduled.add(task) }, { })
        var count = 0
        timeouts.start(BleTimeouts.Kind.READ, 1) { count++ }
        timeouts.start(BleTimeouts.Kind.SCAN, 1) { count += 10 }
        timeouts.cancel(BleTimeouts.Kind.READ)
        scheduled.forEach { it.run() }
        assertEquals(10, count)
    }
    @Test fun negativeDeadlineDoesNotReplaceExistingCallback() {
        val scheduled = mutableListOf<Runnable>()
        val timers = BleTimeouts({ task, _ -> scheduled.add(task) }, { })
        var invoked = false
        timers.start(BleTimeouts.Kind.READ, 10) { invoked = true }
        try { timers.start(BleTimeouts.Kind.READ, -1) { } ; fail("Prazo negativo aceito") }
        catch (_: IllegalArgumentException) { }
        scheduled.single().run()
        assertTrue(invoked)
    }
}
