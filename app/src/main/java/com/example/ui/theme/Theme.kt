package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class Mask53StatusColors(
    val connected: Color,
    val connectedSoft: Color,
    val connecting: Color,
    val connectingSoft: Color,
    val protocolAccent: Color,
    val protocolAccentSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val elevatedSurface: Color,
    val dimText: Color,
)

private val DarkStatusColors = Mask53StatusColors(
    connected = ShieldEmerald,
    connectedSoft = ShieldEmeraldSoft,
    connecting = ConnectingAmber,
    connectingSoft = ConnectingAmberSoft,
    protocolAccent = ProtocolCyan,
    protocolAccentSoft = ProtocolCyanSoft,
    danger = ErrorCoral,
    dangerSoft = ErrorCoralSoft,
    elevatedSurface = ObsidianElevated,
    dimText = SlateDim,
)

private val LightStatusColors = Mask53StatusColors(
    connected = ShieldEmeraldLight,
    connectedSoft = Color(0xFFD6F4E7),
    connecting = Color(0xFFB45309),
    connectingSoft = Color(0xFFFEF3C7),
    protocolAccent = Color(0xFF0284C7),
    protocolAccentSoft = Color(0xFFE0F2FE),
    danger = Color(0xFFDC2626),
    dangerSoft = Color(0xFFFEE2E2),
    elevatedSurface = Color(0xFFEDF2F7),
    dimText = Color(0xFF64748B),
)

val LocalMask53Colors = staticCompositionLocalOf { DarkStatusColors }

private val DarkColorScheme = darkColorScheme(
    primary = ShieldEmerald,
    onPrimary = ObsidianBg,
    primaryContainer = ShieldEmeraldSoft,
    onPrimaryContainer = ShieldEmerald,
    secondary = ProtocolCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = ProtocolCyanSoft,
    onSecondaryContainer = ProtocolCyan,
    tertiary = ShieldTeal,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = CrispWhite,
    surface = ObsidianSurface,
    onSurface = CrispWhite,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = Color(0xFF253547),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = ErrorCoralSoft,
    onErrorContainer = ErrorCoral,
)

private val LightColorScheme = lightColorScheme(
    primary = ShieldEmeraldLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F4E7),
    onPrimaryContainer = Color(0xFF004D30),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0369A1),
    background = LightBg,
    onBackground = LightOnBg,
    surface = LightSurface,
    onSurface = LightOnBg,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightMuted,
    outline = LightOutline,
    outlineVariant = Color(0xFFDFE7F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
)

val Mask53Shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun Mask53Theme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val statusColors = if (darkTheme) DarkStatusColors else LightStatusColors

    CompositionLocalProvider(LocalMask53Colors provides statusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Mask53Typography,
            shapes = Mask53Shapes,
            content = content,
        )
    }
}

object Mask53ThemeTokens {
    val status: Mask53StatusColors
        @Composable get() = LocalMask53Colors.current
}
