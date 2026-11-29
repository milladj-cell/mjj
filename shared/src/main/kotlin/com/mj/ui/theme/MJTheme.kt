package com.mj.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Simplified theme for cross-platform
object MJTheme {
    val colors = object {
        val primary = Color(0xFF6200EE)
        val onPrimary = Color(0xFFFFFFFF)
        val surface = Color(0xFFFFFFFF)
        val background = Color(0xFFF5F5F5)
        val onSurface = Color(0xFF1C1B1F)
    }

    @Composable
    fun Theme(content: @Composable () -> Unit) {
        MaterialTheme(
            colorScheme = androidx.compose.material3.lightColorScheme(
                primary = colors.primary,
                onPrimary = colors.onPrimary,
                surface = colors.surface,
                background = colors.background,
                onSurface = colors.onSurface
            )
        ) {
            content()
        }
    }
}