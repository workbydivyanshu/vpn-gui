package io.github.workbydivyanshu.vpngui.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.wireguard.android.backend.Tunnel
import io.github.workbydivyanshu.vpngui.data.GeoIpClient
import io.github.workbydivyanshu.vpngui.data.ProfileStore
import io.github.workbydivyanshu.vpngui.data.WireGuardController
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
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
) : ViewModel() {

    private val _uiState = MutableStateFlow(VpnUiState())
    val uiState: StateFlow<VpnUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VpnUiEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<VpnUiEvent> = _events.asSharedFlow()

    private var pendingConnectId: String? = null
    private var statsJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val profiles = store.list()
            val globalDns = store.getGlobalDns()
            val running = wireGuard.runningTunnelNames()
            val active = profiles.firstOrNull { it.tunnelName in running }
            val nextPhase = if (active != null) {
                ConnectionPhase.Connected(active.storageId)
            } else {
                ConnectionPhase.Idle
            }
            _uiState.update { state ->
                state.copy(
                    loading = false,
                    profiles = profiles,
                    globalDns = globalDns,
                    phase = if (state.busy) state.phase else nextPhase,
                    readout = if (active != null) state.readout else null,
                )
            }
            if (active != null) {
                refreshReadout(active, globalDns)
                ensureStatsLoop(active)
            } else {
                stopStatsLoop()
            }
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
            _uiState.update {
                it.copy(
                    profiles = updated,
                    statusNote = note,
                    error = firstError,
                )
            }
        }
    }

    fun requestConnect(profile: VpnProfile) {
        if (_uiState.value.busy) return
        val active = _uiState.value.activeProfile
        if (active?.storageId == profile.storageId) return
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

    private fun connectInternal(storageId: String) {
        val profile = _uiState.value.profiles.firstOrNull { it.storageId == storageId } ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    phase = ConnectionPhase.Connecting(storageId),
                    error = null,
                    statusNote = null,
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
            wireGuard.connect(profile, rawConfig, globalDns) { newState ->
                handleBackendState(profile.storageId, newState)
            }.onSuccess {
                _uiState.update { it.copy(phase = ConnectionPhase.Connected(storageId)) }
                refreshReadout(profile, globalDns)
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
                _uiState.update {
                    it.copy(phase = ConnectionPhase.Idle, readout = null)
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

    fun saveGlobalDns(servers: String?) {
        viewModelScope.launch {
            store.setGlobalDns(servers)
                .onSuccess { saved ->
                    val connected = _uiState.value.activeProfile != null
                    val label = io.github.workbydivyanshu.vpngui.domain.DnsPresets.displayName(saved)
                    _uiState.update {
                        it.copy(
                            globalDns = saved,
                            showDnsDialog = false,
                            statusNote = if (connected) "DNS set to $label — reconnect to apply" else "DNS set to $label",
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
        viewModelScope.launch {
            store.updateProfile(storageId, label, parsedMtu, dnsText)
                .onSuccess { updated ->
                    _uiState.update {
                        it.copy(
                            profiles = updated,
                            editingProfile = null,
                            statusNote = "Profile updated",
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
            _uiState.update { it.copy(phase = ConnectionPhase.Idle, readout = null) }
        }
    }

    private suspend fun refreshReadout(profile: VpnProfile, globalDns: String?) {
        val (rx, tx) = wireGuard.statistics(profile.tunnelName)
        val effectiveDns = profile.effectiveDns(globalDns)
        _uiState.update { state ->
            state.copy(
                readout = TunnelReadout(
                    tunnelIp = profile.address,
                    dns = effectiveDns,
                    publicEndpoint = state.readout?.publicEndpoint,
                    rxBytes = rx,
                    txBytes = tx,
                ),
            )
        }
        val endpoint = geoIp.fetch()
        _uiState.update { state ->
            if (state.activeProfile?.storageId != profile.storageId) return@update state
            state.copy(
                readout = state.readout?.copy(publicEndpoint = endpoint) ?: TunnelReadout(
                    tunnelIp = profile.address,
                    dns = effectiveDns,
                    publicEndpoint = endpoint,
                    rxBytes = rx,
                    txBytes = tx,
                ),
            )
        }
    }

    private fun ensureStatsLoop(profile: VpnProfile) {
        if (statsJob?.isActive == true) return
        statsJob = viewModelScope.launch {
            while (isActive) {
                delay(2_000)
                val active = _uiState.value.activeProfile ?: break
                if (active.storageId != profile.storageId) break
                val (rx, tx) = wireGuard.statistics(active.tunnelName)
                _uiState.update { state ->
                    state.copy(readout = state.readout?.copy(rxBytes = rx, txBytes = tx))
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
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return VpnViewModel(store, wireGuard, geoIp) as T
    }
}
