package br.com.xwatch.xs1

object DiagnosticFilter {
    private val traffic=Regex("""(?i)\b(TX|RX)\s+(?:0x)?([0-9a-f]{4})\s*:\s*(.*)""")
    private val octet=Regex("""(?i)^[0-9a-f]{2}$""")
    fun matches(line:String,direction:String,channel:String,opcode:String):Boolean {
        if(direction=="Todos" && channel=="Todos" && opcode.isBlank())return true
        val match=traffic.find(line) ?: return false
        if(direction!="Todos" && !match.groupValues[1].equals(direction,true))return false
        val ch=match.groupValues[2].uppercase()
        if(channel=="Outros" && ch in setOf("0AF1","0AF2","0AF6","0AF7"))return false
        if(channel !in setOf("Todos","Outros") && !ch.equals(channel,true))return false
        if(opcode.isBlank())return true
        val bytes=match.groupValues[3].split(Regex("\\s+")).takeWhile{it.matches(octet)}
        val key=opcode.trim().removePrefix("0x").uppercase()
        return bytes.firstOrNull()?.equals(key,true)==true || (bytes.size>=10 && bytes[0].equals("33",true) && bytes[8].equals(key,true))
    }
}
