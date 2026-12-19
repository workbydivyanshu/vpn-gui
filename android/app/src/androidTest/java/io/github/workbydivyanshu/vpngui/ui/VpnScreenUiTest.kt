package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.workbydivyanshu.vpngui.data.InstalledAppsProvider
import io.github.workbydivyanshu.vpngui.domain.CheckStatus
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.LeakCheckItem
import io.github.workbydivyanshu.vpngui.domain.LeakReport
import io.github.workbydivyanshu.vpngui.domain.PublicEndpoint
import io.github.workbydivyanshu.vpngui.domain.SystemDnsStatus
import io.github.workbydivyanshu.vpngui.domain.TunnelReadout
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import io.github.workbydivyanshu.vpngui.ui.theme.VpnGuiTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VpnScreenUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val appsProvider: InstalledAppsProvider
        get() = InstalledAppsProvider(InstrumentationRegistry.getInstrumentation().targetContext)

    private fun render(
        state: VpnUiState,
        onReconnect: () -> Unit = {},
        onPing: () -> Unit = {},
        onRunLeak: () -> Unit = {},
    ) {
        composeRule.setContent {
            VpnGuiTheme {
                VpnScreen(
                    state = state,
                    appsProvider = appsProvider,
                    onImportClick = {},
                    onRefreshClick = {},
                    onConnectClick = {},
                    onReconnectClick = onReconnect,
                    onDisconnectClick = {},
                    onEditClick = {},
                    onDismissEditor = {},
                    onSaveProfile = { _, _, _, _ -> },
                    onDeleteProfile = {},
                    onDnsClick = {},
                    onDismissDnsDialog = {},
                    onSelectGlobalDns = {},
                    onAlwaysOnClick = {},
                    onDismissAlwaysOnDialog = {},
                    onToggleBlockIpv6 = {},
                    onToggleAutoFallback = {},
                    onRunLeakCheck = onRunLeak,
                    onOpenVpnSettings = {},
                    onPingClick = onPing,
                    onOpenCountry = {},
                    onDismissCountrySheet = {},
                    onExcludedClick = {},
                    onDismissExcludedDialog = {},
                    onSaveExcludedApps = {},
                    onDismissBanner = {},
                )
            }
        }
    }

    @Test
    fun emptyStateDisplaysImportAndControls() {
        render(VpnUiState(loading = false, profiles = emptyList()))
        composeRule.onNodeWithText("No WireGuard profiles yet").assertIsDisplayed()
        composeRule.onNodeWithText("Import .conf").assertIsDisplayed()
        composeRule.onNodeWithText("DNS").assertIsDisplayed()
        composeRule.onNodeWithText("Privacy").assertIsDisplayed()
        composeRule.onNodeWithText("Split tunnel").assertIsDisplayed()
    }

    @Test
    fun connectedStateShowsIpDiffHandshakePingAndReconnectBanner() {
        var reconnected = false
        var pinged = false
        val profile = VpnProfile("s1", "ch1", "Switzerland 1", "Switzerland", "ch1", "192.0.2.2/32", "192.0.2.1", 1280, null)
        val readout = TunnelReadout(
            tunnelIp = "192.0.2.2/32",
            dns = "1.1.1.1",
            dnsLabel = "Cloudflare",
            mtu = 1280,
            baselineEndpoint = PublicEndpoint("192.0.2.50", "India"),
            publicEndpoint = PublicEndpoint("198.51.100.23", "Switzerland"),
            rxBytes = 4096L,
            txBytes = 2048L,
            connectedSinceMillis = 10_000L,
            latestHandshakeMillis = 15_000L,
            ipv6Blocked = true,
            fullTunnelRoutes = true,
        )
        render(
            state = VpnUiState(
                loading = false,
                profiles = listOf(profile),
                phase = ConnectionPhase.Connected("s1"),
                readout = readout,
                globalDns = "1.1.1.1, 1.0.0.1",
                statusNote = "DNS set to Cloudflare — reconnect to apply",
                needsReconnect = true,
                latenciesMs = mapOf("s1" to 42),
                nowMillis = 25_000L,
            ),
            onReconnect = { reconnected = true },
            onPing = { pinged = true },
        )
        composeRule.onNodeWithText("198.51.100.23").assertIsDisplayed()
        composeRule.onNodeWithText("was 192.0.2.50").assertIsDisplayed()
        composeRule.onNodeWithText("Changed").assertIsDisplayed()
        composeRule.onNodeWithText("Blocked").assertIsDisplayed()
        composeRule.onNodeWithText("Handshake 10s ago").assertIsDisplayed()
        composeRule.onNodeWithText("Reconnect").performClick()
        assertTrue(reconnected)
        composeRule.onNodeWithText("Ping").performClick()
        assertTrue(pinged)
        composeRule.onNodeWithText("Countries · 1").assertIsDisplayed()
    }

    @Test
    fun countrySheetListsServersWithLatency() {
        val ch1 = VpnProfile("s1", "ch1", "Switzerland 1", "Switzerland", "ch1", "192.0.2.2/32", "192.0.2.1", null, null)
        val ch2 = VpnProfile("s2", "ch2", "Switzerland 2", "Switzerland", "ch2", "192.0.2.3/32", "192.0.2.1", null, null)
        render(
            VpnUiState(
                loading = false,
                profiles = listOf(ch1, ch2),
                selectedCountryCode = "CH",
                latenciesMs = mapOf("s1" to 120, "s2" to 42),
            ),
        )
        composeRule.onNodeWithText("Connect fastest · Switzerland 2 (42 ms)").assertIsDisplayed()
        composeRule.onNodeWithText("42 ms").assertIsDisplayed()
    }

    @Test
    fun privacyDialogShowsPrivateDnsWarningAutoFallbackAndLeakReport() {
        var leakRan = false
        render(
            state = VpnUiState(
                loading = false,
                showAlwaysOnDialog = true,
                systemDns = SystemDnsStatus(
                    activeDns = listOf("192.0.2.1"),
                    privateDnsActive = true,
                    privateDnsHost = "dns.example.test",
                    privateDnsMode = "hostname",
                ),
                leakReport = LeakReport(
                    items = listOf(LeakCheckItem("IPv6 leak", "Blocked (zero IPv6 egress)", CheckStatus.PASS)),
                    checkedAtMillis = 1L,
                ),
            ),
            onRunLeak = { leakRan = true },
        )
        composeRule.onNodeWithText("Disable IPv6 (anti-leak)").assertIsDisplayed()
        composeRule.onNodeWithText("Auto-fallback").assertIsDisplayed()
        composeRule.onNodeWithText("Blocked (zero IPv6 egress)").assertIsDisplayed()
        composeRule.onNodeWithText("Run DNS & IPv6 leak check").performClick()
        assertTrue(leakRan)
    }
}
