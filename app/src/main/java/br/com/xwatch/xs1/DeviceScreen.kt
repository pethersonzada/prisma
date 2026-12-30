package br.com.xwatch.xs1

import android.content.Context
import android.view.View
import android.widget.*

internal class DeviceScreen(context:Context,private val action:(Action)->Unit,
    private val toggle:(Toggle,Boolean)->Unit,private val alarmAction:(LocalAlarm)->Unit,
    private val alarmToggle:(LocalAlarm,Boolean)->Unit):LinearLayout(context){
    enum class Action { TIME,HR_INTERVAL,FIND,STOP_FIND,NEW_ALARM,ALARMS,REMEMBER,BIND,CONFIRM,UNBIND,DISCONNECT,RESTART,UPDATE,ADVANCED }
    enum class Toggle { WAKE,HR,BACKGROUND,RECONNECT,AUTO_SYNC }
    private val ui=ProductUi(context)
    private val title=ui.label("Dispositivo",26f,ui.ink,true)
    private val deviceName=ui.label("XWatch XS-1",22f,ui.ink,true)
    private val deviceStatus=ui.label("Desconectado",13f,ui.muted)
    private val rows=mutableMapOf<Action,View>()
    private val toggles=mutableMapOf<Toggle,Switch>()
    private val alarmList=ui.column()
    private val result=ui.label("",12f,ui.muted)
    private var lastAlarms:List<LocalAlarm>?=null
    init{
        orientation=VERTICAL
        ui.add(this,title,16)
        val hero=ui.panel()
        val top=ui.row().apply{
            addView(ui.glyph("device",ui.muted,34),LayoutParams(ui.dp(42),ui.dp(42)).apply{marginEnd=ui.dp(14)})
            val c=ui.column();ui.add(c,deviceName,6);ui.add(c,deviceStatus,0);addView(c,LayoutParams(0,-2,1f))
        }
        ui.add(hero,top,0);ui.add(this,hero,14)
        ui.section(this,"Relógio")
        val watch=ui.panel(0)
        row(watch,Action.TIME,"Sincronizar hora","clock")
        switch(watch,Toggle.WAKE,"Levantar pulso","watch","Última solicitação")
        switch(watch,Toggle.HR,"FC contínua","health","Última solicitação")
        row(watch,Action.HR_INTERVAL,"Intervalo da FC","clock")
        row(watch,Action.FIND,"Encontrar relógio","find")
        row(watch,Action.STOP_FIND,"Parar localização","find")
        ui.add(this,watch,12)
        val alarmHeading=ui.row().apply{
            addView(ui.label("Alarmes",20f,ui.ink,true),LayoutParams(0,-2,1f))
            addView(ui.action("Adicionar",false,"plus"){action(Action.NEW_ALARM)})
        };ui.add(this,alarmHeading,8);ui.add(this,alarmList,8)
        ui.add(this,ui.action("Gerenciar alarmes"){action(Action.ALARMS)},12)
        ui.section(this,"Conexão")
        val connection=ui.panel(0)
        switch(connection,Toggle.BACKGROUND,"Segundo plano","link")
        switch(connection,Toggle.RECONNECT,"Reconexão automática","link")
        switch(connection,Toggle.AUTO_SYNC,"Auto-sync ao conectar","sync")
        row(connection,Action.REMEMBER,"Lembrar relógio vinculado","watch")
        row(connection,Action.BIND,"Vincular relógio","link")
        row(connection,Action.CONFIRM,"Confirmar saída do QR","watch")
        row(connection,Action.UNBIND,"Desvincular","link")
        row(connection,Action.DISCONNECT,"Desconectar","link")
        ui.add(this,connection,12)
        ui.section(this,"Sistema")
        val system=ui.panel(0)
        row(system,Action.RESTART,"Reiniciar relógio","sync")
        row(system,Action.UPDATE,"Atualizações do app","sync")
        row(system,Action.ADVANCED,"Avançado & Diagnóstico","settings")
        ui.add(this,system,10)
        ui.add(this,result,0)
    }
    private fun row(parent:LinearLayout,key:Action,title:String,icon:String){
        val item=ui.setting(title,icon){action(key)}
        rows[key]=item;ui.add(parent,item,0)
    }
    private fun switch(parent:LinearLayout,key:Toggle,title:String,icon:String,detail:String=""){
        val (item,sw)=ui.toggle(title,icon,detail){toggle(key,it)}
        toggles[key]=sw;ui.add(parent,item,0)
    }
    fun render(s:BleSession.Snapshot,prefs:android.content.SharedPreferences,settings:Map<IdoSettingsProtocol.Kind,CompanionStore.RequestedSetting>,alarms:List<LocalAlarm>){
        deviceName.text=s.name
        deviceStatus.text=if(s.connected)"Conectado · ${s.battery?.let{"$it%"}?:"—"}" else "Desconectado"
        val commands=s.ready && s.ido
        val states=mapOf(Action.TIME to (s.ready&&s.time),Action.HR_INTERVAL to (s.ready&&s.hr&&s.bulk),
            Action.FIND to commands,Action.STOP_FIND to commands,Action.REMEMBER to (commands&&!s.remembered),
            Action.BIND to (s.ready&&s.bind&&!s.remembered),Action.CONFIRM to (s.ready&&s.confirm),
            Action.UNBIND to (s.ready&&s.unbind),Action.DISCONNECT to (s.connected&&!s.syncing),Action.RESTART to commands)
        states.forEach{(key,on)->rows[key]?.let{ui.enabled(it,on)}}
        for(key in listOf(Action.REMEMBER,Action.BIND,Action.CONFIRM)){
            rows[key]?.visibility=if(states[key]==true)View.VISIBLE else View.GONE
        }
        // These switches display locally requested settings, not a claim about device state.
        toggles[Toggle.WAKE]?.apply{isChecked=settings[IdoSettingsProtocol.Kind.WAKE]?.enabled==true;ui.enabled(this,s.ready&&s.wake)}
        toggles[Toggle.HR]?.apply{isChecked=settings[IdoSettingsProtocol.Kind.HEART_RATE]?.enabled==true;ui.enabled(this,s.ready&&s.hr)}
        toggles[Toggle.BACKGROUND]?.isChecked=s.background
        toggles[Toggle.RECONNECT]?.isChecked=prefs.getBoolean("auto_reconnect",false)
        toggles[Toggle.AUTO_SYNC]?.isChecked=prefs.getBoolean("full_sync_on_connect",false)
        // Short product-level feedback; protocol details stay on Advanced.
        result.text=when {
            s.syncing -> s.syncProgress
            s.settings.startsWith("ACK")||s.settings.startsWith("Resposta v3") -> "Configuração enviada. Confira no relógio."
            s.control.startsWith("Escrita ATT") -> "Comando enviado. Confira no relógio."
            s.settings.startsWith("Tempo limite")||s.control.startsWith("Tempo limite") -> "Sem resposta do relógio."
            else -> ""
        }
        if(lastAlarms!=alarms){
            lastAlarms=alarms;alarmList.removeAllViews()
            val panel=ui.panel(4)
            if(alarms.isEmpty())ui.add(panel,ui.label("Nenhum alarme salvo",14f,ui.muted).apply{setPadding(ui.dp(10),ui.dp(12),0,ui.dp(12))},0)
            alarms.forEach{alarm->
                val row=ui.row()
                val info=ui.column().apply{
                    isClickable=true;isFocusable=true;background=ui.touch();setPadding(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8));setOnClickListener{alarmAction(alarm)}
                    ui.add(this,ui.number("%02d:%02d".format(alarm.hour,alarm.minute),26f),6)
                    ui.add(this,ui.label("${alarm.label} · ${if(alarm.days==0)"Uma vez" else "Repetir"}",12f,ui.muted),0)
                }
                row.addView(info,LayoutParams(0,-2,1f))
                row.addView(Switch(context).apply{
                    contentDescription="Ativar ${alarm.label}";isChecked=alarm.enabled;minHeight=ui.dp(48)
                    setOnClickListener{alarmToggle(alarm,isChecked)}
                })
                ui.add(panel,row,4)
            }
            ui.add(alarmList,panel,0)
        }
    }
}

