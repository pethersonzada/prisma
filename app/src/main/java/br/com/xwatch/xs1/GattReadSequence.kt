package br.com.xwatch.xs1

/** Serial GATT read queue. Callbacks must match the current operation. */
class GattReadSequence<T> {
    private var items: List<T> = emptyList()
    private var index = 0
    val current: T? get() = items.getOrNull(index)
    val remaining: Int get() = (items.size - index).coerceAtLeast(0)
    val isFinished: Boolean get() = current == null
    val completed: Int get() = index

    fun start(values: List<T>) {
        items = values.toList()
        index = 0
    }

    /** Advances only if the callback belongs to the in-flight operation. */
    fun complete(value: T): Boolean {
        if (current !== value) return false
        advance()
        return true
    }

    fun advance() {
        if (index < items.size) index++
    }

    fun cancel() {
        items = emptyList()
        index = 0
    }
}
