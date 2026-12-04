package com.group33.medicationreminder.caregiver.plan

import android.content.Context
import com.group33.shared.contract.MedicationView

internal class CaregiverMedicationNames(@Suppress("UNUSED_PARAMETER") context: Context) {
    /** Medication content belongs to the user; changing app language must not translate it. */
    fun display(medication: MedicationView): String = medication.displayName
}
