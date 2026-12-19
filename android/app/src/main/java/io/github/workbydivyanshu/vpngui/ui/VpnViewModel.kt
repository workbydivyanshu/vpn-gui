package io.github.workbydivyanshu.vpngui.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.wireguard.android.backend.Tunnel
import io.github.workbydivyanshu.vpngui.data.AppListGateway
import io.github.workbydivyanshu.vpngui.data.EndpointLookup
import io.github.workbydivyanshu.vpngui.data.LatencyGateway
import io.github.workbydivyanshu.vpngui.data.LeakProbeGateway
import io.github.workbydivyanshu.vpngui.data.ProfileRepository
import io.github.workbydivyanshu.vpngui.data.TunnelGateway
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.DnsPresets
import io.github.workbydivyanshu.vpngui.domain.ProfileNaming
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
    private val store: ProfileRepository,
    private val wireGuard: TunnelGateway,
    private val geoIp: EndpointLookup,
    private val appsProvider: AppListGateway,
    private val leakProbe: LeakProbeGateway,
    private val latency: LatencyGateway,
    private val settleDelayMs: Long = 900L,
    private val pollIntervalMs: Long = 1_000L,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VpnUiState())
    val uiState: StateFlow<VpnUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VpnUiEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<VpnUiEvent> = _events.asSharedFlow()

    private val actions = VpnSettingsActions(store, wireGuard, leakProbe, _uiState) {
        stopStatsLoop()
        connectedAtMillis = 0L
    }

    private var pendingConnectId: String? = null
    private var statsJob: Job? = null
    private var connectedAtMillis: Long = 0L
    private var fallbackAttemptedForId: String? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val profiles = store.list()
            val settings = store.getSettings()
            val running = wireGuard.runningTunnelNames()
            val active = profiles.firstOrNull { it.tunnelName in running }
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
                    autoFallback = settings.autoFallback,
                    excludedPackages = settings.excludedPackages,
                    lastActiveStorageId = settings.lastActiveStorageId,
                    systemVpn = wireGuard.systemVpnState(),
                    systemDns = leakProbe.readSystemDnsStatus(),
                    phase = if (state.busy) state.phase else nextPhase,
                    readout = if (active != null) state.readout else null,
                    nowMillis = System.currentTimeMillis(),
                )
            }
            if (active != null) {
                val raw = store.readConfig(active.storageId).getOrNull()
                refreshReadout(active, settings.globalDns, settings.blockIpv6, raw, settleRetry = false)
                ensureStatsLoop(active)
            } else {
                stopStatsLoop()
                fetchBaselineIfMissing()
            }
        }
    }

    fun probeLatencies() {
        val profiles = _uiState.value.profiles
        if (profiles.isEmpty() || _uiState.value.pinging) return
        viewModelScope.launch {
            _uiState.update { it.copy(pinging = true) }
            val results = latency.probeAll(profiles)
            _uiState.update { it.copy(latenciesMs = results, pinging = false) }
        }
    }

    fun requestConnect(profile: VpnProfile) {
        if (_uiState.value.busy || _uiState.value.activeProfile?.storageId == profile.storageId) return
        startConnectWithPermissionCheck(profile.storageId, allowFallback = _uiState.value.autoFallback)
    }

    fun reconnectActive() {
        val active = _uiState.value.activeProfile ?: return
        if (_uiState.value.busy) return
        startConnectWithPermissionCheck(active.storageId, allowFallback = _uiState.value.autoFallback)
    }

    private fun startConnectWithPermissionCheck(storageId: String, allowFallback: Boolean) {
        val permissionIntent = wireGuard.prepareIntent()
        if (permissionIntent != null) {
            pendingConnectId = storageId
            _events.tryEmit(VpnUiEvent.RequestVpnPermission(permissionIntent))
            return
        }
        connectInternal(storageId, allowFallback)
    }

    fun onVpnPermissionResult(granted: Boolean) {
        val pending = pendingConnectId ?: return
        pendingConnectId = null
        if (!granted) {
            _uiState.update { it.copy(error = "VPN permission was declined") }
            return
        }
        connectInternal(pending, _uiState.value.autoFallback)
    }

    private fun connectInternal(storageId: String, allowFallback: Boolean, fallbackNote: String? = null) {
        val profile = _uiState.value.profiles.firstOrNull { it.storageId == storageId } ?: return
        viewModelScope.launch {
            val prevBaseline = _uiState.value.baselineEndpoint
            _uiState.update {
                it.copy(phase = ConnectionPhase.Connecting(storageId), error = null, statusNote = null, needsReconnect = false)
            }
            val rawConfig = store.readConfig(storageId).getOrElse { err ->
                _uiState.update { it.copy(phase = restorePhase(), error = err.message ?: "Could not read encrypted profile") }
                return@launch
            }
            val state = _uiState.value
            wireGuard.connect(profile, rawConfig, state.globalDns, state.excludedPackages, state.blockIpv6) { next ->
                handleBackendState(profile.storageId, next)
            }.onSuccess {
                connectedAtMillis = System.currentTimeMillis()
                fallbackAttemptedForId = null
                store.setLastActiveStorageId(storageId)
                _uiState.update {
                    it.copy(
                        phase = ConnectionPhase.Connected(storageId),
                        lastActiveStorageId = storageId,
                        baselineEndpoint = prevBaseline,
                        systemVpn = wireGuard.systemVpnState(),
                        systemDns = leakProbe.readSystemDnsStatus(),
                        statusNote = fallbackNote,
                        nowMillis = connectedAtMillis,
                    )
                }
                refreshReadout(profile, state.globalDns, state.blockIpv6, rawConfig, settleRetry = true)
                ensureStatsLoop(profile)
            }.onFailure { err ->
                if (allowFallback) {
                    val next = ProfileNaming.nextFallbackProfile(_uiState.value.profiles, storageId)
                    if (next != null) {
                        connectInternal(next.storageId, allowFallback = false, fallbackNote = "Fell back to ${next.label}")
                        return@launch
                    }
                }
                _uiState.update { it.copy(phase = restorePhase(), error = err.message ?: "Failed to bring tunnel up") }
            }
        }
    }

    fun disconnect() {
        val active = _uiState.value.activeProfile ?: return
        if (_uiState.value.busy) return
        viewModelScope.launch {
            stopStatsLoop()
            _uiState.update { it.copy(phase = ConnectionPhase.Disconnecting(active.storageId), error = null, statusNote = null) }
            wireGuard.disconnect(active.tunnelName) { next ->
                handleBackendState(active.storageId, next)
            }.onSuccess {
                connectedAtMillis = 0L
                fallbackAttemptedForId = null
                _uiState.update { it.copy(phase = ConnectionPhase.Idle, readout = null, needsReconnect = false) }
            }.onFailure { err ->
                _uiState.update { it.copy(phase = restorePhase(), error = err.message ?: "Failed to disconnect tunnel") }
            }
        }
    }

    fun importConfigs(entries: List<Pair<String, String>>) { if (entries.isNotEmpty()) viewModelScope.launch { actions.importConfigs(entries) } }
    fun openEditor(profile: VpnProfile) = _uiState.update { it.copy(editingProfile = profile, error = null) }
    fun dismissEditor() = _uiState.update { it.copy(editingProfile = null) }
    fun openDnsDialog() = _uiState.update { it.copy(showDnsDialog = true, error = null) }
    fun dismissDnsDialog() = _uiState.update { it.copy(showDnsDialog = false) }
    fun openAlwaysOnDialog() = _uiState.update {
        it.copy(showAlwaysOnDialog = true, systemVpn = wireGuard.systemVpnState(), systemDns = leakProbe.readSystemDnsStatus(), error = null)
    }
    fun dismissAlwaysOnDialog() = _uiState.update { it.copy(showAlwaysOnDialog = false) }
    fun openExcludedDialog() {
        _uiState.update { it.copy(showExcludedDialog = true, error = null) }
        if (_uiState.value.installedApps.isNotEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(loadingApps = true) }
            _uiState.update { it.copy(installedApps = appsProvider.listLaunchableApps(), loadingApps = false) }
        }
    }
    fun dismissExcludedDialog() = _uiState.update { it.copy(showExcludedDialog = false) }
    fun openCountrySheet(code: String) = _uiState.update { it.copy(selectedCountryCode = code) }
    fun dismissCountrySheet() = _uiState.update { it.copy(selectedCountryCode = null) }
    fun setBlockIpv6(enabled: Boolean) { viewModelScope.launch { actions.setBlockIpv6(enabled) } }
    fun setAutoFallback(enabled: Boolean) { viewModelScope.launch { actions.setAutoFallback(enabled) } }
    fun saveExcludedApps(packages: Set<String>) { viewModelScope.launch { actions.saveExcludedApps(packages) } }
    fun saveGlobalDns(servers: String?) { viewModelScope.launch { actions.saveGlobalDns(servers) } }
    fun saveProfile(storageId: String, label: String, mtuText: String, dnsText: String) {
        viewModelScope.launch { actions.saveProfile(storageId, label, mtuText, dnsText) }
    }
    fun deleteProfile(profile: VpnProfile) { viewModelScope.launch { actions.deleteProfile(profile) } }
    fun runLeakCheck() { viewModelScope.launch { actions.runLeakCheck() } }
    fun reportError(message: String) = _uiState.update { it.copy(error = message) }
    fun clearBanner() = _uiState.update { it.copy(error = null, statusNote = null) }

    private suspend fun fetchBaselineIfMissing() {
        if (_uiState.value.baselineEndpoint != null) return
        val base = geoIp.fetch() ?: return
        _uiState.update { if (it.activeProfile != null) it else it.copy(baselineEndpoint = base) }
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
        rawConfig: String?,
        settleRetry: Boolean,
    ) {
        val stats = wireGuard.statistics(profile.tunnelName)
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
        val fullRoutes = rawConfig?.let { ProfileNaming.hasFullTunnelRoutes(ProfileNaming.applyBlockIpv6(it, blockIpv6)) } ?: true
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
                    rxBytes = stats.rxBytes,
                    txBytes = stats.txBytes,
                    connectedSinceMillis = since,
                    latestHandshakeMillis = stats.latestHandshakeMillis,
                    ipv6Blocked = blockIpv6,
                    fullTunnelRoutes = fullRoutes,
                ),
            )
        }
        if (settleRetry && settleDelayMs > 0L) delay(settleDelayMs)
        val endpoint = geoIp.fetch()
        _uiState.update { state ->
            if (state.activeProfile?.storageId != profile.storageId) return@update state
            state.copy(readout = state.readout?.copy(publicEndpoint = endpoint))
        }
    }

    private fun ensureStatsLoop(profile: VpnProfile) {
        if (pollIntervalMs <= 0L || statsJob?.isActive == true) return
        statsJob = viewModelScope.launch {
            while (isActive) {
                delay(pollIntervalMs)
                val state = _uiState.value
                val active = state.activeProfile ?: break
                if (active.storageId != profile.storageId) break
                val stats = wireGuard.statistics(active.tunnelName)
                val now = System.currentTimeMillis()
                _uiState.update { cur ->
                    cur.copy(
                        nowMillis = now,
                        readout = cur.readout?.copy(
                            rxBytes = stats.rxBytes,
                            txBytes = stats.txBytes,
                            latestHandshakeMillis = stats.latestHandshakeMillis,
                        ),
                    )
                }
                if (state.autoFallback &&
                    fallbackAttemptedForId != active.storageId &&
                    (now - connectedAtMillis) > 25_000L &&
                    ProfileNaming.isHandshakeStale(stats.latestHandshakeMillis, now)
                ) {
                    val next = ProfileNaming.nextFallbackProfile(state.profiles, active.storageId) ?: continue
                    fallbackAttemptedForId = active.storageId
                    connectInternal(next.storageId, allowFallback = false, fallbackNote = "Switched to ${next.label} after stale handshake")
                    break
                }
            }
        }
    }

    private fun stopStatsLoop() { statsJob?.cancel(); statsJob = null }
    override fun onCleared() { stopStatsLoop(); super.onCleared() }
}

class VpnViewModelFactory(
    private val store: ProfileRepository,
    private val wireGuard: TunnelGateway,
    private val geoIp: EndpointLookup,
    private val appsProvider: AppListGateway,
    private val leakProbe: LeakProbeGateway,
    private val latency: LatencyGateway,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return VpnViewModel(store, wireGuard, geoIp, appsProvider, leakProbe, latency) as T
    }
}
