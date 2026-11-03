package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.AdbConnectionState
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberCoral
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberMint
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.DarkCardBorder
import com.example.ui.theme.DarkObsidian
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.QuestDashboardUiState

@Composable
fun TerminalTab(
    uiState: QuestDashboardUiState,
    onExecuteCommand: (String) -> Unit,
    onClearTerminal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = uiState.connectionState is AdbConnectionState.Connected
    var inputCommand by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.terminalHistory.size) {
        if (uiState.terminalHistory.isNotEmpty()) {
            listState.animateScrollToItem(uiState.terminalHistory.size - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Quick Presets Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PresetChip("dumpsys battery", onClick = { onExecuteCommand("dumpsys battery") })
            PresetChip("getprop ro.product.model", onClick = { onExecuteCommand("getprop ro.product.model") })
            PresetChip("df -h", onClick = { onExecuteCommand("df -h") })
            PresetChip("top -n 1 -m 5", onClick = { onExecuteCommand("top -n 1 -m 5") })
            PresetChip("uptime", onClick = { onExecuteCommand("uptime") })
            PresetChip("input keyevent 224", onClick = { onExecuteCommand("input keyevent 224") })
        }

        // Terminal Console Area
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkObsidian),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
            shape = RoundedCornerShape(14.dp),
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Terminal, contentDescription = null, tint = CyberMint, modifier = Modifier.size(16.dp))
                        Text(
                            text = "QUEST 3 ADB SHELL",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberMint,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    IconButton(
                        onClick = onClearTerminal,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Clear, contentDescription = "Limpar terminal", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (uiState.terminalHistory.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isConnected) "Pronto. Digite um comando shell abaixo." else "Conecte-se ao Quest 3 para usar o shell.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(uiState.terminalHistory) { log ->
                            Text(
                                text = log,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = when {
                                    log.startsWith(">") -> CyberCyan
                                    log.startsWith("[Erro") -> CyberCoral
                                    log.contains("sucesso", ignoreCase = true) -> CyberMint
                                    else -> TextPrimary
                                },
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }

        // Command Input Field
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputCommand,
                onValueChange = { inputCommand = it },
                placeholder = { Text("Digite comando shell (ex: ls /sdcard)") },
                singleLine = true,
                enabled = isConnected && !uiState.isExecutingTerminalCmd,
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyberCyan,
                    unfocusedBorderColor = DarkCardBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )

            IconButton(
                onClick = {
                    if (inputCommand.isNotBlank()) {
                        onExecuteCommand(inputCommand)
                        inputCommand = ""
                    }
                },
                enabled = isConnected && inputCommand.isNotBlank() && !uiState.isExecutingTerminalCmd,
                modifier = Modifier
                    .size(48.dp)
                    .background(if (isConnected && inputCommand.isNotBlank()) CyberCyan else DarkCardBorder, RoundedCornerShape(8.dp))
                    .testTag("terminal_send_button")
            ) {
                if (uiState.isExecutingTerminalCmd) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = DarkObsidian, strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Enviar comando",
                        tint = if (isConnected && inputCommand.isNotBlank()) DarkObsidian else TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetChip(command: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(command, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = TextPrimary) },
        colors = AssistChipDefaults.assistChipColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder)
    )
}
