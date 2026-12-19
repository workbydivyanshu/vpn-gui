package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.DnsPresets
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
internal fun QuickControlRow(
    globalDns: String?,
    systemVpn: SystemVpnState,
    blockIpv6: Boolean,
    privateDnsWarning: Boolean,
    excludedCount: Int,
    accent: Color,
    onDnsClick: () -> Unit,
    onKillSwitchClick: () -> Unit,
    onSplitTunnelClick: () -> Unit,
) {
    val dnsValue = DnsPresets.shortDisplayName(globalDns)
    val dnsHighlighted = !globalDns.isNullOrBlank()
    val killValue = when {
        systemVpn.known && systemVpn.lockdown -> "Locked"
        systemVpn.known && systemVpn.alwaysOn -> "Always-on"
        privateDnsWarning -> "Check DNS"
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
            warning = privateDnsWarning,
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
    warning: Boolean = false,
) {
    val borderColor = when {
        warning -> VpnColors.Error.copy(alpha = 0.65f)
        highlighted -> accent.copy(alpha = 0.45f)
        else -> VpnColors.Hairline
    }
    val valueColor = when {
        warning -> VpnColors.Error
        highlighted -> accent
        else -> VpnColors.Text
    }
    Surface(
        color = Color(0xCC161A18),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, borderColor),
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
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
