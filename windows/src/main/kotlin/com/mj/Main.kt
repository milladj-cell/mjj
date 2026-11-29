package com.mj

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.mj.ui.screen.AppNavHost
import com.mj.ui.theme.MJTheme
import com.mj.ui.viewmodel.MainViewModel

fun main() {
    application {
        val viewModel = remember { MainViewModel() }
        Window(
            title = "MJ VPN",
            onCloseRequest = ::exitApplication,
        ) {
            MJTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavHost(viewModel)
                }
            }
        }
    }
}
