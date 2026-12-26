package com.amazfit.familyradar.data

import android.content.Context
import com.amazfit.familyradar.model.FamilyMember
import org.json.JSONArray
import org.json.JSONObject

class MemberRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getMembers(): List<FamilyMember> {
        val raw = prefs.getString(KEY_MEMBERS, "[]") ?: "[]"
        val list = mutableListOf<FamilyMember>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    FamilyMember(
                        id = obj.getString("id"),
                        displayName = obj.getString("displayName"),
                        macAddress = obj.getString("macAddress"),
                        deviceName = obj.optString("deviceName", ""),
                        alertOnNear = obj.optBoolean("alertOnNear", true),
                        alertOnFar = obj.optBoolean("alertOnFar", true),
                        nearThresholdMeters = obj.optDouble("nearThresholdMeters", 8.0).toFloat(),
                        farThresholdMeters = obj.optDouble("farThresholdMeters", 15.0).toFloat(),
                        lostTimeoutSeconds = obj.optInt("lostTimeoutSeconds", 20),
                        txPowerAt1m = obj.optInt("txPowerAt1m", -59)
                    )
                )
            }
        } catch (_: Exception) {
            // Fall back to empty list if corrupted
        }
        return list
    }

    fun saveMembers(members: List<FamilyMember>) {
        val arr = JSONArray()
        for (m in members) {
            val obj = JSONObject().apply {
                put("id", m.id)
                put("displayName", m.displayName)
                put("macAddress", m.normalizedMac)
                put("deviceName", m.deviceName)
                put("alertOnNear", m.alertOnNear)
                put("alertOnFar", m.alertOnFar)
                put("nearThresholdMeters", m.nearThresholdMeters.toDouble())
                put("farThresholdMeters", m.farThresholdMeters.toDouble())
                put("lostTimeoutSeconds", m.lostTimeoutSeconds)
                put("txPowerAt1m", m.txPowerAt1m)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_MEMBERS, arr.toString()).apply()
    }

    fun upsertMember(member: FamilyMember): List<FamilyMember> {
        val current = getMembers().toMutableList()
        val idx = current.indexOfFirst {
            it.id == member.id || it.normalizedMac == member.normalizedMac
        }
        if (idx >= 0) {
            current[idx] = member
        } else {
            current.add(member)
        }
        saveMembers(current)
        return current
    }

    fun deleteMember(memberId: String): List<FamilyMember> {
        val updated = getMembers().filterNot { it.id == memberId }
        saveMembers(updated)
        return updated
    }

    fun isRadarEnabledByUser(): Boolean = prefs.getBoolean(KEY_RADAR_ENABLED, false)

    fun setRadarEnabledByUser(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RADAR_ENABLED, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "amazfit_family_radar_prefs"
        private const val KEY_MEMBERS = "members_json"
        private const val KEY_RADAR_ENABLED = "radar_enabled"
    }
}
