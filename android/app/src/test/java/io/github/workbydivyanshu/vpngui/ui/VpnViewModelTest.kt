package io.github.workbydivyanshu.vpngui.ui

import android.content.Intent
import com.wireguard.android.backend.Tunnel
import io.github.workbydivyanshu.vpngui.data.AppListGateway
import io.github.workbydivyanshu.vpngui.data.EndpointLookup
import io.github.workbydivyanshu.vpngui.data.LatencyGateway
import io.github.workbydivyanshu.vpngui.data.LeakProbeGateway
import io.github.workbydivyanshu.vpngui.data.ProfileRepository
import io.github.workbydivyanshu.vpngui.data.TunnelGateway
import io.github.workbydivyanshu.vpngui.domain.AppSettings
import io.github.workbydivyanshu.vpngui.domain.CheckStatus
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.InstalledApp
import io.github.workbydivyanshu.vpngui.domain.LeakCheckItem
import io.github.workbydivyanshu.vpngui.domain.LeakReport
import io.github.workbydivyanshu.vpngui.domain.PublicEndpoint
import io.github.workbydivyanshu.vpngui.domain.SystemDnsStatus
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
import io.github.workbydivyanshu.vpngui.domain.TunnelStats
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VpnViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val sampleConfig = "[Interface]\nAddress = 192.0.2.2/32\nDNS = 192.0.2.1\n[Peer]\nAllowedIPs = 0.0.0.0/0, ::/0\nEndpoint = 198.51.100.10:51820"
    private val p1 = VpnProfile("s1", "ch1", "Switzerland 1", "Switzerland", "ch1", "192.0.2.2/32", "192.0.2.1", null, null)
    private val p2 = VpnProfile("s2", "ro2", "Romania 2", "Romania", "ro2", "192.0.2.3/32", "192.0.2.1", null, null)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildVm(
        repo: FakeRepo = FakeRepo(mutableListOf(p1, p2), sampleConfig),
        tunnel: FakeTunnel = FakeTunnel(),
    ): VpnViewModel = VpnViewModel(
        store = repo,
        wireGuard = tunnel,
        geoIp = FakeGeoIp(),
        appsProvider = FakeApps(),
        leakProbe = FakeLeakProbe(),
        latency = FakeLatency(),
        settleDelayMs = 0L,
        pollIntervalMs = 0L,
    )

    @Test
    fun dnsChangeWhileConnectedFlagsReconnectAndReconnectAppliesNewDns() = runTest(dispatcher) {
        val tunnel = FakeTunnel()
        val vm = buildVm(tunnel = tunnel)
        advanceUntilIdle()

        vm.requestConnect(p1)
        advanceUntilIdle()
        assertEquals(ConnectionPhase.Connected("s1"), vm.uiState.value.phase)
        assertFalse(vm.uiState.value.needsReconnect)

        vm.saveGlobalDns("1.1.1.1, 1.0.0.1")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.needsReconnect)

        vm.reconnectActive()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.needsReconnect)
        assertEquals("1.1.1.1, 1.0.0.1", tunnel.lastGlobalDns)
        assertEquals(2, tunnel.connectCount)
    }

    @Test
    fun labelOnlyEditDoesNotFlagReconnect() = runTest(dispatcher) {
        val vm = buildVm()
        advanceUntilIdle()
        vm.requestConnect(p1)
        advanceUntilIdle()

        vm.saveProfile("s1", "Renamed CH", "", "")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.needsReconnect)
        assertEquals("Renamed CH", vm.uiState.value.profiles.first { it.storageId == "s1" }.label)
    }

    @Test
    fun connectFailureWithAutoFallbackSwitchesToNextProfile() = runTest(dispatcher) {
        val repo = FakeRepo(mutableListOf(p1, p2), sampleConfig, AppSettings(autoFallback = true))
        val tunnel = FakeTunnel(failForIds = setOf("s1"))
        val vm = buildVm(repo = repo, tunnel = tunnel)
        advanceUntilIdle()

        vm.requestConnect(p1)
        advanceUntilIdle()
        assertEquals(ConnectionPhase.Connected("s2"), vm.uiState.value.phase)
        assertEquals("Fell back to Romania 2", vm.uiState.value.statusNote)
    }

    @Test
    fun runLeakCheckAndProbeLatenciesPopulateState() = runTest(dispatcher) {
        val vm = buildVm()
        advanceUntilIdle()

        vm.runLeakCheck()
        vm.probeLatencies()
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.leakReport)
        assertEquals(CheckStatus.PASS, vm.uiState.value.leakReport?.items?.first()?.status)
        assertEquals(42, vm.uiState.value.latenciesMs["s1"])
        assertEquals(88, vm.uiState.value.latenciesMs["s2"])
    }

    private class FakeRepo(
        private val items: MutableList<VpnProfile>,
        private val config: String,
        private var settings: AppSettings = AppSettings(),
    ) : ProfileRepository {
        override suspend fun list(): List<VpnProfile> = items.toList()
        override suspend fun getSettings(): AppSettings = settings
        override suspend fun setGlobalDns(servers: String?): Result<AppSettings> = runCatching {
            settings = settings.copy(globalDns = servers); settings
        }
        override suspend fun setExcludedPackages(packages: Set<String>): Result<AppSettings> = runCatching {
            settings = settings.copy(excludedPackages = packages); settings
        }
        override suspend fun setLastActiveStorageId(storageId: String?): AppSettings {
            settings = settings.copy(lastActiveStorageId = storageId); return settings
        }
        override suspend fun setBlockIpv6(enabled: Boolean): Result<AppSettings> = runCatching {
            settings = settings.copy(blockIpv6 = enabled); settings
        }
        override suspend fun setAutoFallback(enabled: Boolean): Result<AppSettings> = runCatching {
            settings = settings.copy(autoFallback = enabled); settings
        }
        override suspend fun importConfig(displayName: String, rawConfig: String): Result<VpnProfile> =
            Result.failure(UnsupportedOperationException())
        override suspend fun readConfig(storageId: String): Result<String> = Result.success(config)
        override suspend fun updateProfile(
            storageId: String,
            newLabel: String,
            newMtuOverride: Int?,
            newDnsOverride: String?,
        ): Result<List<VpnProfile>> = runCatching {
            val updated = items.map {
                if (it.storageId == storageId) it.copy(label = newLabel, mtuOverride = newMtuOverride, dnsOverride = newDnsOverride) else it
            }
            items.clear(); items.addAll(updated); updated
        }
        override suspend fun delete(storageId: String): Result<List<VpnProfile>> = runCatching {
            items.removeAll { it.storageId == storageId }; items.toList()
        }
    }

    private class FakeTunnel(private val failForIds: Set<String> = emptySet()) : TunnelGateway {
        private var running: String? = null
        var connectCount = 0
        var lastGlobalDns: String? = null
        override fun prepareIntent(): Intent? = null
        override fun runningTunnelNames(): Set<String> = running?.let(::setOf) ?: emptySet()
        override fun systemVpnState(): SystemVpnState = SystemVpnState(known = true)
        override suspend fun connect(
            profile: VpnProfile,
            rawConfig: String,
            globalDns: String?,
            excludedPackages: Set<String>,
            blockIpv6: Boolean,
            onState: (Tunnel.State) -> Unit,
        ): Result<Unit> {
            connectCount += 1
            lastGlobalDns = globalDns
            if (profile.storageId in failForIds) return Result.failure(IllegalStateException("timeout"))
            running = profile.tunnelName
            return Result.success(Unit)
        }
        override suspend fun disconnect(tunnelName: String, onState: (Tunnel.State) -> Unit): Result<Unit> {
            running = null; return Result.success(Unit)
        }
        override fun statistics(tunnelName: String): TunnelStats = TunnelStats(100, 200, 1_000L)
    }

    private class FakeGeoIp : EndpointLookup {
        override suspend fun fetch(): PublicEndpoint = PublicEndpoint("198.51.100.23", "Switzerland")
    }

    private class FakeApps : AppListGateway {
        override suspend fun listLaunchableApps(): List<InstalledApp> = emptyList()
    }

    private class FakeLeakProbe : LeakProbeGateway {
        override fun readSystemDnsStatus(): SystemDnsStatus = SystemDnsStatus(listOf("192.0.2.1"))
        override suspend fun runSelfTest(
            isConnected: Boolean,
            baselineEndpoint: PublicEndpoint?,
            blockIpv6: Boolean,
            fullTunnelRoutes: Boolean,
            excludedCount: Int,
        ): LeakReport = LeakReport(
            listOf(LeakCheckItem("IPv6 leak", "Blocked", CheckStatus.PASS)),
            checkedAtMillis = 1L,
        )
    }

    private class FakeLatency : LatencyGateway {
        override suspend fun probeAll(profiles: List<VpnProfile>): Map<String, Int?> =
            mapOf("s1" to 42, "s2" to 88)
    }
}
