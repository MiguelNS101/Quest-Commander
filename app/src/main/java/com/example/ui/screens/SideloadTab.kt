package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.AdbConnectionState
import com.example.domain.model.SideloadStatus
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberCoral
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberMint
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.DarkCardBorder
import com.example.ui.theme.DarkObsidian
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceElevated
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.QuestDashboardUiState

@Composable
fun SideloadTab(
    uiState: QuestDashboardUiState,
    onApkSelected: (Uri, String, Long) -> Unit,
    onStartSideload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isConnected = uiState.connectionState is AdbConnectionState.Connected
    val task = uiState.sideloadTask
    val isBusy = task.status == SideloadStatus.STREAMING_TO_DEVICE || task.status == SideloadStatus.INSTALLING

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            var fileName = "app.apk"
            var fileSize = 0L
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIndex != -1) fileName = cursor.getString(nameIndex)
                        if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
                    }
                }
            } catch (_: Exception) {}
            onApkSelected(uri, fileName, fileSize)
        }
    }

    val terminalListState = rememberLazyListState()
    LaunchedEffect(task.terminalLogs.size) {
        if (task.terminalLogs.isNotEmpty()) {
            terminalListState.animateScrollToItem(task.terminalLogs.size - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Picker Card
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (task.uri != null) CyberCyan else DarkCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "SIDELOAD DE APK (INSTALAÇÃO DIRETA)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = CyberCyan
                )

                // Drag/Tap Selector Zone
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DarkSurfaceVariant)
                        .border(
                            width = 1.dp,
                            color = if (task.uri != null) CyberCyan.copy(alpha = 0.5f) else DarkCardBorder,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable(enabled = !isBusy) {
                            filePickerLauncher.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
                        }
                        .padding(20.dp)
                        .testTag("apk_picker_box"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (task.uri != null) Icons.Default.InstallMobile else Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = if (task.uri != null) CyberCyan else TextSecondary,
                            modifier = Modifier.size(36.dp)
                        )

                        if (task.uri != null) {
                            Text(
                                text = task.fileName,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontSize = 14.sp
                            )
                            Text(
                                text = task.formattedSize,
                                fontSize = 12.sp,
                                color = CyberCyan
                            )
                        } else {
                            Text(
                                text = "Toque para escolher um arquivo .APK do celular",
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Qualquer jogo, mod ou app Android compatível com Quest 3",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }

                // Sideload Action Button
                Button(
                    onClick = onStartSideload,
                    enabled = isConnected && task.uri != null && !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberCyan,
                        contentColor = DarkObsidian
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("install_apk_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = DarkObsidian,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (task.status == SideloadStatus.STREAMING_TO_DEVICE) "ENVIANDO APK..." else "INSTALANDO NO QUEST 3...",
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("INSTALAR NO META QUEST 3", fontWeight = FontWeight.Bold)
                    }
                }

                if (!isConnected) {
                    Text(
                        text = "Conecte-se ao Quest 3 na aba 'Conexão' para habilitar a instalação.",
                        fontSize = 11.sp,
                        color = CyberAmber
                    )
                }
            }
        }

        // Progress Card
        if (task.status != SideloadStatus.IDLE) {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            when (task.status) {
                                SideloadStatus.STREAMING_TO_DEVICE -> {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), color = CyberCyan, strokeWidth = 2.dp)
                                    Text("Transferindo para o Quest 3", fontSize = 12.sp, color = CyberCyan, fontWeight = FontWeight.Bold)
                                }
                                SideloadStatus.INSTALLING -> {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), color = CyberViolet, strokeWidth = 2.dp)
                                    Text("Instalando pacote (adb install -r)...", fontSize = 12.sp, color = CyberViolet, fontWeight = FontWeight.Bold)
                                }
                                SideloadStatus.SUCCESS -> {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = CyberMint, modifier = Modifier.size(16.dp))
                                    Text("Instalação Concluída com Sucesso!", fontSize = 12.sp, color = CyberMint, fontWeight = FontWeight.Bold)
                                }
                                SideloadStatus.FAILED -> {
                                    Icon(Icons.Default.Error, contentDescription = null, tint = CyberCoral, modifier = Modifier.size(16.dp))
                                    Text("Falha na Instalação", fontSize = 12.sp, color = CyberCoral, fontWeight = FontWeight.Bold)
                                }
                                else -> {}
                            }
                        }

                        Text(
                            text = "${(task.progress * 100).toInt()}%",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }

                    LinearProgressIndicator(
                        progress = { task.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = when (task.status) {
                            SideloadStatus.SUCCESS -> CyberMint
                            SideloadStatus.FAILED -> CyberCoral
                            SideloadStatus.INSTALLING -> CyberViolet
                            else -> CyberCyan
                        },
                        trackColor = DarkCardBorder
                    )
                }
            }
        }

        // Live Cyber Terminal Log
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkObsidian),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Terminal, contentDescription = null, tint = CyberMint, modifier = Modifier.size(16.dp))
                    Text(
                        text = "CONSOLE DE INSTALAÇÃO ADB",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyberMint,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    state = terminalListState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(task.terminalLogs) { log ->
                        Text(
                            text = log,
                            fontSize = 11.sp,
                            color = when {
                                log.startsWith("Sucesso", ignoreCase = true) -> CyberMint
                                log.startsWith("Erro", ignoreCase = true) || log.startsWith("Falha", ignoreCase = true) -> CyberCoral
                                else -> TextSecondary
                            },
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}
