package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.CountryGroup
import io.github.workbydivyanshu.vpngui.domain.CountryGrouping
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import io.github.workbydivyanshu.vpngui.ui.theme.CountryPalettes
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
internal fun CountryGroupCard(
    group: CountryGroup,
    activeProfile: VpnProfile?,
    latenciesMs: Map<String, Int?>,
    busy: Boolean,
    onOpenCountry: () -> Unit,
    onQuickConnect: (VpnProfile) -> Unit,
    onDisconnect: () -> Unit,
) {
    val palette = CountryPalettes.forCountryCode(group.code)
    val activeInGroup = activeProfile?.takeIf { it.countryCode == group.code }
    val isActive = activeInGroup != null
    val bestMs = CountryGrouping.bestLatencyMs(group, latenciesMs)
    val serverWord = if (group.profiles.size == 1) "1 server" else "${group.profiles.size} servers"
    val meta = buildList {
        if (isActive) {
            add("Active · ${activeInGroup.label}")
        } else {
            add(serverWord)
            if (bestMs != null) add("best $bestMs ms")
        }
    }.joinToString(" · ")

    Surface(
        color = if (isActive) palette.cardActive else VpnColors.Card,
        shape = RoundedCornerShape(18.dp),
        border = if (isActive) {
            BorderStroke(1.25.dp, palette.accent)
        } else {
            BorderStroke(1.dp, VpnColors.Hairline)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenCountry),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            palette.glowTop.copy(alpha = if (isActive) 0.42f else 0.16f),
                            Color.Transparent,
                        ),
                    ),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VpnSpacing.Lg, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CountryBadge(
                    code = group.code,
                    active = isActive,
                    accent = palette.accent,
                    accentDeep = palette.accentDeep,
                )
                Spacer(Modifier.width(VpnSpacing.Md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = VpnColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) palette.accent else VpnColors.Dim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(VpnSpacing.Sm))
                if (isActive) {
                    Button(
                        onClick = onDisconnect,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VpnColors.BtnTonal,
                            contentColor = VpnColors.Text,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text("Off", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Button(
                        onClick = { onQuickConnect(CountryGrouping.fastestProfile(group, latenciesMs)) },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VpnColors.Text,
                            contentColor = VpnColors.Bg,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(if (activeProfile != null) "Switch" else "Connect", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.width(VpnSpacing.Sm))
                Text(
                    text = "›",
                    style = MaterialTheme.typography.titleMedium,
                    color = VpnColors.Faint,
                )
            }
        }
    }
}
