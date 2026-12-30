package br.com.xwatch.xs1

/** Serialized refresh; optional application failures do not discard successful steps. */
internal class CompanionSyncPlan(includeTime: Boolean, includeHistory: Boolean, includeIdo:Boolean=true) {
    enum class Step(val title: String) {
        STANDARD_BATTERY("Bateria GATT"), BATTERY("Bateria detalhada"), INFO("Identificação"),
        TIME("Horário"), ACTIVITY("Atividade"), HISTORY("Histórico de saúde")
    }
    val steps = buildList {
        add(Step.STANDARD_BATTERY)
        if(includeIdo) {
            add(Step.BATTERY); add(Step.INFO)
            if (includeTime) add(Step.TIME)
            add(Step.ACTIVITY)
            if (includeHistory) add(Step.HISTORY)
        }
    }
    private var index = 0
    private val failures=mutableListOf<String>()
    val current get() = steps.getOrNull(index)
    val progress get() = "Sincronizando ${current?.title.orEmpty()} · ${index+1}/${steps.size}" +
        if(failures.isEmpty()) "" else " · Falhou: ${failures.joinToString(", ")}"
    val successful get()=current==null && failures.isEmpty()
    val summary get()=if(failures.isEmpty()) "Dados atualizados" else "Atualização parcial · Falhou: ${failures.joinToString(", ")}"
    fun complete(step: Step, success:Boolean=true, detail:String?=null) {
        check(current == step)
        if(!success)failures.add(detail ?: step.title)
        index++
    }
}
