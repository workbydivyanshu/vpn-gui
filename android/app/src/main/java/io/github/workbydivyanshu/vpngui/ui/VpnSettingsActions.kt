package io.github.workbydivyanshu.vpngui.ui

import io.github.workbydivyanshu.vpngui.data.LeakProbeGateway
import io.github.workbydivyanshu.vpngui.data.ProfileRepository
import io.github.workbydivyanshu.vpngui.data.TunnelGateway
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.DnsPresets
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class VpnSettingsActions(
    private val store: ProfileRepository,
    private val wireGuard: TunnelGateway,
    private val leakProbe: LeakProbeGateway,
    private val uiState: MutableStateFlow<VpnUiState>,
    private val onActiveDeleted: () -> Unit,
) {
    suspend fun importConfigs(entries: List<Pair<String, String>>) {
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
        uiState.update { it.copy(profiles = updated, statusNote = note, error = firstError) }
    }

    suspend fun saveGlobalDns(servers: String?) {
        val normalizedNext = servers?.let(DnsPresets::normalizeDnsList)?.takeIf { it.isNotEmpty() }
        val changed = uiState.value.globalDns != normalizedNext
        store.setGlobalDns(servers)
            .onSuccess { settings ->
                val connected = uiState.value.activeProfile != null
                val label = DnsPresets.displayName(settings.globalDns)
                uiState.update {
                    it.copy(
                        globalDns = settings.globalDns,
                        showDnsDialog = false,
                        statusNote = if (connected && changed) "DNS set to $label — reconnect to apply" else "DNS set to $label",
                        needsReconnect = it.needsReconnect || (connected && changed),
                        error = null,
                    )
                }
            }
            .onFailure { err -> uiState.update { it.copy(error = err.message ?: "Could not save DNS setting") } }
    }

    suspend fun setBlockIpv6(enabled: Boolean) {
        val changed = uiState.value.blockIpv6 != enabled
        store.setBlockIpv6(enabled)
            .onSuccess { settings ->
                val connected = uiState.value.activeProfile != null
                val label = if (settings.blockIpv6) "IPv6 blocked" else "IPv6 allowed"
                uiState.update {
                    it.copy(
                        blockIpv6 = settings.blockIpv6,
                        statusNote = if (connected && changed) "$label — reconnect to apply" else label,
                        needsReconnect = it.needsReconnect || (connected && changed),
                        error = null,
                    )
                }
            }
            .onFailure { err -> uiState.update { it.copy(error = err.message ?: "Could not save IPv6 setting") } }
    }

    suspend fun setAutoFallback(enabled: Boolean) {
        store.setAutoFallback(enabled)
            .onSuccess { settings ->
                val note = if (settings.autoFallback) "Auto-fallback enabled" else "Auto-fallback disabled"
                uiState.update { it.copy(autoFallback = settings.autoFallback, statusNote = note, error = null) }
            }
            .onFailure { err -> uiState.update { it.copy(error = err.message ?: "Could not save auto-fallback") } }
    }

    suspend fun saveExcludedApps(packages: Set<String>) {
        val changed = uiState.value.excludedPackages != packages
        store.setExcludedPackages(packages)
            .onSuccess { settings ->
                val connected = uiState.value.activeProfile != null
                val count = settings.excludedPackages.size
                val note = when {
                    count == 0 && connected && changed -> "All apps use VPN — reconnect to apply"
                    count == 0 -> "All apps use the VPN"
                    connected && changed -> "$count excluded — reconnect to apply"
                    else -> "$count apps excluded from VPN"
                }
                uiState.update {
                    it.copy(
                        excludedPackages = settings.excludedPackages,
                        showExcludedDialog = false,
                        statusNote = note,
                        needsReconnect = it.needsReconnect || (connected && changed),
                        error = null,
                    )
                }
            }
            .onFailure { err -> uiState.update { it.copy(error = err.message ?: "Could not save app exclusions") } }
    }

    suspend fun saveProfile(storageId: String, label: String, mtuText: String, dnsText: String) {
        val trimmedMtu = mtuText.trim()
        val parsedMtu = if (trimmedMtu.isEmpty()) {
            null
        } else {
            val value = trimmedMtu.toIntOrNull()
            if (value == null || value !in 576..9000) {
                uiState.update { it.copy(error = "MTU must be blank or between 576 and 9000") }
                return
            }
            value
        }
        val prevProfile = uiState.value.profiles.firstOrNull { it.storageId == storageId }
        val normalizedDns = DnsPresets.normalizeDnsList(dnsText).takeIf { it.isNotEmpty() }
        val networkChanged = prevProfile != null && (
            prevProfile.mtuOverride != parsedMtu || prevProfile.dnsOverride != normalizedDns
            )
        val isActive = uiState.value.activeProfile?.storageId == storageId
        store.updateProfile(storageId, label, parsedMtu, dnsText)
            .onSuccess { updated ->
                uiState.update {
                    it.copy(
                        profiles = updated,
                        editingProfile = null,
                        statusNote = if (isActive && networkChanged) "Profile updated — reconnect to apply" else "Profile updated",
                        needsReconnect = it.needsReconnect || (isActive && networkChanged),
                        error = null,
                    )
                }
            }
            .onFailure { err -> uiState.update { it.copy(error = err.message ?: "Could not save profile") } }
    }

    suspend fun deleteProfile(profile: VpnProfile) {
        val isActive = uiState.value.activeProfile?.storageId == profile.storageId
        if (isActive) {
            onActiveDeleted()
            wireGuard.disconnect(profile.tunnelName) {}
        }
        store.delete(profile.storageId)
            .onSuccess { updated ->
                uiState.update {
                    it.copy(
                        profiles = updated,
                        editingProfile = null,
                        phase = if (isActive) ConnectionPhase.Idle else it.phase,
                        readout = if (isActive) null else it.readout,
                        needsReconnect = if (isActive) false else it.needsReconnect,
                        statusNote = "Removed ${profile.label}",
                        error = null,
                    )
                }
            }
            .onFailure { err -> uiState.update { it.copy(error = err.message ?: "Could not delete profile") } }
    }

    suspend fun runLeakCheck() {
        val state = uiState.value
        val connected = state.activeProfile != null
        val fullRoutes = state.readout?.fullTunnelRoutes ?: true
        uiState.update { it.copy(runningLeakCheck = true, leakReport = null) }
        val report = leakProbe.runSelfTest(
            isConnected = connected,
            baselineEndpoint = state.baselineEndpoint,
            blockIpv6 = state.blockIpv6,
            fullTunnelRoutes = fullRoutes,
            excludedCount = state.excludedPackages.size,
        )
        uiState.update {
            it.copy(
                leakReport = report,
                systemDns = leakProbe.readSystemDnsStatus(),
                runningLeakCheck = false,
            )
        }
    }
}
