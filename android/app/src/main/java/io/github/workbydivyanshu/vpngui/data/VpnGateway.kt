package io.github.workbydivyanshu.vpngui.data

import android.content.Intent
import com.wireguard.android.backend.Tunnel
import io.github.workbydivyanshu.vpngui.domain.AppSettings
import io.github.workbydivyanshu.vpngui.domain.InstalledApp
import io.github.workbydivyanshu.vpngui.domain.LeakReport
import io.github.workbydivyanshu.vpngui.domain.PublicEndpoint
import io.github.workbydivyanshu.vpngui.domain.SystemDnsStatus
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
import io.github.workbydivyanshu.vpngui.domain.TunnelStats
import io.github.workbydivyanshu.vpngui.domain.VpnProfile

interface ProfileRepository {
    suspend fun list(): List<VpnProfile>
    suspend fun getSettings(): AppSettings
    suspend fun setGlobalDns(servers: String?): Result<AppSettings>
    suspend fun setExcludedPackages(packages: Set<String>): Result<AppSettings>
    suspend fun setLastActiveStorageId(storageId: String?): AppSettings
    suspend fun setBlockIpv6(enabled: Boolean): Result<AppSettings>
    suspend fun setAutoFallback(enabled: Boolean): Result<AppSettings>
    suspend fun importConfig(displayName: String, rawConfig: String): Result<VpnProfile>
    suspend fun readConfig(storageId: String): Result<String>
    suspend fun updateProfile(
        storageId: String,
        newLabel: String,
        newMtuOverride: Int?,
        newDnsOverride: String?,
    ): Result<List<VpnProfile>>
    suspend fun delete(storageId: String): Result<List<VpnProfile>>
}

interface TunnelGateway {
    fun prepareIntent(): Intent?
    fun runningTunnelNames(): Set<String>
    fun systemVpnState(): SystemVpnState
    suspend fun connect(
        profile: VpnProfile,
        rawConfig: String,
        globalDns: String?,
        excludedPackages: Set<String>,
        blockIpv6: Boolean,
        onState: (Tunnel.State) -> Unit,
    ): Result<Unit>
    suspend fun disconnect(tunnelName: String, onState: (Tunnel.State) -> Unit): Result<Unit>
    fun statistics(tunnelName: String): TunnelStats
}

interface EndpointLookup {
    suspend fun fetch(): PublicEndpoint?
}

interface AppListGateway {
    suspend fun listLaunchableApps(): List<InstalledApp>
}

interface LeakProbeGateway {
    fun readSystemDnsStatus(): SystemDnsStatus
    suspend fun runSelfTest(
        isConnected: Boolean,
        baselineEndpoint: PublicEndpoint?,
        blockIpv6: Boolean,
        fullTunnelRoutes: Boolean,
        excludedCount: Int,
    ): LeakReport
}

interface LatencyGateway {
    suspend fun probeAll(profiles: List<VpnProfile>): Map<String, Int?>
}
