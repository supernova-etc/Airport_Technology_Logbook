package com.atlogbook.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColorScheme = lightColorScheme(
    primary = AviationBlue,
    onPrimary = Color.White,
    primaryContainer = AviationBlueContainer,
    onPrimaryContainer = OnAviationBlueContainer,
    secondary = SkyTeal,
    onSecondary = Color.White,
    secondaryContainer = SkyTealContainer,
    onSecondaryContainer = OnSkyTealContainer,
    tertiary = RadarAmber,
    background = SurfaceLight,
    surface = Color.White,
    surfaceVariant = Color(0xFFE9EEF6)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFADC6FF),
    onPrimary = Color(0xFF002E69),
    primaryContainer = Color(0xFF004494),
    onPrimaryContainer = AviationBlueContainer,
    secondary = Color(0xFF83D2EE),
    onSecondary = Color(0xFF003544),
    secondaryContainer = Color(0xFF004D60),
    onSecondaryContainer = SkyTealContainer,
    background = SurfaceDark,
    surface = Color(0xFF171B24)
)

@Composable
fun ATLogbookTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ATLogbookTypography,
        content = content
    )
}

