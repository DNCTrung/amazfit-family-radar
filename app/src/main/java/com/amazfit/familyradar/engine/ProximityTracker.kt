package com.amazfit.familyradar.engine

import com.amazfit.familyradar.model.FamilyMember
import com.amazfit.familyradar.model.MemberLiveState
import com.amazfit.familyradar.model.ProximityZone
import com.amazfit.familyradar.model.SignalTrend
import kotlin.math.max
import kotlin.math.pow

sealed class AlertDecision {
    data class Approach(
        val member: FamilyMember,
        val distanceMeters: Double,
        val rssi: Int
    ) : AlertDecision()

    data class Away(
        val member: FamilyMember,
        val distanceMeters: Double?,
        val isSignalLost: Boolean
    ) : AlertDecision()
}

/**
 * Pure, deterministic BLE RSSI smoothing and proximity state machine.
 * Handles both Approach ("ĐẾN GẦN") and Away/Lost ("ĐI XA / BỊ LẠC") alerts with
 * EMA smoothing, hysteresis, debounce, and cooldown to prevent notification spam on T-Rex 2.
 */
class ProximityTracker(
    private val emaAlpha: Double = 0.35,
    private val pathLossExponent: Double = 2.5,
    private val alertCooldownMs: Long = 45_000L,
    private val hysteresisMeters: Double = 2.5,
    private val farDebounceMs: Long = 4_000L
) {
    private val states = LinkedHashMap<String, MemberLiveState>()

    @Synchronized
    fun syncMembers(members: List<FamilyMember>) {
        val validIds = members.map { it.id }.toSet()
        states.keys.retainAll(validIds)
        for (member in members) {
            if (!states.containsKey(member.id)) {
                states[member.id] = MemberLiveState(memberId = member.id)
            }
        }
    }

    @Synchronized
    fun resetAll() {
        val keys = states.keys.toList()
        for (id in keys) {
            states[id] = MemberLiveState(memberId = id)
        }
    }

    @Synchronized
    fun getState(memberId: String): MemberLiveState {
        return states[memberId] ?: MemberLiveState(memberId = memberId)
    }

    @Synchronized
    fun getAllStates(): Map<String, MemberLiveState> = HashMap(states)

    /**
     * Estimates distance in meters from BLE RSSI using the Log-Distance Path Loss model.
     * Clamped to [0.5, 50.0] meters for practical indoor/crowded BLE usage.
     */
    fun estimateDistanceMeters(rssi: Double, txPowerAt1m: Int): Double {
        val ratio = (txPowerAt1m - rssi) / (10.0 * pathLossExponent)
        val raw = 10.0.pow(ratio)
        return raw.coerceIn(0.5, 50.0)
    }

    /**
     * Processes a newly received BLE advertisement packet for a tracked family member.
     * Returns any alert decision that should be pushed to the Amazfit T-Rex 2.
     */
    @Synchronized
    fun onPacketReceived(
        member: FamilyMember,
        rawRssi: Int,
        nowMs: Long
    ): AlertDecision? {
        // Ignore invalid BLE RSSI sentinel values (e.g., 127)
        if (rawRssi >= 0 || rawRssi < -120) return null

        val prev = states[member.id] ?: MemberLiveState(memberId = member.id)
        val smoothed = if (prev.smoothedRssi == null || prev.zone == ProximityZone.LOST) {
            rawRssi.toDouble()
        } else {
            emaAlpha * rawRssi + (1.0 - emaAlpha) * prev.smoothedRssi
        }
        val distance = estimateDistanceMeters(smoothed, member.txPowerAt1m)

        val nearLimit = member.nearThresholdMeters.toDouble()
        val farLimit = max(member.farThresholdMeters.toDouble(), nearLimit + 1.0)

        val newZone = when {
            distance <= nearLimit -> ProximityZone.NEAR
            distance <= farLimit -> ProximityZone.MIDDLE
            else -> ProximityZone.FAR
        }

        var nearAlertSuppressed = prev.nearAlertSuppressed
        var awayAlertArmed = prev.awayAlertArmed
        var awayAlertSent = prev.awayAlertSent
        var lastNearAlertMs = prev.lastNearAlertMs
        var lastFarAlertMs = prev.lastFarAlertMs
        var farSinceMs = prev.farSinceMs
        var decision: AlertDecision? = null

        // Re-arm Approach alert once the member clearly leaves the near zone (+ hysteresis)
        if (distance > nearLimit + hysteresisMeters) {
            nearAlertSuppressed = false
        }

        // Arm Away alert once the member has been detected inside the safe range
        if (distance <= farLimit) {
            awayAlertArmed = true
            farSinceMs = 0L
            // Re-arm away notification once clearly back inside safe boundary
            val safeReturnBoundary = max(nearLimit, farLimit - hysteresisMeters)
            if (distance <= safeReturnBoundary) {
                awayAlertSent = false
            }
        }

        // Evaluate Approach alert ("ĐẾN GẦN")
        if (member.alertOnNear &&
            distance <= nearLimit &&
            !nearAlertSuppressed &&
            (lastNearAlertMs == 0L || nowMs - lastNearAlertMs >= alertCooldownMs)
        ) {
            nearAlertSuppressed = true
            lastNearAlertMs = nowMs
            decision = AlertDecision.Approach(
                member = member,
                distanceMeters = distance,
                rssi = smoothed.toInt()
            )
        }

        // Evaluate Away alert ("ĐI XA") with debounce so momentary RSSI dips don't false-trigger
        if (decision == null && member.alertOnFar && awayAlertArmed && !awayAlertSent && distance > farLimit) {
            if (farSinceMs == 0L) {
                farSinceMs = nowMs
            } else if (nowMs - farSinceMs >= farDebounceMs &&
                (lastFarAlertMs == 0L || nowMs - lastFarAlertMs >= alertCooldownMs)
            ) {
                awayAlertSent = true
                lastFarAlertMs = nowMs
                decision = AlertDecision.Away(
                    member = member,
                    distanceMeters = distance,
                    isSignalLost = false
                )
            }
        }

        val prevSmoothed = prev.smoothedRssi
        val trend = when {
            prevSmoothed == null || prev.zone == ProximityZone.LOST -> SignalTrend.STEADY
            smoothed - prevSmoothed >= 1.5 -> SignalTrend.APPROACHING
            prevSmoothed - smoothed >= 1.5 -> SignalTrend.RECEDING
            else -> prev.trend
        }

        states[member.id] = prev.copy(
            rawRssi = rawRssi,
            smoothedRssi = smoothed,
            estimatedDistanceMeters = distance,
            zone = newZone,
            trend = trend,
            lastSeenMs = nowMs,
            lastNearAlertMs = lastNearAlertMs,
            lastFarAlertMs = lastFarAlertMs,
            farSinceMs = farSinceMs,
            nearAlertSuppressed = nearAlertSuppressed,
            awayAlertArmed = awayAlertArmed,
            awayAlertSent = awayAlertSent
        )

        return decision
    }

    /**
     * Periodic tick (e.g., every 1 second) to detect completely lost BLE signals.
     */
    @Synchronized
    fun checkTimeouts(
        members: List<FamilyMember>,
        nowMs: Long
    ): List<AlertDecision> {
        val alerts = mutableListOf<AlertDecision>()
        for (member in members) {
            val prev = states[member.id] ?: continue
            if (prev.lastSeenMs == 0L) continue
            val timeoutMs = member.lostTimeoutSeconds.coerceIn(5, 120) * 1000L
            val elapsed = nowMs - prev.lastSeenMs

            if (elapsed >= timeoutMs && prev.zone != ProximityZone.LOST) {
                var awayAlertSent = prev.awayAlertSent
                var lastFarAlertMs = prev.lastFarAlertMs

                if (member.alertOnFar &&
                    prev.awayAlertArmed &&
                    !prev.awayAlertSent &&
                    (prev.lastFarAlertMs == 0L || nowMs - prev.lastFarAlertMs >= alertCooldownMs)
                ) {
                    awayAlertSent = true
                    lastFarAlertMs = nowMs
                    alerts.add(
                        AlertDecision.Away(
                            member = member,
                            distanceMeters = prev.estimatedDistanceMeters,
                            isSignalLost = true
                        )
                    )
                }

                states[member.id] = prev.copy(
                    zone = ProximityZone.LOST,
                    trend = SignalTrend.STEADY,
                    smoothedRssi = null,
                    rawRssi = null,
                    farSinceMs = 0L,
                    nearAlertSuppressed = false,
                    awayAlertSent = awayAlertSent,
                    lastFarAlertMs = lastFarAlertMs
                )
            }
        }
        return alerts
    }
}
