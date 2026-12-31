package com.ruankezhu.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AppColors {
    val Air = Color(0xFFF3F4F6)
    val AirIce = Color(0xFFE4ECF4)
    val AirSilver = Color(0xFFF1EEEA)
    val AirMint = Color(0xFFE3F0EA)
    val SurfaceWhite = Color(0xE6FFFFFF)
    val Tile = Color(0xFFF4F4F6)
    val Ink = Color(0xFF111114)
    val Titanium = Color(0xFF63636A)
    val Titanium2 = Color(0xFF9C9CA3)
    val Hair = Color(0x12111114)
    val Jade = Color(0xFF1A9E6F)
    val JadeWash = Color(0x1F1A9E6F)
    val Ember = Color(0xFFD9480F)
    val EmberWash = Color(0x1FD9480F)
    val GlassFill = Color(0xB8FFFFFF)
    val InkGlass = Color(0xE0111114)
    val RimStart = Color(0xE6FFFFFF)
    val RimEnd = Color(0x33FFFFFF)
}

val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)

val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)

val Orange = Color(0xFFFCC307)

val Gold = Color(0xFFD4AF37)
val GoldDark = Color(0xFFFFD700)

val Silver = Color(0xFF8C8C8C)
val SilverDark = Color(0xFFE0E0E0)

val Bronze = Color(0xFFB3672B)
val BronzeDark = Color(0xFFE0A165)

@Composable
fun getGoldColor() = if (isSystemInDarkTheme()) GoldDark else Gold

@Composable
fun getSilverColor() = if (isSystemInDarkTheme()) SilverDark else Silver

@Composable
fun getBronzeColor() = if (isSystemInDarkTheme()) BronzeDark else Bronze

@Composable
fun getLowAttentionGrayColor() = if (isSystemInDarkTheme()) Color.DarkGray else Color.LightGray

@Composable
fun getHighAttentionGrayColor() = if (isSystemInDarkTheme()) Color.LightGray else Color.DarkGray
