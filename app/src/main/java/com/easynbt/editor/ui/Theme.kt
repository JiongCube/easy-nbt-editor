package com.easynbt.editor.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF5B8731),            // Minecraft 草绿
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8C8),
    onPrimaryContainer = Color(0xFF24381A),
    secondary = Color(0xFF79553A),          // 泥土棕
    secondaryContainer = Color(0xFFE8D5C3),
    onSecondaryContainer = Color(0xFF3A2618),
    surface = Color(0xFFF5F2EC),            // 米白
    surfaceVariant = Color(0xFFE3DED6)      // 背包格底色
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA0C878),
    onPrimary = Color(0xFF1F3310),
    primaryContainer = Color(0xFF3E5620),
    onPrimaryContainer = Color(0xFFDCE8C8),
    secondary = Color(0xFFC7A48B),
    secondaryContainer = Color(0xFF4A3322),
    onSecondaryContainer = Color(0xFFE8D5C3),
    surface = Color(0xFF1A1A18),            // 深灰石板
    surfaceVariant = Color(0xFF2A2A27)
)

@Composable
fun EasyNbtTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
