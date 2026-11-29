package com.mj.ui.screen

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mj.ui.viewmodel.MainViewModel

@Composable
fun AppNavHost(viewModel: MainViewModel) {
    Surface(modifier = Modifier.fillMaxSize()) {
        HomeScreen(viewModel)
    }
}
