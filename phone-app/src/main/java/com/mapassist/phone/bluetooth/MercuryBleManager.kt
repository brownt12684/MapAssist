package com.mapassist.phone.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager as AndroidBluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.UUID

class MercuryBleManager(
    context: Context,
    private val listener: Listener,
) {
    private val logTag = "MapAssistBle"

    interface Listener {
        fun onConnectionStateChanged(connected: Boolean, detail: String)
        fun onIncomingMessage(uri: String, cmd: String?, data: String?)
        fun onLog(message: String)
    }

    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as AndroidBluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter

    private var bluetoothGatt: BluetoothGatt? = null
    private var messageCharacteristic: BluetoothGattCharacteristic? = null
    private var mobileMessageCharacteristic: BluetoothGattCharacteristic? = null
    private var receiveBuffer: ByteArray? = null
    private val writeQueue = ArrayDeque<ByteArray>()
    private var writeInProgress = false
    private var isConnected = false

    fun hasPermissions(): Boolean =
        REQUIRED_PERMISSIONS.all { permission ->
            ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
        }

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun isConnected(): Boolean = isConnected

    @SuppressLint("MissingPermission")
    fun getPreferredBondedDevice(): BondedDevice? {
        if (!hasPermissions()) return null
        return bluetoothAdapter
            ?.bondedDevices
            ?.map { device ->
                BondedDevice(
                    name = device.name?.takeIf { it.isNotBlank() } ?: "Unknown device",
                    address = device.address.orEmpty(),
                )
            }
            ?.sortedWith(compareBy<BondedDevice> { !it.name.contains("rayneo", ignoreCase = true) }.thenBy { it.name })
            ?.firstOrNull()
    }

    @SuppressLint("MissingPermission")
    fun connectPreferred(): Boolean {
        val device = getPreferredBondedDevice() ?: run {
            listener.onLog("BLE connect failed: no bonded RayNeo device")
            Log.d(logTag, "BLE connect failed: no bonded RayNeo device")
            return false
        }
        return connect(device.address, device.name)
    }

    @SuppressLint("MissingPermission")
    fun connect(deviceAddress: String, label: String = deviceAddress): Boolean {
        if (!hasPermissions() || !isBluetoothEnabled()) {
            listener.onLog("BLE connect blocked: missing permissions or Bluetooth disabled")
            return false
        }

        return try {
            disconnect()
            val device = bluetoothAdapter?.getRemoteDevice(deviceAddress) ?: return false
            listener.onLog("BLE connecting to $label ($deviceAddress)")
            Log.d(logTag, "BLE connecting to $label ($deviceAddress)")
            listener.onConnectionStateChanged(false, "Connecting")

            bluetoothGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(appContext, false, gattCallback)
            }
            bluetoothGatt != null
        } catch (e: Exception) {
            listener.onLog("BLE connect failed: ${e.javaClass.simpleName}: ${e.message}")
            Log.w(logTag, "BLE connect failed", e)
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        writeQueue.clear()
        writeInProgress = false
        receiveBuffer = null
        messageCharacteristic = null
        mobileMessageCharacteristic = null
        isConnected = false
        bluetoothGatt?.close()
        bluetoothGatt = null
        listener.onConnectionStateChanged(false, "Disconnected")
        Log.d(logTag, "BLE disconnected/reset")
    }

    fun requestBluetoothState(): Boolean = sendCommand("ble.response.bluetooth_state", "get")

    fun probeCameraConfig(): Boolean = sendCommand("ble.response.camera_config", "get")

    fun probeGeneralStatus(): Boolean = sendCommand("ble.response.general.status", "get")

    fun probeServiceData(): Boolean = sendCommand("ble.response.service.data", "get")

    fun probeNav(): Boolean = sendCommand("ble.response.nav", "get")

    fun sendLocationResponse(location: Location): Boolean {
        val payload = JSONObject().apply {
            put("uri", "ble.response.location")
            put("id", UUID.randomUUID().toString())
            put(
                "location",
                JSONObject().apply {
                    put("mProvider", location.provider ?: "gps")
                    put("mTime", location.time)
                    put("mElapsedRealtimeNanos", location.elapsedRealtimeNanos)
                    put("mLatitude", location.latitude)
                    put("mLongitude", location.longitude)
                    put("mAltitude", location.altitude)
                    put("mSpeed", location.speed)
                    put("mBearing", location.bearing)
                    put("mHorizontalAccuracyMeters", location.accuracy)
                    put("mVerticalAccuracyMeters", location.verticalAccuracyMetersCompat())
                    put("mSpeedAccuracyMetersPerSecond", location.speedAccuracyMetersPerSecondCompat())
                    put("mBearingAccuracyDegrees", location.bearingAccuracyDegreesCompat())
                },
            )
        }
        return sendMessage(payload.toString())
    }

    fun sendRawJson(json: String): Boolean = sendMessage(json)

    private fun sendCommand(uri: String, cmd: String, data: String? = null): Boolean {
        val payload = JSONObject().apply {
            put("uri", uri)
            put("id", UUID.randomUUID().toString())
            put("payload", JSONObject().apply {
                put("cmd", cmd)
                if (!data.isNullOrBlank()) put("data", data)
            })
        }
        return sendMessage(payload.toString())
    }

    @SuppressLint("MissingPermission")
    private fun sendMessage(json: String): Boolean {
        val gatt = bluetoothGatt
        val characteristic = mobileMessageCharacteristic ?: messageCharacteristic
        if (gatt == null || characteristic == null) {
            listener.onLog("BLE send skipped: missing RayNeo characteristic")
            Log.d(logTag, "BLE send skipped: missing RayNeo characteristic")
            return false
        }

        listener.onLog("BLE TX ${truncate(json)}")
        Log.d(logTag, "BLE TX ${truncate(json)}")
        encode(json).forEach(writeQueue::addLast)
        if (!writeInProgress) {
            writeNext()
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun writeNext() {
        val gatt = bluetoothGatt ?: return
        val characteristic = mobileMessageCharacteristic ?: messageCharacteristic ?: return
        val nextChunk = if (writeQueue.isEmpty()) null else writeQueue.removeFirst()
        if (nextChunk == null) {
            writeInProgress = false
            return
        }

        writeInProgress = true
        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(
                characteristic,
                nextChunk,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
            ) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            characteristic.value = nextChunk
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(characteristic)
        }

        if (!started) {
            writeInProgress = false
            listener.onLog("BLE write failed to start")
            Log.d(logTag, "BLE write failed to start")
        }
    }

    @SuppressLint("MissingPermission")
    private fun discoverRayneoCharacteristics(services: List<BluetoothGattService>) {
        val service = services.firstOrNull { it.uuid == SERVICE_UUID }
        if (service == null) {
            listener.onLog("RayNeo service UUID not found")
            Log.d(logTag, "RayNeo service UUID not found")
            listener.onConnectionStateChanged(false, "Service not found")
            return
        }

        messageCharacteristic = service.getCharacteristic(MESSAGE_UUID)
        mobileMessageCharacteristic = service.getCharacteristic(MOBILE_MESSAGE_UUID)

        if (messageCharacteristic == null) {
            listener.onLog("RayNeo message characteristic not found")
            Log.d(logTag, "RayNeo message characteristic not found")
            listener.onConnectionStateChanged(false, "Characteristic not found")
            return
        }

        val gatt = bluetoothGatt ?: return
        @Suppress("DEPRECATION")
        gatt.setCharacteristicNotification(messageCharacteristic, true)

        val descriptor = messageCharacteristic?.getDescriptor(CCCD_UUID)
        if (descriptor == null) {
            listener.onLog("Notification descriptor missing")
            Log.d(logTag, "Notification descriptor missing")
            listener.onConnectionStateChanged(true, "Connected")
            return
        }

        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(descriptor)
        }

        if (!started) {
            listener.onLog("Failed to start notification descriptor write")
            Log.d(logTag, "Failed to start notification descriptor write")
            listener.onConnectionStateChanged(false, "Notification setup failed")
        }
    }

    private fun handleIncomingChunk(chunk: ByteArray) {
        val decoded = decode(chunk, receiveBuffer)
        receiveBuffer = decoded.nextBuffer
        val completeMessage = decoded.completeMessage ?: return

        listener.onLog("BLE RX ${truncate(completeMessage)}")
        Log.d(logTag, "BLE RX ${truncate(completeMessage)}")
        val json = runCatching { JSONObject(completeMessage) }.getOrElse {
            listener.onLog("Incoming JSON parse failed: ${it.message}")
            Log.w(logTag, "Incoming JSON parse failed", it)
            return
        }
        val uri = json.optString("uri")
        val payload = json.optJSONObject("payload")
        val cmd = payload?.optString("cmd")?.takeIf { it.isNotBlank() }
        val data = payload?.optString("data")?.takeIf { it.isNotBlank() }
        listener.onIncomingMessage(uri, cmd, data)
    }

    private fun encode(message: String): List<ByteArray> {
        val source = message.toByteArray(StandardCharsets.UTF_8)
        val chunkCount = maxOf(1, (source.size + (CHUNK_PAYLOAD_SIZE - 1)) / CHUNK_PAYLOAD_SIZE)
        val chunks = ArrayList<ByteArray>(chunkCount)
        var offset = 0
        repeat(chunkCount) { index ->
            val chunk = ByteArray(CHUNK_SIZE)
            val isLast = index == chunkCount - 1
            val nextOffset = minOf(offset + CHUNK_PAYLOAD_SIZE, source.size)
            chunk[0] = when {
                isLast -> 0
                index == 0 -> 1
                else -> 2
            }
            if (nextOffset > offset) {
                System.arraycopy(source, offset, chunk, 1, nextOffset - offset)
            }
            chunks += chunk
            offset = nextOffset
        }
        return chunks
    }

    private fun decode(chunk: ByteArray, existingBuffer: ByteArray?): DecodeResult {
        val payload = chunk.copyOfRange(1, chunk.size)
        val nextBuffer = if (existingBuffer == null || chunk[0] == 1.toByte()) {
            payload
        } else {
            ByteArray(existingBuffer.size + payload.size).also {
                System.arraycopy(existingBuffer, 0, it, 0, existingBuffer.size)
                System.arraycopy(payload, 0, it, existingBuffer.size, payload.size)
            }
        }

        if (chunk[0] != 0.toByte()) {
            return DecodeResult(nextBuffer, null)
        }

        var end = nextBuffer.size
        while (end > 0 && nextBuffer[end - 1].toInt() == 0) {
            end -= 1
        }

        return DecodeResult(
            nextBuffer = null,
            completeMessage = String(nextBuffer, 0, end, StandardCharsets.UTF_8),
        )
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onLog("GATT connection error: $status")
                Log.d(logTag, "GATT connection error: $status")
                disconnect()
                return
            }

            when (newState) {
                BluetoothGatt.STATE_CONNECTED -> {
                    listener.onLog("GATT connected, discovering services")
                    Log.d(logTag, "GATT connected, discovering services")
                    listener.onConnectionStateChanged(false, "Discovering services")
                    gatt.discoverServices()
                }
                BluetoothGatt.STATE_DISCONNECTED -> {
                    listener.onLog("GATT disconnected")
                    Log.d(logTag, "GATT disconnected")
                    disconnect()
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onLog("Service discovery failed: $status")
                Log.d(logTag, "Service discovery failed: $status")
                listener.onConnectionStateChanged(false, "Service discovery failed")
                return
            }
            Log.d(logTag, "Services discovered: ${gatt.services?.size ?: 0}")
            discoverRayneoCharacteristics(gatt.services.orEmpty())
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                listener.onLog("RayNeo notifications enabled")
                Log.d(logTag, "RayNeo notifications enabled")
                isConnected = true
                listener.onConnectionStateChanged(true, "Connected")
            } else {
                listener.onLog("Descriptor write failed: $status")
                Log.d(logTag, "Descriptor write failed: $status")
                isConnected = false
                listener.onConnectionStateChanged(false, "Notification setup failed")
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            handleIncomingChunk(value)
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            handleIncomingChunk(characteristic.value ?: return)
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onLog("Characteristic write failed: $status")
                Log.d(logTag, "Characteristic write failed: $status")
                writeQueue.clear()
                writeInProgress = false
                return
            }
            writeNext()
        }
    }

    private fun truncate(value: String, maxLength: Int = 180): String =
        if (value.length <= maxLength) value else value.take(maxLength) + "..."

    data class DecodeResult(
        val nextBuffer: ByteArray?,
        val completeMessage: String?,
    )

    data class BondedDevice(
        val name: String,
        val address: String,
    )

    companion object {
        val REQUIRED_PERMISSIONS = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
            )
        }

        private val SERVICE_UUID: UUID = UUID.fromString("0000b81d-0000-1000-8000-00805f9b34fb")
        private val MESSAGE_UUID: UUID = UUID.fromString("7db3e235-3608-41f3-a03c-955fcbd2ea4b")
        private val MOBILE_MESSAGE_UUID: UUID = UUID.fromString("ea8b70d5-2bd3-49ab-9c31-9c38b2c3c4f9")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val CHUNK_SIZE = 253
        private const val CHUNK_PAYLOAD_SIZE = 252
    }
}

private fun Location.verticalAccuracyMetersCompat(): Float =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasVerticalAccuracy()) {
        verticalAccuracyMeters
    } else {
        0f
    }

private fun Location.speedAccuracyMetersPerSecondCompat(): Float =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasSpeedAccuracy()) {
        speedAccuracyMetersPerSecond
    } else {
        0f
    }

private fun Location.bearingAccuracyDegreesCompat(): Float =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasBearingAccuracy()) {
        bearingAccuracyDegrees
    } else {
        0f
    }
