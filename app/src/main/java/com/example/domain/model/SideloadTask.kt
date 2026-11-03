package com.example.domain.model

import android.net.Uri

enum class SideloadStatus {
    IDLE,
    STREAMING_TO_DEVICE,
    INSTALLING,
    SUCCESS,
    FAILED
}

data class SideloadTask(
    val uri: Uri? = null,
    val fileName: String = "",
    val fileSizeBytes: Long = 0L,
    val progress: Float = 0f,
    val status: SideloadStatus = SideloadStatus.IDLE,
    val terminalLogs: List<String> = emptyList(),
    val errorMessage: String? = null
) {
    val formattedSize: String
        get() {
            if (fileSizeBytes <= 0) return ""
            val mb = fileSizeBytes / (1024.0 * 1024.0)
            return String.format("%.2f MB", mb)
        }
}
