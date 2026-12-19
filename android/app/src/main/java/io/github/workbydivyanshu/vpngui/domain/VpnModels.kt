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

    val countryCode: String get() = ProfileNaming.countryCodeFor(country.ifEmpty { id })

    fun effectiveDns(globalDns: String?): String {
        return dnsOverride?.takeIf { it.isNotBlank() }
            ?: globalDns?.takeIf { it.isNotBlank() }
            ?: dns
    }
}

data class AppSettings(
    val globalDns: String? = null,
    val excludedPackages: Set<String> = emptySet(),
    val lastActiveStorageId: String? = null,
    val blockIpv6: Boolean = true,
)

data class InstalledApp(
    val packageName: String,
    val label: String,
)

data class SystemVpnState(
    val alwaysOn: Boolean = false,
    val lockdown: Boolean = false,
    val known: Boolean = false,
)

data class PublicEndpoint(
    val ip: String,
    val country: String,
)

data class TunnelReadout(
    val tunnelIp: String,
    val dns: String,
    val dnsLabel: String,
    val mtu: Int?,
    val baselineEndpoint: PublicEndpoint?,
    val publicEndpoint: PublicEndpoint?,
    val rxBytes: Long,
    val txBytes: Long,
    val connectedSinceMillis: Long,
    val ipv6Blocked: Boolean = true,
) {
    val ipChanged: Boolean
        get() {
            val base = baselineEndpoint?.ip ?: return false
            val cur = publicEndpoint?.ip ?: return false
            return base.isNotBlank() && cur.isNotBlank() && base != cur
        }
}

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
