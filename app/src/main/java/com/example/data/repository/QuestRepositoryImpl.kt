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
            // Execute a single combined shell script to avoid multiple sequential round-trips
            val combinedCmd = buildString {
                append("echo \"MODEL:\$(getprop ro.product.model)\"; ")
                append("echo \"MFG:\$(getprop ro.product.manufacturer)\"; ")
                append("echo \"REL:\$(getprop ro.build.version.release)\"; ")
                append("echo \"---BAT---\"; dumpsys battery 2>/dev/null; ")
                append("echo \"---DF---\"; df -k /sdcard /storage/emulated/0 /data 2>/dev/null")
            }

            val rawOutput = adbClient.executeShell(combinedCmd).getOrThrow()

            var modelRaw = "Meta Quest 3"
            var mfgRaw = "Meta"
            var releaseRaw = "12"
            var level = -1
            var isCharging = false

            val batSection = rawOutput.substringAfter("---BAT---", "").substringBefore("---DF---")
            val dfSection = rawOutput.substringAfter("---DF---", "")

            for (line in rawOutput.substringBefore("---BAT---").lines()) {
                val t = line.trim()
                when {
                    t.startsWith("MODEL:") -> modelRaw = t.removePrefix("MODEL:").trim().ifEmpty { "Meta Quest 3" }
                    t.startsWith("MFG:") -> mfgRaw = t.removePrefix("MFG:").trim().ifEmpty { "Meta" }
                    t.startsWith("REL:") -> releaseRaw = t.removePrefix("REL:").trim().ifEmpty { "12" }
                }
            }

            for (line in batSection.lines()) {
                val trimmed = line.trim()
                if (trimmed.startsWith("level:")) {
                    level = trimmed.substringAfter(":").trim().toIntOrNull() ?: -1
                } else if (trimmed.startsWith("status:")) {
                    val status = trimmed.substringAfter(":").trim().toIntOrNull() ?: -1
                    isCharging = (status == 2 || status == 5)
                }
            }

            // Parse df -k (1K-blocks) from /sdcard, /storage/emulated/0, or /data
            var usedStorage = "N/D"
            var freeStorage = "N/D"
            var totalStorage = "N/D"
            var usageRatio = 0f

            for (line in dfSection.lines()) {
                val trimmed = line.trim()
                if (trimmed.isBlank() || trimmed.startsWith("Filesystem", ignoreCase = true)) continue
                val parts = trimmed.split(Regex("\\s+"))
                // Look for 3 consecutive numeric columns: [1K-blocks, Used, Available]
                val numericCols = parts.mapNotNull { it.toLongOrNull() }
                if (numericCols.size >= 3) {
                    val totalKb = numericCols[0]
                    val usedKb = numericCols[1]
                    val availKb = numericCols[2]
                    if (totalKb > 102400L) { // At least 100 MB to be main storage
                        totalStorage = formatKilobytes(totalKb)
                        usedStorage = formatKilobytes(usedKb)
                        freeStorage = formatKilobytes(availKb)
                        usageRatio = (usedKb.toFloat() / totalKb.toFloat()).coerceIn(0f, 1f)
                        break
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

    private fun formatKilobytes(kb: Long): String {
        val gb = kb / (1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.getDefault(), "%.1f GB", gb)
        } else {
            val mb = kb / 1024.0
            String.format(Locale.getDefault(), "%.0f MB", mb)
        }
    }

    override suspend fun listPackages(includeSystem: Boolean): Result<List<QuestPackage>> {
        val primaryCmd = if (includeSystem) {
            "pm list packages --user 0 2>/dev/null || pm list packages 2>/dev/null || cmd package list packages 2>/dev/null"
        } else {
            "pm list packages --user 0 -3 2>/dev/null || pm list packages -3 2>/dev/null || cmd package list packages -3 2>/dev/null"
        }

        val shellRes = adbClient.executeShell(primaryCmd)
        return shellRes.mapCatching { output ->
            var parsed = parsePackageLines(output)

            // Fallback: if '-3' returned empty (e.g. Horizon OS package restrictions), query all packages and filter user/VR apps
            if (parsed.isEmpty() && !includeSystem) {
                val fallbackOutput = adbClient.executeShell(
                    "pm list packages 2>/dev/null || cmd package list packages 2>/dev/null"
                ).getOrDefault("")
                parsed = parsePackageLines(fallbackOutput).filter { !it.isSystemApp }
            }

            parsed
        }
    }

    private fun parsePackageLines(output: String): List<QuestPackage> {
        return output.lines()
            .map { it.trim() }
            .filter { it.contains("package:") }
            .map { line ->
                val pkgName = line.substringAfter("package:").trim()
                val isSystem = pkgName.startsWith("com.android.") ||
                        pkgName == "android" ||
                        pkgName.startsWith("android.") ||
                        pkgName.startsWith("com.qualcomm.") ||
                        pkgName.startsWith("com.qti.") ||
                        pkgName.startsWith("com.oculus.os.") ||
                        pkgName.startsWith("com.oculus.system") ||
                        pkgName.startsWith("com.meta.horizon.platform")
                QuestPackage(packageName = pkgName, isSystemApp = isSystem)
            }
            .filter { it.packageName.isNotBlank() }
            .distinctBy { it.packageName }
            .sortedBy { it.packageName.lowercase(Locale.ROOT) }
    }

    override suspend fun uninstallPackage(packageName: String): Result<Boolean> {
        val result = adbClient.executeShell("pm uninstall --user 0 $packageName 2>&1 || pm uninstall $packageName 2>&1")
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
        return adbClient.executeShell("monkey -p $packageName -c android.intent.category.LAUNCHER 1 2>/dev/null || monkey -p $packageName 1 2>/dev/null")
    }

    override suspend fun openUrlInQuestBrowser(url: String): Result<String> {
        val raw = url.trim()
        if (raw.isBlank()) {
            return Result.failure(IllegalArgumentException("Informe um link válido para abrir no Quest 3"))
        }
        val normalizedUrl = if (
            raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)
        ) {
            raw
        } else {
            "https://$raw"
        }

        // Safely quote URL in single quotes so '&', '?', '=', '#' are never interpreted by sh
        val safeQuotedUrl = "'${normalizedUrl.replace("'", "'\\''")}'"

        // Wake up screen and open in Meta Quest Browser (com.oculus.browser), falling back to standard VIEW intent
        val cmd = buildString {
            append("input keyevent 224; ")
            append("am start -a android.intent.action.VIEW -d $safeQuotedUrl com.oculus.browser 2>&1 ")
            append("|| am start -a android.intent.action.VIEW -d $safeQuotedUrl 2>&1")
        }

        return adbClient.executeShell(cmd).map { output ->
            if (output.contains("Error:", ignoreCase = true) && !output.contains("Starting:", ignoreCase = true)) {
                throw Exception(output.trim())
            }
            normalizedUrl
        }
    }

    override suspend fun listFiles(directoryPath: String): Result<List<QuestFileItem>> {
        val cleanPath = if (directoryPath.endsWith("/")) directoryPath else "$directoryPath/"

        // Single-pass stat with explicit sentinel so empty folders (like /sdcard/Podcasts) succeed immediately
        val statCmd = "stat -c \"%F|%s|%Y|%n\" \"$cleanPath\"* \"$cleanPath\".* 2>/dev/null; echo \"__QUEST_STAT_END__\""
        val statResult = adbClient.executeShell(statCmd)

        if (statResult.isSuccess) {
            val rawOut = statResult.getOrNull().orEmpty()
            if (rawOut.contains("__QUEST_STAT_END__")) {
                val items = mutableListOf<QuestFileItem>()
                val lines = rawOut.lines()
                val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.isBlank() || trimmed == "__QUEST_STAT_END__") continue
                    val parts = trimmed.split("|")
                    if (parts.size >= 4) {
                        val type = parts[0].trim()
                        val size = parts[1].trim().toLongOrNull() ?: 0L
                        val epochSec = parts[2].trim().toLongOrNull() ?: 0L
                        val fullPath = parts.subList(3, parts.size).joinToString("|").trim()
                        val name = fullPath.substringAfterLast("/")
                        if (name == "." || name == ".." || name.isBlank()) continue

                        val isDir = type.contains("directory", ignoreCase = true) ||
                                type.contains("symbolic link", ignoreCase = true)
                        val dateFormatted = if (epochSec > 0) dateFormat.format(Date(epochSec * 1000L)) else ""

                        items.add(
                            QuestFileItem(
                                name = name,
                                path = if (fullPath.startsWith("/")) fullPath else cleanPath + name,
                                isDirectory = isDir,
                                sizeBytes = size,
                                dateModified = dateFormatted
                            )
                        )
                    }
                }
                return Result.success(
                    items.distinctBy { it.path }
                        .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
                )
            }
        }

        // Fallback: ls -la
        val lsCmd = "ls -la \"$cleanPath\" 2>/dev/null"
        val lsResult = adbClient.executeShell(lsCmd)
        return lsResult.map { output ->
            val items = mutableListOf<QuestFileItem>()
            for (line in output.lines()) {
                val trimmed = line.trim()
                if (trimmed.isBlank() || trimmed.startsWith("total")) continue
                val parts = trimmed.split(Regex("\\s+"))
                if (parts.size >= 8) {
                    val perms = parts[0]
                    val isDir = perms.startsWith("d") || perms.startsWith("l")
                    val size = parts[4].toLongOrNull() ?: 0L
                    val name = parts.subList(7, parts.size).joinToString(" ").substringBefore(" -> ")
                    if (name == "." || name == ".." || name.isBlank()) continue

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
        onProgress(0.05f, "Iniciando transferência via ADB SYNC para $tempRemotePath...")

        var lastLoggedBucket = -1
        val pushResult = adbClient.pushFileStream(
            source = source,
            remotePath = tempRemotePath,
            totalBytes = fileSizeBytes,
            onProgress = { progressFraction ->
                val scaledProgress = 0.05f + (progressFraction * 0.70f) // 5% to 75%
                val pct = (progressFraction * 100).toInt()
                val bucket = pct / 20 // Log at 0%, 20%, 40%, 60%, 80%, 100%
                val logMsg = if (bucket != lastLoggedBucket) {
                    lastLoggedBucket = bucket
                    "Transferindo APK para o Quest 3: $pct%"
                } else {
                    ""
                }
                onProgress(scaledProgress, logMsg)
            }
        )

        if (pushResult.isFailure) {
            adbClient.executeShell("rm -f \"$tempRemotePath\"")
            return Result.failure(pushResult.exceptionOrNull() ?: Exception("Falha na transferência do APK"))
        }

        // Step 2: Install APK via pm install -r -d -g
        onProgress(0.80f, "Transferência 100%! Executando 'pm install -r -d -g' no Meta Quest 3...")
        val installOutputRes = adbClient.executeShell("pm install -r -d -g \"$tempRemotePath\" 2>&1")

        // Step 3: Cleanup temporary file
        onProgress(0.95f, "Limpando arquivo temporário...")
        adbClient.executeShell("rm -f \"$tempRemotePath\"")

        val output = installOutputRes.getOrDefault("").trim()
        return if (output.contains("Success", ignoreCase = true)) {
            onProgress(1.0f, "Instalação concluída com sucesso!")
            Result.success(output)
        } else {
            val errorDetail = output.ifEmpty {
                installOutputRes.exceptionOrNull()?.message ?: "Falha na instalação do APK"
            }
            onProgress(1.0f, "Erro na instalação: $errorDetail")
            Result.failure(Exception(errorDetail))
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
