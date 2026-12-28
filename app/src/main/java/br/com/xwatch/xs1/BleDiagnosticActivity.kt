package br.com.xwatch.xs1

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class BleDiagnosticActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val found = linkedMapOf<String, BluetoothDevice>()
    private val report = mutableListOf<String>()
    private lateinit var output: TextView
    private lateinit var devices: LinearLayout
    private lateinit var scanButton: Button
    private var scanning = false
    private var scanGeneration = 0
    private var scanTimeout: Runnable? = null
    private var gatt: BluetoothGatt? = null
    private var connectionTimeout: Runnable? = null

    private fun clearConnectionTimeout() {
        connectionTimeout?.let { handler.removeCallbacks(it) }
        connectionTimeout = null
    }
    private val adapter get() = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private fun log(message: String) {
        report.add(message)
        output.text = report.joinToString("\n")
    }

    private val scannerCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            runOnUiThread {
                if (!scanning) return@runOnUiThread
                val address = result.device.address
                if (!found.containsKey(address)) {
                    found[address] = result.device
                    val name = result.scanRecord?.deviceName ?: "Sem nome"
                    log("Encontrado: " + name + " | " + address + " | RSSI " + result.rssi)
                    devices.addView(Button(this@BleDiagnosticActivity).apply {
                        text = "Inspecionar " + name + " (" + address + ")"
                        setOnClickListener { inspect(address) }
                    })
                }
            }
        }
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                if (scanning) { log("Falha na busca: " + errorCode); stopScan() }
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
                    if (gatt !== connection) return@runOnUiThread
                    try {
                        if (!connection.discoverServices()) {
                            log("Não foi possível descobrir serviços.")
                            clearConnectionTimeout()
                            gatt = null
                            connection.disconnect()
                            connection.close()
                        }
                    } catch (_: SecurityException) {
                        log("Permissão de conexão revogada.")
                        clearConnectionTimeout()
                        gatt = null
                        connection.close()
                    }
                }
            } else {
                runOnUiThread {
                    if (gatt === connection) {
                        clearConnectionTimeout()
                        gatt = null
                        log("Conexão encerrada. Código: " + status)
                    }
                }
                connection.close()
            }
        }
        override fun onServicesDiscovered(connection: BluetoothGatt, status: Int) {
            runOnUiThread {
                if (gatt !== connection) return@runOnUiThread
                clearConnectionTimeout()
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    log("Serviços GATT: " + connection.services.size)
                    connection.services.forEach { service ->
                        log("Serviço: " + service.uuid.toString() + " | " + GattServiceClassifier.describe(service.uuid))
                        service.characteristics.forEach { characteristic ->
                            log("  Característica: " + characteristic.uuid.toString() +
                                " | propriedades: 0x" + characteristic.properties.toString(16) +
                                " (" + GattPropertyFormatter.describe(characteristic.properties) + ")")
                        }
                    }
                    log("Apenas metadados. Nenhuma leitura de valor ou escrita realizada.")
                } else log("Falha ao descobrir serviços: " + status)
                try { connection.disconnect() } catch (_: SecurityException) { connection.close() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 32, 28, 28)
        }
        root.addView(TextView(this).apply {
            text = "Diagnóstico BLE do XWatch XS-1"
            textSize = 22f
        })
        root.addView(TextView(this).apply {
            text = "Busca e enumeração GATT somente leitura. Selecione apenas seu relógio. Não altera firmware ou bootloader."
        })
        scanButton = Button(this).apply {
            text = "Buscar dispositivos (12 segundos)"
            setOnClickListener { startScan() }
        }
        root.addView(scanButton)
        root.addView(Button(this).apply { text = "Parar busca"; setOnClickListener { stopScan() } })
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
        })
        devices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(devices)
        output = TextView(this).apply { text = "Aguardando busca."; setTextIsSelectable(true) }
        root.addView(output)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun permitted() = requiredPermissions().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun startScan() {
        if (!permitted()) { requestPermissions(requiredPermissions(), 120); return }
        if (adapter?.isEnabled != true) { log("Ative o Bluetooth."); return }
        stopScan()
        scanGeneration++
        found.clear()
        devices.removeAllViews()
        try {
            val scanner = adapter?.bluetoothLeScanner ?: run { log("BLE indisponível."); return }
            scanner.startScan(scannerCallback)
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
        scanButton.isEnabled = true
        try { adapter?.bluetoothLeScanner?.stopScan(scannerCallback) }
        catch (_: SecurityException) { log("Permissão BLE revogada.") }
        log("Busca encerrada.")
    }

    private fun inspect(address: String) {
        if (!permitted()) { requestPermissions(requiredPermissions(), 120); return }
        val device = found[address] ?: return
        stopScan()
        try {
            clearConnectionTimeout()
            gatt?.disconnect()
            gatt?.close()
            log("Conectando para descobrir serviços: " + address)
            val connection = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            gatt = connection
            if (connection == null) {
                log("Não foi possível iniciar a conexão GATT.")
                return
            }
            val timeout = Runnable {
                if (gatt === connection) {
                    log("Tempo limite de 20 segundos. Serviços não confirmados.")
                    gatt = null
                    try { connection.disconnect(); connection.close() } catch (_: SecurityException) { connection.close() }
                }
            }
            connectionTimeout = timeout
            handler.postDelayed(timeout, 20_000)
        } catch (_: SecurityException) { log("Permissão de conexão insuficiente.") }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 120) {
            if (permitted()) startScan() else log("Permissão BLE negada.")
        }
    }

    override fun onDestroy() {
        stopScan()
        clearConnectionTimeout()
        handler.removeCallbacksAndMessages(null)
        try { gatt?.disconnect(); gatt?.close() } catch (_: SecurityException) {}
        super.onDestroy()
    }
}
