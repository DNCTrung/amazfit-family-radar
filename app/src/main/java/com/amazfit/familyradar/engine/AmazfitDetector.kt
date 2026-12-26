package com.amazfit.familyradar.engine

/**
 * Identifies Amazfit / Zepp / Huami BLE wearables from advertised name,
 * BLE Service UUIDs (0xFEE0 / 0xFEE1 / 0xFEE7), or Huami SIG Manufacturer ID (0x0157).
 */
object AmazfitDetector {

    // Anhui Huami Information Technology Co., Ltd. Bluetooth SIG Company Identifier
    const val HUAMI_MANUFACTURER_ID = 0x0157

    private val AMAZFIT_NAME_KEYWORDS = listOf(
        "amazfit",
        "zepp",
        "t-rex",
        "trex",
        "gtr",
        "gts",
        "bip",
        "balance",
        "cheetah",
        "falcon",
        "helio",
        "active",
        "mi band",
        "smart band",
        "xiaomi smart band"
    )

    private val HUAMI_SERVICE_UUID_PREFIXES = listOf(
        "0000fee0",
        "0000fee1",
        "0000fee7"
    )

    fun isAmazfitWatch(
        deviceName: String?,
        serviceUuids: List<String> = emptyList(),
        manufacturerIds: List<Int> = emptyList()
    ): Boolean {
        if (HUAMI_MANUFACTURER_ID in manufacturerIds) {
            return true
        }
        val lowerName = deviceName?.trim()?.lowercase().orEmpty()
        if (lowerName.isNotEmpty() && AMAZFIT_NAME_KEYWORDS.any { lowerName.contains(it) }) {
            return true
        }
        return serviceUuids.any { uuid ->
            val lower = uuid.lowercase()
            HUAMI_SERVICE_UUID_PREFIXES.any { lower.startsWith(it) }
        }
    }
}
