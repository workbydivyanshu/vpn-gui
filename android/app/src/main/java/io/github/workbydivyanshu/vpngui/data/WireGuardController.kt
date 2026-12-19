package io.github.workbydivyanshu.vpngui.data

import android.content.Context
import android.content.Intent
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import io.github.workbydivyanshu.vpngui.domain.ProfileNaming
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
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

class WireGuardController(private val context: Context) {
    private val backend = GoBackend(context.applicationContext)
    private val tunnels = HashMap<String, NamedTunnel>()

    fun prepareIntent(): Intent? = GoBackend.VpnService.prepare(context)

    fun runningTunnelNames(): Set<String> = backend.runningTunnelNames

    fun systemVpnState(): SystemVpnState {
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

    suspend fun connect(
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

    suspend fun disconnect(tunnelName: String, onState: (Tunnel.State) -> Unit): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tunnel = tunnels.getOrPut(tunnelName) {
                    NamedTunnel(tunnelName, onState)
                }
                backend.setState(tunnel, Tunnel.State.DOWN, null)
                Unit
            }
        }

    fun statistics(tunnelName: String): Pair<Long, Long> {
        val tunnel = tunnels[tunnelName] ?: return 0L to 0L
        return try {
            val stats = backend.getStatistics(tunnel)
            stats.totalRx() to stats.totalTx()
        } catch (_: Exception) {
            0L to 0L
        }
    }
}
