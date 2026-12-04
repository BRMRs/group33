package com.group33.medicationreminder.caregiver.plan

import android.content.Context
import androidx.core.os.ConfigurationCompat
import com.group33.medicationreminder.R
import com.group33.shared.contract.MedicationView

internal class CaregiverMedicationNames(private val context: Context) {
    private val englishNames by lazy {
        context.resources.getStringArray(R.array.c2_medication_english_names).associate { entry ->
            entry.substringBefore('=') to entry.substringAfter('=')
        }
    }

    fun display(medication: MedicationView): String {
        val stored = medication.displayName
        if (ConfigurationCompat.getLocales(context.resources.configuration)[0]?.language != "en") return stored

        val name = stored.trim()
        val verifiedPhotoName = medication.photoId?.let { englishNames["$it|$name"] }
        return verifiedPhotoName ?: englishNames[name] ?: stored
    }
}
