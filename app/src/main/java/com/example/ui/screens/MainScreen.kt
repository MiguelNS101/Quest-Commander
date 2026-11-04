package com.example.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.AdbConnectionState
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberCoral
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberMint
import com.example.ui.theme.DarkCardBorder
import com.example.ui.theme.DarkObsidian
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.QuestDashboardUiState
import com.example.ui.viewmodel.QuestDashboardViewModel

enum class NavigationTab(val label: String, val icon: ImageVector) {
    CONNECTION("Conexão", Icons.Default.Wifi),
    APPS("Apps", Icons.Default.Apps),
    SIDELOAD("Sideload", Icons.Default.CloudUpload),
    FILES("Arquivos", Icons.Default.Folder),
    TERMINAL("Terminal", Icons.Default.Terminal)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: QuestDashboardViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var showOpenUrlDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.dismissUserMessage()
        }
    }

    val isConnected = uiState.connectionState is AdbConnectionState.Connected
    val selectedPackagesCount = uiState.packages.count { it.isSelected }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Quest Commander",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = TextPrimary
                            )
                            if (isConnected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "• Quest 3",
                                    fontSize = 12.sp,
                                    color = CyberCyan,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showOpenUrlDialog = true },
                            modifier = Modifier.testTag("top_open_url_button")
                        ) {
                            Icon(
                                Icons.Default.Public,
                                contentDescription = "Abrir link no navegador do Quest 3",
                                tint = CyberCyan
                            )
                        }
                        if (isConnected) {
                            IconButton(
                                onClick = { viewModel.wakeUpQuest() },
                                modifier = Modifier.testTag("top_wake_button")
                            ) {
                                Icon(
                                    Icons.Default.Visibility,
                                    contentDescription = "Ligar tela do Quest",
                                    tint = CyberMint
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = DarkSurface,
                        titleContentColor = TextPrimary
                    )
                )

                // Persistent ADB Over Wi-Fi Connection Status Bar
                PersistentConnectionStatusBar(
                    uiState = uiState,
                    onReconnectClick = viewModel::reconnect
                )

                HorizontalDivider(color = DarkCardBorder, thickness = 1.dp)
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = DarkSurface,
                modifier = Modifier.testTag("bottom_nav_bar")
            ) {
                NavigationTab.entries.forEachIndexed { index, tab ->
                    val isTabSelected = selectedTab == index
                    NavigationBarItem(
                        selected = isTabSelected,
                        onClick = { selectedTab = index },
                        label = {
                            Text(
                                text = tab.label,
                                fontSize = 10.sp,
                                fontWeight = if (isTabSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        icon = {
                            if (tab == NavigationTab.APPS && selectedPackagesCount > 0) {
                                BadgedBox(badge = {
                                    Badge(containerColor = CyberCoral) {
                                        Text("$selectedPackagesCount")
                                    }
                                }) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = DarkObsidian,
                            selectedTextColor = CyberCyan,
                            indicatorColor = CyberCyan,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        },
        containerColor = DarkObsidian,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Crossfade(targetState = selectedTab, label = "tab_crossfade") { tabIndex ->
                when (NavigationTab.entries[tabIndex]) {
                    NavigationTab.CONNECTION -> ConnectionTab(
                        uiState = uiState,
                        onIpChange = viewModel::updateIpAddress,
                        onPortChange = viewModel::updatePort,
                        onConnectClick = viewModel::connect,
                        onDisconnectClick = viewModel::disconnect,
                        onWakeQuestClick = viewModel::wakeUpQuest,
                        onRebootClick = viewModel::rebootQuest,
                        onRefreshTelemetryClick = viewModel::refreshDeviceInfo,
                        onApplySubnetFixClick = viewModel::applySuggestedIpFix,
                        onScanNetworkClick = viewModel::scanNetworkForQuest,
                        onScanDynamicPortClick = viewModel::scanDynamicPortOnCurrentIp,
                        onSelectDiscoveredDevice = viewModel::selectDiscoveredDevice,
                        onLockPort5555Click = viewModel::lockQuestToPort5555,
                        onActivateOverUsbClick = viewModel::activateAdbOverUsbOtg,
                        onBrowserUrlChange = viewModel::updateBrowserUrlInput,
                        onOpenUrlInQuestClick = viewModel::openUrlInQuestBrowser
                    )

                    NavigationTab.APPS -> PackagesTab(
                        uiState = uiState,
                        onSearchQueryChange = viewModel::setPackageSearchQuery,
                        onToggleShowSystemApps = viewModel::toggleShowSystemApps,
                        onTogglePackageSelection = viewModel::togglePackageSelection,
                        onSelectAllFiltered = viewModel::selectAllFilteredPackages,
                        onDeselectAll = viewModel::deselectAllPackages,
                        onBatchUninstallConfirm = viewModel::uninstallSelectedPackages,
                        onLaunchPackage = viewModel::launchPackage,
                        onRefreshPackages = viewModel::loadPackages
                    )

                    NavigationTab.SIDELOAD -> SideloadTab(
                        uiState = uiState,
                        onApkSelected = viewModel::selectApkForSideload,
                        onStartSideload = { viewModel.startSideload(context.contentResolver) }
                    )

                    NavigationTab.FILES -> FileManagerTab(
                        uiState = uiState,
                        onNavigateToDir = viewModel::loadDirectory,
                        onNavigateUp = viewModel::navigateUp,
                        onDeleteFile = viewModel::deleteFileOrFolder,
                        onCreateFolder = viewModel::createFolder,
                        onPushFile = { uri, name, size ->
                            viewModel.pushFileToQuest(uri, name, size, context.contentResolver)
                        },
                        onPullFile = { item, destUri ->
                            viewModel.pullFileFromQuest(item, destUri, context.contentResolver)
                        },
                        onRefreshFiles = { viewModel.loadDirectory(uiState.currentDirectory) },
                        onRefreshStorage = viewModel::refreshDeviceInfo
                    )

                    NavigationTab.TERMINAL -> TerminalTab(
                        uiState = uiState,
                        onExecuteCommand = viewModel::executeTerminalCommand,
                        onClearTerminal = viewModel::clearTerminal
                    )
                }
            }

            if (showOpenUrlDialog) {
                AlertDialog(
                    onDismissRequest = { showOpenUrlDialog = false },
                    containerColor = DarkSurface,
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Public, contentDescription = null, tint = CyberCyan)
                            Text(
                                text = "Abrir Link no Quest 3",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Cole um link copiado no celular para abrir imediatamente no navegador do Meta Quest 3.",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                            OutlinedTextField(
                                value = uiState.browserUrlInput,
                                onValueChange = viewModel::updateBrowserUrlInput,
                                label = { Text("URL / Link") },
                                placeholder = { Text("https://...") },
                                singleLine = true,
                                trailingIcon = {
                                    if (uiState.browserUrlInput.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.updateBrowserUrlInput("") }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Limpar", tint = TextSecondary)
                                        }
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CyberCyan,
                                    unfocusedBorderColor = DarkCardBorder,
                                    focusedLabelColor = CyberCyan,
                                    unfocusedLabelColor = TextSecondary,
                                    cursorColor = CyberCyan,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dialog_browser_url_input")
                            )
                            OutlinedButton(
                                onClick = {
                                    val clipText = clipboardManager.getText()?.text?.trim().orEmpty()
                                    if (clipText.isNotEmpty()) {
                                        viewModel.updateBrowserUrlInput(clipText)
                                    }
                                },
                                border = BorderStroke(1.dp, CyberCyan),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dialog_paste_url_button")
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("COLAR DA ÁREA DE TRANSFERÊNCIA", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.openUrlInQuestBrowser()
                                showOpenUrlDialog = false
                            },
                            enabled = isConnected && uiState.browserUrlInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberCyan,
                                contentColor = DarkObsidian
                            ),
                            modifier = Modifier.testTag("dialog_open_url_confirm_button")
                        ) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("ABRIR NO QUEST 3", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showOpenUrlDialog = false }) {
                            Text("Cancelar", color = TextSecondary)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun PersistentConnectionStatusBar(
    uiState: QuestDashboardUiState,
    onReconnectClick: () -> Unit
) {
    val state = uiState.connectionState
    val isConnecting = state is AdbConnectionState.Connecting || state is AdbConnectionState.AwaitingAuthInHeadset

    val statusColor = when (state) {
        is AdbConnectionState.Connected -> CyberMint
        is AdbConnectionState.AwaitingAuthInHeadset -> CyberAmber
        is AdbConnectionState.Connecting -> CyberCyan
        is AdbConnectionState.Error -> CyberCoral
        is AdbConnectionState.Disconnected -> TextSecondary
    }

    val statusTitle = when (state) {
        is AdbConnectionState.Connected -> "ADB WI-FI: CONECTADO"
        is AdbConnectionState.AwaitingAuthInHeadset -> "ADB WI-FI: CONFIRME NO HEADSET"
        is AdbConnectionState.Connecting -> "ADB WI-FI: CONECTANDO..."
        is AdbConnectionState.Error -> "ADB WI-FI: FALHA DE CONEXÃO"
        is AdbConnectionState.Disconnected -> "ADB WI-FI: DESCONECTADO"
    }

    val statusSubtitle = when (state) {
        is AdbConnectionState.Connected -> {
            val batteryPart = uiState.deviceInfo?.batteryLevel?.takeIf { it >= 0 }?.let { " • Bat: $it%" } ?: ""
            "Quest 3 (${state.host})$batteryPart"
        }
        is AdbConnectionState.AwaitingAuthInHeadset -> "Aceite a depuração USB no Quest 3 (${state.host})"
        is AdbConnectionState.Connecting -> state.step
        is AdbConnectionState.Error -> "${uiState.ipAddress}:${uiState.port} • Toque em Reconectar"
        is AdbConnectionState.Disconnected -> "Alvo: ${uiState.ipAddress}:${uiState.port}"
    }

    Surface(
        color = DarkSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("persistent_connection_status_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = statusColor,
                        strokeWidth = 2.dp
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (state is AdbConnectionState.Connected) Icons.Default.Wifi else Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = statusTitle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            letterSpacing = 0.6.sp
                        )
                    }
                    Text(
                        text = statusSubtitle,
                        fontSize = 11.sp,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            OutlinedButton(
                onClick = onReconnectClick,
                enabled = !isConnecting,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, CyberCyan),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = CyberCyan
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("persistent_reconnect_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reconectar ADB",
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Reconectar",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
