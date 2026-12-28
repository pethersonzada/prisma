package br.com.xwatch.xs1

object BleReportSanitizer {
    private val bluetoothAddress = Regex("""(?i)\b[0-9a-f]{2}(?::[0-9a-f]{2}){5}\b""")
    private val scanName = Regex("""(?m)^(Encontrado: ).*( \| \[ENDEREÇO BLE OCULTO\] \| RSSI )""")
    private val gapName = Regex("""(?m)^(Nome GAP: )[^\r\n]*?(?= \| \d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$|$)""")
    private val connectionName = Regex("""(?m)^(Conectando para descobrir serviços: )[^|\r\n]+""")

    fun sanitize(text: String): String =
        text.replace(bluetoothAddress, "[ENDEREÇO BLE OCULTO]")
            .replace(scanName, "$1[NOME OCULTO]$2")
            .replace(gapName, "$1[NOME OCULTO]")
            .replace(connectionName, "$1[ENDEREÇO BLE OCULTO] ")
}
