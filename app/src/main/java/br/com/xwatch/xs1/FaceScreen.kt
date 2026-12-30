package br.com.xwatch.xs1

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.widget.*

/** Watchface Studio: everything here is an offline composition, never a BLE resource. */
internal class FaceScreen(context:Context,private val action:(Action)->Unit):LinearLayout(context){
    enum class Action { IMPORT_IWF,CHECK_COMPATIBILITY,CHECK_EXTENDED,EXPORT_DIAGNOSTIC,COMPARE_DIAGNOSTIC,IMAGE,SAVE,DUPLICATE,LIBRARY,EXPORT,EXPORT_IWF,NEW }
    private val ui=ProductUi(context)
    val preview=WatchfacePreview(context).apply{
        background=ui.shape(0xff232629.toInt(),24);clipToOutline=true
        scaleType=ImageView.ScaleType.CENTER_CROP
        contentDescription="Prévia de mostrador, valores simulados"
    }
    val message=ui.label("Prévia local · valores simulados",12f,ui.muted)
    private val library=ui.row()
    private val zoom=SeekBar(context).apply{max=30;progressTintList=ColorStateList.valueOf(ui.accent);thumbTintList=ColorStateList.valueOf(ui.accent);contentDescription="Zoom"}
    private val scrim=SeekBar(context).apply{max=80;progressTintList=ColorStateList.valueOf(ui.accent);thumbTintList=ColorStateList.valueOf(ui.accent);contentDescription="Contraste"}
    private val proportions=mutableListOf<TextView>()
    private val positions=mutableListOf<TextView>()
    private val swatches=mutableListOf<Pair<Int,View>>()
    private val flags=mutableListOf<CheckBox>()
    private val weight=CheckBox(context).apply{text="Negrito";setTextColor(ui.ink);buttonTintList=ColorStateList.valueOf(ui.accent)}
    init{
        orientation=VERTICAL
        val header=ui.row().apply{
            addView(ui.label("Mostradores",26f,ui.ink,true),LayoutParams(0,-2,1f))
            addView(ui.action("Novo",false,"plus"){action(Action.NEW)})
        }
        ui.add(this,header,8)
        val stage=ui.column().apply{gravity=Gravity.CENTER_HORIZONTAL;setPadding(0,ui.dp(8),0,ui.dp(8))}
        val frame=FrameLayout(context).apply{background=ui.shape(0xff151719.toInt(),30,true);elevation=ui.dp(4).toFloat();setPadding(ui.dp(5),ui.dp(5),ui.dp(5),ui.dp(5))}
        frame.addView(preview,FrameLayout.LayoutParams(ui.dp(196),ui.dp(196),Gravity.CENTER))
        stage.addView(frame,LayoutParams(-2,-2))
        ui.add(stage,message.apply{gravity=Gravity.CENTER;setPadding(0,ui.dp(12),0,0)},0)
        ui.add(this,stage,12)
        val primary=ui.row()
        ui.weighted(primary,ui.action("Importar IWF"){action(Action.IMPORT_IWF)},6)
        ui.weighted(primary,ui.action("Enviar",true){}.apply{isEnabled=false;alpha=.45f},6)
        ui.weighted(primary,ui.action("Galeria"){action(Action.IMAGE)})
        ui.add(this,primary,4)
        ui.add(this,ui.label("Compatibilidade de transferência ainda não confirmada para XS-1.",12f,ui.muted),8)
        ui.add(this,ui.action("Verificar capacidades BLE"){action(Action.CHECK_COMPATIBILITY)},8)
        ui.add(this,ui.action("Consultar capacidades estendidas"){action(Action.CHECK_EXTENDED)},4)
        ui.add(this,ui.action("Exportar diagnóstico IWF"){action(Action.EXPORT_DIAGNOSTIC)},4)
        ui.add(this,ui.action("Comparar respostas IDO"){action(Action.COMPARE_DIAGNOSTIC)},4)
        ui.add(this,ui.label("A consulta é informativa: não detecta automaticamente a versão Cloud Dial nem habilita gravação.",12f,ui.muted),8)
        ui.section(this,"Biblioteca")
        val carousel=HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=false;addView(library,LayoutParams(-2,-2))}
        ui.add(this,carousel,8)
        ui.add(this,ui.action("Gerenciar biblioteca"){action(Action.LIBRARY)},12)
        val card=ui.panel()
        ui.add(card,ui.label("Formato",14f,ui.ink,true),8)
        val ratios=ui.row()
        listOf("1:1","4:5","3:4").forEachIndexed{i,label->
            val b=ui.action(label){preview.design=preview.design.copy(ratio=i);refresh()};proportions.add(b);ui.weighted(ratios,b,if(i<2)5 else 0)
        }
        ui.add(card,ratios,12)
        ui.add(card,ui.label("Horário",14f,ui.ink,true),8)
        val alignment=ui.row()
        listOf("Topo","Centro","Base").forEachIndexed{i,label->
            val b=ui.action(label){preview.design=preview.design.copy(position=i);refresh()};positions.add(b);ui.weighted(alignment,b,if(i<2)5 else 0)
        }
        ui.add(card,alignment,10)
        ui.add(card,weight.apply{setOnClickListener{preview.design=preview.design.copy(heavy=isChecked)}},10)
        val colors=ui.row()
        listOf(Color.WHITE,0xffd8d4c8.toInt(),0xffc93b2b.toInt(),0xff232629.toInt(),0xffeec66f.toInt()).forEach{color->
            val swatch=View(context).apply{background=ui.shape(color,24,true);isClickable=true;isFocusable=true;contentDescription="Cor do horário ${listOf("branco","titânio","vermelho","aço","dourado")[swatches.size]}";setOnClickListener{preview.ink=color;refresh()}}
            colors.addView(swatch,LayoutParams(ui.dp(44),ui.dp(44)).apply{marginEnd=ui.dp(8)});swatches.add(color to swatch)
        }
        ui.add(card,colors,12)
        ui.add(card,ui.label("Zoom",14f,ui.ink,true),2);ui.add(card,zoom,6)
        ui.add(card,ui.label("Contraste",14f,ui.ink,true),2);ui.add(card,scrim,6)
        zoom.setOnSeekBarChangeListener(listener{preview.design=preview.design.copy(zoom=1f+it/10f)})
        scrim.setOnSeekBarChangeListener(listener{preview.design=preview.design.copy(scrim=it)})
        ui.add(card,ui.action("Restaurar recorte"){preview.design=preview.design.copy(zoom=1f,panX=0f,panY=0f);refresh()},0)
        fold("Editar aparência",card)
        val complications=ui.panel();ui.add(complications,ui.label("Complicações",16f,ui.ink,true),6)
        listOf("Bateria","Passos","FC","Data","Dia da semana").forEachIndexed{i,title->
            val check=CheckBox(context).apply{text=title;setTextColor(ui.ink);buttonTintList=ColorStateList.valueOf(ui.accent);setOnClickListener{preview.design=preview.design.toggle(i)}}
            flags.add(check);ui.add(complications,check,0)
        }
        fold("Complicações",complications)
        val utilities=ui.row();ui.weighted(utilities,ui.action("Duplicar"){action(Action.DUPLICATE)},8);ui.weighted(utilities,ui.action("Exportar PNG"){action(Action.EXPORT)});ui.add(this,utilities,12)
        ui.add(this,ui.action("Exportar contêiner IWF local"){action(Action.EXPORT_IWF)},8)
        ui.add(this,ui.action("Salvar mostrador",true){action(Action.SAVE)},0)
        refresh()
    }
    private fun fold(title:String,content:LinearLayout){
        content.visibility=View.GONE
        val header=ui.setting(title,"settings"){content.visibility=if(content.visibility==View.VISIBLE)View.GONE else View.VISIBLE}
        ui.add(this,header,4);ui.add(this,content,8)
    }
    fun showImported(info:IwfWatchfaceTransfer.Inspection) {
        val size=if(info.width!=null && info.height!=null)" · ${info.width} × ${info.height}" else ""
        message.text="${info.name} · ${info.model}$size · ${info.entries} recursos"
    }
    private fun listener(change:(Int)->Unit)=object:SeekBar.OnSeekBarChangeListener{
        override fun onProgressChanged(bar:SeekBar?,progress:Int,fromUser:Boolean){if(fromUser)change(progress)}
        override fun onStartTrackingTouch(bar:SeekBar?)=Unit
        override fun onStopTrackingTouch(bar:SeekBar?)=Unit
    }
    fun refresh(){
        val design=preview.design
        preview.layoutParams=FrameLayout.LayoutParams(ui.dp(196),ui.dp(design.height(196)),Gravity.CENTER)
        zoom.progress=((design.zoom-1)*10).toInt();scrim.progress=design.scrim;weight.isChecked=design.heavy
        flags.forEachIndexed{i,flag->flag.isChecked=design.has(i)}
        listOf(proportions to design.ratio,positions to design.position).forEach{(list,selected)->
            list.forEachIndexed{i,b->b.background=ui.touch(if(i==selected)ui.accent else ui.surface);b.setTextColor(if(i==selected)Color.WHITE else ui.ink)}
        }
        swatches.forEach{(color,v)->v.alpha=if(color==design.color)1f else .7f;v.isSelected=color==design.color}
    }
    fun renderLibrary(faces:List<LocalFace>,image:(LocalFace)->Bitmap?,open:(LocalFace)->Unit,preset:(Int)->Unit){
        library.removeAllViews()
        listOf("Aço" to 0xff232629.toInt(),"Titânio" to 0xff897e66.toInt(),"Leica" to 0xff7f2d24.toInt()).forEach{(title,color)->
            tile(title,null,color){preset(color)}
        }
        faces.forEach{face->tile(face.name,image(face),ui.surface){open(face)}}
    }
    private fun tile(title:String,bitmap:Bitmap?,color:Int,click:()->Unit){
        val item=ui.column().apply{setPadding(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8));background=ui.touch();isClickable=true;isFocusable=true;setOnClickListener{click()}}
        val sample=ImageView(context).apply{background=ui.shape(color,14);clipToOutline=true;scaleType=ImageView.ScaleType.CENTER_CROP;bitmap?.let(::setImageBitmap)}
        item.addView(sample,LayoutParams(ui.dp(88),ui.dp(84)).apply{bottomMargin=ui.dp(6)})
        item.addView(ui.label(title,13f,ui.ink,true).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END})
        library.addView(item,LayoutParams(ui.dp(104),-2).apply{marginEnd=ui.dp(8)})
    }
}

