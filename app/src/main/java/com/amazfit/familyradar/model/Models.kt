package com.amazfit.familyradar.model

import java.util.UUID

enum class ProximityZone {
    UNKNOWN,
    NEAR,
    MIDDLE,
    FAR,
    LOST
}

data class FamilyMember(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val macAddress: String,
    val deviceName: String = "",
    val alertOnNear: Boolean = true,
    val alertOnFar: Boolean = true,
    val nearThresholdMeters: Float = 8f,
    val farThresholdMeters: Float = 15f,
    val lostTimeoutSeconds: Int = 20,
    val txPowerAt1m: Int = -59
) {
    val normalizedMac: String
        get() = macAddress.trim().uppercase()
}

enum class SignalTrend {
    APPROACHING,
    RECEDING,
    STEADY
}

data class MemberLiveState(
    val memberId: String,
    val rawRssi: Int? = null,
    val smoothedRssi: Double? = null,
    val estimatedDistanceMeters: Double? = null,
    val zone: ProximityZone = ProximityZone.UNKNOWN,
    val trend: SignalTrend = SignalTrend.STEADY,
    val lastSeenMs: Long = 0L,
    val lastNearAlertMs: Long = 0L,
    val lastFarAlertMs: Long = 0L,
    val farSinceMs: Long = 0L,
    val nearAlertSuppressed: Boolean = false,
    val awayAlertArmed: Boolean = false,
    val awayAlertSent: Boolean = false
)

enum class AlertType {
    APPROACH,
    AWAY,
    SIGNAL_LOST,
    TEST
}

data class AlertEvent(
    val id: Long = System.currentTimeMillis(),
    val memberName: String,
    val type: AlertType,
    val title: String,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)
