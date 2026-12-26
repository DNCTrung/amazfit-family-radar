package com.amazfit.familyradar.ui

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.view.LayoutInflater
import android.widget.Toast
import com.amazfit.familyradar.databinding.DialogEditMemberBinding
import com.amazfit.familyradar.model.FamilyMember
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.max

object MemberEditorDialog {

    fun show(
        context: Context,
        existing: FamilyMember? = null,
        prefillMac: String = "",
        prefillDeviceName: String = "",
        onSave: (FamilyMember) -> Unit
    ) {
        val binding = DialogEditMemberBinding.inflate(LayoutInflater.from(context))

        val initialName = existing?.displayName ?: ""
        val initialMac = existing?.normalizedMac ?: prefillMac.trim().uppercase()
        val initialDevice = existing?.deviceName ?: prefillDeviceName
        val initialNear = existing?.nearThresholdMeters ?: 8f
        val initialFar = max(existing?.farThresholdMeters ?: 15f, initialNear + 2f).coerceIn(5f, 30f)
        val initialLost = existing?.lostTimeoutSeconds ?: 20

        binding.etDisplayName.setText(initialName)
        binding.etMacAddress.setText(initialMac)
        binding.etDeviceName.setText(initialDevice)
        binding.swDialogNear.isChecked = existing?.alertOnNear ?: true
        binding.swDialogFar.isChecked = existing?.alertOnFar ?: true
        binding.sliderNear.value = initialNear.coerceIn(2f, 25f)
        binding.sliderFar.value = initialFar.coerceIn(5f, 30f)
        binding.sliderLostTimeout.value = initialLost.toFloat().coerceIn(10f, 60f)

        fun updateLabels() {
            binding.tvNearLabel.text = "Ngưỡng đến gần: ≤ ${binding.sliderNear.value.toInt()}m"
            binding.tvFarLabel.text = "Ngưỡng đi xa: > ${binding.sliderFar.value.toInt()}m"
            binding.tvLostTimeoutLabel.text = "Báo mất tín hiệu sau: ${binding.sliderLostTimeout.value.toInt()} giây"
        }
        updateLabels()

        binding.sliderNear.addOnChangeListener { _, value, _ ->
            if (binding.sliderFar.value <= value) {
                binding.sliderFar.value = (value + 2f).coerceAtMost(30f)
            }
            updateLabels()
        }
        binding.sliderFar.addOnChangeListener { _, value, _ ->
            if (binding.sliderNear.value >= value) {
                binding.sliderNear.value = (value - 2f).coerceAtLeast(2f)
            }
            updateLabels()
        }
        binding.sliderLostTimeout.addOnChangeListener { _, _, _ -> updateLabels() }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(if (existing == null) "Thêm đồng hồ người thân" else "Cài đặt thành viên")
            .setView(binding.root)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Lưu", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = binding.etDisplayName.text?.toString()?.trim().orEmpty()
                val mac = binding.etMacAddress.text?.toString()?.trim()?.uppercase().orEmpty()
                val devName = binding.etDeviceName.text?.toString()?.trim().orEmpty()

                if (name.isEmpty()) {
                    Toast.makeText(context, "Vui lòng nhập tên thành viên", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (!BluetoothAdapter.checkBluetoothAddress(mac)) {
                    Toast.makeText(
                        context,
                        "Địa chỉ MAC không hợp lệ (định dạng AA:BB:CC:DD:EE:FF)",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }

                val member = (existing ?: FamilyMember(displayName = name, macAddress = mac)).copy(
                    displayName = name,
                    macAddress = mac,
                    deviceName = devName,
                    alertOnNear = binding.swDialogNear.isChecked,
                    alertOnFar = binding.swDialogFar.isChecked,
                    nearThresholdMeters = binding.sliderNear.value,
                    farThresholdMeters = max(binding.sliderFar.value, binding.sliderNear.value + 1f),
                    lostTimeoutSeconds = binding.sliderLostTimeout.value.toInt()
                )
                onSave(member)
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
