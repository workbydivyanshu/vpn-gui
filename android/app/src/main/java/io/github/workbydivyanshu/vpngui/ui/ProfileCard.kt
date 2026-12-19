package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.R
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import io.github.workbydivyanshu.vpngui.ui.theme.CountryPalettes
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
internal fun ProfileCard(
    profile: VpnProfile,
    isActive: Boolean,
    hasAnyActive: Boolean,
    busy: Boolean,
    isTransitioning: Boolean,
    latencyMs: Int?,
    hasLatencyResult: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onEdit: () -> Unit,
) {
    val countryPalette = CountryPalettes.forCountryCode(profile.countryCode)
    val bg = if (isActive) countryPalette.cardActive else VpnColors.Card
    val border = if (isActive) {
        BorderStroke(1.2.dp, countryPalette.accent)
    } else {
        BorderStroke(1.dp, VpnColors.Hairline)
    }
    val metaParts = buildList {
        add(profile.tunnelName)
        if (hasLatencyResult) {
            add(latencyMs?.let { "$it ms" } ?: "timeout")
        }
        profile.effectiveMtu?.let { add("MTU $it") }
        profile.dnsOverride?.takeIf { it.isNotBlank() }?.let { add("DNS") }
    }

    Surface(
        color = bg,
        shape = MaterialTheme.shapes.medium,
        border = border,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = VpnSpacing.Md,
                    top = VpnSpacing.Md,
                    bottom = VpnSpacing.Md,
                    end = VpnSpacing.Xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CountryBadge(
                code = profile.countryCode,
                active = isActive,
                accent = countryPalette.accent,
                accentDeep = countryPalette.accentDeep,
            )
            Spacer(Modifier.width(VpnSpacing.Md))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = !busy, onClick = onEdit),
            ) {
                Text(
                    text = profile.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = VpnColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = buildList {
                            add(profile.tunnelName)
                            profile.effectiveMtu?.let { add("MTU $it") }
                            profile.dnsOverride?.takeIf { it.isNotBlank() }?.let { add("DNS") }
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) countryPalette.accent.copy(alpha = 0.85f) else VpnColors.Dim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasLatencyResult) {
                        val rttColor = when {
                            latencyMs == null -> VpnColors.Faint
                            latencyMs < 60 -> Color(0xFF3DDC97)
                            latencyMs < 150 -> Color(0xFFE5B14A)
                            else -> VpnColors.Error
                        }
                        Text(
                            text = latencyMs?.let { "$it ms" } ?: "—",
                            style = MaterialTheme.typography.labelSmall,
                            color = rttColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            Spacer(Modifier.width(VpnSpacing.Sm))
            if (isTransitioning) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = countryPalette.accent,
                    )
                }
            } else if (isActive) {
                Button(
                    onClick = onDisconnect,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VpnColors.BtnTonal,
                        contentColor = VpnColors.Text,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Off", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Button(
                    onClick = onConnect,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VpnColors.Text,
                        contentColor = VpnColors.Bg,
                        disabledContainerColor = VpnColors.BtnTonal,
                        disabledContentColor = VpnColors.Faint,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = if (hasAnyActive) "Switch" else "Connect",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            IconButton(
                onClick = onEdit,
                enabled = !busy,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert),
                    contentDescription = "Edit ${profile.label}",
                    tint = VpnColors.Dim,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
