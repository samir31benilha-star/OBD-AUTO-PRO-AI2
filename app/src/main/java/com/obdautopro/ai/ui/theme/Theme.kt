package com.obdautopro.ai.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ObdDarkColorScheme = darkColorScheme(
    primary = ObdColors.Primary,
    onPrimary = ObdColors.Background,
    primaryContainer = ObdColors.PrimaryContainer,
    onPrimaryContainer = ObdColors.Primary,
    secondary = ObdColors.Success,
    onSecondary = ObdColors.Background,
    secondaryContainer = ObdColors.SuccessContainer,
    onSecondaryContainer = ObdColors.Success,
    tertiary = ObdColors.Warning,
    onTertiary = ObdColors.Background,
    tertiaryContainer = ObdColors.WarningContainer,
    onTertiaryContainer = ObdColors.Warning,
    error = ObdColors.Danger,
    onError = ObdColors.TextPrimary,
    errorContainer = ObdColors.DangerContainer,
    onErrorContainer = ObdColors.Danger,
    background = ObdColors.Background,
    onBackground = ObdColors.TextPrimary,
    surface = ObdColors.CardSurface,
    onSurface = ObdColors.TextPrimary,
    surfaceVariant = ObdColors.CardElevated,
    onSurfaceVariant = ObdColors.TextSecondary,
    outline = ObdColors.CardBorder,
    outlineVariant = ObdColors.CardBorder
)

val ObdShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun ObdAutoProAiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ObdDarkColorScheme,
        typography = ObdTypography,
        shapes = ObdShapes,
        content = content
    )
}
