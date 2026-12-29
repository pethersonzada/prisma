package br.com.xwatch.xs1

/** Bounded retries after unexpected link loss; never after user disconnect/unbind. */
class AutoReconnect {
    private var attempts = 0
    private var armed = false
    fun arm(enabled: Boolean) { armed = enabled; attempts = 0 }
    fun cancel() { armed = false; attempts = 0 }
    fun nextDelay(): Long? {
        if (!armed || attempts >= 5) return null
        return (5_000L shl attempts++).coerceAtMost(60_000L)
    }
    fun ready() { attempts = 0 }
}
