package br.com.xwatch.xs1

import android.content.Context
import android.view.Gravity
import android.widget.*
import java.text.NumberFormat
import java.text.DateFormat
import java.util.Date

internal class HomeScreen(context:Context, sync:()->Unit, connect:()->Unit):LinearLayout(context){
    private val ui=ProductUi(context)
    private val name=ui.label("XWatch XS-1",14f,ui.muted)
    private val connection=ui.label("Desconectado",13f,ui.muted)
    private val dot=android.view.View(context)
    private val battery=ui.label("—%",16f,ui.ink,true)
    private val steps=ui.number("—",54f)
    private val goal=ui.label("Meta local · 8.000 passos",13f,ui.muted)
    private val progress=ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply{max=8000;progressTintList=android.content.res.ColorStateList.valueOf(ui.accent)}
    private val cells=mutableListOf<TextView>()
    private val syncButton=ui.action("Sincronizar agora",true,"sync",sync)
    private val connectButton=ui.action("Conectar",false,"link",connect)
    private val syncStatus=ui.label("",13f,ui.muted)
    private val devices=ui.column()
    private var lastDevices:List<BleSession.Device>?=null
    init{
        orientation=VERTICAL
        val header=ui.row()
        val words=ui.column()
        ui.add(words,ui.label(context.getString(R.string.app_name),28f,ui.ink,true),5)
        ui.add(words,name,5)
        val status=ui.row().apply{
            addView(dot,LayoutParams(ui.dp(9),ui.dp(9)).apply{marginEnd=ui.dp(7)})
            addView(connection)
        }
        ui.add(words,status,0)
        header.addView(words,LayoutParams(0,-2,1f))
        val pill=ui.row().apply{background=ui.shape(radius=18);setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10));addView(ui.glyph("battery",ui.muted,22));addView(battery,LayoutParams(-2,-2).apply{marginStart=ui.dp(5)})}
        header.addView(pill)
        ui.add(this,header,14)
        val hero=ui.panel(16)
        val heading=ui.row().apply{addView(ui.glyph("steps",ui.muted,22));addView(ui.label("Passos do dia",16f,ui.ink,true),LayoutParams(-2,-2).apply{marginStart=ui.dp(8)})}
        ui.add(hero,heading,8);ui.add(hero,steps,8)
        hero.addView(progress,LayoutParams(-1,ui.dp(6)).apply{bottomMargin=ui.dp(8)})
        ui.add(hero,goal,0);ui.add(this,hero,10)
        val labels=listOf("Última FC" to "health","Distância" to "distance","Bateria · mV" to "battery","Último sync" to "clock")
        for(index in 0..1){
            val row=ui.row()
            for(j in 0..1){
                val (title,icon)=labels[index*2+j]
                val card=ui.panel(13);ui.add(card,ui.glyph(icon,ui.muted,20),5);ui.add(card,ui.label(title,12f,ui.muted),4)
                val metric=ui.number("—",23f).apply{maxLines=1}
                cells.add(metric);ui.add(card,metric,0);ui.weighted(row,card,if(j==0)10 else 0)
            }
            ui.add(this,row,10)
        }
        ui.add(this,syncButton,10);ui.add(this,connectButton,8);ui.add(this,syncStatus,8)
        ui.add(this,devices,0)
    }
    fun render(s:BleSession.Snapshot,choose:(String)->Unit){
        name.text=s.name
        connection.text=when{ s.scanning->"Buscando relógios";s.syncing->"Sincronizando";s.connected->"Conectado";s.connection==BleConnectionState.State.DISCONNECTED->"Desconectado";else->"Conectando" }
        dot.background=ui.shape(if(s.connected)ui.accent else ui.muted,10)
        battery.text=s.battery?.let{"$it%"}?:"—%"
        battery.contentDescription=s.batteryDetails?.let{"Bateria ${it.percent}%, ${it.stateLabel}"} ?: "Bateria ${battery.text}"
        val live=s.live
        val format=NumberFormat.getIntegerInstance()
        steps.text=live?.steps?.let{format.format(it)}?:"—"
        val target=8000
        progress.max=target;progress.progress=live?.steps?.coerceIn(0,target.toLong())?.toInt()?:0
        goal.text="Meta local · ${format.format(target)} passos"
        cells[0].text=live?.lastHeartRate?.let{"$it bpm"}?:"—"
        cells[1].text=live?.meters?.let{String.format(java.util.Locale.getDefault(),"%.2f km",it/1000.0)}?:"—"
        cells[2].text=s.batteryDetails?.millivolts?.toString()?:"—"
        cells[3].text=s.lastSync.takeIf{it>0}?.let{DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))}?:"—"
        syncButton.text=if(s.syncing)"Sincronizando…" else "Sincronizar agora"
        ui.enabled(syncButton,s.ready&&s.ido)
        connectButton.text=when{ s.scanning->"Parar busca";s.connected->"Desconectar";s.reconnect->"Reconectar";else->"Conectar" }
        ui.enabled(connectButton,!s.syncing&&(s.connected||s.scanning||s.connection==BleConnectionState.State.DISCONNECTED))
        syncStatus.text=s.syncProgress
        syncStatus.visibility=if(s.syncProgress.isBlank())android.view.View.GONE else android.view.View.VISIBLE
        val visible=if(s.connected)emptyList() else s.devices
        if(lastDevices!=visible){
            lastDevices=visible;devices.removeAllViews()
            visible.sortedWith(compareByDescending<BleSession.Device>{it.ido}.thenByDescending{it.rssi}).forEach{d->
                ui.add(devices,ui.setting(d.name,"watch","Sinal ${d.rssi} dBm"){choose(d.address)},6)
            }
        }
    }
}

