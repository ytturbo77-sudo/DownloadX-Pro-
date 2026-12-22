package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.domain.model.ThemeMode

private val DownloadXShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun DownloadXTheme(
    themeMode: ThemeMode = ThemeMode.AMOLED_DARK,
    crimsonAccent: Boolean = false,
    isArabic: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.AMOLED_DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = if (crimsonAccent) CrimsonPrimaryDark else CyanPrimaryDark,
            onPrimary = if (crimsonAccent) CrimsonOnPrimaryDark else CyanOnPrimaryDark,
            primaryContainer = if (crimsonAccent) CrimsonContainerDark else CyanContainerDark,
            onPrimaryContainer = if (crimsonAccent) CrimsonOnContainerDark else CyanOnContainerDark,
            secondary = if (crimsonAccent) CyanPrimaryDark else StatusViolet,
            onSecondary = AmoledBackground,
            secondaryContainer = AmoledSurfaceHigh,
            onSecondaryContainer = AmoledOnSurface,
            tertiary = StatusSuccess,
            onTertiary = AmoledBackground,
            background = AmoledBackground,
            onBackground = AmoledOnSurface,
            surface = AmoledSurface,
            onSurface = AmoledOnSurface,
            surfaceVariant = AmoledSurfaceVariant,
            onSurfaceVariant = AmoledOnSurfaceMuted,
            surfaceContainerLowest = AmoledBackground,
            surfaceContainerLow = AmoledSurface,
            surfaceContainer = AmoledSurfaceVariant,
            surfaceContainerHigh = AmoledSurfaceHigh,
            surfaceContainerHighest = AmoledOutline,
            outline = AmoledOutline,
            outlineVariant = AmoledOutline.copy(alpha = 0.6f),
            error = StatusError,
            onError = AmoledOnSurface
        )
    } else {
        lightColorScheme(
            primary = if (crimsonAccent) CrimsonPrimaryLight else CyanPrimaryLight,
            onPrimary = if (crimsonAccent) CrimsonOnPrimaryLight else CyanOnPrimaryLight,
            primaryContainer = if (crimsonAccent) CrimsonContainerLight else CyanContainerLight,
            onPrimaryContainer = if (crimsonAccent) CrimsonOnContainerLight else CyanOnContainerLight,
            secondary = if (crimsonAccent) CyanPrimaryLight else StatusViolet,
            onSecondary = LightSurface,
            secondaryContainer = LightSurfaceHigh,
            onSecondaryContainer = LightOnSurface,
            tertiary = StatusSuccess,
            onTertiary = LightSurface,
            background = LightBackground,
            onBackground = LightOnSurface,
            surface = LightSurface,
            onSurface = LightOnSurface,
            surfaceVariant = LightSurfaceVariant,
            onSurfaceVariant = LightOnSurfaceMuted,
            surfaceContainerLowest = LightSurface,
            surfaceContainerLow = LightBackground,
            surfaceContainer = LightSurfaceVariant,
            surfaceContainerHigh = LightSurfaceHigh,
            surfaceContainerHighest = LightOutline,
            outline = LightOutline,
            outlineVariant = LightOutline.copy(alpha = 0.65f),
            error = StatusError,
            onError = LightSurface
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = buildDownloadXTypography(isArabic),
        shapes = DownloadXShapes,
        content = content
    )
}
