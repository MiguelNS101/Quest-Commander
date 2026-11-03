package com.example.core.adb

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import com.example.core.adb.AdbProtocol.CMD_AUTH
import com.example.core.adb.AdbProtocol.CMD_CLSE
import com.example.core.adb.AdbProtocol.CMD_CNXN
import com.example.core.adb.AdbProtocol.CMD_OKAY
import com.example.core.adb.AdbProtocol.CMD_OPEN
import com.example.core.adb.AdbProtocol.CMD_WRTE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Enables ADB over Wi-Fi (port 5555) on Meta Quest 3 directly from the Android phone
 * using a standard USB-C to USB-C cable (USB OTG), eliminating the need for a PC.
 */
class UsbAdbActivator(
    private val context: Context,
    private val keyManager: AdbKeyManager
) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager

    companion object {
        private const val TAG = "UsbAdbActivator"
        const val ACTION_USB_PERMISSION = "com.example.questcommander.USB_PERMISSION"
        private const val ADB_CLASS = 0xFF
        private const val ADB_SUBCLASS = 0x42
        private const val ADB_PROTOCOL = 0x01
        private const val USB_TIMEOUT_MS = 15000
    }

    data class UsbActivationResult(
        val success: Boolean,
        val detectedQuestIp: String?,
        val message: String
    )

    /**
     * Finds a connected USB device (Meta Quest 3) that exposes an ADB interface.
     */
    fun findAdbUsbDevice(): Pair<UsbDevice, UsbInterface>? {
        val deviceList = usbManager.deviceList ?: return null
        for (device in deviceList.values) {
            for (i in 0 until device.interfaceCount) {
                val intf = device.getInterface(i)
                if (intf.interfaceClass == ADB_CLASS &&
                    intf.interfaceSubclass == ADB_SUBCLASS &&
                    intf.interfaceProtocol == ADB_PROTOCOL
                ) {
                    return Pair(device, intf)
                }
            }
        }
        return null
    }

    fun hasUsbPermission(device: UsbDevice): Boolean {
        return usbManager.hasPermission(device)
    }

    fun requestUsbPermission(device: UsbDevice) {
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            PendingIntent.FLAG_IMMUTABLE
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val pendingIntent = PendingIntent.getBroadcast(context, 0, intent, flags)
        usbManager.requestPermission(device, pendingIntent)
    }

    /**
     * Connects to the Quest 3 over USB OTG, authenticates with our RSA key,
     * reads the Quest 3's Wi-Fi IP, and activates TCP/IP mode on port 5555 (`tcpip:5555`).
     */
    suspend fun activateTcpIp5555OverUsb(
        onStatusUpdate: (String) -> Unit
    ): Result<UsbActivationResult> = withContext(Dispatchers.IO) {
        val found = findAdbUsbDevice()
            ?: return@withContext Result.failure(
                IllegalStateException(
                    "Nenhum Quest 3 detectado no cabo USB. Conecte um cabo USB-C entre o celular e o Quest 3 (com Depuração USB ativa)."
                )
            )

        val (device, adbInterface) = found
        if (!usbManager.hasPermission(device)) {
            requestUsbPermission(device)
            return@withContext Result.failure(
                IllegalStateException(
                    "Permissão USB solicitada na tela do celular. Toque em 'Permitir' no popup e clique no botão novamente!"
                )
            )
        }

        var epIn: UsbEndpoint? = null
        var epOut: UsbEndpoint? = null
        for (i in 0 until adbInterface.endpointCount) {
            val ep = adbInterface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                else if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
            }
        }

        if (epIn == null || epOut == null) {
            return@withContext Result.failure(IllegalStateException("Endpoints USB Bulk não encontrados no Quest 3"))
        }

        val connection = usbManager.openDevice(device)
            ?: return@withContext Result.failure(IllegalStateException("Falha ao abrir conexão USB com o Quest 3"))

        try {
            if (!connection.claimInterface(adbInterface, true)) {
                return@withContext Result.failure(IllegalStateException("Não foi possível reivindicar a interface ADB USB"))
            }

            onStatusUpdate("Enviando handshake ADB via Cabo USB...")
            val connectPayload = "host::QuestCommander\u0000".toByteArray(Charsets.UTF_8)
            val cnxnMsg = AdbProtocol.createMessage(
                command = CMD_CNXN,
                arg0 = AdbProtocol.CONNECT_VERSION,
                arg1 = AdbProtocol.MAX_PAYLOAD,
                payload = connectPayload
            )
            writeUsbMessage(connection, epOut, cnxnMsg)

            var resp = readUsbMessage(connection, epIn)
            if (resp.command == CMD_AUTH) {
                val keyPair = keyManager.getOrCreateKeyPair()
                val signature = keyManager.signToken(resp.payload, keyPair.private)
                val authSigMsg = AdbProtocol.createMessage(
                    command = CMD_AUTH,
                    arg0 = AdbProtocol.AUTH_TYPE_SIGNATURE,
                    arg1 = 0,
                    payload = signature
                )
                writeUsbMessage(connection, epOut, authSigMsg)
                resp = readUsbMessage(connection, epIn)

                if (resp.command == CMD_AUTH) {
                    onStatusUpdate("Coloque o Quest 3 e toque em 'Permitir depuração USB'...")
                    val pubKeyPayload = keyManager.getAdbPublicKeyPayload(keyPair.public)
                    val authPubMsg = AdbProtocol.createMessage(
                        command = CMD_AUTH,
                        arg0 = AdbProtocol.AUTH_TYPE_RSAPUBLICKEY,
                        arg1 = 0,
                        payload = pubKeyPayload
                    )
                    writeUsbMessage(connection, epOut, authPubMsg)
                    resp = readUsbMessage(connection, epIn)
                }
            }

            if (resp.command != CMD_CNXN) {
                return@withContext Result.failure(
                    IllegalStateException("Autorização ADB recusada ou falhou: ${resp.commandName()}")
                )
            }

            // Step 2: Query Quest 3's Wi-Fi IP via shell:ip route
            onStatusUpdate("Lendo endereço IP Wi-Fi do Quest 3...")
            val ipOutput = executeUsbShell(connection, epIn, epOut, localId = 10, "ip -f inet addr show wlan0")
            val detectedIp = Regex("""inet\s+(\d+\.\d+\.\d+\.\d+)""")
                .find(ipOutput)
                ?.groupValues
                ?.getOrNull(1)

            // Step 3: Send tcpip:5555 to open port 5555 over Wi-Fi!
            onStatusUpdate("Ativando porta 5555 (tcpip:5555) no Quest 3...")
            val tcpipPayload = "tcpip:5555\u0000".toByteArray(Charsets.UTF_8)
            val openTcpIp = AdbProtocol.createMessage(CMD_OPEN, 11, 0, tcpipPayload)
            writeUsbMessage(connection, epOut, openTcpIp)

            try {
                readUsbMessage(connection, epIn)
            } catch (_: Exception) {
                // adbd restarts on port 5555 and resets USB
            }

            Result.success(
                UsbActivationResult(
                    success = true,
                    detectedQuestIp = detectedIp,
                    message = if (detectedIp != null) {
                        "ADB Wi-Fi (Porta 5555) ativado com sucesso! IP do Quest 3 detectado: $detectedIp. Já pode desconectar o cabo USB!"
                    } else {
                        "ADB Wi-Fi (Porta 5555) ativado com sucesso! Já pode desconectar o cabo USB e conectar pelo Wi-Fi!"
                    }
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "USB ADB activation failed", e)
            Result.failure(e)
        } finally {
            try {
                connection.releaseInterface(adbInterface)
                connection.close()
            } catch (_: Exception) {}
        }
    }

    private fun executeUsbShell(
        connection: UsbDeviceConnection,
        epIn: UsbEndpoint,
        epOut: UsbEndpoint,
        localId: Int,
        cmd: String
    ): String {
        val payload = "shell:$cmd\u0000".toByteArray(Charsets.UTF_8)
        writeUsbMessage(connection, epOut, AdbProtocol.createMessage(CMD_OPEN, localId, 0, payload))
        val out = ByteArrayOutputStream()
        var remoteId = -1
        var closed = false
        var safetyCount = 0
        while (!closed && safetyCount < 30) {
            safetyCount++
            val msg = readUsbMessage(connection, epIn)
            when (msg.command) {
                CMD_OKAY -> remoteId = msg.arg0
                CMD_WRTE -> {
                    if (remoteId == -1) remoteId = msg.arg0
                    out.write(msg.payload)
                    writeUsbMessage(connection, epOut, AdbProtocol.createMessage(CMD_OKAY, localId, remoteId))
                }
                CMD_CLSE -> {
                    if (remoteId != -1) {
                        writeUsbMessage(connection, epOut, AdbProtocol.createMessage(CMD_CLSE, localId, remoteId))
                    }
                    closed = true
                }
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun writeUsbMessage(
        connection: UsbDeviceConnection,
        epOut: UsbEndpoint,
        msg: AdbProtocol.AdbMessage
    ) {
        // Over USB, ADB sends the 24-byte header first, followed by the payload in a second transfer
        val fullBytes = AdbProtocol.serializeMessage(msg)
        val header = fullBytes.copyOfRange(0, AdbProtocol.HEADER_LENGTH)
        val sentHeader = connection.bulkTransfer(epOut, header, header.size, USB_TIMEOUT_MS)
        if (sentHeader < 0) throw IllegalStateException("Falha ao enviar cabeçalho USB ADB")

        if (msg.payload.isNotEmpty()) {
            val sentPayload = connection.bulkTransfer(epOut, msg.payload, msg.payload.size, USB_TIMEOUT_MS)
            if (sentPayload < 0) throw IllegalStateException("Falha ao enviar payload USB ADB")
        }
    }

    private fun readUsbMessage(
        connection: UsbDeviceConnection,
        epIn: UsbEndpoint
    ): AdbProtocol.AdbMessage {
        val headerBuf = ByteArray(AdbProtocol.HEADER_LENGTH)
        val readHeader = connection.bulkTransfer(epIn, headerBuf, headerBuf.size, USB_TIMEOUT_MS)
        if (readHeader < AdbProtocol.HEADER_LENGTH) {
            throw IllegalStateException("Tempo esgotado aguardando resposta USB do Quest 3")
        }

        val headerMsg = AdbProtocol.parseHeader(headerBuf)
        if (headerMsg.length > 0) {
            val payloadBuf = ByteArray(headerMsg.length)
            var totalRead = 0
            while (totalRead < headerMsg.length) {
                val chunk = ByteArray(headerMsg.length - totalRead)
                val r = connection.bulkTransfer(epIn, chunk, chunk.size, USB_TIMEOUT_MS)
                if (r <= 0) break
                System.arraycopy(chunk, 0, payloadBuf, totalRead, r)
                totalRead += r
            }
            return headerMsg.copy(payload = payloadBuf)
        }
        return headerMsg
    }
}
