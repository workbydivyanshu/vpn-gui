package io.github.workbydivyanshu.vpngui.ui

import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.TunnelReadout
import io.github.workbydivyanshu.vpngui.domain.VpnProfile

data class VpnUiState(
    val loading: Boolean = true,
    val profiles: List<VpnProfile> = emptyList(),
    val phase: ConnectionPhase = ConnectionPhase.Idle,
    val readout: TunnelReadout? = null,
    val error: String? = null,
    val statusNote: String? = null,
    val editingProfile: VpnProfile? = null,
    val globalDns: String? = null,
    val showDnsDialog: Boolean = false,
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
}
