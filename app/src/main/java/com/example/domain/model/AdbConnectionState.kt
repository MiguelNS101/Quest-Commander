package com.example.domain.model

sealed interface AdbConnectionState {
    data object Disconnected : AdbConnectionState
    data class Connecting(val host: String, val step: String = "Iniciando conexão...") : AdbConnectionState
    data class AwaitingAuthInHeadset(val host: String) : AdbConnectionState
    data class Connected(val host: String, val banner: String) : AdbConnectionState
    data class Error(val message: String, val host: String? = null) : AdbConnectionState
}
