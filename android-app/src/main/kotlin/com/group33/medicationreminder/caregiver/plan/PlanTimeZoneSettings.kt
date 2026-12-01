package com.group33.medicationreminder.caregiver.plan

import android.content.Context
import com.group33.medicationreminder.core.data.contract.CaregiverElderContext
import java.time.ZoneId

internal const val DEFAULT_PLAN_TIME_ZONE = "Asia/Shanghai"

internal class PlanTimeZoneSettings(context: Context) {
    private val preferences = context.getSharedPreferences("caregiver_plan_time_zones", Context.MODE_PRIVATE)

    fun zoneFor(elder: CaregiverElderContext): String =
        preferences.getString(key(elder), null)?.takeIf { it in ZoneId.getAvailableZoneIds() }
            ?: DEFAULT_PLAN_TIME_ZONE

    fun setZone(elder: CaregiverElderContext, zone: String) {
        require(zone in ZoneId.getAvailableZoneIds())
        preferences.edit().putString(key(elder), zone).apply()
    }

    private fun key(elder: CaregiverElderContext): String = with(elder.scope) {
        listOf(environmentId, installationId, userId, elder.relationshipId, elder.elderId)
            .joinToString("") { "${it.length}:$it" }
    }
}
