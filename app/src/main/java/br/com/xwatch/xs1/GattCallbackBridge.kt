package br.com.xwatch.xs1

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.os.Build
import android.os.Handler

/**
 * Delivers all GATT callbacks on the UI handler.
 * The owner must check that each callback belongs to its current connection.
 */
class GattCallbackBridge(
    private val handler: Handler,
    private val connectionChanged: (BluetoothGatt, Int, Int) -> Unit,
    private val servicesDiscovered: (BluetoothGatt, Int) -> Unit,
    private val characteristicRead: (BluetoothGatt, BluetoothGattCharacteristic, ByteArray, Int) -> Unit,
    private val rssiRead: (BluetoothGatt, Int, Int) -> Unit
) : BluetoothGattCallback() {
    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
        handler.post { connectionChanged(gatt, status, newState) }
    }

    override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
        handler.post { rssiRead(gatt, rssi, status) }
    }

    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        handler.post { servicesDiscovered(gatt, status) }
    }

    override fun onCharacteristicRead(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        status: Int
    ) {
        val snapshot = value.copyOf()
        handler.post { characteristicRead(gatt, characteristic, snapshot, status) }
    }

    @Suppress("DEPRECATION")
    override fun onCharacteristicRead(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        status: Int
    ) {
        if (Build.VERSION.SDK_INT < 33) {
            val snapshot = characteristic.value?.copyOf() ?: byteArrayOf()
            handler.post { characteristicRead(gatt, characteristic, snapshot, status) }
        }
    }
}
