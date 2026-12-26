package com.amazfit.familyradar.ble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.amazfit.familyradar.data.MemberRepository

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val repo = MemberRepository(context)
        if (repo.isRadarEnabledByUser() && repo.getMembers().isNotEmpty()) {
            try {
                BleProximityService.start(context)
            } catch (_: Exception) {
                // On Android 14+, starting connectedDevice FGS from boot may require active Bluetooth permission
            }
        }
    }
}
