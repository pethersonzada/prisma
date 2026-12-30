package br.com.xwatch.xs1

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipInputStream
import org.json.JSONObject

/** Offline inspection and D1 reference framing. No GATT writer or firmware command. */
internal object IwfWatchfaceTransfer {
    const val MAX_BYTES=2*1024*1024 // local parser budget; not a claim about watch capacity
    data class Inspection(val entries:Int,val name:String,val model:String,val cloudVersion:Int,
                          val width:Int?,val height:Int?,val size:Int,val compressed:Boolean)
    private data class Asset(val name:String,val start:Int,val end:Int)
    private fun u(b:ByteArray,i:Int)=b[i].toInt() and 255
    private fun le(b:ByteArray,i:Int,n:Int):Long {
        require(i>=0 && i+n<=b.size)
        return (0 until n).fold(0L){v,j->v or (u(b,i+j).toLong() shl (8*j))}
    }
    private fun bytesLE(n:Long)=ByteArray(4){(n ushr (8*it)).toByte()}
    fun bounded(input:InputStream):ByteArray {
        val out=ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true){
            val n=input.read(buffer)
            if(n<0)break
            require(out.size()+n<=MAX_BYTES){"Arquivo excede 2 MiB"}
            out.write(buffer,0,n)
        }
        return out.toByteArray()
    }
    private fun magic(b:ByteArray,s:String)=b.size>=s.length && b.copyOfRange(0,s.length).contentEquals(s.toByteArray(Charsets.US_ASCII))
    fun inspect(input:ByteArray):Inspection {
        require(input.size in 1..MAX_BYTES){"Tamanho inválido"}
        var compressed=false
        val data=when {
            magic(input,"iwf\u0000")->input
            magic(input,"PK\u0003\u0004")->ZipInputStream(ByteArrayInputStream(input)).use{zip->
                val entry=zip.nextEntry ?: error("ZIP vazio")
                require(!entry.isDirectory && entry.name.endsWith(".iwf",true) && '/' !in entry.name && '\\' !in entry.name){"ZIP deve conter apenas um .iwf"}
                val raw=bounded(zip);zip.closeEntry()
                require(zip.nextEntry==null){"ZIP com múltiplas entradas"}
                raw
            }
            else->{compressed=true; expandLevelOneBlocks(input)}
        }
        require(magic(data,"iwf\u0000") && data.size>=8){"Contêiner IWF não reconhecido"}
        require(le(data,4,2)==1L){"Versão de contêiner não suportada"}
        val count=le(data,6,2).toInt()
        require(count in 1..2048 && 8+40*count<=data.size){"Tabela IWF inválida"}
        val tableEnd=8+40*count
        val assets=List(count){idx->
            val at=8+40*idx
            val raw=data.copyOfRange(at,at+32)
            val name=raw.takeWhile{it!=0.toByte()}.toByteArray().toString(Charsets.US_ASCII)
            require(name.isNotBlank() && name.all{it.code in 32..126} && '/' !in name && '\\' !in name && name!=".." && name!="."){"Nome de recurso inválido"}
            val off=le(data,at+32,4);val size=le(data,at+36,4)
            require(off>=tableEnd && size>0 && off+size<=data.size){"Tabela IWF incompatível ou recurso truncado"}
            Asset(name,off.toInt(),(off+size).toInt())
        }
        require(assets.map{it.name}.distinct().size==count){"Entradas duplicadas"}
        require(assets.sortedBy{it.start}.zipWithNext().all{(a,b)->a.end<=b.start}){"Recursos sobrepostos"}
        val metadata=assets.singleOrNull{it.name=="iwf.json"} ?: error("iwf.json ausente")
        require(metadata.end-metadata.start<=128*1024){"Metadados excessivos"}
        val json=JSONObject(data.copyOfRange(metadata.start,metadata.end).toString(Charsets.UTF_8))
        require(json.optInt("version",-1)>0 && json.optJSONArray("item")!=null){"Layout IWF inválido"}
        val bg=json.optString("bkground",json.optString("background",""))
        val preview=json.optString("preview","")
        listOf(bg,preview).filter{it.isNotBlank()}.forEach{ref->
            require(assets.any{it.name==ref}){"Recurso declarado ausente"}
        }
        val background=assets.firstOrNull{it.name==bg}
        val raw=background?.takeIf{it.end-it.start>=16 && magic(data.copyOfRange(it.start,it.start+4),"RAW\u0000")}
        return Inspection(count,json.optString("name","Mostrador").take(80),json.optString("deviceId","Não informado").take(80),
            json.optInt("clouddialversion",-1),raw?.let{le(data,it.start+4,2).toInt().takeIf{n->n>0}},
            raw?.let{le(data,it.start+6,2).toInt().takeIf{n->n>0}},data.size,compressed)
    }

    /** VeryLoad describes BE length-prefixed FastLZ blocks; only level 1 is understood.
     * Reject unknown compression and bound every expanded byte. No compression is generated. */
    private fun expandLevelOneBlocks(input:ByteArray):ByteArray {
        val out=ByteArrayOutputStream()
        var at=0
        while(at<input.size){
            require(at+4<=input.size){"Cabeçalho LZ truncado"}
            val n=(0..3).fold(0L){v,i->(v shl 8) or u(input,at+i).toLong()}
            at+=4
            require(n in 1..65536 && n<=input.size-at){"Bloco LZ desconhecido"}
            val end=at+n.toInt()
            require(u(input,at) ushr 5==0){"FastLZ diferente do nível 1"}
            val block=ByteArray(minOf(65536,MAX_BYTES-out.size()))
            var pos=0
            var control=u(input,at++ ) and 31
            while(true){
                if(control<32){
                    val len=control+1
                    require(at+len<=end && pos+len<=block.size){"Literal LZ inválido"}
                    input.copyInto(block,pos,at,at+len);at+=len;pos+=len
                }else{
                    var len=(control ushr 5)-1
                    if(len==6){require(at<end);len+=u(input,at++)}
                    require(at<end)
                    val distance=((control and 31) shl 8)+u(input,at++)+1
                    len+=3
                    require(distance<=pos && pos+len<=block.size){"Referência LZ inválida"}
                    repeat(len){block[pos]=block[pos-distance];pos++}
                }
                if(at==end)break
                require(at<end);control=u(input,at++)
            }
            out.write(block,0,pos)
        }
        return out.toByteArray()
    }

    /**
     * Cria um contêiner IWF local para intercâmbio e inspeção.
     * PNG é recurso de prévia, não codificação de mostrador homologada para XS-1.
     */
    fun createLocalContainer(name: String, previewPng: ByteArray): ByteArray {
        require(name.isNotBlank() && name.length <= 80) { "Nome inválido" }
        require(previewPng.size in 8..(MAX_BYTES - 1024)) { "Imagem excede o limite" }
        require(previewPng.copyOfRange(0, 8).contentEquals(
            byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
        )) { "Imagem deve ser PNG" }
        require(previewPng.size >= 33) { "PNG truncado" }
        fun pngU32(at: Int): Long = (0..3).fold(0L) { value, i ->
            (value shl 8) or (previewPng[at + i].toLong() and 255)
        }
        require(pngU32(8) == 13L &&
            previewPng.copyOfRange(12, 16).contentEquals("IHDR".toByteArray(Charsets.US_ASCII))) {
            "Cabeçalho IHDR ausente"
        }
        val width = pngU32(16)
        val height = pngU32(20)
        require(width in 1..4096 && height in 1..4096) { "Dimensões PNG inválidas" }
        val metadata = JSONObject()
            .put("version", 1)
            .put("name", name)
            .put("deviceId", "não homologado")
            .put("clouddialversion", -1)
            .put("preview", "preview.png")
            .put("item", org.json.JSONArray())
            .toString().toByteArray(Charsets.UTF_8)
        val entries = listOf("iwf.json" to metadata, "preview.png" to previewPng)
        val tableSize = 8 + entries.size * 40
        val total = tableSize.toLong() + entries.sumOf { it.second.size.toLong() }
        require(total <= MAX_BYTES) { "Contêiner excede 2 MiB" }
        val out = ByteArray(total.toInt())
        byteArrayOf(105, 119, 102, 0, 1, 0, 2, 0).copyInto(out)
        var offset = tableSize
        entries.forEachIndexed { index, (filename, bytes) ->
            val row = 8 + index * 40
            filename.toByteArray(Charsets.US_ASCII).copyInto(out, row)
            bytesLE(offset.toLong()).copyInto(out, row + 32)
            bytesLE(bytes.size.toLong()).copyInto(out, row + 36)
            bytes.copyInto(out, offset)
            offset += bytes.size
        }
        inspect(out)
        return out
    }

    // Wire helpers for verified IDW26 D1 framing; remain disconnected from BLE.
    fun declaration(sub:Int,size:Int,filename:String):ByteArray {
        require(sub==8 || sub==1)
        require(size in 1..MAX_BYTES && filename.matches(Regex("[A-Za-z0-9_-]{1,20}\\.iwf\\.lz")))
        return byteArrayOf(0xD1.toByte(),sub.toByte(),0xff.toByte())+bytesLE(size.toLong())+byteArrayOf(2)+filename.toByteArray(Charsets.US_ASCII)
    }
    fun batch(size:Int):ByteArray {
        require(size in 1..255)
        return byteArrayOf(0xD1.toByte(),5,size.toByte())
    }
    fun chunks(data:ByteArray,attMtu:Int):Sequence<ByteArray> {
        require(data.size in 1..MAX_BYTES && attMtu in 23..517)
        val payload=attMtu-6
        return (data.indices step payload).asSequence().map{at->
            byteArrayOf(0xD1.toByte(),2,0)+data.copyOfRange(at,minOf(at+payload,data.size))
        }
    }
    data class Ack(val sub:Int,val status:Int,val running:Long?=null,val received:Long?=null) {
        val accepted get()=status==0
    }
    fun ack(frame:ByteArray,expected:Int):Ack {
        require(expected in setOf(1,2,3,5,8) && frame.size>=3 && u(frame,0)==0xD1 && u(frame,1)==expected){"ACK D1 incompatível"}
        val status=u(frame,2)
        if(expected==2 && status==0){
            require(frame.size>=11){"ACK de progresso truncado"}
            return Ack(expected,status,le(frame,3,4),le(frame,7,4))
        }
        return Ack(expected,status)
    }
    /** Candidate for comparison with captures only. NOT a verified wire checksum. */
    fun candidateCrc32(data:ByteArray)=CRC32().apply{update(data)}.value
}
