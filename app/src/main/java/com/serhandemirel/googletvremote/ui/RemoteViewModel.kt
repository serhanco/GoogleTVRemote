package com.serhandemirel.googletvremote.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.serhandemirel.googletvremote.data.SavedTv
import com.serhandemirel.googletvremote.data.TvRepository
import com.serhandemirel.googletvremote.discovery.TvDiscoveryManager
import com.serhandemirel.googletvremote.discovery.WifiStateMonitor
import com.serhandemirel.googletvremote.protocol.CertificateManager
import com.serhandemirel.googletvremote.protocol.IrBlasterHelper
import com.serhandemirel.googletvremote.protocol.IrTvPreset
import com.serhandemirel.googletvremote.protocol.PairingClient
import com.serhandemirel.googletvremote.protocol.PairingState
import com.serhandemirel.googletvremote.protocol.RemoteClient
import com.serhandemirel.googletvremote.protocol.RemoteDirection
import com.serhandemirel.googletvremote.protocol.RemoteKeyCode
import com.serhandemirel.googletvremote.service.SleepTimerManager
import com.serhandemirel.googletvremote.ui.model.ConnectionStatus
import com.serhandemirel.googletvremote.ui.model.IrPresetUiItem
import com.serhandemirel.googletvremote.ui.model.PairingUiState
import com.serhandemirel.googletvremote.ui.model.QuickLaunchApp
import com.serhandemirel.googletvremote.ui.model.RemoteControlMode
import com.serhandemirel.googletvremote.ui.model.RemoteKeyAction
import com.serhandemirel.googletvremote.ui.model.RemoteSettingsState
import com.serhandemirel.googletvremote.ui.model.RemoteUiState
import com.serhandemirel.googletvremote.ui.model.SleepTimerUiState
import com.serhandemirel.googletvremote.ui.model.TvDeviceItem
import com.serhandemirel.googletvremote.ui.model.UpdateUiState
import com.serhandemirel.googletvremote.ui.model.VolumeUiState
import com.serhandemirel.googletvremote.ui.theme.AppThemePalette
import com.serhandemirel.googletvremote.update.AppUpdateManager
import com.serhandemirel.googletvremote.update.ReleaseInfo
import com.serhandemirel.googletvremote.update.UpdateState
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.serhandemirel.googletvremote.protocol.ConnectionStatus as ProtoConnectionStatus

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TvRepository(application)
    private val certificateManager = CertificateManager(application)
    private val discoveryManager = TvDiscoveryManager(application)
    private val pairingClient = PairingClient(certificateManager)
    private val remoteClient = RemoteClient(certificateManager)
    private val irBlaster = IrBlasterHelper(application)
    private val sleepTimerManager = SleepTimerManager()
    private val appUpdateManager = AppUpdateManager(application)
    private val wifiStateMonitor = WifiStateMonitor(application)

    private val _uiState = MutableStateFlow(
        RemoteUiState(
            settings = RemoteSettingsState(hasIrBlaster = irBlaster.hasIrEmitter),
            currentAppVersion = appUpdateManager.getCurrentVersionName(),
            wifiStatus = wifiStateMonitor.status.value
        )
    )
    val uiState: StateFlow<RemoteUiState> = _uiState.asStateFlow()

    private var pendingPairingTarget: TvDeviceItem? = null
    private var backgroundDisconnectJob: Job? = null
    private var hasInitializedModeFromPrefs = false
    private var autoPairingTriggeredForHost: String? = null
    private var savedIrPresetName: String? = null
    private var latestRelease: ReleaseInfo? = null
    private var downloadedApkFile: File? = null

    init {
        wifiStateMonitor.start()
        observePreferences()
        observeSavedTvs()
        observeDiscovery()
        observePairingState()
        observeRemoteState()
        observeSleepTimer()
        observeUpdateState()
        observeWifiStatus()
        autoConnectLastTv()
        viewModelScope.launch {
            appUpdateManager.checkForUpdate(silent = true)
        }
    }

    private fun observePreferences() {
        viewModelScope.launch {
            repository.userPreferences.collect { prefs ->
                savedIrPresetName = prefs.selectedIrPresetName
                val palette = AppThemePalette.fromId(prefs.themePaletteName)
                _uiState.update { current ->
                    val nextMode = if (!hasInitializedModeFromPrefs) {
                        hasInitializedModeFromPrefs = true
                        if (prefs.preferTouchpad) RemoteControlMode.TOUCHPAD else RemoteControlMode.DPAD
                    } else {
                        current.mode
                    }
                    val baseSettings = RemoteSettingsState(
                        hapticsEnabled = prefs.hapticsEnabled,
                        hardwareVolumeEnabled = prefs.hardwareVolumeEnabled,
                        preferTouchpad = prefs.preferTouchpad,
                        irFallbackEnabled = prefs.irFallbackEnabled,
                        hasIrBlaster = irBlaster.hasIrEmitter,
                        themePalette = palette
                    )
                    current.copy(
                        mode = nextMode,
                        settings = applyIrCompatibility(
                            tvName = current.activeTv?.name,
                            preferredPresetName = prefs.selectedIrPresetName,
                            base = baseSettings
                        )
                    )
                }
            }
        }
    }

    private fun observeWifiStatus() {
        viewModelScope.launch {
            var wasReady: Boolean? = null
            wifiStateMonitor.status.collect { wifi ->
                _uiState.update { it.copy(wifiStatus = wifi) }
                if (wasReady == false && wifi.isReady) {
                    val current = _uiState.value
                    if (current.showDiscoveryScreen) {
                        refreshDiscovery()
                    } else {
                        val active = current.activeTv
                        if (active != null && !isAlreadyConnectedOrConnectingTo(active)) {
                            if (remoteClient.state.value.host == active.host &&
                                remoteClient.state.value.port == active.remotePort
                            ) {
                                remoteClient.reconnectNow()
                            } else {
                                remoteClient.connect(active.host, active.remotePort, active.name)
                            }
                        }
                    }
                }
                wasReady = wifi.isReady
            }
        }
    }

    private fun observeUpdateState() {
        viewModelScope.launch {
            appUpdateManager.state.collect { state ->
                val uiUpdate = when (state) {
                    UpdateState.Idle -> UpdateUiState.Idle
                    UpdateState.Checking -> UpdateUiState.Checking
                    is UpdateState.UpToDate -> UpdateUiState.UpToDate(state.currentVersion)
                    is UpdateState.UpdateAvailable -> {
                        latestRelease = state.release
                        UpdateUiState.Available(
                            versionName = state.release.versionName,
                            releaseNotes = state.release.releaseNotes
                        )
                    }

                    is UpdateState.Downloading -> {
                        latestRelease = state.release
                        UpdateUiState.Downloading(
                            versionName = state.release.versionName,
                            progress = state.progress
                        )
                    }

                    is UpdateState.ReadyToInstall -> {
                        latestRelease = state.release
                        downloadedApkFile = state.apkFile
                        UpdateUiState.ReadyToInstall(versionName = state.release.versionName)
                    }

                    is UpdateState.Error -> UpdateUiState.Error(state.message)
                }
                _uiState.update { it.copy(updateState = uiUpdate) }
            }
        }
    }

    private fun observeSleepTimer() {
        viewModelScope.launch {
            sleepTimerManager.state.collect { timer ->
                _uiState.update { current ->
                    current.copy(
                        sleepTimer = SleepTimerUiState(
                            isActive = timer.isActive,
                            remainingSeconds = timer.remainingSeconds,
                            totalMinutes = timer.totalMinutes
                        )
                    )
                }
            }
        }
    }

    private fun observeSavedTvs() {
        viewModelScope.launch {
            repository.savedTvs.collect { saved ->
                val items = saved.map { tv ->
                    TvDeviceItem(
                        id = tv.id,
                        name = tv.name,
                        host = tv.host,
                        remotePort = tv.remotePort,
                        pairingPort = tv.pairingPort,
                        isSaved = true,
                        lastConnectedMs = tv.lastConnectedAt
                    )
                }
                _uiState.update { it.copy(savedTvs = items) }
            }
        }
    }

    private fun observeDiscovery() {
        viewModelScope.launch {
            discoveryManager.discoveredTvs.collect { discovered ->
                val items = discovered.map { tv ->
                    TvDeviceItem(
                        id = "${tv.host}:${tv.port}",
                        name = tv.name,
                        host = tv.host,
                        remotePort = tv.port,
                        pairingPort = tv.pairingPort,
                        isDiscovered = true
                    )
                }
                _uiState.update { it.copy(discoveredTvs = items) }
            }
        }
        viewModelScope.launch {
            discoveryManager.isDiscovering.collect { scanning ->
                _uiState.update { it.copy(isDiscovering = scanning) }
            }
        }
    }

    private fun observePairingState() {
        viewModelScope.launch {
            pairingClient.state.collect { state ->
                val targetName = pendingPairingTarget?.name ?: "Google TV"
                when (state) {
                    is PairingState.Idle -> {
                        _uiState.update { it.copy(pairingState = PairingUiState.Idle) }
                    }

                    is PairingState.Connecting -> {
                        _uiState.update {
                            it.copy(pairingState = PairingUiState.Connecting(tvName = targetName))
                        }
                    }

                    is PairingState.WaitingForPin -> {
                        _uiState.update {
                            it.copy(
                                pairingState = PairingUiState.WaitingForPin(
                                    tvName = state.tvName.ifBlank { targetName }
                                )
                            )
                        }
                    }

                    is PairingState.Verifying -> {
                        _uiState.update {
                            it.copy(pairingState = PairingUiState.Verifying(tvName = targetName))
                        }
                    }

                    is PairingState.Paired -> {
                        val target = pendingPairingTarget
                        val resolvedName = target?.name?.ifBlank { state.tvName } ?: state.tvName
                        val remotePort = target?.remotePort ?: 6466
                        val pairingPort = target?.pairingPort ?: 6467
                        val tvId = target?.id ?: "${state.host}:$remotePort"

                        val savedTv = SavedTv(
                            id = tvId,
                            name = resolvedName,
                            host = state.host,
                            remotePort = remotePort,
                            pairingPort = pairingPort,
                            lastConnectedAt = System.currentTimeMillis()
                        )
                        repository.saveTv(savedTv, setAsLastConnected = true)
                        pairingClient.cancel()
                        discoveryManager.stopDiscovery()
                        pendingPairingTarget = null
                        autoPairingTriggeredForHost = null

                        val deviceItem = TvDeviceItem(
                            id = savedTv.id,
                            name = savedTv.name,
                            host = savedTv.host,
                            remotePort = savedTv.remotePort,
                            pairingPort = savedTv.pairingPort,
                            isSaved = true,
                            lastConnectedMs = savedTv.lastConnectedAt
                        )
                        _uiState.update {
                            it.copy(
                                activeTv = deviceItem,
                                settings = applyIrCompatibility(
                                    tvName = deviceItem.name,
                                    preferredPresetName = savedIrPresetName,
                                    base = it.settings
                                ),
                                pairingState = PairingUiState.Idle,
                                showDiscoveryScreen = false
                            )
                        }
                        remoteClient.connect(
                            host = savedTv.host,
                            port = savedTv.remotePort,
                            tvName = savedTv.name
                        )
                    }

                    is PairingState.Error -> {
                        if (state.canRetryPin) {
                            _uiState.update {
                                it.copy(
                                    pairingState = PairingUiState.WaitingForPin(
                                        tvName = targetName,
                                        errorMessage = state.message
                                    )
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    pairingState = PairingUiState.Error(
                                        tvName = targetName,
                                        message = state.message
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun observeRemoteState() {
        viewModelScope.launch {
            remoteClient.state.collect { remote ->
                val mappedStatus = mapConnectionStatus(remote.status)

                _uiState.update { current ->
                    current.copy(
                        connectionStatus = mappedStatus,
                        statusMessage = remote.errorMessage,
                        isTvPoweredOn = remote.isPoweredOn,
                        currentAppPackage = remote.currentAppLabel?.takeIf { it.isNotBlank() }
                            ?: remote.currentApp,
                        volume = VolumeUiState(
                            level = remote.volumeLevel,
                            max = remote.volumeMax,
                            muted = remote.isMuted,
                            available = remote.volumeMax > 0
                        ),
                        imeFieldText = remote.imeText,
                        imeRequested = remote.imeVisible
                    )
                }

                // If TV rejected our cert (e.g. after TV reset), automatically launch pairing once
                if (remote.status == ProtoConnectionStatus.NEEDS_PAIRING) {
                    val active = _uiState.value.activeTv
                    if (active != null && autoPairingTriggeredForHost != active.host) {
                        autoPairingTriggeredForHost = active.host
                        startPairing(active)
                    }
                } else if (remote.status == ProtoConnectionStatus.CONNECTED) {
                    autoPairingTriggeredForHost = null
                }
            }
        }
    }

    private fun autoConnectLastTv() {
        viewModelScope.launch {
            val lastTv = repository.lastConnectedTv.first()
            if (lastTv != null) {
                val item = TvDeviceItem(
                    id = lastTv.id,
                    name = lastTv.name,
                    host = lastTv.host,
                    remotePort = lastTv.remotePort,
                    pairingPort = lastTv.pairingPort,
                    isSaved = true,
                    lastConnectedMs = lastTv.lastConnectedAt
                )
                _uiState.update {
                    it.copy(
                        activeTv = item,
                        settings = applyIrCompatibility(
                            tvName = item.name,
                            preferredPresetName = savedIrPresetName,
                            base = it.settings
                        ),
                        showDiscoveryScreen = false
                    )
                }
                remoteClient.connect(lastTv.host, lastTv.remotePort, lastTv.name)
            } else {
                _uiState.update { it.copy(showDiscoveryScreen = true) }
                discoveryManager.startDiscovery()
            }
        }
    }

    // --- Lifecycle Hooks ---

    fun onAppForeground() {
        backgroundDisconnectJob?.cancel()
        backgroundDisconnectJob = null
        wifiStateMonitor.refresh()

        val state = _uiState.value
        if (state.showDiscoveryScreen) {
            discoveryManager.startDiscovery()
        } else {
            val active = state.activeTv
            if (active != null &&
                state.wifiStatus.isReady &&
                !isAlreadyConnectedOrConnectingTo(active)
            ) {
                remoteClient.connect(active.host, active.remotePort, active.name)
            }
        }
    }

    fun onAppBackground() {
        discoveryManager.stopDiscovery()
        backgroundDisconnectJob?.cancel()
        backgroundDisconnectJob = viewModelScope.launch {
            delay(15_000L)
            remoteClient.disconnect()
        }
    }

    // --- Hardware Volume Interception ---

    fun shouldInterceptHardwareVolume(): Boolean {
        val state = _uiState.value
        return state.settings.hardwareVolumeEnabled &&
            !state.showDiscoveryScreen &&
            state.connectionStatus == ConnectionStatus.CONNECTED
    }

    // --- Discovery & Device Selection ---

    fun openDevicePicker() {
        _uiState.update { it.copy(showDiscoveryScreen = true) }
        discoveryManager.startDiscovery()
    }

    fun closeDevicePicker() {
        if (_uiState.value.activeTv != null) {
            discoveryManager.stopDiscovery()
            _uiState.update { it.copy(showDiscoveryScreen = false) }
        }
    }

    fun refreshDiscovery() {
        discoveryManager.stopDiscovery()
        discoveryManager.startDiscovery()
    }

    fun selectSavedTv(tv: TvDeviceItem) {
        discoveryManager.stopDiscovery()
        autoPairingTriggeredForHost = null
        _uiState.update {
            it.copy(
                activeTv = tv,
                settings = applyIrCompatibility(
                    tvName = tv.name,
                    preferredPresetName = savedIrPresetName,
                    base = it.settings
                ),
                showDiscoveryScreen = false
            )
        }
        viewModelScope.launch {
            repository.markLastConnected(tv.id)
        }
        if (!isAlreadyConnectedOrConnectingTo(tv)) {
            remoteClient.connect(tv.host, tv.remotePort, tv.name)
        }
    }

    fun selectDiscoveredTv(tv: TvDeviceItem) {
        startPairing(tv)
    }

    fun connectManualIp(name: String, host: String, remotePort: Int, pairingPort: Int) {
        val existing = _uiState.value.savedTvs.firstOrNull { it.host == host }
        if (existing != null) {
            selectSavedTv(existing)
        } else {
            val manualDevice = TvDeviceItem(
                id = "$host:$remotePort",
                name = name,
                host = host,
                remotePort = remotePort,
                pairingPort = pairingPort
            )
            startPairing(manualDevice)
        }
    }

    fun forgetSavedTv(tv: TvDeviceItem) {
        viewModelScope.launch {
            repository.removeTv(tv.id)
            if (_uiState.value.activeTv?.id == tv.id) {
                remoteClient.disconnect()
                _uiState.update {
                    it.copy(
                        activeTv = null,
                        settings = applyIrCompatibility(
                            tvName = null,
                            preferredPresetName = savedIrPresetName,
                            base = it.settings
                        )
                    )
                }
            }
        }
    }

    // --- Pairing ---

    private fun startPairing(tv: TvDeviceItem) {
        pendingPairingTarget = tv
        remoteClient.disconnect()
        pairingClient.startPairing(
            host = tv.host,
            port = tv.pairingPort,
            tvName = tv.name
        )
    }

    fun submitPairingPin(pinHex: String) {
        pairingClient.submitPin(pinHex)
    }

    fun retryPairing() {
        val target = pendingPairingTarget ?: _uiState.value.activeTv ?: return
        startPairing(target)
    }

    fun cancelPairing() {
        pairingClient.cancel()
        pendingPairingTarget = null
        _uiState.update { it.copy(pairingState = PairingUiState.Idle) }
    }

    // --- Remote Control Actions ---

    fun setMode(mode: RemoteControlMode) {
        _uiState.update { it.copy(mode = mode) }
    }

    fun reconnectNow() {
        val active = _uiState.value.activeTv
        if (active != null) {
            if (!isAlreadyConnectedOrConnectingTo(active)) {
                remoteClient.connect(active.host, active.remotePort, active.name)
            }
        } else {
            openDevicePicker()
        }
    }

    private fun isAlreadyConnectedOrConnectingTo(tv: TvDeviceItem): Boolean {
        val proto = remoteClient.state.value
        val sameEndpoint = proto.host == tv.host && proto.port == tv.remotePort
        return sameEndpoint && (
            proto.status == ProtoConnectionStatus.CONNECTED ||
                proto.status == ProtoConnectionStatus.CONNECTING
            )
    }

    fun sendKeyShort(action: RemoteKeyAction) {
        remoteClient.sendKey(action.toProtocolKeyCode(), RemoteDirection.SHORT)
    }

    fun sendKeyLongStart(action: RemoteKeyAction) {
        remoteClient.sendLongPressStart(action.toProtocolKeyCode())
    }

    fun sendKeyLongEnd(action: RemoteKeyAction) {
        remoteClient.sendLongPressEnd(action.toProtocolKeyCode())
    }

    fun onPowerTap() {
        val state = _uiState.value
        if (state.connectionStatus == ConnectionStatus.CONNECTED) {
            remoteClient.sendKey(RemoteKeyCode.KEYCODE_POWER, RemoteDirection.SHORT)
        } else if (state.settings.irFallbackEnabled && state.settings.isIrCompatibleTv) {
            triggerIrPower()
        } else {
            reconnectNow()
        }
    }

    fun onPowerLongStart() {
        val state = _uiState.value
        if (state.connectionStatus == ConnectionStatus.CONNECTED) {
            remoteClient.sendLongPressStart(RemoteKeyCode.KEYCODE_POWER)
        } else if (state.settings.isIrCompatibleTv) {
            triggerIrPower()
        }
    }

    fun onPowerLongEnd() {
        if (_uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
            remoteClient.sendLongPressEnd(RemoteKeyCode.KEYCODE_POWER)
        }
    }

    fun triggerIrPower() {
        if (!irBlaster.hasIrEmitter) return
        val preset = resolvedIrPreset() ?: return
        irBlaster.transmitPower(preset)
    }

    fun sendText(text: String) {
        if (text.isEmpty()) {
            remoteClient.clearText()
        } else {
            remoteClient.sendText(text)
        }
    }

    fun sendVoiceSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            if (_uiState.value.imeRequested) {
                remoteClient.sendText(trimmed)
                delay(150L)
                remoteClient.sendKey(RemoteKeyCode.KEYCODE_ENTER, RemoteDirection.SHORT)
            } else {
                remoteClient.sendKey(RemoteKeyCode.KEYCODE_SEARCH, RemoteDirection.SHORT)
                delay(450L)
                remoteClient.sendText(trimmed)
                delay(200L)
                remoteClient.sendKey(RemoteKeyCode.KEYCODE_ENTER, RemoteDirection.SHORT)
            }
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerManager.start(minutes) {
            val state = _uiState.value
            if (state.connectionStatus == ConnectionStatus.CONNECTED) {
                remoteClient.sendKey(RemoteKeyCode.KEYCODE_SLEEP, RemoteDirection.SHORT)
            } else if (state.settings.irFallbackEnabled && state.settings.isIrCompatibleTv) {
                triggerIrPower()
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerManager.cancel()
    }

    fun launchApp(app: QuickLaunchApp) {
        when {
            app.keyAction != null -> sendKeyShort(app.keyAction)
            !app.appLink.isNullOrBlank() -> remoteClient.launchApp(app.appLink)
        }
    }

    // --- Settings ---

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setHapticsEnabled(enabled) }
    }

    fun setHardwareVolumeEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setHardwareVolumeEnabled(enabled) }
    }

    fun setPreferTouchpad(prefer: Boolean) {
        _uiState.update {
            it.copy(mode = if (prefer) RemoteControlMode.TOUCHPAD else RemoteControlMode.DPAD)
        }
        viewModelScope.launch { repository.setPreferTouchpad(prefer) }
    }

    fun setIrFallbackEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setIrFallbackEnabled(enabled) }
    }

    fun setSelectedIrPreset(presetName: String) {
        savedIrPresetName = presetName
        _uiState.update { current ->
            current.copy(
                settings = current.settings.copy(selectedIrPresetName = presetName)
            )
        }
        viewModelScope.launch { repository.setSelectedIrPreset(presetName) }
    }

    fun setThemePalette(palette: AppThemePalette) {
        _uiState.update { current ->
            current.copy(
                settings = current.settings.copy(themePalette = palette)
            )
        }
        viewModelScope.launch { repository.setThemePalette(palette.id) }
    }

    // --- In-App Updates ---

    fun checkForUpdate() {
        _uiState.update { it.copy(updateBannerDismissed = false) }
        viewModelScope.launch {
            appUpdateManager.checkForUpdate(silent = false)
        }
    }

    fun downloadUpdate() {
        val release = latestRelease ?: return
        _uiState.update { it.copy(updateBannerDismissed = false) }
        viewModelScope.launch {
            appUpdateManager.downloadUpdate(release)
        }
    }

    fun dismissUpdateBanner() {
        _uiState.update { it.copy(updateBannerDismissed = true) }
    }

    /**
     * Returns `(hasInstallPermission, intentToLaunch)`.
     * If `hasInstallPermission` is false, `intentToLaunch` opens Unknown Sources settings.
     * If true, `intentToLaunch` opens the APK installer (or null if no APK is downloaded).
     */
    fun prepareInstallIntent(): Pair<Boolean, Intent?> {
        if (!appUpdateManager.canInstallPackages()) {
            return false to appUpdateManager.createUnknownSourcesSettingsIntent()
        }
        val apkFile = downloadedApkFile ?: return true to null
        return true to appUpdateManager.createInstallIntent(apkFile)
    }

    override fun onCleared() {
        super.onCleared()
        backgroundDisconnectJob?.cancel()
        wifiStateMonitor.stop()
        sleepTimerManager.close()
        discoveryManager.stopDiscovery()
        pairingClient.close()
        remoteClient.close()
    }

    private fun applyIrCompatibility(
        tvName: String?,
        preferredPresetName: String?,
        base: RemoteSettingsState
    ): RemoteSettingsState {
        val matching = IrBlasterHelper.matchingPresetsForTv(tvName)
        val compatible = matching.isNotEmpty()
        val resolvedSelected = matching.firstOrNull { it.name == preferredPresetName }?.name
            ?: IrBlasterHelper.defaultPresetForTv(tvName)?.name
        return base.copy(
            hasIrBlaster = irBlaster.hasIrEmitter,
            isIrCompatibleTv = compatible,
            matchingIrPresets = matching.map { IrPresetUiItem(it.name, it.displayName) },
            selectedIrPresetName = resolvedSelected
        )
    }

    private fun resolvedIrPreset(): IrTvPreset? {
        val selectedName = _uiState.value.settings.selectedIrPresetName
        return IrBlasterHelper.presetByName(selectedName)
            ?: IrBlasterHelper.defaultPresetForTv(_uiState.value.activeTv?.name)
    }

    private fun mapConnectionStatus(status: ProtoConnectionStatus): ConnectionStatus {
        return when (status) {
            ProtoConnectionStatus.DISCONNECTED -> ConnectionStatus.DISCONNECTED
            ProtoConnectionStatus.CONNECTING -> ConnectionStatus.CONNECTING
            ProtoConnectionStatus.CONNECTED -> ConnectionStatus.CONNECTED
            ProtoConnectionStatus.RECONNECTING -> ConnectionStatus.RECONNECTING
            ProtoConnectionStatus.NEEDS_PAIRING -> ConnectionStatus.NEEDS_PAIRING
            ProtoConnectionStatus.ERROR -> ConnectionStatus.ERROR
        }
    }

    private fun RemoteKeyAction.toProtocolKeyCode(): RemoteKeyCode {
        return when (this) {
            RemoteKeyAction.HOME -> RemoteKeyCode.KEYCODE_HOME
            RemoteKeyAction.BACK -> RemoteKeyCode.KEYCODE_BACK
            RemoteKeyAction.DIGIT_0 -> RemoteKeyCode.KEYCODE_0
            RemoteKeyAction.DIGIT_1 -> RemoteKeyCode.KEYCODE_1
            RemoteKeyAction.DIGIT_2 -> RemoteKeyCode.KEYCODE_2
            RemoteKeyAction.DIGIT_3 -> RemoteKeyCode.KEYCODE_3
            RemoteKeyAction.DIGIT_4 -> RemoteKeyCode.KEYCODE_4
            RemoteKeyAction.DIGIT_5 -> RemoteKeyCode.KEYCODE_5
            RemoteKeyAction.DIGIT_6 -> RemoteKeyCode.KEYCODE_6
            RemoteKeyAction.DIGIT_7 -> RemoteKeyCode.KEYCODE_7
            RemoteKeyAction.DIGIT_8 -> RemoteKeyCode.KEYCODE_8
            RemoteKeyAction.DIGIT_9 -> RemoteKeyCode.KEYCODE_9
            RemoteKeyAction.DPAD_UP -> RemoteKeyCode.KEYCODE_DPAD_UP
            RemoteKeyAction.DPAD_DOWN -> RemoteKeyCode.KEYCODE_DPAD_DOWN
            RemoteKeyAction.DPAD_LEFT -> RemoteKeyCode.KEYCODE_DPAD_LEFT
            RemoteKeyAction.DPAD_RIGHT -> RemoteKeyCode.KEYCODE_DPAD_RIGHT
            RemoteKeyAction.DPAD_CENTER -> RemoteKeyCode.KEYCODE_DPAD_CENTER
            RemoteKeyAction.VOLUME_UP -> RemoteKeyCode.KEYCODE_VOLUME_UP
            RemoteKeyAction.VOLUME_DOWN -> RemoteKeyCode.KEYCODE_VOLUME_DOWN
            RemoteKeyAction.POWER -> RemoteKeyCode.KEYCODE_POWER
            RemoteKeyAction.ENTER -> RemoteKeyCode.KEYCODE_ENTER
            RemoteKeyAction.DEL -> RemoteKeyCode.KEYCODE_DEL
            RemoteKeyAction.MENU -> RemoteKeyCode.KEYCODE_MENU
            RemoteKeyAction.SEARCH -> RemoteKeyCode.KEYCODE_SEARCH
            RemoteKeyAction.MEDIA_PLAY_PAUSE -> RemoteKeyCode.KEYCODE_MEDIA_PLAY_PAUSE
            RemoteKeyAction.MEDIA_REWIND -> RemoteKeyCode.KEYCODE_MEDIA_REWIND
            RemoteKeyAction.MEDIA_FAST_FORWARD -> RemoteKeyCode.KEYCODE_MEDIA_FAST_FORWARD
            RemoteKeyAction.VOLUME_MUTE -> RemoteKeyCode.KEYCODE_VOLUME_MUTE
            RemoteKeyAction.INFO -> RemoteKeyCode.KEYCODE_INFO
            RemoteKeyAction.CHANNEL_UP -> RemoteKeyCode.KEYCODE_CHANNEL_UP
            RemoteKeyAction.CHANNEL_DOWN -> RemoteKeyCode.KEYCODE_CHANNEL_DOWN
            RemoteKeyAction.GUIDE -> RemoteKeyCode.KEYCODE_GUIDE
            RemoteKeyAction.CAPTIONS -> RemoteKeyCode.KEYCODE_CAPTIONS
            RemoteKeyAction.SETTINGS -> RemoteKeyCode.KEYCODE_SETTINGS
            RemoteKeyAction.TV_INPUT -> RemoteKeyCode.KEYCODE_TV_INPUT
            RemoteKeyAction.ASSIST -> RemoteKeyCode.KEYCODE_ASSIST
            RemoteKeyAction.BRIGHTNESS_DOWN -> RemoteKeyCode.KEYCODE_BRIGHTNESS_DOWN
            RemoteKeyAction.BRIGHTNESS_UP -> RemoteKeyCode.KEYCODE_BRIGHTNESS_UP
            RemoteKeyAction.TV_ZOOM_MODE -> RemoteKeyCode.KEYCODE_TV_ZOOM_MODE
            RemoteKeyAction.TV_MEDIA_CONTEXT_MENU -> RemoteKeyCode.KEYCODE_TV_MEDIA_CONTEXT_MENU
        }
    }
}
