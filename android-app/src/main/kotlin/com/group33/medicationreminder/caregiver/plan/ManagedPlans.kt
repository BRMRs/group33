package com.group33.medicationreminder.caregiver.plan

import com.group33.medicationreminder.core.data.contract.AccessState
import com.group33.shared.contract.MedicationView
import com.group33.shared.contract.ReminderPlanView

internal data class ManagedPlan(val plan: ReminderPlanView, val medication: MedicationView)
internal data class MedicationPlanGroup(val nameKey: String, val entries: List<ManagedPlan>) {
    val displayName: String get() = entries.first().medication.displayName
}

internal fun PlanBrowserState.medicationPlanGroups(): List<MedicationPlanGroup> {
    if (access != AccessState.AUTHORIZED) return emptyList()
    val names = medications?.takeIf { it.hasLocalData }?.value.orEmpty().associateBy { it.id }
    return items.asSequence()
        .filter { it.active }
        .mapNotNull { plan -> names[plan.medicationId]?.let { ManagedPlan(plan, it) } }
        .sortedByDescending { it.plan.startDate }
        .groupBy { it.medication.displayName.trim().lowercase() }
        .toSortedMap()
        .map { (name, entries) -> MedicationPlanGroup(name, entries) }
}
