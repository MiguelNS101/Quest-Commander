package com.example.ui.viewmodel

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.QuestRepository
import com.example.data.repository.QuestRepositoryImpl
import com.example.domain.model.AdbConnectionState
import com.example.domain.model.QuestDeviceInfo
import com.example.domain.model.QuestFileItem
import com.example.domain.model.QuestPackage
import com.example.domain.model.SideloadStatus
import com.example.domain.model.SideloadTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class QuestDashboardUiState(
    val ipAddress: String = "192.168.1.",
    val port: String = "5555",
    val connectionState: AdbConnectionState = AdbConnectionState.Disconnected,
    val deviceInfo: QuestDeviceInfo? = null,
    val isRefreshingDeviceInfo: Boolean = false,

    // Package Manager
    val packages: List<QuestPackage> = emptyList(),
    val packageSearchQuery: String = "",
    val showSystemApps: Boolean = false,
    val isLoadingPackages: Boolean = false,
    val isBatchUninstalling: Boolean = false,
    val batchUninstallProgress: Pair<Int, Int>? = null,
    val currentUninstallingPackage: String? = null,

    // Sideload APK
    val sideloadTask: SideloadTask = SideloadTask(),

    // File Manager
    val currentDirectory: String = "/sdcard",
    val fileItems: List<QuestFileItem> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val fileTransferProgress: Float? = null,
    val transferStatusMessage: String? = null,

    // Terminal
    val terminalHistory: List<String> = emptyList(),
    val isExecutingTerminalCmd: Boolean = false,

    // Global Snackbar notification
    val userMessage: String? = null
)

class QuestDashboardViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: QuestRepository = QuestRepositoryImpl(application)
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("quest_commander_prefs", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        QuestDashboardUiState(
            ipAddress = prefs.getString("last_ip", "192.168.1.") ?: "192.168.1.",
            port = prefs.getString("last_port", "5555") ?: "5555"
        )
    )
    val uiState: StateFlow<QuestDashboardUiState> = _uiState.asStateFlow()

    init {
        // Collect repository connection state
        viewModelScope.launch {
            repository.connectionState.collect { state ->
                _uiState.update { it.copy(connectionState = state) }
                if (state is AdbConnectionState.Connected) {
                    addTerminalLog("Conectado com sucesso ao Meta Quest 3 (${state.host})")
                    refreshAllDeviceData()
                } else if (state is AdbConnectionState.Error) {
                    addTerminalLog("Erro de conexão: ${state.message}")
                }
            }
        }
    }

    fun updateIpAddress(newIp: String) {
        _uiState.update { it.copy(ipAddress = newIp) }
        prefs.edit().putString("last_ip", newIp).apply()
    }

    fun updatePort(newPort: String) {
        _uiState.update { it.copy(port = newPort) }
        prefs.edit().putString("last_port", newPort).apply()
    }

    fun connect() {
        val ip = _uiState.value.ipAddress.trim()
        val portInt = _uiState.value.port.toIntOrNull() ?: 5555
        if (ip.isBlank()) {
            _uiState.update { it.copy(userMessage = "Informe o endereço IP do Meta Quest 3") }
            return
        }

        viewModelScope.launch {
            addTerminalLog("Conectando ao Meta Quest 3 em $ip:$portInt...")
            repository.connect(ip, portInt)
        }
    }

    fun reconnect() {
        val ip = _uiState.value.ipAddress.trim()
        val portInt = _uiState.value.port.toIntOrNull() ?: 5555
        if (ip.isBlank()) {
            _uiState.update { it.copy(userMessage = "Informe o endereço IP na aba Conexão para reconectar") }
            return
        }

        viewModelScope.launch {
            addTerminalLog("Reconectando ao Meta Quest 3 em $ip:$portInt...")
            repository.connect(ip, portInt)
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            repository.disconnect()
            addTerminalLog("Desconectado do Quest 3.")
            _uiState.update {
                it.copy(
                    deviceInfo = null,
                    packages = emptyList(),
                    fileItems = emptyList()
                )
            }
        }
    }

    fun wakeUpQuest() {
        viewModelScope.launch {
            addTerminalLog("Enviando comando WAKEUP (Ligar tela) para o Quest 3...")
            val res = repository.wakeDevice()
            if (res.isSuccess) {
                _uiState.update { it.copy(userMessage = "Comando de despertar enviado ao Quest 3!") }
                addTerminalLog("Quest 3 acordado via sinal ADB.")
            } else {
                _uiState.update { it.copy(userMessage = "Falha ao enviar sinal de despertar") }
            }
        }
    }

    fun rebootQuest() {
        viewModelScope.launch {
            addTerminalLog("Reiniciando Meta Quest 3...")
            repository.rebootDevice()
            _uiState.update { it.copy(userMessage = "Comando de reinicialização enviado!") }
        }
    }

    fun refreshAllDeviceData() {
        refreshDeviceInfo()
        loadPackages()
        loadDirectory(_uiState.value.currentDirectory)
    }

    fun refreshDeviceInfo() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingDeviceInfo = true) }
            val res = repository.fetchDeviceInfo()
            res.onSuccess { info ->
                _uiState.update { it.copy(deviceInfo = info, isRefreshingDeviceInfo = false) }
            }.onFailure {
                _uiState.update { it.copy(isRefreshingDeviceInfo = false) }
            }
        }
    }

    // -------------------------------------------------------------
    // PACKAGE MANAGER
    // -------------------------------------------------------------

    fun loadPackages() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPackages = true) }
            val includeSys = _uiState.value.showSystemApps
            val res = repository.listPackages(includeSystem = includeSys)
            res.onSuccess { list ->
                _uiState.update { it.copy(packages = list, isLoadingPackages = false) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingPackages = false,
                        userMessage = "Erro ao carregar pacotes: ${err.message}"
                    )
                }
            }
        }
    }

    fun setPackageSearchQuery(query: String) {
        _uiState.update { it.copy(packageSearchQuery = query) }
    }

    fun toggleShowSystemApps(show: Boolean) {
        _uiState.update { it.copy(showSystemApps = show) }
        loadPackages()
    }

    fun togglePackageSelection(pkgName: String) {
        _uiState.update { state ->
            val updated = state.packages.map {
                if (it.packageName == pkgName) it.copy(isSelected = !it.isSelected) else it
            }
            state.copy(packages = updated)
        }
    }

    fun selectAllFilteredPackages(filtered: List<QuestPackage>) {
        val selectedNames = filtered.map { it.packageName }.toSet()
        _uiState.update { state ->
            val updated = state.packages.map {
                if (selectedNames.contains(it.packageName)) it.copy(isSelected = true) else it
            }
            state.copy(packages = updated)
        }
    }

    fun deselectAllPackages() {
        _uiState.update { state ->
            val updated = state.packages.map { it.copy(isSelected = false) }
            state.copy(packages = updated)
        }
    }

    fun uninstallSelectedPackages() {
        val selected = _uiState.value.packages.filter { it.isSelected }.map { it.packageName }
        if (selected.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBatchUninstalling = true,
                    batchUninstallProgress = Pair(0, selected.size)
                )
            }
            addTerminalLog("Iniciando desinstalação em lote de ${selected.size} aplicativos...")

            repository.uninstallBatch(selected) { current, total, pkg, success ->
                _uiState.update {
                    it.copy(
                        batchUninstallProgress = Pair(current, total),
                        currentUninstallingPackage = pkg
                    )
                }
                addTerminalLog("[$current/$total] Desinstalando $pkg: ${if (success) "Sucesso" else "Falhou"}")
            }

            _uiState.update {
                it.copy(
                    isBatchUninstalling = false,
                    batchUninstallProgress = null,
                    currentUninstallingPackage = null,
                    userMessage = "Desinstalação em lote finalizada!"
                )
            }
            loadPackages()
        }
    }

    fun launchPackage(packageName: String) {
        viewModelScope.launch {
            addTerminalLog("Iniciando app no Quest 3: $packageName")
            repository.launchPackage(packageName)
            _uiState.update { it.copy(userMessage = "App iniciado no Quest 3") }
        }
    }

    // -------------------------------------------------------------
    // SIDELOAD APK
    // -------------------------------------------------------------

    fun selectApkForSideload(uri: Uri, name: String, sizeBytes: Long) {
        _uiState.update {
            it.copy(
                sideloadTask = SideloadTask(
                    uri = uri,
                    fileName = name,
                    fileSizeBytes = sizeBytes,
                    status = SideloadStatus.IDLE,
                    terminalLogs = listOf("Arquivo selecionado: $name (${String.format("%.2f MB", sizeBytes / 1048576.0)})")
                )
            )
        }
    }

    fun startSideload(contentResolver: ContentResolver) {
        val task = _uiState.value.sideloadTask
        val uri = task.uri ?: return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    sideloadTask = it.sideloadTask.copy(
                        status = SideloadStatus.STREAMING_TO_DEVICE,
                        progress = 0.05f,
                        terminalLogs = it.sideloadTask.terminalLogs + "Abrindo stream do arquivo..."
                    )
                )
            }

            try {
                val inputStream = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)
                } ?: throw IllegalStateException("Não foi possível abrir o arquivo APK")

                val result = repository.sideloadApk(
                    source = inputStream,
                    fileName = task.fileName,
                    fileSizeBytes = task.fileSizeBytes,
                    onProgress = { progressFraction, statusText ->
                        _uiState.update { state ->
                            val currentLogs = state.sideloadTask.terminalLogs
                            val newStatus = if (progressFraction >= 0.75f) SideloadStatus.INSTALLING else SideloadStatus.STREAMING_TO_DEVICE
                            state.copy(
                                sideloadTask = state.sideloadTask.copy(
                                    progress = progressFraction,
                                    status = newStatus,
                                    terminalLogs = currentLogs + statusText
                                )
                            )
                        }
                    }
                )

                result.onSuccess { output ->
                    _uiState.update { state ->
                        state.copy(
                            sideloadTask = state.sideloadTask.copy(
                                progress = 1.0f,
                                status = SideloadStatus.SUCCESS,
                                terminalLogs = state.sideloadTask.terminalLogs + "Sucesso: $output"
                            ),
                            userMessage = "APK instalado com sucesso no Quest 3!"
                        )
                    }
                    addTerminalLog("Sideload concluído com sucesso: ${task.fileName}")
                    loadPackages()
                }.onFailure { error ->
                    _uiState.update { state ->
                        state.copy(
                            sideloadTask = state.sideloadTask.copy(
                                status = SideloadStatus.FAILED,
                                errorMessage = error.message,
                                terminalLogs = state.sideloadTask.terminalLogs + "Erro: ${error.message}"
                            ),
                            userMessage = "Falha ao instalar APK"
                        )
                    }
                    addTerminalLog("Erro no sideload do APK: ${error.message}")
                }
            } catch (e: Exception) {
                _uiState.update { state ->
                    state.copy(
                        sideloadTask = state.sideloadTask.copy(
                            status = SideloadStatus.FAILED,
                            errorMessage = e.message,
                            terminalLogs = state.sideloadTask.terminalLogs + "Exceção: ${e.message}"
                        )
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------
    // FILE MANAGER
    // -------------------------------------------------------------

    fun loadDirectory(path: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFiles = true, currentDirectory = path) }
            val result = repository.listFiles(path)
            result.onSuccess { items ->
                _uiState.update { it.copy(fileItems = items, isLoadingFiles = false) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingFiles = false,
                        userMessage = "Erro ao ler diretório: ${err.message}"
                    )
                }
            }
        }
    }

    fun navigateUp() {
        val curr = _uiState.value.currentDirectory.trimEnd('/')
        val parent = curr.substringBeforeLast('/', missingDelimiterValue = "/sdcard")
        val target = if (parent.isBlank()) "/sdcard" else parent
        loadDirectory(target)
    }

    fun deleteFileOrFolder(item: QuestFileItem) {
        viewModelScope.launch {
            addTerminalLog("Apagando: ${item.path}")
            val res = repository.deleteFileOrDirectory(item.path)
            if (res.isSuccess) {
                _uiState.update { it.copy(userMessage = "${item.name} apagado.") }
                loadDirectory(_uiState.value.currentDirectory)
                refreshDeviceInfo()
            } else {
                _uiState.update { it.copy(userMessage = "Falha ao apagar arquivo") }
            }
        }
    }

    fun createFolder(folderName: String) {
        if (folderName.isBlank()) return
        viewModelScope.launch {
            val res = repository.createDirectory(_uiState.value.currentDirectory, folderName)
            if (res.isSuccess) {
                _uiState.update { it.copy(userMessage = "Pasta criada com sucesso") }
                loadDirectory(_uiState.value.currentDirectory)
            } else {
                _uiState.update { it.copy(userMessage = "Erro ao criar pasta") }
            }
        }
    }

    fun pushFileToQuest(uri: Uri, fileName: String, fileSize: Long, contentResolver: ContentResolver) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    fileTransferProgress = 0.05f,
                    transferStatusMessage = "Enviando $fileName para o Quest 3..."
                )
            }
            try {
                val input = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)
                } ?: throw IllegalStateException("Não foi possível ler o arquivo local")

                val res = repository.pushFile(
                    source = input,
                    destinationDir = _uiState.value.currentDirectory,
                    fileName = fileName,
                    fileSizeBytes = fileSize,
                    onProgress = { fraction ->
                        _uiState.update {
                            it.copy(fileTransferProgress = fraction)
                        }
                    }
                )

                if (res.isSuccess) {
                    _uiState.update {
                        it.copy(
                            fileTransferProgress = null,
                            transferStatusMessage = null,
                            userMessage = "$fileName enviado com sucesso!"
                        )
                    }
                    loadDirectory(_uiState.value.currentDirectory)
                    refreshDeviceInfo()
                } else {
                    _uiState.update {
                        it.copy(
                            fileTransferProgress = null,
                            transferStatusMessage = null,
                            userMessage = "Erro ao transferir arquivo"
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        fileTransferProgress = null,
                        transferStatusMessage = null,
                        userMessage = "Erro no envio: ${e.message}"
                    )
                }
            }
        }
    }

    fun pullFileFromQuest(item: QuestFileItem, destinationUri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    fileTransferProgress = 0.05f,
                    transferStatusMessage = "Baixando ${item.name} para o celular..."
                )
            }
            try {
                val out = withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(destinationUri)
                } ?: throw IllegalStateException("Não foi possível gravar no celular")

                val res = repository.pullFile(
                    remotePath = item.path,
                    destination = out,
                    fileSizeBytes = item.sizeBytes,
                    onProgress = { fraction ->
                        _uiState.update {
                            it.copy(fileTransferProgress = fraction)
                        }
                    }
                )

                if (res.isSuccess) {
                    _uiState.update {
                        it.copy(
                            fileTransferProgress = null,
                            transferStatusMessage = null,
                            userMessage = "${item.name} salvo com sucesso no celular!"
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            fileTransferProgress = null,
                            transferStatusMessage = null,
                            userMessage = "Falha ao baixar arquivo"
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        fileTransferProgress = null,
                        transferStatusMessage = null,
                        userMessage = "Erro no download: ${e.message}"
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------
    // TERMINAL & MISC
    // -------------------------------------------------------------

    fun executeTerminalCommand(cmd: String) {
        if (cmd.isBlank()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExecutingTerminalCmd = true,
                    terminalHistory = it.terminalHistory + "> $cmd"
                )
            }
            val res = repository.executeRawCommand(cmd)
            res.onSuccess { output ->
                _uiState.update {
                    it.copy(
                        isExecutingTerminalCmd = false,
                        terminalHistory = it.terminalHistory + output.ifEmpty { "[Comando executado sem retorno]" }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExecutingTerminalCmd = false,
                        terminalHistory = it.terminalHistory + "[Erro: ${err.message}]"
                    )
                }
            }
        }
    }

    fun clearTerminal() {
        _uiState.update { it.copy(terminalHistory = emptyList()) }
    }

    fun addTerminalLog(log: String) {
        _uiState.update { it.copy(terminalHistory = it.terminalHistory + log) }
    }

    fun dismissUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }
}
