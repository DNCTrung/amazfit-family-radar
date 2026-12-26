package com.amazfit.familyradar.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.amazfit.familyradar.R
import com.amazfit.familyradar.databinding.ItemMemberBinding
import com.amazfit.familyradar.model.FamilyMember
import com.amazfit.familyradar.model.MemberLiveState
import com.amazfit.familyradar.model.ProximityZone
import java.util.Locale

class MemberAdapter(
    private val onToggleNear: (FamilyMember, Boolean) -> Unit,
    private val onToggleFar: (FamilyMember, Boolean) -> Unit,
    private val onEdit: (FamilyMember) -> Unit,
    private val onDelete: (FamilyMember) -> Unit
) : RecyclerView.Adapter<MemberAdapter.MemberViewHolder>() {

    private var members: List<FamilyMember> = emptyList()
    private var liveStates: Map<String, MemberLiveState> = emptyMap()

    fun submitData(newMembers: List<FamilyMember>, newStates: Map<String, MemberLiveState>) {
        members = newMembers
        liveStates = newStates
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MemberViewHolder {
        val binding = ItemMemberBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MemberViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MemberViewHolder, position: Int) {
        val member = members[position]
        holder.bind(member, liveStates[member.id])
    }

    override fun getItemCount(): Int = members.size

    inner class MemberViewHolder(private val binding: ItemMemberBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(member: FamilyMember, state: MemberLiveState?) {
            val ctx = binding.root.context
            binding.tvMemberName.text = member.displayName
            val watchLabel = member.deviceName.ifBlank { "Đồng hồ Amazfit" }
            binding.tvDeviceMeta.text = "$watchLabel • ${member.normalizedMac}"

            val zone = state?.zone ?: ProximityZone.UNKNOWN
            val dist = state?.estimatedDistanceMeters

            val (badgeText, textColorRes, bgColorRes) = when (zone) {
                ProximityZone.NEAR -> Triple(
                    "GẦN • ~${formatDist(dist)}m",
                    R.color.status_near,
                    R.color.status_near_bg
                )
                ProximityZone.MIDDLE -> Triple(
                    "AN TOÀN • ~${formatDist(dist)}m",
                    R.color.status_middle,
                    R.color.status_middle_bg
                )
                ProximityZone.FAR -> Triple(
                    "ĐI XA • ~${formatDist(dist)}m",
                    R.color.status_far,
                    R.color.status_far_bg
                )
                ProximityZone.LOST -> Triple(
                    "MẤT SÓNG",
                    R.color.status_lost,
                    R.color.status_lost_bg
                )
                ProximityZone.UNKNOWN -> Triple(
                    "Đang tìm...",
                    R.color.status_unknown,
                    R.color.status_unknown_bg
                )
            }

            binding.tvZoneBadge.text = badgeText
            binding.tvZoneBadge.setTextColor(ContextCompat.getColor(ctx, textColorRes))
            binding.tvZoneBadge.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, bgColorRes))

            binding.tvSignalDetails.text = if (state != null && state.lastSeenMs > 0L) {
                val agoSec = ((System.currentTimeMillis() - state.lastSeenMs) / 1000L).coerceAtLeast(0L)
                val rssiText = state.smoothedRssi?.let { "${it.toInt()} dBm" } ?: "—"
                "Sóng BLE: $rssiText • Thấy lần cuối: ${agoSec}s trước • Mất sóng sau ${member.lostTimeoutSeconds}s"
            } else {
                "Chưa nhận được sóng Bluetooth từ đồng hồ này"
            }

            // Update switches cleanly without firing old listeners
            binding.swAlertNear.setOnCheckedChangeListener(null)
            binding.swAlertNear.text = "Đến gần (≤${member.nearThresholdMeters.toInt()}m)"
            binding.swAlertNear.isChecked = member.alertOnNear
            binding.swAlertNear.setOnCheckedChangeListener { _, checked ->
                onToggleNear(member, checked)
            }

            binding.swAlertFar.setOnCheckedChangeListener(null)
            binding.swAlertFar.text = "Đi xa (>${member.farThresholdMeters.toInt()}m)"
            binding.swAlertFar.isChecked = member.alertOnFar
            binding.swAlertFar.setOnCheckedChangeListener { _, checked ->
                onToggleFar(member, checked)
            }

            binding.btnEditMember.setOnClickListener { onEdit(member) }
            binding.btnDeleteMember.setOnClickListener { onDelete(member) }
        }

        private fun formatDist(dist: Double?): String {
            return dist?.let { String.format(Locale.US, "%.1f", it) } ?: "?"
        }
    }
}
