package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.CheckStatus
import io.github.workbydivyanshu.vpngui.domain.LeakReport
import io.github.workbydivyanshu.vpngui.domain.SystemDnsStatus
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
fun AlwaysOnDialog(
    systemVpn: SystemVpnState,
    systemDns: SystemDnsStatus,
    blockIpv6: Boolean,
    autoFallback: Boolean,
    leakReport: LeakReport?,
    runningLeakCheck: Boolean,
    accent: Color,
    onToggleBlockIpv6: (Boolean) -> Unit,
    onToggleAutoFallback: (Boolean) -> Unit,
    onRunLeakCheck: () -> Unit,
    onDismiss: () -> Unit,
    onOpenVpnSettings: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VpnColors.Panel,
        titleContentColor = VpnColors.Text,
        textContentColor = VpnColors.Dim,
        title = {
            Text("Privacy & Kill switch", style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(VpnSpacing.Sm),
            ) {
                ToggleCard(
                    title = "Disable IPv6 (anti-leak)",
                    subtitle = "Strips IPv6 address & DNS, blackholes ::/0 in tunnel",
                    checked = blockIpv6,
                    accent = accent,
                    onCheckedChange = onToggleBlockIpv6,
                )
                ToggleCard(
                    title = "Auto-fallback",
                    subtitle = "Tries next location on connect error or stale handshake",
                    checked = autoFallback,
                    accent = accent,
                    onCheckedChange = onToggleAutoFallback,
                )
                if (systemDns.isPrivateDnsOverriding) {
                    Surface(
                        color = VpnColors.ErrorBg,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val host = systemDns.privateDnsHost ?: systemDns.privateDnsMode ?: "active"
                        Text(
                            text = "Private DNS ($host) is enabled in Android settings and may override tunnel DNS.",
                            style = MaterialTheme.typography.labelSmall,
                            color = VpnColors.Error,
                            modifier = Modifier.padding(VpnSpacing.Md),
                        )
                    }
                }
                OutlinedButton(
                    onClick = onRunLeakCheck,
                    enabled = !runningLeakCheck,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (runningLeakCheck) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                        Spacer(Modifier.width(VpnSpacing.Sm))
                        Text("Running leak check…")
                    } else {
                        Text("Run DNS & IPv6 leak check")
                    }
                }
                leakReport?.let { report ->
                    LeakReportCard(report = report, accent = accent)
                }
                Surface(
                    color = VpnColors.Card,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, VpnColors.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(VpnSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(VpnSpacing.Sm),
                    ) {
                        StatusRow(
                            label = "Always-on VPN",
                            value = when {
                                !systemVpn.known -> "Connect once to check"
                                systemVpn.alwaysOn -> "On"
                                else -> "Off"
                            },
                            active = systemVpn.known && systemVpn.alwaysOn,
                            accent = accent,
                        )
                        StatusRow(
                            label = "Block without VPN",
                            value = when {
                                !systemVpn.known -> "Connect once to check"
                                systemVpn.lockdown -> "On (Kill switch)"
                                else -> "Off"
                            },
                            active = systemVpn.known && systemVpn.lockdown,
                            accent = accent,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "OS-level Always-on & Kill switch live in Android VPN settings (tap the gear next to VPN). Lockdown overrides app exclusions.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VpnColors.Faint,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = VpnColors.Dim)) {
                Text("Close")
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenVpnSettings,
                colors = ButtonDefaults.buttonColors(containerColor = VpnColors.Text, contentColor = VpnColors.Bg),
                shape = MaterialTheme.shapes.small,
            ) {
                Text("VPN settings")
            }
        },
    )
}

@Composable
private fun ToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        color = VpnColors.Card,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, if (checked) accent.copy(alpha = 0.55f) else VpnColors.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = VpnSpacing.Md, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = VpnColors.Text)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = VpnColors.Dim)
            }
            Spacer(Modifier.width(VpnSpacing.Sm))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = VpnColors.Bg,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = VpnColors.Dim,
                    uncheckedTrackColor = VpnColors.BtnTonal,
                ),
            )
        }
    }
}

@Composable
private fun LeakReportCard(report: LeakReport, accent: Color) {
    Surface(
        color = VpnColors.Card,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, VpnColors.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(VpnSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            report.items.forEach { item ->
                val color = when (item.status) {
                    CheckStatus.PASS -> accent
                    CheckStatus.WARN -> Color(0xFFE5B14A)
                    CheckStatus.FAIL -> VpnColors.Error
                    CheckStatus.SKIP -> VpnColors.Faint
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.labelSmall, color = VpnColors.Text)
                        Text(item.detail, style = MaterialTheme.typography.labelSmall, color = VpnColors.Dim)
                    }
                    Spacer(Modifier.width(VpnSpacing.Sm))
                    Text(item.status.name, style = MaterialTheme.typography.labelSmall, color = color)
                }
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String, active: Boolean, accent: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = VpnColors.Faint)
        Text(value, style = MaterialTheme.typography.labelSmall, color = if (active) accent else VpnColors.Dim)
    }
}
