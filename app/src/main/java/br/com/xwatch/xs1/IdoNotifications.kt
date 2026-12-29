package br.com.xwatch.xs1

/** Independent ID115 wire encoding. Private text is deliberately bounded to 20 UTF-8 bytes per field. */
object IdoNotifications {
    fun nativeType(app:String)=when(app){
        "com.whatsapp","com.whatsapp.w4b"->8
        "com.instagram.android"->10
        else->1
    }
    private fun bounded(value:String):ByteArray {
        val out=java.io.ByteArrayOutputStream()
        for(cp in value.replace(Regex("[\\p{Cntrl}]")," ").codePoints().toArray()){
            val bytes=String(Character.toChars(cp)).toByteArray(Charsets.UTF_8)
            if(out.size()+bytes.size>20)break
            out.write(bytes)
        }
        return out.toByteArray()
    }
    fun message(type:Int,title:String,text:String):List<ByteArray>{
        require(type in setOf(1,3,6,7,8,9,10,11))
        val t=bounded(title);val body=bounded(text)
        // No phone number is forwarded.
        val data=byteArrayOf(type.toByte(),body.size.toByte(),0,t.size.toByte())+t+body
        val count=(data.size+15)/16
        return List(count){i->
            byteArrayOf(5,3,count.toByte(),(i+1).toByte())+data.copyOfRange(i*16,minOf(data.size,(i+1)*16)).copyOf(16)
        }
    }
    class Exchange(val packets:List<ByteArray>,val test:Boolean){
        init{require(packets.isNotEmpty())}
        private var index=0
        private var att=false
        private var rx=false
        val packet get()=packets.getOrNull(index)
        val done get()=index==packets.size
        fun acknowledge():Boolean{if(done)return false;att=true;return advance()}
        fun response(value:ByteArray):Boolean {
            if(done || value.size<4 || value[0]!=5.toByte() || value[1]!=3.toByte() || (value[3].toInt() and 255)!=index+1)return false
            rx=true;return advance()
        }
        private fun advance():Boolean {
            if(!att || !rx)return false
            index++;att=false;rx=false
            return true
        }
    }
}
