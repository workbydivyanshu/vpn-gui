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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.workbydivyanshu.vpngui.domain.DnsPreset
import io.github.workbydivyanshu.vpngui.domain.DnsPresets
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing

@Composable
fun DnsPickerDialog(
    currentGlobalDns: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    val selectedPreset = remember(currentGlobalDns) { DnsPresets.presetForServers(currentGlobalDns) }
    var customText by remember(currentGlobalDns) {
        mutableStateOf(
            if (selectedPreset == null) currentGlobalDns.orEmpty() else "",
        )
    }
    var customError by remember { mutableStateOf<String?>(null) }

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
            Text("Default tunnel DNS", style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(VpnSpacing.Sm),
            ) {
                Text(
                    text = "Applies to every tunnel without its own DNS override.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VpnColors.Dim,
                )
                Spacer(Modifier.height(VpnSpacing.Xs))
                DnsPresets.ALL.forEach { preset ->
                    DnsPresetRow(
                        preset = preset,
                        selected = selectedPreset?.id == preset.id,
                        onClick = { onSelect(preset.servers.ifEmpty { null }) },
                    )
                }
                Spacer(Modifier.height(VpnSpacing.Xs))
                OutlinedTextField(
                    value = customText,
                    onValueChange = {
                        customText = it
                        customError = null
                    },
                    label = { Text("Custom DNS") },
                    placeholder = { Text("1.1.1.1, 9.9.9.9", color = VpnColors.Faint) },
                    isError = customError != null,
                    supportingText = {
                        Text(
                            text = customError ?: "Comma-separated IPv4 or IPv6 addresses",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (customError != null) VpnColors.Error else VpnColors.Faint,
                        )
                    },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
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
                onClick = {
                    val trimmed = customText.trim()
                    if (trimmed.isEmpty()) {
                        onDismiss()
                    } else if (DnsPresets.isValidDnsList(trimmed)) {
                        onSelect(DnsPresets.normalizeDnsList(trimmed))
                    } else {
                        customError = "Invalid IP address list"
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = VpnColors.Text,
                    contentColor = VpnColors.Bg,
                ),
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Use custom")
            }
        },
    )
}

@Composable
private fun DnsPresetRow(
    preset: DnsPreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) VpnColors.CardActive else VpnColors.Card,
        shape = MaterialTheme.shapes.small,
        border = if (selected) {
            BorderStroke(1.2.dp, VpnColors.Accent)
        } else {
            BorderStroke(1.dp, VpnColors.Hairline)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = VpnSpacing.Md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(color = if (selected) VpnColors.Accent else VpnColors.Faint, sizeDp = 8f)
            Spacer(Modifier.width(VpnSpacing.Md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = VpnColors.Text,
                )
                if (preset.servers.isNotEmpty()) {
                    Text(
                        text = preset.servers,
                        style = MaterialTheme.typography.labelSmall,
                        color = VpnColors.Accent,
                    )
                }
                Text(
                    text = preset.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = VpnColors.Dim,
                )
            }
        }
    }
}
