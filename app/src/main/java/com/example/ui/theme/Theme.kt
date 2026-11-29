package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val JabLightColorScheme = lightColorScheme(
    primary = JabTealPrimary,
    onPrimary = Color.White,
    primaryContainer = JabTealContainer,
    onPrimaryContainer = JabOnTealContainer,
    secondary = JabGoldSecondary,
    onSecondary = Color.White,
    secondaryContainer = JabGoldContainer,
    onSecondaryContainer = JabOnGoldContainer,
    tertiary = JabNavyTertiary,
    onTertiary = Color.White,
    tertiaryContainer = JabNavyContainer,
    onTertiaryContainer = JabOnNavyContainer,
    background = JabSurfaceLight,
    onBackground = JabOnSurfaceLight,
    surface = JabCardLight,
    onSurface = JabOnSurfaceLight,
    surfaceVariant = JabSurfaceVariantLight,
    onSurfaceVariant = JabOnSurfaceMutedLight,
    error = StatusFailedRed,
    onError = Color.White,
    errorContainer = StatusFailedBg,
    onErrorContainer = Color(0xFF410002),
)

private val JabDarkColorScheme = darkColorScheme(
    primary = JabTealLight,
    onPrimary = Color(0xFF003730),
    primaryContainer = JabTealDark,
    onPrimaryContainer = JabTealContainer,
    secondary = JabGoldAccent,
    onSecondary = Color(0xFF3E2400),
    secondaryContainer = Color(0xFF5A3700),
    onSecondaryContainer = JabGoldContainer,
    tertiary = JabNavyLight,
    onTertiary = Color(0xFF072B52),
    tertiaryContainer = JabNavyTertiary,
    onTertiaryContainer = JabNavyContainer,
    background = JabSurfaceDark,
    onBackground = JabOnSurfaceDark,
    surface = JabCardDark,
    onSurface = JabOnSurfaceDark,
    surfaceVariant = JabSurfaceVariantDark,
    onSurfaceVariant = JabOnSurfaceMutedDark,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

val JabShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun JabStaffTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> JabDarkColorScheme
        else -> JabLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = JabTypography,
        shapes = JabShapes,
        content = content
    )
}
