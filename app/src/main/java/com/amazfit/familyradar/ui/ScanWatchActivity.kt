package com.amazfit.familyradar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.amazfit.familyradar.ble.BleProximityService
import com.amazfit.familyradar.data.MemberRepository
import com.amazfit.familyradar.databinding.ActivityScanWatchBinding
import com.amazfit.familyradar.databinding.ItemScannedDeviceBinding
import com.amazfit.familyradar.engine.AmazfitDetector
import com.amazfit.familyradar.engine.ProximityTracker
import java.util.Locale

data class ScannedDeviceItem(
    val mac: String,
    val name: String,
    val rssi: Int,
    val isAmazfit: Boolean,
    val lastSeenMs: Long
)

class ScanWatchActivity : AppCompatActivity() {

    private lateinit var binding: ActivityScanWatchBinding
    private lateinit var repository: MemberRepository
    private val distanceHelper = ProximityTracker()
    private val handler = Handler(Looper.getMainLooper())

    private var scanner: BluetoothLeScanner? = null
    private var isScanning = false
    private val discoveredMap = LinkedHashMap<String, ScannedDeviceItem>()
    private lateinit var listAdapter: ScannedDeviceAdapter

    private val stopScanRunnable = Runnable { stopScanning() }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val mac = device.address?.uppercase(Locale.US) ?: return
            val record = result.scanRecord

            val advName = record?.deviceName ?: safeDeviceName(device) ?: ""
            val uuids = record?.serviceUuids?.map { it.uuid.toString() }.orEmpty()
            val mfgIds = mutableListOf<Int>()
            val sparse = record?.manufacturerSpecificData
            if (sparse != null) {
                for (i in 0 until sparse.size()) {
                    mfgIds.add(sparse.keyAt(i))
                }
            }

            val isAmazfit = AmazfitDetector.isAmazfitWatch(advName, uuids, mfgIds)
            val existing = discoveredMap[mac]
            val bestName = advName.ifBlank { existing?.name ?: "Thiết bị BLE chưa đặt tên" }

            discoveredMap[mac] = ScannedDeviceItem(
                mac = mac,
                name = bestName,
                rssi = result.rssi,
                isAmazfit = isAmazfit || (existing?.isAmazfit == true),
                lastSeenMs = System.currentTimeMillis()
            )
            updateList()
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            binding.progressScan.visibility = View.GONE
            Toast.makeText(
                this@ScanWatchActivity,
                "Lỗi quét Bluetooth (mã $errorCode)",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityScanWatchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = MemberRepository(this)

        listAdapter = ScannedDeviceAdapter { item ->
            stopScanning()
            MemberEditorDialog.show(
                context = this,
                prefillMac = item.mac,
                prefillDeviceName = item.name
            ) { saved ->
                repository.upsertMember(saved)
                BleProximityService.reloadMembers(this)
                Toast.makeText(this, "Đã thêm ${saved.displayName}", Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        binding.rvScannedDevices.layoutManager = LinearLayoutManager(this)
        binding.rvScannedDevices.adapter = listAdapter

        binding.btnBack.setOnClickListener { finish() }
        binding.btnRescan.setOnClickListener {
            discoveredMap.clear()
            updateList()
            startScanning()
        }
        binding.btnManualAdd.setOnClickListener {
            stopScanning()
            MemberEditorDialog.show(this) { saved ->
                repository.upsertMember(saved)
                BleProximityService.reloadMembers(this)
                Toast.makeText(this, "Đã thêm ${saved.displayName}", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startScanning()
    }

    override fun onStop() {
        stopScanning()
        super.onStop()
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
    private fun safeDeviceName(device: android.bluetooth.BluetoothDevice): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
            ) {
                null
            } else {
                device.name
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun startScanning() {
        if (!hasScanPermission()) {
            Toast.makeText(this, "Chưa có quyền quét Bluetooth", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = btManager.adapter
        if (adapter == null || !adapter.isEnabled) {
            Toast.makeText(this, "Vui lòng bật Bluetooth trước khi quét", Toast.LENGTH_LONG).show()
            return
        }
        scanner = adapter.bluetoothLeScanner
        if (scanner == null) return

        stopScanning()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner?.startScan(null, settings, scanCallback)
            isScanning = true
            binding.progressScan.visibility = View.VISIBLE
            handler.removeCallbacks(stopScanRunnable)
            handler.postDelayed(stopScanRunnable, 20_000L)
        } catch (e: Exception) {
            Toast.makeText(this, "Không thể quét: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScanning() {
        handler.removeCallbacks(stopScanRunnable)
        if (isScanning) {
            try {
                if (hasScanPermission()) {
                    scanner?.stopScan(scanCallback)
                }
            } catch (_: Exception) {
            }
            isScanning = false
        }
        binding.progressScan.visibility = View.GONE
    }

    private fun updateList() {
        // Prioritize Amazfit/Zepp watches first, then sort by strongest RSSI
        val sorted = discoveredMap.values.sortedWith(
            compareByDescending<ScannedDeviceItem> { it.isAmazfit }
                .thenByDescending { it.rssi }
        )
        listAdapter.submit(sorted)
    }

    inner class ScannedDeviceAdapter(
        private val onClick: (ScannedDeviceItem) -> Unit
    ) : RecyclerView.Adapter<ScannedDeviceAdapter.VH>() {

        private var items: List<ScannedDeviceItem> = emptyList()

        fun submit(newItems: List<ScannedDeviceItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemScannedDeviceBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.binding.tvScannedName.text = item.name
            holder.binding.tvScannedMac.text = item.mac
            holder.binding.tvAmazfitTag.visibility = if (item.isAmazfit) View.VISIBLE else View.GONE

            val dist = distanceHelper.estimateDistanceMeters(item.rssi.toDouble(), -59)
            holder.binding.tvScannedDist.text = String.format(Locale.US, "~%.1fm", dist)
            holder.binding.tvScannedRssi.text = "${item.rssi} dBm"

            holder.binding.root.setOnClickListener { onClick(item) }
        }

        override fun getItemCount(): Int = items.size

        inner class VH(val binding: ItemScannedDeviceBinding) :
            RecyclerView.ViewHolder(binding.root)
    }
}
