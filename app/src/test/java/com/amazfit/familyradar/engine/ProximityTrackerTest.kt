package com.amazfit.familyradar.engine

import com.amazfit.familyradar.model.FamilyMember
import com.amazfit.familyradar.model.ProximityZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityTrackerTest {

    private fun sampleMember(
        alertNear: Boolean = true,
        alertFar: Boolean = true,
        nearMeters: Float = 8f,
        farMeters: Float = 15f,
        lostTimeoutSeconds: Int = 20
    ) = FamilyMember(
        id = "m1",
        displayName = "Bé An",
        macAddress = "AA:BB:CC:DD:EE:01",
        deviceName = "Amazfit T-Rex 2",
        alertOnNear = alertNear,
        alertOnFar = alertFar,
        nearThresholdMeters = nearMeters,
        farThresholdMeters = farMeters,
        lostTimeoutSeconds = lostTimeoutSeconds,
        txPowerAt1m = -59
    )

    @Test
    fun estimateDistanceMeters_calculatesExpectedPathLoss() {
        val tracker = ProximityTracker(pathLossExponent = 2.5)
        // At RSSI == txPower (-59), distance should be ~1.0m
        assertEquals(1.0, tracker.estimateDistanceMeters(-59.0, -59), 0.05)
        // At -84 dBm (25 dB below txPower with n=2.5), 10^(25/25) == 10.0m
        assertEquals(10.0, tracker.estimateDistanceMeters(-84.0, -59), 0.05)
    }

    @Test
    fun approachAlert_firesOnceAndRespectsHysteresisAndCooldown() {
        val tracker = ProximityTracker(
            emaAlpha = 1.0, // disable smoothing for exact threshold test
            alertCooldownMs = 30_000L,
            hysteresisMeters = 2.5
        )
        val member = sampleMember(nearMeters = 8f, farMeters = 15f)
        tracker.syncMembers(listOf(member))

        // Strong signal (~2.5m) -> should trigger Approach alert
        val first = tracker.onPacketReceived(member, -69, nowMs = 1_000L)
        assertTrue(first is AlertDecision.Approach)
        assertEquals(ProximityZone.NEAR, tracker.getState(member.id).zone)

        // Still near 2s later -> suppressed (no spam)
        val second = tracker.onPacketReceived(member, -68, nowMs = 3_000L)
        assertNull(second)

        // Leaves slightly past near threshold (9.5m < 8 + 2.5 = 10.5m) -> still suppressed by hysteresis
        assertNull(tracker.onPacketReceived(member, -83, nowMs = 40_000L))
        assertNull(tracker.onPacketReceived(member, -68, nowMs = 45_000L))

        // Leaves well past hysteresis (~14m > 10.5m), then returns near after cooldown -> triggers again!
        assertNull(tracker.onPacketReceived(member, -88, nowMs = 50_000L))
        val retriggered = tracker.onPacketReceived(member, -68, nowMs = 90_000L)
        assertTrue(retriggered is AlertDecision.Approach)
    }

    @Test
    fun awayAlert_doesNotFireBeforeMemberSeenInRange() {
        val tracker = ProximityTracker(emaAlpha = 1.0, farDebounceMs = 4_000L)
        val member = sampleMember(alertNear = false, alertFar = true, farMeters = 15f)
        tracker.syncMembers(listOf(member))

        // Member starts far away (~25m) and stays far -> should NOT trigger Away alert yet
        assertNull(tracker.onPacketReceived(member, -94, nowMs = 1_000L))
        assertNull(tracker.onPacketReceived(member, -94, nowMs = 10_000L))
    }

    @Test
    fun awayAlert_firesAfterDebounceWhenWalkingOutOfSafeZone() {
        val tracker = ProximityTracker(emaAlpha = 1.0, farDebounceMs = 4_000L)
        val member = sampleMember(alertNear = false, alertFar = true, nearMeters = 8f, farMeters = 15f)
        tracker.syncMembers(listOf(member))

        // First seen inside safe range (~3m) -> arms Away alert
        assertNull(tracker.onPacketReceived(member, -71, nowMs = 1_000L))
        assertTrue(tracker.getState(member.id).awayAlertArmed)

        // Walks outside 15m (~25m at -94 dBm): first packet starts debounce timer
        assertNull(tracker.onPacketReceived(member, -94, nowMs = 5_000L))
        // 2s later: still within 4s debounce
        assertNull(tracker.onPacketReceived(member, -94, nowMs = 7_000L))
        // 4.5s later: exceeds debounce -> triggers Away alert!
        val away = tracker.onPacketReceived(member, -94, nowMs = 9_500L)
        assertNotNull(away)
        assertTrue(away is AlertDecision.Away)
        assertFalse((away as AlertDecision.Away).isSignalLost)
    }

    @Test
    fun signalLostAlert_firesAfterTimeoutAndResetsNearSuppression() {
        val tracker = ProximityTracker(emaAlpha = 1.0, alertCooldownMs = 10_000L)
        val member = sampleMember(alertNear = true, alertFar = true, lostTimeoutSeconds = 15)
        tracker.syncMembers(listOf(member))

        // Member is nearby -> triggers Approach alert and arms Away alert
        val nearAlert = tracker.onPacketReceived(member, -66, nowMs = 1_000L)
        assertTrue(nearAlert is AlertDecision.Approach)

        // 10 seconds pass: not yet lost
        assertTrue(tracker.checkTimeouts(listOf(member), nowMs = 11_000L).isEmpty())

        // 16 seconds pass (>= 15s timeout): signal LOST -> fires SignalLost alert!
        val lostAlerts = tracker.checkTimeouts(listOf(member), nowMs = 17_000L)
        assertEquals(1, lostAlerts.size)
        val lost = lostAlerts.first() as AlertDecision.Away
        assertTrue(lost.isSignalLost)
        assertEquals(ProximityZone.LOST, tracker.getState(member.id).zone)

        // Member comes back nearby later -> Approach alert fires again cleanly!
        val returnedNear = tracker.onPacketReceived(member, -66, nowMs = 30_000L)
        assertTrue(returnedNear is AlertDecision.Approach)
    }

    @Test
    fun signalTrend_detectsApproachingAndReceding() {
        val tracker = ProximityTracker(emaAlpha = 1.0)
        val member = sampleMember()
        tracker.syncMembers(listOf(member))

        tracker.onPacketReceived(member, -80, nowMs = 1_000L)
        assertEquals(com.amazfit.familyradar.model.SignalTrend.STEADY, tracker.getState(member.id).trend)

        tracker.onPacketReceived(member, -74, nowMs = 2_000L)
        assertEquals(com.amazfit.familyradar.model.SignalTrend.APPROACHING, tracker.getState(member.id).trend)

        tracker.onPacketReceived(member, -82, nowMs = 3_000L)
        assertEquals(com.amazfit.familyradar.model.SignalTrend.RECEDING, tracker.getState(member.id).trend)
    }

    @Test
    fun amazfitDetector_identifiesWatchesByNameUuidAndManufacturerId() {
        assertTrue(AmazfitDetector.isAmazfitWatch("Amazfit T-Rex 2"))
        assertTrue(AmazfitDetector.isAmazfitWatch("Zepp E Circle"))
        assertTrue(AmazfitDetector.isAmazfitWatch(null, serviceUuids = listOf("0000fee0-0000-1000-8000-00805f9b34fb")))
        assertTrue(AmazfitDetector.isAmazfitWatch("", manufacturerIds = listOf(AmazfitDetector.HUAMI_MANUFACTURER_ID)))
        assertFalse(AmazfitDetector.isAmazfitWatch("Unknown Speaker", listOf("0000180a-0000-1000-8000-00805f9b34fb"), listOf(0x004C)))
    }
}
