package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.SystemVpnState
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
fun AlwaysOnDialog(
    systemVpn: SystemVpnState,
    accent: Color,
    onDismiss: () -> Unit,
    onOpenVpnSettings: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VpnColors.Panel,
        titleContentColor = VpnColors.Text,
        textContentColor = VpnColors.Dim,
        title = {
            Text("Always-on & Kill switch", style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(VpnSpacing.Md)) {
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
                Text(
                    text = "Android enforces Always-on VPN and the Kill switch at the OS level so traffic cannot leak across restarts or drops.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VpnColors.Dim,
                )
                Column(verticalArrangement = Arrangement.spacedBy(VpnSpacing.Xs)) {
                    Text(
                        text = "1. Open VPN settings below and tap the gear next to VPN.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VpnColors.Text,
                    )
                    Text(
                        text = "2. Enable Always-on VPN, and optionally Block connections without VPN.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VpnColors.Text,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Note: when Block without VPN is on, Android overrides app exclusions and routes or blocks all apps.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VpnColors.Faint,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = VpnColors.Dim),
            ) {
                Text("Close")
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenVpnSettings,
                colors = ButtonDefaults.buttonColors(
                    containerColor = VpnColors.Text,
                    contentColor = VpnColors.Bg,
                ),
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Open VPN settings")
            }
        },
    )
}

@Composable
private fun StatusRow(
    label: String,
    value: String,
    active: Boolean,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = VpnColors.Faint)
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) accent else VpnColors.Dim,
        )
    }
}
