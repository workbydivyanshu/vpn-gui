package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.data.InstalledAppsProvider
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.CountryGrouping
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import io.github.workbydivyanshu.vpngui.ui.theme.CountryPalettes
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
fun VpnScreen(
    state: VpnUiState,
    appsProvider: InstalledAppsProvider,
    onImportClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onConnectClick: (VpnProfile) -> Unit,
    onReconnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onEditClick: (VpnProfile) -> Unit,
    onDismissEditor: () -> Unit,
    onSaveProfile: (String, String, String, String) -> Unit,
    onDeleteProfile: (VpnProfile) -> Unit,
    onDnsClick: () -> Unit,
    onDismissDnsDialog: () -> Unit,
    onSelectGlobalDns: (String?) -> Unit,
    onAlwaysOnClick: () -> Unit,
    onDismissAlwaysOnDialog: () -> Unit,
    onToggleBlockIpv6: (Boolean) -> Unit,
    onToggleAutoFallback: (Boolean) -> Unit,
    onRunLeakCheck: () -> Unit,
    onOpenVpnSettings: () -> Unit,
    onPingClick: () -> Unit,
    onOpenCountry: (String) -> Unit,
    onDismissCountrySheet: () -> Unit,
    onExcludedClick: () -> Unit,
    onDismissExcludedDialog: () -> Unit,
    onSaveExcludedApps: (Set<String>) -> Unit,
    onDismissBanner: () -> Unit,
) {
    val targetPalette = when (val phase = state.phase) {
        is ConnectionPhase.Connected -> CountryPalettes.forCountryCode(state.activeProfile?.countryCode)
        is ConnectionPhase.Connecting -> {
            val p = state.profiles.firstOrNull { it.storageId == phase.storageId }
            CountryPalettes.forCountryCode(p?.countryCode)
        }
        is ConnectionPhase.Disconnecting, ConnectionPhase.Idle -> CountryPalettes.Idle
    }

    val colorAnim = tween<Color>(durationMillis = 650, easing = FastOutSlowInEasing)
    val bgColor by animateColorAsState(targetPalette.background, colorAnim, label = "bg")
    val glowTop by animateColorAsState(targetPalette.glowTop, colorAnim, label = "glowTop")
    val glowSecondary by animateColorAsState(targetPalette.glowSecondary, colorAnim, label = "glowSec")
    val accent by animateColorAsState(targetPalette.accent, colorAnim, label = "accent")
    val accentDeep by animateColorAsState(targetPalette.accentDeep, colorAnim, label = "accentDeep")
    val cardActive by animateColorAsState(targetPalette.cardActive, colorAnim, label = "cardActive")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to glowTop.copy(alpha = 0.55f),
                        0.32f to glowSecondary.copy(alpha = 0.24f),
                        0.72f to Color.Transparent,
                    ),
                ),
            ),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                BottomActionBar(
                    busy = state.busy,
                    showImport = state.profiles.isNotEmpty(),
                    onImportClick = onImportClick,
                    onRefreshClick = onRefreshClick,
                )
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(innerPadding),
                contentPadding = PaddingValues(
                    start = VpnSpacing.Page,
                    end = VpnSpacing.Page,
                    top = innerPadding.calculateTopPadding() + VpnSpacing.Lg,
                    bottom = innerPadding.calculateBottomPadding() + VpnSpacing.Lg,
                ),
                verticalArrangement = Arrangement.spacedBy(VpnSpacing.Md),
            ) {
                item(key = "eyebrow") {
                    Text(
                        text = if (state.activeProfile != null) {
                            "WireGuard · ${state.activeProfile?.country?.ifEmpty { "Active tunnel" }}"
                        } else {
                            "WireGuard · Local switchboard"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = VpnColors.Faint,
                    )
                }

                item(key = "hero") {
                    HeroCard(
                        state = state,
                        palette = targetPalette,
                        accent = accent,
                        accentDeep = accentDeep,
                        cardActive = cardActive,
                        onQuickConnect = onConnectClick,
                        onDisconnect = onDisconnectClick,
                    )
                }

                item(key = "quick_controls") {
                    QuickControlRow(
                        globalDns = state.globalDns,
                        systemVpn = state.systemVpn,
                        blockIpv6 = state.blockIpv6,
                        privateDnsWarning = state.systemDns.isPrivateDnsOverriding,
                        excludedCount = state.excludedPackages.size,
                        accent = accent,
                        onDnsClick = onDnsClick,
                        onKillSwitchClick = onAlwaysOnClick,
                        onSplitTunnelClick = onExcludedClick,
                    )
                }

                item(key = "banners") {
                    Column(verticalArrangement = Arrangement.spacedBy(VpnSpacing.Sm)) {
                        AnimatedVisibility(visible = state.error != null) {
                            state.error?.let { msg ->
                                BannerCard(
                                    message = msg,
                                    background = VpnColors.ErrorBg,
                                    foreground = VpnColors.Error,
                                    onDismiss = onDismissBanner,
                                )
                            }
                        }
                        AnimatedVisibility(visible = state.statusNote != null && state.error == null) {
                            state.statusNote?.let { msg ->
                                BannerCard(
                                    message = msg,
                                    background = accentDeep,
                                    foreground = accent,
                                    actionLabel = if (state.needsReconnect && state.activeProfile != null && !state.busy) {
                                        "Reconnect"
                                    } else {
                                        null
                                    },
                                    onAction = onReconnectClick,
                                    onDismiss = onDismissBanner,
                                )
                            }
                        }
                    }
                }

                if (state.loading) {
                    item(key = "loading") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(VpnSpacing.Md),
                            modifier = Modifier.padding(vertical = VpnSpacing.Xl),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = accent,
                            )
                            Text(
                                text = "Reading encrypted profiles…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = VpnColors.Dim,
                            )
                        }
                    }
                } else if (state.profiles.isEmpty()) {
                    item(key = "empty") {
                        EmptyProfilesCard(accent = accent, onImportClick = onImportClick)
                    }
                    item(key = "specs") {
                        SpecsStrip()
                    }
                } else {
                    val groups = CountryGrouping.groupByCountry(state.profiles)
                    item(key = "section_label") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = VpnSpacing.Xs),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Countries · ${groups.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VpnColors.Faint,
                            )
                            TextButton(
                                onClick = onPingClick,
                                enabled = !state.pinging,
                            ) {
                                Text(
                                    text = if (state.pinging) "Pinging…" else "Ping",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                )
                            }
                        }
                    }
                    items(
                        items = groups,
                        key = { "country_${it.code}" },
                    ) { group ->
                        CountryGroupCard(
                            group = group,
                            activeProfile = state.activeProfile,
                            latenciesMs = state.latenciesMs,
                            busy = state.busy,
                            onOpenCountry = { onOpenCountry(group.code) },
                            onQuickConnect = onConnectClick,
                            onDisconnect = onDisconnectClick,
                        )
                    }
                }
            }
        }
    }

    state.editingProfile?.let { profile ->
        EditProfileDialog(
            profile = profile,
            globalDns = state.globalDns,
            onDismiss = onDismissEditor,
            onSave = { label, mtu, dns -> onSaveProfile(profile.storageId, label, mtu, dns) },
            onDelete = { onDeleteProfile(profile) },
        )
    }

    if (state.showDnsDialog) {
        DnsPickerDialog(
            currentGlobalDns = state.globalDns,
            onDismiss = onDismissDnsDialog,
            onSelect = onSelectGlobalDns,
        )
    }

    if (state.showAlwaysOnDialog) {
        AlwaysOnDialog(
            systemVpn = state.systemVpn,
            systemDns = state.systemDns,
            blockIpv6 = state.blockIpv6,
            autoFallback = state.autoFallback,
            leakReport = state.leakReport,
            runningLeakCheck = state.runningLeakCheck,
            accent = accent,
            onToggleBlockIpv6 = onToggleBlockIpv6,
            onToggleAutoFallback = onToggleAutoFallback,
            onRunLeakCheck = onRunLeakCheck,
            onDismiss = onDismissAlwaysOnDialog,
            onOpenVpnSettings = onOpenVpnSettings,
        )
    }

    if (state.showExcludedDialog) {
        ExcludedAppsDialog(
            apps = state.installedApps,
            loading = state.loadingApps,
            initialExcluded = state.excludedPackages,
            lockdownEnabled = state.systemVpn.known && state.systemVpn.lockdown,
            isConnected = state.activeProfile != null,
            accent = accent,
            appsProvider = appsProvider,
            onDismiss = onDismissExcludedDialog,
            onSave = onSaveExcludedApps,
        )
    }

    state.selectedCountryCode?.let { code ->
        val group = CountryGrouping.groupByCountry(state.profiles).firstOrNull { it.code == code }
        if (group != null) {
            CountryServersSheet(
                group = group,
                state = state,
                onDismiss = onDismissCountrySheet,
                onConnect = onConnectClick,
                onDisconnect = onDisconnectClick,
                onEdit = onEditClick,
            )
        }
    }
}
