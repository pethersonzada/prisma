package br.com.xwatch.xs1

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.widget.ImageView

/** Local visual composition only. No binary watchface encoding or transport. */
class WatchfacePreview(context: Context) : ImageView(context) {
    var ink: Int = Color.WHITE
        set(value) { field = value; invalidate() }
    var showMetrics = true
        set(value) { field = value; invalidate() }
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        brush.color = ink
        brush.textAlign = Paint.Align.CENTER
        brush.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        brush.setShadowLayer(width * .012f, 0f, 2f, Color.BLACK)
        brush.textSize = width * .24f
        canvas.drawText("10:08", width / 2f, height * .46f, brush)
        brush.textSize = width * .08f
        canvas.drawText("TER 29", width / 2f, height * .59f, brush)
        if (showMetrics) {
            brush.textSize = width * .07f
            canvas.drawText("4.280 passos   83%", width / 2f, height * .82f, brush)
        }
    }
}
