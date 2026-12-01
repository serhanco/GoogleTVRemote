package com.serhandemirel.googletvremote

import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.serhandemirel.googletvremote.ui.RemoteViewModel
import com.serhandemirel.googletvremote.ui.discovery.DiscoveryScreen
import com.serhandemirel.googletvremote.ui.model.RemoteKeyAction
import com.serhandemirel.googletvremote.ui.pairing.PairingDialog
import com.serhandemirel.googletvremote.ui.remote.RemoteScreen
import com.serhandemirel.googletvremote.ui.theme.GoogleTvRemoteTheme
import com.serhandemirel.googletvremote.ui.theme.OledBlack

class MainActivity : ComponentActivity() {

    private val viewModel: RemoteViewModel by viewModels()

    private var activeHardwareVolumeLongKey: RemoteKeyAction? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            val uiState by viewModel.uiState.collectAsState()

            GoogleTvRemoteTheme(palette = uiState.settings.themePalette) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = OledBlack
                ) {
                    if (uiState.showDiscoveryScreen) {
                        DiscoveryScreen(
                            savedTvs = uiState.savedTvs,
                            discoveredTvs = uiState.discoveredTvs,
                            activeTvId = uiState.activeTv?.id,
                            connectionStatus = uiState.connectionStatus,
                            isDiscovering = uiState.isDiscovering,
                            wifiStatus = uiState.wifiStatus,
                            hapticsEnabled = uiState.settings.hapticsEnabled,
                            canNavigateBack = uiState.activeTv != null,
                            onBack = viewModel::closeDevicePicker,
                            onRefreshDiscovery = viewModel::refreshDiscovery,
                            onSelectSavedTv = viewModel::selectSavedTv,
                            onSelectDiscoveredTv = viewModel::selectDiscoveredTv,
                            onForgetSavedTv = viewModel::forgetSavedTv,
                            onConnectManualIp = viewModel::connectManualIp
                        )
                    } else {
                        RemoteScreen(
                            uiState = uiState,
                            onModeChange = viewModel::setMode,
                            onKeyShort = viewModel::sendKeyShort,
                            onKeyLongStart = viewModel::sendKeyLongStart,
                            onKeyLongEnd = viewModel::sendKeyLongEnd,
                            onPowerTap = viewModel::onPowerTap,
                            onPowerLongStart = viewModel::onPowerLongStart,
                            onPowerLongEnd = viewModel::onPowerLongEnd,
                            onSendText = viewModel::sendText,
                            onVoiceSearch = viewModel::sendVoiceSearch,
                            onLaunchApp = viewModel::launchApp,
                            onOpenDevicePicker = viewModel::openDevicePicker,
                            onReconnect = viewModel::reconnectNow,
                            onStartSleepTimer = viewModel::startSleepTimer,
                            onCancelSleepTimer = viewModel::cancelSleepTimer,
                            onToggleHaptics = viewModel::setHapticsEnabled,
                            onToggleHardwareVolume = viewModel::setHardwareVolumeEnabled,
                            onTogglePreferTouchpad = viewModel::setPreferTouchpad,
                            onSelectThemePalette = viewModel::setThemePalette,
                            onToggleIrFallback = viewModel::setIrFallbackEnabled,
                            onSelectIrPreset = viewModel::setSelectedIrPreset,
                            onTriggerIrPower = viewModel::triggerIrPower,
                            onCheckForUpdate = viewModel::checkForUpdate,
                            onDownloadUpdate = viewModel::downloadUpdate,
                            onInstallUpdate = ::launchUpdateInstall,
                            onDismissUpdateBanner = viewModel::dismissUpdateBanner
                        )
                    }

                    PairingDialog(
                        pairingState = uiState.pairingState,
                        hapticsEnabled = uiState.settings.hapticsEnabled,
                        onSubmitPin = viewModel::submitPairingPin,
                        onRetry = viewModel::retryPairing,
                        onCancel = viewModel::cancelPairing
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForeground()
    }

    override fun onStop() {
        super.onStop()
        releaseHardwareVolumeLongPress()
        viewModel.onAppBackground()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> RemoteKeyAction.VOLUME_UP
            KeyEvent.KEYCODE_VOLUME_DOWN -> RemoteKeyAction.VOLUME_DOWN
            else -> null
        }

        if (action != null && viewModel.shouldInterceptHardwareVolume()) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    when (event.repeatCount) {
                        0 -> viewModel.sendKeyShort(action)
                        1 -> {
                            activeHardwareVolumeLongKey = action
                            viewModel.sendKeyLongStart(action)
                        }
                    }
                }

                KeyEvent.ACTION_UP -> {
                    if (activeHardwareVolumeLongKey == action) {
                        activeHardwareVolumeLongKey = null
                        viewModel.sendKeyLongEnd(action)
                    }
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun launchUpdateInstall() {
        val (hasPermission, intent) = viewModel.prepareInstallIntent()
        if (!hasPermission) {
            Toast.makeText(
                this,
                "Bilinmeyen kaynaklardan yükleme iznini açıp tekrar dokunun",
                Toast.LENGTH_LONG
            ).show()
            if (intent != null) {
                runCatching { startActivity(intent) }
            }
        } else if (intent != null) {
            runCatching { startActivity(intent) }
        }
    }

    private fun releaseHardwareVolumeLongPress() {
        val held = activeHardwareVolumeLongKey ?: return
        activeHardwareVolumeLongKey = null
        viewModel.sendKeyLongEnd(held)
    }
}
