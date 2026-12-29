package br.com.xwatch.xs1

/** Local editor values, never interpreted as a firmware/watchface file. */
data class FaceDesign(
    val ratio: Int = 0, val position: Int = 1, val heavy: Boolean = true,
    val color: Int = -1, val scrim: Int = 25, val complications: Int = 31,
    val zoom: Float = 1f, val panX: Float = 0f, val panY: Float = 0f
) {
    init {
        require(ratio in 0..2 && position in 0..2 && scrim in 0..80 && complications in 0..31)
        require(zoom in 1f..4f && panX in -1f..1f && panY in -1f..1f)
    }
    fun has(bit: Int) = complications and (1 shl bit) != 0
    fun toggle(bit: Int): FaceDesign { require(bit in 0..4); return copy(complications=complications xor (1 shl bit)) }
    fun height(width: Int) = when(ratio) { 1 -> width*5/4; 2 -> width*4/3; else -> width }
}
data class LocalFace(val id:String,val name:String,val favorite:Boolean,val design:FaceDesign,val image:Boolean) {
    init { require(id.matches(Regex("[a-f0-9-]{36}")) && name.isNotBlank() && name.length<=60) }
}
data class LocalAlarm(val slot:Int,val label:String,val hour:Int,val minute:Int,val days:Int,val enabled:Boolean) {
    init { require(slot in 0..255 && label.length<=60 && hour in 0..23 && minute in 0..59 && days in 0..127) }
    fun packet() = IdoControlProtocol.alarm(slot,enabled,hour,minute,days)
}

/** Filter is independent of Android and does not retain notification text. */
class NotificationPolicy(private val cooldownMs:Long=15_000L) {
    private val last = mutableMapOf<String,Long>()
    fun accept(app:String, allowed:Set<String>, enabled:Boolean, screenOn:Boolean, ignoreScreenOn:Boolean, now:Long):Boolean {
        if(!enabled || app !in allowed || (screenOn && ignoreScreenOn))return false
        val prev=last[app]
        if(prev!=null && (now<prev || now-prev<cooldownMs))return false
        last[app]=now
        return true
    }
    fun text(value:String):String {
        val clean=value.replace(Regex("[\\p{Cntrl}]")," ").trim()
        return clean.codePoints().limit(80).toArray().let { String(it,0,it.size) }
    }
}
