package br.com.xwatch.xs1

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

/** Local composition. The preview never produces a device transport file. */
class WatchfacePreview(context: Context) : ImageView(context) {
    var design=FaceDesign()
        set(value){field=value;invalidate()}
    var ink:Int
        get()=design.color
        set(value){design=design.copy(color=value)}
    var showMetrics:Boolean
        get()=design.complications!=0
        set(value){design=design.copy(complications=if(value)31 else 0)}
    private val brush=Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastX=0f
    private var lastY=0f
    private val scale=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScale(detector:ScaleGestureDetector):Boolean{
            design=design.copy(zoom=(design.zoom*detector.scaleFactor).coerceIn(1f,4f));return true
        }
    })
    override fun onTouchEvent(event:MotionEvent):Boolean{
        scale.onTouchEvent(event)
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{lastX=event.x;lastY=event.y;parent.requestDisallowInterceptTouchEvent(true)}
            MotionEvent.ACTION_MOVE->{
                if(!scale.isInProgress && event.pointerCount==1 && width>0 && height>0)design=design.copy(
                    panX=(design.panX+(event.x-lastX)/width*2).coerceIn(-1f,1f),
                    panY=(design.panY+(event.y-lastY)/height*2).coerceIn(-1f,1f))
                lastX=event.x;lastY=event.y
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{parent.requestDisallowInterceptTouchEvent(false);performClick()}
        }
        return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    override fun onDraw(canvas: Canvas) {
        val w=width.toFloat();val h=height.toFloat()
        if(w<=0 || h<=0)return
        drawable?.let { image ->
            val iw=image.intrinsicWidth.coerceAtLeast(1);val ih=image.intrinsicHeight.coerceAtLeast(1)
            val factor=maxOf(w/iw,h/ih)*design.zoom
            val dw=iw*factor;val dh=ih*factor
            val x=(w-dw)/2+(dw-w)/2*design.panX
            val y=(h-dh)/2+(dh-h)/2*design.panY
            canvas.save();canvas.clipRect(0f,0f,w,h);canvas.translate(x,y);canvas.scale(factor,factor)
            image.setBounds(0,0,iw,ih);image.draw(canvas);canvas.restore()
        }
        canvas.drawColor(Color.argb(design.scrim*255/100,0,0,0))
        brush.color=design.color
        brush.textAlign=Paint.Align.CENTER
        brush.typeface=Typeface.create("sans-serif",if(design.heavy)Typeface.BOLD else Typeface.NORMAL)
        brush.setShadowLayer(w*.01f,0f,1f,Color.BLACK)
        val anchor=listOf(.25f,.48f,.70f)[design.position]
        brush.textSize=w*.23f
        canvas.drawText("10:08",w/2,h*anchor,brush)
        brush.textSize=w*.068f
        val dates=listOfNotNull(if(design.has(3))"29/12" else null,if(design.has(4))"TER" else null)
        if(dates.isNotEmpty())canvas.drawText(dates.joinToString(" • "),w/2,h*(anchor+.11f),brush)
        val values=listOfNotNull(if(design.has(0))"83%" else null,if(design.has(1))"4.280 passos" else null,if(design.has(2))"72 bpm" else null)
        brush.textSize=w*.063f
        if(values.isNotEmpty())canvas.drawText(values.joinToString("  •  "),w/2,h*.93f,brush)
    }
}
