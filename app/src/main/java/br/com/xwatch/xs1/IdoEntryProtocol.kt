package br.com.xwatch.xs1

import java.time.ZonedDateTime

/**
 * Frames de controle observados no TOOBUR, não homologados no XS-1.
 * Os únicos comandos gerados são os três abaixo; não há envio de payload arbitrário.
 */
object IdoEntryProtocol {
    enum class Command(val group: Int, val key: Int, val label: String) {
        BIND(4, 1, "Vincular relógio"),
        UNBIND(4, 2, "Desvincular relógio"),
        SET_TIME(3, 1, "Sincronizar horário")
    }

    data class Reply(val command: Command, val status: Int, val matchesObservedAck: Boolean)

    fun request(command: Command, localTime: ZonedDateTime? = null): ByteArray = when (command) {
        Command.BIND, Command.UNBIND -> byteArrayOf(
            command.group.toByte(), command.key.toByte(), 0xF1.toByte(), 1, 1, 2, 2, 1, 0
        )
        Command.SET_TIME -> {
            val time = requireNotNull(localTime)
            require(time.year in 1..65535)
            ByteArray(16).apply {
                this[0] = 3
                this[1] = 1
                this[2] = time.year.toByte()
                this[3] = (time.year ushr 8).toByte()
                this[4] = time.monthValue.toByte()
                this[5] = time.dayOfMonth.toByte()
                this[6] = time.hour.toByte()
                this[7] = time.minute.toByte()
                this[8] = time.second.toByte()
                this[9] = (time.dayOfWeek.value - 1).toByte()
                // Captura VeryFit: seis bytes zero; não inventar campo de offset/DST.
            }
        }
    }

    /** Apenas respostas do comando esperado, com status e tamanho compatível. */
    fun parse(command: Command, packet: ByteArray): Reply? {
        if (packet.size !in 3..20 ||
            packet[0].toInt() != command.group || packet[1].toInt() != command.key) return null
        val status = packet[2].toInt() and 255
        // O formato documentado tem 20 bytes e todos os bytes após o header são zero.
        // Um status não zero ou campos extras não significam sucesso.
        val observed = packet.size == 20 && packet.drop(2).all { it == 0.toByte() }
        return Reply(command, status, observed)
    }
}

/** A resposta do protocolo e o ACK ATT precisam pertencer à mesma operação. */
class IdoEntryExchange(private val command: IdoEntryProtocol.Command, private val channels: Set<String>) {
    private var writeConfirmed = false
    private var received: IdoEntryProtocol.Reply? = null
    private var completed = false

    fun acknowledge(): IdoEntryProtocol.Reply? {
        writeConfirmed = true
        return finish()
    }

    fun notification(channel: String, packet: ByteArray): IdoEntryProtocol.Reply? {
        if (completed || channel !in channels || received != null) return null
        received = IdoEntryProtocol.parse(command, packet)
        return finish()
    }

    private fun finish(): IdoEntryProtocol.Reply? {
        if (completed || !writeConfirmed) return null
        val result = received ?: return null
        completed = true
        return result
    }
}

/** Evidência efêmera: nenhuma conclusão de vínculo atravessa uma reconexão. */
class IdoEntrySession {
    enum class Binding { UNCONFIRMED, ACK_OBSERVED, SCREEN_CONFIRMED, UNBIND_ACK, UNCERTAIN }
    var binding = Binding.UNCONFIRMED
        private set
    var timeAck = false
        private set
    private val attempted = mutableSetOf<IdoEntryProtocol.Command>()

    fun canStart(command: IdoEntryProtocol.Command): Boolean = command !in attempted && when (command) {
        IdoEntryProtocol.Command.BIND -> binding == Binding.UNCONFIRMED
        IdoEntryProtocol.Command.UNBIND -> binding == Binding.ACK_OBSERVED || binding == Binding.SCREEN_CONFIRMED
        IdoEntryProtocol.Command.SET_TIME -> binding == Binding.SCREEN_CONFIRMED
    }

    fun start(command: IdoEntryProtocol.Command): Boolean {
        if (!canStart(command)) return false
        attempted.add(command)
        return true
    }

    /** Opt-in for a previously user-confirmed device; does not mark this session bound. */
    fun canStartRememberedTime(): Boolean =
        IdoEntryProtocol.Command.SET_TIME !in attempted && binding !in setOf(Binding.UNCERTAIN,Binding.UNBIND_ACK)

    fun startRememberedTime(): Boolean {
        val command=IdoEntryProtocol.Command.SET_TIME
        if(!canStartRememberedTime())return false
        attempted.add(command)
        return true
    }

    fun canStartRememberedUnbind():Boolean =
        IdoEntryProtocol.Command.UNBIND !in attempted && binding !in setOf(Binding.UNCERTAIN,Binding.UNBIND_ACK)

    fun startRememberedUnbind():Boolean {
        if(!canStartRememberedUnbind())return false
        attempted.add(IdoEntryProtocol.Command.UNBIND)
        return true
    }

    fun transportFailed(command: IdoEntryProtocol.Command) {
        if (command in attempted && command != IdoEntryProtocol.Command.SET_TIME) {
            binding = Binding.UNCERTAIN
            timeAck = false
        }
    }

    fun record(reply: IdoEntryProtocol.Reply) {
        if (reply.command !in attempted) return
        if (!reply.matchesObservedAck) {
            if (reply.command != IdoEntryProtocol.Command.SET_TIME) {
                binding = Binding.UNCERTAIN
                timeAck = false
            }
            return
        }
        when (reply.command) {
            IdoEntryProtocol.Command.BIND -> binding = Binding.ACK_OBSERVED
            IdoEntryProtocol.Command.UNBIND -> {
                binding = Binding.UNBIND_ACK
                timeAck = false
            }
            IdoEntryProtocol.Command.SET_TIME -> timeAck = true
        }
    }

    fun confirmScreen(): Boolean {
        if (binding != Binding.ACK_OBSERVED) return false
        binding = Binding.SCREEN_CONFIRMED
        return true
    }
}
