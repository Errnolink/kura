@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalTextApi::class)

package com.kura.sorter.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kura.sorter.R
import com.kura.sorter.data.db.UiVariant

private fun ui(weight: FontWeight) = Font(
    R.font.google_sans_flex_variable,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

private val UiFont = FontFamily(
    ui(FontWeight.Normal),
    ui(FontWeight.Medium),
    ui(FontWeight.SemiBold),
    ui(FontWeight.Bold),
    ui(FontWeight.ExtraBold),
    ui(FontWeight.Black)
)
private val DisplayFont = FontFamily(Font(R.font.instrument_serif_regular))

private fun display(size: Int, lineHeight: Int, tracking: Float = -0.4f) = TextStyle(
    fontFamily = DisplayFont,
    fontWeight = FontWeight.Normal,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp
)

private fun text(base: TextStyle, weight: FontWeight, tabular: Boolean = false) = base.copy(
    fontFamily = UiFont,
    fontWeight = weight,
    fontFeatureSettings = if (tabular) "tnum" else base.fontFeatureSettings
)

private fun sansDisplay(
    size: Int,
    lineHeight: Int,
    weight: FontWeight,
    tracking: Float,
    tabular: Boolean = true
) = TextStyle(
    fontFamily = UiFont,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = if (tabular) "tnum" else null
)

private val BaseTypography = Typography()

private val BlendTypography = Typography(
    displayLarge = sansDisplay(72, 68, FontWeight.Black, -3.0f, tabular = true),
    displayMedium = sansDisplay(52, 50, FontWeight.ExtraBold, -2.0f, tabular = true),
    displaySmall = sansDisplay(34, 36, FontWeight.ExtraBold, -1.2f, tabular = true),
    headlineLarge = display(42, 46, -0.7f),
    headlineMedium = display(30, 34, -0.4f),
    headlineSmall = display(24, 28, -0.3f),
    titleLarge = text(BaseTypography.titleLarge, FontWeight.SemiBold, tabular = true),
    titleMedium = text(BaseTypography.titleMedium, FontWeight.SemiBold, tabular = true),
    titleSmall = text(BaseTypography.titleSmall, FontWeight.SemiBold, tabular = true),
    bodyLarge = text(BaseTypography.bodyLarge, FontWeight.Normal, tabular = true),
    bodyMedium = text(BaseTypography.bodyMedium, FontWeight.Normal, tabular = true),
    bodySmall = text(BaseTypography.bodySmall, FontWeight.Normal, tabular = true),
    labelLarge = text(BaseTypography.labelLarge, FontWeight.SemiBold, tabular = true),
    labelMedium = text(BaseTypography.labelMedium, FontWeight.Medium, tabular = true),
    labelSmall = text(BaseTypography.labelSmall, FontWeight.Medium, tabular = true)
)

private val MixTypography = Typography(
    displayLarge = display(64, 60),
    displayMedium = display(56, 54),
    displaySmall = display(48, 48),
    headlineLarge = display(44, 46),
    headlineMedium = display(34, 38),
    headlineSmall = display(28, 32),
    titleLarge = text(BaseTypography.titleLarge, FontWeight.SemiBold),
    titleMedium = text(BaseTypography.titleMedium, FontWeight.SemiBold),
    titleSmall = text(BaseTypography.titleSmall, FontWeight.SemiBold),
    bodyLarge = text(BaseTypography.bodyLarge, FontWeight.Normal),
    bodyMedium = text(BaseTypography.bodyMedium, FontWeight.Normal),
    bodySmall = text(BaseTypography.bodySmall, FontWeight.Normal),
    labelLarge = text(BaseTypography.labelLarge, FontWeight.SemiBold),
    labelMedium = text(BaseTypography.labelMedium, FontWeight.Medium),
    labelSmall = text(BaseTypography.labelSmall, FontWeight.Medium)
)

private val PulseTypography = Typography(
    displayLarge = sansDisplay(52, 56, FontWeight.Bold, -1.6f, tabular = true),
    displayMedium = sansDisplay(40, 44, FontWeight.Bold, -1.2f, tabular = true),
    displaySmall = sansDisplay(34, 38, FontWeight.Bold, -0.8f, tabular = true),
    headlineLarge = sansDisplay(28, 34, FontWeight.SemiBold, -0.4f, tabular = true),
    headlineMedium = sansDisplay(24, 30, FontWeight.SemiBold, -0.3f, tabular = true),
    headlineSmall = sansDisplay(20, 26, FontWeight.SemiBold, -0.2f, tabular = true),
    titleLarge = text(BaseTypography.titleLarge, FontWeight.SemiBold, tabular = true),
    titleMedium = text(BaseTypography.titleMedium, FontWeight.SemiBold, tabular = true),
    titleSmall = text(BaseTypography.titleSmall, FontWeight.SemiBold, tabular = true),
    bodyLarge = text(BaseTypography.bodyLarge, FontWeight.Normal, tabular = true),
    bodyMedium = text(BaseTypography.bodyMedium, FontWeight.Normal, tabular = true),
    bodySmall = text(BaseTypography.bodySmall, FontWeight.Normal, tabular = true),
    labelLarge = text(BaseTypography.labelLarge, FontWeight.SemiBold, tabular = true),
    labelMedium = text(BaseTypography.labelMedium, FontWeight.Medium, tabular = true),
    labelSmall = text(BaseTypography.labelSmall, FontWeight.Medium, tabular = true)
)

private val ShelfTypography = Typography(
    displayLarge = sansDisplay(84, 78, FontWeight.Black, -3.5f, tabular = true),
    displayMedium = sansDisplay(54, 52, FontWeight.ExtraBold, -2.0f, tabular = true),
    displaySmall = sansDisplay(38, 40, FontWeight.ExtraBold, -1.4f, tabular = true),
    headlineLarge = sansDisplay(34, 36, FontWeight.ExtraBold, -1.4f, tabular = true),
    headlineMedium = sansDisplay(28, 30, FontWeight.ExtraBold, -1.1f, tabular = true),
    headlineSmall = sansDisplay(22, 26, FontWeight.ExtraBold, -0.8f, tabular = true),
    titleLarge = text(BaseTypography.titleLarge, FontWeight.Bold, tabular = true),
    titleMedium = text(BaseTypography.titleMedium, FontWeight.Bold, tabular = true),
    titleSmall = text(BaseTypography.titleSmall, FontWeight.Bold, tabular = true),
    bodyLarge = text(BaseTypography.bodyLarge, FontWeight.Normal, tabular = true),
    bodyMedium = text(BaseTypography.bodyMedium, FontWeight.Medium, tabular = true),
    bodySmall = text(BaseTypography.bodySmall, FontWeight.Medium, tabular = true),
    labelLarge = text(BaseTypography.labelLarge, FontWeight.Bold, tabular = true),
    labelMedium = text(BaseTypography.labelMedium, FontWeight.SemiBold, tabular = true),
    labelSmall = text(BaseTypography.labelSmall, FontWeight.SemiBold, tabular = true)
)

private val JournalTypography = Typography(
    displayLarge = display(64, 60, -1.2f),
    displayMedium = display(52, 50, -0.8f),
    displaySmall = display(42, 44, -0.6f),
    headlineLarge = display(42, 46, -0.7f),
    headlineMedium = display(30, 34, -0.4f),
    headlineSmall = display(24, 28, -0.3f),
    titleLarge = text(BaseTypography.titleLarge, FontWeight.SemiBold, tabular = true),
    titleMedium = text(BaseTypography.titleMedium, FontWeight.SemiBold, tabular = true),
    titleSmall = text(BaseTypography.titleSmall, FontWeight.SemiBold, tabular = true),
    bodyLarge = text(BaseTypography.bodyLarge, FontWeight.Normal, tabular = true),
    bodyMedium = text(BaseTypography.bodyMedium, FontWeight.Normal, tabular = true),
    bodySmall = text(BaseTypography.bodySmall, FontWeight.Normal, tabular = true),
    labelLarge = text(BaseTypography.labelLarge, FontWeight.SemiBold, tabular = true),
    labelMedium = text(BaseTypography.labelMedium, FontWeight.Medium, tabular = true),
    labelSmall = text(BaseTypography.labelSmall, FontWeight.Medium, tabular = true)
)

val NavyDeep = Color(0xFF0A142B)

@Immutable
data class KuraVariantColors(
    val wallpapers: Color,
    val artworks: Color,
    val ecchi: Color,
    val review: Color,
    val trash: Color,
    val ok: Color,
    val onBucket: Color,
    val scrim: Color,
    val isDark: Boolean
)

val LocalKuraColors = staticCompositionLocalOf {
    KuraVariantColors(
        wallpapers = Color(0xFF7DADF9),
        artworks = Color(0xFF5FD8C4),
        ecchi = Color(0xFFC4A5F0),
        review = Color(0xFFFFB870),
        trash = Color(0xFFFF9D90),
        ok = Color(0xFF7FE0A0),
        onBucket = NavyDeep,
        scrim = NavyDeep,
        isDark = true
    )
}

private val MixDark = darkColorScheme(
    primary = Color(0xFF7DADF9),
    onPrimary = Color(0xFF002E69),
    primaryContainer = Color(0xFF1D4478),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF5FD8C4),
    onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF124F45),
    onSecondaryContainer = Color(0xFFBDF3E8),
    tertiary = Color(0xFFFFB870),
    onTertiary = Color(0xFF2E1700),
    tertiaryContainer = Color(0xFF43290D),
    onTertiaryContainer = Color(0xFFFFDCB8),
    error = Color(0xFFFF9D90),
    onError = Color(0xFF4A0004),
    errorContainer = Color(0xFF5C1A14),
    onErrorContainer = Color(0xFFFFDAD5),
    background = NavyDeep,
    onBackground = Color(0xFFE6EAF7),
    surface = NavyDeep,
    onSurface = Color(0xFFE6EAF7),
    surfaceVariant = Color(0xFF152039),
    onSurfaceVariant = Color(0xFFA8B3D0),
    outline = Color(0xFF3D4B6C),
    outlineVariant = Color(0xFF2A3756),
    surfaceContainerLowest = Color(0xFF070F22),
    surfaceContainerLow = Color(0xFF0F1A34),
    surfaceContainer = Color(0xFF152039),
    surfaceContainerHigh = Color(0xFF1D2946),
    surfaceContainerHighest = Color(0xFF2A3756)
)

private val MixLight = lightColorScheme(
    primary = Color(0xFF1B56A8),
    onPrimary = Color(0xFFF3F7FF),
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF0B2E5C),
    secondary = Color(0xFF0F7A69),
    onSecondary = Color(0xFFF1FFFB),
    secondaryContainer = Color(0xFFBDF3E8),
    onSecondaryContainer = Color(0xFF06352D),
    tertiary = Color(0xFF9A4F00),
    onTertiary = Color(0xFFFFF4EA),
    tertiaryContainer = Color(0xFFFFDCB8),
    onTertiaryContainer = Color(0xFF3A1F00),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFF8F7),
    errorContainer = Color(0xFFFFDAD5),
    onErrorContainer = Color(0xFF4A0004),
    background = Color(0xFFF7F9FF),
    onBackground = Color(0xFF101A30),
    surface = Color(0xFFF7F9FF),
    onSurface = Color(0xFF101A30),
    surfaceVariant = Color(0xFFE3E8F3),
    onSurfaceVariant = Color(0xFF4A5673),
    outline = Color(0xFF7A86A3),
    outlineVariant = Color(0xFFC3CBE0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4FB),
    surfaceContainer = Color(0xFFEBEFF7),
    surfaceContainerHigh = Color(0xFFE5E9F1),
    surfaceContainerHighest = Color(0xFFDFE3EB)
)

private val PulseDark = darkColorScheme(
    primary = Color(0xFF7DADF9),
    onPrimary = Color(0xFF002E69),
    primaryContainer = Color(0xFF1F4A8F),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF5FD8C4),
    onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF124F45),
    onSecondaryContainer = Color(0xFFBDF3E8),
    tertiary = Color(0xFFF4C56E),
    onTertiary = Color(0xFF2C1D00),
    tertiaryContainer = Color(0xFF43310E),
    onTertiaryContainer = Color(0xFFFDE4B2),
    error = Color(0xFFFF9D90),
    onError = Color(0xFF4A0004),
    errorContainer = Color(0xFF5C1A14),
    onErrorContainer = Color(0xFFFFDAD5),
    background = Color(0xFF0A142B),
    onBackground = Color(0xFFE4E9F8),
    surface = Color(0xFF0A142B),
    onSurface = Color(0xFFE4E9F8),
    surfaceVariant = Color(0xFF13234A),
    onSurfaceVariant = Color(0xFFA4B1D2),
    outline = Color(0xFF38507F),
    outlineVariant = Color(0xFF243862),
    surfaceContainerLowest = Color(0xFF070E20),
    surfaceContainerLow = Color(0xFF0E1B38),
    surfaceContainer = Color(0xFF13234A),
    surfaceContainerHigh = Color(0xFF1A2E5A),
    surfaceContainerHighest = Color(0xFF27406F)
)

private val PulseLight = lightColorScheme(
    primary = Color(0xFF1A56C4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF00285C),
    secondary = Color(0xFF0C7A68),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB8F2E6),
    onSecondaryContainer = Color(0xFF00332A),
    tertiary = Color(0xFF996500),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFDE4B2),
    onTertiaryContainer = Color(0xFF331F00),
    error = Color(0xFFBA2A20),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD5),
    onErrorContainer = Color(0xFF4A0004),
    background = Color(0xFFF4F7FE),
    onBackground = Color(0xFF0D1933),
    surface = Color(0xFFF4F7FE),
    onSurface = Color(0xFF0D1933),
    surfaceVariant = Color(0xFFE5ECF9),
    onSurfaceVariant = Color(0xFF435275),
    outline = Color(0xFF7082A8),
    outlineVariant = Color(0xFFBFCBE3),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEDF2FC),
    surfaceContainer = Color(0xFFE5ECF9),
    surfaceContainerHigh = Color(0xFFDCE5F5),
    surfaceContainerHighest = Color(0xFFD2DDF0)
)

private val ShelfDark = darkColorScheme(
    primary = Color(0xFFC6F26B),
    onPrimary = Color(0xFF1F2F00),
    primaryContainer = Color(0xFF35490A),
    onPrimaryContainer = Color(0xFFDCFF93),
    secondary = Color(0xFF7CC4FF),
    onSecondary = Color(0xFF003152),
    secondaryContainer = Color(0xFF144670),
    onSecondaryContainer = Color(0xFFCCE8FF),
    tertiary = Color(0xFFFFC46B),
    onTertiary = Color(0xFF341F00),
    tertiaryContainer = Color(0xFF4D3106),
    onTertiaryContainer = Color(0xFFFFE2B5),
    error = Color(0xFFFF8272),
    onError = Color(0xFF4A0700),
    errorContainer = Color(0xFF601A13),
    onErrorContainer = Color(0xFFFFD9D4),
    background = Color(0xFF0E0B1F),
    onBackground = Color(0xFFF2EFFF),
    surface = Color(0xFF0E0B1F),
    onSurface = Color(0xFFF2EFFF),
    surfaceVariant = Color(0xFF1D1940),
    onSurfaceVariant = Color(0xFFB7B0DD),
    outline = Color(0xFF4D4684),
    outlineVariant = Color(0xFF332C61),
    surfaceContainerLowest = Color(0xFF090716),
    surfaceContainerLow = Color(0xFF151230),
    surfaceContainer = Color(0xFF1D1940),
    surfaceContainerHigh = Color(0xFF272250),
    surfaceContainerHighest = Color(0xFF352E66)
)

private val ShelfLight = lightColorScheme(
    primary = Color(0xFF4A6B00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7F988),
    onPrimaryContainer = Color(0xFF172500),
    secondary = Color(0xFF0A62A8),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8FF),
    onSecondaryContainer = Color(0xFF002744),
    tertiary = Color(0xFF945900),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE2B5),
    onTertiaryContainer = Color(0xFF341F00),
    error = Color(0xFFBA2A20),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFD9D4),
    onErrorContainer = Color(0xFF4A0700),
    background = Color(0xFFF6F4FF),
    onBackground = Color(0xFF16122E),
    surface = Color(0xFFF6F4FF),
    onSurface = Color(0xFF16122E),
    surfaceVariant = Color(0xFFE7E2FA),
    onSurfaceVariant = Color(0xFF4E4775),
    outline = Color(0xFF7A72A6),
    outlineVariant = Color(0xFFC7C1E3),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFEBFD),
    surfaceContainer = Color(0xFFE7E2FA),
    surfaceContainerHigh = Color(0xFFDFD9F5),
    surfaceContainerHighest = Color(0xFFD5CEEE)
)

private val JournalDark = darkColorScheme(
    primary = Color(0xFFA9D6A3),
    onPrimary = Color(0xFF0C2A10),
    primaryContainer = Color(0xFF2C4B31),
    onPrimaryContainer = Color(0xFFC8F3C0),
    secondary = Color(0xFF8EC5EE),
    onSecondary = Color(0xFF00334E),
    secondaryContainer = Color(0xFF16496B),
    onSecondaryContainer = Color(0xFFCEE9FF),
    tertiary = Color(0xFFF0B36A),
    onTertiary = Color(0xFF331E00),
    tertiaryContainer = Color(0xFF4B3008),
    onTertiaryContainer = Color(0xFFFFE0B8),
    error = Color(0xFFF2A99B),
    onError = Color(0xFF4B0E07),
    errorContainer = Color(0xFF602018),
    onErrorContainer = Color(0xFFFFDBD4),
    background = Color(0xFF0F1511),
    onBackground = Color(0xFFE7EDE5),
    surface = Color(0xFF0F1511),
    onSurface = Color(0xFFE7EDE5),
    surfaceVariant = Color(0xFF1B241E),
    onSurfaceVariant = Color(0xFFA9B7A8),
    outline = Color(0xFF44544A),
    outlineVariant = Color(0xFF2C3830),
    surfaceContainerLowest = Color(0xFF0A0F0C),
    surfaceContainerLow = Color(0xFF151C17),
    surfaceContainer = Color(0xFF1B241E),
    surfaceContainerHigh = Color(0xFF242F27),
    surfaceContainerHighest = Color(0xFF2F3D33)
)

private val JournalLight = lightColorScheme(
    primary = Color(0xFF2B6832),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC8F3C0),
    onPrimaryContainer = Color(0xFF09290D),
    secondary = Color(0xFF1A6494),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCEE9FF),
    onSecondaryContainer = Color(0xFF002842),
    tertiary = Color(0xFF95580A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE0B8),
    onTertiaryContainer = Color(0xFF331E00),
    error = Color(0xFFB53123),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDBD4),
    onErrorContainer = Color(0xFF4B0E07),
    background = Color(0xFFF5F8F4),
    onBackground = Color(0xFF141E16),
    surface = Color(0xFFF5F8F4),
    onSurface = Color(0xFF141E16),
    surfaceVariant = Color(0xFFE6EDE4),
    onSurfaceVariant = Color(0xFF49584B),
    outline = Color(0xFF748577),
    outlineVariant = Color(0xFFC1CDC2),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF3EC),
    surfaceContainer = Color(0xFFE6EDE4),
    surfaceContainerHigh = Color(0xFFDDE6DB),
    surfaceContainerHighest = Color(0xFFD4DFD2)
)

private fun variantColors(variant: UiVariant, darkTheme: Boolean): KuraVariantColors = when (variant) {
    UiVariant.BLEND -> variantColors(UiVariant.JOURNAL, darkTheme)
    UiVariant.MIX -> if (darkTheme) {
        KuraVariantColors(
            wallpapers = Color(0xFF7DADF9),
            artworks = Color(0xFF5FD8C4),
            ecchi = Color(0xFFC4A5F0),
            review = Color(0xFFFFB870),
            trash = Color(0xFFFF9D90),
            ok = Color(0xFF7FE0A0),
            onBucket = Color(0xFF0A142B),
            scrim = Color(0xFF0A142B),
            isDark = true
        )
    } else {
        KuraVariantColors(
            wallpapers = Color(0xFF1B56A8),
            artworks = Color(0xFF0F7A69),
            ecchi = Color(0xFF7145B5),
            review = Color(0xFFB05D00),
            trash = Color(0xFFB3261E),
            ok = Color(0xFF167942),
            onBucket = Color(0xFFFFFFFF),
            scrim = Color(0xFF0A142B),
            isDark = false
        )
    }
    UiVariant.PULSE -> if (darkTheme) {
        KuraVariantColors(
            wallpapers = Color(0xFF7DADF9),
            artworks = Color(0xFF5FD8C4),
            ecchi = Color(0xFFC4A5F0),
            review = Color(0xFFF4C56E),
            trash = Color(0xFFFF9D90),
            ok = Color(0xFF7FE0A0),
            onBucket = Color(0xFF06142E),
            scrim = Color(0xFF0A142B),
            isDark = true
        )
    } else {
        KuraVariantColors(
            wallpapers = Color(0xFF1A56C4),
            artworks = Color(0xFF0C7A68),
            ecchi = Color(0xFF6F42B5),
            review = Color(0xFFA36A00),
            trash = Color(0xFFBA2A20),
            ok = Color(0xFF157A42),
            onBucket = Color(0xFFFFFFFF),
            scrim = Color(0xFF0A142B),
            isDark = false
        )
    }
    UiVariant.SHELF -> if (darkTheme) {
        KuraVariantColors(
            wallpapers = Color(0xFFC6F26B),
            artworks = Color(0xFF7CC4FF),
            ecchi = Color(0xFFFF8CCF),
            review = Color(0xFFFFC46B),
            trash = Color(0xFFFF8272),
            ok = Color(0xFFC6F26B),
            onBucket = Color(0xFF150A24),
            scrim = Color(0xFF0E0B1F),
            isDark = true
        )
    } else {
        KuraVariantColors(
            wallpapers = Color(0xFF4A6B00),
            artworks = Color(0xFF0A62A8),
            ecchi = Color(0xFFA82C77),
            review = Color(0xFF9C5E00),
            trash = Color(0xFFBA2A20),
            ok = Color(0xFF3E6800),
            onBucket = Color(0xFFFFFFFF),
            scrim = Color(0xFF0E0B1F),
            isDark = false
        )
    }
    UiVariant.JOURNAL -> if (darkTheme) {
        KuraVariantColors(
            wallpapers = Color(0xFFA9D6A3),
            artworks = Color(0xFF8EC5EE),
            ecchi = Color(0xFFCBA9DC),
            review = Color(0xFFF0B36A),
            trash = Color(0xFFF2A99B),
            ok = Color(0xFFA9D6A3),
            onBucket = Color(0xFF14200F),
            scrim = Color(0xFF0F1511),
            isDark = true
        )
    } else {
        KuraVariantColors(
            wallpapers = Color(0xFF2B6832),
            artworks = Color(0xFF1A6494),
            ecchi = Color(0xFF7A4896),
            review = Color(0xFF9A5B0A),
            trash = Color(0xFFB53123),
            ok = Color(0xFF2B6832),
            onBucket = Color(0xFFFFFFFF),
            scrim = Color(0xFF0F1511),
            isDark = false
        )
    }
}

val UiVariant.displayName: String
    get() = when (this) {
        UiVariant.BLEND -> "Blend"
        UiVariant.MIX -> "Mix"
        UiVariant.PULSE -> "Pulse"
        UiVariant.SHELF -> "Shelf"
        UiVariant.JOURNAL -> "Journal"
    }

val UiVariant.tagline: String
    get() = when (this) {
        UiVariant.BLEND -> "Timeline, pile shelf, dynamic dock, playful answers"
        UiVariant.MIX -> "Cover plates, serif numerals, one dock"
        UiVariant.PULSE -> "Overview bento, live numbers, margin triage"
        UiVariant.SHELF -> "Needs You hero, pile shelf, flick deck"
        UiVariant.JOURNAL -> "Today feed, question cards, top tabs"
    }

val UiVariant.accentSwatch: Color
    get() = when (this) {
        UiVariant.BLEND -> Color(0xFFF0B36A)
        UiVariant.MIX -> Color(0xFFFFB870)
        UiVariant.PULSE -> Color(0xFF7DADF9)
        UiVariant.SHELF -> Color(0xFFC6F26B)
        UiVariant.JOURNAL -> Color(0xFFA9D6A3)
    }

val UiVariant.surfaceSwatch: Color
    get() = when (this) {
        UiVariant.BLEND -> Color(0xFF0F1511)
        UiVariant.MIX -> Color(0xFF0A142B)
        UiVariant.PULSE -> Color(0xFF13234A)
        UiVariant.SHELF -> Color(0xFF0E0B1F)
        UiVariant.JOURNAL -> Color(0xFF0F1511)
    }

@Composable
fun kuraBucketColor(key: String): Color {
    val c = LocalKuraColors.current
    return when (key) {
        "wallpapers" -> c.wallpapers
        "artworks" -> c.artworks
        "ecchi" -> c.ecchi
        "needs_review" -> c.review
        "trash" -> c.trash
        else -> c.review
    }
}

fun kuraBucketIcon(key: String): ImageVector = when (key) {
    "wallpapers" -> Icons.Rounded.Landscape
    "artworks" -> Icons.Rounded.Brush
    "ecchi" -> Icons.Rounded.Lock
    "needs_review" -> Icons.Rounded.HelpOutline
    "trash" -> Icons.Rounded.DeleteOutline
    else -> Icons.Rounded.Folder
}

@Composable
fun kuraBucketShape(key: String): Shape = when (key) {
    "wallpapers" -> MaterialShapes.Cookie9Sided.toShape()
    "artworks" -> MaterialShapes.Clover4Leaf.toShape()
    "ecchi" -> RoundedCornerShape(16.dp)
    "trash" -> MaterialShapes.Flower.toShape()
    else -> MaterialShapes.Sunny.toShape()
}

fun kuraBucketShort(key: String, displayName: String? = null): String = when (key) {
    "wallpapers" -> "W"
    "artworks" -> "A"
    "ecchi" -> (displayName ?: "Private").take(1).uppercase()
    "needs_review" -> "R"
    "memes" -> "M"
    "others" -> "O"
    "trash" -> "T"
    else -> (displayName ?: key).take(1).uppercase()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun KuraTheme(
    variant: UiVariant = UiVariant.BLEND,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = when (variant) {
        UiVariant.BLEND -> if (darkTheme) JournalDark else JournalLight
        UiVariant.MIX -> if (darkTheme) MixDark else MixLight
        UiVariant.PULSE -> if (darkTheme) PulseDark else PulseLight
        UiVariant.SHELF -> if (darkTheme) ShelfDark else ShelfLight
        UiVariant.JOURNAL -> if (darkTheme) JournalDark else JournalLight
    }
    val typography = when (variant) {
        UiVariant.BLEND -> BlendTypography
        UiVariant.MIX -> MixTypography
        UiVariant.PULSE -> PulseTypography
        UiVariant.SHELF -> ShelfTypography
        UiVariant.JOURNAL -> JournalTypography
    }
    val palette = variantColors(variant, darkTheme)
    CompositionLocalProvider(LocalKuraColors provides palette) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            typography = typography,
            content = content
        )
    }
}
