package com.example.core.adb

import android.util.Log
import com.example.core.adb.AdbProtocol.CMD_AUTH
import com.example.core.adb.AdbProtocol.CMD_CLSE
import com.example.core.adb.AdbProtocol.CMD_CNXN
import com.example.core.adb.AdbProtocol.CMD_OKAY
import com.example.core.adb.AdbProtocol.CMD_OPEN
import com.example.core.adb.AdbProtocol.CMD_STLS
import com.example.core.adb.AdbProtocol.CMD_WRTE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket

/**
 * Robust TCP/TLS socket client managing low-level ADB packet framing,
 * RSA authorization handshake, STLS (Android 11+ Wireless Debugging TLS 1.3),
 * shell execution, and file streaming.
 */
class AdbSocketClient(private val keyManager: AdbKeyManager) {

    private var socket: Socket? = null
    private var inputStream: BufferedInputStream? = null
    private var outputStream: BufferedOutputStream? = null

    private val localIdCounter = AtomicInteger(1)
    private val socketMutex = Mutex()

    var isConnected: Boolean = false
        private set

    var connectedDeviceBanner: String = ""
        private set

    /**
     * Connects to Meta Quest 3 over TCP (port 5555 or Wireless Debugging dynamic port)
     * and performs RSA AUTH or STLS (TLS 1.3) handshake.
     * @param onAwaitingAuth Callback invoked when Quest 3 needs user confirmation in VR.
     */
    suspend fun connect(
        host: String,
        port: Int = 5555,
        timeoutMs: Int = 10000,
        onAwaitingAuth: suspend () -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            try {
                disconnectInternal()

                val newSocket = Socket()
                newSocket.tcpNoDelay = true
                newSocket.keepAlive = true
                newSocket.connect(InetSocketAddress(host, port), timeoutMs)

                // Use unbuffered streams during handshake so SSLSocket upgrade doesn't lose buffered bytes
                var rawInput = newSocket.getInputStream()
                var rawOutput = newSocket.getOutputStream()

                socket = newSocket

                // Step 1: Send initial CNXN message
                val connectPayload = "host::QuestCommander\u0000".toByteArray(Charsets.UTF_8)
                val cnxnMsg = AdbProtocol.createMessage(
                    command = CMD_CNXN,
                    arg0 = AdbProtocol.CONNECT_VERSION,
                    arg1 = AdbProtocol.MAX_PAYLOAD,
                    payload = connectPayload
                )
                writeMessage(rawOutput, cnxnMsg)

                // Step 2: Read response
                var resp = readMessage(rawInput)
                Log.d(TAG, "Initial response: ${resp.commandName()}")

                // Android 11+ / Quest 3 Wireless Debugging TLS upgrade (STLS)
                if (resp.command == CMD_STLS) {
                    Log.d(TAG, "Server requested STLS upgrade, sending STLS response and starting TLS 1.3...")
                    val stlsReply = AdbProtocol.createMessage(
                        command = CMD_STLS,
                        arg0 = AdbProtocol.STLS_VERSION,
                        arg1 = 0
                    )
                    writeMessage(rawOutput, stlsReply)

                    val sslContext = keyManager.createSslContext()
                    val sslSocket = sslContext.socketFactory.createSocket(
                        newSocket,
                        host,
                        port,
                        true
                    ) as SSLSocket
                    sslSocket.useClientMode = true
                    sslSocket.startHandshake()

                    socket = sslSocket
                    rawInput = sslSocket.inputStream
                    rawOutput = sslSocket.outputStream

                    resp = readMessage(rawInput)
                    Log.d(TAG, "Post-STLS response: ${resp.commandName()}")
                }

                if (resp.command == CMD_AUTH) {
                    val token = resp.payload
                    val keyPair = keyManager.getOrCreateKeyPair()

                    // Try signature first
                    try {
                        val signature = keyManager.signToken(token, keyPair.private)
                        val authSigMsg = AdbProtocol.createMessage(
                            command = CMD_AUTH,
                            arg0 = AdbProtocol.AUTH_TYPE_SIGNATURE,
                            arg1 = 0,
                            payload = signature
                        )
                        writeMessage(rawOutput, authSigMsg)
                        resp = readMessage(rawInput)
                        Log.d(TAG, "Signature response: ${resp.commandName()}")
                    } catch (e: Exception) {
                        Log.w(TAG, "Signature authentication failed, falling back to public key", e)
                    }

                    // If signature was not accepted, send public key
                    if (resp.command == CMD_AUTH) {
                        onAwaitingAuth()
                        val pubKeyPayload = keyManager.getAdbPublicKeyPayload(keyPair.public)
                        val authPubMsg = AdbProtocol.createMessage(
                            command = CMD_AUTH,
                            arg0 = AdbProtocol.AUTH_TYPE_RSAPUBLICKEY,
                            arg1 = 0,
                            payload = pubKeyPayload
                        )
                        writeMessage(rawOutput, authPubMsg)

                        // Wait for CNXN after user taps "Allow" inside Quest 3
                        resp = readMessage(rawInput)
                        Log.d(TAG, "PublicKey response: ${resp.commandName()}")
                    }
                }

                if (resp.command == CMD_CNXN) {
                    inputStream = BufferedInputStream(rawInput, 65536)
                    outputStream = BufferedOutputStream(rawOutput, 65536)
                    isConnected = true
                    connectedDeviceBanner = String(resp.payload, Charsets.UTF_8).trim()
                    Log.i(TAG, "Connected to Quest 3: $connectedDeviceBanner")
                    Result.success(connectedDeviceBanner)
                } else {
                    disconnectInternal()
                    Result.failure(IllegalStateException("Resposta de handshake inesperada: ${resp.commandName()}"))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to connect to Quest 3 at $host:$port", e)
                disconnectInternal()
                Result.failure(e)
            }
        }
    }

    /**
     * Executes a shell command on the Quest 3 and returns the stdout/stderr string.
     */
    suspend fun executeShell(command: String): Result<String> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            if (!isConnected || socket == null) {
                return@withContext Result.failure(IllegalStateException("Quest 3 is not connected"))
            }

            try {
                val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Input closed"))
                val output = outputStream ?: return@withContext Result.failure(IllegalStateException("Output closed"))

                val localId = localIdCounter.incrementAndGet()
                val shellPayload = "shell:$command\u0000".toByteArray(Charsets.UTF_8)
                val openMsg = AdbProtocol.createMessage(CMD_OPEN, localId, 0, shellPayload)
                writeMessage(output, openMsg)

                var remoteId = -1
                val outputBuffer = ByteArrayOutputStream()
                var sessionClosed = false

                while (!sessionClosed) {
                    val msg = readMessage(input)
                    when (msg.command) {
                        CMD_OKAY -> {
                            remoteId = msg.arg0
                        }
                        CMD_WRTE -> {
                            if (remoteId == -1) remoteId = msg.arg0
                            outputBuffer.write(msg.payload)
                            // Acknowledge WRTE with OKAY
                            val okayMsg = AdbProtocol.createMessage(CMD_OKAY, localId, remoteId)
                            writeMessage(output, okayMsg)
                        }
                        CMD_CLSE -> {
                            if (remoteId != -1) {
                                val clseMsg = AdbProtocol.createMessage(CMD_CLSE, localId, remoteId)
                                writeMessage(output, clseMsg)
                            }
                            sessionClosed = true
                        }
                    }
                }

                val resultString = outputBuffer.toString(Charsets.UTF_8.name())
                Result.success(resultString)
            } catch (e: Exception) {
                Log.e(TAG, "Shell execution error: $command", e)
                Result.failure(e)
            }
        }
    }

    /**
     * Sends the ADB 'tcpip:5555' service command to switch the Quest 3 adbd daemon
     * from a temporary dynamic Wireless Debugging port to fixed port 5555.
     */
    suspend fun enableTcpIpMode(port: Int = 5555): Result<String> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            if (!isConnected || socket == null) {
                return@withContext Result.failure(IllegalStateException("Quest 3 não está conectado"))
            }

            try {
                val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Input closed"))
                val output = outputStream ?: return@withContext Result.failure(IllegalStateException("Output closed"))

                val localId = localIdCounter.incrementAndGet()
                val payload = "tcpip:$port\u0000".toByteArray(Charsets.UTF_8)
                val openMsg = AdbProtocol.createMessage(CMD_OPEN, localId, 0, payload)
                writeMessage(output, openMsg)

                val outputBuffer = ByteArrayOutputStream()
                var remoteId = -1
                var sessionClosed = false

                while (!sessionClosed) {
                    val msg = readMessage(input)
                    when (msg.command) {
                        CMD_OKAY -> remoteId = msg.arg0
                        CMD_WRTE -> {
                            if (remoteId == -1) remoteId = msg.arg0
                            outputBuffer.write(msg.payload)
                            val okayMsg = AdbProtocol.createMessage(CMD_OKAY, localId, remoteId)
                            writeMessage(output, okayMsg)
                        }
                        CMD_CLSE -> {
                            if (remoteId != -1) {
                                val clseMsg = AdbProtocol.createMessage(CMD_CLSE, localId, remoteId)
                                writeMessage(output, clseMsg)
                            }
                            sessionClosed = true
                        }
                    }
                }

                Result.success(outputBuffer.toString(Charsets.UTF_8.name()).trim())
            } catch (e: Exception) {
                // adbd often closes the socket immediately when restarting on port 5555
                Result.success("Modo TCP/IP porta $port ativado")
            }
        }
    }

    /**
     * Streams bytes from an InputStream to a remote file path on Quest 3 via shell 'cat'.
     */
    suspend fun pushFileStream(
        source: InputStream,
        remotePath: String,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            if (!isConnected) return@withContext Result.failure(IllegalStateException("Not connected"))

            try {
                val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Input closed"))
                val output = outputStream ?: return@withContext Result.failure(IllegalStateException("Output closed"))

                val localId = localIdCounter.incrementAndGet()
                val cmd = "shell:cat > \"$remotePath\"\u0000".toByteArray(Charsets.UTF_8)
                val openMsg = AdbProtocol.createMessage(CMD_OPEN, localId, 0, cmd)
                writeMessage(output, openMsg)

                // Wait for OKAY
                var remoteId = -1
                while (remoteId == -1) {
                    val msg = readMessage(input)
                    if (msg.command == CMD_OKAY) {
                        remoteId = msg.arg0
                    } else if (msg.command == CMD_CLSE) {
                        return@withContext Result.failure(IllegalStateException("Remote closed stream prematurely"))
                    }
                }

                val buffer = ByteArray(AdbProtocol.MAX_PAYLOAD)
                var bytesRead: Int
                var transferred: Long = 0

                while (source.read(buffer).also { bytesRead = it } != -1) {
                    val chunk = if (bytesRead == buffer.size) buffer else buffer.copyOf(bytesRead)
                    val writeMsg = AdbProtocol.createMessage(CMD_WRTE, localId, remoteId, chunk)
                    writeMessage(output, writeMsg)

                    // Wait for OKAY acknowledgment from Quest
                    var acked = false
                    while (!acked) {
                        val ackMsg = readMessage(input)
                        if (ackMsg.command == CMD_OKAY) {
                            acked = true
                        } else if (ackMsg.command == CMD_CLSE) {
                            return@withContext Result.failure(IllegalStateException("Remote closed during write"))
                        }
                    }

                    transferred += bytesRead
                    if (totalBytes > 0) {
                        onProgress((transferred.toFloat() / totalBytes).coerceIn(0f, 1f))
                    }
                }

                // Send CLSE to finish writing to stdin
                val clseMsg = AdbProtocol.createMessage(CMD_CLSE, localId, remoteId)
                writeMessage(output, clseMsg)

                // Drain until remote CLSE
                var finished = false
                while (!finished) {
                    val msg = readMessage(input)
                    if (msg.command == CMD_CLSE) {
                        finished = true
                    }
                }

                onProgress(1.0f)
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Push stream error for $remotePath", e)
                Result.failure(e)
            }
        }
    }

    /**
     * Pulls a file from Quest 3 to a local OutputStream via shell 'cat'.
     */
    suspend fun pullFileStream(
        remotePath: String,
        destination: OutputStream,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            if (!isConnected) return@withContext Result.failure(IllegalStateException("Not connected"))

            try {
                val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Input closed"))
                val output = outputStream ?: return@withContext Result.failure(IllegalStateException("Output closed"))

                val localId = localIdCounter.incrementAndGet()
                val cmd = "shell:cat \"$remotePath\"\u0000".toByteArray(Charsets.UTF_8)
                val openMsg = AdbProtocol.createMessage(CMD_OPEN, localId, 0, cmd)
                writeMessage(output, openMsg)

                var remoteId = -1
                var receivedBytes: Long = 0
                var sessionClosed = false

                while (!sessionClosed) {
                    val msg = readMessage(input)
                    when (msg.command) {
                        CMD_OKAY -> {
                            remoteId = msg.arg0
                        }
                        CMD_WRTE -> {
                            if (remoteId == -1) remoteId = msg.arg0
                            destination.write(msg.payload)
                            receivedBytes += msg.payload.size
                            if (totalBytes > 0) {
                                onProgress((receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f))
                            }
                            val ackMsg = AdbProtocol.createMessage(CMD_OKAY, localId, remoteId)
                            writeMessage(output, ackMsg)
                        }
                        CMD_CLSE -> {
                            if (remoteId != -1) {
                                val clseMsg = AdbProtocol.createMessage(CMD_CLSE, localId, remoteId)
                                writeMessage(output, clseMsg)
                            }
                            sessionClosed = true
                        }
                    }
                }
                destination.flush()
                onProgress(1.0f)
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Pull file error for $remotePath", e)
                Result.failure(e)
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            disconnectInternal()
        }
    }

    private fun disconnectInternal() {
        try {
            socket?.close()
        } catch (_: Exception) {}
        socket = null
        inputStream = null
        outputStream = null
        isConnected = false
        connectedDeviceBanner = ""
    }

    private fun writeMessage(output: OutputStream, message: AdbProtocol.AdbMessage) {
        val bytes = AdbProtocol.serializeMessage(message)
        output.write(bytes)
        output.flush()
    }

    private fun readMessage(input: InputStream): AdbProtocol.AdbMessage {
        val headerBytes = ByteArray(AdbProtocol.HEADER_LENGTH)
        var readHeader = 0
        while (readHeader < AdbProtocol.HEADER_LENGTH) {
            val count = input.read(headerBytes, readHeader, AdbProtocol.HEADER_LENGTH - readHeader)
            if (count == -1) throw IllegalStateException("Socket stream ended unexpectedly")
            readHeader += count
        }

        val headerMsg = AdbProtocol.parseHeader(headerBytes)
        if (headerMsg.length > 0) {
            val payloadBytes = ByteArray(headerMsg.length)
            var readPayload = 0
            while (readPayload < headerMsg.length) {
                val count = input.read(payloadBytes, readPayload, headerMsg.length - readPayload)
                if (count == -1) throw IllegalStateException("Socket stream ended during payload")
                readPayload += count
            }
            return headerMsg.copy(payload = payloadBytes)
        }
        return headerMsg
    }

    companion object {
        private const val TAG = "AdbSocketClient"
    }
}
