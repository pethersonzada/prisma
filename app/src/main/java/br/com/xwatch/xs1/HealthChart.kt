package br.com.xwatch.xs1

import android.content.Context
import android.graphics.*
import android.view.View

/** Native vector chart, grouped by local date. Empty observations are not rendered as zeros. */
class HealthChart(context:Context):View(context) {
    data class Point(val day:String,val value:Float)
    var points:List<Point> = emptyList()
        set(value){field=value;invalidate()}
    var label="Passos"
        set(value){field=value;invalidate()}
    var compact=false
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c:Canvas){
        super.onDraw(c)
        val w=width.toFloat();val h=height.toFloat()
        val dens=resources.displayMetrics.density
        paint.color=context.getColor(R.color.brand_ink);paint.textSize=14*dens
        if(!compact)c.drawText(label,12*dens,23*dens,paint)
        if(points.isEmpty()){
            paint.color=context.getColor(R.color.brand_muted);c.drawText("Sem amostras no período",12*dens,h/2,paint);return
        }
        val top=(if(compact)12 else 42)*dens;val bottom=h-32*dens;val left=14*dens;val right=w-14*dens
        val max=points.maxOf{it.value}.coerceAtLeast(1f)
        val step=(right-left)/points.size
        paint.color=context.getColor(R.color.brand_border);paint.strokeWidth=dens
        for(i in 0..3){val y=top+(bottom-top)*i/3;c.drawLine(left,y,right,y,paint)}
        points.forEachIndexed{i,p->
            val x=left+i*step
            val barTop=bottom-(bottom-top)*p.value.coerceAtLeast(0f)/max
            paint.color=context.getColor(R.color.brand_chart)
            c.drawRoundRect(x+step*.16f,barTop,x+step*.84f,bottom,3*dens,3*dens,paint)
        }
        paint.color=context.getColor(R.color.brand_muted);paint.textSize=11*dens
        c.drawText(points.first().day,left,h-10*dens,paint)
        paint.textAlign=Paint.Align.RIGHT;c.drawText(points.last().day,right,h-10*dens,paint);paint.textAlign=Paint.Align.LEFT
    }
}
