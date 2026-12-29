package br.com.xwatch.xs1

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.widget.*
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import java.io.File
import java.util.Date
import java.util.Locale
import java.text.SimpleDateFormat
import org.json.JSONObject

class BleDiagnosticActivity : Activity() {
    private lateinit var session: BleSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store by lazy { CompanionStore(applicationContext) }
    private val prefs by lazy { getSharedPreferences("companion", MODE_PRIVATE) }
    private val background get() = getColor(R.color.brand_background)
    private val surface get() = getColor(R.color.brand_surface)
    private val ink get() = getColor(R.color.brand_ink)
    private val accent get() = getColor(R.color.brand_accent)
    private val muted get() = getColor(R.color.brand_muted)
    private val activeInk get() = getColor(R.color.brand_active_text)
    private val state get() = session.state.value
    private val report get() = state.report
    private var permissionAction: (() -> Unit)? = null
    private lateinit var status: TextView
    private lateinit var battery: TextView
    private lateinit var homeSummary: TextView
    private lateinit var healthSummary: TextView
    private lateinit var technical: TextView
    private lateinit var syncStatus: TextView
    private lateinit var controlStatus: TextView
    private lateinit var settingStatus: TextView
    private lateinit var signal: TextView
    private lateinit var output: TextView
    private lateinit var devices: LinearLayout
    private lateinit var scanButton: Button
    private lateinit var reconnectButton: Button
    private lateinit var bgButton: Button
    private val gated = mutableListOf<Pair<Button,(BleSession.Snapshot)->Boolean>>()
    private var lastDevices: List<BleSession.Device>? = null
    private var wallpaperPreview: WatchfacePreview? = null
    private var wallpaperLabel: TextView? = null
    private var historyView: TextView? = null
    private var currentPage = 0
    private var faceImage: android.graphics.Bitmap? = null
    private var faceId: String? = null
    private var faceName = "Meu mostrador"
    private var faceFavorite = false
    private var chart: HealthChart? = null
    private var period = 7
    private var metric = 0
    private var lastHistoryKey = ""
    private var filterDirection = "Todos"
    private var filterChannel = "Todos"
    private var filterOpcode = ""
    private var lastCapture = ""
    private lateinit var validationPanel: LinearLayout
    private lateinit var validationSummary: TextView
    private var validationExpanded = false
    private var validationAddress: String? = null
    private val pages = mutableListOf<LinearLayout>()
    private lateinit var scroll: ScrollView
    private lateinit var nav: LinearLayout
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    private fun box(color:Int=surface,radius:Int=16) = GradientDrawable().apply {
        setColor(color); cornerRadius=dp(radius).toFloat(); setStroke(dp(1),getColor(R.color.brand_border))
    }
    private fun column() = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun page() = column().apply { setPadding(dp(20),dp(12),dp(20),dp(24)) }
    private fun add(parent:LinearLayout,view:View,margin:Int=10) {
        parent.addView(view,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(margin)})
    }
    private fun text(parent:LinearLayout,value:String,size:Float=15f,color:Int=ink,bold:Boolean=false):TextView =
        TextView(this).apply { text=value;textSize=size;setTextColor(color);if(bold)setTypeface(null,Typeface.BOLD);add(parent,this) }
    private fun heading(parent:LinearLayout,label:String) { text(parent,label,22f,ink,true) }
    private fun card(parent:LinearLayout,label:String,value:String):TextView {
        val panel=column().apply { background=box();setPadding(dp(16),dp(15),dp(16),dp(15)) }
        text(panel,label,13f,muted,true)
        val result=text(panel,value,17f)
        add(parent,panel,14)
        return result
    }
    private fun button(parent:LinearLayout,label:String,primary:Boolean=false, enabled: ((BleSession.Snapshot)->Boolean)?=null, action:()->Unit):Button =
        Button(this).apply {
            text=label;isAllCaps=false;textSize=14f; minHeight=dp(48)
            setTextColor(if(primary) getColor(R.color.brand_on_accent) else ink);background=box(if(primary)accent else surface,12)
            setPadding(dp(12),dp(7),dp(12),dp(7));setOnClickListener{action()};add(parent,this,8)
            if(enabled!=null){gated.add(this to enabled);isEnabled=enabled(state)}
        }
    private fun confirm(title:String,description:String,action:()->Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(description).setNegativeButton("Cancelar",null)
            .setPositiveButton("Confirmar"){_,_->action()}.show()
    }
    private fun requireBle(action:()->Unit) {
        if(session.permitted()) action() else {
            permissionAction=action
            requestPermissions(session.requiredPermissions(),120)
        }
    }
    private fun log(message:String) = session.log(message)
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        session=BleSessionOwner.attach(this)
        val light = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK != android.content.res.Configuration.UI_MODE_NIGHT_YES
        androidx.core.view.WindowInsetsControllerCompat(window,window.decorView).apply {
            isAppearanceLightStatusBars=light;isAppearanceLightNavigationBars=light
        }
        buildUi()
        showPage(savedInstanceState?.getInt("page")?.coerceIn(0,4) ?: 0)
        scope.launch { session.state.collect { render(it) } }
    }
    override fun onSaveInstanceState(outState:Bundle) { outState.putInt("page",currentPage);super.onSaveInstanceState(outState) }
    private fun buildUi() {
        val shell=column().apply{setBackgroundColor(this@BleDiagnosticActivity.background)}
        val top=TextView(this).apply { text="XWatch XS-1";textSize=23f;setTextColor(ink);setTypeface(null,Typeface.BOLD);setPadding(dp(20),dp(14),dp(20),dp(10)) }
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(dp(12),0,0,0)}
        header.addView(ImageView(this).apply{setImageResource(R.drawable.ic_xwatch_foreground);contentDescription=null},LinearLayout.LayoutParams(dp(66),dp(66)))
        header.addView(top)
        shell.addView(header)
        scroll=ScrollView(this).apply{isFillViewport=true}
        shell.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        nav=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setBackgroundColor(surface)}
        shell.addView(nav)
        listOf("Início","Saúde","Mostradores","Dispositivo").forEachIndexed { i,label ->
            nav.addView(Button(this).apply {
                text=label;isAllCaps=false;textSize=12f;setTextColor(muted);setPadding(0,0,0,0);setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener{showPage(i)}
            },LinearLayout.LayoutParams(0,dp(62),1f))
        }
        repeat(5){pages.add(page())}
        buildHome(pages[0]);buildHealth(pages[1]);buildFaces(pages[2]);buildDevice(pages[3]);buildAdvanced(pages[4])
        setContentView(shell.apply{applySystemBarInsets()})
    }
    private fun showPage(index:Int) {
        currentPage=index;scroll.removeAllViews();scroll.addView(pages[index]);scroll.scrollTo(0,0)
        pages[index].alpha=.75f;pages[index].animate().alpha(1f).setDuration(150).start()
        for(i in 0 until nav.childCount)(nav.getChildAt(i) as Button).setTextColor(if(i==index)activeInk else muted)
        if(index==1)renderHistory()
        if(index==4)renderValidation()
    }
    private fun buildHome(parent:LinearLayout) {
        heading(parent,"Meu relógio")
        status=card(parent,"Conexão","Desconectado")
        battery=card(parent,"Bateria","—").apply{textSize=34f;typeface=Typeface.MONOSPACE;setTextColor(activeInk)}
        homeSummary=card(parent,"Dados atuais","Ainda não consultados")
        button(parent,"Atualizar bateria",true,{it.ready && it.ido}) { query(IdoQueries.Query.BATTERY) }
        button(parent,"Atualizar atividade",false,{it.ready && it.ido}) { query(IdoQueries.Query.LIVE_DATA) }
        button(parent,"Sincronizar horário",false,{it.time}) { entry(IdoEntryProtocol.Command.SET_TIME) }
        reconnectButton=button(parent,"Reconectar"){requireBle{session.reconnect()}}
        scanButton=button(parent,"Buscar relógios"){requireBle{session.startScan()}}
        button(parent,"Parar busca",false,{it.scanning}){session.stopScan()}
        button(parent,"Desconectar",false,{it.connection!=BleConnectionState.State.DISCONNECTED}){session.disconnectCurrent()}
        devices=column();add(parent,devices)
    }
    private fun query(q:IdoQueries.Query) { session.query(state.epoch,q) }
    private fun buildHealth(parent:LinearLayout) {
        heading(parent,"Saúde")
        healthSummary=card(parent,"Consulta instantânea","—")
        button(parent,"Atualizar atividade",true,{it.ready && it.ido}){query(IdoQueries.Query.LIVE_DATA)}
        chart=HealthChart(this).apply { background=box();parent.addView(this,LinearLayout.LayoutParams(-1,dp(180)).apply{bottomMargin=dp(12)}) }
        button(parent,"Período: Hoje / 7 dias / 30 dias"){AlertDialog.Builder(this).setItems(arrayOf("Hoje","7 dias","30 dias")){_,i->period=listOf(1,7,30)[i];renderHistory()}.show()}
        button(parent,"Selecionar métrica"){AlertDialog.Builder(this).setItems(arrayOf("Passos (instantâneo)","Distância (instantâneo)","FC (instantâneo)","FC (v3 experimental)","SpO₂ (v3 experimental)","Estresse (v3 experimental)","Passos (v3 experimental)","Distância (v3 experimental)")){_,i->metric=i;renderHistory()}.show()}
        historyView=card(parent,"Resumo do período","Nenhuma consulta salva.")
        button(parent,"Exportar histórico CSV"){exportHealth(false)}
        button(parent,"Exportar histórico JSON"){exportHealth(true)}
        button(parent,"Apagar histórico") { state.address?.let { address ->
            confirm("Apagar histórico?","Os dados locais deste dispositivo serão excluídos."){store.clearHistory(address);renderHistory()}
        }}
        syncStatus=card(parent,"Histórico v3","Aguardando validação.")
        button(parent,"Consultar tamanho do histórico",false,{it.ready && it.bulk}) {
            val epoch=state.epoch
            confirm("Histórico v3","Consultar tamanho sem alterar offsets?"){session.probe(epoch)}
        }
        button(parent,"Sincronizar histórico v3 (experimental)",false,{it.ready && it.bulk}){
            val e=state.epoch
            val types=listOf(IdoHealthV3.Type.HR,IdoHealthV3.Type.SPO2,IdoHealthV3.Type.PRESSURE,IdoHealthV3.Type.SPORT)
            val labels=types.map{it.label}.toTypedArray()
            val chosen=BooleanArray(types.size){true}
            AlertDialog.Builder(this).setTitle("Tipos de histórico").setMultiChoiceItems(labels,chosen){_,i,on->chosen[i]=on}
                .setPositiveButton("Continuar"){_,_->val selected=types.filterIndexed{i,_->chosen[i]};if(selected.isNotEmpty())confirm("Sincronização v3","Offsets permanecem em zero. Dados podem ser incompatíveis; nenhuma estimativa será criada."){session.syncHealth(e,selected)}}
                .setNegativeButton("Cancelar",null).show()
        }
        button(parent,"Diagnóstico HEX local de saúde"){val on=prefs.getBoolean("raw_health_diagnostic",false);confirm("Diagnóstico local","Pode conter registros pessoais. ${if(on)"Desativar?" else "Ativar no logcat, sem exportar automaticamente?"}"){prefs.edit().putBoolean("raw_health_diagnostic",!on).apply()}}
        card(parent,"Sono, atividade detalhada e natação","Formatos ainda não homologados; não são estimados.")
    }
    private fun historyDate() = java.time.LocalDate.now().minusDays((period-1).toLong())
    private fun historyRows():Pair<List<CompanionStore.Snapshot>,List<CompanionStore.StoredMetric>> {
        val address=state.address ?: return emptyList<CompanionStore.Snapshot>() to emptyList()
        val date=historyDate()
        return try {
            val rows=store.snapshots(address,date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
            rows to store.metrics(address,date.toString())
        }catch(_:Exception){emptyList<CompanionStore.Snapshot>() to emptyList()}
    }
    private fun renderHistory() {
        if(!::session.isInitialized)return
        val (rows,synced)=historyRows()
        val names=listOf("Passos • instantâneo","Distância (m) • instantâneo","FC (bpm) • instantâneo","FC • v3 experimental","SpO₂ • v3 experimental","Estresse • v3 experimental","Passos • v3 experimental","Distância (m) • v3 experimental")
        val groups=if(metric<3)rows.groupBy{java.time.Instant.ofEpochMilli(it.capturedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()}
            .mapValues{(_,v)->when(metric){0->listOf(v.first().steps.toFloat());1->listOf(v.first().meters.toFloat());else->v.mapNotNull{it.heartRate?.toFloat()}}}
        else if(metric<6) synced.filter{it.type==listOf(3,1,2)[metric-3]}.groupBy{it.date}.mapValues{(_,v)->v.map{it.value.toFloat()}}
        else sportRows().associate{row->row.date to listOf(if(metric==6)row.steps.toFloat() else row.meters.toFloat())}
        val valid=groups.filterValues{it.isNotEmpty()}.toSortedMap()
        chart?.label=names[metric]
        chart?.points=valid.map{(day,values)->HealthChart.Point(day.takeLast(5),values.average().toFloat())}
        val values=valid.values.flatten()
        historyView?.text=if(values.isEmpty())"Nenhuma amostra desta série no período." else {
            val summary=if(metric in 2..5)"Mín ${values.minOrNull()?.toInt()} • Média ${values.average().toInt()} • Máx ${values.maxOrNull()?.toInt()}" else "Último valor ${valid.values.last().last().toLong()}"
            "$summary\n${valid.size} dias com observações • ${if(metric<3)"consultas instantâneas" else "dados v3 experimentais"}"
        }
    }
    private fun sportRows():List<CompanionStore.StoredSport> = try{state.address?.let{store.sports(it,historyDate().toString())}.orEmpty()}catch(_:Exception){emptyList()}
    private fun exportHealth(json:Boolean) {
        val (rows,synced)=historyRows()
        val records=buildList<JSONObject>{
            rows.forEach{r->add(JSONObject().put("source","instantaneo").put("timestamp_ms",r.capturedAt).put("steps",r.steps).put("meters",r.meters).put("hr",r.heartRate ?: JSONObject.NULL))}
            synced.forEach{r->add(JSONObject().put("source","v3_experimental").put("type",r.type).put("date",r.date).put("second",r.second).put("value",r.value))}
            sportRows().forEach{r->add(JSONObject().put("source","v3_esporte").put("type",8).put("date",r.date).put("steps",r.steps).put("meters",r.meters).put("covered_minutes",r.covered))}
        }
        if(json)shareSession("application/json",org.json.JSONArray(records).toString(2))
        else {
            val fields=listOf("source","timestamp_ms","steps","meters","hr","type","date","second","value","covered_minutes")
            shareSession("text/csv",fields.joinToString(",")+"\n"+records.joinToString("\n"){r->fields.joinToString(","){k->if(r.isNull(k))"" else r.optString(k,"")}})
        }
    }
    private fun buildFaces(parent:LinearLayout) {
        heading(parent,"Watchface Studio")
        wallpaperPreview=WatchfacePreview(this).apply{
            scaleType=ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(35,38,41));contentDescription="Mostrador local com valores simulados"
            parent.addView(this,LinearLayout.LayoutParams(dp(220),dp(220)).apply{gravity=android.view.Gravity.CENTER_HORIZONTAL;bottomMargin=dp(12)})
        }
        wallpaperLabel=card(parent,"Prévia local","Horário e métricas simulados. Resolução física não confirmada.")
        button(parent,"Escolher imagem",true){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="image/*";addCategory(Intent.CATEGORY_OPENABLE)},123)}
        button(parent,"Proporção"){AlertDialog.Builder(this).setItems(arrayOf("1:1","4:5","3:4")){_,i->
            wallpaperPreview?.let{it.design=it.design.copy(ratio=i)};resizeFace()
        }.show()}
        button(parent,"Cor do relógio"){AlertDialog.Builder(this).setItems(arrayOf("Branco","Verde","Dourado","Preto")){_,i->
            wallpaperPreview?.ink=listOf(Color.WHITE,accent,Color.rgb(255,211,110),Color.BLACK)[i]
        }.show()}
        button(parent,"Posição do horário"){AlertDialog.Builder(this).setItems(arrayOf("Topo","Centro","Base")){_,i->wallpaperPreview?.let{it.design=it.design.copy(position=i)}}.show()}
        button(parent,"Alternar peso da fonte"){wallpaperPreview?.let{it.design=it.design.copy(heavy=!it.design.heavy)}}
        button(parent,"Contraste da imagem"){AlertDialog.Builder(this).setItems(arrayOf("0%","25%","50%","75%")){_,i->wallpaperPreview?.let{it.design=it.design.copy(scrim=i*25)}}.show()}
        button(parent,"Complicações"){val preview=wallpaperPreview ?: return@button
            val names=arrayOf("Bateria","Passos","FC","Data","Dia da semana")
            AlertDialog.Builder(this).setMultiChoiceItems(names,BooleanArray(5){preview.design.has(it)}){_,i,_->preview.design=preview.design.toggle(i)}.setPositiveButton("OK",null).show()
        }
        button(parent,"Restaurar recorte"){wallpaperPreview?.let{it.design=it.design.copy(zoom=1f,panX=0f,panY=0f)}}
        text(parent,"Arraste e use dois dedos para ajustar a imagem.",13f,muted)
        button(parent,"Salvar na biblioteca",true){saveFaceDialog(false)}
        button(parent,"Duplicar mostrador"){saveFaceDialog(true)}
        button(parent,"Biblioteca de mostradores"){browseFaces()}
        button(parent,"Exportar prévia PNG"){exportFace()}
        button(parent,"Novo mostrador"){faceId=null;faceName="Meu mostrador";faceFavorite=false;faceImage=null;wallpaperPreview?.setImageDrawable(null);wallpaperPreview?.design=FaceDesign();resizeFace()}
        button(parent,"Presets de cor"){AlertDialog.Builder(this).setItems(arrayOf("Grafite","Oceano","Violeta")){_,i->
            val colors=listOf(surface,Color.rgb(0,84,112),Color.rgb(58,33,92))
            faceImage=android.graphics.Bitmap.createBitmap(2,2,android.graphics.Bitmap.Config.ARGB_8888).apply{eraseColor(colors[i])}
            wallpaperPreview?.setImageBitmap(faceImage)
        }.show()}
        button(parent,"Enviar ao relógio",false,{false}){}
        text(parent,"Envio bloqueado até confirmar o protocolo de mostradores por captura real.",14f,muted)
    }
    private fun entry(command:IdoEntryProtocol.Command) {
        val epoch=state.epoch
        val explanation=when(command){
            IdoEntryProtocol.Command.BIND->"Vincular somente seu próprio relógio. Pode modificar o vínculo; confirme o estado no dispositivo."
            IdoEntryProtocol.Command.UNBIND->"Pode restaurar o QR Code ou causar perda de dados. O comando de desvínculo não está homologado no XS-1."
            else->"Enviar data e horário locais do Android; confira o resultado no relógio."
        }
        confirm(command.label,explanation){session.entry(epoch,command)}
    }
    private fun chooseSetting(kind:IdoSettingsProtocol.Kind) {
        val epoch=state.epoch
        AlertDialog.Builder(this).setTitle(kind.label).setItems(arrayOf("Ativar","Desativar")){_,choice->
            fun apply(interval:Int) = confirm(kind.label,"Aplicar configuração experimental?"){session.setting(epoch,IdoSettingsProtocol.Request(kind,choice==0,interval))}
            if(kind==IdoSettingsProtocol.Kind.HEART_RATE && choice==0 && state.bulk) {
                val intervals=IdoSettingsProtocol.intervals
                AlertDialog.Builder(this).setTitle("Intervalo").setItems(intervals.map{if(it==255)"Inteligente" else "$it s"}.toTypedArray()){_,i->apply(intervals[i])}.show()
            } else apply(300)
        }.show()
    }
    private fun buildDevice(parent:LinearLayout) {
        heading(parent,"Dispositivo")
        bgButton=button(parent,"Manter conexão em segundo plano"){toggleBackground()}
        button(parent,"Reconexão automática"){val enabled=prefs.getBoolean("auto_reconnect",false);confirm("Reconexão automática",if(enabled)"Desativar?" else "Ativar até cinco tentativas com intervalo crescente?"){session.autoReconnect(!enabled)}}
        button(parent,"Lembrar relógio já vinculado",false,{it.ready && it.ido}) {
            val epoch=state.epoch;confirm("Guardar dispositivo","Confirme que já está vinculado. Não envia bind."){session.remember(epoch)}
        }
        button(parent,"Atualizar atividade ao conectar"){val enabled=prefs.getBoolean("sync_on_connect",false);confirm("Consulta automática",if(enabled)"Desativar?" else "Consultar atividade do relógio lembrado após conectar?"){prefs.edit().putBoolean("sync_on_connect",!enabled).apply()}}
        heading(parent,"Vínculo e horário")
        button(parent,"Sincronizar hora ao conectar"){val enabled=prefs.getBoolean("time_on_connect",false)
            confirm("Horário automático",if(enabled)"Desativar?" else "Enviar horário somente ao dispositivo lembrado depois da conexão? Não altera vínculo."){prefs.edit().putBoolean("time_on_connect",!enabled).apply()}}

        button(parent,"Vincular",false,{it.bind}){entry(IdoEntryProtocol.Command.BIND)}
        button(parent,"Confirmar saída do QR",false,{it.confirm}){val e=state.epoch;confirm("Verificação física","O relógio saiu do QR Code?"){session.confirmScreen(e)}}
        button(parent,"Sincronizar horário",false,{it.time}){entry(IdoEntryProtocol.Command.SET_TIME)}
        button(parent,"Desvincular",false,{it.unbind}){entry(IdoEntryProtocol.Command.UNBIND)}
        heading(parent,"Tela e monitoramento")
        settingStatus=card(parent,"Configurações","—")
        button(parent,"Levantar pulso",false,{it.wake}){chooseSetting(IdoSettingsProtocol.Kind.WAKE)}
        button(parent,"FC contínua",false,{it.hr}){chooseSetting(IdoSettingsProtocol.Kind.HEART_RATE)}
        controlStatus=card(parent,"Localização e alarmes","—")
        button(parent,"Encontrar relógio",false,{it.ready && it.ido}){session.control(state.epoch,IdoControlProtocol.findWatch(true))}
        button(parent,"Parar localização",false,{it.ready && it.ido}){session.control(state.epoch,IdoControlProtocol.findWatch(false))}
        button(parent,"Alarme no primeiro slot",false,{it.ready && it.ido}){
            val e=state.epoch;confirm("Alarme","Pode substituir o primeiro alarme no relógio."){
                android.app.TimePickerDialog(this,{_,h,m->session.control(e,IdoControlProtocol.alarm(0,true,h,m))},7,0,true).show()
            }
        }
        button(parent,"Alerta de perda de conexão"){session.alert(!state.alert)}
        button(parent,"Central de alarmes"){alarmsDialog()}
        card(parent,"Notificações do celular","Envelope ID115 de referência. Encaminhamento real exige confirmação física do teste.")
        button(parent,"Configurar notificações"){notificationDialog()}
        button(parent,"Notificação de teste",false,{it.ready && it.ido}){
            val epoch=state.epoch;confirm("Teste ID115","Enviar apenas texto sintético XWatch / Teste BLE? Confira a tela do relógio."){
                session.notification(epoch,1,"XWatch","Teste BLE",true)
            }
        }
        button(parent,"Confirmar teste no relógio"){val verified=prefs.getBoolean("notification_verified",false)
            confirm("Encaminhamento real",if(verified)"Revogar confirmação e parar encaminhamento?" else "Você viu a notificação de teste no XS-1? Só confirme se observou. O filtro opt-in e a lista de apps continuam necessários."){
                if(verified)prefs.edit().putBoolean("notification_verified",false).remove("notification_verified_address").apply()
                else if(!session.confirmNotificationTest())log("Confirmação não registrada: lembre o dispositivo e conclua o teste com ACK nesta sessão.")
            }
        }
        button(parent,"Avançado"){showPage(4)}
        button(parent,"Atualizações do aplicativo"){startActivity(Intent(this,MainActivity::class.java).putExtra("fromCompanion",true))}
    }
    private fun toggleBackground() {
        if(BleSessionOwner.isRunning()){stopService(Intent(this,XWatchConnectionService::class.java));return}
        confirm("Segundo plano","Manter a sessão BLE com notificação persistente? O Android pode encerrar o processo por restrições do sistema.") {
            requireBle {
                if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
                    permissionAction={startBackground()};requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),124)
                } else startBackground()
            }
        }
    }
    private fun startBackground() {
        if(!session.permitted() || (Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)){log("Permissões de segundo plano indisponíveis.");return}
        try{ContextCompat.startForegroundService(this,Intent(this,XWatchConnectionService::class.java))}
        catch(_:Exception){log("Não foi possível iniciar o serviço de conexão.")}
    }
    private fun validationEntries():List<PhysicalValidation.Entry> =
        state.address?.let { store.validation(it) } ?: PhysicalValidation.complete(emptyList())
    private fun renderValidation() {
        if(!::validationPanel.isInitialized)return
        validationAddress=state.address
        validationPanel.removeAllViews()
        val records=try{validationEntries()}catch(_:Exception){
            validationSummary.text="Banco de homologação indisponível."
            return
        }
        validationSummary.text="${records.count{it.status==PhysicalValidation.Status.OK}} OK · ${records.count{it.status==PhysicalValidation.Status.FAILED}} falhou · ${records.count{it.status==PhysicalValidation.Status.PENDING}} pendente"
        if(validationAddress==null)text(validationPanel,"Conecte ou lembre um relógio para registrar os resultados.",13f,muted)
        records.forEach { item ->
            val row=button(validationPanel,"${item.item.label} · ${item.status.label}"){
                validationAddress?.let { address-> editValidation(address,item) }
            }
            row.isEnabled=validationAddress!=null
            if(item.status!=PhysicalValidation.Status.PENDING)row.setTextColor(activeInk)
            if(item.observation!=PhysicalValidation.Observation.NONE || item.localNote.isNotBlank())
                text(validationPanel,item.observation.label + if(item.localNote.isNotBlank()) " · ${item.localNote}" else "",13f,muted)
        }
    }
    private fun editValidation(address:String,entry:PhysicalValidation.Entry) {
        val layout=column().apply{setPadding(dp(20),dp(12),dp(20),0)}
        val statuses=PhysicalValidation.Status.entries
        val observations=PhysicalValidation.Observation.entries
        text(layout,"Resultado observado",14f,ink,true)
        val statusPicker=Spinner(this).apply{
            adapter=ArrayAdapter(this@BleDiagnosticActivity,android.R.layout.simple_spinner_dropdown_item,statuses.map{it.label})
            setSelection(statuses.indexOf(entry.status))
        }
        add(layout,statusPicker)
        text(layout,"Observação técnica (exportável)",14f,ink,true)
        val observationPicker=Spinner(this).apply{
            adapter=ArrayAdapter(this@BleDiagnosticActivity,android.R.layout.simple_spinner_dropdown_item,observations.map{it.label})
            setSelection(observations.indexOf(entry.observation))
        }
        add(layout,observationPicker)
        val note=EditText(this).apply{
            hint="Nota local opcional (120 caracteres)"
            filters=arrayOf(android.text.InputFilter.LengthFilter(120))
            setSingleLine(true);setText(entry.localNote)
        }
        add(layout,note)
        text(layout,"A nota livre fica no celular. Marcar OK não habilita comandos nem offsets.",12f,muted)
        AlertDialog.Builder(this).setTitle(entry.item.label).setView(layout)
            .setNegativeButton("Cancelar",null).setPositiveButton("Salvar"){_,_->
                if(state.address!=address){log("Dispositivo alterado; homologação não salva.");return@setPositiveButton}
                try {
                    store.saveValidation(address,PhysicalValidation.Entry(entry.item,statuses[statusPicker.selectedItemPosition],
                        observations[observationPicker.selectedItemPosition],PhysicalValidation.note(note.text.toString())))
                    renderValidation()
                }catch(_:Exception){log("Não foi possível salvar a homologação.")}
            }.show()
    }
    private fun exportValidation(json:Boolean) {
        val records=try{validationEntries()}catch(_:Exception){
            android.widget.Toast.makeText(this,"Banco de homologação indisponível; exportação cancelada.",android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if(json){
            val reportJson=JSONObject(HardwareInvestigationReport.json(report.joinToString("\n"),BuildConfig.VERSION_NAME,System.currentTimeMillis()))
            reportJson.put("btsnoop_summary",lastCapture);reportJson.put("health_status",state.sync)
            reportJson.put("physical_validation",BleReportSanitizer.validationJson(records))
            shareSession("application/json",reportJson.toString(2))
        }else shareSession("text/plain","# XWatch XS-1\n\n## Eventos\n"+BleReportSanitizer.sanitize(report.joinToString("\n"))+
            "\n\n## Saúde v3\n"+state.sync+"\n\n## Captura HCI\n"+lastCapture+
            "\n\n## Homologação física (declarada pelo usuário)\n"+BleReportSanitizer.validationMarkdown(records))
    }
    private fun buildAdvanced(parent:LinearLayout) {
        heading(parent,"Avançado")
        validationSummary=card(parent,"Checklist de homologação física","11 pendentes")
        button(parent,"Abrir / fechar checklist"){
            validationExpanded=!validationExpanded
            validationPanel.visibility=if(validationExpanded)View.VISIBLE else View.GONE
            if(validationExpanded)renderValidation()
        }
        validationPanel=column().apply{visibility=View.GONE}
        add(parent,validationPanel)
        technical=card(parent,"Sessão GATT","—")
        signal=card(parent,"Sinal","—")
        button(parent,"Medir sinal",false,{it.ready}){session.signal(state.epoch)}
        button(parent,"Ler dados básicos",false,{it.standardRead}){session.read(state.epoch,false)}
        button(parent,"Leitura proprietária",false,{it.vendorRead}){val e=state.epoch;confirm("Leitura exploratória","Ler até 8 características READ sem emitir comandos de escrita?"){session.read(e,true)}}
        button(parent,"Consultas IDO",false,{it.ready && it.ido}){
            val e=state.epoch;val queries=IdoQueries.Query.entries
            AlertDialog.Builder(this).setItems(queries.map{it.label}.toTypedArray()){_,i->confirm("Consulta IDO","Enviar consulta experimental?"){session.query(e,queries[i])}}.show()
        }
        button(parent,"Ler QR Code"){GmsBarcodeScanning.getClient(this).startScan().addOnSuccessListener(this){
            AlertDialog.Builder(this).setTitle("QR Code").setMessage(it.rawValue?.take(4000) ?: "Sem conteúdo").setPositiveButton("Fechar",null).show()
        }.addOnFailureListener(this){log("Leitura QR indisponível.")}}
        button(parent,"Analisar captura HCI btsnoop"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="*/*";addCategory(Intent.CATEGORY_OPENABLE)},122)}
        button(parent,"Exportar diagnóstico JSON"){exportValidation(true)}
        button(parent,"Exportar relatório TXT / Markdown"){exportValidation(false)}
        button(parent,"Salvar sessão"){DiagnosticHistory(this).save(report.joinToString("\n"));log("Sessão salva localmente.")}
        button(parent,"Histórico de diagnóstico"){showHistory()}
        button(parent,"Importar diagnóstico JSON"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="application/json";addCategory(Intent.CATEGORY_OPENABLE)},121)}
        button(parent,"Retenção do histórico"){
            val history=DiagnosticHistory(this);val limits=intArrayOf(5,20,50)
            AlertDialog.Builder(this).setItems(limits.map{"$it sessões"}.toTypedArray()){_,i->confirm("Alterar retenção","Sessões mais antigas podem ser excluídas."){history.setRetention(limits[i])}}.show()
        }
        button(parent,"Filtrar direção"){AlertDialog.Builder(this).setItems(arrayOf("Todos","TX","RX")){_,i->filterDirection=listOf("Todos","TX","RX")[i];renderLogs()}.show()}
        button(parent,"Filtrar canal"){val choices=arrayOf("Todos","0AF1","0AF2","0AF6","0AF7","Outros");AlertDialog.Builder(this).setItems(choices){_,i->filterChannel=choices[i];renderLogs()}.show()}
        button(parent,"Filtrar opcode"){val input=EditText(this).apply{hint="Ex.: 05";setSingleLine(true);setText(filterOpcode)}
            AlertDialog.Builder(this).setView(input).setPositiveButton("Aplicar"){_,_->filterOpcode=input.text.toString().take(4);renderLogs()}.setNegativeButton("Cancelar",null).show()}
        output=card(parent,"Eventos técnicos","—").apply{textSize=12f;setTextIsSelectable(true)}
        button(parent,"Voltar ao dispositivo"){showPage(3)}
    }
    private fun render(s:BleSession.Snapshot) {
        status.text=s.status;status.setTextColor(if(s.ready)activeInk else ink)
        battery.text=s.battery?.let{"$it%"} ?: "—"
        homeSummary.text=s.home;healthSummary.text=s.health;technical.text=s.technical;syncStatus.text=s.sync
        signal.text=s.signal;settingStatus.text=s.settings;controlStatus.text=s.control
        reconnectButton.isEnabled=s.reconnect;scanButton.isEnabled=!s.scanning && s.connection==BleConnectionState.State.DISCONNECTED
        bgButton.text=if(s.background)"Segundo plano: ativo • desativar" else "Manter conexão em segundo plano"
        gated.forEach{(b,p)->b.isEnabled=p(s);b.alpha=if(b.isEnabled)1f else .45f}
        if(lastDevices!=s.devices){
            lastDevices=s.devices;devices.removeAllViews()
            s.devices.forEach{d->button(devices,"${d.name} • ${d.rssi} dBm"+if(d.ido)" • IDO" else ""){
                requireBle{session.inspect(d.address)}
            }}
        }
        renderLogs()
        if(currentPage==4 && validationAddress!=s.address)renderValidation()
        val historyKey="${s.address}:${s.updatedAt}:${s.sync}"
        if(currentPage==1 && historyKey!=lastHistoryKey){lastHistoryKey=historyKey;renderHistory()}
    }
    private fun renderLogs() {
        if(::output.isInitialized)output.text=report.filter{DiagnosticFilter.matches(it,filterDirection,filterChannel,filterOpcode)}.takeLast(80).joinToString("\n")
    }
    private fun resizeFace(){
        wallpaperPreview?.let{view->view.layoutParams=LinearLayout.LayoutParams(dp(220),dp(view.design.height(220))).apply{gravity=android.view.Gravity.CENTER_HORIZONTAL;bottomMargin=dp(12)}}
    }
    private fun faceFile(id:String):File{
        require(id.matches(Regex("[a-f0-9-]{36}")))
        return File(File(filesDir,"watchfaces").apply{mkdirs()},"$id.png")
    }
    private fun saveFaceDialog(duplicate:Boolean){
        val preview=wallpaperPreview ?: return
        val input=EditText(this).apply{setSingleLine(true);setText(if(duplicate)"$faceName cópia" else faceName)}
        AlertDialog.Builder(this).setTitle("Nome do mostrador").setView(input).setNegativeButton("Cancelar",null).setPositiveButton("Salvar"){_,_->
            val name=input.text.toString().trim().take(60)
            if(name.isEmpty())return@setPositiveButton
            val id=java.util.UUID.randomUUID().toString()
            try{
                val image=faceImage
                if(image!=null)faceFile(id).outputStream().use{check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}
                store.saveFace(LocalFace(id,name,if(duplicate)false else faceFavorite,preview.design,image!=null))
                if(!duplicate)faceId?.let{old->if(old!=id){try{store.deleteFace(old);faceFile(old).delete()}catch(_:Exception){log("Cópia anterior mantida localmente.")}}}
                faceId=id;faceName=name;faceFavorite=if(duplicate)false else faceFavorite
                wallpaperLabel?.text="Salvo: $name • prévia local"
            }catch(_:Exception){faceFile(id).delete();wallpaperLabel?.text="Não foi possível salvar o mostrador."}
        }.show()
    }
    private fun browseFaces(){
        val faces=store.faces()
        if(faces.isEmpty()){wallpaperLabel?.text="Biblioteca vazia. Salve um mostrador primeiro.";return}
        AlertDialog.Builder(this).setTitle("Biblioteca local").setItems(faces.map{(if(it.favorite)"Favorito • " else "")+it.name}.toTypedArray()){_,i->
            val face=faces[i]
            AlertDialog.Builder(this).setTitle(face.name).setItems(arrayOf("Editar / renomear","Alternar favorito","Excluir")){_,action->
                when(action){
                    0->{faceId=face.id;faceName=face.name;faceFavorite=face.favorite
                        faceImage=if(face.image)android.graphics.BitmapFactory.decodeFile(faceFile(face.id).absolutePath)else null
                        wallpaperPreview?.setImageBitmap(faceImage);wallpaperPreview?.design=face.design;resizeFace();wallpaperLabel?.text=face.name}
                    1->{store.saveFace(face.copy(favorite=!face.favorite));browseFaces()}
                    2->confirm("Excluir mostrador","Excluir a cópia local?"){store.deleteFace(face.id);faceFile(face.id).delete();if(faceId==face.id)faceId=null}
                }
            }.show()
        }.show()
    }
    private fun exportFace(){
        val view=wallpaperPreview ?: return
        if(view.width<=0 || view.height<=0)return
        try{
            val bitmap=android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            val file=File(cacheDir,"xwatch-previa.png")
            file.outputStream().use{check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}
            bitmap.recycle()
            val uri=FileProvider.getUriForFile(this,"${BuildConfig.APPLICATION_ID}.provider",file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{type="image/png";putExtra(Intent.EXTRA_STREAM,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)},"Exportar prévia"))
        }catch(_:Exception){wallpaperLabel?.text="Não foi possível exportar."}
    }
    private fun alarmsDialog(){
        val alarms=store.alarms()
        val labels=alarms.map{"%02d:%02d • %s • slot %d".format(it.hour,it.minute,it.label,it.slot+1)}+"Novo alarme local"
        AlertDialog.Builder(this).setTitle("Alarmes locais").setItems(labels.toTypedArray()){_,i->
            if(i==alarms.size){editAlarm(null);return@setItems}
            val alarm=alarms[i]
            AlertDialog.Builder(this).setTitle(alarm.label).setItems(arrayOf("Editar","Alternar ativo","Enviar ao relógio","Excluir local")){_,choice->
                when(choice){
                    0->editAlarm(alarm)
                    1->{store.saveAlarm(alarm.copy(enabled=!alarm.enabled));alarmsDialog()}
                    2->{if(alarm.slot!=0){log("Apenas o primeiro slot tem autorização experimental; quantidade de slots do XS-1 não comprovada.");return@setItems}
                        val e=state.epoch;confirm("Enviar alarme","Pode substituir o alarme no primeiro slot do relógio."){session.control(e,alarm.packet())}}
                    3->confirm("Excluir","Apenas do banco local?"){store.deleteAlarm(alarm.slot);alarmsDialog()}
                }
            }.show()
        }.show()
    }
    private fun editAlarm(existing:LocalAlarm?){
        val used=store.alarms().map{it.slot}.toSet()
        val slot=existing?.slot ?: (0..15).firstOrNull{it !in used} ?: return
        val name=EditText(this).apply{setSingleLine(true);setText(existing?.label ?: "Alarme ${slot+1}")}
        AlertDialog.Builder(this).setTitle("Nome local").setView(name).setPositiveButton("Continuar"){_,_->
            val label=name.text.toString().trim().take(60)
            android.app.TimePickerDialog(this,{_,h,m->
                var days=existing?.days ?: 0
                AlertDialog.Builder(this).setTitle("Repetição").setMultiChoiceItems(arrayOf("Seg","Ter","Qua","Qui","Sex","Sáb","Dom"),BooleanArray(7){days and (1 shl it)!=0}){_,i,checked->
                    days=if(checked)days or (1 shl i) else days and (1 shl i).inv()
                }.setPositiveButton("Salvar"){_,_->store.saveAlarm(LocalAlarm(slot,label,h,m,days,existing?.enabled ?: true));alarmsDialog()}.show()
            },existing?.hour ?: 7,existing?.minute ?: 0,true).show()
        }.setNegativeButton("Cancelar",null).show()
    }
    private fun notificationDialog(){
        val enabled=prefs.getBoolean("notification_opt_in",false)
        val screen=prefs.getBoolean("notification_screen_filter",true)
        AlertDialog.Builder(this).setTitle("Notificações • filtro local")
            .setItems(arrayOf(if(enabled)"Desativar filtro" else "Ativar filtro (opt-in)","Permissão de acesso no Android","Aplicativos permitidos",if(screen)"Aceitar com tela ligada" else "Ignorar com tela ligada","Eventos elegíveis: ${prefs.getLong("notification_eligible_count",0)}")){_,i->
                when(i){
                    0->confirm("Privacidade","O filtro não guarda texto; pode encaminhar após confirmação física do teste. ${if(enabled)"Desativar?" else "Ativar?"}"){prefs.edit().putBoolean("notification_opt_in",!enabled).apply()}
                    1->startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    2->{val apps=listOf("WhatsApp" to "com.whatsapp","Instagram" to "com.instagram.android","SMS Google" to "com.google.android.apps.messaging","Telefone Google" to "com.google.android.dialer","WhatsApp Business" to "com.whatsapp.w4b")
                        val allowed=store.allowedApps()
                        AlertDialog.Builder(this).setMultiChoiceItems(apps.map{it.first}.toTypedArray(),BooleanArray(apps.size){apps[it].second in allowed}){_,index,on->store.allowApp(apps[index].second,on)}.setPositiveButton("OK",null).show()}
                    3->prefs.edit().putBoolean("notification_screen_filter",!screen).apply()
                }
            }.show()
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==120 || code==124){val action=permissionAction;permissionAction=null
            if(results.isNotEmpty() && results.all{it==PackageManager.PERMISSION_GRANTED})action?.invoke() else log("Permissão não concedida.")
        }
    }
    override fun onStart(){super.onStart();BleSessionOwner.visible(true)}
    override fun onStop(){BleSessionOwner.visible(false);super.onStop()}
    override fun onDestroy() {
        scope.cancel();permissionAction=null
        store.close();BleSessionOwner.detach();super.onDestroy()
    }
    private fun showHistory() {
        val history = DiagnosticHistory(this)
        val sessions = history.all()
        if (sessions.isEmpty()) {
            AlertDialog.Builder(this).setMessage("Nenhuma sessão salva.").setPositiveButton("OK", null).show()
            return
        }
        val format = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        val labels = sessions.map { "${format.format(Date(it.time))} | app ${it.version.take(32)}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Sessões salvas (${sessions.size}/${history.retention()})")
            .setItems(labels) { _, index -> showSession(sessions[index]) }
            .setNeutralButton("Limpar histórico") { _, _ ->
                AlertDialog.Builder(this).setMessage("Excluir todas as sessões salvas neste aparelho?")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Excluir") { _, _ -> history.clear() }.show()
            }.setNegativeButton("Fechar", null).show()
    }

    private fun showSession(session: DiagnosticSession) {
        AlertDialog.Builder(this).setTitle("Sessão salva")
            .setMessage(session.report)
            .setPositiveButton("Compartilhar TXT") { _, _ -> shareSession("text/plain", session.report) }
            .setNeutralButton("Mais ações") { _, _ ->
                AlertDialog.Builder(this).setTitle("Ações da sessão")
                    .setItems(arrayOf("Compartilhar JSON", "Comparar com sessão atual", "Excluir esta sessão")) { _, option ->
                        when (option) {
                            0 -> shareSession("application/json", session.json())
                            1 -> compareWithCurrent(session)
                            2 -> AlertDialog.Builder(this)
                                .setMessage("Excluir apenas esta sessão salva?")
                                .setNegativeButton("Cancelar", null)
                                .setPositiveButton("Excluir") { _, _ ->
                                    DiagnosticHistory(this).delete(session)
                                }.show()
                        }
                    }.show()
            }
            .setNegativeButton("Fechar", null).show()
    }

    private fun compareWithCurrent(session: DiagnosticSession) {
        val previous = GattReportComparison.services(session.report)
        val currentText = report.joinToString("\n")
        val current = GattReportComparison.services(currentText)
        val message = if (previous.isEmpty() || current.isEmpty()) {
            "Não há serviços observados nas duas sessões. Uma descoberta GATT incompleta não comprova ausência de serviços."
        } else {
            val (added, removed) = GattReportComparison.compare(session.report, currentText)
            "Serviços encontrados apenas na sessão atual:\n${added.sorted().joinToString("\n").ifEmpty { "Nenhum" }}\n\n" +
                "Serviços encontrados apenas na sessão salva:\n${removed.sorted().joinToString("\n").ifEmpty { "Nenhum" }}\n\n" +
                "Diferenças podem resultar de uma descoberta incompleta."
        }
        AlertDialog.Builder(this).setTitle("Comparação de serviços observados")
            .setMessage(message).setPositiveButton("OK", null).show()
    }

    private fun shareSession(type: String, text: String) {
        try {
            val suffix = when(type) {"application/json"->"json";"text/csv"->"csv";else->"txt"}
            val file = File(cacheDir, "diagnostico-xs1.$suffix")
            file.writeText(text, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.provider", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                this.type = type
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Compartilhar diagnóstico"))
        } catch (_: Exception) {
            AlertDialog.Builder(this).setMessage("Não foi possível preparar o arquivo para compartilhamento.")
                .setPositiveButton("OK", null).show()
        }
    }

    @Deprecated("Compatibilidade com o seletor de documentos")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 123 && resultCode == RESULT_OK) {
            try {
                val uri = data?.data ?: error("Imagem não selecionada")
                val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
                require(options.outWidth > 0 && options.outHeight > 0)
                val max = maxOf(options.outWidth, options.outHeight)
                options.inSampleSize = maxOf(1, ((max.toLong() + 1023) / 1024).toInt())
                options.inJustDecodeBounds = false
                val bitmap = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
                    ?: error("Imagem inválida")
                faceImage=bitmap
                wallpaperPreview?.setImageBitmap(bitmap)
                wallpaperLabel?.text = "Imagem selecionada • recorte central local, dados simulados"
            } catch (_: Exception) { wallpaperLabel?.text = "Não foi possível abrir a imagem." }
            return
        }
        if (requestCode == 122 && resultCode == RESULT_OK) {
            try {
                val uri = data?.data ?: error("Arquivo não selecionado")
                val bytes = contentResolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (true) {
                        val count = input.read(chunk)
                        if (count < 0) break
                        require(output.size() + count <= 8_000_000)
                        output.write(chunk, 0, count)
                    }
                    output.toByteArray()
                } ?: error("Arquivo indisponível")
                val summary = HciCaptureAnalyzer.analyze(bytes).display()
                lastCapture=summary
                AlertDialog.Builder(this).setTitle("Análise HCI local")
                    .setMessage(summary).setPositiveButton("Fechar", null)
                    .setNeutralButton("Compartilhar resumo") { _, _ ->
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, summary)
                        }, "Compartilhar resumo HCI"))
                    }.show()
            } catch (_: Exception) {
                log("Captura HCI inválida, incompleta, excessiva ou não suportada.")
            }
            return
        }
        if (requestCode != 121 || resultCode != RESULT_OK) return
        try {
            val uri = data?.data ?: error("Arquivo não selecionado")
            val bytes = contentResolver.openInputStream(uri)?.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val count = input.read(chunk)
                    if (count == -1) break
                    require(buffer.size() + count <= 250_000) { "Arquivo muito grande" }
                    buffer.write(chunk, 0, count)
                }
                buffer.toByteArray()
            } ?: error("Arquivo indisponível")
            val json = JSONObject(bytes.toString(Charsets.UTF_8))
            require(json.optInt("schema", -1) == 1 && json.opt("report") is String) { "Formato não reconhecido" }
            val reportText = json.getString("report")
            require(reportText.isNotBlank() && reportText.length <= 200_000) { "Relatório vazio ou muito grande" }
            val timestamp = json.optLong("timestamp_ms", 0)
            val version = json.optString("app_version", "desconhecida")
            require(DiagnosticHistory(this).importSession(timestamp, version, reportText)) {
                "Sessão duplicada, antiga demais para retenção ou metadados inválidos"
            }
            log("Diagnóstico importado com data original e sanitizado. Revise antes de compartilhar.")
        } catch (_: Exception) {
            log("Não foi possível importar: arquivo inválido, grande ou indisponível.")
        }
    }

}
