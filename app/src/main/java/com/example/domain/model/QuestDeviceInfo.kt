package com.example.domain.model

data class QuestDeviceInfo(
    val model: String = "Meta Quest 3",
    val manufacturer: String = "Meta",
    val androidVersion: String = "Android 12L (v60+)",
    val batteryLevel: Int = -1,
    val isBatteryCharging: Boolean = false,
    val usedStorageFormatted: String = "N/D",
    val freeStorageFormatted: String = "N/D",
    val totalStorageFormatted: String = "N/D",
    val storageUsageRatio: Float = 0f,
    val ipAddress: String = ""
)
