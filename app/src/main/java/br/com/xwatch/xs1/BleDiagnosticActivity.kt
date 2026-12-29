package br.com.xwatch.xs1

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import java.util.UUID
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import java.io.File
import org.json.JSONObject
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import android.media.AudioManager
import android.media.ToneGenerator
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import java.util.Date
import java.util.Locale
import java.text.SimpleDateFormat

class BleDiagnosticActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { CompanionStore(applicationContext) }
    private var storeOpened = false
    private var confirmedAddress: String? = null
    private var currentAddress: String? = null
    private var historyView: TextView? = null
    private val autoReconnect = AutoReconnect()
    private var foreground = false
    private var retryTask: Runnable? = null
    private val companionPrefs by lazy { getSharedPreferences("companion", MODE_PRIVATE) }
    private fun <T> localData(block: CompanionStore.() -> T): T? = try {
        storeOpened = true
        store.block()
    } catch (_: Exception) {
        log("Banco local indisponível; dados desta operação não persistidos.")
        null
    }
    private fun renderHistory() {
        val address = currentAddress ?: confirmedAddress
        val history = address?.let { localData { snapshots(it) } }.orEmpty()
        historyView?.text = if (history.isEmpty()) "Nenhuma consulta instantânea salva."
        else history.joinToString("\n") { row ->
            val whenText = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(row.capturedAt))
            "$whenText  •  ${row.steps} passos  •  ${row.meters} m  •  ${row.heartRate?.let { "$it bpm" } ?: "FC —"}"
        }
    }
    private fun cancelRetry() {
        retryTask?.let(handler::removeCallbacks)
        retryTask = null
    }
    private fun scheduleReconnect() {
        cancelRetry()
        val address = confirmedAddress ?: return
        if (!foreground || !companionPrefs.getBoolean("auto_reconnect",false) || scanning ||
            connectionState.state != BleConnectionState.State.DISCONNECTED || !bluetoothAvailable()) return
        val delay = autoReconnect.nextDelay() ?: return
        val task = Runnable {
            retryTask = null
            if (foreground && !scanning && bluetoothAvailable() &&
                connectionState.state == BleConnectionState.State.DISCONNECTED && confirmedAddress == address) {
                inspect(address, automatic = true)
            }
        }
        retryTask = task
        handler.postDelayed(task, delay)
        log("Reconexão programada em ${delay/1000}s.")
    }
    private var controlPacket: ByteArray? = null
    private var controlResult: TextView? = null
    private var healthProbe: IdoHealthV3.Receiver? = null
    private var healthSequence: Int? = null
    private var healthChunks: List<ByteArray> = emptyList()
    private var healthWritten = 0
    private var healthTotal: Long? = null
    private var healthProbeStatus: TextView? = null
    private val timeouts = BleTimeouts({ task, delay -> handler.postDelayed(task, delay) }, { handler.removeCallbacks(it) })
    private val found = linkedMapOf<String, BluetoothDevice>()
    private val foundNames = mutableMapOf<String, String>()
    private val advertisedIdo = mutableSetOf<String>()
    private val advertisedCompanyIds = mutableMapOf<String, Set<Int>>()
    private val foundButtons = mutableMapOf<String, Button>()
    private val report = mutableListOf<String>()
    private val maxReportEntries = 500
    private val maxDevices = 100
    private lateinit var output: TextView
    private lateinit var statusText: TextView
    private lateinit var advancedTools: LinearLayout
    private lateinit var diagnosticsPanel: LinearLayout
    private lateinit var connectionActions: LinearLayout
    private lateinit var emptyDevices: TextView
    private lateinit var devices: LinearLayout
    private lateinit var scanButton: Button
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
    private val pendingBleAction = PendingBleAction()
    private lateinit var reconnectButton: Button
    private var readRequested = false
    private val readSequence = GattReadSequence<BluetoothGattCharacteristic>()
    private var readQueue = emptyList<BluetoothGattCharacteristic>()
    private lateinit var readButton: Button
    private lateinit var signalButton: Button
    private lateinit var vendorReadButton: Button
    private var idoActive = false
    private var idoPhase = 0
    private var idoConnection: BluetoothGatt? = null
    private var idoButton: Button? = null
    private var idoSelectedQuery = IdoQueries.Query.DEVICE_INFO
    private val idoCccd = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val idoSubscribed = mutableSetOf<String>()
    private var idoPendingNotify: String? = null
    private var idoExchange: IdoQueryExchange? = null
    private var settingRequest: IdoSettingsProtocol.Request? = null
    private var settingExchange: IdoSettingsProtocol.Exchange? = null
    private var settingSequence = 0
    private val attemptedSettings = mutableSetOf<IdoSettingsProtocol.Kind>()
    private var wakeButton: Button? = null
    private var hrButton: Button? = null
    private var quickTime: Button? = null
    private var quickRefresh: Button? = null
    private var healthRefresh: Button? = null
    private var homeMetrics: TextView? = null
    private var healthMetrics: TextView? = null
    private var settingsResult: TextView? = null
    private var wallpaperPreview: android.widget.ImageView? = null
    private var wallpaperLabel: TextView? = null
    private var connectedName: String? = null
    private var entryCommand: IdoEntryProtocol.Command? = null
    private var entryExchange: IdoEntryExchange? = null
    private var entrySession = IdoEntrySession()
    private var bindButton: Button? = null
    private var unbindButton: Button? = null
    private var confirmScreenButton: Button? = null
    private var setTimeButton: Button? = null
    private fun idoOperationLabel() = if (healthProbe != null) "Consulta de tamanhos v3" else if (controlPacket != null) "Controle do dispositivo" else settingRequest?.kind?.label ?: entryCommand?.label ?: idoSelectedQuery.label
    private fun entryLog(message: String) {
        android.util.Log.i("XWatchIdoEntry", message)
        log(message)
    }
    private lateinit var watchSummary: TextView
    private var standardBattery: Int? = null
    private var idoInfo: IdoDeviceInfo.Info? = null
    private var idoBattery: IdoQueries.Battery? = null
    private var idoLive: IdoQueries.LiveData? = null
    private var idoChannels = false
    private var idoBulkChannel = false

    private fun updateWatchSummary() {
        homeMetrics?.text = buildString {
            append(connectedName ?: "XWatch Prisma XS-1")
            append("\n" + (idoBattery?.let { "${it.summary()} (IDO, experimental)" } ?: standardBattery?.let { "$it% (GATT); tensão não consultada" } ?: "Bateria ainda não consultada"))
            append("\n" + (idoLive?.let { "${it.summary()} (instantâneo, experimental)" } ?: "Atividade ainda não consultada"))
        }
        healthMetrics?.text = idoLive?.let {
            "${it.steps} passos\n${it.meters} m percorridos\nÚltima FC: ${it.lastHeartRate?.let { hr -> "$hr bpm" } ?: "indisponível"}"
        } ?: "Passos: —\nDistância: —\nÚltima FC: —"
        if (!::watchSummary.isInitialized) return
        watchSummary.text = buildString {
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
            append("\nEvidências limitadas à sessão atual.")
        }
    }

    private val idoTimeout = Runnable {
        val phase = if (idoPhase == 1) "habilitação das notificações" else "confirmação ATT e resposta"
        val message = "Tempo limite IDO ${idoOperationLabel()}: aguardando $phase. Reconecte para evitar callbacks tardios."
        if (entryCommand != null || settingRequest != null) entryLog(message) else log(message)
        val wasSetting = settingRequest != null
        val wasHealth = healthProbe != null
        val wasControl = controlPacket != null
        abortTimedOutSession()
        if(wasHealth) healthProbeStatus?.text = "Tempo limite; nenhum offset foi alterado."
        if(wasControl) controlResult?.text = "Tempo limite; efeito não confirmado."
        if (wasSetting) settingsResult?.text = message
    }

    private fun abortTimedOutSession() {
        val connection = gatt ?: return
        resetSession()
        gatt = null
        transition(BleConnectionState.Event.CLOSED)
        try { connection.disconnect() } catch (_: SecurityException) { }
        finally { closeGatt(connection) }
        updateReconnectButton()
    }

    private fun finishIdo(message: String, receivedEntryReply: Boolean = false) {
        handler.removeCallbacks(idoTimeout)
        if (!idoActive) return
        idoActive = false
        idoPhase = 0
        idoConnection = null
        idoPendingNotify = null
        idoExchange = null
        entryExchange = null
        val wasEntry = entryCommand != null || settingRequest != null || healthProbe != null || controlPacket != null
        if (healthProbe != null) healthProbeStatus?.text = message
        if (controlPacket != null) controlResult?.text = message
        controlPacket = null
        healthProbe = null
        healthSequence = null
        healthChunks = emptyList()
        healthWritten = 0
        healthTotal = null
        settingRequest?.let { request ->
            settingsResult?.text = message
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
        val connection = gatt
        if (connection == null || !idoChannels || idoActive || connectionState.state != BleConnectionState.State.READY) {
            controlResult?.text = "Conecte o relógio e aguarde a operação atual."
            return
        }
        controlPacket = packet
        controlResult?.text = "Enviando comando de referência..."
        startIdo(connection)
    }

    private fun startHealthProbe(connection: BluetoothGatt) {
        if (gatt !== connection || !idoChannels || !idoBulkChannel || idoActive ||
            connectionState.state != BleConnectionState.State.READY) return
        val address = currentAddress ?: return
        val offsets = localData { offsets(address) } ?: run {
            healthProbeStatus?.text = "Banco local indisponível; consulta cancelada."
            return
        }
        val sequence = ++settingSequence and 65535
        healthSequence = sequence
        healthProbe = IdoHealthV3.Receiver()
        healthChunks = IdoHealthV3.chunks(IdoHealthV3.sizes(sequence,offsets))
        healthWritten = 0
        healthTotal = null
        healthProbeStatus?.text = "Consultando tamanho; nenhum registro ou offset será alterado."
        startIdo(connection)
    }

    private fun sendExtraChunk(connection: BluetoothGatt, packet: ByteArray) {
        val target = connection.getService(UUID.fromString(IdoDeviceInfo.SERVICE))
            ?.getCharacteristic(UUID.fromString(IdoDeviceInfo.WRITE))
        if (target == null) { finishIdo("Canal de envio indisponível."); return }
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
            if (!started) { finishIdo("Escrita não iniciada."); abortTimedOutSession() }
            else entryLog("Controle TX 0AF6: ${IdoQueries.hex(packet)}")
        } catch (_: SecurityException) {
            finishIdo("Permissão Bluetooth revogada.")
            abortTimedOutSession()
        }
    }

    private fun finishHealthIfReady() {
        val total = healthTotal ?: return
        if (healthWritten != healthChunks.size) return
        finishIdo("Tamanho v3 informado: $total bytes. Dados não baixados; nenhum offset alterado.")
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
            !attemptedSettings.add(request.kind)) return
        settingRequest = request
        currentAddress?.let { address -> localData { recordSetting(address, request, "Solicitado; envio não confirmado") } }
        settingsResult?.text = "Aguardando resposta do relógio"
        startIdo(connection)
    }

    private fun onIdoWrite(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
        if (!idoActive || idoConnection !== connection || gatt !== connection || idoPhase != 2 ||
            characteristic.service.uuid.toString() != IdoDeviceInfo.SERVICE ||
            characteristic.uuid.toString() != IdoDeviceInfo.WRITE) return
        if (status != BluetoothGatt.GATT_SUCCESS) {
            val wasSetting = settingRequest != null || controlPacket != null || healthProbe != null
            finishIdo("Falha na escrita IDO: $status")
            if (wasSetting) abortTimedOutSession()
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
            } else finishHealthIfReady()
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
            entryExchange?.acknowledge()?.let(::acceptEntryReply)
        } else {
            log("IDO TX confirmado pelo Android.")
            idoExchange?.acknowledge()?.let(::acceptIdoReply)
        }
    }

    private fun onIdoNotification(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        if (!idoActive || idoConnection !== connection || gatt !== connection || idoPhase != 2 ||
            characteristic.service.uuid.toString() != IdoDeviceInfo.SERVICE) return
        val channel = characteristic.uuid.toString()
        if (channel !in idoSubscribed) return
        if (controlPacket != null) {
            entryLog("Controle RX ${channel.substring(4,8)}: ${value.size} bytes; resposta não homologada.")
            return
        }
        healthProbe?.let { receiver ->
            if (channel != IdoDeviceInfo.BULK_NOTIFY || value.isEmpty() || value[0] != 0x33.toByte()) return
            try {
                val complete = receiver.feed(value) ?: return
                val seq = healthSequence ?: return
                val header = IdoHealthV3.validate(complete)
                if (header != IdoHealthV3.Header(5,seq)) {
                    entryLog("Saúde RX ignorado: comando ou sequência diferente.")
                    return
                }
                healthTotal = IdoHealthV3.total(complete,seq)
                entryLog("Saúde RX 0AF2: tamanho e CRC válidos; ${complete.size} bytes.")
                finishHealthIfReady()
            } catch (_: IllegalArgumentException) {
                finishIdo("Resposta v3 incompatível ou incompleta; nenhum offset alterado.")
                abortTimedOutSession()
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
            return
        }
        log("IDO RX ${channel.substring(4, 8)}: ${IdoQueries.hex(value)}")
        idoExchange?.notification(channel, value)?.let(::acceptIdoReply)
    }

    private fun acceptIdoReply(reply: IdoQueries.Reply) {
        reply.deviceInfo?.let { idoInfo = it }
        reply.battery?.let { idoBattery = it }
        reply.liveData?.let { data ->
            idoLive = data
            currentAddress?.let { address -> localData { saveSnapshot(address, System.currentTimeMillis(), data) } }
            renderHistory()
        }
        updateWatchSummary()
        finishIdo("${reply.summary()} (interpretação experimental, não confirmada para XS-1).")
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
        finishIdo(message, receivedEntryReply = true)
        if (reply.command == IdoEntryProtocol.Command.UNBIND && reply.matchesObservedAck) {
            currentAddress?.let { address -> localData { forgetPair(address) } }
            confirmedAddress = null
            autoReconnect.cancel()
            cancelRetry()
            abortTimedOutSession()
        }
    }

    private fun startEntry(connection: BluetoothGatt, command: IdoEntryProtocol.Command) {
        if (idoActive || gatt !== connection || !idoChannels || connectionState.state != BleConnectionState.State.READY ||
            !entrySession.start(command)) return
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
    private lateinit var signalText: TextView
    private var lostConnectionAlert = false
    private lateinit var alertButton: Button


    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun closeGatt(connection: BluetoothGatt?) {
        GattTransport.close(connection)
    }
    private fun clearReadTimeout() { timeouts.cancel(BleTimeouts.Kind.READ) }
    private fun resetSession() {
        clearConnectionTimeout()
        clearReadTimeout()
        handler.removeCallbacks(idoTimeout)
        idoActive = false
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
        controlPacket = null
        healthProbe = null
        healthSequence = null
        healthChunks = emptyList()
        healthWritten = 0
        healthTotal = null
        settingsResult?.text = "Nenhuma configuração confirmada nesta sessão. Para repetir um controle, reconecte o relógio."
        connectedName = null
        idoSubscribed.clear()
        idoChannels = false
        idoBulkChannel = false
        standardBattery = null
        idoInfo = null
        idoBattery = null
        idoLive = null
        updateWatchSummary()
        idoButton?.isEnabled = false
        readRequested = false
        signalPending = false
        readSequence.cancel()
        vendorReadActive = false
        readQueue = emptyList()
        vendorReadQueue = emptyList()
        if (::readButton.isInitialized) readButton.isEnabled = false
        if (::vendorReadButton.isInitialized) vendorReadButton.isEnabled = false
        if (::signalText.isInitialized) signalText.text = "Sinal atual: ainda não medido"
    }

    private fun finishRead(connection: BluetoothGatt) {
        clearReadTimeout()
        readRequested = false
        readSequence.cancel()
        vendorReadActive = false
        if (gatt !== connection) return
        if (transition(BleConnectionState.Event.FINISH_READ)) {
            readButton.isEnabled = readQueue.isNotEmpty()
            if (::vendorReadButton.isInitialized) vendorReadButton.isEnabled = vendorReadQueue.isNotEmpty()
            log("Sessão BLE mantida. Você pode repetir as leituras ou desconectar manualmente.")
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
                updateWatchSummary()
            }
            StandardGattDecoder.decode(id, value)?.let { log(it) }
        }
        if (readSequence.complete(characteristic)) readNext(connection)
    }

    private fun clearConnectionTimeout() {
        timeouts.cancel(BleTimeouts.Kind.CONNECTION)
    }
    private val adapter get() = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private fun log(message: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        if (report.size >= maxReportEntries) report.removeAt(0)
        report.add("$message | $timestamp")
        if (::output.isInitialized) output.text = report.takeLast(80).joinToString("\n")
        refreshConnectionStatus()
    }

    private fun refreshConnectionStatus() {
        if (!::statusText.isInitialized) return
        statusText.text = when {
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
        val ready = connectionState.state == BleConnectionState.State.READY
        if (::readButton.isInitialized) readButton.isEnabled = ready && readQueue.isNotEmpty()
        if (::vendorReadButton.isInitialized) vendorReadButton.isEnabled = ready && vendorReadQueue.isNotEmpty()
        idoButton?.isEnabled = ready && idoChannels
        bindButton?.isEnabled = ready && idoChannels && entrySession.canStart(IdoEntryProtocol.Command.BIND)
        unbindButton?.isEnabled = ready && idoChannels && entrySession.canStart(IdoEntryProtocol.Command.UNBIND)
        setTimeButton?.isEnabled = ready && idoChannels && entrySession.canStart(IdoEntryProtocol.Command.SET_TIME)
        confirmScreenButton?.isEnabled = ready && entrySession.binding == IdoEntrySession.Binding.ACK_OBSERVED
        quickTime?.isEnabled = setTimeButton?.isEnabled == true
        quickRefresh?.isEnabled = ready && idoChannels
        healthRefresh?.isEnabled = ready && idoChannels
        wakeButton?.isEnabled = ready && idoChannels && IdoSettingsProtocol.Kind.WAKE !in attemptedSettings
        hrButton?.isEnabled = ready && idoChannels && IdoSettingsProtocol.Kind.HEART_RATE !in attemptedSettings
        if (::signalButton.isInitialized) signalButton.isEnabled = ready
        if (::connectionActions.isInitialized) {
            connectionActions.visibility = if (connectionState.state == BleConnectionState.State.DISCONNECTED) android.view.View.GONE else android.view.View.VISIBLE
        }
    }

    private fun transition(event: BleConnectionState.Event): Boolean {
        val changed = connectionState.dispatch(event)
        if (changed) refreshConnectionStatus()
        return changed
    }

    private var scannerCallback: ScanCallback? = null
    private fun createScanCallback(generation: Int) = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            runOnUiThread {
                if (!scanning || generation != scanGeneration) return@runOnUiThread
                val address = try { result.device.address } catch (_: SecurityException) {
                    log("Permissão Bluetooth revogada durante a busca.")
                    stopScan()
                    return@runOnUiThread
                }
                result.scanRecord?.manufacturerSpecificData?.let { data ->
                    advertisedCompanyIds[address] = (0 until data.size()).map { data.keyAt(it) }.toSet()
                }
                if (result.scanRecord?.serviceUuids?.any { it.uuid.toString() == IdoDeviceInfo.SERVICE } == true) advertisedIdo.add(address)
                val advertisedName = result.scanRecord?.deviceName
                    ?.take(64)?.replace(Regex("[\\p{Cntrl}]"), "?")?.takeIf { it.isNotBlank() }
                if (!found.containsKey(address)) {
                    if (found.size >= maxDevices) return@runOnUiThread
                    found[address] = result.device
                    val name = advertisedName ?: "Sem nome"
                    foundNames[address] = name
                    log("Encontrado: " + name + " | " + address + " | RSSI " + result.rssi)
                    emptyDevices.visibility = android.view.View.GONE
                    val button = Button(this@BleDiagnosticActivity).apply {
                        text = name + "  •  " + result.rssi + " dBm\nToque para conectar"
                        setOnClickListener { inspect(address) }
                        textSize = 14f
                        isAllCaps = false
                        minHeight = dp(64)
                        setTextColor(Color.rgb(19, 43, 60))
                        background = GradientDrawable().apply {
                            setColor(Color.WHITE)
                            cornerRadius = dp(12).toFloat()
                            setStroke(dp(1), Color.rgb(211, 223, 229))
                        }
                    }
                    foundButtons[address] = button
                    devices.addView(button, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
                } else if (advertisedName != null && advertisedName != foundNames[address]) {
                    foundNames[address] = advertisedName
                    log("Encontrado: " + advertisedName + " | " + address + " | RSSI " + result.rssi)
                }
                foundButtons[address]?.text = foundNames[address] + "  •  " + result.rssi + " dBm" +
                    (if (address in advertisedIdo) "\nServiço IDO anunciado" else "") + "\nToque para conectar"
            }
        }
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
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
                    signalText.text = "Sinal atual: $rssi dBm"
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
                        if (shouldAlert && !isFinishing && !isDestroyed) {
                            try {
                                ToneGenerator(AudioManager.STREAM_ALARM, 90).also { tone ->
                                    tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1200)
                                    handler.postDelayed({ tone.release() }, 1500)
                                }
                                AlertDialog.Builder(this@BleDiagnosticActivity)
                                    .setTitle("Relógio desconectado")
                                    .setMessage("A conexão BLE foi perdida. Código: $status")
                                    .setPositiveButton("Entendi", null).show()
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
                    readButton.isEnabled = readQueue.isNotEmpty()
                    vendorReadQueue = connection.services.filter { !GattServiceClassifier.isKnownStandard(it.uuid) }.flatMap { it.characteristics }
                        .filter { it.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0 }
                        .take(8)
                    vendorReadButton.isEnabled = vendorReadQueue.isNotEmpty()
                    val idoService = connection.getService(UUID.fromString(IdoDeviceInfo.SERVICE))
                    val normalWrite = idoService?.getCharacteristic(UUID.fromString(IdoDeviceInfo.WRITE))
                    val bulkWrite = idoService?.getCharacteristic(UUID.fromString(IdoDeviceInfo.BULK_WRITE))
                    idoChannels = normalWrite != null && normalWrite.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0 &&
                        notifyCharacteristic(connection, IdoDeviceInfo.NOTIFY) != null
                    idoBulkChannel = bulkWrite != null && bulkWrite.properties and
                        (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0 &&
                        notifyCharacteristic(connection, IdoDeviceInfo.BULK_NOTIFY) != null
                    updateWatchSummary()
                    if (idoChannels) autoReconnect.ready()
                    if (idoChannels && currentAddress != null && currentAddress == confirmedAddress &&
                        companionPrefs.getBoolean("sync_on_connect",false)) {
                        handler.post {
                            if (gatt === connection && connectionState.state == BleConnectionState.State.READY && !idoActive) {
                                idoSelectedQuery = IdoQueries.Query.LIVE_DATA
                                startIdo(connection)
                            }
                        }
                    }
                    if (idoChannels) log("Perfil IDO candidato identificado por serviço e propriedades GATT; modelo e chipset não confirmados.")
                    refreshConnectionStatus()
                    log("Leituras proprietárias disponíveis sob autorização: ${vendorReadQueue.size}.")
                    log("Leituras padronizadas disponíveis: " + readQueue.size + ". Use o botão para autorizar.")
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        confirmedAddress = localData { lastPair() }
        confirmedAddress?.let(reconnectPolicy::selected)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(24))
            setBackgroundColor(Color.rgb(247, 249, 252))
        }
        fun addSpace(height: Int) { root.addView(TextView(this).apply { minHeight = dp(height) }) }
        fun styleButton(button: Button, primary: Boolean = false) {
            button.isAllCaps = false
            button.textSize = 15f
            button.setTextColor(if (primary) Color.WHITE else Color.rgb(23, 55, 75))
            button.background = GradientDrawable().apply {
                setColor(if (primary) Color.rgb(0, 111, 122) else Color.WHITE)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.rgb(211, 223, 229))
            }
            button.minHeight = dp(46)
            button.setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        root.addView(TextView(this).apply {
            text = "XWatch XS-1"
            textSize = 25f
            setTextColor(Color.rgb(19, 43, 60))
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Diagnóstico Bluetooth  •  " + BuildConfig.VERSION_NAME
            textSize = 13f
            setTextColor(Color.GRAY)
        })
        addSpace(14)
        statusText = TextView(this).apply {
            text = "Desconectado. Toque em Buscar relógios para começar."
            textSize = 15f
            setTextColor(Color.rgb(19, 43, 60))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.rgb(227, 242, 241))
                cornerRadius = dp(12).toFloat()
            }
        }
        root.addView(statusText)
        addSpace(12)
        scanButton = Button(this).apply {
            text = "Buscar dispositivos"
            setOnClickListener { startScan() }
        }
        styleButton(scanButton, true)
        root.addView(scanButton)
        val qrButton = Button(this).apply {
            text = "Ler QR Code do relógio"
            setOnClickListener {
                GmsBarcodeScanning.getClient(this@BleDiagnosticActivity).startScan()
                    .addOnSuccessListener { barcode ->
                        val value = barcode.rawValue.orEmpty()
                        if (value.isBlank()) {
                            log("QR Code sem conteúdo de texto reconhecível.")
                        } else {
                            log("QR Code lido. Conteúdo disponível para análise.")
                            AlertDialog.Builder(this@BleDiagnosticActivity)
                                .setTitle("QR Code do XS-1")
                                .setMessage(value.take(4000) + "\n\nO QR Code ainda não foi validado como credencial de conexão Bluetooth.")
                                .setPositiveButton("Fechar", null)
                                .setNeutralButton("Compartilhar resumo") { _, _ ->
                                    val safe = BleReportSanitizer.sanitizeQrContent(value)
                                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, safe)
                                    }, "Compartilhar resumo do QR Code"))
                                }
                                .show()
                        }
                    }
                    .addOnFailureListener { error ->
                        log("Não foi possível ler QR Code: " + (error.localizedMessage ?: "scanner indisponível"))
                    }
            }
        }
        styleButton(qrButton)
        addSpace(8)
        val scanControls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val stopButton = Button(this).apply {
            text = "Parar busca"
            setOnClickListener { stopScan() }
        }
        styleButton(stopButton)
        scanControls.addView(stopButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        val disconnectButton = Button(this).apply {
            text = "Desconectar"
            setOnClickListener { disconnectCurrent() }
        }
        styleButton(disconnectButton)
        scanControls.addView(disconnectButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) })
        root.addView(scanControls)
        addSpace(12)
        root.addView(TextView(this).apply {
            text = "DISPOSITIVOS ENCONTRADOS"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.rgb(70, 94, 105))
        })
        addSpace(8)
        emptyDevices = TextView(this).apply {
            text = "Inicie uma busca para encontrar o XS-1."
            textSize = 14f
            setTextColor(Color.GRAY)
            setPadding(dp(4), dp(10), dp(4), dp(12))
        }
        root.addView(emptyDevices)
        devices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(devices)
        addSpace(14)
        connectionActions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        root.addView(connectionActions)
        connectionActions.addView(TextView(this).apply {
            text = "SESSÃO CONECTADA"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.rgb(70, 94, 105))
        })
        connectionActions.addView(TextView(this).apply { minHeight = dp(8) })
        watchSummary = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.rgb(19, 43, 60))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(12).toFloat()
            }
        }
        connectionActions.addView(watchSummary)
        updateWatchSummary()
        reconnectButton = Button(this).apply {
            text = "Reconectar"
            isEnabled = false
            setOnClickListener {
                val address = reconnectPolicy.address() ?: return@setOnClickListener
                if (!reconnectPolicy.available(scanning,
                        connectionState.state == BleConnectionState.State.DISCONNECTED,
                        (found.containsKey(address) || address == confirmedAddress), bluetoothAvailable())) return@setOnClickListener
                inspect(address)
            }
            styleButton(this)
        }
        root.addView(reconnectButton)
        addSpace(8)
        readButton = Button(this).apply {
            text = "Ler dados básicos"
            isEnabled = false
            setOnClickListener {
                val connection = gatt ?: return@setOnClickListener
                if (readQueue.isEmpty()) return@setOnClickListener
                vendorReadActive = false
                if (!transition(BleConnectionState.Event.READ)) return@setOnClickListener
                readRequested = true
                readSequence.start(readQueue)
                isEnabled = false
                log("Leitura autorizada apenas para características padronizadas.")
                readNext(connection)
            }
            styleButton(this)
        }
        connectionActions.addView(readButton)
        vendorReadButton = Button(this).apply {
            text = "Investigar leituras proprietárias"
            isEnabled = false
            setOnClickListener {
                val connection = gatt ?: return@setOnClickListener
                if (vendorReadQueue.isEmpty() || connectionState.state != BleConnectionState.State.READY) return@setOnClickListener
                AlertDialog.Builder(this@BleDiagnosticActivity)
                    .setTitle("Leitura exploratória")
                    .setMessage("Ler até 8 características proprietárias com propriedade READ. Nenhum comando de escrita será enviado. Alguns dispositivos podem reagir a leituras. Continuar?")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Ler") { _, _ ->
                        if (gatt !== connection || connectionState.state != BleConnectionState.State.READY) return@setPositiveButton
                        vendorReadActive = true
                        if (!transition(BleConnectionState.Event.READ)) {
                            vendorReadActive = false
                            return@setPositiveButton
                        }
                        readRequested = true
                        readSequence.start(vendorReadQueue)
                        readButton.isEnabled = false
                        vendorReadButton.isEnabled = false
                        log("Iniciada leitura exploratória autorizada; nenhuma escrita GATT.")
                        readNext(connection)
                    }.show()
            }
        }
        styleButton(vendorReadButton)
        connectionActions.addView(vendorReadButton)
        idoButton = Button(this).apply {
            text = "Consultar informações IDO (experimental)"
            isEnabled = false
            styleButton(this)
            setOnClickListener {
                val connection = gatt ?: return@setOnClickListener
                if (connectionState.state != BleConnectionState.State.READY) return@setOnClickListener
                val options = IdoQueries.Query.values()
                AlertDialog.Builder(this@BleDiagnosticActivity)
                    .setTitle("Selecionar consulta IDO")
                    .setItems(options.map { "02 %02X - %s".format(it.code, it.label) }.toTypedArray()) { _, index ->
                        val selected = options[index]
                        AlertDialog.Builder(this@BleDiagnosticActivity)
                            .setTitle("Autorizar consulta IDO")
                            .setMessage("Enviar 02 %02X por 0AF6 e receber em 0AF7 ou 0AF2. Consulta informativa experimental, inclui dados de saúde se selecionada. Autorizar?".format(selected.code))
                            .setNegativeButton("Cancelar", null)
                            .setPositiveButton("Consultar") { _, _ ->
                                if (gatt === connection && connectionState.state == BleConnectionState.State.READY) {
                                    idoSelectedQuery = selected
                                    startIdo(connection)
                                }
                            }.show()
                    }
                    .show()
            }
        }
        connectionActions.addView(idoButton)
        fun entryButton(command: IdoEntryProtocol.Command, explanation: String): Button {
            return Button(this).apply {
                text = command.label + " (experimental)"
                isEnabled = false
                styleButton(this)
                setOnClickListener {
                    val connection = gatt ?: return@setOnClickListener
                    if (connectionState.state != BleConnectionState.State.READY || !entrySession.canStart(command)) return@setOnClickListener
                    AlertDialog.Builder(this@BleDiagnosticActivity)
                        .setTitle(command.label)
                        .setMessage(explanation)
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Autorizar") { _, _ -> startEntry(connection, command) }
                        .show()
                }
            }
        }
        bindButton = entryButton(IdoEntryProtocol.Command.BIND,
            "Vincular apenas seu próprio relógio, pelo comando VeryFit de referência. Pode modificar o vínculo e os dados do dispositivo. Confirme qualquer solicitação na tela do relógio. Não há garantia de compatibilidade com o XS-1.")
        connectionActions.addView(bindButton)
        confirmScreenButton = Button(this).apply {
            text = "Confirmar saída do QR Code"
            isEnabled = false
            styleButton(this)
            setOnClickListener {
                val connection = gatt ?: return@setOnClickListener
                AlertDialog.Builder(this@BleDiagnosticActivity)
                    .setTitle("Verificação física")
                    .setMessage("O relógio realmente saiu da tela de QR Code e está exibindo a interface normal? Confirme somente se você observou isso.")
                    .setNegativeButton("Ainda está no QR", null)
                    .setPositiveButton("Sim, observei") { _, _ ->
                        if (gatt === connection && connectionState.state == BleConnectionState.State.READY && entrySession.confirmScreen()) {
                            updateWatchSummary()
                            entryLog("Usuário confirmou saída física da tela QR nesta sessão.")
                            currentAddress?.let { address ->
                                if (localData { confirmPair(address); true } == true) {
                                    confirmedAddress = address
                                    autoReconnect.arm(companionPrefs.getBoolean("auto_reconnect",false))
                                }
                            }
                            refreshConnectionStatus()
                        }
                    }.show()
            }
        }
        connectionActions.addView(confirmScreenButton)
        setTimeButton = entryButton(IdoEntryProtocol.Command.SET_TIME,
            "Enviar a data e a hora locais do Android, no formato VeryFit de referência, após confirmação física do vínculo. O formato conhecido não inclui fuso separado.")
        connectionActions.addView(setTimeButton)
        unbindButton = entryButton(IdoEntryProtocol.Command.UNBIND,
            "Desvincular pode restaurar a tela QR ou causar perda de dados. O comando 04 02 é uma hipótese simétrica do fork, sem captura de sucesso. Use apenas se quiser desfazer este vínculo experimental.")
        connectionActions.addView(unbindButton)
        signalButton = Button(this).apply {
            text = "Medir sinal Bluetooth"
            setOnClickListener {
                val connection = gatt ?: return@setOnClickListener
                if (connectionState.state != BleConnectionState.State.READY) {
                    log("Aguarde a conexão ficar pronta para medir o sinal.")
                    return@setOnClickListener
                }
                try {
                    if (!transition(BleConnectionState.Event.READ)) return@setOnClickListener
                    signalPending = true
                    if (!connection.readRemoteRssi()) {
                        signalPending = false
                        transition(BleConnectionState.Event.FINISH_READ)
                        log("Não foi possível iniciar a medição de sinal.")
                    } else timeouts.start(BleTimeouts.Kind.READ, 8_000) {
                        log("Tempo limite na medição de sinal. Reconecte.")
                        abortTimedOutSession()
                    }
                } catch (_: SecurityException) {
                    signalPending = false
                    transition(BleConnectionState.Event.FINISH_READ)
                    log("Permissão Bluetooth revogada durante medição de sinal.")
                }
            }
        }
        styleButton(signalButton)
        connectionActions.addView(signalButton)
        signalText = TextView(this).apply {
            text = "Sinal atual: ainda não medido"
            textSize = 13f
            setTextColor(Color.rgb(70, 94, 105))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        connectionActions.addView(signalText)
        alertButton = Button(this).apply {
            text = "Alerta de perda de conexão: desligado"
            setOnClickListener {
                lostConnectionAlert = !lostConnectionAlert
                text = if (lostConnectionAlert) "Alerta de perda de conexão: ligado"
                    else "Alerta de perda de conexão: desligado"
                log(if (lostConnectionAlert) "Alerta de perda de conexão ativado."
                    else "Alerta de perda de conexão desativado.")
            }
        }
        styleButton(alertButton)
        connectionActions.addView(alertButton)

        addSpace(18)
        root.addView(TextView(this).apply {
            text = "DIAGNÓSTICO"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.rgb(70, 94, 105))
        })
        addSpace(8)
        diagnosticsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        advancedTools = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        val diagnosticsToggle = Button(this).apply {
            text = "Ver eventos técnicos"
            setOnClickListener {
                diagnosticsPanel.visibility = if (diagnosticsPanel.visibility == android.view.View.GONE)
                    android.view.View.VISIBLE else android.view.View.GONE
                text = if (diagnosticsPanel.visibility == android.view.View.VISIBLE)
                    "Ocultar eventos técnicos" else "Ver eventos técnicos"
            }
        }
        styleButton(diagnosticsToggle)
        root.addView(diagnosticsToggle)
        root.addView(diagnosticsPanel)
        val toolsToggle = Button(this).apply {
            text = "Histórico e ferramentas"
            setOnClickListener {
                advancedTools.visibility = if (advancedTools.visibility == android.view.View.GONE)
                    android.view.View.VISIBLE else android.view.View.GONE
                text = if (advancedTools.visibility == android.view.View.VISIBLE)
                    "Ocultar ferramentas" else "Histórico e ferramentas"
            }
        }
        styleButton(toolsToggle)
        root.addView(toolsToggle)
        root.addView(advancedTools)
        advancedTools.addView(qrButton)
        advancedTools.addView(Button(this).apply {
            text = "Compartilhar relatório"
            setOnClickListener {
                val data = "XWatch XS-1 | " + BuildConfig.VERSION_NAME + "\n" +
                    BleReportSanitizer.sanitize(report.joinToString("\n"))
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, data)
                }, "Exportar diagnóstico"))
            }
            styleButton(this)
        })
        advancedTools.addView(TextView(this).apply { minHeight = dp(10) })
        advancedTools.addView(Button(this).apply {
            text = "Exportar evidências de hardware (JSON)"
            styleButton(this)
            setOnClickListener {
                if (report.isEmpty()) {
                    log("Conecte ao relógio e descubra serviços GATT antes de exportar evidências.")
                    return@setOnClickListener
                }
                val evidence = HardwareInvestigationReport.json(
                    report.joinToString("\n"), BuildConfig.VERSION_NAME, System.currentTimeMillis())
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_TEXT, evidence)
                }, "Compartilhar evidências de investigação"))
            }
        })
        advancedTools.addView(TextView(this).apply { minHeight = dp(10) })
        advancedTools.addView(Button(this).apply {
            text = "Salvar sessão"
            styleButton(this)
            setOnClickListener {
                if (report.isEmpty()) { log("Nenhum evento para salvar."); return@setOnClickListener }
                DiagnosticHistory(this@BleDiagnosticActivity).save(report.joinToString("\n"))
                log("Sessão salva no dispositivo, sem nomes ou endereços Bluetooth.")
            }
        })
        advancedTools.addView(TextView(this).apply { minHeight = dp(10) })
        advancedTools.addView(Button(this).apply {
            text = "Histórico e exportação"
            styleButton(this)
            setOnClickListener { showHistory() }
        })
        advancedTools.addView(TextView(this).apply { minHeight = dp(10) })
        advancedTools.addView(Button(this).apply {
            text = "Analisar captura HCI btsnoop"
            styleButton(this)
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                try { startActivityForResult(intent, 122) }
                catch (_: Exception) { log("Seletor de arquivos indisponível.") }
            }
        })
        advancedTools.addView(TextView(this).apply { minHeight = dp(10) })
        advancedTools.addView(Button(this).apply {
            text = "Importar diagnóstico JSON"
            styleButton(this)
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                }
                try { startActivityForResult(intent, 121) }
                catch (_: Exception) { log("Nenhum aplicativo disponível para escolher o arquivo.") }
            }
        })
        advancedTools.addView(TextView(this).apply { minHeight = dp(10) })
        advancedTools.addView(Button(this).apply {
            text = "Retenção do histórico"
            styleButton(this)
            setOnClickListener {
                val history = DiagnosticHistory(this@BleDiagnosticActivity)
                val limits = intArrayOf(5, 20, 50)
                val selected = limits.indexOf(history.retention())
                AlertDialog.Builder(this@BleDiagnosticActivity).setTitle("Sessões mantidas")
                    .setSingleChoiceItems(arrayOf("5 sessões", "20 sessões", "50 sessões"), selected) { dialog, index ->
                        val limit = limits[index]
                        if (history.all().size > limit) {
                            AlertDialog.Builder(this@BleDiagnosticActivity)
                                .setMessage("A redução excluirá as sessões mais antigas. Continuar?")
                                .setNegativeButton("Cancelar", null)
                                .setPositiveButton("Confirmar") { _, _ -> history.setRetention(limit) }.show()
                        } else history.setRetention(limit)
                        dialog.dismiss()
                    }.setNegativeButton("Cancelar", null).show()
            }
        })
        output = TextView(this).apply {
            text = "Os eventos da conexão aparecerão aqui."
            textSize = 13f
            setTextColor(Color.rgb(40, 60, 70))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.WHITE)
            setTextIsSelectable(true)
        }
        diagnosticsPanel.addView(output)
        // Every page is created once and shares this Activity's GATT/session state.
        // Reparent the existing controls, keeping listeners and callback identities.
        fun move(view: android.view.View?, destination: LinearLayout) {
            if (view == null) return
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            destination.addView(view, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        fun page() = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(20))
        }
        fun heading(target: LinearLayout, title: String) {
            target.addView(TextView(this).apply {
                text = title; textSize = 21f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.rgb(19, 43, 60)); setPadding(0, dp(10), 0, dp(10))
            })
        }
        fun card(target: LinearLayout, title: String, initial: String): TextView {
            heading(target, title)
            return TextView(this).apply {
                text = initial; textSize = 17f; setTextColor(Color.rgb(19, 43, 60))
                setPadding(dp(18), dp(17), dp(18), dp(17))
                background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(16).toFloat() }
                target.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
            }
        }
        fun action(target: LinearLayout, label: String, enabled: Boolean = true, run: () -> Unit): Button =
            Button(this).apply {
                text = label; isEnabled = enabled; styleButton(this)
                setOnClickListener { run() }
                target.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
        fun getData(query: IdoQueries.Query) {
            val connection = gatt ?: return
            if (connectionState.state != BleConnectionState.State.READY || !idoChannels) return
            AlertDialog.Builder(this).setTitle(query.label)
                .setMessage("Consultar dados do relógio conectado?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Consultar") { _, _ ->
                    if (gatt === connection && connectionState.state == BleConnectionState.State.READY) {
                        idoSelectedQuery = query
                        startIdo(connection)
                    }
                }.show()
        }
        val home = page()
        val health = page()
        val faces = page()
        val devicePage = page()
        val advanced = page()
        heading(home, "Meu relógio")
        move(statusText, home)
        homeMetrics = card(home, "Resumo de hoje", "Conecte o relógio para consultar")
        quickRefresh = action(home, "Atualizar dados", false) {
            val choices = arrayOf(IdoQueries.Query.DEVICE_INFO, IdoQueries.Query.BATTERY, IdoQueries.Query.LIVE_DATA)
            AlertDialog.Builder(this).setTitle("Atualizar dados").setItems(choices.map { it.label }.toTypedArray()) { _, index -> getData(choices[index]) }.show()
        }
        quickTime = action(home, "Sincronizar horário", false) { setTimeButton?.performClick() }
        move(reconnectButton, home)
        heading(home, "Conexão")
        move(scanButton, home)
        move(scanControls, home)
        move(emptyDevices, home)
        move(devices, home)
        heading(health, "Atividade instantânea")
        healthMetrics = card(health, "Dados do relógio", "Passos: —\nDistância: —\nÚltima FC: —")
        healthRefresh = action(health, "Consultar atividade", false) { getData(IdoQueries.Query.LIVE_DATA) }
        historyView = card(health, "Consultas instantâneas salvas", "Nenhuma consulta instantânea salva.")
        renderHistory()
        action(health, "Apagar histórico local") {
            val address = currentAddress ?: confirmedAddress
            if (address != null) AlertDialog.Builder(this).setTitle("Apagar histórico deste dispositivo?")
                .setNegativeButton("Cancelar",null).setPositiveButton("Apagar") { _,_ ->
                    localData { clearHistory(address) }
                    renderHistory()
                }.show()
        }
        healthProbeStatus = card(health, "Histórico v3", "Aguardando validação dos formatos do XS-1.")
        action(health, "Consultar tamanho do histórico (experimental)") {
            val connection = gatt
            if (connection != null && connectionState.state == BleConnectionState.State.READY && idoBulkChannel) {
                AlertDialog.Builder(this).setMessage("Consultar apenas o tamanho do histórico v3? Nenhum offset será alterado.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Consultar") { _,_ -> startHealthProbe(connection) }.show()
            } else healthProbeStatus?.text = "Conecte um relógio com canal v3 disponível."
        }
        card(health, "Sono", "Histórico ainda indisponível • depende do sync v3")
        card(health, "SpO₂", "Histórico ainda indisponível • depende do sync v3")
        heading(faces, "Personalize seu relógio")
        wallpaperPreview = WatchfacePreview(this).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            contentDescription = "Prévia de mostrador com hora e métricas simuladas"
            setBackgroundColor(Color.rgb(19, 43, 60))
            faces.addView(this, LinearLayout.LayoutParams(dp(200), dp(200)).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL })
        }
        wallpaperLabel = card(faces, "Prévia local", "Horário e métricas simulados; resolução do XS-1 ainda não confirmada.")
        action(faces,"Proporção da prévia") {
            AlertDialog.Builder(this).setItems(arrayOf("Quadrada (1:1)","Retangular (4:5)","Retangular (3:4)")) { _,which ->
                wallpaperPreview?.let { view ->
                    val height = when(which) { 1 -> 250; 2 -> 267; else -> 200 }
                    view.layoutParams = LinearLayout.LayoutParams(dp(200),dp(height)).apply { gravity=android.view.Gravity.CENTER_HORIZONTAL }
                }
            }.show()
        }
        action(faces,"Cor do relógio") {
            AlertDialog.Builder(this).setItems(arrayOf("Branco","Azul claro","Dourado","Preto")) { _,index ->
                (wallpaperPreview as? WatchfacePreview)?.ink = listOf(Color.WHITE,Color.CYAN,Color.rgb(255,211,110),Color.BLACK)[index]
            }.show()
        }
        action(faces,"Alternar métricas simuladas") {
            (wallpaperPreview as? WatchfacePreview)?.let { it.showMetrics = !it.showMetrics }
        }
        action(faces, "Escolher imagem da galeria") {
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE)
                }, 123)
            } catch (_: Exception) { wallpaperLabel?.text = "Galeria indisponível" }
        }
        heading(faces, "Presets locais")
        listOf("Grafite" to Color.rgb(25, 32, 40), "Oceano" to Color.rgb(0, 84, 112), "Noite violeta" to Color.rgb(58, 33, 92)).forEach { (name, color) ->
            action(faces, name) {
                wallpaperPreview?.setImageDrawable(null)
                wallpaperPreview?.setBackgroundColor(color)
                wallpaperLabel?.text = "$name • prévia local"
            }
        }
        action(faces, "Enviar ao relógio (aguardando protocolo)", false) {}
        card(faces, "Transferência", "Envio desabilitado até confirmar formato, canal e ACK em captura real.")
        heading(devicePage, "Gerenciar relógio")
        move(connectionActions, devicePage)
        move(watchSummary, advanced)
        move(readButton, advanced)
        move(vendorReadButton, advanced)
        move(idoButton, advanced)
        move(signalButton, advanced)
        move(signalText, advanced)
        heading(devicePage, "Conexão")
        action(devicePage, "Reconexão automática") {
            val enabled = companionPrefs.getBoolean("auto_reconnect",false)
            AlertDialog.Builder(this).setTitle("Reconexão com app aberto")
                .setMessage("Até 5 tentativas após perda de conexão. Não realiza bind automático nem funciona em segundo plano.")
                .setNegativeButton("Cancelar",null)
                .setPositiveButton(if(enabled) "Desativar" else "Ativar") { _,_ ->
                    companionPrefs.edit().putBoolean("auto_reconnect",!enabled).apply()
                    cancelRetry()
                    autoReconnect.arm(!enabled && currentAddress != null && currentAddress == confirmedAddress)
                }.show()
        }
        action(devicePage,"Lembrar relógio já vinculado") {
            val address = currentAddress
            val connection = gatt
            if (address != null && connection != null && idoChannels && connectionState.state == BleConnectionState.State.READY) {
                AlertDialog.Builder(this).setTitle("Guardar dispositivo")
                    .setMessage("Confirme que este é seu relógio e que já está vinculado. Salva o endereço para reconexão; não envia bind nem altera a evidência de vínculo da sessão.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Guardar") { _,_ ->
                        if (gatt === connection) {
                            if (localData { confirmPair(address); true } == true) {
                                confirmedAddress = address
                                autoReconnect.arm(companionPrefs.getBoolean("auto_reconnect",false))
                                renderHistory()
                            }
                        }
                    }.show()
            }
        }
        action(devicePage,"Atualizar atividade ao conectar") {
            val enabled=companionPrefs.getBoolean("sync_on_connect",false)
            AlertDialog.Builder(this).setTitle("Consulta automática")
                .setMessage("Consulta atividade instantânea do dispositivo lembrado após a conexão. Não executa bind, setTime nem sync v3.")
                .setNegativeButton("Cancelar",null)
                .setPositiveButton(if(enabled) "Desativar" else "Ativar") { _,_ ->
                    companionPrefs.edit().putBoolean("sync_on_connect",!enabled).apply()
                }.show()
        }
        controlResult = card(devicePage,"Localizar relógio", "Comando de referência; efeito físico ainda não validado no XS-1.")
        action(devicePage,"Encontrar relógio") { startControl(IdoControlProtocol.findWatch(true)) }
        action(devicePage,"Parar localização") { startControl(IdoControlProtocol.findWatch(false)) }
        action(devicePage,"Configurar alarme no slot 1") {
            AlertDialog.Builder(this).setMessage("Pode substituir o primeiro alarme do relógio. Compatibilidade experimental.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Continuar") { _,_ ->
                    android.app.TimePickerDialog(this,{ _,hour,minute -> startControl(IdoControlProtocol.alarm(0,true,hour,minute)) },7,0,true).show()
                }.show()
        }
        card(devicePage,"Notificações do celular", "Pendente: formato de texto e identificação de aplicativos ainda não comprovados.")
        heading(devicePage, "Tela e monitoramento")
        settingsResult = card(devicePage, "Configurações", "Nenhuma configuração confirmada nesta sessão. Para repetir um controle, reconecte o relógio.")
        fun chooseSetting(kind: IdoSettingsProtocol.Kind) {
            val connection = gatt ?: return
            if (connectionState.state != BleConnectionState.State.READY || !idoChannels) return
            fun confirm(enabled: Boolean, interval: Int) {
                AlertDialog.Builder(this).setTitle(kind.label)
                    .setMessage("Aplicar ${if (enabled) "ativado" else "desativado"} no seu relógio? Compatibilidade experimental. FC por canal legado não define intervalo.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Aplicar") { _, _ -> startSetting(connection, IdoSettingsProtocol.Request(kind, enabled, interval)) }.show()
            }
            AlertDialog.Builder(this).setTitle(kind.label).setItems(arrayOf("Ativar", "Desativar")) { _, choice ->
                if (kind == IdoSettingsProtocol.Kind.HEART_RATE && choice == 0 && idoBulkChannel) {
                    val intervals = IdoSettingsProtocol.intervals
                    AlertDialog.Builder(this).setTitle("Intervalo")
                        .setItems(intervals.map { if (it == 255) "Inteligente" else "$it s" }.toTypedArray()) { _, index -> confirm(true, intervals[index]) }.show()
                } else confirm(choice == 0, 300)
            }.show()
        }
        wakeButton = action(devicePage, "Levantar pulso para acender", false) { chooseSetting(IdoSettingsProtocol.Kind.WAKE) }
        hrButton = action(devicePage, "Monitoramento contínuo de FC", false) { chooseSetting(IdoSettingsProtocol.Kind.HEART_RATE) }
        move(alertButton, devicePage)
        heading(advanced, "Diagnóstico Bluetooth")
        move(diagnosticsToggle, advanced)
        move(diagnosticsPanel, advanced)
        move(toolsToggle, advanced)
        move(advancedTools, advanced)
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(247, 249, 252))
        }
        val bar = TextView(this).apply {
            text = "XWatch"; textSize = 24f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.rgb(19, 43, 60)); setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        shell.addView(bar)
        val scroll = ScrollView(this)
        shell.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.WHITE) }
        val pages = listOf(home, health, faces, devicePage)
        val tabs = listOf("Início", "Saúde", "Mostradores", "Dispositivo")
        val buttons = mutableListOf<Button>()
        fun showPage(index: Int) {
            scroll.removeAllViews()
            scroll.addView(if (index == 4) advanced else pages[index])
            scroll.scrollTo(0, 0)
            if (index == 1) renderHistory()
            bar.text = if (index == 4) "Avançado" else "XWatch  /  " + tabs[index]
            buttons.forEachIndexed { i, b -> b.setTextColor(if (i == index) Color.rgb(0, 111, 122) else Color.rgb(82, 96, 108)) }
        }
        action(devicePage, "Avançado") { showPage(4) }
        action(devicePage, "Atualizações do aplicativo") {
            startActivity(Intent(this, MainActivity::class.java).putExtra("fromCompanion", true))
        }
        action(advanced, "Voltar ao dispositivo") { showPage(3) }
        tabs.forEachIndexed { i, title ->
            val button = Button(this).apply {
                text = title; isAllCaps = false; textSize = 12f; minHeight = dp(60)
                setPadding(0, 0, 0, 0); setBackgroundColor(Color.WHITE)
                setOnClickListener { showPage(i) }
            }
            buttons.add(button)
            nav.addView(button, LinearLayout.LayoutParams(0, dp(60), 1f))
        }
        shell.addView(nav)
        showPage(0)
        setContentView(shell.apply { applySystemBarInsets() })
        updateWatchSummary()
        refreshConnectionStatus()
        ContextCompat.registerReceiver(this, bluetoothStateReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true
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

    private fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

    private fun permitted() = requiredPermissions().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun startScan() {
        cancelRetry()
        if (connectionState.state != BleConnectionState.State.DISCONNECTED) {
            log("Desconecte o relógio antes de iniciar outra busca.")
            return
        }
        if (!permitted()) {
            pendingBleAction.request(PendingBleAction.Action.Scan)
            requestPermissions(requiredPermissions(), 120)
            return
        }
        if (adapter?.isEnabled != true) { log("Ative o Bluetooth."); return }
        stopScan()
        scanGeneration++
        found.clear()
        foundNames.clear()
        advertisedIdo.clear()
        foundButtons.clear()
        devices.removeAllViews()
        emptyDevices.visibility = android.view.View.VISIBLE
        try {
            val scanner = adapter?.bluetoothLeScanner ?: run { log("BLE indisponível."); return }
            val callback = createScanCallback(scanGeneration)
            scannerCallback = callback
            scanner.startScan(callback)
            scanning = true
            refreshConnectionStatus()
            updateReconnectButton()
            scanButton.isEnabled = false
            log("Busca iniciada.")
            val generation = scanGeneration
            timeouts.start(BleTimeouts.Kind.SCAN, 12_000) { if (scanning && generation == scanGeneration) stopScan() }
        } catch (_: SecurityException) {
            scanning = false
            scannerCallback = null
            scanButton.isEnabled = true
            updateReconnectButton()
            log("Permissão BLE insuficiente.")
        } catch (_: IllegalStateException) {
            scanning = false
            scannerCallback = null
            scanButton.isEnabled = true
            updateReconnectButton()
            log("O serviço Bluetooth não conseguiu iniciar a busca. Reinicie o Bluetooth e tente novamente.")
        }
    }

    private fun bluetoothAvailable(): Boolean =
        try { permitted() && adapter?.isEnabled == true } catch (_: SecurityException) { false }

    override fun onResume() {
        super.onResume()
        foreground = true
        updateReconnectButton()
    }

    override fun onPause() {
        foreground = false
        cancelRetry()
        super.onPause()
    }

    private fun updateReconnectButton() {
        if (::reconnectButton.isInitialized) {
            val address = reconnectPolicy.address()
            reconnectButton.isEnabled = reconnectPolicy.available(scanning,
                connectionState.state == BleConnectionState.State.DISCONNECTED,
                address != null && (found.containsKey(address) || address == confirmedAddress), bluetoothAvailable())
        }
    }

    private fun stopScan() {
        timeouts.cancel(BleTimeouts.Kind.SCAN)
        if (!scanning) return
        scanning = false
        refreshConnectionStatus()
        scanGeneration++
        scanButton.isEnabled = true
        val callback = scannerCallback
        scannerCallback = null
        try { if (callback != null) adapter?.bluetoothLeScanner?.stopScan(callback) }
        catch (_: SecurityException) { log("Permissão BLE revogada.") }
        log("Busca encerrada.")
        updateReconnectButton()
    }

    private fun disconnectCurrent() {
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

    private fun inspect(address: String, automatic: Boolean = false) {
        cancelRetry()
        if (!permitted()) {
            pendingBleAction.request(PendingBleAction.Action.Inspect(address))
            requestPermissions(requiredPermissions(), 120)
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
            val connection = GattTransport.connect(this, device, gattCallback)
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

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 120) {
            when (val action = pendingBleAction.consume(permitted())) {
                PendingBleAction.Action.Scan -> startScan()
                is PendingBleAction.Action.Inspect -> inspect(action.address)
                null -> log("Permissão BLE negada ou ação cancelada.")
            }
        }
    }

    override fun onDestroy() {
        cancelRetry()
        autoReconnect.cancel()
        pendingBleAction.clear()
        if (receiverRegistered) { unregisterReceiver(bluetoothStateReceiver); receiverRegistered = false }
        stopScan()
        resetSession()
        timeouts.cancelAll()
        val connection = gatt
        gatt = null
        transition(BleConnectionState.Event.CLOSED)
        try { connection?.disconnect() } catch (_: SecurityException) {} finally { closeGatt(connection) }
        if (storeOpened) store.close()
        super.onDestroy()
    }
}
