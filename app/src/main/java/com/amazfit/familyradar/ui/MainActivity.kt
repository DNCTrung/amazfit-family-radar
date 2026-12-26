package com.amazfit.familyradar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.amazfit.familyradar.R
import com.amazfit.familyradar.ble.BleProximityService
import com.amazfit.familyradar.ble.NotificationHelper
import com.amazfit.familyradar.data.MemberRepository
import com.amazfit.familyradar.data.RadarRuntimeStore
import com.amazfit.familyradar.databinding.ActivityMainBinding
import com.amazfit.familyradar.model.AlertEvent
import com.amazfit.familyradar.model.AlertType
import com.amazfit.familyradar.model.FamilyMember
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: MemberRepository
    private lateinit var adapter: MemberAdapter

    private var members: List<FamilyMember> = emptyList()
    private var pendingStartAfterPermission = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        if (allGranted) {
            if (pendingStartAfterPermission) {
                pendingStartAfterPermission = false
                startRadarIfReady()
            }
        } else {
            pendingStartAfterPermission = false
            Toast.makeText(
                this,
                "Cần cấp đủ quyền Bluetooth & Thông báo để quét đồng hồ và đẩy rung sang T-Rex 2.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val enableBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (isBluetoothEnabled()) {
            BleProximityService.start(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = MemberRepository(this)
        NotificationHelper.ensureChannels(this)

        setupRecycler()
        setupActions()
        observeRuntimeState()
    }

    override fun onResume() {
        super.onResume()
        refreshMembersFromStorage()
        updateBatteryBanner()
    }

    private fun setupRecycler() {
        adapter = MemberAdapter(
            onToggleNear = { member, enabled ->
                val updated = member.copy(alertOnNear = enabled)
                repository.upsertMember(updated)
                refreshMembersFromStorage()
                BleProximityService.reloadMembers(this)
            },
            onToggleFar = { member, enabled ->
                val updated = member.copy(alertOnFar = enabled)
                repository.upsertMember(updated)
                refreshMembersFromStorage()
                BleProximityService.reloadMembers(this)
            },
            onEdit = { member ->
                MemberEditorDialog.show(this, existing = member) { updated ->
                    repository.upsertMember(updated)
                    refreshMembersFromStorage()
                    BleProximityService.reloadMembers(this)
                }
            },
            onDelete = { member ->
                MaterialAlertDialogBuilder(this)
                    .setTitle("Xóa thành viên?")
                    .setMessage("Ngừng theo dõi đồng hồ của ${member.displayName} (${member.normalizedMac})?")
                    .setNegativeButton("Hủy", null)
                    .setPositiveButton("Xóa") { _, _ ->
                        repository.deleteMember(member.id)
                        refreshMembersFromStorage()
                        BleProximityService.reloadMembers(this)
                    }
                    .show()
            }
        )
        binding.rvMembers.layoutManager = LinearLayoutManager(this)
        binding.rvMembers.adapter = adapter
    }

    private fun setupActions() {
        binding.btnToggleRadar.setOnClickListener {
            if (RadarRuntimeStore.isScanning.value) {
                BleProximityService.stop(this)
            } else {
                startRadarIfReady()
            }
        }

        binding.btnAddWatch.setOnClickListener {
            if (!hasAllRequiredPermissions()) {
                requestRequiredPermissions()
                return@setOnClickListener
            }
            startActivity(Intent(this, ScanWatchActivity::class.java))
        }

        binding.btnTestAlert.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestRequiredPermissions()
                return@setOnClickListener
            }
            val timeStr = NotificationHelper.formatTime()
            val title = "📍 THỬ CẢNH BÁO T-REX 2"
            val body = "Kết nối Zepp OK! Đồng hồ của bạn vừa nhận được rung thử • $timeStr"
            NotificationHelper.postWatchAlert(this, title, body)
            RadarRuntimeStore.recordAlert(
                AlertEvent(
                    memberName = "Kiểm tra hệ thống",
                    type = AlertType.TEST,
                    title = title,
                    message = body
                )
            )
            Toast.makeText(
                this,
                "Đã gửi thông báo thử! Kiểm tra rung trên Amazfit T-Rex 2 (nhớ bật thông báo app trong Zepp).",
                Toast.LENGTH_LONG
            ).show()
        }

        binding.btnOpenGuide.setOnClickListener {
            startActivity(Intent(this, GuideActivity::class.java))
        }

        binding.btnBatterySettings.setOnClickListener {
            requestIgnoreBatteryOptimizations()
        }
    }

    private fun observeRuntimeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    combine(
                        RadarRuntimeStore.isScanning,
                        RadarRuntimeStore.statusText
                    ) { scanning, status -> scanning to status }.collect { (scanning, status) ->
                        renderRadarCard(scanning, status)
                    }
                }
                launch {
                    RadarRuntimeStore.liveStates.collect { states ->
                        adapter.submitData(members, states)
                    }
                }
                launch {
                    RadarRuntimeStore.alertHistory.collect { logs ->
                        renderAlertLogs(logs)
                    }
                }
            }
        }
    }

    private fun renderRadarCard(isScanning: Boolean, statusDetail: String) {
        if (isScanning) {
            binding.tvRadarTitle.text = getString(R.string.status_running)
            binding.tvRadarDetail.text = statusDetail
            binding.btnToggleRadar.text = getString(R.string.btn_stop_radar)
            binding.btnToggleRadar.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.status_lost))
            binding.viewStatusDot.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.status_near))
        } else {
            binding.tvRadarTitle.text = getString(R.string.status_stopped)
            binding.tvRadarDetail.text = statusDetail
            binding.btnToggleRadar.text = getString(R.string.btn_start_radar)
            binding.btnToggleRadar.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_orange))
            binding.viewStatusDot.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.status_unknown))
        }
    }

    private fun renderAlertLogs(logs: List<AlertEvent>) {
        binding.layoutAlertLogs.removeAllViews()
        if (logs.isEmpty()) {
            binding.tvEmptyLogs.visibility = View.VISIBLE
            return
        }
        binding.tvEmptyLogs.visibility = View.GONE
        for (event in logs.take(10)) {
            val tv = TextView(this).apply {
                text = "${event.title}\n${event.message}"
                textSize = 12.5f
                setPadding(24, 18, 24, 18)
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.bg_surface))
                val colorRes = when (event.type) {
                    AlertType.APPROACH -> R.color.status_near
                    AlertType.AWAY -> R.color.status_far
                    AlertType.SIGNAL_LOST -> R.color.status_lost
                    AlertType.TEST -> R.color.status_middle
                }
                setTextColor(ContextCompat.getColor(this@MainActivity, colorRes))
            }
            val lp = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 12
            }
            binding.layoutAlertLogs.addView(tv, lp)
        }
    }

    private fun refreshMembersFromStorage() {
        members = repository.getMembers()
        binding.tvEmptyMembers.visibility = if (members.isEmpty()) View.VISIBLE else View.GONE
        adapter.submitData(members, RadarRuntimeStore.liveStates.value)
    }

    private fun startRadarIfReady() {
        if (!hasAllRequiredPermissions()) {
            pendingStartAfterPermission = true
            requestRequiredPermissions()
            return
        }
        if (!isBluetoothEnabled()) {
            val enableIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBluetoothLauncher.launch(enableIntent)
            return
        }
        BleProximityService.start(this)
    }

    private fun isBluetoothEnabled(): Boolean {
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        return btManager.adapter?.isEnabled == true
    }

    private fun requiredPermissions(): Array<String> {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return perms.toTypedArray()
    }

    private fun hasAllRequiredPermissions(): Boolean {
        return requiredPermissions().all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestRequiredPermissions() {
        permissionLauncher.launch(requiredPermissions())
    }

    private fun updateBatteryBanner() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        binding.cardBatteryTip.visibility = if (ignoring) View.GONE else View.VISIBLE
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}
