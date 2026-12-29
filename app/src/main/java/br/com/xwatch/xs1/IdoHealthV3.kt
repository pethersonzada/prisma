package br.com.xwatch.xs1

import java.time.LocalDate

/**
 * Wire candidates from the TOOBUR implementation, independently encoded.
 * No offsets may be advanced by a size reply, ATT ACK, or unverified layout.
 */
object IdoHealthV3 {
    enum class Type(val id: Int, val label: String) {
        SPO2(1,"SpO₂"), PRESSURE(2,"Pressão/estresse"), HR(3,"Frequência cardíaca"),
        ACTIVITY(4,"Atividade"), SWIM(6,"Natação"), SLEEP(7,"Sono"), SPORT(8,"Esporte")
    }
    enum class Operation(val id: Int) { START(0), STOP(1) }
    private val magic = byteArrayOf(0x33, 0xDA.toByte(), 0xAD.toByte(), 0xDA.toByte(), 0xAD.toByte(), 1)
    private fun ByteArray.put(index: Int, value: Long, width: Int) {
        repeat(width) { this[index+it] = (value ushr (it*8)).toByte() }
    }
    private fun number(b: ByteArray, index: Int, width: Int): Long {
        require(index >= 0 && index + width <= b.size)
        return (0 until width).fold(0L) { acc,i -> acc or ((b[index+i].toLong() and 255) shl (8*i)) }
    }
    private fun frame(command: Int, sequence: Int, size: Int, fill: ByteArray.() -> Unit): ByteArray {
        require(sequence in 0..65535)
        return ByteArray(size).apply {
            magic.copyInto(this)
            // The 137-byte sizes request declares 136; the 19-byte transfer declares 16.
            put(6, (if (command == 5) size-1 else size-3).toLong(),2); put(8,command.toLong(),2); put(10,sequence.toLong(),2)
            fill()
            put(size-2, IdoSettingsProtocol.crc(this,1,size-2).toLong(),2)
        }
    }
    fun sizes(sequence: Int, offsets: Map<Int,Long>): ByteArray {
        require(offsets.keys.all { key -> Type.entries.any { it.id == key } })
        require(offsets.values.all { it in 0..0xFFFFFFFFL })
        return frame(5,sequence,137) {
            Type.entries.forEachIndexed { index,type ->
                val at = 12+index*5
                put(at,type.id.toLong(),1)
                put(at+1,offsets[type.id] ?: 0L,4)
            }
        }
    }
    fun transfer(sequence: Int, type: Type, operation: Operation, offset: Int): ByteArray {
        require(offset in 0..65535)
        return frame(4,sequence,19) {
            put(12,operation.id.toLong(),1)
            put(13,type.id.toLong(),1)
            put(14,if (type in setOf(Type.ACTIVITY,Type.SWIM,Type.SLEEP)) 0L else 1L,1)
            put(15,offset.toLong(),2)
        }
    }
    fun chunks(frame: ByteArray): List<ByteArray> = frame.toList().chunked(20).map { it.toByteArray() }
    data class Header(val command: Int, val sequence: Int)
    fun validate(frame: ByteArray): Header {
        require(frame.size >= 14 && frame.take(6) == magic.toList()) { "Cabeçalho v3 inválido" }
        val declared = number(frame,6,2)
        require(frame.size.toLong() == declared+1 || frame.size.toLong() == declared+3) { "Comprimento v3 incompatível" }
        require(number(frame,frame.size-2,2) == IdoSettingsProtocol.crc(frame,1,frame.size-2).toLong()) { "CRC v3 inválido" }
        return Header(number(frame,8,2).toInt(),number(frame,10,2).toInt())
    }
    fun total(frame: ByteArray, sequence: Int): Long {
        require(validate(frame) == Header(5,sequence) && frame.size >= 18)
        return number(frame,12,4)
    }
    data class Block(val type: Type, val count: Int, val header: ByteArray, val data: ByteArray)
    fun block(frame: ByteArray, sequence: Int, type: Type): Block {
        require(validate(frame) == Header(4,sequence) && frame.size >= 28)
        require(number(frame,12,1) == 0L && number(frame,13,1) == type.id.toLong())
        val count = number(frame,17,2).toInt()
        val headerSize = number(frame,19,2).toInt()
        val dataSize = number(frame,21,4)
        require(26L+headerSize+dataSize == frame.size-2L) { "Bloco v3 truncado ou layout desconhecido" }
        return Block(type,count,frame.copyOfRange(26,26+headerSize),frame.copyOfRange(26+headerSize,frame.size-2))
    }
    data class Metric(val date: LocalDate, val secondOfDay: Int, val value: Int)
    /** Exact native 7003 record widths described by the reference; no guessed legacy layout. */
    fun metrics(block: Block): List<Metric> {
        require(block.type in setOf(Type.HR,Type.SPO2,Type.PRESSURE))
        require(block.header.size in 25..26 && block.count>=0)
        val h=block.header
        val base=h.size-25
        val year=number(h,base,2).toInt()
        require(year in 2018..2036)
        val date=try { LocalDate.of(year,number(h,base+2,1).toInt(),number(h,base+3,1).toInt()) }
            catch(_:java.time.DateTimeException){throw IllegalArgumentException("Data v3 inválida")}
        val start=number(h,base+4,4)
        require(start in 0..86399)
        if(block.count==0){require(block.data.isEmpty());return emptyList()}
        require(block.data.size % block.count==0)
        val width=block.data.size/block.count
        require(width in 1..3) { "Largura de amostra não reconhecida" }
        var seconds=start
        val range=when(block.type) { Type.HR -> 1..250; Type.SPO2 -> 50..100; else -> 0..100 }
        return List(block.count) { i ->
            val at=i*width
            seconds=when(width){
                1 -> start+i*60L
                2 -> seconds+number(block.data,at,1)
                else -> start+number(block.data,at,2)*60L
            }
            val value=number(block.data,at+width-1,1).toInt()
            require(seconds in 0..86399 && value in range) { "Amostra fora do layout esperado" }
            Metric(date,seconds.toInt(),value)
        }
    }
    data class SportDay(val date:LocalDate,val coveredMinutes:Int,val steps:Long,val meters:Long)
    /** Header fields of the TOOBUR daily sport summary; exact ten-byte records only. */
    fun sport(block:Block):SportDay {
        require(block.type==Type.SPORT && block.header.size>=20 && block.data.size==block.count*10)
        val h=block.header
        val date=LocalDate.of(number(h,1,2).toInt(),number(h,3,1).toInt(),number(h,4,1).toInt())
        require(date.year in 2018..2036)
        val interval=number(h,7,1)
        val covered=number(h,5,2)+block.count*interval
        require(covered in 0..1440 && (block.count==0 || interval>0)){"Intervalo esportivo inválido"}
        return SportDay(date,covered.toInt(),number(h,8,4),number(h,16,4))
    }
    class Receiver {
        private var partial = byteArrayOf()
        fun feed(packet: ByteArray): ByteArray? {
            require(packet.isNotEmpty())
            if (packet.take(6)==magic.toList()) {
                require(partial.isEmpty() && packet.size >= 12) { "Início v3 inesperado" }
                partial=packet.copyOf()
            } else {
                require(partial.isNotEmpty() && packet[0]==0x33.toByte() && packet.size>1) { "Fragmento sem contexto" }
                partial += packet.copyOfRange(1,packet.size)
            }
            val declared=number(partial,6,2).toInt()
            val shortest=declared+1
            val longest=declared+3
            require(longest in 14..65538 && partial.size<=longest) { "Fragmento excedente" }
            // RX in the reference counts bytes after 0x33; other observed IDO frames
            // use size-3. Accept only a complete candidate with a valid CRC.
            if (partial.size==shortest && partial.size>=14) {
                val crcMatches=number(partial,partial.size-2,2)==IdoSettingsProtocol.crc(partial,1,partial.size-2).toLong()
                if (crcMatches) {
                    val complete=partial
                    validate(complete)
                    partial=byteArrayOf()
                    return complete
                }
            }
            if(partial.size!=longest) return null
            val complete=partial
            partial=byteArrayOf()
            validate(complete)
            return complete
        }
    }
}
