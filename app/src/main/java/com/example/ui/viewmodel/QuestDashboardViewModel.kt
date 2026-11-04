package com.example.ui.viewmodel

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.adb.AdbKeyManager
import com.example.core.adb.AdbNetworkScanner
import com.example.core.adb.DiscoveredAdbDevice
import com.example.core.adb.UsbAdbActivator
import com.example.data.repository.QuestRepository
import com.example.data.repository.QuestRepositoryImpl
import com.example.domain.model.AdbConnectionState
import com.example.domain.model.QuestDeviceInfo
import com.example.domain.model.QuestFileItem
import com.example.domain.model.QuestPackage
import com.example.domain.model.SideloadStatus
import com.example.domain.model.SideloadTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class QuestDashboardUiState(
    val ipAddress: String = "192.168.1.",
    val port: String = "5555",
    val localPhoneIp: String? = null,
    val suggestedIpFix: String? = null,
    val isScanningNetwork: Boolean = false,
    val scanStatusMessage: String? = null,
    val discoveredDevices: List<DiscoveredAdbDevice> = emptyList(),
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

    // Browser URL Launcher
    val browserUrlInput: String = "",
    val isOpeningBrowserUrl: Boolean = false,

    // Global Snackbar notification
    val userMessage: String? = null
)

class QuestDashboardViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: QuestRepository = QuestRepositoryImpl(application)
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("quest_commander_prefs", Context.MODE_PRIVATE)
    private val networkScanner = AdbNetworkScanner(application)
    private val usbAdbActivator = UsbAdbActivator(application, AdbKeyManager(application))

    private val _uiState = MutableStateFlow(
        run {
            val phoneIp = networkScanner.getLocalWifiIpv4()
            val defaultPrefix = phoneIp?.substringBeforeLast(".")?.plus(".") ?: "192.168.1."
            val rawSavedIp = prefs.getString("last_ip", defaultPrefix) ?: defaultPrefix
            val rawSavedPort = prefs.getString("last_port", "5555") ?: "5555"
            // Se o IP salvo anteriormente era o próprio IP do celular (capturado por engano via mDNS), restaura para o prefixo da rede
            val savedIp = if (phoneIp != null && rawSavedIp.trim() == phoneIp) {
                "${defaultPrefix}13"
            } else {
                rawSavedIp
            }
            val savedPort = if (phoneIp != null && rawSavedIp.trim() == phoneIp) "5555" else rawSavedPort
            QuestDashboardUiState(
                ipAddress = savedIp,
                port = savedPort,
                localPhoneIp = phoneIp,
                suggestedIpFix = networkScanner.getSuggestedSubnetFix(savedIp)
            )
        }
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
        // Support pasting "192.168.1.13:41235" directly into the IP field
        if (newIp.contains(":")) {
            val parts = newIp.split(":", limit = 2)
            val ipPart = parts[0].trim()
            val portPart = parts[1].trim()
            val phoneIp = networkScanner.getLocalWifiIpv4()
            val suggestion = networkScanner.getSuggestedSubnetFix(ipPart)
            _uiState.update {
                it.copy(
                    ipAddress = ipPart,
                    port = portPart.ifBlank { it.port },
                    localPhoneIp = phoneIp,
                    suggestedIpFix = suggestion
                )
            }
            prefs.edit().putString("last_ip", ipPart).putString("last_port", portPart).apply()
            return
        }

        val phoneIp = networkScanner.getLocalWifiIpv4()
        val suggestion = networkScanner.getSuggestedSubnetFix(newIp)
        _uiState.update {
            it.copy(
                ipAddress = newIp,
                localPhoneIp = phoneIp,
                suggestedIpFix = suggestion
            )
        }
        prefs.edit().putString("last_ip", newIp).apply()
    }

    fun updatePort(newPort: String) {
        _uiState.update { it.copy(port = newPort) }
        prefs.edit().putString("last_port", newPort).apply()
    }

    fun applySuggestedIpFix() {
        val suggested = _uiState.value.suggestedIpFix ?: return
        updateIpAddress(suggested)
        _uiState.update { it.copy(userMessage = "IP corrigido para a mesma sub-rede do celular: $suggested") }
    }

    fun scanNetworkForQuest() {
        if (_uiState.value.isScanningNetwork) return
        viewModelScope.launch {
            val phoneIp = networkScanner.getLocalWifiIpv4()
            _uiState.update {
                it.copy(
                    isScanningNetwork = true,
                    localPhoneIp = phoneIp,
                    scanStatusMessage = "Iniciando varredura na rede Wi-Fi...",
                    discoveredDevices = emptyList()
                )
            }
            addTerminalLog("Escaneando rede Wi-Fi local em busca do Meta Quest 3...")

            val found = networkScanner.scanNetworkForAdbDevices { msg ->
                _uiState.update { it.copy(scanStatusMessage = msg) }
            }

            if (found.isNotEmpty()) {
                val first = found.first()
                updateIpAddress(first.ipAddress)
                updatePort(first.port.toString())
                _uiState.update {
                    it.copy(
                        isScanningNetwork = false,
                        scanStatusMessage = null,
                        discoveredDevices = found,
                        userMessage = "Dispositivo encontrado: ${first.ipAddress}:${first.port}!"
                    )
                }
                addTerminalLog("Dispositivos ADB encontrados: ${found.joinToString { "${it.ipAddress}:${it.port}" }}")
            } else {
                _uiState.update {
                    it.copy(
                        isScanningNetwork = false,
                        scanStatusMessage = null,
                        userMessage = "Nenhum dispositivo na porta 5555/mDNS encontrado. Se ativou a Depuração Sem Fio direto no Quest, digite o IP do Quest e use 'Buscar Porta Dinâmica'."
                    )
                }
            }
        }
    }

    fun scanDynamicPortOnCurrentIp() {
        if (_uiState.value.isScanningNetwork) return
        val targetIp = _uiState.value.ipAddress.trim()
        if (targetIp.isBlank() || targetIp.endsWith(".")) {
            _uiState.update { it.copy(userMessage = "Digite o IP completo do Quest 3 (ex: 192.168.1.13) antes de buscar a porta") }
            return
        }
        if (networkScanner.isSameAsLocalPhoneIp(targetIp)) {
            _uiState.update {
                it.copy(
                    userMessage = "O IP $targetIp é o deste próprio celular! Digite o IP do seu Meta Quest 3 (ex: 192.168.1.13)."
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningNetwork = true,
                    scanStatusMessage = "Buscando porta aberta da Depuração Sem Fio em $targetIp..."
                )
            }
            addTerminalLog("Escaneando portas da Depuração Sem Fio em $targetIp...")

            val ports = networkScanner.scanPortsOnHost(targetIp) { _, msg ->
                _uiState.update { it.copy(scanStatusMessage = msg) }
            }

            if (ports.isNotEmpty()) {
                val foundPort = ports.first()
                updatePort(foundPort.toString())
                _uiState.update {
                    it.copy(
                        isScanningNetwork = false,
                        scanStatusMessage = null,
                        userMessage = "Porta ADB $foundPort encontrada em $targetIp! Conectando..."
                    )
                }
                addTerminalLog("Porta aberta descoberta em $targetIp:$foundPort. Iniciando conexão...")
                repository.connect(targetIp, foundPort)
            } else {
                _uiState.update {
                    it.copy(
                        isScanningNetwork = false,
                        scanStatusMessage = null,
                        userMessage = "Nenhuma porta ADB aberta encontrada em $targetIp. Verifique se a 'Depuração Sem Fio' está ativa no Quest 3 e se o óculos está com a tela ligada."
                    )
                }
            }
        }
    }

    fun selectDiscoveredDevice(device: DiscoveredAdbDevice) {
        updateIpAddress(device.ipAddress)
        updatePort(device.port.toString())
        connect()
    }

    fun lockQuestToPort5555() {
        val ip = _uiState.value.ipAddress.trim()
        viewModelScope.launch {
            addTerminalLog("Ativando modo TCP/IP fixo na porta 5555 (tcpip:5555)...")
            val res = repository.enableTcpIp5555()
            res.onSuccess { msg ->
                addTerminalLog("Quest 3 configurado para porta fixa 5555: $msg")
                updatePort("5555")
                _uiState.update {
                    it.copy(userMessage = "Porta 5555 ativada no Quest 3! Reconectando na porta 5555...")
                }
                delay(1500)
                repository.connect(ip, 5555)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(userMessage = "Falha ao fixar porta 5555: ${err.message}")
                }
            }
        }
    }

    fun connect() {
        val ip = _uiState.value.ipAddress.trim()
        val portInt = _uiState.value.port.toIntOrNull() ?: 5555
        if (ip.isBlank()) {
            _uiState.update { it.copy(userMessage = "Informe o endereço IP do Meta Quest 3") }
            return
        }
        if (networkScanner.isSameAsLocalPhoneIp(ip)) {
            val msg = "Atenção: O IP $ip pertence ao seu próprio celular (não ao Quest 3)! Digite o IP do Quest 3 (ex: 192.168.1.13) ou conecte o cabo USB-C e toque em 'Ativar Porta 5555 via Cabo USB'."
            addTerminalLog(msg)
            _uiState.update {
                it.copy(
                    connectionState = AdbConnectionState.Error(msg),
                    userMessage = "Você digitou o IP do próprio celular ($ip). Troque para o IP do Quest 3!"
                )
            }
            return
        }

        viewModelScope.launch {
            addTerminalLog("Conectando ao Meta Quest 3 em $ip:$portInt...")
            val res = repository.connect(ip, portInt)
            if (res.isFailure) {
                val errMsg = res.exceptionOrNull()?.message ?: ""
                if (errMsg.contains("ECONNREFUSED", ignoreCase = true) || errMsg.contains("recusada", ignoreCase = true)) {
                    addTerminalLog("Porta $portInt recusada em $ip. Varrendo portas dinâmicas (30000-60999) automaticamente...")
                    _uiState.update {
                        it.copy(
                            isScanningNetwork = true,
                            scanStatusMessage = "Porta $portInt fechada. Buscando porta da Depuração Sem Fio em $ip..."
                        )
                    }
                    val openPorts = networkScanner.scanPortsOnHost(ip) { _, msg ->
                        _uiState.update { it.copy(scanStatusMessage = msg) }
                    }
                    _uiState.update { it.copy(isScanningNetwork = false, scanStatusMessage = null) }

                    val alternativePorts = openPorts.filter { it != portInt }
                    if (alternativePorts.isNotEmpty()) {
                        val discoveredPort = alternativePorts.first()
                        updatePort(discoveredPort.toString())
                        addTerminalLog("Porta aberta encontrada em $ip:$discoveredPort! Conectando...")
                        repository.connect(ip, discoveredPort)
                    } else {
                        val msg = "O Quest 3 ($ip) recusou conexão na porta 5555 e não há nenhuma porta de Depuração Sem Fio aberta (30000-60999). " +
                                "Para ativar sem PC: conecte um cabo USB-C entre seu celular e o Quest 3 por 5 segundos e toque em 'Ativar Porta 5555 via Cabo USB (OTG)' abaixo!"
                        addTerminalLog(msg)
                        _uiState.update { it.copy(userMessage = "ADB Wi-Fi desligado no Quest 3. Ative via Cabo USB no celular ou nas Configurações do Quest!") }
                    }
                }
            }
        }
    }

    fun reconnect() {
        connect()
    }

    fun activateAdbOverUsbOtg() {
        if (_uiState.value.isScanningNetwork) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningNetwork = true,
                    scanStatusMessage = "Procurando Quest 3 conectado via Cabo USB-C no celular..."
                )
            }
            addTerminalLog("Iniciando ativação do ADB Wi-Fi (Porta 5555) via Cabo USB OTG...")

            val res = usbAdbActivator.activateTcpIp5555OverUsb { status ->
                _uiState.update { it.copy(scanStatusMessage = status) }
                addTerminalLog(status)
            }

            res.onSuccess { activation ->
                val targetIp = activation.detectedQuestIp ?: _uiState.value.ipAddress.trim()
                if (activation.detectedQuestIp != null) {
                    updateIpAddress(activation.detectedQuestIp)
                }
                updatePort("5555")
                addTerminalLog(activation.message)
                _uiState.update {
                    it.copy(
                        isScanningNetwork = false,
                        scanStatusMessage = null,
                        userMessage = activation.message
                    )
                }
                if (targetIp.isNotBlank() && !targetIp.endsWith(".")) {
                    delay(1800)
                    addTerminalLog("Conectando automaticamente ao Quest 3 via Wi-Fi em $targetIp:5555...")
                    repository.connect(targetIp, 5555)
                }
            }.onFailure { err ->
                val errorText = err.message ?: "Falha ao ativar ADB via Cabo USB"
                addTerminalLog("USB OTG: $errorText")
                _uiState.update {
                    it.copy(
                        isScanningNetwork = false,
                        scanStatusMessage = null,
                        userMessage = errorText
                    )
                }
            }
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

    fun updateBrowserUrlInput(url: String) {
        _uiState.update { it.copy(browserUrlInput = url) }
    }

    fun openUrlInQuestBrowser(urlOverride: String? = null) {
        val rawInput = (urlOverride ?: _uiState.value.browserUrlInput).trim()
        if (rawInput.isBlank()) {
            _uiState.update { it.copy(userMessage = "Cole ou digite um link para abrir no navegador do Quest 3") }
            return
        }
        if (urlOverride != null) {
            _uiState.update { it.copy(browserUrlInput = rawInput) }
        }
        if (_uiState.value.connectionState !is AdbConnectionState.Connected) {
            _uiState.update { it.copy(userMessage = "Conecte-se ao Meta Quest 3 primeiro para enviar o link!") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isOpeningBrowserUrl = true) }
            addTerminalLog("Abrindo link no navegador do Quest 3: $rawInput")
            val res = repository.openUrlInQuestBrowser(rawInput)
            res.onSuccess { openedUrl ->
                addTerminalLog("Navegador do Quest 3 aberto em: $openedUrl")
                _uiState.update {
                    it.copy(
                        isOpeningBrowserUrl = false,
                        userMessage = "Link aberto no navegador do Quest 3!"
                    )
                }
            }.onFailure { err ->
                val msg = err.message ?: "Falha ao abrir link no Quest 3"
                addTerminalLog("Erro ao abrir link: $msg")
                _uiState.update {
                    it.copy(
                        isOpeningBrowserUrl = false,
                        userMessage = "Erro ao abrir link: $msg"
                    )
                }
            }
        }
    }

    fun refreshAllDeviceData() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRefreshingDeviceInfo = true,
                    isLoadingPackages = true,
                    isLoadingFiles = true
                )
            }

            // 1. Device Telemetry & Storage
            repository.fetchDeviceInfo()
                .onSuccess { info ->
                    _uiState.update { it.copy(deviceInfo = info, isRefreshingDeviceInfo = false) }
                }
                .onFailure {
                    _uiState.update { it.copy(isRefreshingDeviceInfo = false) }
                }

            // 2. Installed Packages
            val includeSys = _uiState.value.showSystemApps
            repository.listPackages(includeSystem = includeSys)
                .onSuccess { list ->
                    _uiState.update { it.copy(packages = list, isLoadingPackages = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingPackages = false,
                            userMessage = "Erro ao carregar pacotes: ${err.message}"
                        )
                    }
                }

            // 3. File Explorer Directory
            val targetDir = _uiState.value.currentDirectory
            repository.listFiles(targetDir)
                .onSuccess { items ->
                    _uiState.update { it.copy(fileItems = items, isLoadingFiles = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingFiles = false,
                            userMessage = "Erro ao ler diretório: ${err.message}"
                        )
                    }
                }
        }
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
                            val updatedLogs = if (statusText.isNotBlank()) currentLogs + statusText else currentLogs
                            val newStatus = if (progressFraction >= 0.75f) SideloadStatus.INSTALLING else SideloadStatus.STREAMING_TO_DEVICE
                            state.copy(
                                sideloadTask = state.sideloadTask.copy(
                                    progress = progressFraction,
                                    status = newStatus,
                                    terminalLogs = updatedLogs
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
