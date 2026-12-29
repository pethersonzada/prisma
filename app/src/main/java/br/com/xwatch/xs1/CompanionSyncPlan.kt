package br.com.xwatch.xs1

/** One serialized refresh. No overlapping GATT transactions and no implicit bind. */
internal class CompanionSyncPlan(includeTime: Boolean, includeHistory: Boolean) {
    enum class Step(val title: String) {
        BATTERY("Bateria"), TIME("Horário"), ACTIVITY("Atividade"), HISTORY("Histórico de saúde")
    }
    val steps = buildList {
        add(Step.BATTERY)
        if (includeTime) add(Step.TIME)
        add(Step.ACTIVITY)
        if (includeHistory) add(Step.HISTORY)
    }
    private var index = 0
    val current get() = steps.getOrNull(index)
    val progress get() = "Sincronizando ${current?.title.orEmpty()} · ${index+1}/${steps.size}"
    fun complete(step: Step) {
        check(current == step)
        index++
    }
}
