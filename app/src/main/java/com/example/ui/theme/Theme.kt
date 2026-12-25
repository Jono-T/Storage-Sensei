package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.FileCategory

@Immutable
data class SenseiPalette(
    val isDark: Boolean,
    val hairline: Color,
    val cardElevated: Color,
    val subtleFill: Color,
    val textTertiary: Color,
    val videos: Color,
    val images: Color,
    val audio: Color,
    val documents: Color,
    val archives: Color,
    val apps: Color,
    val other: Color,
    val folder: Color,
    val treemapGap: Color,
    val heatLow: Color,
    val heatMid: Color,
    val heatHigh: Color,
    val heatMax: Color,
) {
    fun colorFor(category: FileCategory): Color = when (category) {
        FileCategory.VIDEOS -> videos
        FileCategory.IMAGES -> images
        FileCategory.AUDIO -> audio
        FileCategory.DOCUMENTS -> documents
        FileCategory.ARCHIVES -> archives
        FileCategory.APPS -> apps
        FileCategory.OTHER -> other
    }
}

private val DarkSenseiPalette = SenseiPalette(
    isDark = true,
    hairline = ObsidianBorder,
    cardElevated = ObsidianSurfaceHigh,
    subtleFill = ObsidianSurfaceHighest,
    textTertiary = ObsidianTextTertiary,
    videos = CatVideosDark,
    images = CatImagesDark,
    audio = CatAudioDark,
    documents = CatDocsDark,
    archives = CatArchivesDark,
    apps = CatAppsDark,
    other = CatOtherDark,
    folder = CatFolderDark,
    treemapGap = ObsidianBg,
    heatLow = HeatLowDark,
    heatMid = HeatMidDark,
    heatHigh = HeatHighDark,
    heatMax = HeatMaxDark,
)

private val LightSenseiPalette = SenseiPalette(
    isDark = false,
    hairline = PorcelainBorder,
    cardElevated = PorcelainSurfaceHigh,
    subtleFill = PorcelainSurfaceHighest,
    textTertiary = PorcelainTextTertiary,
    videos = CatVideosLight,
    images = CatImagesLight,
    audio = CatAudioLight,
    documents = CatDocsLight,
    archives = CatArchivesLight,
    apps = CatAppsLight,
    other = CatOtherLight,
    folder = CatFolderLight,
    treemapGap = PorcelainBg,
    heatLow = HeatLowLight,
    heatMid = HeatMidLight,
    heatHigh = HeatHighLight,
    heatMax = HeatMaxLight,
)

val LocalSenseiPalette = staticCompositionLocalOf { DarkSenseiPalette }

private val DarkColorScheme = darkColorScheme(
    primary = TealGlow,
    onPrimary = OnTealDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = TealGlow,
    secondary = CatImagesDark,
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0C2B3D),
    onSecondaryContainer = CatImagesDark,
    tertiary = CatDocsDark,
    onTertiary = Color(0xFF451A03),
    background = ObsidianBg,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianSurface,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianTextSecondary,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1F2838),
    error = DangerCoral,
    onError = Color(0xFF4C0519),
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2B354B),
)

private val LightColorScheme = lightColorScheme(
    primary = TealDeep,
    onPrimary = Color.White,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = Color(0xFF115E59),
    secondary = CatImagesLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF075985),
    tertiary = CatDocsLight,
    onTertiary = Color.White,
    background = PorcelainBg,
    onBackground = PorcelainTextPrimary,
    surface = PorcelainSurface,
    onSurface = PorcelainTextPrimary,
    surfaceVariant = PorcelainSurfaceHigh,
    onSurfaceVariant = PorcelainTextSecondary,
    outline = PorcelainBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = DangerDark,
    onError = Color.White,
    surfaceContainerLowest = PorcelainSurface,
    surfaceContainerLow = PorcelainBg,
    surfaceContainer = PorcelainSurfaceHigh,
    surfaceContainerHigh = PorcelainSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD5DCE6),
)

private val StorageSenseiShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun StorageSenseiTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        useDynamic && darkTheme -> dynamicDarkColorScheme(context)
        useDynamic && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val basePalette = if (darkTheme) DarkSenseiPalette else LightSenseiPalette
    val senseiPalette = if (useDynamic) {
        basePalette.copy(
            hairline = colorScheme.outlineVariant,
            cardElevated = colorScheme.surfaceContainer,
            subtleFill = colorScheme.surfaceContainerHighest,
            folder = colorScheme.primary,
            treemapGap = colorScheme.background,
        )
    } else {
        basePalette
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalSenseiPalette provides senseiPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StorageSenseiTypography,
            shapes = StorageSenseiShapes,
            content = content,
        )
    }
}
