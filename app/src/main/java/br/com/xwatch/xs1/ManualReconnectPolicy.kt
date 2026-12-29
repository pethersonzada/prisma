package br.com.xwatch.xs1

/**
 * Explicit reconnection only. No background retries, pairing, or vendor writes.
 * Prevents repeated requests while a connection or scan is active.
 */
class ManualReconnectPolicy {
    private var selectedAddress: String? = null

    fun selected(address: String) {
        selectedAddress = address
    }

    fun userDisconnected() {
        // A desconexão impede tentativas automáticas, mas permite reconexão manual.
    }

    fun available(scanning: Boolean, disconnected: Boolean, deviceStillFound: Boolean, bluetoothEnabled: Boolean): Boolean =
        selectedAddress != null && !scanning && disconnected && deviceStillFound && bluetoothEnabled

    fun address(): String? = selectedAddress
}
