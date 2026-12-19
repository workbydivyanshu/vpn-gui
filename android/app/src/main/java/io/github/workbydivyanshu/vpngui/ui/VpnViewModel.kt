package io.github.workbydivyanshu.vpngui.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.wireguard.android.backend.Tunnel
import io.github.workbydivyanshu.vpngui.data.GeoIpClient
import io.github.workbydivyanshu.vpngui.data.InstalledAppsProvider
import io.github.workbydivyanshu.vpngui.data.ProfileStore
import io.github.workbydivyanshu.vpngui.data.WireGuardController
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.DnsPresets
import io.github.workbydivyanshu.vpngui.domain.TunnelReadout
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface VpnUiEvent {
    data class RequestVpnPermission(val intent: Intent) : VpnUiEvent
}

class VpnViewModel(
    private val store: ProfileStore,
    private val wireGuard: WireGuardController,
    private val geoIp: GeoIpClient,
    private val appsProvider: InstalledAppsProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VpnUiState())
    val uiState: StateFlow<VpnUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VpnUiEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<VpnUiEvent> = _events.asSharedFlow()

    private var pendingConnectId: String? = null
    private var statsJob: Job? = null
    private var connectedAtMillis: Long = 0L

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val profiles = store.list()
            val settings = store.getSettings()
            val running = wireGuard.runningTunnelNames()
            val active = profiles.firstOrNull { it.tunnelName in running }
            val systemVpn = wireGuard.systemVpnState()
            val nextPhase = if (active != null) {
                if (connectedAtMillis == 0L) connectedAtMillis = System.currentTimeMillis()
                ConnectionPhase.Connected(active.storageId)
            } else {
                connectedAtMillis = 0L
                ConnectionPhase.Idle
            }
            _uiState.update { state ->
                state.copy(
                    loading = false,
                    profiles = profiles,
                    globalDns = settings.globalDns,
                    blockIpv6 = settings.blockIpv6,
                    excludedPackages = settings.excludedPackages,
                    lastActiveStorageId = settings.lastActiveStorageId,
                    systemVpn = systemVpn,
                    phase = if (state.busy) state.phase else nextPhase,
                    readout = if (active != null) state.readout else null,
                    nowMillis = System.currentTimeMillis(),
                )
            }
            if (active != null) {
                refreshReadout(active, settings.globalDns, settings.blockIpv6, settleRetry = false)
                ensureStatsLoop(active)
            } else {
                stopStatsLoop()
                fetchBaselineIfMissing()
            }
        }
    }

    private suspend fun fetchBaselineIfMissing() {
        if (_uiState.value.baselineEndpoint != null) return
        val base = geoIp.fetch() ?: return
        _uiState.update { state ->
            if (state.activeProfile != null) state else state.copy(baselineEndpoint = base)
        }
    }

    fun importConfigs(entries: List<Pair<String, String>>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            var imported = 0
            var firstError: String? = null
            for ((name, raw) in entries) {
                store.importConfig(name, raw)
                    .onSuccess { imported += 1 }
                    .onFailure { err ->
                        if (firstError == null) firstError = err.message ?: "Import failed"
                    }
            }
            val updated = store.list()
            val note = when {
                imported == 1 -> "Imported 1 profile"
                imported > 1 -> "Imported $imported profiles"
                else -> null
            }
            _uiState.update { it.copy(profiles = updated, statusNote = note, error = firstError) }
        }
    }

    fun requestConnect(profile: VpnProfile) {
        if (_uiState.value.busy) return
        if (_uiState.value.activeProfile?.storageId == profile.storageId) return
        val permissionIntent = wireGuard.prepareIntent()
        if (permissionIntent != null) {
            pendingConnectId = profile.storageId
            _events.tryEmit(VpnUiEvent.RequestVpnPermission(permissionIntent))
            return
        }
        connectInternal(profile.storageId)
    }

    fun onVpnPermissionResult(granted: Boolean) {
        val pending = pendingConnectId ?: return
        pendingConnectId = null
        if (!granted) {
            _uiState.update { it.copy(error = "VPN permission was declined") }
            return
        }
        connectInternal(pending)
    }

    fun reconnectActive() {
        val active = _uiState.value.activeProfile ?: return
        if (_uiState.value.busy) return
        val permissionIntent = wireGuard.prepareIntent()
        if (permissionIntent != null) {
            pendingConnectId = active.storageId
            _events.tryEmit(VpnUiEvent.RequestVpnPermission(permissionIntent))
            return
        }
        connectInternal(active.storageId)
    }

    private fun connectInternal(storageId: String) {
        val profile = _uiState.value.profiles.firstOrNull { it.storageId == storageId } ?: return
        viewModelScope.launch {
            val prevBaseline = _uiState.value.baselineEndpoint
            _uiState.update {
                it.copy(
                    phase = ConnectionPhase.Connecting(storageId),
                    error = null,
                    statusNote = null,
                    needsReconnect = false,
                )
            }
            val rawConfig = store.readConfig(storageId).getOrElse { err ->
                _uiState.update {
                    it.copy(
                        phase = restorePhase(),
                        error = err.message ?: "Could not read encrypted profile",
                    )
                }
                return@launch
            }
            val globalDns = _uiState.value.globalDns
            val excluded = _uiState.value.excludedPackages
            val blockIpv6 = _uiState.value.blockIpv6
            wireGuard.connect(profile, rawConfig, globalDns, excluded, blockIpv6) { newState ->
                handleBackendState(profile.storageId, newState)
            }.onSuccess {
                connectedAtMillis = System.currentTimeMillis()
                store.setLastActiveStorageId(storageId)
                _uiState.update {
                    it.copy(
                        phase = ConnectionPhase.Connected(storageId),
                        lastActiveStorageId = storageId,
                        baselineEndpoint = prevBaseline,
                        systemVpn = wireGuard.systemVpnState(),
                        nowMillis = connectedAtMillis,
                    )
                }
                refreshReadout(profile, globalDns, blockIpv6, settleRetry = true)
                ensureStatsLoop(profile)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        phase = restorePhase(),
                        error = err.message ?: "Failed to bring tunnel up",
                    )
                }
            }
        }
    }

    fun disconnect() {
        val active = _uiState.value.activeProfile ?: return
        if (_uiState.value.busy) return
        viewModelScope.launch {
            stopStatsLoop()
            _uiState.update {
                it.copy(
                    phase = ConnectionPhase.Disconnecting(active.storageId),
                    error = null,
                    statusNote = null,
                )
            }
            wireGuard.disconnect(active.tunnelName) { newState ->
                handleBackendState(active.storageId, newState)
            }.onSuccess {
                connectedAtMillis = 0L
                _uiState.update {
                    it.copy(
                        phase = ConnectionPhase.Idle,
                        readout = null,
                        needsReconnect = false,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        phase = restorePhase(),
                        error = err.message ?: "Failed to disconnect tunnel",
                    )
                }
            }
        }
    }

    fun openEditor(profile: VpnProfile) {
        _uiState.update { it.copy(editingProfile = profile, error = null) }
    }

    fun dismissEditor() {
        _uiState.update { it.copy(editingProfile = null) }
    }

    fun openDnsDialog() {
        _uiState.update { it.copy(showDnsDialog = true, error = null) }
    }

    fun dismissDnsDialog() {
        _uiState.update { it.copy(showDnsDialog = false) }
    }

    fun openAlwaysOnDialog() {
        _uiState.update {
            it.copy(showAlwaysOnDialog = true, systemVpn = wireGuard.systemVpnState(), error = null)
        }
    }

    fun setBlockIpv6(enabled: Boolean) {
        val changed = _uiState.value.blockIpv6 != enabled
        viewModelScope.launch {
            store.setBlockIpv6(enabled)
                .onSuccess { settings ->
                    val connected = _uiState.value.activeProfile != null
                    val label = if (settings.blockIpv6) "IPv6 blocked" else "IPv6 allowed"
                    _uiState.update {
                        it.copy(
                            blockIpv6 = settings.blockIpv6,
                            statusNote = if (connected && changed) "$label — reconnect to apply" else label,
                            needsReconnect = it.needsReconnect || (connected && changed),
                            error = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Could not save IPv6 setting") }
                }
        }
    }

    fun dismissAlwaysOnDialog() {
        _uiState.update { it.copy(showAlwaysOnDialog = false) }
    }

    fun openExcludedDialog() {
        _uiState.update { it.copy(showExcludedDialog = true, error = null) }
        if (_uiState.value.installedApps.isNotEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(loadingApps = true) }
            val apps = appsProvider.listLaunchableApps()
            _uiState.update { it.copy(installedApps = apps, loadingApps = false) }
        }
    }

    fun dismissExcludedDialog() {
        _uiState.update { it.copy(showExcludedDialog = false) }
    }

    fun saveExcludedApps(packages: Set<String>) {
        val changed = _uiState.value.excludedPackages != packages
        viewModelScope.launch {
            store.setExcludedPackages(packages)
                .onSuccess { settings ->
                    val connected = _uiState.value.activeProfile != null
                    val count = settings.excludedPackages.size
                    val note = when {
                        count == 0 && connected && changed -> "All apps use VPN — reconnect to apply"
                        count == 0 -> "All apps use the VPN"
                        connected && changed -> "$count excluded — reconnect to apply"
                        else -> "$count apps excluded from VPN"
                    }
                    _uiState.update {
                        it.copy(
                            excludedPackages = settings.excludedPackages,
                            showExcludedDialog = false,
                            statusNote = note,
                            needsReconnect = it.needsReconnect || (connected && changed),
                            error = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Could not save app exclusions") }
                }
        }
    }

    fun saveGlobalDns(servers: String?) {
        val normalizedNext = servers?.let(DnsPresets::normalizeDnsList)?.takeIf { it.isNotEmpty() }
        val changed = _uiState.value.globalDns != normalizedNext
        viewModelScope.launch {
            store.setGlobalDns(servers)
                .onSuccess { settings ->
                    val connected = _uiState.value.activeProfile != null
                    val label = DnsPresets.displayName(settings.globalDns)
                    _uiState.update {
                        it.copy(
                            globalDns = settings.globalDns,
                            showDnsDialog = false,
                            statusNote = if (connected && changed) "DNS set to $label — reconnect to apply" else "DNS set to $label",
                            needsReconnect = it.needsReconnect || (connected && changed),
                            error = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Could not save DNS setting") }
                }
        }
    }

    fun saveProfile(storageId: String, label: String, mtuText: String, dnsText: String) {
        val trimmedMtu = mtuText.trim()
        val parsedMtu = if (trimmedMtu.isEmpty()) {
            null
        } else {
            val value = trimmedMtu.toIntOrNull()
            if (value == null || value !in 576..9000) {
                _uiState.update { it.copy(error = "MTU must be blank or between 576 and 9000") }
                return
            }
            value
        }
        val prevProfile = _uiState.value.profiles.firstOrNull { it.storageId == storageId }
        val normalizedDns = DnsPresets.normalizeDnsList(dnsText).takeIf { it.isNotEmpty() }
        val networkChanged = prevProfile != null && (
            prevProfile.mtuOverride != parsedMtu || prevProfile.dnsOverride != normalizedDns
            )
        val isActive = _uiState.value.activeProfile?.storageId == storageId
        viewModelScope.launch {
            store.updateProfile(storageId, label, parsedMtu, dnsText)
                .onSuccess { updated ->
                    _uiState.update {
                        it.copy(
                            profiles = updated,
                            editingProfile = null,
                            statusNote = if (isActive && networkChanged) {
                                "Profile updated — reconnect to apply"
                            } else {
                                "Profile updated"
                            },
                            needsReconnect = it.needsReconnect || (isActive && networkChanged),
                            error = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Could not save profile") }
                }
        }
    }

    fun deleteProfile(profile: VpnProfile) {
        viewModelScope.launch {
            val isActive = _uiState.value.activeProfile?.storageId == profile.storageId
            if (isActive) {
                stopStatsLoop()
                wireGuard.disconnect(profile.tunnelName) {}
                connectedAtMillis = 0L
            }
            store.delete(profile.storageId)
                .onSuccess { updated ->
                    _uiState.update {
                        it.copy(
                            profiles = updated,
                            editingProfile = null,
                            phase = if (isActive) ConnectionPhase.Idle else it.phase,
                            readout = if (isActive) null else it.readout,
                            statusNote = "Removed ${profile.label}",
                            error = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Could not delete profile") }
                }
        }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(error = message) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(error = null, statusNote = null) }
    }

    private fun restorePhase(): ConnectionPhase {
        val running = wireGuard.runningTunnelNames()
        val active = _uiState.value.profiles.firstOrNull { it.tunnelName in running }
        return if (active != null) ConnectionPhase.Connected(active.storageId) else ConnectionPhase.Idle
    }

    private fun handleBackendState(storageId: String, newState: Tunnel.State) {
        if (newState == Tunnel.State.DOWN && _uiState.value.activeProfile?.storageId == storageId) {
            stopStatsLoop()
            connectedAtMillis = 0L
            _uiState.update { it.copy(phase = ConnectionPhase.Idle, readout = null) }
        }
    }

    private suspend fun refreshReadout(
        profile: VpnProfile,
        globalDns: String?,
        blockIpv6: Boolean,
        settleRetry: Boolean,
    ) {
        val (rx, tx) = wireGuard.statistics(profile.tunnelName)
        val rawDns = profile.effectiveDns(globalDns)
        val effectiveDns = if (blockIpv6) {
            rawDns.split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.contains(':') }.joinToString(", ")
        } else {
            rawDns
        }
        val dnsLabel = when {
            !profile.dnsOverride.isNullOrBlank() -> DnsPresets.displayName(profile.dnsOverride)
            !globalDns.isNullOrBlank() -> DnsPresets.displayName(globalDns)
            else -> "Config"
        }
        val since = if (connectedAtMillis > 0L) connectedAtMillis else System.currentTimeMillis()
        _uiState.update { state ->
            state.copy(
                readout = TunnelReadout(
                    tunnelIp = profile.address,
                    dns = effectiveDns,
                    dnsLabel = dnsLabel,
                    mtu = profile.effectiveMtu,
                    baselineEndpoint = state.baselineEndpoint,
                    publicEndpoint = state.readout?.publicEndpoint,
                    rxBytes = rx,
                    txBytes = tx,
                    connectedSinceMillis = since,
                    ipv6Blocked = blockIpv6,
                ),
            )
        }
        if (settleRetry) {
            delay(900)
        }
        val endpoint = geoIp.fetch()
        _uiState.update { state ->
            if (state.activeProfile?.storageId != profile.storageId) return@update state
            state.copy(
                readout = state.readout?.copy(publicEndpoint = endpoint) ?: TunnelReadout(
                    tunnelIp = profile.address,
                    dns = effectiveDns,
                    dnsLabel = dnsLabel,
                    mtu = profile.effectiveMtu,
                    baselineEndpoint = state.baselineEndpoint,
                    publicEndpoint = endpoint,
                    rxBytes = rx,
                    txBytes = tx,
                    connectedSinceMillis = since,
                    ipv6Blocked = blockIpv6,
                ),
            )
        }
    }

    private fun ensureStatsLoop(profile: VpnProfile) {
        if (statsJob?.isActive == true) return
        statsJob = viewModelScope.launch {
            while (isActive) {
                delay(1_000)
                val active = _uiState.value.activeProfile ?: break
                if (active.storageId != profile.storageId) break
                val (rx, tx) = wireGuard.statistics(active.tunnelName)
                _uiState.update { state ->
                    state.copy(
                        nowMillis = System.currentTimeMillis(),
                        readout = state.readout?.copy(rxBytes = rx, txBytes = tx),
                    )
                }
            }
        }
    }

    private fun stopStatsLoop() {
        statsJob?.cancel()
        statsJob = null
    }

    override fun onCleared() {
        stopStatsLoop()
        super.onCleared()
    }
}

class VpnViewModelFactory(
    private val store: ProfileStore,
    private val wireGuard: WireGuardController,
    private val geoIp: GeoIpClient,
    private val appsProvider: InstalledAppsProvider,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return VpnViewModel(store, wireGuard, geoIp, appsProvider) as T
    }
}
