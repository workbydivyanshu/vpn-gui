package io.github.workbydivyanshu.vpngui.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val VpnDarkColorScheme = darkColorScheme(
    primary = VpnColors.Text,
    onPrimary = VpnColors.Bg,
    primaryContainer = VpnColors.AccentDeep,
    onPrimaryContainer = VpnColors.Accent,
    secondary = VpnColors.Accent,
    onSecondary = VpnColors.Bg,
    secondaryContainer = VpnColors.BtnTonal,
    onSecondaryContainer = VpnColors.Text,
    background = VpnColors.Bg,
    onBackground = VpnColors.Text,
    surface = VpnColors.Panel,
    onSurface = VpnColors.Text,
    surfaceVariant = VpnColors.Card,
    onSurfaceVariant = VpnColors.Dim,
    outline = VpnColors.Hairline,
    outlineVariant = VpnColors.Hairline,
    error = VpnColors.Error,
    onError = VpnColors.Bg,
    errorContainer = VpnColors.ErrorBg,
    onErrorContainer = VpnColors.Error,
)

@Composable
fun VpnGuiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VpnDarkColorScheme,
        typography = VpnTypography,
        shapes = VpnShapes,
        content = content,
    )
}
