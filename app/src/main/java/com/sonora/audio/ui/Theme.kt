package com.sonora.audio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Sonora design tokens (spec Section 5).
 * Dark: bg #0B0B0F (pure black #000000 in OLED mode), surface #15151C,
 * elevated #1E1E28, accent #1ED760, text #FFFFFF / #A7A7B3.
 * Light: bg #F8F9FA, surface #FFFFFF, elevated #EEF0F4, text #111116 / #5A5A66.
 * [So.isDark]/[So.pureBlack] are snapshot state so theme flips recompose
 * instantly (the ReportBuddy lesson).
 */
object So {
    var isDark by mutableStateOf(true)
    var pureBlack by mutableStateOf(false)

    /** Accent picker (Phase 8): green / cyan / amber / violet / dynamic (Material You). */
    var accentName by mutableStateOf("green")
    var dynamicAccent: Color? by mutableStateOf(null)
    /** v1.1.9: retargeted — gates ONLY the Now Playing quality chip
     *  (list-row format badges were removed at the user's order). */
    var showFormatBadges by mutableStateOf(true)
    /** v1.1.21: user motion style, mirrored from SettingsStore. */
    var motionMode by mutableStateOf("smooth")
    /** v1.1.21: compact track-row density. */
    var compactLists by mutableStateOf(false)
    /** v1.1.21: mini-player progress bar visibility. */
    var miniPlayerProgress by mutableStateOf(true)
    /** v1.1.22: list/card artwork shape — "rounded", "square", or "circle". */
    var artworkShape by mutableStateOf("rounded")
    /** v1.1.22: suggestion-language chips visibility on Home. */
    var showLanguageChips by mutableStateOf(true)
    /** v1.1.22: playlist grid column count. */
    var gridColumns by mutableStateOf(2)
    /** v1.1.22: Recently played rail visibility on Home. */
    var showRecentOnHome by mutableStateOf(true)
    /** v1.1.22: Liked Songs rail visibility on Home. */
    var showLikedOnHome by mutableStateOf(true)
    /** v1.1.22: bottom-bar label visibility. */
    var showBottomLabels by mutableStateOf(true)
    /** v1.1.22: Offline songs rail visibility on Home. */
    var showOfflineOnHome by mutableStateOf(true)
    /** v1.1.23: Your playlists section visibility on Home. */
    var showYourPlaylistsOnHome by mutableStateOf(true)
    /** v1.1.23: Trending Songs rail visibility on Home. */
    var showTrendingOnHome by mutableStateOf(true)
    /** v1.1.23: Playlists by Mood visibility on Home. */
    var showMoodsOnHome by mutableStateOf(true)
    /** v1.1.23: recent searches visibility on Search. */
    var showRecentSearches by mutableStateOf(true)
    /** v1.1.23: artist name visibility in list rows. */
    var showArtistInLists by mutableStateOf(true)
    /** v1.1.23: duration visibility in list rows. */
    var showDurationInLists by mutableStateOf(true)
    /** v1.1.23: player action label visibility. */
    var showPlayerActionLabels by mutableStateOf(true)
    /** v1.1.23: artwork / mini-player swipe-to-skip enabled. */
    var artworkSwipeEnabled by mutableStateOf(true)
    /** v1.1.23: mini-player artwork visibility. */
    var showMiniPlayerArtwork by mutableStateOf(true)

    val Accent: Color
        get() = Color(
            com.sonora.audio.data.SonoraLogic.resolveAccentArgb(
                accentName,
                dynamicAccent?.let { (it.toArgb().toLong() and 0xFFFFFFFF) },
            ),
        )
    val Error: Color get() = Color(0xFFFF5252)

    val Background: Color get() = when {
        !isDark -> Color(0xFFF8F9FA)
        pureBlack -> Color(0xFF000000)
        else -> Color(0xFF0B0B0F)
    }
    val Surface: Color get() = if (isDark) {
        if (pureBlack) Color(0xFF0A0A0A) else Color(0xFF15151C)
    } else Color(0xFFFFFFFF)
    val Elevated: Color get() = if (isDark) Color(0xFF1E1E28) else Color(0xFFEEF0F4)
    val Text: Color get() = if (isDark) Color(0xFFFFFFFF) else Color(0xFF111116)
    val Muted: Color get() = if (isDark) Color(0xFFA7A7B3) else Color(0xFF5A5A66)
    val Border: Color get() = if (isDark) Color(0xFF2A2A35) else Color(0xFFDDE1E7)
    val OnAccent: Color get() = Color(0xFF06130A)
}

private val DarkColors = darkColorScheme(
    primary = Color(0xFF1ED760),
    onPrimary = Color(0xFF06130A),
    background = Color(0xFF0B0B0F),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF15151C),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1E1E28),
    onSurfaceVariant = Color(0xFFA7A7B3),
    outline = Color(0xFF2A2A35),
    error = Color(0xFFFF5252),
)

private val DarkOledColors = darkColorScheme(
    primary = Color(0xFF1ED760),
    onPrimary = Color(0xFF06130A),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF16161C),
    onSurfaceVariant = Color(0xFFA7A7B3),
    outline = Color(0xFF23232B),
    error = Color(0xFFFF5252),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF12A94B),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF111116),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111116),
    surfaceVariant = Color(0xFFEEF0F4),
    onSurfaceVariant = Color(0xFF5A5A66),
    outline = Color(0xFFDDE1E7),
    error = Color(0xFFD32F2F),
)

private val SonoraTypography = Typography(
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
    ),
)

/** v1.1.22: app typography in the user's chosen font family. */
private fun typographyFor(family: FontFamily): Typography = Typography(
    headlineSmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    bodySmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
    ),
)

@Composable
fun SonoraTheme(
    darkTheme: Boolean,
    pureBlack: Boolean = false,
    accentName: String = "green",
    fontFamilyMode: String = "sans",
    content: @Composable () -> Unit,
) {
    So.isDark = darkTheme
    So.pureBlack = pureBlack && darkTheme
    So.accentName = accentName
    val context = androidx.compose.ui.platform.LocalContext.current
    val dynamicScheme = if (accentName == "dynamic" && android.os.Build.VERSION.SDK_INT >= 31) {
        if (darkTheme) {
            androidx.compose.material3.dynamicDarkColorScheme(context)
        } else {
            androidx.compose.material3.dynamicLightColorScheme(context)
        }
    } else null
    So.dynamicAccent = dynamicScheme?.primary
    // v1.1.9 (UI-consistency sweep): the static schemes hardcode the
    // GREEN primary — every Material-default element (AlertDialog
    // buttons, text-field focus/cursor, progress indicators,
    // dropdowns, the nav indicator) rendered green whatever accent
    // the user picked (the "green buttons on amber" defect). The
    // static scheme is now re-based on the live So tokens, so
    // Material defaults follow the chosen accent in both themes.
    // The Material You dynamic scheme is left exactly as the
    // system provides it (its primary IS the dynamic accent).
    val baseScheme = dynamicScheme ?: when {
        darkTheme && pureBlack -> DarkOledColors
        darkTheme -> DarkColors
        else -> LightColors
    }
    val scheme = if (dynamicScheme != null) {
        baseScheme
    } else {
        baseScheme.copy(
            primary = So.Accent,
            onPrimary = So.OnAccent,
            secondary = So.Accent,
            onSecondary = So.OnAccent,
            secondaryContainer = So.Accent.copy(alpha = 0.28f),
            onSecondaryContainer = So.Text,
            background = So.Background,
            onBackground = So.Text,
            surface = So.Surface,
            onSurface = So.Text,
            surfaceVariant = So.Elevated,
            onSurfaceVariant = So.Muted,
            outline = So.Border,
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = typographyFor(
            when (fontFamilyMode) {
                "serif" -> FontFamily.Serif
                "mono" -> FontFamily.Monospace
                else -> FontFamily.SansSerif
            },
        ),
        content = content,
    )
}
