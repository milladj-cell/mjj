package com.mj.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mj.data.model.VpnProfile
import com.mj.data.model.VpnState
import com.mj.data.repository.VpnRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainViewModel : ViewModel() {
    private val repository = VpnRepository()
    
    private val _vpnState = MutableStateFlow<VpnState>(VpnState.DISCONNECTED)
    val vpnState: StateFlow<VpnState> = _vpnState
    
    private val _profiles = MutableStateFlow<List<VpnProfile>>(emptyList())
    val profiles: StateFlow<List<VpnProfile>> = _profiles
    
    init {
        loadProfiles()
    }
    
    fun loadProfiles() {
        viewModelScope.launch {
            _profiles.value = repository.getProfiles()
        }
    }
    
    fun connect(profile: VpnProfile) {
        viewModelScope.launch {
            _vpnState.value = VpnState.CONNECTING
            repository.connect(profile)
            _vpnState.value = VpnState.CONNECTED
        }
    }
    
    fun disconnect() {
        viewModelScope.launch {
            _vpnState.value = VpnState.DISCONNECTING
            repository.disconnect()
            _vpnState.value = VpnState.DISCONNECTED
        }
    }
}