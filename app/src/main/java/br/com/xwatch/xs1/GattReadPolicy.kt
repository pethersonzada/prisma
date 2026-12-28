package br.com.xwatch.xs1

import java.util.UUID

/** Explicit allowlist. An advertised READ flag alone does not authorize a read. */
object GattReadPolicy {
    private fun uuid(id: String) = UUID.fromString("0000$id-0000-1000-8000-00805f9b34fb")
    private val ordered = listOf(uuid("1800") to uuid("2a00"), uuid("1800") to uuid("2a01"), uuid("180f") to uuid("2a19"))
    fun order(service: UUID, characteristic: UUID): Int = ordered.indexOf(service to characteristic)
    fun approvedCharacteristics(): List<Pair<UUID, UUID>> = ordered.toList()
    fun allows(service: UUID, characteristic: UUID, readable: Boolean): Boolean =
        readable && order(service, characteristic) >= 0
}
