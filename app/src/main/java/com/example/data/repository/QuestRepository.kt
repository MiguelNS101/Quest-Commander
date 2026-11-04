package com.example.data.repository

import com.example.domain.model.AdbConnectionState
import com.example.domain.model.QuestDeviceInfo
import com.example.domain.model.QuestFileItem
import com.example.domain.model.QuestPackage
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream
import java.io.OutputStream

/**
 * Clean abstraction for Meta Quest 3 ADB operations adhering to SOLID principles.
 */
interface QuestRepository {
    val connectionState: StateFlow<AdbConnectionState>

    suspend fun connect(host: String, port: Int = 5555): Result<Unit>
    suspend fun disconnect()

    suspend fun wakeDevice(): Result<String>
    suspend fun rebootDevice(): Result<String>
    suspend fun enableTcpIp5555(): Result<String>
    suspend fun fetchDeviceInfo(): Result<QuestDeviceInfo>

    suspend fun listPackages(includeSystem: Boolean = false): Result<List<QuestPackage>>
    suspend fun uninstallPackage(packageName: String): Result<Boolean>
    suspend fun uninstallBatch(
        packages: List<String>,
        onProgress: suspend (current: Int, total: Int, pkg: String, success: Boolean) -> Unit
    ): Map<String, Boolean>
    suspend fun launchPackage(packageName: String): Result<String>
    suspend fun openUrlInQuestBrowser(url: String): Result<String>

    suspend fun listFiles(directoryPath: String): Result<List<QuestFileItem>>
    suspend fun deleteFileOrDirectory(path: String): Result<Boolean>
    suspend fun createDirectory(parentPath: String, dirName: String): Result<Boolean>

    suspend fun sideloadApk(
        source: InputStream,
        fileName: String,
        fileSizeBytes: Long,
        onProgress: (Float, String) -> Unit
    ): Result<String>

    suspend fun pushFile(
        source: InputStream,
        destinationDir: String,
        fileName: String,
        fileSizeBytes: Long,
        onProgress: (Float) -> Unit
    ): Result<Unit>

    suspend fun pullFile(
        remotePath: String,
        destination: OutputStream,
        fileSizeBytes: Long,
        onProgress: (Float) -> Unit
    ): Result<Unit>

    suspend fun executeRawCommand(command: String): Result<String>
}
