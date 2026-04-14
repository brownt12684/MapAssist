package com.mapassist.glasses.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import com.mapassist.shared.NavBleTransportProtocol
import com.mapassist.shared.NavControlProtocol
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavMessage
import com.mapassist.shared.NavSocketProtocol

class NavBleServer(
    context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onStatus(message: String)
        fun onInstruction(instruction: NavInstruction)
        fun onMessage(message: NavMessage)
    }

    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    private val advertiser: BluetoothLeAdvertiser? get() = bluetoothAdapter?.bluetoothLeAdvertiser

    private var gattServer: BluetoothGattServer? = null
    private var receiveBuffer: ByteArray? = null
    private var advertising = false
    private var serverStarted = false

    fun isSupported(): Boolean = bluetoothAdapter != null && advertiser != null

    fun hasPermissions(): Boolean =
        REQUIRED_PERMISSIONS.all { permission ->
            ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
        }

    @SuppressLint("MissingPermission")
    fun start() {
        serverStarted = false
        if (!hasPermissions()) {
            listener.onStatus("BLE server permissions missing")
            return
        }
        if (!isSupported()) {
            listener.onStatus("BLE server unsupported on glasses")
            return
        }
        if (gattServer != null) {
            listener.onStatus("BLE server already running")
            return
        }

        gattServer = bluetoothManager.openGattServer(appContext, gattCallback)
        val service = BluetoothGattService(
            NavBleTransportProtocol.SERVICE_UUID,
            BluetoothGattService.SERVICE_TYPE_PRIMARY,
        )
        val writeCharacteristic = BluetoothGattCharacteristic(
            NavBleTransportProtocol.WRITE_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val notifyCharacteristic = BluetoothGattCharacteristic(
            NavBleTransportProtocol.NOTIFY_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ,
        )
        notifyCharacteristic.addDescriptor(
            BluetoothGattDescriptor(
                NavBleTransportProtocol.CCCD_UUID,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
            ),
        )
        service.addCharacteristic(writeCharacteristic)
        service.addCharacteristic(notifyCharacteristic)
        val started = gattServer?.addService(service) == true
        listener.onStatus(if (started) "BLE server addService requested" else "BLE server service add failed")

        advertiser?.startAdvertising(buildSettings(), buildAdvertiseData(), advertiseCallback)
    }

    @SuppressLint("MissingPermission")
    fun restart() {
        listener.onStatus("BLE server restarting")
        stop()
        start()
    }

    fun isReady(): Boolean = serverStarted

    @SuppressLint("MissingPermission")
    fun stop() {
        if (advertising) {
            advertiser?.stopAdvertising(advertiseCallback)
            advertising = false
        }
        receiveBuffer = null
        gattServer?.close()
        gattServer = null
        serverStarted = false
        listener.onStatus("BLE server stopped")
    }

    private fun buildSettings(): AdvertiseSettings =
        AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .build()

    private fun buildAdvertiseData(): AdvertiseData =
        AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .addServiceUuid(ParcelUuid(NavBleTransportProtocol.SERVICE_UUID))
            .build()

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            advertising = true
            listener.onStatus("BLE advertising")
        }

        override fun onStartFailure(errorCode: Int) {
            advertising = false
            listener.onStatus("BLE advertise failed: $errorCode")
        }
    }

    private val gattCallback = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            serverStarted = status == BluetoothGatt.GATT_SUCCESS && service.uuid == NavBleTransportProtocol.SERVICE_UUID
            listener.onStatus(
                "BLE onServiceAdded status=$status uuid=${service.uuid} ready=$serverStarted",
            )
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            listener.onStatus("BLE connection state: $newState status=$status")
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (characteristic.uuid != NavBleTransportProtocol.WRITE_CHARACTERISTIC_UUID) {
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, offset, null)
                }
                return
            }

            val decoded = NavBleTransportProtocol.decodeChunk(value, receiveBuffer)
            receiveBuffer = decoded.nextBuffer
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
            }

            val complete = decoded.completeMessage ?: return
            Log.d("MapAssistBleServer", "BLE instruction payload: $complete")
            val message = NavControlProtocol.decodeMessage(complete)
            if (message == null) {
                listener.onStatus("BLE payload decode failed")
                return
            }
            listener.onStatus("BLE message received")
            listener.onMessage(message)
            if (message is NavMessage.InstructionMessage) {
                listener.onInstruction(message.instruction)
            }
        }
    }

    companion object {
        val REQUIRED_PERMISSIONS = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
            )
        }
    }
}
