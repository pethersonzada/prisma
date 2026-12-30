package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class IwfWatchfaceTransferTest {
    private fun face():ByteArray {
        val json="""{"version":1,"clouddialversion":3,"name":"Teste","deviceId":"IDW26","item":[]}""".toByteArray()
        return ByteArray(48+json.size).apply{
            byteArrayOf(105,119,102,0,1,0,1,0).copyInto(this)
            "iwf.json".toByteArray().copyInto(this,8)
            this[40]=48;this[44]=json.size.toByte()
            json.copyInto(this,48)
        }
    }
    @Test fun localContainerRoundTrip() {
        val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82, 0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0, 0, 0, 0, 0)
        val container = IwfWatchfaceTransfer.createLocalContainer("Meu mostrador", png)
        val result = IwfWatchfaceTransfer.inspect(container)
        assertEquals("Meu mostrador", result.name)
        assertEquals("não homologado", result.model)
        assertEquals(2, result.entries)
        assertEquals(-1, result.cloudVersion)
        assertFalse(result.compressed)
    }

    @Test fun localContainerRejectsInvalidPng() {
        assertThrows(IllegalArgumentException::class.java) {
            IwfWatchfaceTransfer.createLocalContainer("Teste", ByteArray(12))
        }
        assertThrows(IllegalArgumentException::class.java) {
            IwfWatchfaceTransfer.createLocalContainer("", byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        }
    }

    @Test fun localContainerRejectsInvalidDimensionsAndTruncatedHeader() {
        val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10,
            0, 0, 0, 13, 73, 72, 68, 82, 0, 0, 0, 1, 0, 0, 0, 1,
            8, 6, 0, 0, 0, 0, 0, 0, 0)
        assertThrows(IllegalArgumentException::class.java) {
            IwfWatchfaceTransfer.createLocalContainer("Teste", png.copyOf(20))
        }
        val invalid = png.copyOf()
        invalid[19] = 0
        assertThrows(IllegalArgumentException::class.java) {
            IwfWatchfaceTransfer.createLocalContainer("Teste", invalid)
        }
    }

    @Test fun parsesBinaryAndSingleZipWrapper(){
        val raw=face()
        val result=IwfWatchfaceTransfer.inspect(raw)
        assertEquals("IDW26",result.model)
        assertEquals(3,result.cloudVersion)
        val zip=ByteArrayOutputStream()
        ZipOutputStream(zip).use{it.putNextEntry(ZipEntry("face.iwf"));it.write(raw);it.closeEntry()}
        assertEquals(result,IwfWatchfaceTransfer.inspect(zip.toByteArray()))
    }
    @Test fun rejectsTruncatedAndBadTable(){
        val raw=face()
        assertThrows(IllegalArgumentException::class.java){IwfWatchfaceTransfer.inspect(raw.copyOf(49))}
        assertThrows(IllegalArgumentException::class.java){IwfWatchfaceTransfer.inspect(raw.apply{this[40]=1})}
    }
    @Test fun boundedFastLzLiteralBlocks(){
        val raw=face()
        val compressed=ByteArrayOutputStream()
        for(at in raw.indices step 32){
            val part=raw.copyOfRange(at,minOf(at+32,raw.size))
            compressed.write(byteArrayOf(0,0,0,(part.size+1).toByte()))
            compressed.write(part.size-1);compressed.write(part)
        }
        assertTrue(IwfWatchfaceTransfer.inspect(compressed.toByteArray()).compressed)
    }
    @Test fun referenceD1FramingAndProgress(){
        val prefix=IwfWatchfaceTransfer.declaration(8,228205,"custom1.iwf.lz")
        assertArrayEquals(byteArrayOf(0xD1.toByte(),8,0xff.toByte(),0x6d,0x7b,3,0,2),prefix.copyOf(8))
        val data=ByteArray(400){it.toByte()}
        val chunks=IwfWatchfaceTransfer.chunks(data,183).toList()
        assertEquals(listOf(180,180,49),chunks.map{it.size})
        assertArrayEquals(data,chunks.flatMap{it.drop(3)}.toByteArray())
        assertArrayEquals(byteArrayOf(0xD1.toByte(),2,0),chunks.first().copyOf(3))
        val ack=IwfWatchfaceTransfer.ack(byteArrayOf(0xD1.toByte(),2,0,0xA9.toByte(),0x2E,2,0,0xEA.toByte(),6,0,0),2)
        assertEquals(1770L,ack.received!!)
        assertTrue(ack.accepted)
        assertFalse(IwfWatchfaceTransfer.ack(byteArrayOf(0xD1.toByte(),2,9),2).accepted)
        assertThrows(IllegalArgumentException::class.java){IwfWatchfaceTransfer.ack(byteArrayOf(0xD1.toByte(),2,0),2)}
        assertEquals(0xcbf43926L,IwfWatchfaceTransfer.candidateCrc32("123456789".toByteArray()))
    }
}
