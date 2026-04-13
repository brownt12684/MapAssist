package com.mapassist.shared

import java.nio.charset.StandardCharsets
import java.util.UUID

object NavBleTransportProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("0a43b908-cf09-4f1f-b2d4-6e8d5db11a01")
    val WRITE_CHARACTERISTIC_UUID: UUID = UUID.fromString("0a43b908-cf09-4f1f-b2d4-6e8d5db11a02")
    val NOTIFY_CHARACTERISTIC_UUID: UUID = UUID.fromString("0a43b908-cf09-4f1f-b2d4-6e8d5db11a03")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private const val CHUNK_SIZE = 180

    fun encodeMessage(message: String): List<ByteArray> {
        val source = message.toByteArray(StandardCharsets.UTF_8)
        val chunkPayloadSize = CHUNK_SIZE - 1
        val chunkCount = maxOf(1, (source.size + (chunkPayloadSize - 1)) / chunkPayloadSize)
        val chunks = ArrayList<ByteArray>(chunkCount)
        var offset = 0
        repeat(chunkCount) { index ->
            val isLast = index == chunkCount - 1
            val nextOffset = minOf(offset + chunkPayloadSize, source.size)
            val payloadLength = nextOffset - offset
            val chunk = ByteArray(payloadLength + 1)
            chunk[0] = when {
                isLast -> 0
                index == 0 -> 1
                else -> 2
            }
            if (payloadLength > 0) {
                System.arraycopy(source, offset, chunk, 1, payloadLength)
            }
            chunks += chunk
            offset = nextOffset
        }
        return chunks
    }

    fun decodeChunk(chunk: ByteArray, existingBuffer: ByteArray?): DecodeResult {
        if (chunk.isEmpty()) return DecodeResult(existingBuffer, null)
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

        return DecodeResult(
            nextBuffer = null,
            completeMessage = String(nextBuffer, StandardCharsets.UTF_8),
        )
    }

    data class DecodeResult(
        val nextBuffer: ByteArray?,
        val completeMessage: String?,
    )
}
