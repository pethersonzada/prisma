package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class HealthV3PipelineTest {
    /** Synthetic exact wire frames; deliberately not labeled a physical XS-1 capture. */
    private fun reply(cmd:Int,seq:Int,payload:ByteArray):ByteArray {
        val size=14+payload.size
        return ByteArray(size).apply{
            byteArrayOf(0x33,0xDA.toByte(),0xAD.toByte(),0xDA.toByte(),0xAD.toByte(),1).copyInto(this)
            this[6]=(size-1).toByte();this[8]=cmd.toByte();this[10]=seq.toByte()
            payload.copyInto(this,12)
            val crc=IdoSettingsProtocol.crc(this,1,size-2)
            this[size-2]=crc.toByte();this[size-1]=(crc shr 8).toByte()
        }
    }
    private fun data(seq:Int):ByteArray {
        val payload=ByteArray(14+25+2)
        payload[1]=3;payload[5]=1;payload[7]=25;payload[9]=2
        payload[14]=0xEA.toByte();payload[15]=7;payload[16]=12;payload[17]=29
        payload[39]=5;payload[40]=72
        return reply(4,seq,payload)
    }
    @Test fun persistsOnlyAfterMatchingStop() {
        var seq=0;var count=0
        val pipeline=HealthV3Pipeline({++seq}){_,samples->count+=samples.size}
        pipeline.first()
        assertTrue(pipeline.receive(reply(5,1,byteArrayOf(1,0,0,0))) is HealthV3Pipeline.Next.Send)
        val stop=pipeline.receive(data(2)) as HealthV3Pipeline.Next.Send
        assertEquals(0,count)
        assertEquals(1,stop.frame[12].toInt())
        pipeline.receive(reply(4,3,byteArrayOf(1,3,0)))
        assertEquals(1,count)
    }
    @Test fun wrongSequenceCrcOrStopNeverPersists() {
        var seq=0;var count=0
        val pipeline=HealthV3Pipeline({++seq}){_,samples->count+=samples.size}
        pipeline.first();pipeline.receive(reply(5,1,byteArrayOf(1,0,0,0)))
        val broken=data(2).apply{this[20]=0x12}
        assertThrows(IllegalArgumentException::class.java){pipeline.receive(broken)}
        assertEquals(0,count)
        pipeline.receive(data(2))
        assertThrows(IllegalArgumentException::class.java){pipeline.receive(reply(4,3,byteArrayOf(1,1,0)))}
        assertEquals(0,count)
    }
    @Test fun diskFailureNeverAdvancesPipeline() {
        var seq=0;var attempts=0
        val pipeline=HealthV3Pipeline({++seq}){_,_->attempts++;error("disk unavailable")}
        pipeline.first();pipeline.receive(reply(5,1,byteArrayOf(1,0,0,0)));pipeline.receive(data(2))
        assertThrows(IllegalStateException::class.java){pipeline.receive(reply(4,3,byteArrayOf(1,3,0)))}
        assertEquals(3,seq)
        assertEquals(1,attempts)
    }
    @Test fun failedTypeDiscardsStagedDataAndContinues(){
        var seq=0;var count=0
        val pipeline=HealthV3Pipeline({++seq}){_,samples->count+=samples.size}
        pipeline.first();pipeline.receive(reply(5,1,byteArrayOf(1,0,0,0)))
        val cleanup=pipeline.failCurrent() as HealthV3Pipeline.Next.Send
        assertEquals(1,cleanup.frame[12].toInt())
        assertFalse(pipeline.expects(IdoHealthV3.Header(4,2)))
        val next=pipeline.receive(reply(4,3,byteArrayOf(1,3,0))) as HealthV3Pipeline.Next.Send
        assertEquals(1,next.frame[13].toInt())
        assertEquals(0,count)
        assertEquals(listOf(IdoHealthV3.Type.HR.label),pipeline.failures)
    }
    @Test fun noDataStopsBeforeStart(){
        var seq=0
        val pipeline=HealthV3Pipeline({++seq}){_,_->fail("Unexpected persistence")}
        pipeline.first()
        assertEquals(HealthV3Pipeline.Next.Done(0),pipeline.receive(reply(5,1,ByteArray(4))))
    }
    @Test fun sportSummaryUsesExactHeaderAndRecordWidth(){
        val h=ByteArray(20).apply{this[1]=0xEA.toByte();this[2]=7;this[3]=12;this[4]=29;this[5]=60;this[7]=5;this[8]=100;this[16]=50}
        val block=IdoHealthV3.Block(IdoHealthV3.Type.SPORT,2,h,ByteArray(20))
        val result=IdoHealthV3.sport(block)
        assertEquals(70,result.coveredMinutes)
        assertEquals(100L,result.steps);assertEquals(50L,result.meters)
        assertThrows(IllegalArgumentException::class.java){IdoHealthV3.sport(block.copy(data=ByteArray(19)))}
    }
}

