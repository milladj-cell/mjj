package com.mj.data.repository

import com.mj.data.model.VpnProfile
import com.mj.data.model.VpnState

class VpnRepository {
    private val profiles = mutableListOf<VpnProfile>().apply {
        add(VpnProfile("1", "Test Server", "1.1.1.1", 443, "WireGuard"))
    }

    fun getProfiles() = profiles

    fun connect(profile: VpnProfile) {
        // TODO: Implement actual connection logic
        println("Connecting to ${profile.name}")
    }

    fun disconnect() {
        // TODO: Implement disconnect logic
        println("Disconnecting")
    }
}