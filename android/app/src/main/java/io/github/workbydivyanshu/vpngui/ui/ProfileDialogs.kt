package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
fun EditProfileDialog(
    profile: VpnProfile,
    globalDns: String?,
    onDismiss: () -> Unit,
    onSave: (label: String, mtuText: String, dnsText: String) -> Unit,
    onDelete: () -> Unit,
) {
    var label by remember(profile.storageId) { mutableStateOf(profile.label) }
    var mtu by remember(profile.storageId) { mutableStateOf(profile.mtuOverride?.toString().orEmpty()) }
    var dns by remember(profile.storageId) { mutableStateOf(profile.dnsOverride.orEmpty()) }
    var confirmDelete by remember(profile.storageId) { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = VpnColors.Accent,
        unfocusedBorderColor = VpnColors.Hairline,
        focusedTextColor = VpnColors.Text,
        unfocusedTextColor = VpnColors.Text,
        focusedLabelColor = VpnColors.Accent,
        unfocusedLabelColor = VpnColors.Dim,
        cursorColor = VpnColors.Accent,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VpnColors.Panel,
        titleContentColor = VpnColors.Text,
        textContentColor = VpnColors.Dim,
        title = {
            Text(
                text = if (confirmDelete) "Remove profile?" else "Edit profile",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            if (confirmDelete) {
                Text(
                    text = "Deletes the encrypted copy of ${profile.label} from this device. Your original .conf file is untouched.",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(VpnSpacing.Md)) {
                    Text(
                        text = "${profile.id} · iface ${profile.tunnelName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VpnColors.Faint,
                    )
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Display label") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = mtu,
                        onValueChange = { next ->
                            if (next.all { it.isDigit() } && next.length <= 4) mtu = next
                        },
                        label = { Text("MTU override (optional)") },
                        placeholder = {
                            Text(
                                text = profile.configMtu?.toString() ?: "Default from config",
                                color = VpnColors.Faint,
                            )
                        },
                        supportingText = {
                            Text(
                                text = "Leave blank to use config MTU (try 1240 on restrictive networks)",
                                style = MaterialTheme.typography.bodySmall,
                                color = VpnColors.Faint,
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = dns,
                        onValueChange = { dns = it },
                        label = { Text("DNS override (optional)") },
                        placeholder = {
                            Text(
                                text = globalDns ?: profile.dns.ifEmpty { "Default from config" },
                                color = VpnColors.Faint,
                            )
                        },
                        supportingText = {
                            Text(
                                text = "Leave blank to inherit default DNS",
                                style = MaterialTheme.typography.bodySmall,
                                color = VpnColors.Faint,
                            )
                        },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(VpnSpacing.Xs))
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        border = BorderStroke(1.dp, VpnColors.Error.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = VpnColors.Error),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete profile")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (confirmDelete) confirmDelete = false else onDismiss() },
                colors = ButtonDefaults.textButtonColors(contentColor = VpnColors.Dim),
            ) {
                Text(if (confirmDelete) "Keep" else "Cancel")
            }
        },
        confirmButton = {
            if (confirmDelete) {
                Button(
                    onClick = onDelete,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VpnColors.Error,
                        contentColor = VpnColors.Bg,
                    ),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Delete")
                }
            } else {
                Row {
                    Button(
                        onClick = { onSave(label, mtu, dns) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VpnColors.Text,
                            contentColor = VpnColors.Bg,
                        ),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text("Save")
                    }
                }
            }
        },
    )
}
