package br.com.xwatch.xs1

/**
 * Classificação conservadora de evidências de mostradores.
 * Os bytes de funcionalidades IDO não têm mapeamento IWF validado no XS-1.
 */
internal object WatchfaceCompatibility {
    enum class Status { SEM_EVIDENCIA, CAPACIDADES_SEM_IDENTIFICACAO, IDENTIFICADO_SEM_PROTOCOLO, AGUARDANDO_HOMOLOGACAO }

    data class Evidence(
        val device: IdoDeviceInfo.Info?,
        val featuresHex: String?,
        val extendedFeaturesHex: String?,
        val transferHandshakeVerified: Boolean = false,
        val targetProfileVerified: Boolean = false
    ) {
        val status: Status get() = when {
            device != null && transferHandshakeVerified && targetProfileVerified -> Status.AGUARDANDO_HOMOLOGACAO
            device != null -> Status.IDENTIFICADO_SEM_PROTOCOLO
            !featuresHex.isNullOrBlank() || !extendedFeaturesHex.isNullOrBlank() -> Status.CAPACIDADES_SEM_IDENTIFICACAO
            else -> Status.SEM_EVIDENCIA
        }

        // Nenhum conjunto de respostas informativas autoriza gravar no relógio.
        val canTransfer: Boolean get() = false

        fun summary(): String = buildString {
            append("Estado: ").append(status.name).append("; ")
            append(device?.let { "Dispositivo 0x%04X".format(it.deviceId) } ?: "Dispositivo não identificado")
            append("; funcionalidades: ")
            append(featuresHex?.take(160)?.takeIf { it.isNotBlank() } ?: "sem resposta disponível")
            append("; funcionalidades estendidas: ")
            append(extendedFeaturesHex?.take(160)?.takeIf { it.isNotBlank() } ?: "sem resposta disponível")
            append("; handshake de transferência verificado: ").append(if (transferHandshakeVerified) "sim" else "não")
            append("; perfil de destino verificado: ").append(if (targetProfileVerified) "sim" else "não")
            append("; transferência IWF bloqueada até homologação física e recuperação comprovada.")
        }
    }
}
