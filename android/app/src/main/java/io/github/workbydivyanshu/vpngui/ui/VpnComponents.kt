package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.R
import io.github.workbydivyanshu.vpngui.domain.ConnectionPhase
import io.github.workbydivyanshu.vpngui.domain.ProfileNaming
import io.github.workbydivyanshu.vpngui.domain.TunnelReadout
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
internal fun StatusHeader(state: VpnUiState) {
    val (dotColor, title, subtitle) = when (val phase = state.phase) {
        is ConnectionPhase.Connected -> Triple(
            VpnColors.Accent,
            "Connected",
            state.activeProfile?.label ?: "Tunnel active",
        )
        is ConnectionPhase.Connecting -> {
            val target = state.profiles.firstOrNull { it.storageId == phase.storageId }
            Triple(
                VpnColors.Accent.copy(alpha = 0.7f),
                "Connecting…",
                target?.label ?: "Starting tunnel",
            )
        }
        is ConnectionPhase.Disconnecting -> Triple(
            VpnColors.Dim,
            "Disconnecting…",
            "Closing active tunnel",
        )
        ConnectionPhase.Idle -> Triple(
            VpnColors.Faint,
            "Not connected",
            if (state.profiles.isEmpty()) {
                "All tunnels down — import a WireGuard config below"
            } else {
                "All tunnels down — pick a profile below"
            },
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "WireGuard · Local tunnel",
            style = MaterialTheme.typography.labelSmall,
            color = VpnColors.Faint,
        )
        Spacer(Modifier.height(VpnSpacing.Sm))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VpnSpacing.Md),
        ) {
            StatusDot(color = dotColor, sizeDp = 10f)
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = VpnColors.Text,
            )
        }
        Spacer(Modifier.height(VpnSpacing.Xs))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = VpnColors.Dim,
        )
    }
}

@Composable
internal fun ReadoutStrip(readout: TunnelReadout) {
    Surface(
        color = VpnColors.Panel,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, VpnColors.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(VpnSpacing.Lg)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(VpnSpacing.Md),
            ) {
                MetricCell("Tunnel", readout.tunnelIp.ifEmpty { "—" }, Modifier.weight(1f))
                MetricCell("DNS", readout.dns.ifEmpty { "—" }, Modifier.weight(1f))
                Column(modifier = Modifier.weight(1.1f)) {
                    Text("Public", style = MaterialTheme.typography.labelSmall, color = VpnColors.Faint)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = readout.publicEndpoint?.ip ?: "—",
                        style = MaterialTheme.typography.labelMedium,
                        color = VpnColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    readout.publicEndpoint?.country?.takeIf { it.isNotBlank() }?.let { country ->
                        Text(
                            text = country,
                            style = MaterialTheme.typography.labelSmall,
                            color = VpnColors.Dim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(VpnSpacing.Md))
            HorizontalDivider(color = VpnColors.Hairline, thickness = 1.dp)
            Spacer(Modifier.height(VpnSpacing.Sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "RX ${ProfileNaming.formatBytes(readout.rxBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = VpnColors.Dim,
                )
                Text(
                    text = "TX ${ProfileNaming.formatBytes(readout.txBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = VpnColors.Dim,
                )
            }
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = VpnColors.Faint)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = VpnColors.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun EmptyProfilesCard(onImportClick: () -> Unit) {
    Surface(
        color = VpnColors.Card,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, VpnColors.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = VpnSpacing.Sm),
    ) {
        Column(
            modifier = Modifier.padding(VpnSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(VpnSpacing.Md),
        ) {
            Canvas(modifier = Modifier.size(40.dp)) {
                val strokeWidth = 3.dp.toPx()
                val radius = (size.minDimension - strokeWidth) / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    color = VpnColors.Accent,
                    radius = radius,
                    center = center,
                    style = Stroke(width = strokeWidth),
                )
                drawCircle(
                    color = VpnColors.Accent,
                    radius = size.minDimension * 0.14f,
                    center = center,
                )
            }
            Text(
                text = "No WireGuard profiles yet",
                style = MaterialTheme.typography.titleMedium,
                color = VpnColors.Text,
            )
            Text(
                text = "Import one or more provider .conf files. They are encrypted on this device with Android Keystore and never leave it.",
                style = MaterialTheme.typography.bodySmall,
                color = VpnColors.Dim,
            )
            Spacer(Modifier.height(VpnSpacing.Xs))
            Button(
                onClick = onImportClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = VpnColors.Text,
                    contentColor = VpnColors.Bg,
                ),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(VpnSpacing.Sm))
                Text("Import .conf", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun DnsSettingRow(
    globalDns: String?,
    onClick: () -> Unit,
) {
    val label = io.github.workbydivyanshu.vpngui.domain.DnsPresets.displayName(globalDns)
    val valueText = if (globalDns.isNullOrBlank()) label else "$label · $globalDns"
    Surface(
        color = VpnColors.Panel,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, VpnColors.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = VpnSpacing.Lg, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "DNS",
                style = MaterialTheme.typography.labelSmall,
                color = VpnColors.Faint,
            )
            Spacer(Modifier.width(VpnSpacing.Md))
            Text(
                text = "$valueText  ›",
                style = MaterialTheme.typography.labelSmall,
                color = if (globalDns.isNullOrBlank()) VpnColors.Dim else VpnColors.Accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

@Composable
internal fun SpecsStrip() {
    Surface(
        color = VpnColors.Panel,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, VpnColors.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(VpnSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(VpnSpacing.Sm),
        ) {
            SpecRow("Storage", "Android Keystore · AES-256-GCM")
            SpecRow("Backups", "Disabled (device-only)")
            SpecRow("Switching", "One active tunnel at a time")
            SpecRow("Permissions", "No storage access requested")
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = VpnColors.Faint)
        Text(value, style = MaterialTheme.typography.labelSmall, color = VpnColors.Dim)
    }
}

@Composable
internal fun BannerCard(
    message: String,
    background: Color,
    foreground: Color,
    onDismiss: () -> Unit,
) {
    Surface(
        color = background,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onDismiss),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = VpnSpacing.Lg, vertical = VpnSpacing.Md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = foreground,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(VpnSpacing.Sm))
            Text(
                text = "Dismiss",
                style = MaterialTheme.typography.labelSmall,
                color = foreground.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
internal fun BottomActionBar(
    busy: Boolean,
    showImport: Boolean,
    onImportClick: () -> Unit,
    onRefreshClick: () -> Unit,
) {
    Column(modifier = Modifier.background(VpnColors.Panel)) {
        HorizontalDivider(color = VpnColors.Hairline, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = VpnSpacing.Page, vertical = VpnSpacing.Md),
            horizontalArrangement = Arrangement.spacedBy(VpnSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showImport) {
                Button(
                    onClick = onImportClick,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VpnColors.BtnTonal,
                        contentColor = VpnColors.Text,
                    ),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(VpnSpacing.Sm))
                    Text("Import config", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Text(
                    text = "Local · No tracking · No bundled configs",
                    style = MaterialTheme.typography.labelSmall,
                    color = VpnColors.Faint,
                    modifier = Modifier.weight(1f),
                )
            }
            Button(
                onClick = onRefreshClick,
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = VpnColors.BtnTonal,
                    contentColor = VpnColors.Text,
                ),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.height(48.dp),
                contentPadding = PaddingValues(horizontal = VpnSpacing.Lg),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = "Refresh",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun StatusDot(color: Color, sizeDp: Float) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(color),
    )
}
