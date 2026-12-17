package org.librebuds

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object DisplayTokens {
    val display = FontFamily(Font(R.font.doto))
    val label = FontFamily.Monospace
    val cardShape = RoundedCornerShape(20.dp)
    val stroke = androidx.compose.ui.unit.Dp.Hairline // One physical pixel at any density.
    val gutter = 16.dp
    val gap = 12.dp
    val heading = TextStyle(fontFamily = display, fontSize = 26.sp, lineHeight = 31.sp)
    val number = TextStyle(fontFamily = display, fontSize = 25.sp, lineHeight = 30.sp)
    val scaleNumber = TextStyle(fontFamily = display, fontSize = 15.sp, lineHeight = 19.sp)
    val small = TextStyle(fontFamily = label, fontSize = 12.sp, lineHeight = 17.sp)
}

@Composable internal fun Modifier.panel(): Modifier =
    border(DisplayTokens.stroke, MaterialTheme.colorScheme.outlineVariant, DisplayTokens.cardShape)

@Composable internal fun LibreTheme(content: @Composable () -> Unit) {
    val black = colorResource(R.color.surface)
    val ink = colorResource(R.color.ink)
    val muted = colorResource(R.color.muted)
    val accent = colorResource(R.color.primary)
    val scheme = darkColorScheme(
        primary = accent, onPrimary = black, primaryContainer = black, onPrimaryContainer = accent,
        secondary = accent, onSecondary = black, secondaryContainer = black, onSecondaryContainer = ink,
        tertiary = accent, onTertiary = black, tertiaryContainer = black, onTertiaryContainer = ink,
        background = black, onBackground = ink, surface = black, onSurface = ink,
        surfaceVariant = black, onSurfaceVariant = muted, surfaceTint = black,
        surfaceBright = black, surfaceDim = black, surfaceContainer = black,
        surfaceContainerLow = black, surfaceContainerLowest = black,
        surfaceContainerHigh = black, surfaceContainerHighest = black,
        outline = muted, outlineVariant = muted.copy(alpha = .57f),
        error = accent, onError = black, errorContainer = black, onErrorContainer = accent,
        inverseSurface = ink, inverseOnSurface = black, inversePrimary = accent, scrim = black,
    )
    val body = DisplayTokens.small.copy(fontSize = 14.sp, lineHeight = 20.sp)
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(
            displayLarge = DisplayTokens.heading, displayMedium = DisplayTokens.heading,
            displaySmall = DisplayTokens.heading, headlineLarge = DisplayTokens.heading,
            headlineMedium = DisplayTokens.heading, headlineSmall = DisplayTokens.heading,
            titleLarge = DisplayTokens.heading, titleMedium = DisplayTokens.heading,
            titleSmall = DisplayTokens.heading, bodyLarge = body, bodyMedium = body,
            bodySmall = DisplayTokens.small, labelLarge = DisplayTokens.small.copy(fontSize = 13.sp),
            labelMedium = DisplayTokens.small, labelSmall = DisplayTokens.small,
        ),
    ) {
        CompositionLocalProvider(LocalContentColor provides ink, content = content)
    }
}
