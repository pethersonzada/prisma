package br.com.xwatch.xs1

object BleReportSanitizer {
    /** Fixed labels only: no device address, timestamp or free text. */
    fun validationJson(entries: List<PhysicalValidation.Entry>): org.json.JSONArray =
        org.json.JSONArray(PhysicalValidation.complete(entries).map { entry ->
            org.json.JSONObject().put("item",entry.item.name).put("label",entry.item.label)
                .put("status",entry.status.label).put("observation",entry.observation.label)
                .put("local_note_omitted",entry.localNote.isNotBlank())
        })
    fun validationMarkdown(entries: List<PhysicalValidation.Entry>): String =
        PhysicalValidation.complete(entries).joinToString("\n") {
            "- ${it.item.label}: ${it.status.label} | ${it.observation.label}" +
                if(it.localNote.isNotBlank()) " (nota local omitida)" else ""
        }

    private val bluetoothAddress = Regex("""(?i)\b[0-9a-f]{2}(?::[0-9a-f]{2}){5}\b""")
    private val scanName = Regex("""(?m)^(Encontrado: ).*( \| \[ENDEREÇO BLE OCULTO\] \| RSSI )""")
    private val gapName = Regex("""(?m)^(Nome GAP: )[^\r\n]*?(?= \| \d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$|$)""")
    private val connectionName = Regex("""(?m)^(Conectando para descobrir serviços: )[^|\r\n]+""")

    /** QR content is opaque and may contain credentials or identifiers in arbitrary formats. */
    fun sanitizeQrContent(text: String): String =
        if (text.isBlank()) "QR Code sem conteúdo de texto."
        else "QR Code lido. Conteúdo ocultado por privacidade."

    private val healthValues = Regex("""(?im)(IDO GET 02 A0: )[^\r\n|]*""")
    private val rawPayload = Regex("""(?im)(\b(?:TX|RX)\s+(?:0x)?[0-9a-f]{4}\s*:\s*|HEX:\s*)(?:[0-9a-f]{2}(?:[ \t]+|$))+""")
    fun sanitize(text: String): String =
        text.replace(healthValues,"$1[VALORES DE SAÚDE OCULTOS]").replace(rawPayload, "$1[PAYLOAD OCULTO]").replace(bluetoothAddress, "[ENDEREÇO BLE OCULTO]")
            .replace(scanName, "$1[NOME OCULTO]$2")
            .replace(gapName, "$1[NOME OCULTO]")
            .replace(connectionName, "$1[ENDEREÇO BLE OCULTO] ")
}
