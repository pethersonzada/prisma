package br.com.xwatch.xs1

/** Keeps a single explicit user action while Android requests BLE permission. */
class PendingBleAction {
    sealed class Action {
        object Scan : Action()
        data class Inspect(val address: String) : Action()
    }

    private var pending: Action? = null

    fun request(action: Action) { pending = action }
    fun consume(granted: Boolean): Action? {
        val action = if (granted) pending else null
        pending = null
        return action
    }
    fun clear() { pending = null }
}
