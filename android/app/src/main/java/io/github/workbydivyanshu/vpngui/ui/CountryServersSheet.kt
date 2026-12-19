package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.CountryGroup
import io.github.workbydivyanshu.vpngui.domain.CountryGrouping
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import io.github.workbydivyanshu.vpngui.ui.theme.CountryPalettes
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CountryServersSheet(
    group: CountryGroup,
    state: VpnUiState,
    onDismiss: () -> Unit,
    onConnect: (VpnProfile) -> Unit,
    onDisconnect: () -> Unit,
    onEdit: (VpnProfile) -> Unit,
) {
    val palette = CountryPalettes.forCountryCode(group.code)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bestMs = CountryGrouping.bestLatencyMs(group, state.latenciesMs)
    val fastest = CountryGrouping.fastestProfile(group, state.latenciesMs)
    val activeInGroup = state.activeProfile?.countryCode == group.code

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VpnColors.Panel,
        contentColor = VpnColors.Text,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = palette.accent.copy(alpha = 0.5f))
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.glowTop.copy(alpha = 0.25f), Color.Transparent),
                    ),
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VpnSpacing.Page)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(VpnSpacing.Md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CountryBadge(
                    code = group.code,
                    active = activeInGroup,
                    accent = palette.accent,
                    accentDeep = palette.accentDeep,
                )
                Spacer(Modifier.width(VpnSpacing.Md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(group.name, style = MaterialTheme.typography.headlineLarge, color = VpnColors.Text)
                    val meta = buildList {
                        add(if (group.profiles.size == 1) "1 server" else "${group.profiles.size} servers")
                        if (bestMs != null) add("fastest $bestMs ms")
                    }.joinToString(" · ")
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = VpnColors.Dim)
                }
            }

            if (group.profiles.size > 1 && state.activeProfile?.storageId != fastest.storageId) {
                Button(
                    onClick = {
                        onConnect(fastest)
                        onDismiss()
                    },
                    enabled = !state.busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VpnColors.Text,
                        contentColor = VpnColors.Bg,
                    ),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                ) {
                    val text = if (bestMs != null) "Connect fastest · ${fastest.label} ($bestMs ms)" else "Connect ${fastest.label}"
                    Text(text, style = MaterialTheme.typography.labelLarge)
                }
            }

            group.profiles.forEach { profile ->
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
                    latencyMs = state.latenciesMs[profile.storageId],
                    hasLatencyResult = profile.storageId in state.latenciesMs,
                    onConnect = {
                        onConnect(profile)
                        onDismiss()
                    },
                    onDisconnect = onDisconnect,
                    onEdit = { onEdit(profile) },
                )
            }
            Spacer(Modifier.height(VpnSpacing.Lg))
        }
    }
}
