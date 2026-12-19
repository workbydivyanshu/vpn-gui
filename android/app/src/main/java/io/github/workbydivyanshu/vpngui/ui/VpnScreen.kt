package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
fun VpnScreen(
    state: VpnUiState,
    onImportClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onConnectClick: (VpnProfile) -> Unit,
    onDisconnectClick: () -> Unit,
    onEditClick: (VpnProfile) -> Unit,
    onDismissEditor: () -> Unit,
    onSaveProfile: (String, String, String, String) -> Unit,
    onDeleteProfile: (VpnProfile) -> Unit,
    onDnsClick: () -> Unit,
    onDismissDnsDialog: () -> Unit,
    onSelectGlobalDns: (String?) -> Unit,
    onDismissBanner: () -> Unit,
) {
    Scaffold(
        containerColor = VpnColors.Bg,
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
                top = innerPadding.calculateTopPadding() + VpnSpacing.Xl,
                bottom = innerPadding.calculateBottomPadding() + VpnSpacing.Lg,
            ),
            verticalArrangement = Arrangement.spacedBy(VpnSpacing.Md),
        ) {
            item(key = "header") {
                StatusHeader(state = state)
            }

            if (state.readout != null && state.activeProfile != null) {
                item(key = "readout") {
                    ReadoutStrip(readout = state.readout)
                }
            }

            item(key = "dns_row") {
                DnsSettingRow(
                    globalDns = state.globalDns,
                    onClick = onDnsClick,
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
                                background = VpnColors.AccentDeep,
                                foreground = VpnColors.Accent,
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
                            color = VpnColors.Accent,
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
                    EmptyProfilesCard(onImportClick = onImportClick)
                }
                item(key = "specs") {
                    SpecsStrip()
                }
            } else {
                item(key = "section_label") {
                    Text(
                        text = "Profiles · ${state.profiles.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VpnColors.Faint,
                        modifier = Modifier.padding(top = VpnSpacing.Xs),
                    )
                }
                items(
                    items = state.profiles,
                    key = { it.storageId },
                ) { profile ->
                    val isActive = state.activeProfile?.storageId == profile.storageId
                    val isTransitioning = when (val phase = state.phase) {
                        is ConnectionPhase.Connecting -> phase.storageId == profile.storageId
                        is ConnectionPhase.Disconnecting -> phase.storageId == profile.storageId
                        ConnectionPhase.Idle, is ConnectionPhase.Connected -> false
                    }
                    ProfileCard(
                        profile = profile,
                        isActive = isActive,
                        hasAnyActive = state.activeProfile != null,
                        busy = state.busy,
                        isTransitioning = isTransitioning,
                        onConnect = { onConnectClick(profile) },
                        onDisconnect = onDisconnectClick,
                        onEdit = { onEditClick(profile) },
                    )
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
}
