package br.com.xwatch.xs1

/** One in-flight operation at a time; the caller owns timeouts and GATT callbacks. */
class GattReadSequence<T> {
    private var items: List<T> = emptyList()
    private var index = 0
    val current: T? get() = items.getOrNull(index)
    fun start(values: List<T>) { items = values.toList(); index = 0 }
    fun advance() { if (index < items.size) index++ }
    fun cancel() { items = emptyList(); index = 0 }
}
