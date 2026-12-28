package br.com.xwatch.xs1

/**
 * Explicit reconnection only. No background retries, pairing, or vendor writes.
 * Prevents repeated requests while a connection or scan is active.
 */
class ManualReconnectPolicy {
    private var selectedAddress: String? = null
    private var blockedByUser = false

    fun selected(address: String) {
        selectedAddress = address
        blockedByUser = false
    }

    fun userDisconnected() {
        blockedByUser = true
    }

    fun available(scanning: Boolean, disconnected: Boolean, deviceStillFound: Boolean): Boolean =
        selectedAddress != null && !blockedByUser && !scanning && disconnected && deviceStillFound

    fun address(): String? = if (blockedByUser) null else selectedAddress
}
