package com.example.core.adb

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Android Debug Bridge (ADB) Protocol constants and packet framing.
 * Standard 24-byte message header:
 * [command: 4B][arg0: 4B][arg1: 4B][data_length: 4B][data_check: 4B][magic: 4B]
 */
object AdbProtocol {
    const val HEADER_LENGTH = 24
    const val MAX_PAYLOAD = 256 * 1024 // 256 KB modern ADB payload size
    const val SYNC_DATA_MAX = 64 * 1024 // 64 KB max chunk per SYNC DATA packet

    // ADB Commands (32-bit little endian)
    const val CMD_SYNC = 0x434e5953  // "SYNC"
    const val CMD_CNXN = 0x4e584e43  // "CNXN"
    const val CMD_OPEN = 0x4e45504f  // "OPEN"
    const val CMD_OKAY = 0x59414b4f  // "OKAY"
    const val CMD_CLSE = 0x45534c43  // "CLSE"
    const val CMD_WRTE = 0x45545257  // "WRTE"
    const val CMD_AUTH = 0x48545541  // "AUTH"
    const val CMD_STLS = 0x534c5453  // "STLS" (Android 11+ Wireless Debugging TLS upgrade)

    // ADB Protocol Versions
    const val CONNECT_VERSION = 0x01000000
    const val STLS_VERSION = 0x01000000
    const val VERSION_SKIP_CHECKSUM = 0x01000001

    // AUTH Subtypes
    const val AUTH_TYPE_TOKEN = 1
    const val AUTH_TYPE_SIGNATURE = 2
    const val AUTH_TYPE_RSAPUBLICKEY = 3

    /**
     * Represents an ADB message packet with a 24-byte header and optional data payload.
     */
    data class AdbMessage(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val length: Int,
        val check: Int,
        val magic: Int,
        val payload: ByteArray = ByteArray(0)
    ) {
        val isValid: Boolean
            get() = (command xor -0x1) == magic && payload.size == length

        fun commandName(): String = when (command) {
            CMD_SYNC -> "SYNC"
            CMD_CNXN -> "CNXN"
            CMD_OPEN -> "OPEN"
            CMD_OKAY -> "OKAY"
            CMD_CLSE -> "CLSE"
            CMD_WRTE -> "WRTE"
            CMD_AUTH -> "AUTH"
            CMD_STLS -> "STLS"
            else -> "UNKNOWN(0x${Integer.toHexString(command)})"
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as AdbMessage
            return command == other.command &&
                    arg0 == other.arg0 &&
                    arg1 == other.arg1 &&
                    length == other.length &&
                    check == other.check &&
                    magic == other.magic &&
                    payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = command
            result = 31 * result + arg0
            result = 31 * result + arg1
            result = 31 * result + length
            result = 31 * result + check
            result = 31 * result + magic
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    /**
     * Calculates the ADB payload checksum (sum of all unsigned bytes).
     */
    fun calculateChecksum(data: ByteArray): Int {
        var sum = 0
        for (b in data) {
            sum += (b.toInt() and 0xFF)
        }
        return sum
    }

    /**
     * Creates an ADB message with calculated checksum and magic fields.
     */
    fun createMessage(command: Int, arg0: Int, arg1: Int, payload: ByteArray = ByteArray(0)): AdbMessage {
        val check = calculateChecksum(payload)
        val magic = command xor -0x1
        return AdbMessage(
            command = command,
            arg0 = arg0,
            arg1 = arg1,
            length = payload.size,
            check = check,
            magic = magic,
            payload = payload
        )
    }

    /**
     * Serializes an AdbMessage into a byte array ready for socket transmission.
     */
    fun serializeMessage(msg: AdbMessage): ByteArray {
        val buffer = ByteBuffer.allocate(HEADER_LENGTH + msg.payload.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(msg.command)
        buffer.putInt(msg.arg0)
        buffer.putInt(msg.arg1)
        buffer.putInt(msg.length)
        buffer.putInt(msg.check)
        buffer.putInt(msg.magic)
        if (msg.payload.isNotEmpty()) {
            buffer.put(msg.payload)
        }
        return buffer.array()
    }

    /**
     * Parses a 24-byte header buffer into an AdbMessage without payload.
     */
    fun parseHeader(headerBytes: ByteArray): AdbMessage {
        require(headerBytes.size >= HEADER_LENGTH) { "Header buffer too small" }
        val buffer = ByteBuffer.wrap(headerBytes, 0, HEADER_LENGTH).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val length = buffer.int
        val check = buffer.int
        val magic = buffer.int
        return AdbMessage(command, arg0, arg1, length, check, magic)
    }
}
