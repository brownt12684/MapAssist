package com.mapassist.phone.transport

import android.util.Log
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavSocketProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket

object NavTcpServer {
    private const val TAG = "NavTcpServer"
    const val DEFAULT_PORT = 9384

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var writer: BufferedWriter? = null

    private val _status = MutableStateFlow("Idle")
    val status: StateFlow<String> = _status.asStateFlow()

    fun start(port: Int = DEFAULT_PORT) {
        if (serverSocket != null) {
            return
        }

        scope.launch {
            runCatching {
                serverSocket = ServerSocket(port)
                _status.value = "Listening on $port"
                while (true) {
                    val accepted = serverSocket?.accept() ?: break
                    replaceClient(accepted)
                }
            }.onFailure {
                Log.e(TAG, "Server failed", it)
                _status.value = "Server error: ${it.message ?: "unknown"}"
            }
        }
    }

    fun publish(instruction: NavInstruction) {
        scope.launch {
            val encoded = NavSocketProtocol.encode(instruction)
            val activeWriter = writer ?: return@launch
            runCatching {
                activeWriter.write(encoded)
                activeWriter.newLine()
                activeWriter.flush()
                _status.value = "Sent ${instruction.maneuver.name} ${instruction.distanceText}".trim()
            }.onFailure {
                Log.e(TAG, "Publish failed", it)
                _status.value = "Send failed: ${it.message ?: "unknown"}"
                clearClient()
            }
        }
    }

    private fun replaceClient(socket: Socket) {
        clearClient()
        clientSocket = socket
        writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
        _status.value = "Client connected: ${socket.inetAddress.hostAddress}"
    }

    private fun clearClient() {
        runCatching { writer?.close() }
        runCatching { clientSocket?.close() }
        writer = null
        clientSocket = null
    }
}
