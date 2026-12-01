package com.serhandemirel.googletvremote.ui.remote

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Input
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serhandemirel.googletvremote.ui.components.ErgonomicDPad
import com.serhandemirel.googletvremote.ui.components.HoldableRemoteButton
import com.serhandemirel.googletvremote.ui.components.ModeTogglePill
import com.serhandemirel.googletvremote.ui.components.RemoteHaptics
import com.serhandemirel.googletvremote.ui.components.TouchpadSurface
import com.serhandemirel.googletvremote.ui.components.WifiWarningBanner
import com.serhandemirel.googletvremote.ui.components.rememberRemoteHaptics
import com.serhandemirel.googletvremote.ui.model.ConnectionStatus
import com.serhandemirel.googletvremote.ui.model.QuickLaunchApp
import com.serhandemirel.googletvremote.ui.model.RemoteControlMode
import com.serhandemirel.googletvremote.ui.model.RemoteKeyAction
import com.serhandemirel.googletvremote.ui.model.RemoteUiState
import com.serhandemirel.googletvremote.ui.model.SleepTimerUiState
import com.serhandemirel.googletvremote.ui.model.UpdateUiState
import com.serhandemirel.googletvremote.ui.model.VolumeUiState
import com.serhandemirel.googletvremote.ui.theme.AppThemePalette
import com.serhandemirel.googletvremote.ui.theme.ConnectedGreen
import com.serhandemirel.googletvremote.ui.theme.ConnectingAmber
import com.serhandemirel.googletvremote.ui.theme.PowerRed
import com.serhandemirel.googletvremote.ui.theme.PowerRedContainer

@Composable
fun RemoteScreen(
    uiState: RemoteUiState,
    onModeChange: (RemoteControlMode) -> Unit,
    onKeyShort: (RemoteKeyAction) -> Unit,
    onKeyLongStart: (RemoteKeyAction) -> Unit,
    onKeyLongEnd: (RemoteKeyAction) -> Unit,
    onPowerTap: () -> Unit,
    onPowerLongStart: () -> Unit,
    onPowerLongEnd: () -> Unit,
    onSendText: (String) -> Unit,
    onVoiceSearch: (String) -> Unit,
    onLaunchApp: (QuickLaunchApp) -> Unit,
    onOpenDevicePicker: () -> Unit,
    onReconnect: () -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleHardwareVolume: (Boolean) -> Unit,
    onTogglePreferTouchpad: (Boolean) -> Unit,
    onSelectThemePalette: (AppThemePalette) -> Unit,
    onToggleIrFallback: (Boolean) -> Unit,
    onSelectIrPreset: (String) -> Unit,
    onTriggerIrPower: () -> Unit,
    onCheckForUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onDismissUpdateBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = rememberRemoteHaptics(uiState.settings.hapticsEnabled)

    var showKeyboardSheet by rememberSaveable { mutableStateOf(false) }
    var showAppsSheet by rememberSaveable { mutableStateOf(false) }
    var showNumpadSheet by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerSheet by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val query = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!query.isNullOrEmpty()) {
                haptics.confirm()
                onVoiceSearch(query)
            }
        }
    }

    val launchTurkishVoiceSearch = {
        haptics.tap()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "TV'de ne aramak istersiniz?")
        }
        try {
            voiceSearchLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                "Sesli arama servisi bulunamadı",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Top Bar: Power | TV Status Pill | Sleep Timer | Device Switcher | Settings
        RemoteTopBar(
            tvName = uiState.activeTv?.name ?: "No TV Selected",
            connectionStatus = uiState.connectionStatus,
            subtitle = buildTopSubtitle(uiState),
            sleepTimer = uiState.sleepTimer,
            haptics = haptics,
            onPowerTap = onPowerTap,
            onPowerLongStart = onPowerLongStart,
            onPowerLongEnd = onPowerLongEnd,
            onOpenSleepTimer = { showSleepTimerSheet = true },
            onOpenDevicePicker = onOpenDevicePicker,
            onReconnect = onReconnect,
            onOpenSettings = { showSettingsSheet = true }
        )

        // 1a. Wi-Fi Warning Banner
        WifiWarningBanner(
            isWifiEnabled = uiState.wifiStatus.isWifiEnabled,
            isWifiConnected = uiState.wifiStatus.isWifiConnected,
            haptics = haptics
        )

        // 1b. Dismissible In-App Update Banner
        val showUpdateBanner = !uiState.updateBannerDismissed && (
            uiState.updateState is UpdateUiState.Available ||
                uiState.updateState is UpdateUiState.Downloading ||
                uiState.updateState is UpdateUiState.ReadyToInstall
            )
        AnimatedVisibility(
            visible = showUpdateBanner,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            UpdateAvailableBanner(
                updateState = uiState.updateState,
                haptics = haptics,
                onDownload = onDownloadUpdate,
                onInstall = onInstallUpdate,
                onDismiss = onDismissUpdateBanner
            )
        }

        // 2. Mode Toggle Pill (D-Pad vs Touchpad) + Live Volume Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ModeTogglePill(
                mode = uiState.mode,
                haptics = haptics,
                onModeChange = onModeChange
            )

            AnimatedVisibility(
                visible = uiState.volume.available,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LiveVolumeIndicator(volume = uiState.volume)
            }
        }

        // 3. Flexible Center Navigation Zone (D-Pad or Touchpad)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            when (uiState.mode) {
                RemoteControlMode.DPAD -> {
                    ErgonomicDPad(
                        haptics = haptics,
                        onKeyShort = onKeyShort,
                        onKeyLongStart = onKeyLongStart,
                        onKeyLongEnd = onKeyLongEnd,
                        modifier = Modifier.fillMaxHeight(0.95f)
                    )
                }

                RemoteControlMode.TOUCHPAD -> {
                    TouchpadSurface(
                        haptics = haptics,
                        onKeyShort = onKeyShort,
                        onKeyLongStart = onKeyLongStart,
                        onKeyLongEnd = onKeyLongEnd,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.95f)
                    )
                }
            }
        }

        // 4. Core Navigation Row: Back | Home | Search/Assistant | Input/Source
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CoreActionButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                label = "Back",
                action = RemoteKeyAction.BACK,
                haptics = haptics,
                onKeyShort = onKeyShort,
                modifier = Modifier.weight(1f)
            )
            CoreActionButton(
                icon = Icons.Rounded.Home,
                label = "Home",
                action = RemoteKeyAction.HOME,
                haptics = haptics,
                onKeyShort = onKeyShort,
                onKeyLongStart = onKeyLongStart,
                onKeyLongEnd = onKeyLongEnd,
                modifier = Modifier.weight(1f)
            )
            CoreActionButton(
                icon = Icons.Rounded.Search,
                label = "Search",
                action = RemoteKeyAction.SEARCH,
                haptics = haptics,
                onKeyShort = onKeyShort,
                onKeyLongStart = { onKeyLongStart(RemoteKeyAction.ASSIST) },
                onKeyLongEnd = { onKeyLongEnd(RemoteKeyAction.ASSIST) },
                modifier = Modifier.weight(1f)
            )
            CoreActionButton(
                icon = Icons.Rounded.Input,
                label = "Input",
                action = RemoteKeyAction.TV_INPUT,
                haptics = haptics,
                onKeyShort = onKeyShort,
                modifier = Modifier.weight(1f)
            )
        }

        // 5. Volume & Channel Rockers + Mute + Media Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Volume Rocker
            VerticalRockerPill(
                label = "VOL",
                topIcon = Icons.Rounded.Add,
                bottomIcon = Icons.Rounded.Remove,
                topAction = RemoteKeyAction.VOLUME_UP,
                bottomAction = RemoteKeyAction.VOLUME_DOWN,
                haptics = haptics,
                onKeyShort = onKeyShort,
                onKeyLongStart = onKeyLongStart,
                onKeyLongEnd = onKeyLongEnd,
                modifier = Modifier
                    .width(72.dp)
                    .fillMaxHeight()
            )

            // Center: Mute button + Media controls row
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Top half: Mute + Captions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HoldableRemoteButton(
                        onShortPress = { onKeyShort(RemoteKeyAction.VOLUME_MUTE) },
                        haptics = haptics,
                        shape = RoundedCornerShape(18.dp),
                        containerColor = if (uiState.volume.muted) {
                            PowerRedContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        borderColor = if (uiState.volume.muted) {
                            PowerRed.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "Mute",
                                tint = if (uiState.volume.muted) PowerRed else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (uiState.volume.muted) "Muted" else "Mute",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (uiState.volume.muted) PowerRed else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    HoldableRemoteButton(
                        onShortPress = { onKeyShort(RemoteKeyAction.CAPTIONS) },
                        haptics = haptics,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .width(56.dp)
                            .fillMaxHeight()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ClosedCaption,
                            contentDescription = "Captions",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Bottom half: Rewind | Play/Pause | Fast-Forward
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MediaIconButton(
                        icon = Icons.Rounded.FastRewind,
                        contentDescription = "Rewind",
                        action = RemoteKeyAction.MEDIA_REWIND,
                        haptics = haptics,
                        onKeyShort = onKeyShort,
                        onKeyLongStart = onKeyLongStart,
                        onKeyLongEnd = onKeyLongEnd,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    MediaIconButton(
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = "Play or Pause",
                        action = RemoteKeyAction.MEDIA_PLAY_PAUSE,
                        haptics = haptics,
                        onKeyShort = onKeyShort,
                        emphasize = true,
                        modifier = Modifier
                            .weight(1.2f)
                            .fillMaxHeight()
                    )
                    MediaIconButton(
                        icon = Icons.Rounded.FastForward,
                        contentDescription = "Fast Forward",
                        action = RemoteKeyAction.MEDIA_FAST_FORWARD,
                        haptics = haptics,
                        onKeyShort = onKeyShort,
                        onKeyLongStart = onKeyLongStart,
                        onKeyLongEnd = onKeyLongEnd,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }

            // Right: Channel Rocker
            VerticalRockerPill(
                label = "CH",
                topIcon = Icons.Rounded.KeyboardArrowUp,
                bottomIcon = Icons.Rounded.KeyboardArrowDown,
                topAction = RemoteKeyAction.CHANNEL_UP,
                bottomAction = RemoteKeyAction.CHANNEL_DOWN,
                haptics = haptics,
                onKeyShort = onKeyShort,
                onKeyLongStart = onKeyLongStart,
                onKeyLongEnd = onKeyLongEnd,
                modifier = Modifier
                    .width(72.dp)
                    .fillMaxHeight()
            )
        }

        // 6. Bottom Utility Bar: Voice | Keyboard | Apps | Numpad
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UtilityBarButton(
                icon = Icons.Rounded.Mic,
                label = "Sesli",
                highlight = false,
                onClick = launchTurkishVoiceSearch,
                modifier = Modifier.weight(1f)
            )
            UtilityBarButton(
                icon = Icons.Rounded.Keyboard,
                label = "Klavye",
                highlight = uiState.imeRequested,
                onClick = {
                    haptics.tap()
                    showKeyboardSheet = true
                },
                modifier = Modifier.weight(1f)
            )
            UtilityBarButton(
                icon = Icons.Rounded.Apps,
                label = "Apps",
                highlight = false,
                onClick = {
                    haptics.tap()
                    showAppsSheet = true
                },
                modifier = Modifier.weight(1f)
            )
            UtilityBarButton(
                icon = Icons.Rounded.Dialpad,
                label = "Tuşlar",
                highlight = false,
                onClick = {
                    haptics.tap()
                    showNumpadSheet = true
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showKeyboardSheet) {
        KeyboardInputSheet(
            initialText = uiState.imeFieldText,
            haptics = haptics,
            onSendText = onSendText,
            onKeyShort = onKeyShort,
            onDismiss = { showKeyboardSheet = false }
        )
    }

    if (showAppsSheet) {
        QuickLaunchAppsSheet(
            haptics = haptics,
            onLaunchApp = onLaunchApp,
            onDismiss = { showAppsSheet = false }
        )
    }

    if (showNumpadSheet) {
        NumpadSheet(
            haptics = haptics,
            onKeyShort = onKeyShort,
            onDismiss = { showNumpadSheet = false }
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerSheet(
            sleepTimer = uiState.sleepTimer,
            haptics = haptics,
            onStartTimer = onStartSleepTimer,
            onCancelTimer = onCancelSleepTimer,
            onDismiss = { showSleepTimerSheet = false }
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            settings = uiState.settings,
            isConnected = uiState.connectionStatus == ConnectionStatus.CONNECTED,
            currentAppVersion = uiState.currentAppVersion,
            updateState = uiState.updateState,
            haptics = haptics,
            onToggleHaptics = onToggleHaptics,
            onToggleHardwareVolume = onToggleHardwareVolume,
            onTogglePreferTouchpad = onTogglePreferTouchpad,
            onSelectThemePalette = onSelectThemePalette,
            onToggleIrFallback = onToggleIrFallback,
            onSelectIrPreset = onSelectIrPreset,
            onTriggerIrPower = onTriggerIrPower,
            onSendKeyShort = onKeyShort,
            onCheckForUpdate = onCheckForUpdate,
            onDownloadUpdate = onDownloadUpdate,
            onInstallUpdate = onInstallUpdate,
            onOpenDevicePicker = onOpenDevicePicker,
            onDismiss = { showSettingsSheet = false }
        )
    }
}

@Composable
private fun UpdateAvailableBanner(
    updateState: UpdateUiState,
    haptics: RemoteHaptics,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )

                when (updateState) {
                    is UpdateUiState.Available -> {
                        Text(
                            text = "Yeni sürüm v${updateState.versionName} mevcut",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        FilledTonalButton(
                            onClick = {
                                haptics.confirm()
                                onDownload()
                            },
                            modifier = Modifier.height(32.dp),
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Güncelle",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        IconButton(
                            onClick = {
                                haptics.tap()
                                onDismiss()
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Kapat",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    is UpdateUiState.Downloading -> {
                        val percent = (updateState.progress * 100).toInt().coerceIn(0, 100)
                        Text(
                            text = "v${updateState.versionName} indiriliyor… %$percent",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                    }

                    is UpdateUiState.ReadyToInstall -> {
                        Text(
                            text = "v${updateState.versionName} hazır",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ConnectedGreen,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        FilledTonalButton(
                            onClick = {
                                haptics.confirm()
                                onInstall()
                            },
                            modifier = Modifier.height(32.dp),
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.InstallMobile,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Yükle",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        IconButton(
                            onClick = {
                                haptics.tap()
                                onDismiss()
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Kapat",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    else -> Unit
                }
            }

            if (updateState is UpdateUiState.Downloading) {
                LinearProgressIndicator(
                    progress = { updateState.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }
    }
}

@Composable
private fun RemoteTopBar(
    tvName: String,
    connectionStatus: ConnectionStatus,
    subtitle: String?,
    sleepTimer: SleepTimerUiState,
    haptics: RemoteHaptics,
    onPowerTap: () -> Unit,
    onPowerLongStart: () -> Unit,
    onPowerLongEnd: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenDevicePicker: () -> Unit,
    onReconnect: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val statusColor = when (connectionStatus) {
        ConnectionStatus.CONNECTED -> ConnectedGreen
        ConnectionStatus.CONNECTING, ConnectionStatus.RECONNECTING -> ConnectingAmber
        ConnectionStatus.DISCONNECTED, ConnectionStatus.NEEDS_PAIRING, ConnectionStatus.ERROR -> PowerRed
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Power Button (tap = power / IR fallback, hold = power menu)
        HoldableRemoteButton(
            onShortPress = onPowerTap,
            onLongPressStart = onPowerLongStart,
            onLongPressEnd = onPowerLongEnd,
            haptics = haptics,
            shape = CircleShape,
            containerColor = PowerRedContainer,
            pressedColor = PowerRed.copy(alpha = 0.35f),
            borderColor = PowerRed.copy(alpha = 0.45f),
            confirmHapticOnTap = true,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PowerSettingsNew,
                contentDescription = "Power",
                tint = PowerRed,
                modifier = Modifier.size(22.dp)
            )
        }

        // Center Status Pill (tapping switches TV or reconnects)
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clickable {
                    haptics.tap()
                    if (connectionStatus == ConnectionStatus.DISCONNECTED || connectionStatus == ConnectionStatus.ERROR) {
                        onReconnect()
                    } else {
                        onOpenDevicePicker()
                    }
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = tvName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (connectionStatus == ConnectionStatus.DISCONNECTED || connectionStatus == ConnectionStatus.ERROR) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reconnect",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Sleep Timer Button (shows amber countdown badge when active)
        if (sleepTimer.isActive) {
            Surface(
                modifier = Modifier
                    .height(36.dp)
                    .clickable {
                        haptics.tap()
                        onOpenSleepTimer()
                    },
                shape = CircleShape,
                color = ConnectingAmber.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, ConnectingAmber.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = "Sleep Timer",
                        tint = ConnectingAmber,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = formatCountdown(sleepTimer.remainingSeconds),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = ConnectingAmber
                    )
                }
            }
        } else {
            IconButton(
                onClick = {
                    haptics.tap()
                    onOpenSleepTimer()
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = "Sleep Timer",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Device Switcher Button
        IconButton(
            onClick = {
                haptics.tap()
                onOpenDevicePicker()
            },
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = "Switch TV",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Settings Button
        IconButton(
            onClick = {
                haptics.tap()
                onOpenSettings()
            },
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Settings",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LiveVolumeIndicator(
    volume: VolumeUiState
) {
    val progress = if (volume.max > 0) {
        (volume.level.toFloat() / volume.max.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (volume.muted) {
                    Icons.AutoMirrored.Rounded.VolumeOff
                } else {
                    Icons.AutoMirrored.Rounded.VolumeUp
                },
                contentDescription = null,
                tint = if (volume.muted) PowerRed else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            LinearProgressIndicator(
                progress = { if (volume.muted) 0f else progress },
                modifier = Modifier
                    .width(46.dp)
                    .height(5.dp)
                    .clip(CircleShape),
                color = if (volume.muted) PowerRed else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Text(
                text = if (volume.muted) "0" else volume.level.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CoreActionButton(
    icon: ImageVector,
    label: String,
    action: RemoteKeyAction,
    haptics: RemoteHaptics,
    onKeyShort: (RemoteKeyAction) -> Unit,
    onKeyLongStart: ((RemoteKeyAction) -> Unit)? = null,
    onKeyLongEnd: ((RemoteKeyAction) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    HoldableRemoteButton(
        onShortPress = { onKeyShort(action) },
        onLongPressStart = onKeyLongStart?.let { { it(action) } },
        onLongPressEnd = onKeyLongEnd?.let { { it(action) } },
        haptics = haptics,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.height(56.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(21.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun VerticalRockerPill(
    label: String,
    topIcon: ImageVector,
    bottomIcon: ImageVector,
    topAction: RemoteKeyAction,
    bottomAction: RemoteKeyAction,
    haptics: RemoteHaptics,
    onKeyShort: (RemoteKeyAction) -> Unit,
    onKeyLongStart: (RemoteKeyAction) -> Unit,
    onKeyLongEnd: (RemoteKeyAction) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            HoldableRemoteButton(
                onShortPress = { onKeyShort(topAction) },
                onLongPressStart = { onKeyLongStart(topAction) },
                onLongPressEnd = { onKeyLongEnd(topAction) },
                haptics = haptics,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = Color.Transparent,
                pressedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                borderColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Icon(
                    imageVector = topIcon,
                    contentDescription = "$label Up",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }

            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HoldableRemoteButton(
                onShortPress = { onKeyShort(bottomAction) },
                onLongPressStart = { onKeyLongStart(bottomAction) },
                onLongPressEnd = { onKeyLongEnd(bottomAction) },
                haptics = haptics,
                shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
                containerColor = Color.Transparent,
                pressedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                borderColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Icon(
                    imageVector = bottomIcon,
                    contentDescription = "$label Down",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun MediaIconButton(
    icon: ImageVector,
    contentDescription: String,
    action: RemoteKeyAction,
    haptics: RemoteHaptics,
    onKeyShort: (RemoteKeyAction) -> Unit,
    onKeyLongStart: ((RemoteKeyAction) -> Unit)? = null,
    onKeyLongEnd: ((RemoteKeyAction) -> Unit)? = null,
    emphasize: Boolean = false,
    modifier: Modifier = Modifier
) {
    HoldableRemoteButton(
        onShortPress = { onKeyShort(action) },
        onLongPressStart = onKeyLongStart?.let { { it(action) } },
        onLongPressEnd = onKeyLongEnd?.let { { it(action) } },
        haptics = haptics,
        shape = RoundedCornerShape(18.dp),
        containerColor = if (emphasize) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        borderColor = if (emphasize) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        modifier = modifier
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun UtilityBarButton(
    icon: ImageVector,
    label: String,
    highlight: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (highlight) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (highlight) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlight) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = if (highlight) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1
            )
        }
    }
}

private fun buildTopSubtitle(uiState: RemoteUiState): String {
    if (!uiState.wifiStatus.isReady) {
        return "Wi-Fi yok"
    }
    return when (uiState.connectionStatus) {
        ConnectionStatus.CONNECTED -> {
            val pkg = uiState.currentAppPackage
            if (!pkg.isNullOrBlank()) {
                formatAppPackageName(pkg)
            } else if (!uiState.isTvPoweredOn) {
                "Beklemede"
            } else {
                "Bağlı"
            }
        }

        ConnectionStatus.CONNECTING -> "Bağlanıyor..."
        ConnectionStatus.RECONNECTING -> "Yeniden bağlanıyor..."
        ConnectionStatus.NEEDS_PAIRING -> "Eşleştirme gerekli"
        ConnectionStatus.ERROR -> "Bağlı değil"
        ConnectionStatus.DISCONNECTED -> "Bağlı değil"
    }
}

private fun formatAppPackageName(packageName: String): String {
    return when (packageName) {
        "com.google.android.youtube.tv" -> "YouTube"
        "com.netflix.ninja" -> "Netflix"
        "com.amazon.amazonvideo.livingroom" -> "Prime Video"
        "com.disney.disneyplus" -> "Disney+"
        "com.trt.tabii.android" -> "TRT Tabii"
        "com.exxen.android" -> "Exxen"
        "com.dsmart.blu.android" -> "BluTV"
        "com.beonetv.tod" -> "TOD"
        "com.spotify.tv.android" -> "Spotify"
        "com.android.vending" -> "Google Play"
        "com.android.tv.settings" -> "TV Settings"
        "com.google.android.apps.tv.launcherx" -> "Google TV Home"
        else -> packageName.substringAfterLast('.')
    }
}
