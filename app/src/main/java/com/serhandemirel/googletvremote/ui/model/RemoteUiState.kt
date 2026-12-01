package com.serhandemirel.googletvremote.ui.model

import com.serhandemirel.googletvremote.discovery.WifiStatus
import com.serhandemirel.googletvremote.ui.theme.AppThemePalette

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    NEEDS_PAIRING,
    ERROR
}

enum class RemoteControlMode {
    DPAD,
    TOUCHPAD
}

enum class RemoteKeyAction(val keyCode: Int) {
    HOME(3),
    BACK(4),
    DIGIT_0(7),
    DIGIT_1(8),
    DIGIT_2(9),
    DIGIT_3(10),
    DIGIT_4(11),
    DIGIT_5(12),
    DIGIT_6(13),
    DIGIT_7(14),
    DIGIT_8(15),
    DIGIT_9(16),
    DPAD_UP(19),
    DPAD_DOWN(20),
    DPAD_LEFT(21),
    DPAD_RIGHT(22),
    DPAD_CENTER(23),
    VOLUME_UP(24),
    VOLUME_DOWN(25),
    POWER(26),
    ENTER(66),
    DEL(67),
    MENU(82),
    SEARCH(84),
    MEDIA_PLAY_PAUSE(85),
    MEDIA_REWIND(89),
    MEDIA_FAST_FORWARD(90),
    VOLUME_MUTE(164),
    INFO(165),
    CHANNEL_UP(166),
    CHANNEL_DOWN(167),
    GUIDE(172),
    CAPTIONS(175),
    SETTINGS(176),
    TV_INPUT(178),
    ASSIST(219),
    BRIGHTNESS_DOWN(220),
    BRIGHTNESS_UP(221),
    TV_ZOOM_MODE(255),
    TV_MEDIA_CONTEXT_MENU(257)
}

data class TvDeviceItem(
    val id: String,
    val name: String,
    val host: String,
    val remotePort: Int = 6466,
    val pairingPort: Int = 6467,
    val isSaved: Boolean = false,
    val isDiscovered: Boolean = false,
    val lastConnectedMs: Long = 0L
)

sealed interface PairingUiState {
    data object Idle : PairingUiState
    data class Connecting(val tvName: String) : PairingUiState
    data class WaitingForPin(
        val tvName: String,
        val errorMessage: String? = null
    ) : PairingUiState

    data class Verifying(val tvName: String) : PairingUiState
    data class Error(
        val tvName: String,
        val message: String
    ) : PairingUiState
}

data class VolumeUiState(
    val level: Int = 0,
    val max: Int = 100,
    val muted: Boolean = false,
    val available: Boolean = false
)

data class SleepTimerUiState(
    val isActive: Boolean = false,
    val remainingSeconds: Long = 0L,
    val totalMinutes: Int = 0
)

data class IrPresetUiItem(
    val name: String,
    val displayName: String
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Available(val versionName: String, val releaseNotes: String) : UpdateUiState
    data class Downloading(val versionName: String, val progress: Float) : UpdateUiState
    data class ReadyToInstall(val versionName: String) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

data class RemoteSettingsState(
    val hapticsEnabled: Boolean = true,
    val hardwareVolumeEnabled: Boolean = true,
    val preferTouchpad: Boolean = false,
    val irFallbackEnabled: Boolean = false,
    val hasIrBlaster: Boolean = false,
    val isIrCompatibleTv: Boolean = false,
    val matchingIrPresets: List<IrPresetUiItem> = emptyList(),
    val selectedIrPresetName: String? = null,
    val themePalette: AppThemePalette = AppThemePalette.OCEAN_BLUE
)

data class QuickLaunchApp(
    val id: String,
    val name: String,
    val appLink: String? = null,
    val keyAction: RemoteKeyAction? = null,
    val badgeText: String,
    val accentColorHex: Long
)

val DefaultQuickLaunchApps: List<QuickLaunchApp> = listOf(
    QuickLaunchApp(
        id = "youtube",
        name = "YouTube",
        appLink = "https://www.youtube.com",
        badgeText = "YT",
        accentColorHex = 0xFFFF3B30
    ),
    QuickLaunchApp(
        id = "netflix",
        name = "Netflix",
        appLink = "https://www.netflix.com/title",
        badgeText = "N",
        accentColorHex = 0xFFE50914
    ),
    QuickLaunchApp(
        id = "prime_video",
        name = "Prime Video",
        appLink = "https://app.primevideo.com",
        badgeText = "PV",
        accentColorHex = 0xFF00A8E1
    ),
    QuickLaunchApp(
        id = "disney_plus",
        name = "Disney+",
        appLink = "https://www.disneyplus.com",
        badgeText = "D+",
        accentColorHex = 0xFF1A6BFF
    ),
    QuickLaunchApp(
        id = "trt_tabii",
        name = "TRT Tabii",
        appLink = "market://launch?id=com.trt.tabii.android",
        badgeText = "TB",
        accentColorHex = 0xFF00D084
    ),
    QuickLaunchApp(
        id = "exxen",
        name = "Exxen",
        appLink = "market://launch?id=com.exxen.android",
        badgeText = "EX",
        accentColorHex = 0xFFFFCC00
    ),
    QuickLaunchApp(
        id = "blutv",
        name = "BluTV",
        appLink = "market://launch?id=com.dsmart.blu.android",
        badgeText = "BLU",
        accentColorHex = 0xFF38BDF8
    ),
    QuickLaunchApp(
        id = "tod",
        name = "TOD",
        appLink = "market://launch?id=com.beonetv.tod",
        badgeText = "TOD",
        accentColorHex = 0xFFA855F7
    ),
    QuickLaunchApp(
        id = "spotify",
        name = "Spotify",
        appLink = "spotify://",
        badgeText = "SP",
        accentColorHex = 0xFF1DB954
    ),
    QuickLaunchApp(
        id = "google_play",
        name = "Google Play",
        appLink = "market://home",
        badgeText = "GP",
        accentColorHex = 0xFF34D399
    ),
    QuickLaunchApp(
        id = "settings",
        name = "Settings",
        keyAction = RemoteKeyAction.SETTINGS,
        badgeText = "SET",
        accentColorHex = 0xFF9AA0A6
    )
)

data class RemoteUiState(
    val activeTv: TvDeviceItem? = null,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val statusMessage: String? = null,
    val isTvPoweredOn: Boolean = true,
    val currentAppPackage: String? = null,
    val volume: VolumeUiState = VolumeUiState(),
    val imeFieldText: String = "",
    val imeRequested: Boolean = false,
    val mode: RemoteControlMode = RemoteControlMode.DPAD,
    val savedTvs: List<TvDeviceItem> = emptyList(),
    val discoveredTvs: List<TvDeviceItem> = emptyList(),
    val isDiscovering: Boolean = false,
    val pairingState: PairingUiState = PairingUiState.Idle,
    val settings: RemoteSettingsState = RemoteSettingsState(),
    val sleepTimer: SleepTimerUiState = SleepTimerUiState(),
    val currentAppVersion: String = "1.2.0",
    val updateState: UpdateUiState = UpdateUiState.Idle,
    val updateBannerDismissed: Boolean = false,
    val wifiStatus: WifiStatus = WifiStatus(),
    val showDiscoveryScreen: Boolean = true
)
