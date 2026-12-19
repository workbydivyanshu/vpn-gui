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
import io.github.workbydivyanshu.vpngui.domain.DnsPresets
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
internal fun QuickControlRow(
    globalDns: String?,
    systemVpn: SystemVpnState,
    blockIpv6: Boolean,
    excludedCount: Int,
    accent: Color,
    onDnsClick: () -> Unit,
    onKillSwitchClick: () -> Unit,
    onSplitTunnelClick: () -> Unit,
) {
    val dnsValue = if (globalDns.isNullOrBlank()) "Default" else DnsPresets.displayName(globalDns)
    val dnsHighlighted = !globalDns.isNullOrBlank()
    val killValue = when {
        systemVpn.known && systemVpn.lockdown -> "Locked"
        systemVpn.known && systemVpn.alwaysOn -> "Always-on"
        blockIpv6 -> "IPv6 off"
        else -> "Setup"
    }
    val killHighlighted = blockIpv6 || (systemVpn.known && (systemVpn.lockdown || systemVpn.alwaysOn))
    val splitValue = if (excludedCount == 0) "All apps" else "$excludedCount excl."
    val splitHighlighted = excludedCount > 0

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(VpnSpacing.Sm),
    ) {
        QuickTile(
            label = "DNS",
            value = dnsValue,
            highlighted = dnsHighlighted,
            accent = accent,
            onClick = onDnsClick,
            modifier = Modifier.weight(1f),
        )
        QuickTile(
            label = "Privacy",
            value = killValue,
            highlighted = killHighlighted,
            accent = accent,
            onClick = onKillSwitchClick,
            modifier = Modifier.weight(1f),
        )
        QuickTile(
            label = "Split tunnel",
            value = splitValue,
            highlighted = splitHighlighted,
            accent = accent,
            onClick = onSplitTunnelClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickTile(
    label: String,
    value: String,
    highlighted: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color(0xCC161A18),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) accent.copy(alpha = 0.45f) else VpnColors.Hairline,
        ),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = VpnSpacing.Md, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = VpnColors.Faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = if (highlighted) accent else VpnColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun EmptyProfilesCard(accent: Color, onImportClick: () -> Unit) {
    Surface(
        color = VpnColors.Card,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, VpnColors.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = VpnSpacing.Xs),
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
                    color = accent,
                    radius = radius,
                    center = center,
                    style = Stroke(width = strokeWidth),
                )
                drawCircle(
                    color = accent,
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
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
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
            modifier = Modifier.padding(horizontal = VpnSpacing.Lg, vertical = 10.dp),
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
            if (actionLabel != null && onAction != null) {
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VpnColors.Text,
                        contentColor = VpnColors.Bg,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelSmall)
                }
            } else {
                Text(
                    text = "Dismiss",
                    style = MaterialTheme.typography.labelSmall,
                    color = foreground.copy(alpha = 0.8f),
                )
            }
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
    Column(modifier = Modifier.background(Color(0xFF121614))) {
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
