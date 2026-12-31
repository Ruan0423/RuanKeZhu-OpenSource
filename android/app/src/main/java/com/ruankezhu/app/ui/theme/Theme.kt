package com.ruankezhu.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val CardShape = RoundedCornerShape(26.dp)
val LargeTileShape = RoundedCornerShape(16.dp)
val InnerTileShape = RoundedCornerShape(12.dp)
val SmallTileShape = RoundedCornerShape(9.dp)
val InputShape = RoundedCornerShape(16.dp)
val PillShape = RoundedCornerShape(999.dp)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(9.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

private val LightColorScheme = lightColorScheme(
    primary = AppColors.Ink,
    onPrimary = Color.White,
    primaryContainer = AppColors.Tile,
    onPrimaryContainer = AppColors.Ink,
    secondary = AppColors.Jade,
    onSecondary = Color.White,
    secondaryContainer = AppColors.JadeWash,
    onSecondaryContainer = AppColors.Jade,
    tertiary = AppColors.Titanium,
    onTertiary = Color.White,
    background = AppColors.Air,
    onBackground = AppColors.Ink,
    surface = Color(0xEFFFFFFF),
    onSurface = AppColors.Ink,
    surfaceVariant = AppColors.Tile,
    onSurfaceVariant = AppColors.Titanium,
    surfaceTint = AppColors.Ink,
    outline = AppColors.Titanium2,
    outlineVariant = AppColors.Hair,
    error = AppColors.Ember,
    onError = Color.White,
    errorContainer = AppColors.EmberWash,
    onErrorContainer = AppColors.Ember
)

@Composable
fun RuankezhuTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
