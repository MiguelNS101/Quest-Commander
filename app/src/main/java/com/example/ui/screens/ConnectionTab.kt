package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.QuestDashboardUiState

@Composable
fun ConnectionTab(
    uiState: QuestDashboardUiState,
    onIpChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onWakeQuestClick: () -> Unit,
    onRebootClick: () -> Unit,
    onRefreshTelemetryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = uiState.connectionState is AdbConnectionState.Connected
    val isConnecting = uiState.connectionState is AdbConnectionState.Connecting ||
            uiState.connectionState is AdbConnectionState.AwaitingAuthInHeadset

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Connection Header / Status Banner
        ConnectionStatusCard(
            connectionState = uiState.connectionState,
            pulseAlpha = pulseAlpha
        )

        // IP & Port Configuration Card
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "CONEXÃO ADB WIRELESS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = CyberCyan
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = uiState.ipAddress,
                        onValueChange = onIpChange,
                        label = { Text("Endereço IP do Quest 3") },
                        placeholder = { Text("192.168.1.150") },
                        singleLine = true,
                        enabled = !isConnected && !isConnecting,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ip_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyberCyan,
                            unfocusedBorderColor = DarkCardBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    OutlinedTextField(
                        value = uiState.port,
                        onValueChange = onPortChange,
                        label = { Text("Porta") },
                        placeholder = { Text("5555") },
                        singleLine = true,
                        enabled = !isConnected && !isConnecting,
                        modifier = Modifier
                            .width(96.dp)
                            .testTag("port_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyberCyan,
                            unfocusedBorderColor = DarkCardBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                }

                // Connect / Disconnect Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isConnected) {
                        Button(
                            onClick = onConnectClick,
                            enabled = !isConnecting,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberCyan,
                                contentColor = DarkObsidian
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("connect_button")
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = DarkObsidian,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("CONECTANDO...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("CONECTAR AO QUEST 3", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Button(
                            onClick = onDisconnectClick,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberCoral.copy(alpha = 0.2f),
                                contentColor = CyberCoral
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CyberCoral),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("disconnect_button")
                        ) {
                            Icon(Icons.Default.WifiOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("DESCONECTAR", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Quick Controls (Wake device / Reboot)
        if (isConnected) {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CONTROLES RÁPIDOS",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = CyberViolet
                        )

                        IconButton(
                            onClick = onRefreshTelemetryClick,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Atualizar telemetria",
                                tint = CyberCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Wake Button
                        OutlinedButton(
                            onClick = onWakeQuestClick,
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CyberMint),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = CyberMint
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("wake_button")
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("DESPERTAR QUEST", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        // Reboot Button
                        OutlinedButton(
                            onClick = onRebootClick,
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CyberAmber),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = CyberAmber
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reboot_button")
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("REINICIAR", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Text(
                        text = "Dica: 'Despertar Quest' liga a tela remotamente sem você precisar colocar o óculos no rosto.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            // Headset Telemetry Card
            uiState.deviceInfo?.let { info ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(CyberMint)
                            )
                            Text(
                                text = "STATUS DO HARDWARE",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                                color = CyberMint
                            )
                        }

                        // Telemetry Grid
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TelemetryItem(label = "Modelo", value = info.model)
                            TelemetryItem(label = "Fabricante", value = info.manufacturer)
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            val batteryText = if (info.batteryLevel >= 0) "${info.batteryLevel}%" else "N/D"
                            TelemetryItem(
                                label = "Bateria",
                                value = batteryText,
                                icon = if (info.isBatteryCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryFull,
                                valueColor = if (info.batteryLevel > 20) CyberMint else CyberCoral
                            )

                            TelemetryItem(
                                label = "Armazenamento Livre",
                                value = "${info.freeStorageFormatted} / ${info.totalStorageFormatted}",
                                icon = Icons.Default.Storage,
                                valueColor = CyberCyan
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TelemetryItem(label = "Sistema Operacional", value = info.androidVersion)
                            TelemetryItem(label = "IP Local", value = info.ipAddress)
                        }
                    }
                }
            }
        }

        // Guide / Instructions Card
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant.copy(alpha = 0.5f)),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                    Text(
                        text = "COMO CONFIGURAR O QUEST 3:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan
                    )
                }

                Text(
                    text = "1. No Quest 3, vá em Configurações > Desenvolvedor e ative 'Depuração Sem Fio' (Wireless Debugging).\n" +
                            "2. Anote o IP exibido na tela do Quest (porta padrão 5555).\n" +
                            "3. Conecte pelo app. Na primeira conexão, coloque o headset e toque em 'Permitir depuração USB deste dispositivo'.\n" +
                            "4. Marque a opção 'Sempre permitir deste computador/dispositivo' para conexões automáticas futuras!",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun ConnectionStatusCard(
    connectionState: AdbConnectionState,
    pulseAlpha: Float
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkCardBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (connectionState) {
                is AdbConnectionState.Connected -> {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(CyberMint)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "QUEST 3 CONECTADO",
                            fontWeight = FontWeight.Bold,
                            color = CyberMint,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Sessão ADB ativa em ${connectionState.host}",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                is AdbConnectionState.AwaitingAuthInHeadset -> {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(CyberAmber)
                            .alpha(pulseAlpha)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AGUARDANDO CONFIRMAÇÃO NO VR",
                            fontWeight = FontWeight.Bold,
                            color = CyberAmber,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Coloque o Quest 3 e clique em 'Permitir depuração USB'",
                            fontSize = 12.sp,
                            color = TextPrimary
                        )
                    }
                }

                is AdbConnectionState.Connecting -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = CyberCyan,
                        strokeWidth = 2.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ESTABELECENDO CANAL ADB...",
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            fontSize = 14.sp
                        )
                        Text(
                            text = connectionState.step,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                is AdbConnectionState.Error -> {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(CyberCoral)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FALHA NA CONEXÃO",
                            fontWeight = FontWeight.Bold,
                            color = CyberCoral,
                            fontSize = 14.sp
                        )
                        Text(
                            text = connectionState.message,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                is AdbConnectionState.Disconnected -> {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(TextMuted)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DESCONECTADO",
                            fontWeight = FontWeight.Bold,
                            color = TextMuted,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Insira o IP do Quest 3 para iniciar o controle",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryItem(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    valueColor: Color = TextPrimary
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, fontSize = 11.sp, color = TextSecondary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = valueColor, modifier = Modifier.size(14.dp))
            }
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
