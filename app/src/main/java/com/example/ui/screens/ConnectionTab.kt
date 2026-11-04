package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material.icons.filled.WifiOff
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.adb.DiscoveredAdbDevice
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
    onApplySubnetFixClick: () -> Unit = {},
    onScanNetworkClick: () -> Unit = {},
    onScanDynamicPortClick: () -> Unit = {},
    onSelectDiscoveredDevice: (DiscoveredAdbDevice) -> Unit = {},
    onLockPort5555Click: () -> Unit = {},
    onActivateOverUsbClick: () -> Unit = {},
    onBrowserUrlChange: (String) -> Unit = {},
    onOpenUrlInQuestClick: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isConnected = uiState.connectionState is AdbConnectionState.Connected
    val clipboardManager = LocalClipboardManager.current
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

        // Self-Phone IP Warning Banner (e.g. user/scanner put 192.168.1.6 which is the phone itself)
        val isSelfPhoneIp = uiState.localPhoneIp != null && uiState.ipAddress.trim() == uiState.localPhoneIp
        AnimatedVisibility(visible = isSelfPhoneIp && !isConnected) {
            val phoneIp = uiState.localPhoneIp ?: ""
            val defaultQuestIp = phoneIp.substringBeforeLast(".", "192.168.1") + ".13"
            Card(
                colors = CardDefaults.cardColors(containerColor = CyberCoral.copy(alpha = 0.16f)),
                border = BorderStroke(1.dp, CyberCoral),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("self_ip_warning_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = CyberCoral,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "ESSE IP ($phoneIp) É DO SEU PRÓPRIO CELULAR!",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberCoral
                        )
                    }

                    Text(
                        text = "O endereço $phoneIp é deste smartphone (veja 'Celular: $phoneIp' abaixo), e não do Quest 3! " +
                                "Por isso deu erro SSL CERTIFICATE_UNKNOWN (tentando conectar no próprio celular). " +
                                "Toque abaixo para voltar ao IP do Quest 3 ($defaultQuestIp).",
                        fontSize = 12.sp,
                        color = TextPrimary,
                        lineHeight = 17.sp
                    )

                    Button(
                        onClick = {
                            onIpChange(defaultQuestIp)
                            onPortChange("5555")
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyberCoral,
                            contentColor = DarkObsidian
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .testTag("fix_self_ip_button")
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "TROCAR PARA O IP DO QUEST ($defaultQuestIp:5555)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Subnet Typo Warning Banner (e.g. 192.169.1.13 vs phone's 192.168.1.6)
        AnimatedVisibility(visible = uiState.suggestedIpFix != null && !isConnected) {
            val suggestedIp = uiState.suggestedIpFix ?: ""
            Card(
                colors = CardDefaults.cardColors(containerColor = CyberAmber.copy(alpha = 0.14f)),
                border = BorderStroke(1.dp, CyberAmber),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("subnet_typo_warning_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = CyberAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "ATENÇÃO: SUB-REDE DIFERENTE DETECTADA!",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberAmber
                        )
                    }

                    Text(
                        text = "Seu celular está no Wi-Fi ${uiState.localPhoneIp ?: ""}, mas você digitou ${uiState.ipAddress}. " +
                                "Isso causa erro ECONNREFUSED. O IP correto do seu Quest 3 provavelmente é $suggestedIp.",
                        fontSize = 12.sp,
                        color = TextPrimary,
                        lineHeight = 17.sp
                    )

                    Button(
                        onClick = onApplySubnetFixClick,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyberAmber,
                            contentColor = DarkObsidian
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .testTag("fix_subnet_button")
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "CORRIGIR IP PARA $suggestedIp",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // IP & Port Configuration Card
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, DarkCardBorder),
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
                        text = "CONEXÃO ADB WIRELESS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = CyberCyan
                    )

                    uiState.localPhoneIp?.let { phoneIp ->
                        Text(
                            text = "Celular: $phoneIp",
                            fontSize = 11.sp,
                            color = CyberMint,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = uiState.ipAddress,
                        onValueChange = onIpChange,
                        label = { Text("Endereço IP do Quest 3") },
                        placeholder = { Text("192.168.1.13") },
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
                            .width(102.dp)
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
                            enabled = !isConnecting && !uiState.isScanningNetwork,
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
                            border = BorderStroke(1.dp, CyberCoral),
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

                // Network & Dynamic Port Discovery Tools (when disconnected)
                if (!isConnected) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onScanNetworkClick,
                            enabled = !isConnecting && !uiState.isScanningNetwork,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CyberViolet),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberViolet),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("scan_network_button")
                        ) {
                            Icon(Icons.Default.WifiFind, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Buscar Quest na Rede", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onScanDynamicPortClick,
                            enabled = !isConnecting && !uiState.isScanningNetwork,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CyberMint),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberMint),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("scan_dynamic_port_button")
                        ) {
                            Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Buscar Porta no IP", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // PC-Free USB-C OTG Port 5555 Activator Button
                    OutlinedButton(
                        onClick = onActivateOverUsbClick,
                        enabled = !isConnecting && !uiState.isScanningNetwork,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CyberAmber),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberAmber),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("usb_otg_activate_button")
                    ) {
                        Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ATIVAR PORTA 5555 VIA CABO USB NO CELULAR (SEM PC)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 15.sp
                        )
                    }

                    if (uiState.isScanningNetwork) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = uiState.scanStatusMessage ?: "Escaneando...",
                                fontSize = 11.sp,
                                color = CyberCyan,
                                fontFamily = FontFamily.Monospace
                            )
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = CyberCyan,
                                trackColor = DarkCardBorder
                            )
                        }
                    }

                    if (uiState.discoveredDevices.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "DISPOSITIVOS ADB DESCOBERTOS NA REDE:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CyberMint
                            )
                            uiState.discoveredDevices.forEach { dev ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                                    border = BorderStroke(1.dp, CyberMint.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectDiscoveredDevice(dev) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "${dev.ipAddress}:${dev.port}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = CyberMint,
                                                fontFamily = FontFamily.Monospace
                                            )
                                            Text(
                                                text = dev.label,
                                                fontSize = 11.sp,
                                                color = TextSecondary
                                            )
                                        }
                                        Text(
                                            text = "TOQUE PARA CONECTAR",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = CyberCyan
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Controls (Wake device / Reboot / Lock Port 5555)
        if (isConnected) {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, DarkCardBorder),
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
                            border = BorderStroke(1.dp, CyberMint),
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
                            border = BorderStroke(1.dp, CyberAmber),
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

                    // Button to lock Quest 3 to port 5555 if connected via a dynamic port
                    OutlinedButton(
                        onClick = onLockPort5555Click,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CyberCyan),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("lock_port_5555_button")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "FIXAR PORTA 5555 NO QUEST 3 (SEM PC)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "Dica: 'Despertar Quest' liga a tela remotamente. 'Fixar Porta 5555' mantém o Quest aceitando conexões sempre na porta 5555.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }
        }

        // Open Link in Meta Quest 3 Browser Card
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, if (isConnected) CyberCyan.copy(alpha = 0.5f) else DarkCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("open_url_card")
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "ABRIR LINK NO NAVEGADOR DO QUEST 3",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.0.sp,
                            color = CyberCyan
                        )
                    }
                }

                Text(
                    text = "Cole qualquer link do celular para abrir direto no navegador do Meta Quest 3 (com.oculus.browser).",
                    fontSize = 12.sp,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = uiState.browserUrlInput,
                    onValueChange = onBrowserUrlChange,
                    label = { Text("Link / URL (ex: youtube.com ou https://...)") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    trailingIcon = {
                        if (uiState.browserUrlInput.isNotEmpty()) {
                            IconButton(
                                onClick = { onBrowserUrlChange("") },
                                modifier = Modifier.testTag("clear_url_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Limpar link",
                                    tint = TextSecondary
                                )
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("browser_url_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Paste from Clipboard Button
                    OutlinedButton(
                        onClick = {
                            val clipText = clipboardManager.getText()?.text?.trim().orEmpty()
                            if (clipText.isNotEmpty()) {
                                onBrowserUrlChange(clipText)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CyberViolet),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberViolet),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("paste_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = "Colar da área de transferência",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "COLAR LINK",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // 1-Tap Paste & Open Directly in Quest Browser
                    OutlinedButton(
                        onClick = {
                            val clipText = clipboardManager.getText()?.text?.trim().orEmpty()
                            if (clipText.isNotEmpty()) {
                                onBrowserUrlChange(clipText)
                                onOpenUrlInQuestClick(clipText)
                            } else {
                                onOpenUrlInQuestClick(null)
                            }
                        },
                        enabled = isConnected && !uiState.isOpeningBrowserUrl,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CyberMint),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberMint),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("paste_and_open_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInBrowser,
                            contentDescription = "Colar e abrir imediatamente",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "COLAR E ABRIR",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Button(
                    onClick = { onOpenUrlInQuestClick(null) },
                    enabled = isConnected && uiState.browserUrlInput.isNotBlank() && !uiState.isOpeningBrowserUrl,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberCyan,
                        contentColor = DarkObsidian,
                        disabledContainerColor = DarkSurfaceVariant,
                        disabledContentColor = TextMuted
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("open_url_quest_button")
                ) {
                    if (uiState.isOpeningBrowserUrl) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = DarkObsidian,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("ABRINDO NO QUEST 3...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    } else {
                        Icon(
                            imageVector = Icons.Default.OpenInBrowser,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isConnected) "ABRIR NO NAVEGADOR DO QUEST 3" else "CONECTE AO QUEST 3 PARA ABRIR LINK",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        if (isConnected) {
            // Headset Telemetry Card
            uiState.deviceInfo?.let { info ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(1.dp, DarkCardBorder),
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

        // Guide / Instructions Card explaining ECONNREFUSED & Wireless Debugging Port
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant.copy(alpha = 0.5f)),
            border = BorderStroke(1.dp, DarkCardBorder),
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
                        text = "COMO RESOLVER ERRO 'ECONNREFUSED' NO QUEST 3:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan
                    )
                }

                Text(
                    text = "1. Verifique a sub-rede do IP: Se o seu celular é 192.168.1.6, o Quest 3 também começa com 192.168.1.x (cuidado para não digitar 192.169.1.x).\n" +
                            "2. Porta da Depuração Sem Fio: Quando você ativa 'Depuração Sem Fio' direto nas configurações do Quest 3 (sem usar PC), o Quest abre uma porta dinâmica de 5 dígitos (ex: 38491 ou 42155) e NÃO a 5555.\n" +
                            "3. Digite o IP correto do Quest e toque em 'Buscar Porta no IP' (ou digite a porta mostrada em Configurações > Sistema > Desenvolvedor > Depuração Sem Fio).\n" +
                            "4. Após conectar pela primeira vez, toque em 'Fixar Porta 5555' para travar na porta 5555!",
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
        border = BorderStroke(1.dp, DarkCardBorder),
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
