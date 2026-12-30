package br.com.xwatch.xs1

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.*

/** Shared native product surfaces, typography and vector symbols. */
internal class ProductUi(val context:Context) {
    val ink get()=context.getColor(R.color.brand_ink)
    val muted get()=context.getColor(R.color.brand_muted)
    val accent get()=context.getColor(R.color.brand_accent)
    val active get()=context.getColor(R.color.brand_active_text)
    val surface get()=context.getColor(R.color.brand_surface)
    val border get()=context.getColor(R.color.brand_border)
    fun dp(value:Int)=(value*context.resources.displayMetrics.density+.5f).toInt()
    fun shape(color:Int=surface,radius:Int=16,stroke:Boolean=false)=GradientDrawable().apply {
        setColor(color);cornerRadius=dp(radius).toFloat()
        if(stroke)setStroke(dp(1),border)
    }
    fun touch(color:Int=surface,radius:Int=14)=RippleDrawable(ColorStateList.valueOf(0x22808080),shape(color,radius),null)
    fun column()=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL}
    fun row()=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    fun label(value:String="",size:Float=14f,color:Int=ink,bold:Boolean=false)=TextView(context).apply{
        text=value;textSize=size;setTextColor(color);includeFontPadding=false
        typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL)
    }
    fun number(value:String="",size:Float=32f)=label(value,size,ink,true).apply{
        typeface=Typeface.create("sans-serif-condensed",Typeface.BOLD);fontFeatureSettings="tnum"
    }
    fun add(parent:LinearLayout,child:View,gap:Int=10) {
        parent.addView(child,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(gap)})
    }
    fun section(parent:LinearLayout,title:String) {
        add(parent,label(title,18f,ink,true).apply{setPadding(0,dp(6),0,dp(2))},8)
    }
    fun panel(padding:Int=12)=column().apply{
        background=shape();setPadding(dp(padding),dp(padding),dp(padding),dp(padding))
    }
    fun action(value:String,primary:Boolean=false,icon:String?=null,click:()->Unit)=TextView(context).apply{
        text=value;gravity=Gravity.CENTER;textSize=15f;minHeight=dp(48);setPadding(dp(12),dp(8),dp(12),dp(8))
        setTextColor(if(primary)Color.WHITE else ink);typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        background=touch(if(primary)accent else surface)
        icon?.let{setCompoundDrawablesRelativeWithIntrinsicBounds(Glyph(it,if(primary)Color.WHITE else ink,dp(20)),null,null,null);compoundDrawablePadding=dp(8)}
        isClickable=true;isFocusable=true;setOnClickListener{click()}
    }
    fun weighted(row:LinearLayout,view:View,margin:Int=0) {
        row.addView(view,LinearLayout.LayoutParams(0,-2,1f).apply{marginEnd=dp(margin)})
    }
    fun line(parent:LinearLayout){add(parent,View(context).apply{setBackgroundColor(border);minimumHeight=dp(1)},0)}
    fun glyph(name:String,color:Int=ink,size:Int=24)=ImageView(context).apply{
        setImageDrawable(Glyph(name,color,dp(size)));contentDescription=null
    }
    fun setting(title:String,icon:String,detail:String="",click:()->Unit):LinearLayout {
        val row=row().apply{minimumHeight=dp(48);setPadding(dp(12),dp(8),dp(12),dp(8));background=touch();isClickable=true;isFocusable=true;setOnClickListener{click()}}
        row.addView(glyph(icon,muted),LinearLayout.LayoutParams(dp(26),dp(26)).apply{marginEnd=dp(10)})
        val words=column()
        add(words,label(title,15f,ink,true),if(detail.isBlank())0 else 4)
        if(detail.isNotBlank())add(words,label(detail,12f,muted),0)
        row.addView(words,LinearLayout.LayoutParams(0,-2,1f))
        row.addView(glyph("chevron",muted,20),LinearLayout.LayoutParams(dp(20),dp(20)))
        return row
    }
    fun toggle(title:String,icon:String,detail:String="",change:(Boolean)->Unit):Pair<LinearLayout,Switch> {
        val row=row().apply{minimumHeight=dp(48);setPadding(dp(12),dp(8),dp(12),dp(8))}
        row.addView(glyph(icon,muted),LinearLayout.LayoutParams(dp(26),dp(26)).apply{marginEnd=dp(10)})
        val words=column()
        add(words,label(title,15f,ink,true),if(detail.isBlank())0 else 4)
        if(detail.isNotBlank())add(words,label(detail,12f,muted),0)
        row.addView(words,LinearLayout.LayoutParams(0,-2,1f))
        val sw=Switch(context).apply {
            contentDescription=title;minHeight=dp(48)
            thumbTintList=ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(accent,muted))
            setOnClickListener{change(isChecked)}
        }
        row.addView(sw)
        return row to sw
    }
    fun enabled(view:View,on:Boolean){view.isEnabled=on;view.alpha=if(on)1f else .48f}
}

/** Original stroke icons, scalable at any density; no emoji or bitmap font glyphs. */
internal class Glyph(private val name:String,private val tint:Int,private val pixels:Int):Drawable(){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=tint;style=Paint.Style.STROKE;strokeWidth=1.7f;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
    override fun draw(canvas:Canvas){
        canvas.save();canvas.translate(bounds.left.toFloat(),bounds.top.toFloat());canvas.scale(bounds.width()/24f,bounds.height()/24f)
        fun path(vararg xy:Float){val q=Path();q.moveTo(xy[0],xy[1]);for(i in 2 until xy.size step 2)q.lineTo(xy[i],xy[i+1]);canvas.drawPath(q,p)}
        fun circle(x:Float,y:Float,r:Float)=canvas.drawCircle(x,y,r,p)
        fun rect(l:Float,t:Float,r:Float,b:Float,rx:Float=2f)=canvas.drawRoundRect(l,t,r,b,rx,rx,p)
        when(name){
            "home"->{path(3f,11f,12f,3f,21f,11f);path(5f,10f,5f,21f,10f,21f,10f,15f,14f,15f,14f,21f,19f,21f,19f,10f)}
            "health"->{val q=Path().apply{moveTo(12f,21f);cubicTo(4f,16f,1f,11f,4f,6f);cubicTo(6f,3f,10f,4f,12f,7f);cubicTo(14f,4f,18f,3f,20f,6f);cubicTo(23f,11f,20f,16f,12f,21f)};canvas.drawPath(q,p);path(4f,12f,8f,12f,10f,9f,13f,15f,15f,12f,20f,12f)}
            "face","watch"->{rect(6f,5f,18f,19f,3f);path(9f,5f,9f,2f,15f,2f,15f,5f);path(9f,19f,9f,22f,15f,22f,15f,19f);path(12f,8f,12f,12f,15f,13f);path(18f,10f,20f,10f,20f,13f,18f,13f)}
            "device"->{rect(5f,4f,18f,20f,4f);path(18f,10f,21f,10f,21f,14f,18f,14f);circle(11.5f,12f,3.5f)}
            "battery"->{rect(2f,7f,20f,17f);path(20f,10f,22f,10f,22f,14f,20f,14f);path(6f,10f,10f,10f,10f,14f,6f,14f,6f,10f)}
            "steps"->{canvas.drawOval(4f,3f,10f,13f,p);canvas.drawOval(14f,11f,20f,21f,p);path(4f,16f,9f,16f);path(15f,8f,20f,8f)}
            "distance"->{circle(5f,18f,2f);circle(19f,6f,2f);path(7f,18f,17f,18f,19f,14f,5f,10f,5f,6f,17f,6f)}
            "sync"->{canvas.drawArc(4f,4f,20f,20f,35f,145f,false,p);canvas.drawArc(4f,4f,20f,20f,215f,145f,false,p);path(20f,3f,20f,9f,14f,9f);path(4f,21f,4f,15f,10f,15f)}
            "clock"->{circle(12f,12f,9f);path(12f,6f,12f,12f,16f,14f)}
            "chevron"->path(9f,5f,16f,12f,9f,19f)
            "plus"->{path(12f,5f,12f,19f);path(5f,12f,19f,12f)}
            "link"->{path(10f,8f,15f,3f,21f,9f,16f,14f);path(8f,10f,3f,15f,9f,21f,14f,16f);path(8f,16f,16f,8f)}
            "settings"->{circle(12f,12f,4f);circle(12f,12f,8f);path(12f,1f,12f,4f);path(12f,20f,12f,23f);path(1f,12f,4f,12f);path(20f,12f,23f,12f)}
            "find"->{circle(12f,12f,8f);circle(12f,12f,3f);path(12f,1f,12f,4f);path(12f,20f,12f,23f);path(1f,12f,4f,12f);path(20f,12f,23f,12f)}
            else->{circle(12f,12f,8f);path(12f,8f,12f,12f,15f,15f)}
        }
        canvas.restore()
    }
    override fun getIntrinsicWidth()=pixels
    override fun getIntrinsicHeight()=pixels
    override fun setAlpha(alpha:Int){p.alpha=alpha}
    override fun setColorFilter(filter:ColorFilter?){p.colorFilter=filter}
    @Deprecated("Deprecated in Android") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

internal class ProductNav(context:Context,select:(Int)->Unit):LinearLayout(context){
    private val ui=ProductUi(context)
    private val labels=listOf("Início","Saúde","Mostradores","Dispositivo")
    private val symbols=listOf("home","health","face","device")
    private val items=mutableListOf<LinearLayout>()
    private val indicators=mutableListOf<View>()
    private val icons=mutableListOf<ImageView>()
    private val captions=mutableListOf<TextView>()
    init {
        orientation=HORIZONTAL;setBackgroundColor(ui.surface)
        labels.forEachIndexed{i,title->
            val item=ui.column().apply{gravity=Gravity.CENTER;setPadding(0,ui.dp(4),0,ui.dp(5));isClickable=true;isFocusable=true;contentDescription=title;background=ui.touch();setOnClickListener{select(i)}}
            val indicator=View(context).apply{background=ui.shape(ui.accent,3)}
            item.addView(indicator,LayoutParams(ui.dp(24),ui.dp(3)))
            val icon=ui.glyph(symbols[i],ui.muted)
            item.addView(icon,LayoutParams(ui.dp(23),ui.dp(23)).apply{topMargin=ui.dp(5);bottomMargin=ui.dp(4)})
            val caption=ui.label(title,11f,ui.muted,true)
            item.addView(caption)
            item.minimumHeight=ui.dp(60)
            addView(item,LayoutParams(0,-2,1f))
            items.add(item);indicators.add(indicator);icons.add(icon);captions.add(caption)
        }
    }
    fun showSelected(index:Int){
        items.indices.forEach{i->
            val active=i==index
            items[i].isSelected=active
            indicators[i].visibility=if(active)View.VISIBLE else View.INVISIBLE
            val color=if(active)ui.accent else ui.muted
            icons[i].setImageDrawable(Glyph(symbols[i],color,ui.dp(23)));captions[i].setTextColor(if(active)ui.active else ui.muted)
        }
    }
}

