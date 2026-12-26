package com.amazfit.familyradar.ble

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.amazfit.familyradar.data.MemberRepository
import com.amazfit.familyradar.data.RadarRuntimeStore
import com.amazfit.familyradar.engine.AlertDecision
import com.amazfit.familyradar.engine.ProximityTracker
import com.amazfit.familyradar.model.AlertEvent
import com.amazfit.familyradar.model.AlertType
import com.amazfit.familyradar.model.FamilyMember
import java.util.Locale

class BleProximityService : Service() {

    private lateinit var repository: MemberRepository
    private lateinit var localRadarServer: LocalRadarServer
    private val tracker = ProximityTracker()
    private val handler = Handler(Looper.getMainLooper())

    private var scanner: BluetoothLeScanner? = null
    private var isBleScanning = false
    private var membersCache: List<FamilyMember> = emptyList()
    private var membersByMac: Map<String, FamilyMember> = emptyMap()

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val timeoutAlerts = tracker.checkTimeouts(membersCache, now)
            for (alert in timeoutAlerts) {
                dispatchAlert(alert, now)
            }
            RadarRuntimeStore.updateLiveStates(tracker.getAllStates())
            handler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    // Android throttles continuous BLE scans after 30 minutes; refresh every 20 minutes.
    private val scanRestartRunnable = object : Runnable {
        override fun run() {
            if (isBleScanning) {
                stopBleScan()
                startBleScan()
            }
            handler.postDelayed(this, SCAN_REFRESH_INTERVAL_MS)
        }
    }

    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_ON -> {
                    startBleScan()
                }
                BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                    stopBleScan()
                    RadarRuntimeStore.setScanning(false, "Bluetooth đang tắt — hãy bật lại Bluetooth")
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (res in results) {
                handleScanResult(res)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isBleScanning = false
            RadarRuntimeStore.setScanning(false, "Lỗi quét BLE (mã $errorCode) — đang thử lại...")
            handler.postDelayed({ startBleScan() }, 5_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = MemberRepository(this)
        localRadarServer = LocalRadarServer(repository)
        NotificationHelper.ensureChannels(this)
        registerReceiver(
            bluetoothStateReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                repository.setRadarEnabledByUser(false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RELOAD_MEMBERS -> {
                reloadMembers()
                if (isBleScanning) {
                    stopBleScan()
                    startBleScan()
                }
                updateForegroundNotification()
                return START_STICKY
            }
            else -> {
                reloadMembers()
                startInForeground()
                localRadarServer.start()
                repository.setRadarEnabledByUser(true)
                startBleScan()
                handler.removeCallbacks(tickRunnable)
                handler.postDelayed(tickRunnable, TICK_INTERVAL_MS)
                handler.removeCallbacks(scanRestartRunnable)
                handler.postDelayed(scanRestartRunnable, SCAN_REFRESH_INTERVAL_MS)
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(scanRestartRunnable)
        stopBleScan()
        localRadarServer.stop()
        try {
            unregisterReceiver(bluetoothStateReceiver)
        } catch (_: Exception) {
        }
        RadarRuntimeStore.setScanning(false, "Radar đang tắt")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startInForeground() {
        val notification = NotificationHelper.buildForegroundNotification(
            context = this,
            trackedCount = membersCache.size,
            detail = "Đang quét sóng BLE đồng hồ gia đình (offline)"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun updateForegroundNotification() {
        val notification = NotificationHelper.buildForegroundNotification(
            context = this,
            trackedCount = membersCache.size,
            detail = if (isBleScanning) {
                "Đang quét sóng BLE đồng hồ gia đình (offline)"
            } else {
                "Đang chờ Bluetooth sẵn sàng..."
            }
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.notify(NotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
    }

    private fun reloadMembers() {
        membersCache = repository.getMembers()
        membersByMac = membersCache.associateBy { it.normalizedMac }
        tracker.syncMembers(membersCache)
        RadarRuntimeStore.updateLiveStates(tracker.getAllStates())
    }

    private fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        if (!hasScanPermission()) {
            RadarRuntimeStore.setScanning(false, "Thiếu quyền quét Bluetooth — mở app để cấp quyền")
            return
        }
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = btManager.adapter
        if (adapter == null || !adapter.isEnabled) {
            RadarRuntimeStore.setScanning(false, "Bluetooth đang tắt — hãy bật Bluetooth")
            return
        }

        scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            RadarRuntimeStore.setScanning(false, "Thiết bị không hỗ trợ Bluetooth LE Scanner")
            return
        }

        if (isBleScanning) return

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .setReportDelay(0L)
            .build()

        // Non-empty hardware ScanFilter list is REQUIRED by Android 8.1+ to keep scanning when screen is OFF
        val filters = membersCache.mapNotNull { member ->
            val mac = member.normalizedMac
            if (BluetoothAdapter.checkBluetoothAddress(mac)) {
                ScanFilter.Builder().setDeviceAddress(mac).build()
            } else {
                null
            }
        }

        try {
            if (filters.isNotEmpty()) {
                scanner?.startScan(filters, settings, scanCallback)
            } else {
                scanner?.startScan(null, settings, scanCallback)
            }
            isBleScanning = true
            RadarRuntimeStore.setScanning(
                true,
                if (membersCache.isEmpty()) {
                    "Radar bật — hãy thêm đồng hồ người thân để theo dõi"
                } else {
                    "Đang quét ngầm (kể cả khi tắt màn hình) • ${membersCache.size} thành viên"
                }
            )
            updateForegroundNotification()
        } catch (e: SecurityException) {
            isBleScanning = false
            RadarRuntimeStore.setScanning(false, "Bị chặn quyền Bluetooth: ${e.message}")
        } catch (e: Exception) {
            isBleScanning = false
            RadarRuntimeStore.setScanning(false, "Không khởi động được BLE: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        if (!isBleScanning) return
        try {
            if (hasScanPermission()) {
                scanner?.stopScan(scanCallback)
            }
        } catch (_: Exception) {
        }
        isBleScanning = false
    }

    private fun handleScanResult(result: ScanResult) {
        val mac = result.device?.address?.uppercase(Locale.US) ?: return
        val member = membersByMac[mac] ?: return
        val now = System.currentTimeMillis()
        val decision = tracker.onPacketReceived(member, result.rssi, now)
        if (decision != null) {
            dispatchAlert(decision, now)
        }
    }

    private fun dispatchAlert(decision: AlertDecision, nowMs: Long) {
        val timeStr = NotificationHelper.formatTime(nowMs)
        when (decision) {
            is AlertDecision.Approach -> {
                val distStr = String.format(Locale.US, "%.1f", decision.distanceMeters)
                val title = "📍 ĐẾN GẦN: ${decision.member.displayName}"
                val body = "Cách khoảng ~${distStr}m (${decision.rssi} dBm) • $timeStr"
                NotificationHelper.postWatchAlert(this, title, body)
                RadarRuntimeStore.recordAlert(
                    AlertEvent(
                        memberName = decision.member.displayName,
                        type = AlertType.APPROACH,
                        title = title,
                        message = body,
                        timestampMs = nowMs
                    )
                )
            }
            is AlertDecision.Away -> {
                val (type, title, body) = if (decision.isSignalLost) {
                    Triple(
                        AlertType.SIGNAL_LOST,
                        "⚠️ MẤT TÍN HIỆU: ${decision.member.displayName}",
                        "Không thấy sóng đồng hồ quá ${decision.member.lostTimeoutSeconds}s • $timeStr"
                    )
                } else {
                    val distStr = decision.distanceMeters?.let {
                        String.format(Locale.US, "%.1f", it)
                    } ?: ">${decision.member.farThresholdMeters.toInt()}"
                    Triple(
                        AlertType.AWAY,
                        "⚠️ ĐI XA: ${decision.member.displayName}",
                        "Ra khỏi vùng an toàn (~${distStr}m > ${decision.member.farThresholdMeters.toInt()}m) • $timeStr"
                    )
                }
                NotificationHelper.postWatchAlert(this, title, body)
                RadarRuntimeStore.recordAlert(
                    AlertEvent(
                        memberName = decision.member.displayName,
                        type = type,
                        title = title,
                        message = body,
                        timestampMs = nowMs
                    )
                )
            }
        }
    }

    companion object {
        const val ACTION_START = "com.amazfit.familyradar.action.START"
        const val ACTION_STOP = "com.amazfit.familyradar.action.STOP"
        const val ACTION_RELOAD_MEMBERS = "com.amazfit.familyradar.action.RELOAD_MEMBERS"

        private const val TICK_INTERVAL_MS = 1_000L
        private const val SCAN_REFRESH_INTERVAL_MS = 20 * 60 * 1000L

        fun start(context: Context) {
            val intent = Intent(context, BleProximityService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BleProximityService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun reloadMembers(context: Context) {
            if (!RadarRuntimeStore.isScanning.value) return
            val intent = Intent(context, BleProximityService::class.java).apply {
                action = ACTION_RELOAD_MEMBERS
            }
            context.startService(intent)
        }
    }
}
