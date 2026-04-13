package com.mapassist.glasses.transport

import android.util.Log
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavSocketProtocol
import com.mapassist.shared.TransportBootstrap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Socket

class NavTcpClient(
    private val onInstruction: (NavInstruction) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: Socket? = null
    @Volatile private var shouldReconnect = false

    private val _status = MutableStateFlow("Waiting for bootstrap")
    val status: StateFlow<String> = _status.asStateFlow()

    fun connect(bootstrap: TransportBootstrap) {
        shouldReconnect = true
        scope.launch {
            while (shouldReconnect) {
                runCatching {
                    _status.value = "Connecting to ${bootstrap.host}:${bootstrap.port}"
                    socket = Socket(bootstrap.host, bootstrap.port)
                    _status.value = "Connected to ${bootstrap.host}"

                    val reader = BufferedReader(InputStreamReader(socket!!.getInputStream()))
                    while (shouldReconnect) {
                        val line = reader.readLine() ?: break
                        val instruction = NavSocketProtocol.decode(line) ?: continue
                        onInstruction(instruction)
                    }
                    _status.value = "Disconnected"
                }.onFailure {
                    Log.e("NavTcpClient", "Connection failed", it)
                    _status.value = "Connect failed: ${it.message ?: "unknown"}"
                }.also {
                    runCatching { socket?.close() }
                    socket = null
                }
                if (shouldReconnect) {
                    _status.value = "Retrying in 2s"
                    delay(2000)
                }
            }
        }
    }

    fun close() {
        shouldReconnect = false
        runCatching { socket?.close() }
        socket = null
    }
}
