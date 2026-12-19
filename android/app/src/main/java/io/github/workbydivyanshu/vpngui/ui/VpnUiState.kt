package io.github.workbydivyanshu.vpngui.ui

import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.InstalledApp
import io.github.workbydivyanshu.vpngui.domain.LeakReport
import io.github.workbydivyanshu.vpngui.domain.PublicEndpoint
import io.github.workbydivyanshu.vpngui.domain.SystemDnsStatus
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
import io.github.workbydivyanshu.vpngui.domain.TunnelReadout
import io.github.workbydivyanshu.vpngui.domain.VpnProfile

data class VpnUiState(
    val loading: Boolean = true,
    val profiles: List<VpnProfile> = emptyList(),
    val phase: ConnectionPhase = ConnectionPhase.Idle,
    val readout: TunnelReadout? = null,
    val baselineEndpoint: PublicEndpoint? = null,
    val error: String? = null,
    val statusNote: String? = null,
    val needsReconnect: Boolean = false,
    val editingProfile: VpnProfile? = null,
    val globalDns: String? = null,
    val blockIpv6: Boolean = true,
    val autoFallback: Boolean = false,
    val excludedPackages: Set<String> = emptySet(),
    val lastActiveStorageId: String? = null,
    val systemVpn: SystemVpnState = SystemVpnState(),
    val systemDns: SystemDnsStatus = SystemDnsStatus(),
    val leakReport: LeakReport? = null,
    val runningLeakCheck: Boolean = false,
    val latenciesMs: Map<String, Int?> = emptyMap(),
    val pinging: Boolean = false,
    val showDnsDialog: Boolean = false,
    val showAlwaysOnDialog: Boolean = false,
    val showExcludedDialog: Boolean = false,
    val selectedCountryCode: String? = null,
    val installedApps: List<InstalledApp> = emptyList(),
    val loadingApps: Boolean = false,
    val nowMillis: Long = System.currentTimeMillis(),
) {
    val busy: Boolean
        get() = phase is ConnectionPhase.Connecting || phase is ConnectionPhase.Disconnecting

    val activeProfile: VpnProfile?
        get() {
            val activeId = when (phase) {
                is ConnectionPhase.Connected -> phase.storageId
                is ConnectionPhase.Disconnecting -> phase.storageId
                is ConnectionPhase.Connecting, ConnectionPhase.Idle -> return null
            }
            return profiles.firstOrNull { it.storageId == activeId }
        }

    val quickConnectProfile: VpnProfile?
        get() = lastActiveStorageId
            ?.let { id -> profiles.firstOrNull { it.storageId == id } }
            ?: profiles.firstOrNull()
}
