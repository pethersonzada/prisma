package br.com.xwatch.xs1

/** Connection lifecycle only; scan and GATT I/O remain managed separately. */
class BleConnectionState {
    enum class State { DISCONNECTED, CONNECTING, DISCOVERING, READY, READING, DISCONNECTING }
    enum class Event { CONNECT, CONNECTED, SERVICES_READY, READ, FINISH_READ, DISCONNECT, CLOSED }

    var state: State = State.DISCONNECTED
        private set

    /** Only a session with confirmed services can produce a loss alert. */
    val canAlertOnLoss: Boolean
        get() = state == State.READY || state == State.READING

    fun dispatch(event: Event): Boolean {
        val next = when (event) {
            Event.CONNECT -> if (state == State.DISCONNECTED) State.CONNECTING else null
            Event.CONNECTED -> if (state == State.CONNECTING) State.DISCOVERING else null
            Event.SERVICES_READY -> if (state == State.DISCOVERING) State.READY else null
            Event.READ -> if (state == State.READY) State.READING else null
            Event.FINISH_READ -> if (state == State.READING) State.READY else null
            Event.DISCONNECT -> if (state != State.DISCONNECTED) State.DISCONNECTING else null
            Event.CLOSED -> if (state != State.DISCONNECTED) State.DISCONNECTED else null
        } ?: return false
        state = next
        return true
    }
}
