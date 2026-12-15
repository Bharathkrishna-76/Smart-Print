package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = CobaltInk,
    onPrimary = Color.White,
    primaryContainer = CobaltInkContainer,
    onPrimaryContainer = OnCobaltInkContainer,
    secondary = VermilionCoral,
    onSecondary = Color.White,
    secondaryContainer = VermilionContainer,
    onSecondaryContainer = OnVermilionContainer,
    tertiary = EmeraldReady,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = OnEmeraldContainer,
    background = PaperSurface,
    onBackground = InkPrimary,
    surface = PaperCard,
    onSurface = InkPrimary,
    surfaceVariant = PaperVariant,
    onSurfaceVariant = InkSecondary,
    outline = PaperOutline,
    outlineVariant = Color(0xFFE7E2D8),
    error = VermilionCoral,
    onError = Color.White,
    errorContainer = VermilionContainer,
    onErrorContainer = OnVermilionContainer
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkCobalt,
    onPrimary = Color(0xFF061B44),
    primaryContainer = DarkCobaltContainer,
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = DarkCoral,
    onSecondary = Color(0xFF421004),
    secondaryContainer = DarkCoralContainer,
    onSecondaryContainer = Color(0xFFFFDAD2),
    tertiary = DarkEmerald,
    onTertiary = Color(0xFF032D1E),
    tertiaryContainer = DarkEmeraldContainer,
    onTertiaryContainer = Color(0xFFC2F7E2),
    background = DarkPressBg,
    onBackground = DarkInkPrimary,
    surface = DarkPressCard,
    onSurface = DarkInkPrimary,
    surfaceVariant = DarkPressVariant,
    onSurfaceVariant = DarkInkSecondary,
    outline = DarkPressOutline,
    outlineVariant = Color(0xFF273042),
    error = DarkCoral,
    onError = Color(0xFF421004)
)

val PrintDeskShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PrintDeskTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = PrintDeskShapes,
        content = content
    )
}
