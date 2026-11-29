package com.mj.data.model

data class VpnProfile(
    val id: String,
    val name: String,
    val server: String,
    val port: Int,
    val protocol: String,
    val isConnected: Boolean = false
)