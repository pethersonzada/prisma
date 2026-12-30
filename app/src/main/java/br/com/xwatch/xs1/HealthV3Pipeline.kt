package br.com.xwatch.xs1

/** Strict experimental 05 -> 04 START -> 04 STOP. Only layouts evidenced by the reference are active. */
class HealthV3Pipeline(
    private val sequence: () -> Int,
    private val selected: List<IdoHealthV3.Type> = listOf(IdoHealthV3.Type.HR,IdoHealthV3.Type.SPO2,IdoHealthV3.Type.PRESSURE),
    private val persistSport: ((IdoHealthV3.SportDay)->Unit)? = null,
    private val persist: (IdoHealthV3.Type,List<IdoHealthV3.Metric>) -> Unit
) {
    sealed interface Next {
        data class Send(val frame:ByteArray):Next
        data class Done(val count:Int):Next
    }
    private enum class Phase { SIZES, START, STOP, DONE }
    private var phase=Phase.SIZES
    private val types=selected.distinct().also {
        require(it.isNotEmpty() && it.all { type->type in setOf(IdoHealthV3.Type.HR,IdoHealthV3.Type.SPO2,IdoHealthV3.Type.PRESSURE,IdoHealthV3.Type.SPORT) })
        require(IdoHealthV3.Type.SPORT !in it || persistSport!=null)
    }
    private var index=0
    val progress: String get() = when(phase) {
        Phase.SIZES -> "Consultando histórico"
        Phase.DONE -> if(failed.isEmpty())"Histórico atualizado" else "Histórico parcial"
        else -> "Sincronizando ${types[index].label} · ${index+1}/${types.size}" + if(failed.isEmpty())"" else " · Falhou: ${failed.joinToString(", ")}"
    }
    companion object {
        // Only types with a strict parser and known persistence layout.
        val supported = listOf(IdoHealthV3.Type.HR, IdoHealthV3.Type.SPO2, IdoHealthV3.Type.PRESSURE, IdoHealthV3.Type.SPORT)
    }
    private var expected=sequence()
    private var staged:List<IdoHealthV3.Metric> = emptyList()
    private var stagedSport:IdoHealthV3.SportDay?=null
    private var count=0
    private val failed=linkedSetOf<String>()
    val failures:List<String> get()=failed.toList()
    fun expects(header:IdoHealthV3.Header)=phase!=Phase.DONE &&
        header.sequence==expected && header.command==(if(phase==Phase.SIZES)5 else 4)
    /** Called only after ATT is settled. No records/offset from the failed block are committed. */
    fun failCurrent():Next {
        check(phase!=Phase.DONE)
        staged=emptyList();stagedSport=null
        if(phase==Phase.SIZES){failed.add("Tamanhos");phase=Phase.DONE;return Next.Done(count)}
        failed.add(types[index].label)
        return if(phase==Phase.START)request(IdoHealthV3.Operation.STOP) else advanceType()
    }
    private fun advanceType():Next {
        staged=emptyList();stagedSport=null;index++
        return if(index==types.size){phase=Phase.DONE;Next.Done(count)} else request(IdoHealthV3.Operation.START)
    }
    fun first():ByteArray=IdoHealthV3.sizes(expected,emptyMap())
    fun receive(frame:ByteArray):Next {
        check(phase!=Phase.DONE)
        val header=IdoHealthV3.validate(frame)
        require(header.sequence==expected){"Sequência v3 inesperada"}
        return when(phase){
            Phase.SIZES->{
                require(header.command==5)
                if(IdoHealthV3.total(frame,expected)==0L){phase=Phase.DONE;Next.Done(0)}
                else request(IdoHealthV3.Operation.START)
            }
            Phase.START->{
                val block=IdoHealthV3.block(frame,expected,types[index])
                // A structurally complete, explicitly empty block still needs STOP.
                if(block.count==0 && block.header.isEmpty() && block.data.isEmpty()) staged=emptyList()
                else if(block.type==IdoHealthV3.Type.SPORT)stagedSport=IdoHealthV3.sport(block)
                else staged=IdoHealthV3.metrics(block)
                request(IdoHealthV3.Operation.STOP)
            }
            Phase.STOP->{
                require(header.command==4 && frame.size>=16 && frame[12]==1.toByte() &&
                    (frame[13].toInt() and 255)==types[index].id && frame.copyOfRange(14,frame.size-2).all{it==0.toByte()}) {
                    "Resposta STOP ainda não homologada"
                }
                // Committed records are deduplicated, but unknown device offset units stay at zero.
                if(staged.isNotEmpty())persist(types[index],staged)
                stagedSport?.let { checkNotNull(persistSport)(it);count++ }
                count+=staged.size
                advanceType()
            }
            Phase.DONE->error("Já concluído")
        }
    }
    private fun request(operation:IdoHealthV3.Operation):Next.Send{
        expected=sequence()
        phase=if(operation==IdoHealthV3.Operation.START)Phase.START else Phase.STOP
        return Next.Send(IdoHealthV3.transfer(expected,types[index],operation,0))
    }
}

