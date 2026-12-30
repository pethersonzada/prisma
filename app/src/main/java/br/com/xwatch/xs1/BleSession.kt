package br.com.xwatch.xs1

import android.Manifest
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import androidx.core.content.ContextCompat
import android.media.AudioManager
import android.media.ToneGenerator
import java.util.UUID
import java.util.Date
import java.util.Locale
import java.text.SimpleDateFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Owns all GATT callbacks, timeouts and operation state. Only application context is retained. */
class BleSession(context: Context) {
    private val context = context.applicationContext
    data class Device(val address: String, val name: String, val rssi: Int, val ido: Boolean)
    data class Snapshot(
        val epoch: Long = 0, val connection: BleConnectionState.State = BleConnectionState.State.DISCONNECTED,
        val status: String = "Desconectado", val name: String = "XWatch XS-1", val battery: Int? = null,
        val updatedAt: Long = 0, val home: String = "", val health: String = "", val technical: String = "",
        val settings: String = "", val control: String = "", val sync: String = "", val signal: String = "",
        val devices: List<Device> = emptyList(), val scanning: Boolean = false, val reconnect: Boolean = false,
        val ido: Boolean = false, val bulk: Boolean = false, val standardRead: Boolean = false, val vendorRead: Boolean = false,
        val bind: Boolean = false, val unbind: Boolean = false, val time: Boolean = false, val confirm: Boolean = false,
        val wake: Boolean = false, val hr: Boolean = false, val alert: Boolean = false,
        val address: String? = null, val report: List<String> = emptyList(), val background: Boolean = false,
        val live: IdoQueries.LiveData? = null, val batteryDetails: IdoQueries.Battery? = null,
        val syncing: Boolean = false, val syncProgress: String = "", val lastSync: Long = 0,
        val remembered: Boolean = false
    ) {
        val ready get() = connection == BleConnectionState.State.READY && !syncing
        val connected get() = connection in setOf(BleConnectionState.State.READY,BleConnectionState.State.READING)
    }
    private val mutableState = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = mutableState.asStateFlow()
    private var epoch = 0L
    private var lastUpdate = 0L
    private var settingsMessage = "Configurações ainda não confirmadas."
    private var controlMessage = "Nenhum comando enviado."
    private var healthMessage = "Histórico v3 aguardando validação."
    private var signalMessage = "Sinal atual: ainda não medido"
    private val foundRssi = mutableMapOf<String, Int>()
    private var background = false
    private var closed = false
    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { CompanionStore(context) }
    private var storeOpened = false
    private var confirmedAddress: String? = null
    private var currentAddress: String? = null
    private val autoReconnect = AutoReconnect()
    private var active = false
    private var retryTask: Runnable? = null
    private val companionPrefs by lazy { context.getSharedPreferences("companion", Context.MODE_PRIVATE) }
    private fun <T> localData(block: CompanionStore.() -> T): T? = try {
        storeOpened = true
        store.block()
    } catch (_: Exception) {
        log("Banco local indisponível; dados desta operação não persistidos.")
        null
    }
    private fun cancelRetry() {
        retryTask?.let(handler::removeCallbacks)
        retryTask = null
    }
    private fun scheduleReconnect() {
        cancelRetry()
        val address = confirmedAddress ?: return
        if (!active || !companionPrefs.getBoolean("auto_reconnect",false) || scanning ||
            connectionState.state != BleConnectionState.State.DISCONNECTED || !bluetoothAvailable()) return
        val delay = autoReconnect.nextDelay() ?: return
        val task = Runnable {
            retryTask = null
            if (active && !scanning && bluetoothAvailable() &&
                connectionState.state == BleConnectionState.State.DISCONNECTED && confirmedAddress == address) {
                inspect(address, automatic = true)
            }
        }
        retryTask = task
        handler.postDelayed(task, delay)
        log("Reconexão programada em ${delay/1000}s.")
    }
    private var controlPacket: ByteArray? = null
    private var healthProbe: IdoHealthV3.Receiver? = null
    private var healthSequence: Int? = null
    private var healthChunks: List<ByteArray> = emptyList()
    private var healthWritten = 0
    private var healthTotal: Long? = null
    private var healthPipeline: HealthV3Pipeline? = null
    private var healthReply: ByteArray? = null
    private var healthInvalid=false
    private var autoLiveAfterTime = false
    private var syncPlan: CompanionSyncPlan? = null
    private var applicationReplyPending = false
    private val timedOutQueries = mutableSetOf<IdoQueries.Query>()
    private var syncProgress = ""
    private var lastSync = 0L
    private var notificationExchange:IdoNotifications.Exchange?=null
    private var lastNotificationAt=0L
    private var testAckAddress:String?=null
    private val timeouts = BleTimeouts({ task, delay -> handler.postDelayed(task, delay) }, { handler.removeCallbacks(it) })
    private val found = linkedMapOf<String, BluetoothDevice>()
    private val foundNames = mutableMapOf<String, String>()
    private val advertisedIdo = mutableSetOf<String>()
    private val advertisedCompanyIds = mutableMapOf<String, Set<Int>>()
    private val report = mutableListOf<String>()
    private val maxReportEntries = 500
    private val maxDevices = 100
    private var scanning = false
    private var receiverRegistered = false
    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    stopScan()
                    disconnectCurrent()
                    updateReconnectButton()
                    if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) == BluetoothAdapter.STATE_OFF) {
                        log("Bluetooth desligado. Ative novamente para reconectar ou buscar dispositivos.")
                    }
                }
                BluetoothAdapter.STATE_ON -> {
                    updateReconnectButton()
                    log("Bluetooth ligado. A reconexão continua manual.")
                }
                BluetoothAdapter.STATE_TURNING_ON -> updateReconnectButton()
            }
        }
    }
    private var scanGeneration = 0
    private val connectionState = BleConnectionState()
    private var gatt: BluetoothGatt? = null
    private val reconnectPolicy = ManualReconnectPolicy()
    private var readRequested = false
    private val readSequence = GattReadSequence<BluetoothGattCharacteristic>()
    private var readQueue = emptyList<BluetoothGattCharacteristic>()
    private var idoActive = false
    private var idoPhase = 0
    private var idoConnection: BluetoothGatt? = null
    private var idoSelectedQuery = IdoQueries.Query.DEVICE_INFO
    private val idoCccd = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val idoSubscribed = mutableSetOf<String>()
    private var idoPendingNotify: String? = null
    private var idoExchange: IdoQueryExchange? = null
    private var settingRequest: IdoSettingsProtocol.Request? = null
    private var settingExchange: IdoSettingsProtocol.Exchange? = null
    private var settingSequence = 0
    private val attemptedSettings = mutableSetOf<IdoSettingsProtocol.Kind>()
    private var connectedName: String? = null
    private var entryCommand: IdoEntryProtocol.Command? = null
    private var entryExchange: IdoEntryExchange? = null
    private var entrySession = IdoEntrySession()
    private fun idoOperationLabel() = if(notificationExchange!=null) "Notificação ID115" else if (healthProbe != null) "Consulta de tamanhos v3" else if (controlPacket != null) "Controle do dispositivo" else settingRequest?.kind?.label ?: entryCommand?.label ?: idoSelectedQuery.label
    private fun entryLog(message: String) {
        android.util.Log.i("XWatchIdoEntry", message)
        log(message)
    }
    private var standardBattery: Int? = null
    private var syncBatteryReadOk=false
    private var idoInfo: IdoDeviceInfo.Info? = null
    private var idoBattery: IdoQueries.Battery? = null
    private var idoLive: IdoQueries.LiveData? = null
    private var faceFeaturesHex: String? = null
    private var faceExtendedHex: String? = null
    private val faceQueriesRequested = mutableSetOf<IdoQueries.Query>()
    // Mantém a evidência do último timeout antes de limpar a sessão BLE.
    private var lastFaceTimeoutDiagnostic: String? = null
    private var idoChannels = false
    private var idoBulkChannel = false

    private fun homeSummary(): String = buildString {
            append(connectedName ?: "XWatch Prisma XS-1")
            append("\n" + (idoBattery?.let { "${it.summary()} (IDO, experimental)" } ?: standardBattery?.let { "$it% (GATT); tensão não consultada" } ?: "Bateria ainda não consultada"))
            append("\n" + (idoLive?.let { "${it.summary()} (instantâneo, experimental)" } ?: "Atividade ainda não consultada"))
        }
    private fun healthSummary(): String = idoLive?.let {
            "${it.steps} passos\n${it.meters} m percorridos\nÚltima FC: ${it.lastHeartRate?.let { hr -> "$hr bpm" } ?: "indisponível"}"
        } ?: "Passos: —\nDistância: —\nÚltima FC: —"
    /** Respostas informativas da conexão atual; nenhuma escrita BLE. */
    fun watchfacePayloads(): Map<IdoQueries.Query, ByteArray> = buildMap {
        fun decode(hex: String): ByteArray =
            hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()
        faceFeaturesHex?.let { put(IdoQueries.Query.FEATURES, decode(it)) }
        faceExtendedHex?.let { put(IdoQueries.Query.EXTENDED_FEATURES, decode(it)) }
    }

    fun watchfaceDiagnostic(): String = buildString {
        append("Prisma XS-1 | Diagnóstico de mostradores | sessão atual\n")
        append("Coletado em: ").append(java.time.Instant.ofEpochMilli(System.currentTimeMillis()).toString()).append("\n")
        append("Estado da conexão: ").append(connectionState.state.name).append("\n")
        append("Canais IDO nesta sessão: ").append(if (idoChannels) "identificados" else "não identificados").append("\n")
        append("Interpretação: estado da conexão e reconhecimento IDO são indicadores distintos.\n")
        append("Escopo: as consultas abaixo pertencem apenas à conexão atual; falhas preservadas aparecem separadamente.\n")
        append("Dispositivo: ").append(idoInfo?.let { "ID experimental 0x%04X; firmware %d".format(it.deviceId, it.firmwareCode) } ?: "sem identificação recebida").append("\n")
        append("Consulta 02 02: ").append(WatchfaceQueryStatus.Snapshot.observed(
            faceFeaturesHex != null,
            IdoQueries.Query.FEATURES in timedOutQueries,
            IdoQueries.Query.FEATURES in faceQueriesRequested,
            idoActive && idoSelectedQuery == IdoQueries.Query.FEATURES
        ).label()).append("\n")
        append("Consulta 02 07: ").append(WatchfaceQueryStatus.Snapshot.observed(
            faceExtendedHex != null,
            IdoQueries.Query.EXTENDED_FEATURES in timedOutQueries,
            IdoQueries.Query.EXTENDED_FEATURES in faceQueriesRequested,
            idoActive && idoSelectedQuery == IdoQueries.Query.EXTENDED_FEATURES
        ).label()).append("\n")
        append(WatchfaceCompatibility.Evidence(idoInfo, faceFeaturesHex, faceExtendedHex).summary())
        append("\nHEX 02 02 completo: ").append(faceFeaturesHex ?: "indisponível")
        append("\nHEX 02 07 completo: ").append(faceExtendedHex ?: "indisponível")
        lastFaceTimeoutDiagnostic?.let {
            append("\nRegistro histórico em memória, anterior ou distinto da conexão atual; não representa uma consulta ativa.\n")
            append("Último timeout de mostradores (sessão interrompida):\n")
            append(it).append("\n")
        }
        append("\nTransferência IWF bloqueada; protocolo não homologado.\n")
    }

    private fun technicalSummary(): String = buildString {
            append(if (idoChannels || connectionState.state == BleConnectionState.State.READY) "Relógio conectado" else "Identificação do relógio")
            if (idoChannels) append("\nCanais IDO identificados: normal" + if (idoBulkChannel) " e bulk" else "")
            else append("\nProtocolo IDO ainda não identificado nesta sessão")
            idoInfo?.let { append("\nID experimental: 0x%04X | código de firmware: %d".format(it.deviceId, it.firmwareCode)) }
            append("\nBateria GATT: " + (standardBattery?.let { "$it%" } ?: "não consultada"))
            append("\nBateria IDO (experimental): " + (idoBattery?.summary() ?: idoInfo?.let { "${it.batteryPercent}% (identificação)" } ?: "não consultada"))
            idoLive?.let { append("\nAtividade instantânea (experimental): ${it.summary()}") }
            append("\nVínculo IDO: " + when (entrySession.binding) {
                IdoEntrySession.Binding.UNCONFIRMED -> "não confirmado"
                IdoEntrySession.Binding.ACK_OBSERVED -> "ACK observado; verifique a tela do relógio"
                IdoEntrySession.Binding.SCREEN_CONFIRMED -> "ACK e saída do QR confirmada pelo usuário"
                IdoEntrySession.Binding.UNBIND_ACK -> "ACK de desvínculo; verifique no relógio"
                IdoEntrySession.Binding.UNCERTAIN -> "resposta não reconhecida"
            })
            append("\nHorário: " + if (entrySession.timeAck) "ACK observado; confira o relógio" else "não confirmado")
            val faceEvidence = WatchfaceCompatibility.Evidence(idoInfo, faceFeaturesHex, faceExtendedHex)
            append("\nMostradores IWF: " + faceEvidence.status.name)
            append("\nCapacidades BLE: " + when {
                faceFeaturesHex != null -> "resposta recebida"
                IdoQueries.Query.FEATURES in timedOutQueries -> "tempo esgotado; reconecte antes de repetir"
                IdoQueries.Query.FEATURES in faceQueriesRequested -> "solicitada, sem resposta registrada"
                else -> "não solicitada nesta sessão"
            })
            append("\nCapacidades estendidas: " + when {
                faceExtendedHex != null -> "resposta recebida"
                IdoQueries.Query.EXTENDED_FEATURES in timedOutQueries -> "tempo esgotado; reconecte antes de repetir"
                IdoQueries.Query.EXTENDED_FEATURES in faceQueriesRequested -> "solicitada, sem resposta registrada"
                else -> "não solicitada nesta sessão"
            })
            faceFeaturesHex?.let { append("\nHEX capacidades (02 02): " + it.take(160) + if (it.length > 160) " [truncado]" else "") }
            faceExtendedHex?.let { append("\nHEX estendidas (02 07): " + it.take(160) + if (it.length > 160) " [truncado]" else "") }
            append("\nTransferência IWF: bloqueada, protocolo não homologado")
            append("\nEvidências limitadas à sessão atual.")
        }
    private fun updateWatchSummary() = publish()

    private val idoTimeout = Runnable {
        val phase = if (idoPhase == 1) "habilitação das notificações" else "confirmação ATT e resposta"
        val message = "Tempo limite IDO ${idoOperationLabel()}: aguardando $phase."
        if (entryCommand != null || settingRequest != null) entryLog(message) else log(message)
        // The ATT callback must have completed before another GATT operation starts.
        if (applicationReplyPending && (syncPlan != null || healthPipeline != null)) {
            if (healthPipeline != null) {
                recoverHealth("Tempo limite da resposta")
                return@Runnable
            }
            if(entryCommand==null) timedOutQueries.add(idoSelectedQuery)
            finishIdo("Sem resposta de aplicação para ${idoOperationLabel()}.")
            return@Runnable
        }
        val wasSetting = settingRequest != null
        val wasHealth = healthProbe != null
        val wasControl = controlPacket != null || notificationExchange != null
        val failedStep=syncPlan?.current?.title
        abortTimedOutSession()
        if(failedStep!=null)syncProgress="Sincronização interrompida · $failedStep sem retorno do transporte"
        if(wasHealth) healthMessage = "Tempo limite; nenhum offset foi alterado."
        if(wasControl) controlMessage = "Tempo limite; efeito não confirmado."
        if (wasSetting) settingsMessage = message
        publish()
    }

    private fun abortTimedOutSession() {
        // A evidência da consulta deve sobreviver mesmo quando o GATT já foi liberado.
        val connection = gatt
        if (idoActive && entryCommand == null && settingRequest == null &&
            idoSelectedQuery in faceQueriesRequested &&
            (idoSelectedQuery == IdoQueries.Query.FEATURES ||
                idoSelectedQuery == IdoQueries.Query.EXTENDED_FEATURES)) {
            lastFaceTimeoutDiagnostic = buildString {
                append("Consulta interrompida por timeout: ").append(idoSelectedQuery.name).append("\n")
                append("Fase do transporte: ").append(if (idoPhase == 1) "habilitação de notificações" else "confirmação ATT ou resposta").append("\n")
                append("Estado BLE no momento do timeout: ").append(connectionState.state.name).append("\n")
                append("Canais IDO identificados: ").append(if (idoChannels) "sim" else "não").append("\n")
                append("Coletado em: ").append(java.time.Instant.ofEpochMilli(System.currentTimeMillis())).append("\n")
                append(WatchfaceCompatibility.Evidence(idoInfo, faceFeaturesHex, faceExtendedHex).summary())
                append("\nHEX 02 02 completo: ").append(faceFeaturesHex ?: "indisponível")
                append("\nHEX 02 07 completo: ").append(faceExtendedHex ?: "indisponível")
            }
            log("Mostradores: consulta ${idoSelectedQuery.name} interrompida por timeout; " +
                "evidências antes da desconexão: " +
                WatchfaceCompatibility.Evidence(idoInfo, faceFeaturesHex, faceExtendedHex).summary())
        }
        resetSession()
        gatt = null
        transition(BleConnectionState.Event.CLOSED)
        if (connection != null) {
            try { connection.disconnect() } catch (_: SecurityException) { }
            finally { closeGatt(connection) }
        }
        updateReconnectButton()
    }

    private fun finishIdo(message: String, receivedEntryReply: Boolean = false, successful: Boolean = false) {
        handler.removeCallbacks(idoTimeout)
        if (!idoActive) return
        idoActive = false
        applicationReplyPending = false
        idoPhase = 0
        idoConnection = null
        idoPendingNotify = null
        idoExchange = null
        entryExchange = null
        val wasHistory = healthPipeline != null
        val wasEntry = entryCommand != null || settingRequest != null || healthProbe != null || controlPacket != null || notificationExchange != null
        if (healthProbe != null) healthMessage = message
        if (controlPacket != null || notificationExchange!=null) controlMessage = message
        notificationExchange=null
        controlPacket = null
        healthProbe = null
        healthSequence = null
        healthChunks = emptyList()
        healthWritten = 0
        healthTotal = null
        healthPipeline = null
        healthReply = null
        healthInvalid=false
        settingRequest?.let { request ->
            settingsMessage = message
            currentAddress?.let { address -> localData { recordSetting(address, request, message) } }
        }
        settingRequest = null
        settingExchange = null
        if (!receivedEntryReply) entryCommand?.let(entrySession::transportFailed)
        entryCommand = null
        updateWatchSummary()
        if (wasEntry) entryLog(message) else log(message)
        transition(BleConnectionState.Event.FINISH_READ)
        refreshConnectionStatus()
        val plan=syncPlan
        if(wasHistory && plan==null) {
            syncProgress=if(successful)"Histórico atualizado" else if(message.startsWith("Histórico parcial"))message else "Histórico não concluído"
            if(successful) {
                lastSync=System.currentTimeMillis()
                currentAddress?.let { companionPrefs.edit().putLong("last_sync_$it",lastSync).apply() }
            }
            publish()
        }
        if(plan!=null) advanceSync(plan,successful,if(wasHistory && !successful) message.takeIf { it.startsWith("Histórico parcial") } else null)
    }

    private fun advanceSync(plan:CompanionSyncPlan,successful:Boolean,detail:String?=null) {
        if(syncPlan!==plan)return
        val step=plan.current ?: return
        plan.complete(step,successful,detail)
        if(plan.current==null) {
            syncPlan=null
            if(plan.successful) {
                lastSync=System.currentTimeMillis()
                currentAddress?.let { companionPrefs.edit().putLong("last_sync_$it",lastSync).apply() }
            }
            syncProgress=plan.summary
            publish()
        } else {
            syncProgress=plan.progress
            publish()
            val connection=gatt ?: return
            handler.postDelayed({
                if(gatt===connection && syncPlan===plan && connectionState.state==BleConnectionState.State.READY)
                    runSyncStep(connection,plan)
            },100)
        }
    }

    private fun notifyCharacteristic(connection: BluetoothGatt, channel: String): BluetoothGattCharacteristic? =
        connection.getService(UUID.fromString(IdoDeviceInfo.SERVICE))
            ?.getCharacteristic(UUID.fromString(channel))
            ?.takeIf { it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 && it.getDescriptor(idoCccd) != null }

    private fun enableNextIdoNotification(connection: BluetoothGatt) {
        // O canal normal é obrigatório; o bulk é complementar para respostas GET.
        val channel = if (IdoDeviceInfo.NOTIFY !in idoSubscribed) IdoDeviceInfo.NOTIFY
            else if (idoBulkChannel && IdoDeviceInfo.BULK_NOTIFY !in idoSubscribed) IdoDeviceInfo.BULK_NOTIFY
            else { sendIdoQuery(connection); return }
        val notify = notifyCharacteristic(connection, channel)
        val cccd = notify?.getDescriptor(idoCccd)
        if (notify == null || cccd == null) {
            if (channel == IdoDeviceInfo.NOTIFY) finishIdo("Canal de notificações IDO indisponível.")
            else sendIdoQuery(connection)
            return
        }
        idoPendingNotify = channel
        try {
            val started = connection.setCharacteristicNotification(notify, true) && if (Build.VERSION.SDK_INT >= 33) {
                connection.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                connection.writeDescriptor(cccd)
            }
            if (!started) {
                idoPendingNotify = null
                if (channel == IdoDeviceInfo.NOTIFY) finishIdo("Não foi possível habilitar notificações IDO.")
                else { if (entryCommand != null) entryLog("CCCD bulk não habilitado; usando canal normal.") else log("Canal bulk não habilitado; continuando pelo normal."); sendIdoQuery(connection) }
            } else {
                val message = "IDO CCCD ${channel.substring(4, 8)} solicitado."
                if (entryCommand != null) entryLog(message) else log(message)
            }
        } catch (_: SecurityException) { finishIdo("Permissão Bluetooth revogada durante configuração IDO.") }
    }

    private fun onIdoDescriptor(connection: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
        if (!idoActive || idoPhase != 1 || idoConnection !== connection || gatt !== connection ||
            descriptor.uuid != idoCccd || descriptor.characteristic.service.uuid.toString() != IdoDeviceInfo.SERVICE ||
            descriptor.characteristic.uuid.toString() != idoPendingNotify) return
        val channel = idoPendingNotify ?: return
        idoPendingNotify = null
        if (status != BluetoothGatt.GATT_SUCCESS) {
            if (channel == IdoDeviceInfo.NOTIFY) finishIdo("Falha ao habilitar notificações IDO: $status")
            else { if (entryCommand != null) entryLog("Falha no CCCD bulk ($status); usando canal normal.") else log("Falha no CCCD bulk ($status); continuando pelo normal."); sendIdoQuery(connection) }
            return
        }
        idoSubscribed.add(channel)
        val message = "IDO CCCD ${channel.substring(4, 8)} confirmado."
        if (entryCommand != null || settingRequest != null) entryLog(message) else log(message)
        enableNextIdoNotification(connection)
    }

    private fun sendIdoQuery(connection: BluetoothGatt) {
        val target = connection.getService(UUID.fromString(IdoDeviceInfo.SERVICE))
            ?.getCharacteristic(UUID.fromString(IdoDeviceInfo.WRITE))
        if (target == null || target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0) {
            finishIdo("Canal de envio IDO indisponível."); return
        }
        idoPhase = 2
        notificationExchange?.let { sendNotificationChunk(connection,it); return }
        if (healthProbe != null) {
            if (IdoDeviceInfo.BULK_NOTIFY !in idoSubscribed) {
                finishIdo("Canal de resposta bulk indisponível; consulta v3 não enviada.")
                return
            }
            sendExtraChunk(connection, healthChunks.first())
            return
        }
        controlPacket?.let { sendExtraChunk(connection,it); return }
        val requested = settingRequest
        if (requested != null) {
            val useV3 = requested.kind == IdoSettingsProtocol.Kind.HEART_RATE && IdoDeviceInfo.BULK_NOTIFY in idoSubscribed
            if(!useV3) attemptedSettings.add(requested.kind)
            val sequence = if (useV3) (++settingSequence and 65535) else null
            val frame = if (sequence != null) IdoSettingsProtocol.heartRate(requested, sequence, System.currentTimeMillis() / 1000)
                else IdoSettingsProtocol.legacy(requested)
            if (requested.kind == IdoSettingsProtocol.Kind.HEART_RATE && !useV3) entryLog("FC legado: canal bulk indisponível; intervalo não enviado.")
            settingExchange = IdoSettingsProtocol.Exchange(requested, sequence, idoSubscribed.toSet(), frame)
            sendSettingChunk(connection)
            return
        }
        val command = entryCommand
        val packet = if (command == null) {
            idoExchange = IdoQueryExchange(idoSelectedQuery, idoSubscribed.toSet())
            IdoQueries.request(idoSelectedQuery)
        } else {
            // O frame é gerado somente após CCCD confirmado e imediatamente antes do envio.
            entryExchange = IdoEntryExchange(command, idoSubscribed.toSet())
            val now = if (command == IdoEntryProtocol.Command.SET_TIME) java.time.ZonedDateTime.now() else null
            if (now != null) entryLog("IDO hora local: $now; offset ${now.offset}; fuso não transmitido separadamente.")
            IdoEntryProtocol.request(command, now)
        }
        try {
            val started = if (Build.VERSION.SDK_INT >= 33) {
                connection.writeCharacteristic(target, packet, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                target.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                target.value = packet
                @Suppress("DEPRECATION")
                connection.writeCharacteristic(target)
            }
            if (!started) finishIdo("Não foi possível enviar a operação IDO.")
            else {
                val message = "IDO TX 0AF6: ${IdoQueries.hex(packet)}; RX em ${idoSubscribed.joinToString { it.substring(4, 8) }}."
                if (command != null) entryLog(message) else log(message)
            }
        } catch (_: SecurityException) { finishIdo("Permissão Bluetooth revogada durante consulta IDO.") }
    }

    private fun startControl(packet: ByteArray) {
        require(IdoControlProtocol.allowed(packet)) {"Controle fora da lista autorizada"}
        val connection = gatt
        if (connection == null || !idoChannels || idoActive || connectionState.state != BleConnectionState.State.READY) {
            controlMessage = "Conecte o relógio e aguarde a operação atual."
            publish()
            return
        }
        controlPacket = packet
        controlMessage = "Enviando comando de referência..."
        startIdo(connection)
    }

    private fun startHealthProbe(connection: BluetoothGatt, types: List<IdoHealthV3.Type>? = null) {
        if (gatt !== connection || !idoChannels || !idoBulkChannel || idoActive ||
            connectionState.state != BleConnectionState.State.READY) return
        val address = currentAddress ?: return
        val offsets = localData { offsets(address) } ?: run {
            healthMessage = "Banco local indisponível; consulta cancelada."
            publish()
            return
        }
        val sequence = ++settingSequence and 65535
        healthSequence = sequence
        healthProbe = IdoHealthV3.Receiver()
        healthReply = null
        healthInvalid=false
        healthPipeline = if(types!=null) HealthV3Pipeline({ ++settingSequence and 65535 },types,{day->
            check(localData { commitSport(address,day);true } == true){"Persistência esportiva falhou"}
        }) { type,samples ->
            check(localData { commitBlock(address,type,samples,0,null); true } == true) { "Persistência falhou" }
        } else null
        healthChunks = IdoHealthV3.chunks(healthPipeline?.first() ?: IdoHealthV3.sizes(sequence,offsets))
        healthWritten = 0
        healthTotal = null
        healthMessage = if(types!=null) "Consultando histórico" else "Consultando tamanho; nenhum registro ou offset será alterado."
        startIdo(connection)
    }

    private fun sendExtraChunk(connection: BluetoothGatt, packet: ByteArray, privateText:Boolean=false) {
        val channel = if (healthProbe!=null) IdoDeviceInfo.BULK_WRITE else IdoDeviceInfo.WRITE
        val target = connection.getService(UUID.fromString(IdoDeviceInfo.SERVICE))
            ?.getCharacteristic(UUID.fromString(channel))
        if (target == null || target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0) {
            finishIdo("Canal de escrita com resposta indisponível."); return
        }
        try {
            val started = if (Build.VERSION.SDK_INT >= 33) {
                connection.writeCharacteristic(target, packet, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                target.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                target.value = packet
                @Suppress("DEPRECATION")
                connection.writeCharacteristic(target)
            }
            if (!started) { finishIdo("Escrita não iniciada.") }
            else entryLog(if(privateText)"Notificação TX 0AF6: chunk ${packet[3].toInt() and 255}, conteúdo privado omitido." else "Controle TX ${channel.substring(4,8).uppercase(Locale.ROOT)}: ${IdoQueries.hex(packet)}")
        } catch (_: SecurityException) {
            finishIdo("Permissão Bluetooth revogada.")
            abortTimedOutSession()
        }
    }

    private fun finishHealthIfReady() {
        if (healthWritten != healthChunks.size) return
        if(healthInvalid && healthPipeline!=null){recoverHealth("Frame inválido");return}
        val pipeline=healthPipeline
        if(pipeline==null){
            val total=healthTotal ?: return
            finishIdo("Tamanho v3 informado: $total bytes. Dados não baixados; nenhum offset alterado.")
            return
        }
        val frame=healthReply ?: return
        val connection=gatt ?: return
        try {
            val header=IdoHealthV3.validate(frame)
            if(!pipeline.expects(header)) {
                entryLog("Saúde RX ignorado: sequência ou comando atrasado.")
                healthReply=null; healthProbe=IdoHealthV3.Receiver()
                return
            }
            nextHealth(connection,pipeline,pipeline.receive(frame))
        } catch(error:Exception) {
            rawHealth(frame)
            recoverHealth(error.message ?: "Formato não reconhecido")
        }
    }

    private fun rawHealth(frame:ByteArray) {
        // Raw health data is sensitive: only explicit diagnostic opt-in sends hex to logcat.
        if(companionPrefs.getBoolean("raw_health_diagnostic",false))
            android.util.Log.w("XWatchHealthRaw",IdoQueries.hex(frame.take(512).toByteArray()))
        entryLog("Saúde RX incompatível: ${frame.size} bytes; hex bruto em logcat se autorizado.")
    }

    private fun recoverHealth(reason:String) {
        val pipeline=healthPipeline ?: return
        val connection=gatt ?: return
        entryLog("Saúde: ${pipeline.progress}: $reason. Nenhum offset desta etapa alterado.")
        nextHealth(connection,pipeline,pipeline.failCurrent())
    }

    private fun nextHealth(connection:BluetoothGatt,pipeline:HealthV3Pipeline,next:HealthV3Pipeline.Next) {
        when(next) {
            is HealthV3Pipeline.Next.Done -> finishIdo(
                if(pipeline.failures.isEmpty()) "Histórico atualizado: ${next.count} registros processados."
                else "Histórico parcial · Falhou: ${pipeline.failures.joinToString(", ")}",
                successful=pipeline.failures.isEmpty())
            is HealthV3Pipeline.Next.Send -> {
                healthMessage=pipeline.progress
                healthReply=null
                healthInvalid=false
                healthProbe=IdoHealthV3.Receiver()
                healthWritten=0
                healthChunks=IdoHealthV3.chunks(next.frame)
                applicationReplyPending=false
                handler.removeCallbacks(idoTimeout)
                handler.postDelayed(idoTimeout,15_000)
                publish()
                handler.postDelayed({if(idoActive && gatt===connection && healthPipeline===pipeline)sendExtraChunk(connection,healthChunks.first())},25)
            }
        }
    }

    private fun sendSettingChunk(connection: BluetoothGatt) {
        val packet = settingExchange?.nextChunk ?: return
        val target = connection.getService(UUID.fromString(IdoDeviceInfo.SERVICE))
            ?.getCharacteristic(UUID.fromString(IdoDeviceInfo.WRITE))
        if (target == null) { finishIdo("Canal de configuração indisponível."); return }
        try {
            val started = if (Build.VERSION.SDK_INT >= 33) {
                connection.writeCharacteristic(target, packet, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                target.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                target.value = packet
                @Suppress("DEPRECATION")
                connection.writeCharacteristic(target)
            }
            if (!started) { finishIdo("Escrita de configuração não iniciada."); abortTimedOutSession() }
            else entryLog("Config TX 0AF6: ${IdoQueries.hex(packet)}")
        } catch (_: SecurityException) { finishIdo("Permissão revogada durante configuração."); abortTimedOutSession() }
    }

    private fun startSetting(connection: BluetoothGatt, request: IdoSettingsProtocol.Request) {
        if (gatt !== connection || !idoChannels || idoActive || connectionState.state != BleConnectionState.State.READY ||
            ((request.kind!=IdoSettingsProtocol.Kind.HEART_RATE || IdoDeviceInfo.BULK_NOTIFY !in idoSubscribed) && !attemptedSettings.add(request.kind))) return
        settingRequest = request
        currentAddress?.let { address -> localData { recordSetting(address, request, "Solicitado; envio não confirmado") } }
        settingsMessage = "Aguardando resposta do relógio"
        startIdo(connection)
    }

    private fun markAwaitingReply(timeout:Long) {
        applicationReplyPending=true
        handler.removeCallbacks(idoTimeout)
        handler.postDelayed(idoTimeout,timeout)
    }

    private fun onIdoWrite(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
        if (!idoActive || idoConnection !== connection || gatt !== connection || idoPhase != 2 ||
            characteristic.service.uuid.toString() != IdoDeviceInfo.SERVICE ||
            characteristic.uuid.toString() != (if(healthProbe!=null) IdoDeviceInfo.BULK_WRITE else IdoDeviceInfo.WRITE)) return
        if (status != BluetoothGatt.GATT_SUCCESS) {
            finishIdo("Falha na escrita IDO: $status")
        } else if (notificationExchange != null) {
            val exchange=notificationExchange ?: return
            if(exchange.acknowledge())nextNotificationChunk(connection,exchange)
        } else if (controlPacket != null) {
            finishIdo("Escrita ATT confirmada. Confira o efeito no relógio; sem ACK de aplicação conhecido.")
        } else if (healthProbe != null) {
            val probe = healthProbe
            healthWritten++
            entryLog("Saúde TX ATT $healthWritten/${healthChunks.size}")
            if (healthWritten < healthChunks.size) {
                handler.postDelayed({
                    if (idoActive && gatt === connection && healthProbe === probe) {
                        sendExtraChunk(connection,healthChunks[healthWritten])
                    }
                },25)
            } else { markAwaitingReply(15_000); finishHealthIfReady() }
        } else if (settingRequest != null) {
            entryLog("Config TX confirmado pelo Android (ATT).")
            val exchange = settingExchange ?: return
            val result = exchange.acknowledge()
            if (result != null) finishIdo(result)
            else if (exchange.nextChunk != null) {
                handler.postDelayed({ if (idoActive && gatt === connection && settingExchange === exchange) sendSettingChunk(connection) }, 25)
            }
        } else if (entryCommand != null) {
            entryLog("IDO TX confirmado pelo Android (ATT, não confirmação de vínculo).")
            markAwaitingReply(10_000)
            entryExchange?.acknowledge()?.let(::acceptEntryReply)
        } else {
            log("IDO TX confirmado pelo Android.")
            markAwaitingReply(10_000)
            idoExchange?.acknowledge()?.let(::acceptIdoReply)
        }
    }

    private fun onIdoNotification(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        if (!idoActive || idoConnection !== connection || gatt !== connection || idoPhase != 2 ||
            characteristic.service.uuid.toString() != IdoDeviceInfo.SERVICE) return
        val channel = characteristic.uuid.toString()
        if (channel !in idoSubscribed) return
        notificationExchange?.let { exchange ->
            if(channel==IdoDeviceInfo.NOTIFY && value.size>=4 && value[0]==5.toByte() && value[1]==3.toByte()){
                entryLog(if(exchange.test)"Notificação RX 0AF7: ${IdoQueries.hex(value.take(32).toByteArray())}" else "Notificação RX 0AF7: índice ${value[3].toInt() and 255}; conteúdo omitido.")
                if(exchange.response(value))nextNotificationChunk(connection,exchange)
            }
            return
        }
        if (controlPacket != null) {
            val pending=controlPacket
            if(pending!=null && value.size in 2..20 && value.take(2)==pending.take(2))
                entryLog("Controle RX ${channel.substring(4,8)}: ${IdoQueries.hex(value)}")
            else entryLog("Controle RX ${channel.substring(4,8)}: ${value.size} bytes; conteúdo omitido.")
            return
        }
        healthProbe?.let { receiver ->
            if (channel != IdoDeviceInfo.BULK_NOTIFY || value.isEmpty() || value[0] != 0x33.toByte()) return
            if(value.size>=12 && value.take(6)==listOf(0x33.toByte(),0xDA.toByte(),0xAD.toByte(),0xDA.toByte(),0xAD.toByte(),1.toByte())) {
                val command=(value[8].toInt() and 255) or ((value[9].toInt() and 255) shl 8)
                val seq=(value[10].toInt() and 255) or ((value[11].toInt() and 255) shl 8)
                if(healthPipeline?.expects(IdoHealthV3.Header(command,seq))==false) {
                    entryLog("Saúde RX ignorado: cabeçalho de resposta atrasada.")
                    return
                }
            }
            try {
                val complete = receiver.feed(value) ?: return
                if (healthPipeline != null) {
                    if(healthReply != null) return
                    healthReply=complete
                    entryLog("Saúde RX 0AF2: frame v3 CRC válido, ${complete.size} bytes.")
                    finishHealthIfReady()
                    return
                }
                val seq = healthSequence ?: return
                val header = IdoHealthV3.validate(complete)
                if (header != IdoHealthV3.Header(5,seq)) {
                    entryLog("Saúde RX ignorado: comando ou sequência diferente.")
                    return
                }
                healthTotal = IdoHealthV3.total(complete,seq)
                entryLog("Saúde RX 0AF2: tamanho e CRC válidos; ${complete.size} bytes.")
                finishHealthIfReady()
            } catch (_: Exception) {
                rawHealth(value)
                if(healthPipeline!=null && applicationReplyPending) recoverHealth("Frame inválido")
                else if(healthPipeline!=null) healthInvalid=true
                else if(applicationReplyPending)finishIdo("Resposta v3 incompatível; nenhum offset alterado.")
            }
            return
        }
        val setting = settingExchange
        if (setting != null) {
            if (setting.isRelevant(channel, value) && value.size <= 64) entryLog("Config RX ${channel.substring(4, 8)}: ${IdoQueries.hex(value)}")
            else entryLog("Config RX ${channel.substring(4, 8)}: ${value.size} bytes (conteúdo omitido)")
            setting.receive(channel, value)?.let { finishIdo(it) }
            return
        }
        val command = entryCommand
        if (command != null) {
            val prefix = value.take(2).map { it.toInt() and 255 }
            val control = prefix == listOf(4, 1) || prefix == listOf(4, 2) ||
                prefix == listOf(3, 1) || prefix == listOf(7, 0x40)
            if (control && value.size <= 20) {
                entryLog("IDO RX ${channel.substring(4, 8)}: ${IdoQueries.hex(value)}")
                if (prefix == listOf(7, 0x40)) entryLog("Evento 07 40 observado; finalidade não comprovada no XS-1, sem resposta automática.")
            } else {
                entryLog("IDO RX ${channel.substring(4, 8)}: ${value.size} bytes alheios ao controle, conteúdo omitido.")
            }
            entryExchange?.notification(channel, value)?.let(::acceptEntryReply)
            return
        }
        if (IdoQueries.parse(idoSelectedQuery, value) == null) {
            log("IDO RX ${channel.substring(4, 8)} ignorado: ${value.size} bytes, formato ou consulta incompatível.")
            if(value.size>=2 && value[0]==2.toByte() && value[1]==idoSelectedQuery.code.toByte()) entryLog("Consulta RX incompatível: ${IdoQueries.hex(value.take(64).toByteArray())}")
            return
        }
        log("IDO RX ${channel.substring(4, 8)}: ${IdoQueries.hex(value)}")
        idoExchange?.notification(channel, value)?.let(::acceptIdoReply)
    }

    private fun acceptIdoReply(reply: IdoQueries.Reply) {
        lastUpdate = System.currentTimeMillis()
        reply.deviceInfo?.let { idoInfo = it }
        when (reply.query) {
            IdoQueries.Query.FEATURES -> faceFeaturesHex = reply.rawHex
            IdoQueries.Query.EXTENDED_FEATURES -> faceExtendedHex = reply.rawHex
            else -> Unit
        }
        if (reply.query == IdoQueries.Query.DEVICE_INFO ||
            reply.query == IdoQueries.Query.FEATURES ||
            reply.query == IdoQueries.Query.EXTENDED_FEATURES) {
            log("Mostradores: " + WatchfaceCompatibility.Evidence(
                idoInfo, faceFeaturesHex, faceExtendedHex
            ).summary())
        }
        reply.battery?.let { idoBattery = it }
        reply.liveData?.let { data ->
            idoLive = data
            currentAddress?.let { address -> localData { saveSnapshot(address, System.currentTimeMillis(), data) } }
        }
        updateWatchSummary()
        finishIdo("${reply.summary()} (interpretação experimental, não confirmada para XS-1).",successful=true)
    }

    private fun acceptEntryReply(reply: IdoEntryProtocol.Reply) {
        entrySession.record(reply)
        updateWatchSummary()
        val message = if (reply.matchesObservedAck) {
            when (reply.command) {
                IdoEntryProtocol.Command.BIND -> "ACK de bind compatível com VeryFit. Verifique a saída da tela QR e confirme no painel."
                IdoEntryProtocol.Command.UNBIND -> "ACK de unbind compatível; confira o estado físico. Reconecte antes de qualquer novo bind."
                IdoEntryProtocol.Command.SET_TIME -> "ACK de hora compatível; confirme data e horário exibidos no relógio."
            }
        } else "Resposta IDO não homologada (status=${reply.status}); não considerada sucesso. Reconecte se precisar repetir."
        finishIdo(message, receivedEntryReply = true, successful=reply.matchesObservedAck)
        if(reply.command==IdoEntryProtocol.Command.SET_TIME && autoLiveAfterTime){
            autoLiveAfterTime=false
            val connection=gatt
            if(reply.matchesObservedAck && connection!=null)handler.post {
                if(gatt===connection && connectionState.state==BleConnectionState.State.READY){idoSelectedQuery=IdoQueries.Query.LIVE_DATA;startIdo(connection)}
            }
        }
        if (reply.command == IdoEntryProtocol.Command.UNBIND && reply.matchesObservedAck) {
            currentAddress?.let { address -> localData { forgetPair(address) } }
            confirmedAddress = null
            autoReconnect.cancel()
            cancelRetry()
            abortTimedOutSession()
        }
    }

    private fun startEntry(connection: BluetoothGatt, command: IdoEntryProtocol.Command, rememberedDevice:Boolean=false) {
        if (idoActive || gatt !== connection || !idoChannels || connectionState.state != BleConnectionState.State.READY ||
            !(if(rememberedDevice && currentAddress!=null && currentAddress==confirmedAddress) {
                when(command) {
                    IdoEntryProtocol.Command.SET_TIME -> entrySession.startRememberedTime()
                    IdoEntryProtocol.Command.UNBIND -> entrySession.startRememberedUnbind()
                    else -> entrySession.start(command)
                }
            } else entrySession.start(command))) return
        if (command == IdoEntryProtocol.Command.UNBIND) {
            autoReconnect.cancel(); cancelRetry()
            // Never automatically reconnect to a device after a requested unbind, even if ACK is lost.
            currentAddress?.let { address -> localData { forgetPair(address) } }
            confirmedAddress = null
        }
        entryCommand = command
        startIdo(connection)
    }

    private fun startIdo(connection: BluetoothGatt) {
        if (idoActive || gatt !== connection || connectionState.state != BleConnectionState.State.READY || !idoChannels) return
        idoActive = true
        idoPhase = 1
        idoConnection = connection
        if (!transition(BleConnectionState.Event.READ)) { idoActive = false; idoPhase = 0; idoConnection = null; entryCommand = null; settingRequest = null; controlPacket = null; healthProbe = null; return }
        handler.postDelayed(idoTimeout, 10_000)
        val message = "IDO ${idoOperationLabel()}: preparando canais de resposta."
        if (entryCommand != null || settingRequest != null) entryLog(message) else log(message)
        enableNextIdoNotification(connection)
    }
    private var vendorReadActive = false
    private var vendorReadQueue = emptyList<BluetoothGattCharacteristic>()
    private var signalPending = false
    private var lostConnectionAlert = false


    private fun closeGatt(connection: BluetoothGatt?) {
        GattTransport.close(connection)
    }
    private fun clearReadTimeout() { timeouts.cancel(BleTimeouts.Kind.READ) }
    private fun resetSession() {
        val interruptedSync=syncPlan!=null || healthPipeline!=null
        clearConnectionTimeout()
        clearReadTimeout()
        handler.removeCallbacks(idoTimeout)
        idoActive = false
        applicationReplyPending = false
        idoPhase = 0
        idoConnection = null
        idoPendingNotify = null
        idoExchange = null
        entryExchange = null
        entryCommand = null
        entrySession = IdoEntrySession()
        settingRequest = null
        settingExchange = null
        attemptedSettings.clear()
        timedOutQueries.clear()
        controlPacket = null
        healthProbe = null
        healthSequence = null
        healthChunks = emptyList()
        healthWritten = 0
        healthTotal = null
        healthPipeline = null
        healthReply = null
        healthInvalid=false
        autoLiveAfterTime = false
        syncProgress=if(interruptedSync || syncProgress=="Sincronização interrompida")"Sincronização interrompida" else ""
        syncPlan=null
        notificationExchange=null
        testAckAddress=null
        settingsMessage = "Nenhuma configuração confirmada nesta sessão. Para repetir um controle, reconecte o relógio."
        connectedName = null
        lastUpdate = 0
        lastSync = 0
        idoSubscribed.clear()
        idoChannels = false
        idoBulkChannel = false
        standardBattery = null
        idoInfo = null
        faceFeaturesHex = null
        faceExtendedHex = null
        faceQueriesRequested.clear()
        idoBattery = null
        idoLive = null
        updateWatchSummary()

        readRequested = false
        signalPending = false
        readSequence.cancel()
        vendorReadActive = false
        readQueue = emptyList()
        vendorReadQueue = emptyList()


        signalMessage = "Sinal atual: ainda não medido"
    }

    private fun finishRead(connection: BluetoothGatt) {
        clearReadTimeout()
        readRequested = false
        readSequence.cancel()
        vendorReadActive = false
        if (gatt !== connection) return
        if (transition(BleConnectionState.Event.FINISH_READ)) {


            log("Sessão BLE mantida. Você pode repetir as leituras ou desconectar manualmente.")
            syncPlan?.takeIf{it.current==CompanionSyncPlan.Step.STANDARD_BATTERY}?.let{advanceSync(it,syncBatteryReadOk)}
        }
    }
    private fun readNext(connection: BluetoothGatt) {
        if (gatt !== connection || !readRequested) return
        clearReadTimeout()
        val characteristic = readSequence.current ?: run { log(if (vendorReadActive) "Leitura exploratória concluída." else "Leitura padronizada concluída."); finishRead(connection); return }
        val shortId = characteristic.uuid.toString().substring(4, 8)
        try {
            if (!connection.readCharacteristic(characteristic)) {
                log("Leitura $shortId não iniciada."); readSequence.advance(); readNext(connection); return
            }
            timeouts.start(BleTimeouts.Kind.READ, 8_000) { log("Tempo limite na leitura $shortId. Reconecte."); abortTimedOutSession() }
        } catch (_: SecurityException) { log("Permissão revogada durante leitura."); finishRead(connection) }
    }
    private fun recordRead(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
        if (gatt !== connection || !readRequested || readSequence.current !== characteristic) return
        clearReadTimeout()
        val id = characteristic.uuid.toString().substring(4, 8).lowercase()
        if (status != BluetoothGatt.GATT_SUCCESS) log("Leitura $id falhou: código $status")
        else if (vendorReadActive) {
            val hex = value.take(64).joinToString(" ") { "%02X".format(it.toInt() and 0xff) }
            log("Resposta 0x$id: ${value.size} bytes; HEX: $hex" + if (value.size > 64) " (truncado)" else "")
        } else {
            if (id == "2a19" && value.size == 1 && (value[0].toInt() and 255) <= 100) {
                standardBattery = value[0].toInt() and 255
                syncBatteryReadOk=true
                lastUpdate = System.currentTimeMillis()
                updateWatchSummary()
            }
            StandardGattDecoder.decode(id, value)?.let { log(it) }
        }
        if (readSequence.complete(characteristic)) readNext(connection)
    }

    private fun clearConnectionTimeout() {
        timeouts.cancel(BleTimeouts.Kind.CONNECTION)
    }
    private val adapter get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    fun log(message: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        if (report.size >= maxReportEntries) report.removeAt(0)
        report.add("$message | $timestamp")
        refreshConnectionStatus()
    }

    private fun status(): String = when {
            scanning -> "Buscando dispositivos Bluetooth próximos..."
            connectionState.state == BleConnectionState.State.CONNECTING ->
                "Conectando ao relógio. Aguarde até 20 segundos..."
            connectionState.state == BleConnectionState.State.DISCOVERING ->
                "Conectado. Preparando sessão..."
            connectionState.state == BleConnectionState.State.READING ->
                if (signalPending) "Medindo sinal Bluetooth..."
                else if (idoActive) "Executando ${idoOperationLabel()} pelo protocolo IDO..."
                else if (vendorReadActive) "Lendo características proprietárias autorizadas..."
                else "Lendo características GATT padronizadas..."
            connectionState.state == BleConnectionState.State.READY ->
                "Relógio conectado"
            else -> "Desconectado. Toque em Buscar relógios para começar."
        }
    private fun refreshConnectionStatus() = publish()

    private fun transition(event: BleConnectionState.Event): Boolean {
        val changed = connectionState.dispatch(event)
        if (changed) refreshConnectionStatus()
        return changed
    }

    private var scannerCallback: ScanCallback? = null
    private fun createScanCallback(generation: Int) = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handler.post {
                if (!scanning || generation != scanGeneration) return@post
                val address = try { result.device.address } catch (_: SecurityException) {
                    log("Permissão Bluetooth revogada durante a busca.")
                    stopScan()
                    return@post
                }
                result.scanRecord?.manufacturerSpecificData?.let { data ->
                    advertisedCompanyIds[address] = (0 until data.size()).map { data.keyAt(it) }.toSet()
                }
                if (result.scanRecord?.serviceUuids?.any { it.uuid.toString() == IdoDeviceInfo.SERVICE } == true) advertisedIdo.add(address)
                val advertisedName = result.scanRecord?.deviceName
                    ?.take(64)?.replace(Regex("[\\p{Cntrl}]"), "?")?.takeIf { it.isNotBlank() }
                if (!found.containsKey(address)) {
                    if (found.size >= maxDevices) return@post
                    found[address] = result.device
                    val name = advertisedName ?: "Sem nome"
                    foundNames[address] = name
                    log("Encontrado: " + name + " | " + address + " | RSSI " + result.rssi)
                } else if (advertisedName != null && advertisedName != foundNames[address]) {
                    foundNames[address] = advertisedName
                    log("Encontrado: " + advertisedName + " | " + address + " | RSSI " + result.rssi)
                }
                foundRssi[address] = result.rssi
                publish()
            }
        }
        override fun onScanFailed(errorCode: Int) {
            handler.post {
                if (scanning && generation == scanGeneration) { log("Falha na busca: " + errorCode); stopScan() }
            }
        }
    }

    private val gattCallback = GattCallbackBridge(
        handler,
        ::handleConnectionStateChange,
        ::handleServicesDiscovered,
        ::recordRead,
        { connection, rssi, status ->
            if (gatt === connection && signalPending) {
                signalPending = false
                clearReadTimeout()
                transition(BleConnectionState.Event.FINISH_READ)
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    signalMessage = "Sinal atual: $rssi dBm"
                    log("Sinal BLE atual: $rssi dBm.")
                }
                else log("Falha ao medir sinal BLE: código $status.")
            }
        },
        ::onIdoDescriptor,
        ::onIdoWrite,
        ::onIdoNotification
    )

        private fun handleConnectionStateChange(connection: BluetoothGatt, status: Int, newState: Int) {
            // Um callback tardio de uma conexão substituída nunca pode reabrir a sessão.
            // Feche seu GATT mesmo se o Android informar STATE_CONNECTED depois do cancelamento.
            if (gatt !== connection) {
                closeGatt(connection)
                return
            }
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                if (gatt === connection && transition(BleConnectionState.Event.CONNECTED)) {
                    log("Conectado. Descobrindo serviços GATT...")
                    try {
                        if (!connection.discoverServices()) {
                            log("Não foi possível descobrir serviços.")
                            resetSession()
                            gatt = null
                            transition(BleConnectionState.Event.CLOSED)
                            try { connection.disconnect() } catch (_: SecurityException) { }
                            closeGatt(connection)
                            updateReconnectButton()
                        }
                    } catch (_: SecurityException) {
                        log("Permissão de conexão revogada.")
                        resetSession()
                        gatt = null
                        transition(BleConnectionState.Event.CLOSED)
                        closeGatt(connection)
                        updateReconnectButton()
                    }
                }
            } else {
                if (gatt === connection) {
                        val shouldAlert = lostConnectionAlert &&
                            connectionState.canAlertOnLoss && bluetoothAvailable()
                        resetSession()
                        gatt = null
                        transition(BleConnectionState.Event.CLOSED)
                        log("Conexão encerrada. Código: " + status)
                        scheduleReconnect()
                        if (shouldAlert) {
                            try {
                                ToneGenerator(AudioManager.STREAM_ALARM, 90).also { tone ->
                                    tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1200)
                                    handler.postDelayed({ tone.release() }, 1500)
                                }
                            } catch (_: Exception) { log("Não foi possível emitir alerta sonoro.") }
                        }
                        updateReconnectButton()
                }
                closeGatt(connection)
            }
        }
        private fun handleServicesDiscovered(connection: BluetoothGatt, status: Int) {
                if (gatt !== connection) return
                clearConnectionTimeout()
                if (status == BluetoothGatt.GATT_SUCCESS && connection.services.isEmpty()) {
                    log("Descoberta GATT retornou zero serviços. Encerrando sessão incompleta.")
                }
                val discovered = status == BluetoothGatt.GATT_SUCCESS && connection.services.isNotEmpty()
                if (discovered) {
                    if (!transition(BleConnectionState.Event.SERVICES_READY)) return
                    log("Serviços GATT: " + connection.services.size)
                    connection.services.forEach { service ->
                        log("Serviço: " + service.uuid.toString() + " | " + GattServiceClassifier.describe(service.uuid))
                        service.characteristics.forEach { characteristic ->
                            log("  Característica: " + characteristic.uuid.toString() +
                                " | propriedades: 0x" + characteristic.properties.toString(16) +
                                " (" + GattPropertyFormatter.describe(characteristic.properties) + ")")
                            characteristic.descriptors.forEach { descriptor ->
                                log("    Descritor: " + descriptor.uuid.toString())
                            }
                        }
                    }
                    val vendorServices = connection.services.filter { service ->
                        !GattServiceClassifier.isKnownStandard(service.uuid)
                    }
                    log("Serviços não classificados como padrões conhecidos: ${vendorServices.size}.")
                    vendorServices.forEach { service ->
                        val readable = service.characteristics.count {
                            it.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0
                        }
                        val writable = service.characteristics.count {
                            it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                        }
                        val notifying = service.characteristics.count {
                            it.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                                BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                        }
                        log("Mapa de capacidades ${service.uuid}: leitura=$readable, escrita=$writable, notificações=$notifying.")
                    }
                    log("Capacidades identificadas não comprovam protocolo, autenticação nem acesso ao firmware.")
                    log("Apenas metadados. Nenhuma leitura de valor ou escrita realizada.")
                } else log("Falha ao descobrir serviços: " + status)
                if (discovered) {
                    readQueue = connection.services.flatMap { it.characteristics }.filter { ch ->
                        GattReadPolicy.allows(ch.service.uuid, ch.uuid,
                            ch.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0)
                    }.sortedBy { GattReadPolicy.order(it.service.uuid, it.uuid) }

                    vendorReadQueue = connection.services.filter { !GattServiceClassifier.isKnownStandard(it.uuid) }.flatMap { it.characteristics }
                        .filter { it.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0 }
                        .take(8)

                    val idoService = connection.getService(UUID.fromString(IdoDeviceInfo.SERVICE))
                    val normalWrite = idoService?.getCharacteristic(UUID.fromString(IdoDeviceInfo.WRITE))
                    val bulkWrite = idoService?.getCharacteristic(UUID.fromString(IdoDeviceInfo.BULK_WRITE))
                    idoChannels = normalWrite != null && normalWrite.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0 &&
                        notifyCharacteristic(connection, IdoDeviceInfo.NOTIFY) != null
                    idoBulkChannel = bulkWrite != null && bulkWrite.properties and
                        BluetoothGattCharacteristic.PROPERTY_WRITE != 0 &&
                        notifyCharacteristic(connection, IdoDeviceInfo.BULK_NOTIFY) != null
                    updateWatchSummary()
                    if (idoChannels) handler.postDelayed({ if(gatt===connection && connectionState.canAlertOnLoss)autoReconnect.ready() },60_000)
                    handler.post {
                        if(gatt===connection && connectionState.state==BleConnectionState.State.READY && syncPlan==null) {
                            val full=currentAddress!=null && currentAddress==confirmedAddress &&
                                companionPrefs.getBoolean("full_sync_on_connect",false)
                            startRefresh(connection,full)
                        }
                    }
                    if (idoChannels) log("Perfil IDO candidato identificado por serviço e propriedades GATT; modelo e chipset não confirmados.")
                    refreshConnectionStatus()
                    log("Leituras proprietárias disponíveis sob autorização: ${vendorReadQueue.size}.")
                    log("Leituras padronizadas disponíveis: " + readQueue.size + ". Bateria consultada automaticamente.")
                } else {
                    resetSession()
                    gatt = null
                    transition(BleConnectionState.Event.DISCONNECT)
                    try { connection.disconnect() } catch (_: SecurityException) {
                        log("Permissão revogada durante encerramento da conexão.")
                    } finally {
                        closeGatt(connection)
                        transition(BleConnectionState.Event.CLOSED)
                        updateReconnectButton()
                    }
                }
        }

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

    fun permitted() = requiredPermissions().all {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    fun startScan() {
        cancelRetry()
        if (connectionState.state != BleConnectionState.State.DISCONNECTED) {
            log("Desconecte o relógio antes de iniciar outra busca.")
            return
        }
        if (!permitted()) {
            log("Permissão BLE necessária.")
            return
        }
        if (adapter?.isEnabled != true) { log("Ative o Bluetooth."); return }
        stopScan()
        scanGeneration++
        found.clear()
        foundNames.clear()
        advertisedIdo.clear()
        foundRssi.clear()
        advertisedCompanyIds.clear()
        try {
            val scanner = adapter?.bluetoothLeScanner ?: run { log("BLE indisponível."); return }
            val callback = createScanCallback(scanGeneration)
            scannerCallback = callback
            scanner.startScan(callback)
            scanning = true
            refreshConnectionStatus()
            updateReconnectButton()

            log("Busca iniciada.")
            val generation = scanGeneration
            timeouts.start(BleTimeouts.Kind.SCAN, 12_000) { if (scanning && generation == scanGeneration) stopScan() }
        } catch (_: SecurityException) {
            scanning = false
            scannerCallback = null

            updateReconnectButton()
            log("Permissão BLE insuficiente.")
        } catch (_: IllegalStateException) {
            scanning = false
            scannerCallback = null

            updateReconnectButton()
            log("O serviço Bluetooth não conseguiu iniciar a busca. Reinicie o Bluetooth e tente novamente.")
        }
    }

    private fun bluetoothAvailable(): Boolean =
        try { permitted() && adapter?.isEnabled == true } catch (_: SecurityException) { false }

    private fun updateReconnectButton() = publish()

    fun stopScan() {
        timeouts.cancel(BleTimeouts.Kind.SCAN)
        if (!scanning) return
        scanning = false
        refreshConnectionStatus()
        scanGeneration++

        val callback = scannerCallback
        scannerCallback = null
        try { if (callback != null) adapter?.bluetoothLeScanner?.stopScan(callback) }
        catch (_: SecurityException) { log("Permissão BLE revogada.") }
        log("Busca encerrada.")
        updateReconnectButton()
    }

    fun disconnectCurrent() {
        epoch++
        cancelRetry()
        autoReconnect.cancel()
        reconnectPolicy.userDisconnected()
        updateReconnectButton()
        resetSession()
        val connection = gatt ?: return
        transition(BleConnectionState.Event.DISCONNECT)
        gatt = null
        try { connection.disconnect() } catch (_: SecurityException) {
            log("Permissão de conexão revogada.")
        } finally { closeGatt(connection) }
        transition(BleConnectionState.Event.CLOSED)
        log("Conexão encerrada pelo usuário.")
        updateReconnectButton()
    }

    fun inspect(address: String, automatic: Boolean = false) {
        cancelRetry()
        if (!permitted()) {
            log("Permissão BLE necessária.")
            return
        }
        if (!bluetoothAvailable()) {
            log("Ative o Bluetooth antes de conectar.")
            updateReconnectButton()
            return
        }
        val device = found[address] ?: if (address == confirmedAddress) {
            try { adapter?.getRemoteDevice(address) } catch (_: IllegalArgumentException) { null }
        } else null
        if (device == null) return
        if (!automatic) autoReconnect.arm(address == confirmedAddress && companionPrefs.getBoolean("auto_reconnect", false))
        epoch++
        currentAddress = address
        reconnectPolicy.selected(address)
        advertisedCompanyIds[address]?.takeIf { it.isNotEmpty() }?.let { ids ->
            log("IDs de fabricante BLE anunciados: " + ids.sorted().joinToString(", ") { "0x%04X".format(it) } +
                " (identificadores de publicidade, não confirmação do fabricante do chip).")
        }
        updateReconnectButton()
        stopScan()
        try {
            resetSession()
            gatt?.disconnect()
            closeGatt(gatt)
            gatt = null
            transition(BleConnectionState.Event.CLOSED)
            if (!transition(BleConnectionState.Event.CONNECT)) {
                log("Conexão indisponível no estado atual. Desconecte e tente novamente.")
                updateReconnectButton()
                return
            }
            connectedName = foundNames[address]
            updateWatchSummary()
            log("Conectando para descobrir serviços: " + address)
            val bond = when (device.bondState) {
                BluetoothDevice.BOND_BONDED -> "vinculado ao Android"
                BluetoothDevice.BOND_BONDING -> "vínculo em andamento"
                else -> "sem vínculo Bluetooth"
            }
            log("Estado de vínculo: $bond. Conexão GATT não confirma autenticação do aplicativo.")
            val connection = GattTransport.connect(context, device, gattCallback)
            gatt = connection
            updateReconnectButton()
            if (connection == null) {
                transition(BleConnectionState.Event.CLOSED)
                log("Não foi possível iniciar a conexão GATT.")
                scheduleReconnect()
                updateReconnectButton()
                return
            }
            timeouts.start(BleTimeouts.Kind.CONNECTION, 20_000) {
                if (gatt === connection) {
                    log("Tempo limite de 20 segundos. Serviços não confirmados.")
                    resetSession()
                    gatt = null
                    transition(BleConnectionState.Event.CLOSED)
                    try { connection.disconnect(); closeGatt(connection) } catch (_: SecurityException) { closeGatt(connection) }
                    scheduleReconnect()
                    updateReconnectButton()
                }
            }
        } catch (_: SecurityException) {
            resetSession()
            closeGatt(gatt)
            gatt = null
            transition(BleConnectionState.Event.CLOSED)
            log("Permissão de conexão insuficiente.")
            updateReconnectButton()
        }
    }


    init {
        confirmedAddress = localData { lastPair() }
        confirmedAddress?.let(reconnectPolicy::selected)
        ContextCompat.registerReceiver(context, bluetoothStateReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true
        publish()
    }
    private fun publish() {
        if (closed) return
        val ready = connectionState.state == BleConnectionState.State.READY
        val address = reconnectPolicy.address()
        mutableState.value = Snapshot(
            epoch,connectionState.state,status(),connectedName ?: "XWatch XS-1",idoBattery?.percent ?: standardBattery ?: idoInfo?.batteryPercent,
            lastUpdate,homeSummary(),healthSummary(),technicalSummary(),
            settingsMessage,controlMessage,healthMessage,signalMessage,
            foundNames.map { (id,name) -> Device(id,name,foundRssi[id] ?: 0,id in advertisedIdo) },scanning,
            reconnectPolicy.available(scanning,connectionState.state == BleConnectionState.State.DISCONNECTED,
                address != null && (found.containsKey(address) || address == confirmedAddress),bluetoothAvailable()),
            idoChannels,idoBulkChannel,ready && readQueue.isNotEmpty(),ready && vendorReadQueue.isNotEmpty(),
            ready && idoChannels && entrySession.canStart(IdoEntryProtocol.Command.BIND),
            ready && idoChannels && (entrySession.canStart(IdoEntryProtocol.Command.UNBIND) || (currentAddress!=null && currentAddress==confirmedAddress && entrySession.canStartRememberedUnbind())),
            ready && idoChannels && (entrySession.canStart(IdoEntryProtocol.Command.SET_TIME) || (currentAddress!=null && currentAddress==confirmedAddress && entrySession.canStartRememberedTime())),
            ready && entrySession.binding == IdoEntrySession.Binding.ACK_OBSERVED,
            ready && idoChannels && IdoSettingsProtocol.Kind.WAKE !in attemptedSettings,
            ready && idoChannels && (IdoDeviceInfo.BULK_NOTIFY in idoSubscribed || IdoSettingsProtocol.Kind.HEART_RATE !in attemptedSettings),lostConnectionAlert,
            currentAddress ?: confirmedAddress,report.toList(),background,
            idoLive,idoBattery,syncPlan!=null||healthPipeline!=null,if(healthPipeline!=null)healthMessage else syncProgress,
            (currentAddress ?: confirmedAddress)?.let { companionPrefs.getLong("last_sync_$it",0) } ?: lastSync,
            currentAddress!=null && currentAddress==confirmedAddress
        )
    }
    fun setActive(value: Boolean) {
        val changed = active != value
        active = value
        if (!active) cancelRetry()
        else if(changed && retryTask==null) scheduleReconnect()
        publish()
    }
    fun setBackground(value: Boolean) { background = value; if (value) setActive(true) else publish() }
    fun reconnect() { if (state.value.reconnect) reconnectPolicy.address()?.let { inspect(it) } }
    private inline fun withReady(expected: Long, action: (BluetoothGatt) -> Unit) {
        val connection = gatt ?: return
        if (!closed && epoch == expected && syncPlan==null && connectionState.state == BleConnectionState.State.READY) action(connection)
    }
    fun startSync(expected:Long) = withReady(expected) { connection -> startRefresh(connection,true) }
    private fun startRefresh(connection:BluetoothGatt,full:Boolean) {
        val time=full && currentAddress!=null && currentAddress==confirmedAddress && entrySession.canStartRememberedTime()
        val plan=CompanionSyncPlan(time,full && idoBulkChannel,idoChannels)
        syncPlan=plan
        runSyncStep(connection,plan)
    }
    private fun runSyncStep(connection:BluetoothGatt,plan:CompanionSyncPlan) {
        if(gatt!==connection || syncPlan!==plan || idoActive || connectionState.state!=BleConnectionState.State.READY)return
        syncProgress=plan.progress
        publish()
        val step=plan.current ?: return
        if(step==CompanionSyncPlan.Step.STANDARD_BATTERY) {
            val battery=readQueue.firstOrNull{it.uuid.toString()=="00002a19-0000-1000-8000-00805f9b34fb"}
            if(battery==null){advanceSync(plan,false);return}
            syncBatteryReadOk=false
            if(!transition(BleConnectionState.Event.READ)){advanceSync(plan,false);return}
            vendorReadActive=false;readRequested=true;readSequence.start(listOf(battery));readNext(connection)
            return
        }
        when(step) {
            CompanionSyncPlan.Step.BATTERY -> { idoSelectedQuery=IdoQueries.Query.BATTERY; if(idoSelectedQuery !in timedOutQueries)startIdo(connection) }
            CompanionSyncPlan.Step.INFO -> { idoSelectedQuery=IdoQueries.Query.DEVICE_INFO; if(idoSelectedQuery !in timedOutQueries)startIdo(connection) }
            CompanionSyncPlan.Step.TIME -> startEntry(connection,IdoEntryProtocol.Command.SET_TIME,true)
            CompanionSyncPlan.Step.ACTIVITY -> { idoSelectedQuery=IdoQueries.Query.LIVE_DATA; if(idoSelectedQuery !in timedOutQueries)startIdo(connection) }
            CompanionSyncPlan.Step.HISTORY -> startHealthProbe(connection,HealthV3Pipeline.supported)
            else -> Unit
        }
        if(!idoActive && syncPlan===plan && plan.current==step) advanceSync(plan,false)
    }
    fun autoSync(enabled:Boolean) {
        companionPrefs.edit().putBoolean("full_sync_on_connect",enabled)
            .remove("sync_on_connect").remove("time_on_connect").apply()
        publish()
    }
    fun resetHealthOffsets(expected:Long) = withReady(expected) {
        val address=currentAddress ?: return@withReady
        if(localData { resetOffsets(address);true }==true){healthMessage="Histórico preparado para nova leitura";publish()}
    }
    fun query(expected: Long, query: IdoQueries.Query) = withReady(expected) {
        if(query in timedOutQueries)log("Consulta sem resposta anterior; reconecte para evitar resposta tardia.")
        else if (idoActive) {
            log("Consulta não iniciada: canal IDO ocupado.")
        } else if (!idoChannels) {
            log("Consulta não iniciada: canais IDO indisponíveis nesta conexão.")
        } else {
            val previousQuery = idoSelectedQuery
            idoSelectedQuery = query
            startIdo(it)
            if (idoActive) {
                if (query == IdoQueries.Query.FEATURES || query == IdoQueries.Query.EXTENDED_FEATURES) {
                    // Uma nova tentativa não pode parecer concluída por uma resposta antiga.
                    if (query == IdoQueries.Query.FEATURES) faceFeaturesHex = null
                    else faceExtendedHex = null
                    faceQueriesRequested.add(query)
                }
            } else {
                idoSelectedQuery = previousQuery
                log("Consulta não iniciada: transporte IDO não ficou disponível.")
            }
        }
    }
    fun entry(expected: Long, command: IdoEntryProtocol.Command) = withReady(expected) { startEntry(it,command, command in setOf(IdoEntryProtocol.Command.SET_TIME,IdoEntryProtocol.Command.UNBIND) && currentAddress!=null && currentAddress==confirmedAddress) }
    fun setting(expected: Long, request: IdoSettingsProtocol.Request) = withReady(expected) { startSetting(it,request) }
    fun control(expected: Long, packet: ByteArray) = withReady(expected) { startControl(packet) }
    fun probe(expected: Long) = withReady(expected) { startHealthProbe(it) }
    fun syncHealth(expected:Long,types:List<IdoHealthV3.Type>) = withReady(expected) { startHealthProbe(it,types) }
    fun notification(expected:Long,type:Int,title:String,text:String,test:Boolean):Boolean {
        if(!test)return false // Direct APK: no forwarding of other apps’ notifications.
        val connection=gatt ?: return false
        val now=android.os.SystemClock.elapsedRealtime()
        if(epoch!=expected || !active || !idoChannels || idoActive || connectionState.state!=BleConnectionState.State.READY ||
            (lastNotificationAt!=0L && now-lastNotificationAt<2000))return false
        lastNotificationAt=now
        notificationExchange=IdoNotifications.Exchange(IdoNotifications.message(type,title,text),test)
        controlMessage="Notificação experimental em andamento."
        startIdo(connection)
        return true
    }
    fun confirmNotificationTest():Boolean {
        val address=currentAddress ?: return false
        if(address!=confirmedAddress || address!=testAckAddress || connectionState.state!=BleConnectionState.State.READY)return false
        companionPrefs.edit().putBoolean("notification_verified",true).putString("notification_verified_address",address).apply()
        return true
    }
    private fun sendNotificationChunk(connection:BluetoothGatt,exchange:IdoNotifications.Exchange){
        val packet=exchange.packet ?: return
        sendExtraChunk(connection,packet,!exchange.test)
    }
    private fun nextNotificationChunk(connection:BluetoothGatt,exchange:IdoNotifications.Exchange){
        if(exchange.done){
            if(exchange.test)testAckAddress=currentAddress
            finishIdo("Notificação: ACK por chunk observado. Confira o efeito no relógio.")
        }else{
            handler.postDelayed({if(idoActive && gatt===connection && notificationExchange===exchange)sendNotificationChunk(connection,exchange)},25)
        }
    }
    fun remember(expected: Long) = withReady(expected) {
        if (!idoChannels) return@withReady
        val address = currentAddress ?: return@withReady
        if (localData { confirmPair(address); true } == true) {
            confirmedAddress = address
            autoReconnect.arm(companionPrefs.getBoolean("auto_reconnect",false))
            publish()
        }
    }
    fun confirmScreen(expected: Long) = withReady(expected) {
        if (entrySession.confirmScreen()) {
            remember(expected)
            entryLog("Usuário confirmou saída física da tela QR nesta sessão.")
        }
    }
    fun autoReconnect(enabled: Boolean) {
        companionPrefs.edit().putBoolean("auto_reconnect",enabled).apply()
        cancelRetry()
        autoReconnect.arm(enabled && currentAddress != null && currentAddress == confirmedAddress)
        publish()
    }
    fun alert(enabled: Boolean) { lostConnectionAlert = enabled; publish() }
    fun read(expected: Long, vendor: Boolean) = withReady(expected) { connection ->
        val queue = if (vendor) vendorReadQueue else readQueue
        if (queue.isEmpty()) return@withReady
        vendorReadActive = vendor
        if (!transition(BleConnectionState.Event.READ)) { vendorReadActive = false; return@withReady }
        readRequested = true
        readSequence.start(queue)
        log(if (vendor) "Iniciada leitura exploratória autorizada; nenhuma escrita GATT." else "Leitura autorizada apenas para características padronizadas.")
        readNext(connection)
    }
    fun signal(expected: Long) = withReady(expected) { connection ->
        try {
            if (!transition(BleConnectionState.Event.READ)) return@withReady
            signalPending = true
            if (!connection.readRemoteRssi()) {
                signalPending = false
                transition(BleConnectionState.Event.FINISH_READ)
            } else timeouts.start(BleTimeouts.Kind.READ,8_000) { log("Tempo limite na medição de sinal."); abortTimedOutSession() }
        } catch (_: SecurityException) {
            signalPending = false
            transition(BleConnectionState.Event.FINISH_READ)
            log("Permissão Bluetooth revogada durante medição de sinal.")
        }
    }
    fun close() {
        if (closed) return
        closed = true
        cancelRetry()
        autoReconnect.cancel()
        if (receiverRegistered) { context.unregisterReceiver(bluetoothStateReceiver); receiverRegistered = false }
        stopScan()
        resetSession()
        timeouts.cancelAll()
        val connection = gatt
        gatt = null
        try { connection?.disconnect() } catch (_: SecurityException) {} finally { closeGatt(connection) }
        if (storeOpened) store.close()
        handler.removeCallbacksAndMessages(null)
    }
}


