package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.AdbConnectionState
import com.example.domain.model.QuestFileItem
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberCoral
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberMint
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.DarkCardBorder
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceElevated
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.QuestDashboardUiState

@Composable
fun FileManagerTab(
    uiState: QuestDashboardUiState,
    onNavigateToDir: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onDeleteFile: (QuestFileItem) -> Unit,
    onCreateFolder: (String) -> Unit,
    onPushFile: (Uri, String, Long) -> Unit,
    onPullFile: (QuestFileItem, Uri) -> Unit,
    onRefreshFiles: () -> Unit,
    onRefreshStorage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isConnected = uiState.connectionState is AdbConnectionState.Connected

    var itemToDelete by remember { mutableStateOf<QuestFileItem?>(null) }
    var itemToPull by remember { mutableStateOf<QuestFileItem?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    // Launcher for uploading file from phone to Quest 3
    val pushFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            var fileName = "arquivo"
            var fileSize = 0L
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIdx != -1) fileName = cursor.getString(nameIdx)
                        if (sizeIdx != -1) fileSize = cursor.getLong(sizeIdx)
                    }
                }
            } catch (_: Exception) {}
            onPushFile(uri, fileName, fileSize)
        }
    }

    // Launcher for saving pulled file onto phone
    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val item = itemToPull
        if (uri != null && item != null) {
            onPullFile(item, uri)
        }
        itemToPull = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Internal Storage Usage Progress Bar Card
        QuestStorageUsageCard(
            uiState = uiState,
            isConnected = isConnected,
            onRefreshStorage = onRefreshStorage
        )

        // VR Shortcuts Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ShortcutChip(
                label = "Capturas VR",
                icon = Icons.Default.PhotoCamera,
                tint = CyberCyan,
                onClick = { onNavigateToDir("/sdcard/Oculus/Screenshots") }
            )
            ShortcutChip(
                label = "Vídeos Gravados",
                icon = Icons.Default.Videocam,
                tint = CyberViolet,
                onClick = { onNavigateToDir("/sdcard/Oculus/VideoShots") }
            )
            ShortcutChip(
                label = "Dados Jogos (Obb)",
                icon = Icons.Default.Folder,
                tint = CyberAmber,
                onClick = { onNavigateToDir("/sdcard/Android/obb") }
            )
            ShortcutChip(
                label = "Downloads",
                icon = Icons.Default.Download,
                tint = CyberMint,
                onClick = { onNavigateToDir("/sdcard/Download") }
            )
        }

        // Navigation Bar & Current Directory
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateUp,
                    enabled = isConnected && uiState.currentDirectory != "/" && uiState.currentDirectory != "/sdcard",
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Voltar pasta",
                        tint = if (isConnected) CyberCyan else TextMuted
                    )
                }

                Text(
                    text = uiState.currentDirectory,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                )

                IconButton(
                    onClick = onRefreshFiles,
                    enabled = isConnected && !uiState.isLoadingFiles,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Atualizar arquivos", tint = CyberCyan)
                }

                IconButton(
                    onClick = { showNewFolderDialog = true },
                    enabled = isConnected,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "Criar pasta", tint = CyberMint)
                }

                IconButton(
                    onClick = { pushFileLauncher.launch(arrayOf("*/*")) },
                    enabled = isConnected,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.Upload, contentDescription = "Enviar arquivo do celular", tint = CyberViolet)
                }
            }
        }

        // Transfer Progress Bar (Push / Pull)
        uiState.fileTransferProgress?.let { progress ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                border = androidx.compose.foundation.BorderStroke(1.dp, CyberCyan),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = uiState.transferStatusMessage ?: "Transferindo arquivo...",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = CyberCyan,
                        trackColor = DarkCardBorder
                    )
                }
            }
        }

        // File List
        if (!isConnected) {
            NotConnectedPlaceholder(modifier = Modifier.weight(1f))
        } else if (uiState.isLoadingFiles) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CyberCyan)
            }
        } else if (uiState.fileItems.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Esta pasta está vazia", color = TextSecondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(uiState.fileItems, key = { it.path }) { item ->
                    FileListItem(
                        item = item,
                        onClick = {
                            if (item.isDirectory) {
                                onNavigateToDir(item.path)
                            }
                        },
                        onPullClick = {
                            itemToPull = item
                            saveFileLauncher.launch(item.name)
                        },
                        onDeleteClick = {
                            itemToDelete = item
                        }
                    )
                }
            }
        }
    }

    // Delete Confirmation Dialog
    itemToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Apagar ${if (item.isDirectory) "Pasta" else "Arquivo"}?", fontWeight = FontWeight.Bold) },
            text = { Text("Deseja realmente apagar '${item.name}' do Meta Quest 3?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFile(item)
                        itemToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyberCoral)
                ) {
                    Text("Apagar")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancelar", color = TextSecondary)
                }
            },
            containerColor = DarkSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary
        )
    }

    // New Folder Dialog
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Nova Pasta", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Nome da pasta") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberCyan,
                        unfocusedBorderColor = DarkCardBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateFolder(newFolderName)
                        newFolderName = ""
                        showNewFolderDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyberMint, contentColor = DarkSurface)
                ) {
                    Text("Criar Pasta", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) {
                    Text("Cancelar", color = TextSecondary)
                }
            },
            containerColor = DarkSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary
        )
    }
}

@Composable
private fun ShortcutChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, fontSize = 11.sp, color = TextPrimary) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp)) },
        colors = AssistChipDefaults.assistChipColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder)
    )
}

@Composable
private fun FileListItem(
    item: QuestFileItem,
    onClick: () -> Unit,
    onPullClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val icon = when {
                item.isDirectory -> Icons.Default.Folder
                item.isApk -> Icons.Default.InstallMobile
                item.isImage -> Icons.Default.Image
                item.isVideo -> Icons.Default.Movie
                else -> Icons.Default.InsertDriveFile
            }

            val iconTint = when {
                item.isDirectory -> CyberAmber
                item.isApk -> CyberCyan
                item.isImage -> CyberMint
                item.isVideo -> CyberViolet
                else -> TextSecondary
            }

            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = item.formattedSize, fontSize = 11.sp, color = TextSecondary)
                    if (item.dateModified.isNotBlank()) {
                        Text(text = "• ${item.dateModified}", fontSize = 11.sp, color = TextMuted)
                    }
                }
            }

            // Pull to phone button (for non-directories)
            if (!item.isDirectory) {
                IconButton(
                    onClick = onPullClick,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = "Baixar para celular",
                        tint = CyberCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Delete button
            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Apagar",
                    tint = CyberCoral,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun QuestStorageUsageCard(
    uiState: QuestDashboardUiState,
    isConnected: Boolean,
    onRefreshStorage: () -> Unit
) {
    val info = uiState.deviceInfo
    val ratio = (info?.storageUsageRatio ?: 0f).coerceIn(0f, 1f)
    val usagePercent = (ratio * 100).toInt()
    val barColor = when {
        ratio >= 0.90f -> CyberCoral
        ratio >= 0.75f -> CyberAmber
        else -> CyberCyan
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("storage_usage_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Storage,
                        contentDescription = null,
                        tint = CyberCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "ARMAZENAMENTO INTERNO (QUEST 3)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = CyberCyan
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isConnected && info != null) {
                        Text(
                            text = "$usagePercent% em uso",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = barColor,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    IconButton(
                        onClick = onRefreshStorage,
                        enabled = isConnected && !uiState.isRefreshingDeviceInfo,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Atualizar armazenamento",
                            tint = if (isConnected) CyberCyan else TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { if (isConnected) ratio else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .testTag("storage_usage_progress_bar"),
                color = barColor,
                trackColor = DarkCardBorder
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isConnected && info != null) {
                    Text(
                        text = "Livre: ${info.freeStorageFormatted}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CyberMint,
                        fontFamily = FontFamily.Monospace
                    )
                    if (info.usedStorageFormatted != "N/D") {
                        Text(
                            text = "Usado: ${info.usedStorageFormatted}",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(
                        text = "Total: ${info.totalStorageFormatted}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace
                    )
                } else {
                    Text(
                        text = "Livre: --  •  Total: -- (Conecte o Quest 3 via ADB Wi-Fi)",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

