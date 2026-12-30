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
    private lateinit var technical: TextView
    private lateinit var syncStatus: TextView
    private lateinit var controlStatus: TextView
    private lateinit var settingStatus: TextView
    private lateinit var signal: TextView
    private lateinit var output: TextView
    private val gated = mutableListOf<Pair<Button,(BleSession.Snapshot)->Boolean>>()
    private lateinit var homeScreen: HomeScreen
    private lateinit var healthScreen: HealthScreen
    private lateinit var faceScreen: FaceScreen
    private lateinit var deviceScreen: DeviceScreen
    private val wallpaperPreview get() = if(::faceScreen.isInitialized) faceScreen.preview else null
    private val wallpaperLabel get() = if(::faceScreen.isInitialized) faceScreen.message else null
    private var currentPage = 0
    private var faceImage: android.graphics.Bitmap? = null
    private var faceId: String? = null
    private var faceName = "Meu mostrador"
    private var faceFavorite = false
    private var period = 7
    private var lastHistoryKey = ""
    private var lastSettingsKey = ""
    private var requestedSettings:Map<IdoSettingsProtocol.Kind,CompanionStore.RequestedSetting> = emptyMap()
    private var localAlarms:List<LocalAlarm> = emptyList()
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
    private lateinit var nav: ProductNav
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    private fun box(color:Int=surface,radius:Int=16) = GradientDrawable().apply {
        setColor(color); cornerRadius=dp(radius).toFloat(); setStroke(dp(1),getColor(R.color.brand_border))
    }
    private fun column() = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun page() = column().apply { setPadding(dp(14),dp(12),dp(14),dp(16)) }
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
        prefs.edit().remove("notification_opt_in").remove("notification_verified").remove("notification_verified_address").apply()
        session=BleSessionOwner.attach(this)
        val light = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK != android.content.res.Configuration.UI_MODE_NIGHT_YES
        androidx.core.view.WindowInsetsControllerCompat(window,window.decorView).apply {
            isAppearanceLightStatusBars=light;isAppearanceLightNavigationBars=light
        }
        buildUi()
        showPage(savedInstanceState?.getInt("page")?.coerceIn(0,4) ?: 0)
        scope.launch { session.state.collect { render(it) } }
    }
    @Deprecated("Legacy Activity back handling")
    override fun onBackPressed() {
        if(currentPage==4)showPage(3) else super.onBackPressed()
    }
    override fun onSaveInstanceState(outState:Bundle) { outState.putInt("page",currentPage);super.onSaveInstanceState(outState) }
    private fun buildUi() {
        val shell=column().apply{setBackgroundColor(this@BleDiagnosticActivity.background)}
        scroll=ScrollView(this).apply{isFillViewport=true;isVerticalScrollBarEnabled=false}
        shell.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        nav=ProductNav(this,::showPage)
        shell.addView(nav)
        repeat(5){pages.add(page())}
        homeScreen=HomeScreen(this,{session.startSync(state.epoch)},::connectOrDisconnect)
        healthScreen=HealthScreen(this,{days->period=days;renderHistory()},{session.syncHealth(state.epoch,HealthV3Pipeline.supported)}){
            AlertDialog.Builder(this).setTitle("Exportar histórico").setItems(arrayOf("CSV","JSON")){_,i->exportHealth(i==1)}.show()
        }
        faceScreen=FaceScreen(this,::faceAction)
        deviceScreen=DeviceScreen(this,::deviceAction,::deviceToggle,::alarmActions,::toggleAlarm)
        listOf(homeScreen,healthScreen,faceScreen,deviceScreen).forEachIndexed{i,view->add(pages[i],view,0)}
        buildAdvanced(pages[4])
        setContentView(shell.apply{applySystemBarInsets()})
    }
    private fun showPage(index:Int) {
        currentPage=index;scroll.removeAllViews();scroll.addView(pages[index]);scroll.scrollTo(0,0)
        pages[index].alpha=.85f;pages[index].animate().alpha(1f).setDuration(160).start()
        nav.showSelected(index)
        if(index==1){healthScreen.selectPeriod(period);renderHistory()}
        if(index==2)refreshFaces()
        if(index==3){refreshAlarms();lastSettingsKey=""}
        if(index==4)renderValidation()
        render(state)
    }
    private fun connectOrDisconnect(){
        val s=state
        when {
            s.scanning->session.stopScan()
            s.connected->session.disconnectCurrent()
            s.reconnect->requireBle{session.reconnect()}
            else->requireBle{session.startScan()}
        }
    }
    private fun query(q:IdoQueries.Query) { session.query(state.epoch,q) }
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
        if(!::healthScreen.isInitialized)return
        val (rows,synced)=historyRows()
        healthScreen.renderHistory(rows,synced,sportRows())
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
    private var previousFacePayloads: Map<IdoQueries.Query, ByteArray>? = null

    private fun compareFacePayloads() {
        val current = session.watchfacePayloads()
        if (current.isEmpty()) {
            faceScreen.message.text = "Consulte 02 02 ou 02 07 antes de comparar. Nenhuma resposta disponível."
            return
        }
        val previous = previousFacePayloads
        previousFacePayloads = current.mapValues { (_, value) -> value.copyOf() }
        if (previous == null) {
            faceScreen.message.text = "Primeira amostra guardada apenas em memória. Reconecte e repita as consultas antes de comparar."
            return
        }
        val report = buildString {
            append("Comparação local de amostras IDO; a origem em sessões distintas depende do procedimento do testador.\\n")
            for (query in listOf(IdoQueries.Query.FEATURES, IdoQueries.Query.EXTENDED_FEATURES)) {
                append(if (query == IdoQueries.Query.FEATURES) "02 02: " else "02 07: ")
                val before = previous[query]
                val after = current[query]
                append(if (before == null || after == null) "amostra ausente em uma das coletas"
                    else IdoEvidenceComparison.compare(query, before, after)?.summary() ?: "amostras incompatíveis")
                append('\\n')
            }
            append("Sem interpretação de bits ou autorização de transferência IWF.")
        }
        faceScreen.message.text = "Comparação concluída. Confira o relatório compartilhado."
        shareSession("text/plain", report)
    }

    private fun faceAction(action:FaceScreen.Action){
        when(action){
            FaceScreen.Action.CHECK_COMPATIBILITY->{
                if(!state.connected){faceScreen.message.text="Conecte o XS-1 para consultar as capacidades."}
                else {
                    faceScreen.message.text="Tentativa de consulta 02 02. Confira no diagnóstico IWF se foi iniciada, está em andamento ou recebeu resposta. O protocolo de transferência permanece não homologado."
                    query(IdoQueries.Query.FEATURES)
                }
            }
            FaceScreen.Action.CHECK_EXTENDED->{
                if(!state.connected){faceScreen.message.text="Conecte o XS-1 para consultar as capacidades estendidas."}
                else {
                    faceScreen.message.text="Tentativa de consulta 02 07. Confira no diagnóstico IWF se foi iniciada, está em andamento ou recebeu resposta. Nenhum bit foi homologado como suporte IWF."
                    query(IdoQueries.Query.EXTENDED_FEATURES)
                }
            }
            FaceScreen.Action.EXPORT_DIAGNOSTIC->shareSession("text/plain",session.watchfaceDiagnostic())
            FaceScreen.Action.COMPARE_DIAGNOSTIC->compareFacePayloads()
            FaceScreen.Action.IMPORT_IWF->startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="*/*";addCategory(Intent.CATEGORY_OPENABLE)},124)
            FaceScreen.Action.IMAGE->startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="image/*";addCategory(Intent.CATEGORY_OPENABLE)},123)
            FaceScreen.Action.SAVE->saveFaceDialog(false)
            FaceScreen.Action.DUPLICATE->saveFaceDialog(true)
            FaceScreen.Action.LIBRARY->browseFaces()
            FaceScreen.Action.EXPORT->exportFace()
            FaceScreen.Action.EXPORT_IWF->exportLocalIwf()
            FaceScreen.Action.NEW->{
                faceId=null;faceName="Meu mostrador";faceFavorite=false;faceImage=null
                wallpaperPreview?.setImageDrawable(null);wallpaperPreview?.design=FaceDesign()
                wallpaperLabel?.text="Prévia local · valores simulados";resizeFace()
            }
        }
    }
    private fun refreshFaces(){
        if(!::faceScreen.isInitialized)return
        val faces=runCatching{store.faces()}.getOrDefault(emptyList())
        faceScreen.renderLibrary(faces,{face->
            if(!face.image)null else android.graphics.BitmapFactory.decodeFile(faceFile(face.id).absolutePath,
                android.graphics.BitmapFactory.Options().apply{inSampleSize=4})
        },::openFace,{color->
            faceId=null;faceFavorite=false;faceName="Meu mostrador"
            faceImage=android.graphics.Bitmap.createBitmap(2,2,android.graphics.Bitmap.Config.ARGB_8888).apply{eraseColor(color)}
            wallpaperPreview?.setImageBitmap(faceImage);wallpaperLabel?.text="Prévia local · valores simulados"
        })
    }
    private fun openFace(face:LocalFace){
        faceId=face.id;faceName=face.name;faceFavorite=face.favorite
        faceImage=if(face.image)android.graphics.BitmapFactory.decodeFile(faceFile(face.id).absolutePath)else null
        wallpaperPreview?.setImageBitmap(faceImage);wallpaperPreview?.design=face.design;resizeFace()
        wallpaperLabel?.text=face.name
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
    private fun chooseHeartInterval(){
        val epoch=state.epoch
        val intervals=IdoSettingsProtocol.intervals
        AlertDialog.Builder(this).setTitle("Intervalo da frequência cardíaca")
            .setItems(intervals.map{if(it==255)"Inteligente" else if(it>=60)"${it/60} min" else "$it s"}.toTypedArray()){_,i->
                session.setting(epoch,IdoSettingsProtocol.Request(IdoSettingsProtocol.Kind.HEART_RATE,true,intervals[i]))
            }.show()
    }
    private fun deviceAction(action:DeviceScreen.Action){
        val e=state.epoch
        when(action){
            DeviceScreen.Action.TIME->session.entry(e,IdoEntryProtocol.Command.SET_TIME)
            DeviceScreen.Action.HR_INTERVAL->chooseHeartInterval()
            DeviceScreen.Action.FIND->session.control(e,IdoControlProtocol.findWatch(true))
            DeviceScreen.Action.STOP_FIND->session.control(e,IdoControlProtocol.findWatch(false))
            DeviceScreen.Action.NEW_ALARM->editAlarm(null)
            DeviceScreen.Action.ALARMS->alarmsDialog()
            DeviceScreen.Action.REMEMBER->confirm("Lembrar relógio","Confirme que este relógio já está vinculado."){session.remember(e)}
            DeviceScreen.Action.BIND->entry(IdoEntryProtocol.Command.BIND)
            DeviceScreen.Action.CONFIRM->confirm("Confirmar vínculo","O relógio saiu da tela do QR Code?"){session.confirmScreen(e)}
            DeviceScreen.Action.UNBIND->entry(IdoEntryProtocol.Command.UNBIND)
            DeviceScreen.Action.DISCONNECT->session.disconnectCurrent()
            DeviceScreen.Action.RESTART->confirm("Reiniciar relógio?","A conexão será interrompida temporariamente."){session.control(e,IdoControlProtocol.restart())}
            DeviceScreen.Action.UPDATE->startActivity(Intent(this,MainActivity::class.java).putExtra("fromCompanion",true))
            DeviceScreen.Action.ADVANCED->showPage(4)
        }
    }
    private fun deviceToggle(toggle:DeviceScreen.Toggle,enabled:Boolean){
        val e=state.epoch
        when(toggle){
            DeviceScreen.Toggle.WAKE->session.setting(e,IdoSettingsProtocol.Request(IdoSettingsProtocol.Kind.WAKE,enabled))
            DeviceScreen.Toggle.HR->{
                val interval=requestedSettings[IdoSettingsProtocol.Kind.HEART_RATE]?.interval?.takeIf{it in IdoSettingsProtocol.intervals}?:300
                session.setting(e,IdoSettingsProtocol.Request(IdoSettingsProtocol.Kind.HEART_RATE,enabled,interval))
            }
            DeviceScreen.Toggle.BACKGROUND->{toggleBackground();render(state)}
            DeviceScreen.Toggle.RECONNECT->{session.autoReconnect(enabled);render(state)}
            DeviceScreen.Toggle.AUTO_SYNC->{session.autoSync(enabled);render(state)}
        }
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
        }else shareSession("text/plain","# Prisma\n\n## Eventos\n"+BleReportSanitizer.sanitize(report.joinToString("\n"))+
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
        syncStatus=card(parent,"Histórico v3","—")
        settingStatus=card(parent,"Configurações","—")
        controlStatus=card(parent,"Controles","—")
        button(parent,"Consultar tamanho do histórico",false,{it.ready&&it.bulk}){session.probe(state.epoch)}
        button(parent,"Ressincronizar do zero",false,{it.ready&&it.bulk}) {
            val e=state.epoch
            confirm("Reiniciar offsets","Os registros existentes serão mantidos. O próximo sync começa do zero."){session.resetHealthOffsets(e)}
        }
        button(parent,"Apagar histórico local") { state.address?.let{address->
            confirm("Apagar histórico?","Os dados locais deste relógio serão excluídos."){store.clearHistory(address);renderHistory()}
        }}
        button(parent,"Diagnóstico HEX local de saúde"){val on=prefs.getBoolean("raw_health_diagnostic",false);confirm("Diagnóstico local","Pode conter registros pessoais. ${if(on)"Desativar?" else "Ativar no logcat, sem exportar automaticamente?"}"){prefs.edit().putBoolean("raw_health_diagnostic",!on).apply()}}
        button(parent,"Atualizar bateria",false,{it.ready&&it.ido}){query(IdoQueries.Query.BATTERY)}
        button(parent,"Atualizar atividade",false,{it.ready&&it.ido}){query(IdoQueries.Query.LIVE_DATA)}
        button(parent,"Alerta de perda de conexão"){session.alert(!state.alert)}
        card(parent,"Notificações de outros aplicativos","Desativadas na edição APK direta por privacidade e proteção antifraude. O serviço BLE continua disponível.")
        button(parent,"Teste BLE com texto sintético",false,{it.ready&&it.ido}) {
            val e=state.epoch;confirm("Teste ID115","Enviar somente texto sintético?"){session.notification(e,1,"XWatch","Teste BLE",true)}
        }
        card(parent,"Limites do histórico","FC, SpO₂, estresse e resumo de esporte possuem parsers. Sono, natação e atividade detalhada não possuem layout confirmado; offsets de transporte permanecem em zero.")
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
        homeScreen.render(s){address->requireBle{session.inspect(address)}}
        healthScreen.renderState(s)
        technical.text=s.technical;syncStatus.text=s.sync;signal.text=s.signal;settingStatus.text=s.settings;controlStatus.text=s.control
        gated.forEach{(b,p)->b.isEnabled=p(s);b.alpha=if(b.isEnabled)1f else .45f}
        if(currentPage==3){
            val settingsKey="${s.address}:${s.settings}:${s.epoch}"
            if(lastSettingsKey!=settingsKey){
                lastSettingsKey=settingsKey
                requestedSettings=s.address?.let{address->runCatching{store.requestedSettings(address)}.getOrDefault(emptyMap())}.orEmpty()
            }
            deviceScreen.render(s,prefs,requestedSettings,localAlarms)
        }
        if(currentPage==4){renderLogs();if(validationAddress!=s.address)renderValidation()}
        val historyKey="${s.address}:${s.updatedAt}:${s.sync}"
        if(currentPage==1 && historyKey!=lastHistoryKey){lastHistoryKey=historyKey;renderHistory()}
    }
    private fun renderLogs() {
        if(::output.isInitialized)output.text=report.filter{DiagnosticFilter.matches(it,filterDirection,filterChannel,filterOpcode)}.takeLast(80).joinToString("\n")
    }
    private fun resizeFace(){
        if(::faceScreen.isInitialized)faceScreen.refresh()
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
                wallpaperLabel?.text="Salvo: $name"
                refreshFaces()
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
                    0->openFace(face)
                    1->{store.saveFace(face.copy(favorite=!face.favorite));refreshFaces();browseFaces()}
                    2->confirm("Excluir mostrador","Excluir a cópia local?"){store.deleteFace(face.id);faceFile(face.id).delete();if(faceId==face.id)faceId=null;refreshFaces()}
                }
            }.show()
        }.show()
    }
    private fun exportLocalIwf() {
        val view = wallpaperPreview ?: return
        if (view.width <= 0 || view.height <= 0) {
            faceScreen.message.text = "Prévia indisponível para exportação."
            return
        }
        try {
            val bitmap = android.graphics.Bitmap.createBitmap(
                view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888
            )
            val png = java.io.ByteArrayOutputStream()
            try {
                view.draw(android.graphics.Canvas(bitmap))
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png))
            } finally {
                bitmap.recycle()
            }
            val data = IwfWatchfaceTransfer.createLocalContainer(
                faceName.ifBlank { "Meu mostrador" }.take(80), png.toByteArray()
            )
            val file = File(cacheDir, "prisma-mostrador-local.iwf")
            file.writeBytes(data)
            val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.provider", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newUri(contentResolver, "Diagnóstico XS-1", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Compartilhar IWF local"))
            faceScreen.message.text = "Contêiner IWF local exportado. Não homologado para instalação no XS-1."
        } catch (e: Exception) {
            faceScreen.message.text = "Falha ao exportar IWF local: ${e.message?.take(80) ?: "erro desconhecido"}"
        }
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
    private fun refreshAlarms(){
        localAlarms=runCatching{store.alarms()}.getOrDefault(emptyList())
        if(::deviceScreen.isInitialized)deviceScreen.render(state,prefs,requestedSettings,localAlarms)
    }
    private fun alarmsDialog(){
        val alarms=store.alarms()
        val labels=alarms.map{"%02d:%02d · %s".format(it.hour,it.minute,it.label)}+"Novo alarme"
        AlertDialog.Builder(this).setTitle("Alarmes").setItems(labels.toTypedArray()){_,i->
            if(i==alarms.size)editAlarm(null)else alarmActions(alarms[i])
        }.show()
    }
    private fun alarmActions(alarm:LocalAlarm){
        AlertDialog.Builder(this).setTitle(alarm.label).setItems(arrayOf("Editar","Enviar ao relógio","Excluir local")){_,choice->
            when(choice){
                0->editAlarm(alarm)
                1->sendAlarm(alarm)
                2->confirm("Excluir alarme","Somente a cópia no celular será excluída."){store.deleteAlarm(alarm.slot);refreshAlarms()}
            }
        }.show()
    }
    private fun sendAlarm(alarm:LocalAlarm){
        if(alarm.slot !in 0 until IdoControlProtocol.ALARM_SLOTS){
            Toast.makeText(this,"Este alarme excede os cinco slots suportados.",Toast.LENGTH_LONG).show();return
        }
        val s=state
        if(!s.ready||!s.ido){Toast.makeText(this,"Conecte o relógio para enviar.",Toast.LENGTH_SHORT).show();return}
        confirm("Enviar alarme?","Substitui o alarme ${alarm.slot+1} no relógio."){session.control(s.epoch,alarm.packet())}
    }
    private fun toggleAlarm(alarm:LocalAlarm,enabled:Boolean){
        val changed=alarm.copy(enabled=enabled)
        store.saveAlarm(changed);refreshAlarms()
        if(state.ready&&state.ido&&changed.slot in 0 until IdoControlProtocol.ALARM_SLOTS)session.control(state.epoch,changed.packet())
        else Toast.makeText(this,"Salvo no celular.",Toast.LENGTH_SHORT).show()
    }
    private fun editAlarm(existing:LocalAlarm?){
        val used=store.alarms().map{it.slot}.toSet()
        val slot=existing?.slot ?: (0 until IdoControlProtocol.ALARM_SLOTS).firstOrNull{it !in used}
        if(slot==null){Toast.makeText(this,"Cinco alarmes ocupados.",Toast.LENGTH_SHORT).show();return}
        val name=EditText(this).apply{setSingleLine(true);setText(existing?.label ?: "Alarme ${slot+1}")}
        AlertDialog.Builder(this).setTitle("Nome do alarme").setView(name).setPositiveButton("Continuar"){_,_->
            val label=name.text.toString().trim().take(60).ifBlank{"Alarme ${slot+1}"}
            android.app.TimePickerDialog(this,{_,h,m->
                var days=existing?.days ?: 0
                AlertDialog.Builder(this).setTitle("Repetição").setMultiChoiceItems(arrayOf("Seg","Ter","Qua","Qui","Sex","Sáb","Dom"),BooleanArray(7){days and (1 shl it)!=0}){_,i,checked->
                    days=if(checked)days or (1 shl i) else days and (1 shl i).inv()
                }.setPositiveButton("Salvar"){_,_->
                    val alarm=LocalAlarm(slot,label,h,m,days,existing?.enabled ?: true)
                    store.saveAlarm(alarm);refreshAlarms();if(state.ready&&state.ido&&slot in 0 until IdoControlProtocol.ALARM_SLOTS)sendAlarm(alarm)
                }.setNegativeButton("Cancelar",null).show()
            },existing?.hour ?: 7,existing?.minute ?: 0,true).show()
        }.setNegativeButton("Cancelar",null).show()
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==120 || code==124){val action=permissionAction;permissionAction=null
            if(results.isNotEmpty() && results.all{it==PackageManager.PERMISSION_GRANTED})action?.invoke() else {log("Permissão não concedida.");render(state)}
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
        var pendingFile: File? = null
        try {
            val suffix = when(type) {"application/json"->"json";"text/csv"->"csv";else->"txt"}
            val format = when(type) {"application/json"->"json";"text/csv"->"csv";else->"texto"}
            // Mantém arquivos recentes disponíveis para aplicativos que recebem o compartilhamento.
            val limite = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
            runCatching {
                cacheDir.listFiles()?.filter {
                    it.isFile && it.name.startsWith("diagnostico-xs1-") &&
                        it.lastModified() < limite
                }?.forEach { runCatching { it.delete() } }
            }
            val file = File.createTempFile("diagnostico-xs1-$format-", ".$suffix", cacheDir)
            pendingFile = file
            file.writeText(text, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.provider", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                this.type = type
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newUri(contentResolver, "Diagnóstico XS-1", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Compartilhar diagnóstico"))
            pendingFile = null
        } catch (_: Exception) {
            pendingFile?.let { runCatching { it.delete() } }
            AlertDialog.Builder(this).setMessage("Não foi possível preparar o arquivo para compartilhamento.")
                .setPositiveButton("OK", null).show()
        }
    }

    @Deprecated("Compatibilidade com o seletor de documentos")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if(requestCode==124 && resultCode==RESULT_OK){
            val uri=data?.data ?: return
            scope.launch {
                val inspected=withContext(Dispatchers.IO){runCatching{
                    val bytes=contentResolver.openInputStream(uri)?.use{IwfWatchfaceTransfer.bounded(it)} ?: error("Arquivo indisponível")
                    IwfWatchfaceTransfer.inspect(bytes)
                }}
                inspected.onSuccess{info->
                    faceScreen.showImported(info)
                    session.log("IWF analisado localmente: ${info.entries} recursos, ${info.size} bytes; nenhum envio BLE.")
                    AlertDialog.Builder(this@BleDiagnosticActivity).setTitle("Mostrador analisado")
                        .setMessage("Use CloudDialMake, nunca IWFmake. O modelo e a compatibilidade do XS-1 ainda precisam de confirmação. Se um mostrador causar falha, a referência sugere carregador + VeryFit > Photo Watch Face > Overwrite; recuperação não garantida.")
                        .setPositiveButton("Entendi",null).show()
                }.onFailure{faceScreen.message.text="Arquivo não suportado: ${it.message?.take(90) ?: "estrutura inválida"}"}
            }
            return
        }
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
                wallpaperLabel?.text = "Imagem selecionada · prévia local"
                resizeFace()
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


