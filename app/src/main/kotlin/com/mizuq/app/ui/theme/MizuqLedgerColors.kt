package com.mizuq.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared 4/8dp layout rhythm and shape tokens for the Modular Bento Dashboard. */
object MizuqSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val section = 28.dp
    val gutter = 18.dp
    val cardRadius = 22.dp
    val innerRadius = 14.dp
    val badgeRadius = 12.dp
    val pillRadius = 32.dp
    val rowHeight = 58.dp
    val bottomClearance = 116.dp
}

val MizuqCardShape = RoundedCornerShape(MizuqSpacing.cardRadius)
val MizuqInnerShape = RoundedCornerShape(MizuqSpacing.innerRadius)
val MizuqBadgeShape = RoundedCornerShape(MizuqSpacing.badgeRadius)

/** Semantic editorial accents: Jade (income), Vermilion (expense), Amber Gold (cycles & highlights). */
data class MizuqLedgerColors(
    val income: Color,
    val expense: Color,
    val accent: Color,
    val warning: Color,
    val hairline: Color,
)

private val DarkLedgerColors =
    MizuqLedgerColors(
        income = Color(0xFF2DD4A0),
        expense = Color(0xFFF45B69),
        accent = Color(0xFFEAB308),
        warning = Color(0xFFF59E0B),
        hairline = Color(0xFF1F242D),
    )

/** Persisted appearance preference stored under `SettingsKeys.THEME_MODE`. */
enum class MizuqThemeMode(
    val storedValue: String,
    val label: String,
) {
    SYSTEM("system", "System"),
    LIGHT("light", "Paper"),
    DARK("dark", "Dark"),
    ;

    companion object {
        fun fromStored(value: String?): MizuqThemeMode =
            entries.firstOrNull { it.storedValue.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

private val LightLedgerColors =
    MizuqLedgerColors(
        income = Color(0xFF0F6A4A),
        expense = Color(0xFFB3263A),
        accent = Color(0xFFA16207),
        warning = Color(0xFFB45309),
        hairline = Color(0xFFDDD2B5),
    )

val LocalMizuqLedgerColors = staticCompositionLocalOf { DarkLedgerColors }
val LocalMizuqIsDarkTheme = staticCompositionLocalOf { true }

private val MizuqDarkColorScheme =
    darkColorScheme(
        primary = Color(0xFFF4F1EA),
        onPrimary = Color(0xFF090A0C),
        primaryContainer = Color(0xFF232832),
        onPrimaryContainer = Color(0xFFF4F1EA),
        secondary = Color(0xFFCBD5E1),
        onSecondary = Color(0xFF0A0C10),
        secondaryContainer = Color(0xFF232832),
        onSecondaryContainer = Color(0xFFF4F1EA),
        background = Color(0xFF000000),
        onBackground = Color(0xFFF4F1EA),
        surface = Color(0xFF0C0E11),
        onSurface = Color(0xFFF4F1EA),
        surfaceVariant = Color(0xFF13161B),
        onSurfaceVariant = Color(0xFF9DA5B2),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0C0E11),
        surfaceContainer = Color(0xFF13161B),
        surfaceContainerHigh = Color(0xFF1A1E25),
        surfaceContainerHighest = Color(0xFF232832),
        outline = Color(0xFF242934),
        outlineVariant = Color(0xFF1F242D),
    )

private val MizuqLightColorScheme =
    lightColorScheme(
        primary = Color(0xFF1C1914),
        onPrimary = Color(0xFFFAF5E8),
        primaryContainer = Color(0xFFE1D6B8),
        onPrimaryContainer = Color(0xFF1C1914),
        secondary = Color(0xFF544B3A),
        onSecondary = Color(0xFFFAF5E8),
        secondaryContainer = Color(0xFFE1D6B8),
        onSecondaryContainer = Color(0xFF1C1914),
        background = Color(0xFFF5EFE0),
        onBackground = Color(0xFF1C1914),
        surface = Color(0xFFFCF8EC),
        onSurface = Color(0xFF1C1914),
        surfaceVariant = Color(0xFFEBE3CC),
        onSurfaceVariant = Color(0xFF5C5342),
        surfaceContainerLowest = Color(0xFFFCF8EC),
        surfaceContainerLow = Color(0xFFF5EFE0),
        surfaceContainer = Color(0xFFEBE3CC),
        surfaceContainerHigh = Color(0xFFE1D6B8),
        surfaceContainerHighest = Color(0xFFD6C9A5),
        outline = Color(0xFFD4C7A6),
        outlineVariant = Color(0xFFDDD2B5),
    )

private val MizuqTypography =
    Typography(
        displaySmall =
            TextStyle(
                fontSize = 36.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.8).sp,
                fontFeatureSettings = "tnum",
            ),
        headlineMedium =
            TextStyle(
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.5).sp,
                fontFeatureSettings = "tnum",
            ),
        headlineSmall =
            TextStyle(
                fontSize = 21.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
            ),
        titleMedium =
            TextStyle(
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.1).sp,
            ),
        bodyMedium =
            TextStyle(
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodySmall =
            TextStyle(
                fontSize = 12.sp,
                lineHeight = 16.sp,
            ),
        labelLarge =
            TextStyle(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
            ),
        labelSmall =
            TextStyle(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            ),
    )

/** High-contrast switch colors so off-state toggles stay clearly visible on both Paper and Dark cards. */
@Composable
fun mizuqSwitchColors(): SwitchColors {
    val isDark = LocalMizuqIsDarkTheme.current
    return if (isDark) {
        SwitchDefaults.colors(
            checkedThumbColor = Color(0xFF08090B),
            checkedTrackColor = Color(0xFFF4F4F5),
            checkedBorderColor = Color(0xFFF4F4F5),
            uncheckedThumbColor = Color(0xFFD4D8E0),
            uncheckedTrackColor = Color(0xFF22262E),
            uncheckedBorderColor = Color(0xFF6B7280),
        )
    } else {
        SwitchDefaults.colors(
            checkedThumbColor = Color(0xFFFAF6EA),
            checkedTrackColor = Color(0xFF1B1915),
            checkedBorderColor = Color(0xFF1B1915),
            uncheckedThumbColor = Color(0xFF4F4635),
            uncheckedTrackColor = Color(0xFFDED4B8),
            uncheckedBorderColor = Color(0xFF8C7F63),
        )
    }
}

/**
 * Monochrome Material 3 theme matching the white-on-black `水` brand identity.
 */
@Composable
fun MizuqTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) MizuqDarkColorScheme else MizuqLightColorScheme
    val ledgerColors = if (darkTheme) DarkLedgerColors else LightLedgerColors
    CompositionLocalProvider(
        LocalMizuqLedgerColors provides ledgerColors,
        LocalMizuqIsDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MizuqTypography,
            content = content,
        )
    }
}
