package io.github.workbydivyanshu.vpngui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.workbydivyanshu.vpngui.data.InstalledAppsProvider
import io.github.workbydivyanshu.vpngui.domain.InstalledApp
import io.github.workbydivyanshu.vpngui.ui.theme.VpnColors
import io.github.workbydivyanshu.vpngui.ui.theme.VpnSpacing
import java.util.Locale

@Composable
fun ExcludedAppsDialog(
    apps: List<InstalledApp>,
    loading: Boolean,
    initialExcluded: Set<String>,
    lockdownEnabled: Boolean,
    isConnected: Boolean,
    accent: Color,
    appsProvider: InstalledAppsProvider,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selected by remember(initialExcluded) { mutableStateOf(initialExcluded) }

    val filtered = remember(apps, query, selected) {
        val needle = query.trim().lowercase(Locale.ROOT)
        val matched = if (needle.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.label.lowercase(Locale.ROOT).contains(needle) ||
                    it.packageName.lowercase(Locale.ROOT).contains(needle)
            }
        }
        matched.sortedWith(
            compareByDescending<InstalledApp> { it.packageName in selected }
                .thenBy { it.label.lowercase(Locale.ROOT) },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VpnColors.Panel,
        titleContentColor = VpnColors.Text,
        textContentColor = VpnColors.Dim,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Exclude apps", style = MaterialTheme.typography.titleMedium)
                if (selected.isNotEmpty()) {
                    Text(
                        text = "${selected.size} bypassed",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(VpnSpacing.Sm)) {
                Text(
                    text = "Excluded apps bypass the VPN and use your normal connection directly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VpnColors.Dim,
                )
                if (lockdownEnabled) {
                    Surface(
                        color = VpnColors.ErrorBg,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = "Kill switch (Block without VPN) is active — Android overrides app exclusions until Lockdown is turned off.",
                            style = MaterialTheme.typography.labelSmall,
                            color = VpnColors.Error,
                            modifier = Modifier.padding(VpnSpacing.Sm),
                        )
                    }
                } else if (isConnected) {
                    Text(
                        text = "Reconnect after saving to apply changes.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VpnColors.Faint,
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search apps", color = VpnColors.Faint) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = VpnColors.Hairline,
                        focusedTextColor = VpnColors.Text,
                        unfocusedTextColor = VpnColors.Text,
                        cursorColor = accent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = accent,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 310.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            val isExcluded = app.packageName in selected
                            val iconBitmap = remember(app.packageName) {
                                appsProvider.loadIcon(app.packageName)?.toBitmap(72, 72)?.asImageBitmap()
                            }
                            Surface(
                                color = if (isExcluded) VpnColors.Card else Color.Transparent,
                                shape = MaterialTheme.shapes.small,
                                border = if (isExcluded) {
                                    BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected = if (isExcluded) {
                                            selected - app.packageName
                                        } else {
                                            selected + app.packageName
                                        }
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (iconBitmap != null) {
                                        Image(
                                            bitmap = iconBitmap,
                                            contentDescription = null,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    } else {
                                        Spacer(Modifier.size(28.dp))
                                    }
                                    Spacer(Modifier.width(VpnSpacing.Md))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = VpnColors.Text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VpnColors.Faint,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(VpnSpacing.Sm))
                                    Switch(
                                        checked = isExcluded,
                                        onCheckedChange = { checked ->
                                            selected = if (checked) {
                                                selected + app.packageName
                                            } else {
                                                selected - app.packageName
                                            }
                                        },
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
                    }
                }
            }
        },
        dismissButton = {
            Row {
                if (selected.isNotEmpty()) {
                    TextButton(
                        onClick = { selected = emptySet() },
                        colors = ButtonDefaults.textButtonColors(contentColor = VpnColors.Dim),
                    ) {
                        Text("Clear")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(contentColor = VpnColors.Dim),
                ) {
                    Text("Cancel")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selected) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = VpnColors.Text,
                    contentColor = VpnColors.Bg,
                ),
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Save")
            }
        },
    )
}
