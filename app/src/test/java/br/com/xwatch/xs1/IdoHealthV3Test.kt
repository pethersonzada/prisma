package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class IdoHealthV3Test {
    @Test fun sizeRequestEncodesAllTypesAndOffsets() {
        val frame=IdoHealthV3.sizes(0x1234,mapOf(3 to 0x12345678L))
        assertEquals(137,frame.size)
        assertEquals("33 DA AD DA AD 01 88 00 05 00 34 12",IdoQueries.hex(frame.copyOf(12)))
        assertEquals("03 78 56 34 12",IdoQueries.hex(frame.copyOfRange(22,27)))
        assertEquals(IdoHealthV3.Header(5,0x1234),IdoHealthV3.validate(frame))
        assertEquals(listOf(20,20,20,20,20,20,17),IdoHealthV3.chunks(frame).map{it.size})
    }
    @Test fun transferIncludesTypeOperationAndOffset() {
        val frame=IdoHealthV3.transfer(7,IdoHealthV3.Type.SLEEP,IdoHealthV3.Operation.STOP,0x1234)
        assertEquals("01 07 00 34 12",IdoQueries.hex(frame.copyOfRange(12,17)))
        assertEquals(IdoHealthV3.Header(4,7),IdoHealthV3.validate(frame))
    }
    @Test fun receiverRequiresCompleteCrc() {
        val frame=IdoHealthV3.transfer(7,IdoHealthV3.Type.HR,IdoHealthV3.Operation.START,0)
        val receiver=IdoHealthV3.Receiver()
        assertNull(receiver.feed(frame.copyOf(12)))
        assertArrayEquals(frame,receiver.feed(byteArrayOf(0x33)+frame.copyOfRange(12,19)))
    }
    @Test fun receivesSizeConventionWithLengthAfterPrefix() {
        val frame=IdoHealthV3.sizes(0,emptyMap())
        val receiver=IdoHealthV3.Receiver()
        assertNull(receiver.feed(frame.copyOf(20)))
        assertArrayEquals(frame,receiver.feed(byteArrayOf(0x33)+frame.copyOfRange(20,frame.size)))
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsCorruptFrame() {
        val frame=IdoHealthV3.sizes(0,emptyMap()); frame[50]=1; IdoHealthV3.validate(frame)
    }
    @Test fun strictNativeMetric() {
        val h=ByteArray(25).apply { this[0]=0xEA.toByte(); this[1]=7; this[2]=12; this[3]=29 }
        val block=IdoHealthV3.Block(IdoHealthV3.Type.HR,2,h,byteArrayOf(5,70,10,80))
        val metrics=IdoHealthV3.metrics(block)
        assertEquals(listOf(5,15),metrics.map{it.secondOfDay})
        assertEquals(listOf(70,80),metrics.map{it.value})
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsAmbiguousSampleWidth() {
        IdoHealthV3.metrics(IdoHealthV3.Block(IdoHealthV3.Type.HR,1,ByteArray(25),byteArrayOf(0,0,70)))
    }
}
