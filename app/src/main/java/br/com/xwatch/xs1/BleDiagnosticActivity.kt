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
    private val background = Color.rgb(16,24,32)
    private val surface = Color.rgb(27,39,49)
    private val ink = Color.rgb(248,250,252)
    private val accent = Color.rgb(16,185,129)
    private val muted = Color.rgb(160,178,188)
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
    private var filterDirection = "Todos"
    private var filterChannel = "Todos"
    private var filterOpcode = ""
    private var lastCapture = ""
    private val pages = mutableListOf<LinearLayout>()
    private lateinit var scroll: ScrollView
    private lateinit var nav: LinearLayout
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    private fun box(color:Int=surface,radius:Int=16) = GradientDrawable().apply {
        setColor(color); cornerRadius=dp(radius).toFloat(); setStroke(dp(1),Color.rgb(43,60,72))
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
            setTextColor(if(primary) this@BleDiagnosticActivity.background else ink);background=box(if(primary)accent else surface,12)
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
        window.statusBarColor=background;window.navigationBarColor=background
        buildUi()
        showPage(savedInstanceState?.getInt("page")?.coerceIn(0,4) ?: 0)
        scope.launch { session.state.collect { render(it) } }
    }
    override fun onSaveInstanceState(outState:Bundle) { outState.putInt("page",currentPage);super.onSaveInstanceState(outState) }
    private fun buildUi() {
        val shell=column().apply{setBackgroundColor(this@BleDiagnosticActivity.background)}
        val top=TextView(this).apply { text="XWatch XS-1";textSize=23f;setTextColor(ink);setTypeface(null,Typeface.BOLD);setPadding(dp(20),dp(14),dp(20),dp(10)) }
        shell.addView(top)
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
        for(i in 0 until nav.childCount)(nav.getChildAt(i) as Button).setTextColor(if(i==index)accent else muted)
        if(index==1)renderHistory()
    }
    private fun buildHome(parent:LinearLayout) {
        heading(parent,"Meu relógio")
        status=card(parent,"Conexão","Desconectado")
        battery=card(parent,"Bateria","—").apply{textSize=34f;typeface=Typeface.MONOSPACE;setTextColor(accent)}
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
        historyView=card(parent,"Consultas salvas","Nenhuma consulta salva.")
        button(parent,"Apagar histórico") { state.address?.let { address ->
            confirm("Apagar histórico?","Os dados locais deste dispositivo serão excluídos."){store.clearHistory(address);renderHistory()}
        }}
        syncStatus=card(parent,"Histórico v3","Aguardando validação.")
        button(parent,"Consultar tamanho do histórico",false,{it.ready && it.bulk}) {
            val epoch=state.epoch
            confirm("Histórico v3","Consultar tamanho sem alterar offsets?"){session.probe(epoch)}
        }
        card(parent,"Sono e SpO₂","Histórico do relógio ainda não homologado.")
    }
    private fun renderHistory() {
        if(!::session.isInitialized)return
        val rows=try{state.address?.let{store.snapshots(it)}.orEmpty()}catch(_:Exception){emptyList()}
        historyView?.text=if(rows.isEmpty())"Nenhuma consulta instantânea salva." else rows.joinToString("\n") {
            "${SimpleDateFormat("dd/MM HH:mm",Locale.getDefault()).format(Date(it.capturedAt))} • ${it.steps} passos • ${it.meters} m • ${it.heartRate?.let{hr->"$hr bpm"} ?: "FC —"}"
        }
    }
    private fun buildFaces(parent:LinearLayout) {
        heading(parent,"Watchface Studio")
        wallpaperPreview=WatchfacePreview(this).apply{
            scaleType=ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(surface);contentDescription="Mostrador local com valores simulados"
            parent.addView(this,LinearLayout.LayoutParams(dp(220),dp(220)).apply{gravity=android.view.Gravity.CENTER_HORIZONTAL;bottomMargin=dp(12)})
        }
        wallpaperLabel=card(parent,"Prévia local","Horário e métricas simulados. Resolução física não confirmada.")
        button(parent,"Escolher imagem",true){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="image/*";addCategory(Intent.CATEGORY_OPENABLE)},123)}
        button(parent,"Proporção"){AlertDialog.Builder(this).setItems(arrayOf("1:1","4:5","3:4")){_,i->
            wallpaperPreview?.layoutParams=LinearLayout.LayoutParams(dp(220),dp(listOf(220,275,293)[i])).apply{gravity=android.view.Gravity.CENTER_HORIZONTAL}
        }.show()}
        button(parent,"Cor do relógio"){AlertDialog.Builder(this).setItems(arrayOf("Branco","Verde","Dourado","Preto")){_,i->
            wallpaperPreview?.ink=listOf(ink,accent,Color.rgb(255,211,110),Color.BLACK)[i]
        }.show()}
        button(parent,"Alternar métricas"){wallpaperPreview?.let{it.showMetrics=!it.showMetrics}}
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
        card(parent,"Notificações do celular","Transporte de texto não confirmado pelo protocolo.")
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
        try{ContextCompat.startForegroundService(this,Intent(this,XWatchConnectionService::class.java))}
        catch(_:Exception){log("Não foi possível iniciar o serviço de conexão.")}
    }
    private fun buildAdvanced(parent:LinearLayout) {
        heading(parent,"Avançado")
        technical=card(parent,"Sessão GATT","—")
        signal=card(parent,"Sinal","—")
        button(parent,"Medir sinal",false,{it.ready}){session.signal(state.epoch)}
        button(parent,"Ler dados básicos",false,{it.standardRead}){session.read(state.epoch,false)}
        button(parent,"Leitura proprietária",false,{it.vendorRead}){val e=state.epoch;confirm("Leitura exploratória","Ler até 8 características READ sem emitir comandos de escrita?"){session.read(e,true)}}
        button(parent,"Consultas IDO",false,{it.ready && it.ido}){
            val e=state.epoch;val queries=IdoQueries.Query.entries
            AlertDialog.Builder(this).setItems(queries.map{it.label}.toTypedArray()){_,i->confirm("Consulta IDO","Enviar consulta experimental?"){session.query(e,queries[i])}}.show()
        }
        button(parent,"Ler QR Code"){GmsBarcodeScanning.getClient(this).startScan().addOnSuccessListener{
            AlertDialog.Builder(this).setTitle("QR Code").setMessage(it.rawValue?.take(4000) ?: "Sem conteúdo").setPositiveButton("Fechar",null).show()
        }.addOnFailureListener{log("Leitura QR indisponível.")}}
        button(parent,"Analisar captura HCI btsnoop"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="*/*";addCategory(Intent.CATEGORY_OPENABLE)},122)}
        button(parent,"Exportar diagnóstico JSON"){shareSession("application/json",HardwareInvestigationReport.json(report.joinToString("\n"),BuildConfig.VERSION_NAME,System.currentTimeMillis()))}
        button(parent,"Exportar relatório TXT"){shareSession("text/plain",BleReportSanitizer.sanitize(report.joinToString("\n")) + "\n" + lastCapture)}
        button(parent,"Salvar sessão"){DiagnosticHistory(this).save(report.joinToString("\n"));log("Sessão salva localmente.")}
        button(parent,"Histórico de diagnóstico"){showHistory()}
        button(parent,"Importar diagnóstico JSON"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="application/json";addCategory(Intent.CATEGORY_OPENABLE)},121)}
        button(parent,"Retenção do histórico"){
            val history=DiagnosticHistory(this);val limits=intArrayOf(5,20,50)
            AlertDialog.Builder(this).setItems(limits.map{"$it sessões"}.toTypedArray()){_,i->confirm("Alterar retenção","Sessões mais antigas podem ser excluídas."){history.setRetention(limits[i])}}.show()
        }
        output=card(parent,"Eventos técnicos","—").apply{textSize=12f;setTextIsSelectable(true)}
        button(parent,"Voltar ao dispositivo"){showPage(3)}
    }
    private fun render(s:BleSession.Snapshot) {
        status.text=s.status;status.setTextColor(if(s.ready)accent else ink)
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
        output.text=s.report.takeLast(80).joinToString("\n")
        if(currentPage==1)renderHistory()
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==120 || code==124){val action=permissionAction;permissionAction=null
            if(results.isNotEmpty() && results.all{it==PackageManager.PERMISSION_GRANTED})action?.invoke() else log("Permissão não concedida.")
        }
    }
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
            val suffix = if (type == "application/json") "json" else "txt"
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
