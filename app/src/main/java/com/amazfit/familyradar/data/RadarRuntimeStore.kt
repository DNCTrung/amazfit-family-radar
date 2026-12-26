package com.amazfit.familyradar.data

import com.amazfit.familyradar.model.AlertEvent
import com.amazfit.familyradar.model.MemberLiveState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared in-process reactive state between BleProximityService and UI Activities.
 */
object RadarRuntimeStore {
    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _statusText = MutableStateFlow("Radar đang tắt")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _liveStates = MutableStateFlow<Map<String, MemberLiveState>>(emptyMap())
    val liveStates: StateFlow<Map<String, MemberLiveState>> = _liveStates.asStateFlow()

    private val _alertHistory = MutableStateFlow<List<AlertEvent>>(emptyList())
    val alertHistory: StateFlow<List<AlertEvent>> = _alertHistory.asStateFlow()

    fun setScanning(scanning: Boolean, status: String) {
        _isScanning.value = scanning
        _statusText.value = status
    }

    fun updateLiveStates(states: Map<String, MemberLiveState>) {
        _liveStates.value = states
    }

    fun recordAlert(event: AlertEvent) {
        val updated = (listOf(event) + _alertHistory.value).take(25)
        _alertHistory.value = updated
    }
}
