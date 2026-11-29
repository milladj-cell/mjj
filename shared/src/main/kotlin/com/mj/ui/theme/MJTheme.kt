// TODO: Migrate Android theme code here
@file:OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)

package com.mj.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

val LocalColors = compositionLocalOf<Colors> { error("No Colors provided") }

data class Colors(
    val primary: Color,
    val onPrimary: Color,
    // Add other colors
)

@Composable
fun MJTheme(content: @Composable () -> Unit) {
    val colors = remember {
        Colors(
            primary = Color(0xFF6200EE),
            onPrimary = Color(0xFFFFFFFF),
        )
    }

    CompositionLocalProvider(LocalColors provides colors, content = content)
}