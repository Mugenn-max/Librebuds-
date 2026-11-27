package org.librebuds

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import java.io.Closeable

@SuppressLint("MissingPermission") // The activity checks BLUETOOTH_CONNECT before creating a socket.
internal class RfcommConnection(device: BluetoothDevice, endpoint: Endpoint.Rfcomm) : Closeable {
    private val socket = device.createRfcommSocketToServiceRecord(endpoint.service)

    fun connect() = socket.connect()

    fun readSettings(publish: (EarbudSettings) -> Unit): EarbudSettings =
        Ep10Protocol(socket.inputStream, socket.outputStream).readSettings(publish)

    override fun close() = socket.close()
}
