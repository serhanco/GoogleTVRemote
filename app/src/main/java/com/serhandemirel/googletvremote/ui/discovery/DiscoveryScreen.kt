package com.serhandemirel.googletvremote.ui.discovery

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serhandemirel.googletvremote.discovery.WifiStatus
import com.serhandemirel.googletvremote.ui.components.WifiWarningBanner
import com.serhandemirel.googletvremote.ui.components.rememberRemoteHaptics
import com.serhandemirel.googletvremote.ui.model.ConnectionStatus
import com.serhandemirel.googletvremote.ui.model.TvDeviceItem
import com.serhandemirel.googletvremote.ui.theme.ConnectedGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryScreen(
    savedTvs: List<TvDeviceItem>,
    discoveredTvs: List<TvDeviceItem>,
    activeTvId: String?,
    connectionStatus: ConnectionStatus,
    isDiscovering: Boolean,
    wifiStatus: WifiStatus = WifiStatus(),
    hapticsEnabled: Boolean,
    canNavigateBack: Boolean,
    onBack: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onSelectSavedTv: (TvDeviceItem) -> Unit,
    onSelectDiscoveredTv: (TvDeviceItem) -> Unit,
    onForgetSavedTv: (TvDeviceItem) -> Unit,
    onConnectManualIp: (name: String, host: String, remotePort: Int, pairingPort: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberRemoteHaptics(hapticsEnabled)
    var showManualIpDialog by rememberSaveable { mutableStateOf(false) }

    // Filter out already-saved hosts from discovered list to keep UI clean
    val savedHosts = remember(savedTvs) { savedTvs.map { it.host }.toSet() }
    val newDiscoveredTvs = remember(discoveredTvs, savedHosts) {
        discoveredTvs.filter { it.host !in savedHosts }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Select Google TV",
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                navigationIcon = {
                    if (canNavigateBack) {
                        IconButton(onClick = {
                            haptics.tap()
                            onBack()
                        }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to Remote"
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        haptics.tap()
                        onRefreshDiscovery()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh scan"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            WifiWarningBanner(
                isWifiEnabled = wifiStatus.isWifiEnabled,
                isWifiConnected = wifiStatus.isWifiConnected,
                haptics = haptics,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            // Saved / Paired TVs section
            if (savedTvs.isNotEmpty()) {
                item(key = "saved_header") {
                    SectionHeader(
                        title = "Saved TVs",
                        subtitle = "Tap to reconnect instantly"
                    )
                }
                items(savedTvs, key = { "saved_${it.id}" }) { tv ->
                    val isConnected = tv.id == activeTvId && connectionStatus == ConnectionStatus.CONNECTED
                    TvDeviceCard(
                        tv = tv,
                        subtitle = buildString {
                            append("${tv.host}:${tv.remotePort}")
                            if (isConnected) append("  •  Connected")
                        },
                        isConnected = isConnected,
                        onClick = {
                            haptics.tap()
                            onSelectSavedTv(tv)
                        },
                        trailingContent = {
                            IconButton(onClick = {
                                haptics.tap()
                                onForgetSavedTv(tv)
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Forget ${tv.name}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    )
                }
                item(key = "spacer_1") {
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            // Discovered TVs via mDNS
            item(key = "discovered_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SectionHeader(
                        title = "Nearby Google TVs",
                        subtitle = "Scanning Wi-Fi via mDNS"
                    )
                    if (isDiscovering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (newDiscoveredTvs.isEmpty()) {
                item(key = "empty_discovered") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = if (isDiscovering) {
                                    "Looking for Google TV on your Wi-Fi…"
                                } else {
                                    "No new TVs found automatically"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Ensure your phone and TV are on the same Wi-Fi network, or connect directly using your TV's IP address.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(newDiscoveredTvs, key = { "disc_${it.host}_${it.remotePort}" }) { tv ->
                    TvDeviceCard(
                        tv = tv,
                        subtitle = "${tv.host}:${tv.remotePort}  •  Tap to pair",
                        isConnected = false,
                        onClick = {
                            haptics.tap()
                            onSelectDiscoveredTv(tv)
                        }
                    )
                }
            }

            // Manual IP Fallback Card
            item(key = "manual_ip_cta") {
                Spacer(modifier = Modifier.height(6.dp))
                FilledTonalButton(
                    onClick = {
                        haptics.tap()
                        showManualIpDialog = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Connect Manually by IP",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
        }
    }

    if (showManualIpDialog) {
        ManualIpDialog(
            onDismiss = { showManualIpDialog = false },
            onConfirm = { name, host, remotePort, pairingPort ->
                showManualIpDialog = false
                haptics.confirm()
                onConnectManualIp(name, host, remotePort, pairingPort)
            }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TvDeviceCard(
    tv: TvDeviceItem,
    subtitle: String,
    isConnected: Boolean,
    onClick: () -> Unit,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (isConnected) {
                ConnectedGreen.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                color = if (isConnected) {
                    ConnectedGreen.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Tv,
                        contentDescription = null,
                        tint = if (isConnected) ConnectedGreen else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tv.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isConnected) ConnectedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}

@Composable
fun ManualIpDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, host: String, remotePort: Int, pairingPort: Int) -> Unit
) {
    var ipText by rememberSaveable { mutableStateOf("") }
    var nameText by rememberSaveable { mutableStateOf("") }
    var remotePortText by rememberSaveable { mutableStateOf("6466") }
    var pairingPortText by rememberSaveable { mutableStateOf("6467") }
    var errorText by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lan,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Connect by IP",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Find your TV's IP under Settings → Network & Internet → Wi-Fi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = ipText,
                    onValueChange = {
                        ipText = it
                        errorText = null
                    },
                    label = { Text("TV IP Address") },
                    placeholder = { Text("192.168.1.42") },
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("TV Name (optional)") },
                    placeholder = { Text("Dijitsu Google TV") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = remotePortText,
                        onValueChange = { remotePortText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Remote Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pairingPortText,
                        onValueChange = { pairingPortText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Pairing Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val host = ipText.trim()
                    if (host.isEmpty()) {
                        errorText = "Enter a valid IP address or hostname"
                        return@Button
                    }
                    val remotePort = remotePortText.toIntOrNull()?.takeIf { it in 1..65535 } ?: 6466
                    val pairingPort = pairingPortText.toIntOrNull()?.takeIf { it in 1..65535 } ?: 6467
                    val resolvedName = nameText.trim().ifEmpty { "Google TV ($host)" }
                    onConfirm(resolvedName, host, remotePort, pairingPort)
                }
            ) {
                Text("Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
