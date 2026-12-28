package br.com.xwatch.xs1

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.content.Context

/** Thin GATT transport. Permission revocation is handled at the call site. */
object GattTransport {
    fun connect(context: Context, device: BluetoothDevice, callback: BluetoothGattCallback): BluetoothGatt? =
        try { device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) }
        catch (error: SecurityException) { throw error }

    fun close(connection: BluetoothGatt?) {
        try { connection?.close() } catch (_: SecurityException) { /* Permission was revoked. */ }
    }
}
