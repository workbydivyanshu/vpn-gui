package io.github.workbydivyanshu.vpngui.domain

data class VpnProfile(
    val storageId: String,
    val id: String,
    val label: String,
    val country: String,
    val tunnelName: String,
    val address: String,
    val dns: String,
    val configMtu: Int?,
    val mtuOverride: Int?,
    val dnsOverride: String? = null,
) {
    val effectiveMtu: Int? get() = mtuOverride ?: configMtu

    fun effectiveDns(globalDns: String?): String {
        return dnsOverride?.takeIf { it.isNotBlank() }
            ?: globalDns?.takeIf { it.isNotBlank() }
            ?: dns
    }
}

data class PublicEndpoint(
    val ip: String,
    val country: String,
)

data class TunnelReadout(
    val tunnelIp: String,
    val dns: String,
    val publicEndpoint: PublicEndpoint?,
    val rxBytes: Long,
    val txBytes: Long,
)

data class ConfigSummary(
    val address: String,
    val dns: String,
    val mtu: Int?,
)

sealed interface ConnectionPhase {
    data object Idle : ConnectionPhase
    data class Connecting(val storageId: String) : ConnectionPhase
    data class Connected(val storageId: String) : ConnectionPhase
    data class Disconnecting(val storageId: String) : ConnectionPhase
}
