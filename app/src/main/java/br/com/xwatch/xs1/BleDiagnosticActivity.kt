package br.com.xwatch.xs1

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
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
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import java.util.UUID
import java.util.Date
import java.util.Locale
import java.text.SimpleDateFormat

class BleDiagnosticActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val found = linkedMapOf<String, BluetoothDevice>()
    private val foundNames = mutableMapOf<String, String>()
    private val foundButtons = mutableMapOf<String, Button>()
    private val report = mutableListOf<String>()
    private val maxReportEntries = 500
    private val maxDevices = 100
    private lateinit var output: TextView
    private lateinit var devices: LinearLayout
    private lateinit var scanButton: Button
    private var scanning = false
    private var receiverRegistered = false
    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED &&
                intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) == BluetoothAdapter.STATE_OFF) {
                stopScan()
                disconnectCurrent()
                log("Bluetooth desligado. Ative novamente para iniciar outra busca.")
            }
        }
    }
    private var scanGeneration = 0
    private var scanTimeout: Runnable? = null
    private val connectionState = BleConnectionState()
    private var gatt: BluetoothGatt? = null
    private var connectionTimeout: Runnable? = null
    private var readRequested = false
    private var readIndex = 0
    private var readQueue = emptyList<BluetoothGattCharacteristic>()
    private var readTimeout: Runnable? = null
    private lateinit var readButton: Button
    private val safeUuids = listOf(
        UUID.fromString("00001800-0000-1000-8000-00805f9b34fb") to UUID.fromString("00002a00-0000-1000-8000-00805f9b34fb"),
        UUID.fromString("00001800-0000-1000-8000-00805f9b34fb") to UUID.fromString("00002a01-0000-1000-8000-00805f9b34fb"),
        UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb") to UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun closeGatt(connection: BluetoothGatt?) {
        try { connection?.close() } catch (_: SecurityException) { /* Permissão revogada. */ }
    }
    private fun clearReadTimeout() { readTimeout?.let { handler.removeCallbacks(it) }; readTimeout = null }
    private fun finishRead(connection: BluetoothGatt) {
        clearReadTimeout()
        readRequested = false
        readQueue = emptyList()
        readButton.isEnabled = false
        if (!connectionState.dispatch(BleConnectionState.Event.FINISH_READ))
            connectionState.dispatch(BleConnectionState.Event.DISCONNECT)
        try { connection.disconnect() } catch (_: SecurityException) { closeGatt(connection); gatt = null; connectionState.dispatch(BleConnectionState.Event.CLOSED) }
    }
    private fun readNext(connection: BluetoothGatt) {
        if (gatt !== connection || !readRequested) return
        clearReadTimeout()
        if (readIndex >= readQueue.size) { log("Leitura padronizada concluída."); finishRead(connection); return }
        val characteristic = readQueue[readIndex]
        val shortId = characteristic.uuid.toString().substring(4, 8)
        try {
            if (!connection.readCharacteristic(characteristic)) {
                log("Leitura $shortId não iniciada."); readIndex++; readNext(connection); return
            }
            val timeout = Runnable { log("Tempo limite na leitura $shortId."); finishRead(connection) }
            readTimeout = timeout
            handler.postDelayed(timeout, 8_000)
        } catch (_: SecurityException) { log("Permissão revogada durante leitura."); finishRead(connection) }
    }
    private fun recordRead(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
        if (gatt !== connection || !readRequested || readIndex >= readQueue.size || readQueue[readIndex] !== characteristic) return
        clearReadTimeout()
        val id = characteristic.uuid.toString().substring(4, 8).lowercase()
        if (status != BluetoothGatt.GATT_SUCCESS) log("Leitura $id falhou: código $status")
        else when (id) {
            "2a00" -> log("Nome GAP: " + value.toString(Charsets.UTF_8).take(64).replace(Regex("[\\p{Cntrl}]"), "?"))
            "2a01" -> if (value.size >= 2) log("Aparência GAP: 0x" + ((value[0].toInt() and 255) or ((value[1].toInt() and 255) shl 8)).toString(16)) else log("Aparência GAP: resposta incompleta")
            "2a19" -> if (value.size != 1 || (value[0].toInt() and 255) > 100) log("Bateria: resposta inválida") else log("Bateria: " + (value[0].toInt() and 255).toString() + "%")
        }
        readIndex++
        readNext(connection)
    }

    private fun clearConnectionTimeout() {
        connectionTimeout?.let { handler.removeCallbacks(it) }
        connectionTimeout = null
    }
    private val adapter get() = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private fun log(message: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        if (report.size >= maxReportEntries) report.removeAt(0)
        report.add("$message | $timestamp")
        output.text = report.joinToString("\n")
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
                val advertisedName = result.scanRecord?.deviceName
                    ?.take(64)?.replace(Regex("[\\p{Cntrl}]"), "?")?.takeIf { it.isNotBlank() }
                if (!found.containsKey(address)) {
                    if (found.size >= maxDevices) return@runOnUiThread
                    found[address] = result.device
                    val name = advertisedName ?: "Sem nome"
                    foundNames[address] = name
                    log("Encontrado: " + name + " | " + address + " | RSSI " + result.rssi)
                    val button = Button(this@BleDiagnosticActivity).apply {
                        text = "Inspecionar " + name + " (" + address + ") • RSSI " + result.rssi
                        setOnClickListener { inspect(address) }
                        textSize = 14f
                        isAllCaps = false
                    }
                    foundButtons[address] = button
                    devices.addView(button)
                } else if (advertisedName != null && advertisedName != foundNames[address]) {
                    foundNames[address] = advertisedName
                    log("Encontrado: " + advertisedName + " | " + address + " | RSSI " + result.rssi)
                }
                foundButtons[address]?.text = "Inspecionar " + foundNames[address] + " (" + address + ") • RSSI " + result.rssi
            }
        }
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                if (scanning && generation == scanGeneration) { log("Falha na busca: " + errorCode); stopScan() }
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(connection: BluetoothGatt, status: Int, newState: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                runOnUiThread {
                    if (gatt === connection) log("Conectado. Descobrindo serviços GATT...")
                }
                runOnUiThread {
                    if (gatt !== connection || !connectionState.dispatch(BleConnectionState.Event.CONNECTED)) return@runOnUiThread
                    try {
                        if (!connection.discoverServices()) {
                            log("Não foi possível descobrir serviços.")
                            clearConnectionTimeout()
                            gatt = null
                            connectionState.dispatch(BleConnectionState.Event.CLOSED)
                            connection.disconnect()
                            closeGatt(connection)
                        }
                    } catch (_: SecurityException) {
                        log("Permissão de conexão revogada.")
                        clearConnectionTimeout()
                        clearReadTimeout()
                        readRequested = false
                        readButton.isEnabled = false
                        gatt = null
                        connectionState.dispatch(BleConnectionState.Event.CLOSED)
                        closeGatt(connection)
                    }
                }
            } else {
                runOnUiThread {
                    if (gatt === connection) {
                        clearConnectionTimeout()
                        clearReadTimeout()
                        readRequested = false
                        readQueue = emptyList()
                        readButton.isEnabled = false
                        gatt = null
                        connectionState.dispatch(BleConnectionState.Event.CLOSED)
                        log("Conexão encerrada. Código: " + status)
                    }
                }
                closeGatt(connection)
            }
        }
        override fun onCharacteristicRead(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            runOnUiThread { recordRead(connection, characteristic, value, status) }
        }
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) runOnUiThread { recordRead(connection, characteristic, characteristic.value ?: byteArrayOf(), status) }
        }
        override fun onServicesDiscovered(connection: BluetoothGatt, status: Int) {
            runOnUiThread {
                if (gatt !== connection) return@runOnUiThread
                clearConnectionTimeout()
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    if (!connectionState.dispatch(BleConnectionState.Event.SERVICES_READY)) return@runOnUiThread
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
                    log("Apenas metadados. Nenhuma leitura de valor ou escrita realizada.")
                } else log("Falha ao descobrir serviços: " + status)
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    readQueue = connection.services.flatMap { it.characteristics }.filter { ch ->
                        (ch.service.uuid to ch.uuid) in safeUuids &&
                            ch.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0
                    }.sortedBy { safeUuids.indexOf(it.service.uuid to it.uuid) }
                    readButton.isEnabled = readQueue.isNotEmpty()
                    log("Leituras padronizadas disponíveis: " + readQueue.size + ". Use o botão para autorizar.")
                } else finishRead(connection)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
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
            button.minHeight = dp(52)
        }
        root.addView(TextView(this).apply {
            text = "Diagnóstico BLE do XWatch XS-1"
            textSize = 23f
            setTextColor(Color.rgb(19, 43, 60))
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Busca e enumeração GATT somente leitura. Selecione apenas seu relógio. Não altera firmware ou bootloader."
        })
        addSpace(16)
        scanButton = Button(this).apply {
            text = "Buscar dispositivos (12 segundos)"
            setOnClickListener { startScan() }
        }
        styleButton(scanButton, true)
        root.addView(scanButton)
        addSpace(10)
        root.addView(Button(this).apply { text = "Parar busca"; setOnClickListener { stopScan() }; styleButton(this) })
        addSpace(10)
        root.addView(Button(this).apply {
            text = "Desconectar relógio"
            styleButton(this)
            setOnClickListener { disconnectCurrent() }
        })
        addSpace(10)
        readButton = Button(this).apply {
            text = "Ler nome, aparência e bateria"
            isEnabled = false
            setOnClickListener {
                val connection = gatt ?: return@setOnClickListener
                if (readQueue.isEmpty()) return@setOnClickListener
                if (!connectionState.dispatch(BleConnectionState.Event.READ)) return@setOnClickListener
                readRequested = true
                readIndex = 0
                isEnabled = false
                log("Leitura autorizada apenas para características padronizadas.")
                readNext(connection)
            }
            styleButton(this)
        }
        root.addView(readButton)
        addSpace(10)
        root.addView(Button(this).apply {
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
        addSpace(10)
        root.addView(Button(this).apply {
            text = "Salvar sessão"
            styleButton(this)
            setOnClickListener {
                if (report.isEmpty()) { log("Nenhum evento para salvar."); return@setOnClickListener }
                DiagnosticHistory(this@BleDiagnosticActivity).save(report.joinToString("\n"))
                log("Sessão salva no dispositivo, sem nomes ou endereços Bluetooth.")
            }
        })
        addSpace(10)
        root.addView(Button(this).apply {
            text = "Histórico e exportação"
            styleButton(this)
            setOnClickListener { showHistory() }
        })
        addSpace(16)
        root.addView(TextView(this).apply { text = "Dispositivos encontrados"; textSize = 18f; setTextColor(Color.rgb(19, 43, 60)); setTypeface(null, Typeface.BOLD) })
        addSpace(8)
        devices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(devices)
        addSpace(18)
        root.addView(TextView(this).apply { text = "Registro da sessão"; textSize = 18f; setTextColor(Color.rgb(19, 43, 60)); setTypeface(null, Typeface.BOLD) })
        addSpace(8)
        output = TextView(this).apply {
            text = "Aguardando busca."
            textSize = 13f
            setTextColor(Color.rgb(40, 60, 70))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.WHITE)
            setTextIsSelectable(true)
        }
        root.addView(output)
        setContentView(ScrollView(this).apply { addView(root); applySystemBarInsets() })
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
        val labels = sessions.map { format.format(Date(it.time)) }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Sessões salvas")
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
            .setNeutralButton("Compartilhar JSON") { _, _ -> shareSession("application/json", session.json()) }
            .setNegativeButton("Comparar com sessão atual") { _, _ -> compareWithCurrent(session) }.show()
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
        if (!permitted()) { requestPermissions(requiredPermissions(), 120); return }
        if (adapter?.isEnabled != true) { log("Ative o Bluetooth."); return }
        stopScan()
        scanGeneration++
        found.clear()
        foundNames.clear()
        foundButtons.clear()
        devices.removeAllViews()
        try {
            val scanner = adapter?.bluetoothLeScanner ?: run { log("BLE indisponível."); return }
            val callback = createScanCallback(scanGeneration)
            scannerCallback = callback
            scanner.startScan(callback)
            scanning = true
            scanButton.isEnabled = false
            log("Busca iniciada.")
            val generation = scanGeneration
            val timeout = Runnable { if (scanning && generation == scanGeneration) stopScan() }
            scanTimeout = timeout
            handler.postDelayed(timeout, 12_000)
        } catch (_: SecurityException) { log("Permissão BLE insuficiente.") }
    }

    private fun stopScan() {
        scanTimeout?.let { handler.removeCallbacks(it) }
        scanTimeout = null
        if (!scanning) return
        scanning = false
        scanGeneration++
        scanButton.isEnabled = true
        val callback = scannerCallback
        scannerCallback = null
        try { if (callback != null) adapter?.bluetoothLeScanner?.stopScan(callback) }
        catch (_: SecurityException) { log("Permissão BLE revogada.") }
        log("Busca encerrada.")
    }

    private fun disconnectCurrent() {
        clearConnectionTimeout()
        clearReadTimeout()
        readRequested = false
        readQueue = emptyList()
        readButton.isEnabled = false
        val connection = gatt ?: return
        connectionState.dispatch(BleConnectionState.Event.DISCONNECT)
        gatt = null
        try { connection.disconnect() } catch (_: SecurityException) {
            log("Permissão de conexão revogada.")
        } finally { closeGatt(connection) }
        connectionState.dispatch(BleConnectionState.Event.CLOSED)
        log("Conexão encerrada pelo usuário.")
    }

    private fun inspect(address: String) {
        if (!permitted()) { requestPermissions(requiredPermissions(), 120); return }
        val device = found[address] ?: return
        stopScan()
        try {
            clearConnectionTimeout()
            clearReadTimeout()
            readRequested = false
            readButton.isEnabled = false
            gatt?.disconnect()
            closeGatt(gatt)
            gatt = null
            connectionState.dispatch(BleConnectionState.Event.CLOSED)
            check(connectionState.dispatch(BleConnectionState.Event.CONNECT))
            log("Conectando para descobrir serviços: " + address)
            val bond = when (device.bondState) {
                BluetoothDevice.BOND_BONDED -> "vinculado ao Android"
                BluetoothDevice.BOND_BONDING -> "vínculo em andamento"
                else -> "sem vínculo Bluetooth"
            }
            log("Estado de vínculo: $bond. Conexão GATT não confirma autenticação do aplicativo.")
            val connection = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            gatt = connection
            if (connection == null) {
                connectionState.dispatch(BleConnectionState.Event.CLOSED)
                log("Não foi possível iniciar a conexão GATT.")
                return
            }
            val timeout = Runnable {
                if (gatt === connection) {
                    log("Tempo limite de 20 segundos. Serviços não confirmados.")
                    gatt = null
                    connectionState.dispatch(BleConnectionState.Event.CLOSED)
                    try { connection.disconnect(); closeGatt(connection) } catch (_: SecurityException) { closeGatt(connection) }
                }
            }
            connectionTimeout = timeout
            handler.postDelayed(timeout, 20_000)
        } catch (_: SecurityException) {
            closeGatt(gatt)
            gatt = null
            connectionState.dispatch(BleConnectionState.Event.CLOSED)
            log("Permissão de conexão insuficiente.")
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 120) {
            if (permitted()) startScan() else log("Permissão BLE negada.")
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) { unregisterReceiver(bluetoothStateReceiver); receiverRegistered = false }
        stopScan()
        clearConnectionTimeout()
        clearReadTimeout()
        handler.removeCallbacksAndMessages(null)
        val connection = gatt
        gatt = null
        connectionState.dispatch(BleConnectionState.Event.CLOSED)
        try { connection?.disconnect() } catch (_: SecurityException) {} finally { closeGatt(connection) }
        super.onDestroy()
    }
}
