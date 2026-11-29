package com.palazik.vpn.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palazik.vpn.ui.theme.NeonCardBackground
import com.palazik.vpn.ui.theme.NeonRedGlow
import com.palazik.vpn.ui.theme.NeonSecondaryText

/** Telegram support / special-thanks handles shown on the About screen. */
private val TelegramSupportIds = listOf(
    "@Auvin_abdoli",
    "@Wonoe",
    "@Aliealiiiii",
    "@mahp_1997",
    "@radar_iran",
)

/**
 * About screen for the MJ app.
 *
 * Dark "Neon Red" aesthetic with a brand header and a list of clickable
 * Telegram support contacts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: (() -> Unit)? = null,
) {
    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "About MJ",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black,
                    titleContentColor = Color.White,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // ── Brand header ────────────────────────────────────────────────
            Text(
                text = "MJ",
                color = NeonRedGlow,
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "by MJ Team",
                color = NeonSecondaryText,
                fontSize = 15.sp,
            )
            Spacer(modifier = Modifier.height(28.dp))

            // ── Telegram support list (replaces the old version card) ───────
            TelegramSupportCard()
        }
    }
}

/** Dark neon card containing the clickable Telegram support contacts. */
@Composable
private fun TelegramSupportCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NeonCardBackground)
            .padding(vertical = 16.dp),
    ) {
        Text(
            text = "Special Thanks & Support",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))

        TelegramSupportIds.forEachIndexed { index, id ->
            TelegramSupportRow(id = id)
            if (index != TelegramSupportIds.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 1.dp,
                    color = NeonRedGlow.copy(alpha = 0.20f),
                )
            }
        }
    }
}

/** Single clickable Telegram row: neon-red icon + white handle text. */
@Composable
private fun TelegramSupportRow(id: String) {
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                val username = id.removePrefix("@")
                val intent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://t.me/$username"),
                )
                context.startActivity(intent)
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = "Telegram",
            tint = NeonRedGlow,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.size(14.dp))
        Text(
            text = id,
            color = Color.White,
            fontSize = 16.sp,
        )
    }
}
