package br.com.xwatch.xs1

object BleReportSanitizer {
    private val bluetoothAddress = Regex("""(?i)\b[0-9a-f]{2}(?::[0-9a-f]{2}){5}\b""")

    fun sanitize(text: String): String =
        text.replace(bluetoothAddress, "[ENDEREÇO BLE OCULTO]")
}
