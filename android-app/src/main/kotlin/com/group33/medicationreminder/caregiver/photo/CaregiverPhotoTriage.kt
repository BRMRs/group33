package com.group33.medicationreminder.caregiver.photo

import android.content.Context
import com.group33.medicationreminder.core.data.contract.CaregiverElderContext

/** A local inbox preference. Photo access and plan associations still come from the repositories. */
internal class CaregiverPhotoTriage(context: Context) {
    private val preferences = context.getSharedPreferences("caregiver_photo_triage", Context.MODE_PRIVATE)

    fun dismissedPhotos(context: CaregiverElderContext): Set<String> =
        preferences.getStringSet(key(context), emptySet()).orEmpty()

    fun setDismissed(context: CaregiverElderContext, photoId: String, dismissed: Boolean) {
        val updated = dismissedPhotos(context).toMutableSet()
        val changed = if (dismissed) updated.add(photoId) else updated.remove(photoId)
        if (!changed) return
        val editor = preferences.edit()
        val key = key(context)
        if (updated.isEmpty()) editor.remove(key) else editor.putStringSet(key, updated)
        editor.apply()
    }

    private fun key(context: CaregiverElderContext): String = with(context.scope) {
        listOf(environmentId, installationId, userId, context.elderId)
            .joinToString("") { "${it.length}:$it" }
    }
}
