package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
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
data class YouxinExtendedColors(
    val headerStart: Color,
    val headerMid: Color,
    val headerEnd: Color,
    val cardBorder: Color,
    val routeSurface: Color,
    val pendingText: Color,
    val pendingBg: Color,
    val pendingDot: Color,
    val preparingText: Color,
    val preparingBg: Color,
    val preparingDot: Color,
    val shippedText: Color,
    val shippedBg: Color,
    val shippedDot: Color,
    val priceAccent: Color,
    val senderBadgeBg: Color,
    val senderBadgeText: Color,
    val receiverBadgeBg: Color,
    val receiverBadgeText: Color,
    val highlightCheckDigit: Color,
    val mutedText: Color
)

private val LightExtendedColors = YouxinExtendedColors(
    headerStart = PostalNavyDeep,
    headerMid = PostalIndigoMid,
    headerEnd = PostalRoyalBlue,
    cardBorder = LightBorder,
    routeSurface = LightSurfaceSubtle,
    pendingText = PendingAmberText,
    pendingBg = PendingAmberBg,
    pendingDot = PendingAmberDot,
    preparingText = PreparingSkyText,
    preparingBg = PreparingSkyBg,
    preparingDot = PreparingSkyDot,
    shippedText = ShippedEmeraldText,
    shippedBg = ShippedEmeraldBg,
    shippedDot = ShippedEmeraldDot,
    priceAccent = PriceCrimsonLight,
    senderBadgeBg = SenderBadgeBgLight,
    senderBadgeText = SenderBadgeTextLight,
    receiverBadgeBg = ReceiverBadgeBgLight,
    receiverBadgeText = ReceiverBadgeTextLight,
    highlightCheckDigit = HighlightRedLight,
    mutedText = LightTextMuted
)

private val DarkExtendedColors = YouxinExtendedColors(
    headerStart = Color(0xFF071530),
    headerMid = Color(0xFF102A63),
    headerEnd = Color(0xFF1D4ED8),
    cardBorder = DarkBorder,
    routeSurface = DarkSurfaceSubtle,
    pendingText = PendingAmberDarkText,
    pendingBg = PendingAmberDarkBg,
    pendingDot = PendingAmberDot,
    preparingText = PreparingSkyDarkText,
    preparingBg = PreparingSkyDarkBg,
    preparingDot = PreparingSkyDot,
    shippedText = ShippedEmeraldDarkText,
    shippedBg = ShippedEmeraldDarkBg,
    shippedDot = ShippedEmeraldDot,
    priceAccent = PriceCrimsonDark,
    senderBadgeBg = SenderBadgeBgDark,
    senderBadgeText = SenderBadgeTextDark,
    receiverBadgeBg = ReceiverBadgeBgDark,
    receiverBadgeText = ReceiverBadgeTextDark,
    highlightCheckDigit = HighlightRedDark,
    mutedText = DarkTextMuted
)

val LocalYouxinColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = PostalRoyalBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = PostalNavyDeep,
    secondary = Color(0xFF0F766E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF064E3B),
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceSubtle,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = Color(0xFFD7E0EE),
    error = PriceCrimsonLight,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = PostalSkyAccent,
    onPrimary = Color(0xFF091A3B),
    primaryContainer = Color(0xFF1B3466),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF0F3D34),
    onSecondaryContainer = Color(0xFFA7F3D0),
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceSubtle,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    outlineVariant = Color(0xFF2D4066),
    error = PriceCrimsonDark,
    onError = Color(0xFF3B0909)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun YouxinOrdersTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalYouxinColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
