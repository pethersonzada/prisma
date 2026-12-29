package br.com.xwatch.xs1

/** Strict experimental 05 -> 04 START -> 04 STOP. Only layouts evidenced by the reference are active. */
class HealthV3Pipeline(
    private val sequence: () -> Int,
    private val persist: (IdoHealthV3.Type,List<IdoHealthV3.Metric>) -> Unit
) {
    sealed interface Next {
        data class Send(val frame:ByteArray):Next
        data class Done(val count:Int):Next
    }
    private enum class Phase { SIZES, START, STOP, DONE }
    private var phase=Phase.SIZES
    private val types=listOf(IdoHealthV3.Type.HR,IdoHealthV3.Type.SPO2,IdoHealthV3.Type.PRESSURE)
    private var index=0
    private var expected=sequence()
    private var staged:List<IdoHealthV3.Metric> = emptyList()
    private var count=0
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
                staged=IdoHealthV3.metrics(block)
                request(IdoHealthV3.Operation.STOP)
            }
            Phase.STOP->{
                require(header.command==4 && frame.size>=16 && frame[12]==1.toByte() &&
                    (frame[13].toInt() and 255)==types[index].id && frame.copyOfRange(14,frame.size-2).all{it==0.toByte()}) {
                    "Resposta STOP ainda não homologada"
                }
                // Committed records are deduplicated, but unknown device offset units stay at zero.
                if(staged.isNotEmpty())persist(types[index],staged)
                count+=staged.size;staged=emptyList();index++
                if(index==types.size){phase=Phase.DONE;Next.Done(count)} else request(IdoHealthV3.Operation.START)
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
