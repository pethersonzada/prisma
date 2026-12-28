package br.com.xwatch.xs1

/** Owns independent deadlines and ignores callbacks from replaced deadlines. */
class BleTimeouts(private val schedule: (Runnable, Long) -> Unit, private val remove: (Runnable) -> Unit) {
    enum class Kind { SCAN, CONNECTION, READ }
    private val pending = mutableMapOf<Kind, Runnable>()
    fun start(kind: Kind, delayMillis: Long, action: () -> Unit) {
        require(delayMillis >= 0) { "Prazo de timeout inválido" }
        cancel(kind)
        lateinit var task: Runnable
        task = Runnable {
            if (pending[kind] === task) {
                pending.remove(kind)
                action()
            }
        }
        pending[kind] = task
        schedule(task, delayMillis)
    }
    fun cancel(kind: Kind) { pending.remove(kind)?.let(remove) }
    fun cancelAll() { Kind.values().forEach(::cancel) }
}
