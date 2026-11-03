package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.AdbConnectionState
import com.example.domain.model.QuestPackage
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
fun PackagesTab(
    uiState: QuestDashboardUiState,
    onSearchQueryChange: (String) -> Unit,
    onToggleShowSystemApps: (Boolean) -> Unit,
    onTogglePackageSelection: (String) -> Unit,
    onSelectAllFiltered: (List<QuestPackage>) -> Unit,
    onDeselectAll: () -> Unit,
    onBatchUninstallConfirm: () -> Unit,
    onLaunchPackage: (String) -> Unit,
    onRefreshPackages: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = uiState.connectionState is AdbConnectionState.Connected
    var showBatchConfirmDialog by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(isConnected) {
        if (isConnected && uiState.packages.isEmpty() && !uiState.isLoadingPackages) {
            onRefreshPackages()
        }
    }

    val filteredPackages = remember(uiState.packages, uiState.packageSearchQuery, uiState.showSystemApps) {
        uiState.packages.filter { pkg ->
            val matchesQuery = uiState.packageSearchQuery.isBlank() ||
                    pkg.packageName.contains(uiState.packageSearchQuery, ignoreCase = true)
            val matchesSystem = if (uiState.showSystemApps) true else !pkg.isSystemApp
            matchesQuery && matchesSystem
        }
    }

    val selectedCount = uiState.packages.count { it.isSelected }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Search Bar & Filter Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.packageSearchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Buscar pacote ou jogo...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = CyberCyan) },
                    trailingIcon = {
                        if (uiState.packageSearchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Limpar busca", tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberCyan,
                        unfocusedBorderColor = DarkCardBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("package_search_input")
                )

                IconButton(
                    onClick = onRefreshPackages,
                    enabled = isConnected && !uiState.isLoadingPackages,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Atualizar lista", tint = CyberCyan)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Filter row: User apps vs System apps + Selection helpers
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !uiState.showSystemApps,
                        onClick = { onToggleShowSystemApps(false) },
                        label = { Text("Apps Usuário", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyberCyan.copy(alpha = 0.2f),
                            selectedLabelColor = CyberCyan
                        )
                    )

                    FilterChip(
                        selected = uiState.showSystemApps,
                        onClick = { onToggleShowSystemApps(true) },
                        label = { Text("Todos (inc. Sistema)", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyberViolet.copy(alpha = 0.2f),
                            selectedLabelColor = CyberViolet
                        )
                    )
                }

                if (filteredPackages.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            if (selectedCount == filteredPackages.size) onDeselectAll()
                            else onSelectAllFiltered(filteredPackages)
                        }
                    ) {
                        Text(
                            text = if (selectedCount == filteredPackages.size) "Desmarcar" else "Marcar Todos",
                            fontSize = 12.sp,
                            color = CyberCyan
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Batch uninstall progress bar
            if (uiState.isBatchUninstalling && uiState.batchUninstallProgress != null) {
                val (current, total) = uiState.batchUninstallProgress
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyberCoral),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Desinstalando: $current de $total",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CyberCoral
                            )
                            Text(
                                text = "${((current.toFloat() / total) * 100).toInt()}%",
                                fontSize = 12.sp,
                                color = TextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { current.toFloat() / total.coerceAtLeast(1) },
                            modifier = Modifier.fillMaxWidth(),
                            color = CyberCoral,
                            trackColor = DarkCardBorder
                        )
                        uiState.currentUninstallingPackage?.let { pkg ->
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = pkg, fontSize = 11.sp, color = TextSecondary, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }

            // List of packages
            if (!isConnected) {
                NotConnectedPlaceholder(modifier = Modifier.weight(1f))
            } else if (uiState.isLoadingPackages) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CyberCyan)
                }
            } else if (filteredPackages.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Nenhum aplicativo encontrado nesta categoria", color = TextSecondary)
                        Button(
                            onClick = onRefreshPackages,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberCyan,
                                contentColor = DarkObsidian
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("RECARREGAR APPS DO QUEST 3", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredPackages, key = { it.packageName }) { item ->
                        PackageListItem(
                            item = item,
                            onToggleSelection = { onTogglePackageSelection(item.packageName) },
                            onLaunch = { onLaunchPackage(item.packageName) }
                        )
                    }
                    item {
                        Spacer(modifier = Modifier.height(80.dp)) // Padding for floating bar
                    }
                }
            }
        }

        // Floating Batch Action Bar
        AnimatedVisibility(
            visible = selectedCount > 0,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceElevated),
                border = androidx.compose.foundation.BorderStroke(1.dp, CyberCoral),
                shape = RoundedCornerShape(14.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("batch_action_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "$selectedCount selecionado(s)",
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Ação de desinstalação em lote",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }

                    Button(
                        onClick = { showBatchConfirmDialog = true },
                        enabled = !uiState.isBatchUninstalling,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyberCoral,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("batch_uninstall_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("DESINSTALAR", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    // Confirmation Dialog
    if (showBatchConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showBatchConfirmDialog = false },
            title = { Text("Confirmar Desinstalação em Lote", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Tem certeza que deseja desinstalar os $selectedCount aplicativos selecionados do Meta Quest 3? " +
                            "Esta ação removerá os jogos/aplicativos e seus dados salvos."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBatchConfirmDialog = false
                        onBatchUninstallConfirm()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyberCoral)
                ) {
                    Text("Sim, Desinstalar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchConfirmDialog = false }) {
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
private fun PackageListItem(
    item: QuestPackage,
    onToggleSelection: () -> Unit,
    onLaunch: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (item.isSelected) CyberViolet.copy(alpha = 0.15f) else DarkSurface
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (item.isSelected) CyberViolet else DarkCardBorder
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggleSelection() }
            .testTag("package_item_${item.packageName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = item.isSelected,
                onCheckedChange = { onToggleSelection() },
                colors = CheckboxDefaults.colors(
                    checkedColor = CyberViolet,
                    checkmarkColor = Color.White,
                    uncheckedColor = DarkCardBorder
                ),
                modifier = Modifier.size(28.dp)
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.simpleName,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = TextPrimary
                )
                Text(
                    text = item.packageName,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace
                )
            }

            IconButton(
                onClick = onLaunch,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Abrir no Quest 3",
                    tint = CyberMint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun NotConnectedPlaceholder(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Apps, contentDescription = null, tint = TextMuted, modifier = Modifier.size(56.dp))
        Spacer(modifier = Modifier.height(12.dp))
        Text("Meta Quest 3 Desconectado", fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "Conecte-se na aba Conexão para carregar os aplicativos.",
            fontSize = 12.sp,
            color = TextSecondary
        )
    }
}
