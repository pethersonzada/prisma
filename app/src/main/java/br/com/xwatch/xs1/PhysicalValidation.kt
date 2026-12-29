package br.com.xwatch.xs1

/** User-recorded evidence; never interpreted as a protocol ACK or used to enable writes. */
object PhysicalValidation {
    enum class Item(val label: String) {
        BACKGROUND("Conexão em segundo plano"),
        RECONNECT("Reconexão automática (backoff)"),
        TIME("Sincronização de horário (setTime)"),
        WAKE("Levantar pulso (03 28)"),
        HEART_RATE("FC contínua e intervalo (0AF6/0AF2)"),
        V3_HR("Saúde v3: FC"),
        V3_SPO2("Saúde v3: SpO₂"),
        V3_STRESS("Saúde v3: pressão/estresse"),
        V3_SPORT("Saúde v3: esporte"),
        NOTIFICATION("Notificação de teste"),
        ALARM("Alarme no slot 1")
    }
    enum class Status(val label: String) { PENDING("Pendente"), OK("OK"), FAILED("Falhou") }
    // Only these fixed observations can leave the phone. Free text can contain arbitrary personal data.
    enum class Observation(val label: String) {
        NONE("Sem observação"), OBSERVED("Efeito observado no relógio"), ACK("ACK recebido"),
        NO_EFFECT("Sem efeito visível"), TIMEOUT("Sem resposta / timeout"),
        PARSE("CRC / sequência / formato incompatível"), DISCONNECTED("Conexão interrompida"),
        PERMISSION("Permissão indisponível"), RETEST("Repetir teste")
    }
    data class Entry(
        val item: Item,
        val status: Status = Status.PENDING,
        val observation: Observation = Observation.NONE,
        val localNote: String = ""
    ) {
        init { require(localNote.length <= 120) }
    }
    fun complete(entries: List<Entry>): List<Entry> {
        val byItem = entries.associateBy { it.item }
        return Item.entries.map { byItem[it] ?: Entry(it) }
    }
    fun note(value: String) = value.replace(Regex("[\\r\\n\\t]"), " ").trim().take(120)
}
