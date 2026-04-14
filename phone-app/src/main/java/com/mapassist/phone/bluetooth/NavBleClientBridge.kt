package com.mapassist.phone.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.mapassist.shared.NavBleTransportProtocol
import com.mapassist.shared.NavControlProtocol
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavSessionState
import java.util.ArrayDeque

object NavBleClientBridge {
    private const val TAG = "MapAssistBleNav"
    private const val DUPLICATE_SUPPRESSION_MS = 5_000L

    private var appContext: Context? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var pendingSessionMessage: String? = null
    private var pendingInstructionMessage: String? = null
    private var currentMessage: String? = null
    private var writeChunks = ArrayDeque<ByteArray>()
    private var writeInProgress = false
    private var connecting = false
    private var connected = false
    private var lastQueuedSignature: String? = null
    private var lastQueuedAtMs: Long = 0L
    private val handler = Handler(Looper.getMainLooper())
    private var reconnectScheduled = false

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun publish(instruction: NavInstruction) {
        queueEncodedMessage(
            encoded = NavControlProtocol.encodeInstruction(instruction),
            signature = buildInstructionSignature(instruction),
            isSessionMessage = false,
        )
    }

    fun publishSessionState(state: NavSessionState) {
        queueEncodedMessage(
            encoded = NavControlProtocol.encodeSessionState(state),
            signature = "session|${state.name}",
            isSessionMessage = true,
        )
    }

    private fun queueEncodedMessage(encoded: String, signature: String, isSessionMessage: Boolean) {
        val context = appContext ?: return
        if (!hasPermissions(context)) {
            Log.d(TAG, "BLE nav publish skipped: permissions missing")
            return
        }

        val now = System.currentTimeMillis()
        if (signature == lastQueuedSignature && now - lastQueuedAtMs < DUPLICATE_SUPPRESSION_MS) {
            Log.d(TAG, "BLE nav duplicate suppressed")
            return
        }

        lastQueuedSignature = signature
        lastQueuedAtMs = now
        if (isSessionMessage) {
            pendingSessionMessage = encoded
        } else {
            pendingInstructionMessage = encoded
        }
        ensureConnected(context)
        flushIfReady()
    }

    @SuppressLint("MissingPermission")
    fun disconnect(clearQueue: Boolean = true) {
        reconnectScheduled = false
        handler.removeCallbacksAndMessages(null)
        connecting = false
        connected = false
        writeInProgress = false
        restoreCurrentMessage()
        writeChunks.clear()
        if (clearQueue) {
            pendingSessionMessage = null
            pendingInstructionMessage = null
        }
        writeCharacteristic = null
        bluetoothGatt?.close()
        bluetoothGatt = null
        Log.d(TAG, "BLE nav disconnected")
    }

    @SuppressLint("MissingPermission")
    private fun ensureConnected(context: Context) {
        if (connecting || connected) return
        reconnectScheduled = false

        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = bluetoothManager.adapter ?: return
        if (!adapter.isEnabled) {
            Log.d(TAG, "BLE nav connect skipped: Bluetooth disabled")
            return
        }

        val device = adapter.bondedDevices
            ?.sortedWith(compareBy<BluetoothDevice> { !it.name.orEmpty().contains("rayneo", ignoreCase = true) }.thenBy { it.name })
            ?.firstOrNull()

        if (device == null) {
            Log.d(TAG, "BLE nav connect skipped: no bonded RayNeo device")
            return
        }

        connecting = true
        Log.d(TAG, "BLE nav connecting to ${device.name} ${device.address}")
        bluetoothGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            device.connectGatt(context, false, gattCallback)
        }
    }

    private fun scheduleReconnect() {
        val context = appContext ?: return
        if (reconnectScheduled) return
        reconnectScheduled = true
        handler.postDelayed({
            reconnectScheduled = false
            if (hasPendingMessages()) {
                disconnect(clearQueue = false)
                ensureConnected(context)
            }
        }, 1500L)
    }

    @SuppressLint("MissingPermission")
    private fun flushIfReady() {
        val gatt = bluetoothGatt ?: return
        val characteristic = writeCharacteristic ?: return
        if (writeInProgress) return
        if (writeChunks.isEmpty()) {
            val nextMessage = dequeueNextPendingMessage()
            if (nextMessage != null) {
                currentMessage = nextMessage
                NavBleTransportProtocol.encodeMessage(nextMessage).forEach(writeChunks::addLast)
            }
        }
        val nextChunk = if (writeChunks.isEmpty()) null else writeChunks.removeFirst()
        if (nextChunk == null) return

        writeInProgress = true
        Log.d(TAG, "BLE nav TX chunk ${nextChunk.size} bytes")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(
                characteristic,
                nextChunk,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
            )
        } else {
            @Suppress("DEPRECATION")
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            characteristic.value = nextChunk
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(characteristic)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.d(TAG, "BLE nav connection error $status")
                disconnect(clearQueue = false)
                return
            }
            when (newState) {
                BluetoothGatt.STATE_CONNECTED -> {
                    connected = true
                    connecting = false
                    Log.d(TAG, "BLE nav connected; discovering services")
                    gatt.discoverServices()
                }
                BluetoothGatt.STATE_DISCONNECTED -> {
                    Log.d(TAG, "BLE nav disconnected by remote")
                    disconnect(clearQueue = false)
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.d(TAG, "BLE nav service discovery failed $status")
                disconnect(clearQueue = false)
                return
            }
            val service: BluetoothGattService? = gatt.getService(NavBleTransportProtocol.SERVICE_UUID)
            writeCharacteristic = service?.getCharacteristic(NavBleTransportProtocol.WRITE_CHARACTERISTIC_UUID)
            Log.d(TAG, "BLE nav service ready=${writeCharacteristic != null}")
            if (writeCharacteristic == null) {
                scheduleReconnect()
                return
            }
            flushIfReady()
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.d(TAG, "BLE nav write failed $status")
                writeInProgress = false
                disconnect(clearQueue = false)
                return
            }
            writeInProgress = false
            if (writeChunks.isEmpty()) {
                currentMessage = null
            }
            flushIfReady()
        }
    }

    private fun hasPermissions(context: Context): Boolean =
        REQUIRED_PERMISSIONS.all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }

    private val REQUIRED_PERMISSIONS = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.BLUETOOTH)
    }

    private fun buildInstructionSignature(instruction: NavInstruction): String =
        listOf(
            instruction.distanceText,
            instruction.primaryText,
            instruction.secondaryText.orEmpty(),
            instruction.maneuver.name,
            instruction.source,
        ).joinToString("|")

    private fun hasPendingMessages(): Boolean =
        pendingSessionMessage != null || pendingInstructionMessage != null || currentMessage != null || writeChunks.isNotEmpty()

    private fun dequeueNextPendingMessage(): String? {
        pendingSessionMessage?.let {
            pendingSessionMessage = null
            return it
        }
        pendingInstructionMessage?.let {
            pendingInstructionMessage = null
            return it
        }
        return null
    }

    private fun restoreCurrentMessage() {
        currentMessage?.let { message ->
            val isSessionMessage = message.contains("\"kind\":\"session\"")
            if (isSessionMessage) {
                pendingSessionMessage = message
            } else {
                pendingInstructionMessage = message
            }
        }
        currentMessage = null
    }
}
