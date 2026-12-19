package io.github.workbydivyanshu.vpngui.data

import android.content.Context
import android.content.Intent
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import io.github.workbydivyanshu.vpngui.domain.ProfileNaming
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
import io.github.workbydivyanshu.vpngui.domain.TunnelStats
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.StringReader

private class NamedTunnel(
    private val tunnelName: String,
    private val onChanged: (Tunnel.State) -> Unit,
) : Tunnel {
    override fun getName(): String = tunnelName
    override fun onStateChange(newState: Tunnel.State) {
        onChanged(newState)
    }
}

class WireGuardController(private val context: Context) : TunnelGateway {
    private val backend = GoBackend(context.applicationContext)
    private val tunnels = HashMap<String, NamedTunnel>()

    override fun prepareIntent(): Intent? = GoBackend.VpnService.prepare(context)

    override fun runningTunnelNames(): Set<String> = backend.runningTunnelNames

    override fun systemVpnState(): SystemVpnState {
        return try {
            SystemVpnState(
                alwaysOn = backend.isAlwaysOn,
                lockdown = backend.isLockdownEnabled,
                known = true,
            )
        } catch (_: Exception) {
            SystemVpnState(known = false)
        }
    }

    override suspend fun connect(
        profile: VpnProfile,
        rawConfig: String,
        globalDns: String?,
        excludedPackages: Set<String>,
        blockIpv6: Boolean,
        onState: (Tunnel.State) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val withMtu = ProfileNaming.applyMtuOverride(rawConfig, profile.mtuOverride)
            val dnsOverride = profile.dnsOverride?.takeIf { it.isNotBlank() }
                ?: globalDns?.takeIf { it.isNotBlank() }
            val withDns = ProfileNaming.applyDnsOverride(withMtu, dnsOverride)
            val validExcluded = InstalledAppsProvider(context).filterInstalled(excludedPackages)
            val withExcl = ProfileNaming.applyExcludedApps(withDns, validExcluded)
            val effectiveRaw = ProfileNaming.applyBlockIpv6(withExcl, blockIpv6)
            val parsed = Config.parse(BufferedReader(StringReader(effectiveRaw)))
            val tunnel = tunnels.getOrPut(profile.tunnelName) {
                NamedTunnel(profile.tunnelName, onState)
            }
            backend.setState(tunnel, Tunnel.State.UP, parsed)
            Unit
        }
    }

    override suspend fun disconnect(tunnelName: String, onState: (Tunnel.State) -> Unit): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tunnel = tunnels.getOrPut(tunnelName) {
                    NamedTunnel(tunnelName, onState)
                }
                backend.setState(tunnel, Tunnel.State.DOWN, null)
                Unit
            }
        }

    override fun statistics(tunnelName: String): TunnelStats {
        val tunnel = tunnels[tunnelName] ?: return TunnelStats()
        return try {
            val stats = backend.getStatistics(tunnel)
            val latestHandshake = stats.peers()
                .mapNotNull { stats.peer(it)?.latestHandshakeEpochMillis() }
                .maxOrNull() ?: 0L
            TunnelStats(
                rxBytes = stats.totalRx(),
                txBytes = stats.totalTx(),
                latestHandshakeMillis = latestHandshake,
            )
        } catch (_: Exception) {
            TunnelStats()
        }
    }
}
