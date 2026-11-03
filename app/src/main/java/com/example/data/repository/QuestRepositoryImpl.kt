package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.core.adb.AdbKeyManager
import com.example.core.adb.AdbSocketClient
import com.example.domain.model.AdbConnectionState
import com.example.domain.model.QuestDeviceInfo
import com.example.domain.model.QuestFileItem
import com.example.domain.model.QuestPackage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class QuestRepositoryImpl(
    context: Context,
    private val keyManager: AdbKeyManager = AdbKeyManager(context),
    private val adbClient: AdbSocketClient = AdbSocketClient(keyManager)
) : QuestRepository {

    private val _connectionState = MutableStateFlow<AdbConnectionState>(AdbConnectionState.Disconnected)
    override val connectionState: StateFlow<AdbConnectionState> = _connectionState.asStateFlow()

    private var currentHost: String = ""

    override suspend fun connect(host: String, port: Int): Result<Unit> {
        val trimmedHost = host.trim()
        if (trimmedHost.isBlank()) {
            return Result.failure(IllegalArgumentException("Endereço IP não pode ser vazio"))
        }
        currentHost = trimmedHost

        _connectionState.value = AdbConnectionState.Connecting(trimmedHost, "Conectando ao Quest 3 em $trimmedHost:$port...")

        val result = adbClient.connect(
            host = trimmedHost,
            port = port,
            onAwaitingAuth = {
                _connectionState.value = AdbConnectionState.AwaitingAuthInHeadset(trimmedHost)
            }
        )

        return result.fold(
            onSuccess = { banner ->
                _connectionState.value = AdbConnectionState.Connected("$trimmedHost:$port", banner)
                Result.success(Unit)
            },
            onFailure = { error ->
                val rawMsg = error.message ?: ""
                val friendlyMsg = when {
                    rawMsg.contains("CERTIFICATE_UNKNOWN", ignoreCase = true) || rawMsg.contains("SSL", ignoreCase = true) ->
                        "Chave ADB recusada na porta TLS $trimmedHost:$port (CERTIFICATE_UNKNOWN). A Depuração Sem Fio (TLS) só aceita chaves já autorizadas. Para autorizar sem PC: conecte um cabo USB-C entre seu celular e o Quest 3 por 5 segundos e toque no botão amarelo 'ATIVAR PORTA 5555 VIA CABO USB NO CELULAR'!"
                    rawMsg.contains("ECONNREFUSED", ignoreCase = true) ->
                        "Conexão recusada em $trimmedHost:$port (ECONNREFUSED). Se você ativou a 'Depuração Sem Fio' direto no Quest 3, a porta inicial NÃO é 5555 (use a porta de 5 dígitos exibida no Quest ou clique em 'Buscar Porta no IP')."
                    rawMsg.contains("timeout", ignoreCase = true) || rawMsg.contains("ETIMEDOUT", ignoreCase = true) ->
                        "Tempo esgotado ao conectar em $trimmedHost:$port. Verifique se o IP está na mesma sub-rede Wi-Fi do celular e se a tela do Quest 3 está ligada."
                    else ->
                        rawMsg.ifBlank { "Falha ao conectar via ADB Wi-Fi." }
                }
                _connectionState.value = AdbConnectionState.Error(
                    friendlyMsg,
                    trimmedHost
                )
                Result.failure(Exception(friendlyMsg, error))
            }
        )
    }

    override suspend fun disconnect() {
        adbClient.disconnect()
        _connectionState.value = AdbConnectionState.Disconnected
    }

    override suspend fun wakeDevice(): Result<String> {
        // 224 = KEYCODE_WAKEUP, 82 = KEYCODE_MENU (unlocks screen)
        return adbClient.executeShell("input keyevent 224 && input keyevent 82")
    }

    override suspend fun rebootDevice(): Result<String> {
        return adbClient.executeShell("reboot")
    }

    override suspend fun enableTcpIp5555(): Result<String> {
        return adbClient.enableTcpIpMode(5555)
    }

    override suspend fun fetchDeviceInfo(): Result<QuestDeviceInfo> {
        return try {
            val modelRaw = adbClient.executeShell("getprop ro.product.model").getOrDefault("Meta Quest 3").trim()
            val mfgRaw = adbClient.executeShell("getprop ro.product.manufacturer").getOrDefault("Meta").trim()
            val releaseRaw = adbClient.executeShell("getprop ro.build.version.release").getOrDefault("12").trim()

            // Battery parsing from dumpsys battery
            val batteryDump = adbClient.executeShell("dumpsys battery").getOrDefault("")
            var level = -1
            var isCharging = false
            for (line in batteryDump.lines()) {
                val trimmed = line.trim()
                if (trimmed.startsWith("level:")) {
                    level = trimmed.substringAfter(":").trim().toIntOrNull() ?: -1
                } else if (trimmed.startsWith("status:")) {
                    val status = trimmed.substringAfter(":").trim().toIntOrNull() ?: -1
                    isCharging = (status == 2)
                }
            }

            // Storage parsing from df -h /data
            val dfDump = adbClient.executeShell("df -h /data").getOrDefault("")
            var usedStorage = "N/D"
            var freeStorage = "N/D"
            var totalStorage = "N/D"
            var usageRatio = 0f
            val dfLines = dfDump.lines().filter { it.isNotBlank() }
            if (dfLines.size >= 2) {
                val parts = dfLines.last().trim().split(Regex("\\s+"))
                if (parts.size >= 4) {
                    totalStorage = parts[1]
                    usedStorage = parts[2]
                    freeStorage = parts[3]
                    val percentPart = parts.firstOrNull { it.endsWith("%") }
                    val parsedPercent = percentPart?.removeSuffix("%")?.toFloatOrNull()
                    usageRatio = if (parsedPercent != null) {
                        (parsedPercent / 100f).coerceIn(0f, 1f)
                    } else {
                        val totalBytes = parseStorageToBytes(totalStorage)
                        val usedBytes = parseStorageToBytes(usedStorage)
                        if (totalBytes > 0f) (usedBytes / totalBytes).coerceIn(0f, 1f) else 0f
                    }
                }
            }

            val friendlyModel = when {
                modelRaw.contains("Quest 3", ignoreCase = true) || modelRaw.contains("Eureka", ignoreCase = true) -> "Meta Quest 3"
                modelRaw.contains("Quest Pro", ignoreCase = true) -> "Meta Quest Pro"
                modelRaw.contains("Quest 2", ignoreCase = true) || modelRaw.contains("Hollywood", ignoreCase = true) -> "Meta Quest 2"
                else -> modelRaw.ifEmpty { "Meta Quest 3" }
            }

            Result.success(
                QuestDeviceInfo(
                    model = friendlyModel,
                    manufacturer = mfgRaw.ifEmpty { "Meta" },
                    androidVersion = "Android $releaseRaw",
                    batteryLevel = level,
                    isBatteryCharging = isCharging,
                    usedStorageFormatted = usedStorage,
                    freeStorageFormatted = freeStorage,
                    totalStorageFormatted = totalStorage,
                    storageUsageRatio = usageRatio,
                    ipAddress = currentHost
                )
            )
        } catch (e: Exception) {
            Log.e("QuestRepo", "Error fetching device telemetry", e)
            Result.failure(e)
        }
    }

    private fun parseStorageToBytes(value: String): Float {
        val clean = value.trim().uppercase(Locale.ROOT)
        val number = clean.takeWhile { it.isDigit() || it == '.' || it == ',' }
            .replace(',', '.')
            .toFloatOrNull() ?: return 0f
        return when {
            clean.endsWith("T") || clean.endsWith("TB") || clean.endsWith("TIB") -> number * 1024f * 1024f * 1024f * 1024f
            clean.endsWith("G") || clean.endsWith("GB") || clean.endsWith("GIB") -> number * 1024f * 1024f * 1024f
            clean.endsWith("M") || clean.endsWith("MB") || clean.endsWith("MIB") -> number * 1024f * 1024f
            clean.endsWith("K") || clean.endsWith("KB") || clean.endsWith("KIB") -> number * 1024f
            else -> number
        }
    }

    override suspend fun listPackages(includeSystem: Boolean): Result<List<QuestPackage>> {
        val cmd = if (includeSystem) "pm list packages" else "pm list packages -3"
        val shellRes = adbClient.executeShell(cmd)

        return shellRes.map { output ->
            output.lines()
                .map { it.trim() }
                .filter { it.startsWith("package:") }
                .map { line ->
                    val pkgName = line.removePrefix("package:").trim()
                    val isSystem = pkgName.startsWith("com.android") ||
                            pkgName.startsWith("com.oculus") ||
                            pkgName.startsWith("com.facebook") ||
                            pkgName.startsWith("android")
                    QuestPackage(packageName = pkgName, isSystemApp = isSystem)
                }
                .sortedBy { it.packageName.lowercase(Locale.ROOT) }
        }
    }

    override suspend fun uninstallPackage(packageName: String): Result<Boolean> {
        val result = adbClient.executeShell("pm uninstall $packageName")
        return result.map { output ->
            output.contains("Success", ignoreCase = true)
        }
    }

    override suspend fun uninstallBatch(
        packages: List<String>,
        onProgress: suspend (current: Int, total: Int, pkg: String, success: Boolean) -> Unit
    ): Map<String, Boolean> {
        val results = mutableMapOf<String, Boolean>()
        val total = packages.size
        for ((index, pkg) in packages.withIndex()) {
            val uninstalled = uninstallPackage(pkg).getOrDefault(false)
            results[pkg] = uninstalled
            onProgress(index + 1, total, pkg, uninstalled)
        }
        return results
    }

    override suspend fun launchPackage(packageName: String): Result<String> {
        return adbClient.executeShell("monkey -p $packageName -c android.intent.category.LAUNCHER 1")
    }

    override suspend fun listFiles(directoryPath: String): Result<List<QuestFileItem>> {
        val cleanPath = if (directoryPath.endsWith("/")) directoryPath else "$directoryPath/"

        // Use stat command for accurate metadata formatting, fallback to ls if needed
        val statCmd = "stat -c \"%F|%s|%Y|%n\" \"$cleanPath\"* 2>/dev/null"
        val statResult = adbClient.executeShell(statCmd)

        if (statResult.isSuccess && statResult.getOrNull()?.isNotBlank() == true) {
            val items = mutableListOf<QuestFileItem>()
            val lines = statResult.getOrNull()!!.lines()
            val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

            for (line in lines) {
                if (line.isBlank()) continue
                val parts = line.split("|")
                if (parts.size >= 4) {
                    val type = parts[0].trim()
                    val size = parts[1].trim().toLongOrNull() ?: 0L
                    val epochSec = parts[2].trim().toLongOrNull() ?: 0L
                    val fullPath = parts[3].trim()
                    val name = fullPath.substringAfterLast("/")
                    val isDir = type.contains("directory", ignoreCase = true)
                    val dateFormatted = if (epochSec > 0) dateFormat.format(Date(epochSec * 1000L)) else ""

                    items.add(
                        QuestFileItem(
                            name = name,
                            path = fullPath,
                            isDirectory = isDir,
                            sizeBytes = size,
                            dateModified = dateFormatted
                        )
                    )
                }
            }
            return Result.success(items.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) })))
        }

        // Fallback: ls -la
        val lsCmd = "ls -la \"$cleanPath\""
        val lsResult = adbClient.executeShell(lsCmd)
        return lsResult.map { output ->
            val items = mutableListOf<QuestFileItem>()
            for (line in output.lines()) {
                val trimmed = line.trim()
                if (trimmed.isBlank() || trimmed.startsWith("total")) continue
                val parts = trimmed.split(Regex("\\s+"))
                if (parts.size >= 8) {
                    val perms = parts[0]
                    val isDir = perms.startsWith("d")
                    val size = parts[4].toLongOrNull() ?: 0L
                    val name = parts.subList(7, parts.size).joinToString(" ")
                    if (name == "." || name == "..") continue

                    items.add(
                        QuestFileItem(
                            name = name,
                            path = cleanPath + name,
                            isDirectory = isDir,
                            sizeBytes = size,
                            permissions = perms
                        )
                    )
                }
            }
            items.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
        }
    }

    override suspend fun deleteFileOrDirectory(path: String): Result<Boolean> {
        val result = adbClient.executeShell("rm -rf \"$path\"")
        return result.map { true }
    }

    override suspend fun createDirectory(parentPath: String, dirName: String): Result<Boolean> {
        val cleanParent = if (parentPath.endsWith("/")) parentPath else "$parentPath/"
        val targetPath = cleanParent + dirName.trim()
        val result = adbClient.executeShell("mkdir -p \"$targetPath\"")
        return result.map { true }
    }

    override suspend fun sideloadApk(
        source: InputStream,
        fileName: String,
        fileSizeBytes: Long,
        onProgress: (Float, String) -> Unit
    ): Result<String> {
        val tempRemotePath = "/data/local/tmp/sideload_${System.currentTimeMillis()}.apk"
        onProgress(0.05f, "Iniciando transferência para $tempRemotePath...")

        // Step 1: Stream bytes
        val pushResult = adbClient.pushFileStream(
            source = source,
            remotePath = tempRemotePath,
            totalBytes = fileSizeBytes,
            onProgress = { progressFraction ->
                val scaledProgress = 0.05f + (progressFraction * 0.70f) // 5% to 75%
                onProgress(scaledProgress, "Transferindo APK: ${(progressFraction * 100).toInt()}%")
            }
        )

        if (pushResult.isFailure) {
            adbClient.executeShell("rm -f \"$tempRemotePath\"")
            return Result.failure(pushResult.exceptionOrNull() ?: Exception("Falha na transferência do APK"))
        }

        // Step 2: Install APK via pm install -r -d -g
        onProgress(0.80f, "Executando 'pm install -r -d -g' no Meta Quest 3...")
        val installOutputRes = adbClient.executeShell("pm install -r -d -g \"$tempRemotePath\"")

        // Step 3: Cleanup temporary file
        onProgress(0.95f, "Limpando arquivo temporário...")
        adbClient.executeShell("rm -f \"$tempRemotePath\"")

        val output = installOutputRes.getOrDefault("")
        return if (output.contains("Success", ignoreCase = true)) {
            onProgress(1.0f, "Instalação concluída com sucesso!")
            Result.success(output)
        } else {
            onProgress(1.0f, "Erro na instalação: $output")
            Result.failure(Exception(output.ifEmpty { "Falha na instalação do APK (Código desconhecido)" }))
        }
    }

    override suspend fun pushFile(
        source: InputStream,
        destinationDir: String,
        fileName: String,
        fileSizeBytes: Long,
        onProgress: (Float) -> Unit
    ): Result<Unit> {
        val cleanDir = if (destinationDir.endsWith("/")) destinationDir else "$destinationDir/"
        val remotePath = cleanDir + fileName
        return adbClient.pushFileStream(source, remotePath, fileSizeBytes, onProgress)
    }

    override suspend fun pullFile(
        remotePath: String,
        destination: OutputStream,
        fileSizeBytes: Long,
        onProgress: (Float) -> Unit
    ): Result<Unit> {
        return adbClient.pullFileStream(remotePath, destination, fileSizeBytes, onProgress)
    }

    override suspend fun executeRawCommand(command: String): Result<String> {
        return adbClient.executeShell(command)
    }
}
