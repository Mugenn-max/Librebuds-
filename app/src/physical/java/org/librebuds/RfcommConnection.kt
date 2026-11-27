package org.librebuds

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice

@SuppressLint("MissingPermission") // The activity checks BLUETOOTH_CONNECT before creating a socket.
internal class RfcommConnection(device: BluetoothDevice, endpoint: Endpoint.Rfcomm) : DeviceLink {
    private val socket = device.createRfcommSocketToServiceRecord(endpoint.service)

    override fun connect() = socket.connect()

    override fun protocol(profile: DeviceProfile): DeviceProtocol =
        profile.protocol(socket.inputStream, socket.outputStream)

    override fun close() = socket.close()
}
