package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.ProfileNaming
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import io.github.workbydivyanshu.vpngui.ui.theme.CountryPalette
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
internal fun HeroCard(
    state: VpnUiState,
    palette: CountryPalette,
    accent: Color,
    accentDeep: Color,
    cardActive: Color,
    onQuickConnect: (VpnProfile) -> Unit,
    onDisconnect: () -> Unit,
) {
    val active = state.activeProfile
    val isConnected = state.phase is ConnectionPhase.Connected && active != null
    val isConnecting = state.phase is ConnectionPhase.Connecting
    val isDisconnecting = state.phase is ConnectionPhase.Disconnecting
    val quickTarget = state.quickConnectProfile

    val sweepAngle = if (isConnecting) {
        val transition = rememberInfiniteTransition(label = "connecting_arc")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "sweep",
        )
        value
    } else {
        0f
    }

    val statusText = when {
        isConnected && state.systemVpn.lockdown -> "Protected · Kill switch"
        isConnected -> "Protected"
        isConnecting -> "Connecting…"
        isDisconnecting -> "Disconnecting…"
        else -> "Standby"
    }

    val headline = when {
        isConnected -> active.label
        isConnecting -> {
            val targetId = (state.phase as ConnectionPhase.Connecting).storageId
            state.profiles.firstOrNull { it.storageId == targetId }?.label ?: "Connecting…"
        }
        isDisconnecting -> "Disconnecting…"
        else -> "Not connected"
    }

    val subtitle = when {
        isConnected -> {
            val country = active.country.ifEmpty { "WireGuard tunnel" }
            val endpointCountry = state.readout?.publicEndpoint?.country?.takeIf { it.isNotBlank() }
            endpointCountry?.let { "Routed through $it" } ?: "Connected · $country"
        }
        isConnecting -> "Negotiating handshake…"
        state.baselineEndpoint != null -> {
            val b = state.baselineEndpoint
            val loc = b.country.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            "Direct IP ${b.ip}$loc"
        }
        state.profiles.isEmpty() -> "Import a WireGuard config below"
        else -> "Tap a location or quick connect"
    }

    Surface(
        color = if (isConnected) cardActive else VpnColors.Card,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = if (isConnected) 1.2.dp else 1.dp,
            color = if (isConnected) accent.copy(alpha = 0.72f) else VpnColors.Hairline,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            if (isConnected) palette.glowTop.copy(alpha = 0.65f) else Color(0xFF1D2421).copy(alpha = 0.55f),
                            Color.Transparent,
                        ),
                        center = Offset(780f, 60f),
                        radius = 560f,
                    ),
                ),
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(20.dp)),
            ) {
                val cx = size.width * 0.86f
                val cy = size.height * 0.28f
                val ringColor = if (isConnected || isConnecting) accent else VpnColors.Faint
                drawCircle(
                    color = ringColor.copy(alpha = if (isConnected) 0.16f else 0.08f),
                    radius = 58.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawCircle(
                    color = ringColor.copy(alpha = if (isConnected) 0.10f else 0.05f),
                    radius = 96.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawCircle(
                    color = ringColor.copy(alpha = if (isConnected) 0.06f else 0.03f),
                    radius = 138.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
                if (isConnecting) {
                    val r = 58.dp.toPx()
                    drawArc(
                        color = accent.copy(alpha = 0.85f),
                        startAngle = sweepAngle,
                        sweepAngle = 78f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(VpnSpacing.Xl),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = if (isConnected) accentDeep else Color(0xFF212725),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StatusDot(
                                color = if (isConnected || isConnecting) accent else VpnColors.Faint,
                                sizeDp = 7f,
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isConnected) accent else VpnColors.Dim,
                            )
                        }
                    }
                    if (isConnected) {
                        CountryBadge(code = active.countryCode, active = true, accent = accent, accentDeep = accentDeep)
                    } else if (state.readout == null && quickTarget != null) {
                        Text(
                            text = "Last · ${quickTarget.countryCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = VpnColors.Faint,
                        )
                    }
                }

                Spacer(Modifier.height(VpnSpacing.Lg))
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineLarge,
                    color = VpnColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = VpnColors.Dim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val readout = state.readout
                if (isConnected && readout != null) {
                    Spacer(Modifier.height(VpnSpacing.Lg))
                    IpDiffBlock(readout = readout, accent = accent, accentDeep = accentDeep)
                    Spacer(Modifier.height(VpnSpacing.Md))
                    HorizontalDivider(color = VpnColors.Hairline, thickness = 1.dp)
                    Spacer(Modifier.height(VpnSpacing.Md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        HeroMetaCell("Tunnel", readout.tunnelIp.ifEmpty { "—" })
                        HeroMetaCell("MTU", readout.mtu?.toString() ?: "Auto")
                        HeroMetaCell("IPv6", if (readout.ipv6Blocked) "Blocked" else "On")
                        HeroMetaCell(
                            label = "Session",
                            value = ProfileNaming.formatDuration(
                                (state.nowMillis - readout.connectedSinceMillis).coerceAtLeast(0L),
                            ),
                        )
                    }
                    Spacer(Modifier.height(VpnSpacing.Sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "DNS ${readout.dns.ifEmpty { "—" }} · ${readout.dnsLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = VpnColors.Dim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(VpnSpacing.Sm))
                        Text(
                            text = "↓ ${ProfileNaming.formatBytes(readout.rxBytes)}  ↑ ${ProfileNaming.formatBytes(readout.txBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                    }
                    Spacer(Modifier.height(VpnSpacing.Lg))
                    Button(
                        onClick = onDisconnect,
                        enabled = !state.busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VpnColors.BtnTonal,
                            contentColor = VpnColors.Text,
                        ),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        Text("Disconnect", style = MaterialTheme.typography.labelLarge)
                    }
                } else if (quickTarget != null) {
                    Spacer(Modifier.height(VpnSpacing.Lg))
                    Button(
                        onClick = { onQuickConnect(quickTarget) },
                        enabled = !state.busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VpnColors.Text,
                            contentColor = VpnColors.Bg,
                        ),
                        contentPadding = PaddingValues(horizontal = VpnSpacing.Lg),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        Text(
                            text = "Quick connect · ${quickTarget.label}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IpDiffBlock(
    readout: io.github.workbydivyanshu.vpngui.domain.TunnelReadout,
    accent: Color,
    accentDeep: Color,
) {
    Surface(
        color = Color(0x660B0E0D),
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, VpnColors.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VpnSpacing.Md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Public IP", style = MaterialTheme.typography.labelSmall, color = VpnColors.Faint)
                Spacer(Modifier.height(2.dp))
                val after = readout.publicEndpoint?.ip ?: "Checking…"
                val before = readout.baselineEndpoint?.ip
                Text(
                    text = after,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (readout.ipChanged) accent else VpnColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (before != null && readout.ipChanged) {
                    Text(
                        text = "was $before",
                        style = MaterialTheme.typography.labelSmall,
                        color = VpnColors.Faint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (readout.ipChanged) {
                Spacer(Modifier.width(VpnSpacing.Sm))
                Surface(
                    color = accentDeep,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = "Changed",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMetaCell(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = VpnColors.Faint)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.labelMedium, color = VpnColors.Text)
    }
}

@Composable
internal fun CountryBadge(
    code: String,
    active: Boolean,
    accent: Color,
    accentDeep: Color,
) {
    Surface(
        color = if (active) accentDeep else Color(0xFF232826),
        shape = RoundedCornerShape(8.dp),
        border = if (active) BorderStroke(1.dp, accent.copy(alpha = 0.55f)) else null,
    ) {
        Text(
            text = code,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) accent else VpnColors.Dim,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
