package com.mj.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mj.ui.theme.MJTheme
import com.mj.ui.viewmodel.MainViewModel

@Composable
fun HomeScreen(viewModel: MainViewModel) {
    val vpnState by viewModel.vpnState.collectAsState()
    val profiles by viewModel.profiles.collectAsState()

    MJTheme {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "MJ VPN",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.padding(bottom = 32.dp)
            )

            Text(
                text = "Status: $vpnState",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            if (profiles.isNotEmpty()) {
                val profile = profiles[0]
                Button(
                    onClick = {
                        if (vpnState == com.mj.data.model.VpnState.CONNECTED) {
                            viewModel.disconnect()
                        } else {
                            viewModel.connect(profile)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = if (vpnState == com.mj.data.model.VpnState.CONNECTED) "Disconnect" else "Connect (${profile.name})")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            IconButton(
                onClick = { /* Open settings */ },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Settings")
            }
        }
    }
}
