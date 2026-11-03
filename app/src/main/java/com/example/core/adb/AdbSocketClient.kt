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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket

/**
 * Robust TCP/TLS socket client managing low-level ADB packet framing,
 * RSA authorization handshake, STLS (Android 11+ Wireless Debugging TLS 1.3),
 * shell execution, and binary file streaming via the native ADB SYNC protocol.
 */
class AdbSocketClient(private val keyManager: AdbKeyManager) {

    private var socket: Socket? = null
    private var inputStream: BufferedInputStream? = null
    private var outputStream: BufferedOutputStream? = null

    private var lastHost: String = ""
    private var lastPort: Int = 5555
    private var negotiatedMaxPayload: Int = AdbProtocol.MAX_PAYLOAD

    private val localIdCounter = AtomicInteger(10)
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
            connectUnlocked(host, port, timeoutMs, onAwaitingAuth)
        }
    }

    private suspend fun connectUnlocked(
        host: String,
        port: Int = 5555,
        timeoutMs: Int = 10000,
        onAwaitingAuth: suspend () -> Unit = {}
    ): Result<String> {
        return try {
            disconnectInternal()
            lastHost = host
            lastPort = port

            val newSocket = Socket()
            newSocket.tcpNoDelay = true
            newSocket.keepAlive = true
            newSocket.soTimeout = 30000 // 30s read timeout to prevent infinite hangs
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
                sslSocket.soTimeout = 30000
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
                if (resp.arg1 > 0) {
                    negotiatedMaxPayload = resp.arg1.coerceIn(4096, AdbProtocol.MAX_PAYLOAD)
                }
                inputStream = BufferedInputStream(rawInput, 65536)
                outputStream = BufferedOutputStream(rawOutput, 65536)
                isConnected = true
                connectedDeviceBanner = String(resp.payload, Charsets.UTF_8).trim()
                Log.i(TAG, "Connected to Quest 3: $connectedDeviceBanner (maxPayload=$negotiatedMaxPayload)")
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

    /**
     * Automatically attempts to reconnect if the socket was dropped ("Broken pipe", "connection abort", etc.).
     */
    private suspend fun ensureConnectedUnlocked(): Boolean {
        val currentSocket = socket
        if (isConnected && currentSocket != null && currentSocket.isConnected && !currentSocket.isClosed) {
            return true
        }
        if (lastHost.isNotBlank()) {
            Log.i(TAG, "Attempting auto-reconnect to $lastHost:$lastPort...")
            return connectUnlocked(lastHost, lastPort, 6000).isSuccess
        }
        return false
    }

    /**
     * Executes a shell command on the Quest 3 and returns the stdout/stderr string.
     * Automatically retries once if the TCP socket was reset or broken.
     */
    suspend fun executeShell(command: String): Result<String> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            val firstTry = executeShellUnlocked(command)
            if (firstTry.isSuccess) {
                return@withContext firstTry
            }

            // If failed due to broken pipe / connection reset / EOF, try reconnecting once
            val errMsg = firstTry.exceptionOrNull()?.message ?: ""
            if (lastHost.isNotBlank() && (
                        errMsg.contains("Broken pipe", ignoreCase = true) ||
                        errMsg.contains("connection abort", ignoreCase = true) ||
                        errMsg.contains("Connection reset", ignoreCase = true) ||
                        errMsg.contains("Socket closed", ignoreCase = true) ||
                        errMsg.contains("ended unexpectedly", ignoreCase = true) ||
                        errMsg.contains("not connected", ignoreCase = true)
                    )
            ) {
                Log.w(TAG, "Socket dropped during '$command' ($errMsg). Auto-reconnecting to $lastHost:$lastPort...")
                if (connectUnlocked(lastHost, lastPort, 6000).isSuccess) {
                    return@withContext executeShellUnlocked(command)
                }
            }

            firstTry
        }
    }

    private fun executeShellUnlocked(command: String): Result<String> {
        if (!isConnected || socket == null) {
            return Result.failure(IllegalStateException("Quest 3 not connected"))
        }

        return try {
            val input = inputStream ?: return Result.failure(IllegalStateException("Input closed"))
            val output = outputStream ?: return Result.failure(IllegalStateException("Output closed"))

            val localId = localIdCounter.incrementAndGet()
            val shellPayload = "shell:$command\u0000".toByteArray(Charsets.UTF_8)
            val openMsg = AdbProtocol.createMessage(CMD_OPEN, localId, 0, shellPayload)
            writeMessage(output, openMsg)

            var remoteId = -1
            val outputBuffer = ByteArrayOutputStream()
            var sessionClosed = false

            while (!sessionClosed) {
                val msg = readMessage(input)

                // CRITICAL: Ignore late packets (such as trailing CLSE/OKAY) belonging to previous streams!
                if (msg.arg1 != localId) {
                    if (msg.command == CMD_WRTE && msg.arg0 != 0) {
                        val staleClse = AdbProtocol.createMessage(CMD_CLSE, msg.arg1, msg.arg0)
                        writeMessage(output, staleClse)
                    }
                    continue
                }

                when (msg.command) {
                    CMD_OKAY -> {
                        if (msg.arg0 != 0) {
                            remoteId = msg.arg0
                        }
                    }
                    CMD_WRTE -> {
                        if (msg.arg0 != 0) {
                            remoteId = msg.arg0
                        }
                        if (msg.payload.isNotEmpty()) {
                            outputBuffer.write(msg.payload)
                        }
                        // Acknowledge WRTE with OKAY
                        val okayMsg = AdbProtocol.createMessage(CMD_OKAY, localId, remoteId)
                        writeMessage(output, okayMsg)
                    }
                    CMD_CLSE -> {
                        val peerId = if (msg.arg0 != 0) msg.arg0 else remoteId
                        if (peerId > 0) {
                            val clseMsg = AdbProtocol.createMessage(CMD_CLSE, localId, peerId)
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
            disconnectInternal()
            Result.failure(e)
        }
    }

    /**
     * Sends the ADB 'tcpip:5555' service command to switch the Quest 3 adbd daemon
     * from a temporary dynamic Wireless Debugging port to fixed port 5555.
     */
    suspend fun enableTcpIpMode(port: Int = 5555): Result<String> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            if (!ensureConnectedUnlocked()) {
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
                    if (msg.arg1 != localId) continue

                    when (msg.command) {
                        CMD_OKAY -> if (msg.arg0 != 0) remoteId = msg.arg0
                        CMD_WRTE -> {
                            if (msg.arg0 != 0) remoteId = msg.arg0
                            outputBuffer.write(msg.payload)
                            val okayMsg = AdbProtocol.createMessage(CMD_OKAY, localId, remoteId)
                            writeMessage(output, okayMsg)
                        }
                        CMD_CLSE -> {
                            val peerId = if (msg.arg0 != 0) msg.arg0 else remoteId
                            if (peerId > 0) {
                                val clseMsg = AdbProtocol.createMessage(CMD_CLSE, localId, peerId)
                                writeMessage(output, clseMsg)
                            }
                            sessionClosed = true
                        }
                    }
                }

                Result.success(outputBuffer.toString(Charsets.UTF_8.name()).trim())
            } catch (_: Exception) {
                // adbd often closes the socket immediately when restarting on port 5555
                Result.success("Modo TCP/IP porta $port ativado")
            }
        }
    }

    /**
     * Streams binary file bytes from an InputStream to a remote file path on Quest 3
     * using the native ADB SYNC protocol ("sync:\0" -> SEND / DATA / DONE / OKAY).
     * Unlike 'shell:cat > file', SYNC is 100% binary-safe and never aborts on 0x03 (Ctrl+C) bytes.
     */
    suspend fun pushFileStream(
        source: InputStream,
        remotePath: String,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            if (!ensureConnectedUnlocked()) {
                return@withContext Result.failure(IllegalStateException("Quest 3 não está conectado"))
            }

            try {
                val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Input closed"))
                val output = outputStream ?: return@withContext Result.failure(IllegalStateException("Output closed"))

                val localId = localIdCounter.incrementAndGet()
                val syncOpenPayload = "sync:\u0000".toByteArray(Charsets.UTF_8)
                writeMessage(output, AdbProtocol.createMessage(CMD_OPEN, localId, 0, syncOpenPayload))

                // 1. Wait for OKAY on "sync:" stream
                var remoteId = -1
                while (remoteId == -1) {
                    val msg = readMessage(input)
                    if (msg.arg1 != localId) continue
                    when (msg.command) {
                        CMD_OKAY -> remoteId = msg.arg0
                        CMD_CLSE -> return@withContext Result.failure(
                            IllegalStateException("O Quest 3 recusou abrir o canal SYNC para transferência")
                        )
                    }
                }

                // 2. Send SYNC "SEND" header: ["SEND" (4B)][specLen (4B LE)]["<remotePath>,33206"]
                // 33206 = 0100666 octal (S_IFREG | rw-rw-rw-)
                val pathAndModeBytes = "$remotePath,33206".toByteArray(Charsets.UTF_8)
                val sendHeaderBuf = ByteBuffer.allocate(8 + pathAndModeBytes.size).order(ByteOrder.LITTLE_ENDIAN)
                sendHeaderBuf.put(SYNC_ID_SEND)
                sendHeaderBuf.putInt(pathAndModeBytes.size)
                sendHeaderBuf.put(pathAndModeBytes)

                writeSyncPacketAndWaitAck(input, output, localId, remoteId, sendHeaderBuf.array())

                // 3. Stream file content in binary DATA chunks (32 KB per chunk for smooth progress & high speed)
                val maxChunkSize = minOf(32 * 1024, (negotiatedMaxPayload - 64).coerceAtLeast(4096))
                val readBuffer = ByteArray(maxChunkSize)
                var transferred: Long = 0
                var bytesRead: Int

                while (source.read(readBuffer).also { bytesRead = it } != -1) {
                    if (bytesRead == 0) continue

                    val dataPacket = ByteBuffer.allocate(8 + bytesRead).order(ByteOrder.LITTLE_ENDIAN)
                    dataPacket.put(SYNC_ID_DATA)
                    dataPacket.putInt(bytesRead)
                    dataPacket.put(readBuffer, 0, bytesRead)

                    writeSyncPacketAndWaitAck(input, output, localId, remoteId, dataPacket.array())

                    transferred += bytesRead
                    if (totalBytes > 0) {
                        onProgress((transferred.toFloat() / totalBytes).coerceIn(0f, 1f))
                    }
                }

                // 4. Send SYNC "DONE" packet with mtime (seconds since epoch)
                val mtimeSec = (System.currentTimeMillis() / 1000L).toInt()
                val donePacket = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                donePacket.put(SYNC_ID_DONE)
                donePacket.putInt(mtimeSec)

                writeSyncPacketAndWaitAck(input, output, localId, remoteId, donePacket.array())

                // 5. Read final SYNC response ("OKAY" or "FAIL") inside CMD_WRTE from adbd
                val syncRespBytes = ByteArrayOutputStream()
                var statusReceived = false
                while (!statusReceived) {
                    val msg = readMessage(input)
                    if (msg.arg1 != localId) continue

                    when (msg.command) {
                        CMD_WRTE -> {
                            syncRespBytes.write(msg.payload)
                            writeMessage(output, AdbProtocol.createMessage(CMD_OKAY, localId, remoteId))
                            if (syncRespBytes.size() >= 8) {
                                statusReceived = true
                            }
                        }
                        CMD_CLSE -> {
                            writeMessage(output, AdbProtocol.createMessage(CMD_CLSE, localId, remoteId))
                            statusReceived = true
                        }
                    }
                }

                // 6. Close the SYNC stream cleanly
                writeMessage(output, AdbProtocol.createMessage(CMD_CLSE, localId, remoteId))

                val respArray = syncRespBytes.toByteArray()
                if (respArray.size >= 4) {
                    val statusTag = String(respArray, 0, 4, Charsets.US_ASCII)
                    if (statusTag == "FAIL") {
                        val errLen = if (respArray.size >= 8) {
                            ByteBuffer.wrap(respArray, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceAtLeast(0)
                        } else 0
                        val errMsg = if (respArray.size >= 8 + errLen && errLen > 0) {
                            String(respArray, 8, errLen, Charsets.UTF_8)
                        } else {
                            "Falha ao gravar em $remotePath"
                        }
                        return@withContext Result.failure(IllegalStateException("ADB SYNC FAIL: $errMsg"))
                    }
                }

                onProgress(1.0f)
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Push stream error for $remotePath", e)
                disconnectInternal()
                Result.failure(e)
            }
        }
    }

    private fun writeSyncPacketAndWaitAck(
        input: InputStream,
        output: OutputStream,
        localId: Int,
        remoteId: Int,
        payload: ByteArray
    ) {
        val writeMsg = AdbProtocol.createMessage(CMD_WRTE, localId, remoteId, payload)
        writeMessage(output, writeMsg)

        while (true) {
            val ackMsg = readMessage(input)
            if (ackMsg.arg1 != localId) continue
            when (ackMsg.command) {
                CMD_OKAY -> return
                CMD_WRTE -> {
                    // If adbd sends an early FAIL message during write, acknowledge and extract it
                    writeMessage(output, AdbProtocol.createMessage(CMD_OKAY, localId, remoteId))
                    if (ackMsg.payload.size >= 4 && String(ackMsg.payload, 0, 4, Charsets.US_ASCII) == "FAIL") {
                        val reason = if (ackMsg.payload.size > 8) {
                            String(ackMsg.payload, 8, ackMsg.payload.size - 8, Charsets.UTF_8)
                        } else "Permissão negada ou disco cheio"
                        throw IllegalStateException("Quest 3 recusou gravação: $reason")
                    }
                }
                CMD_CLSE -> {
                    writeMessage(output, AdbProtocol.createMessage(CMD_CLSE, localId, remoteId))
                    throw IllegalStateException("Quest 3 encerrou o stream de transferência prematuramente")
                }
            }
        }
    }

    /**
     * Pulls a binary file from Quest 3 to a local OutputStream using the native ADB SYNC protocol
     * ("sync:\0" -> RECV / DATA / DONE).
     */
    suspend fun pullFileStream(
        remotePath: String,
        destination: OutputStream,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            if (!ensureConnectedUnlocked()) {
                return@withContext Result.failure(IllegalStateException("Quest 3 não está conectado"))
            }

            try {
                val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Input closed"))
                val output = outputStream ?: return@withContext Result.failure(IllegalStateException("Output closed"))

                val localId = localIdCounter.incrementAndGet()
                val syncOpenPayload = "sync:\u0000".toByteArray(Charsets.UTF_8)
                writeMessage(output, AdbProtocol.createMessage(CMD_OPEN, localId, 0, syncOpenPayload))

                var remoteId = -1
                while (remoteId == -1) {
                    val msg = readMessage(input)
                    if (msg.arg1 != localId) continue
                    when (msg.command) {
                        CMD_OKAY -> remoteId = msg.arg0
                        CMD_CLSE -> return@withContext Result.failure(
                            IllegalStateException("O Quest 3 recusou abrir o canal SYNC para download")
                        )
                    }
                }

                // Send SYNC "RECV" request: ["RECV" (4B)][pathLen (4B LE)][remotePath]
                val pathBytes = remotePath.toByteArray(Charsets.UTF_8)
                val recvBuf = ByteBuffer.allocate(8 + pathBytes.size).order(ByteOrder.LITTLE_ENDIAN)
                recvBuf.put(SYNC_ID_RECV)
                recvBuf.putInt(pathBytes.size)
                recvBuf.put(pathBytes)

                writeSyncPacketAndWaitAck(input, output, localId, remoteId, recvBuf.array())

                // Parse incoming SYNC stream ("DATA" + 4B len + data, "DONE" + 4B, or "FAIL" + 4B len + msg)
                val pendingBuffer = ByteArrayOutputStream()
                var receivedFileBytes: Long = 0
                var done = false

                while (!done) {
                    val msg = readMessage(input)
                    if (msg.arg1 != localId) continue

                    when (msg.command) {
                        CMD_WRTE -> {
                            writeMessage(output, AdbProtocol.createMessage(CMD_OKAY, localId, remoteId))
                            if (msg.payload.isNotEmpty()) {
                                pendingBuffer.write(msg.payload)
                            }

                            var bufBytes = pendingBuffer.toByteArray()
                            var offset = 0
                            while (bufBytes.size - offset >= 8) {
                                val tag = String(bufBytes, offset, 4, Charsets.US_ASCII)
                                val chunkLen = ByteBuffer.wrap(bufBytes, offset + 4, 4)
                                    .order(ByteOrder.LITTLE_ENDIAN).int

                                when (tag) {
                                    "DATA" -> {
                                        if (bufBytes.size - offset < 8 + chunkLen) {
                                            // Wait for more WRTE packets to complete this DATA chunk
                                            break
                                        }
                                        destination.write(bufBytes, offset + 8, chunkLen)
                                        receivedFileBytes += chunkLen
                                        if (totalBytes > 0) {
                                            onProgress((receivedFileBytes.toFloat() / totalBytes).coerceIn(0f, 1f))
                                        }
                                        offset += 8 + chunkLen
                                    }
                                    "DONE" -> {
                                        offset += 8
                                        done = true
                                        break
                                    }
                                    "FAIL" -> {
                                        if (bufBytes.size - offset < 8 + chunkLen) {
                                            break
                                        }
                                        val errStr = String(bufBytes, offset + 8, chunkLen, Charsets.UTF_8)
                                        writeMessage(output, AdbProtocol.createMessage(CMD_CLSE, localId, remoteId))
                                        return@withContext Result.failure(IllegalStateException("ADB RECV FAIL: $errStr"))
                                    }
                                    else -> {
                                        throw IllegalStateException("Cabeçalho SYNC inválido durante download: $tag")
                                    }
                                }
                            }

                            if (offset > 0) {
                                pendingBuffer.reset()
                                if (offset < bufBytes.size) {
                                    pendingBuffer.write(bufBytes, offset, bufBytes.size - offset)
                                }
                            }
                        }
                        CMD_CLSE -> {
                            writeMessage(output, AdbProtocol.createMessage(CMD_CLSE, localId, remoteId))
                            done = true
                        }
                    }
                }

                writeMessage(output, AdbProtocol.createMessage(CMD_CLSE, localId, remoteId))
                destination.flush()
                onProgress(1.0f)
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Pull file error for $remotePath", e)
                disconnectInternal()
                Result.failure(e)
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            lastHost = ""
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
                if (count == -1) throw IllegalStateException("Socket payload ended unexpectedly")
                readPayload += count
            }
            return headerMsg.copy(payload = payloadBytes)
        }
        return headerMsg
    }

    companion object {
        private const val TAG = "AdbSocketClient"
        private val SYNC_ID_SEND = byteArrayOf('S'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte())
        private val SYNC_ID_RECV = byteArrayOf('R'.code.toByte(), 'E'.code.toByte(), 'C'.code.toByte(), 'V'.code.toByte())
        private val SYNC_ID_DATA = byteArrayOf('D'.code.toByte(), 'A'.code.toByte(), 'T'.code.toByte(), 'A'.code.toByte())
        private val SYNC_ID_DONE = byteArrayOf('D'.code.toByte(), 'O'.code.toByte(), 'N'.code.toByte(), 'E'.code.toByte())
    }
}
