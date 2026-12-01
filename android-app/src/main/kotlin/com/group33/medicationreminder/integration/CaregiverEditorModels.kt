package com.group33.medicationreminder.integration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import com.group33.medicationreminder.caregiver.plan.ManagedPlan
import com.group33.medicationreminder.core.data.contract.CaregiverElderContext

internal enum class CaregiverPhotoInbox { PENDING, ALL }

/** Retains drafts across page/configuration changes, only while the authorized context is current. */
internal class CaregiverEditorModels : ViewModel() {
    private val editorStores = mutableMapOf<String, ViewModelStore>()
    private var context: CaregiverElderContext? = null
    var photoInbox: CaregiverPhotoInbox? = null
        private set
    var planToEdit: ManagedPlan? = null
    var deletingPlanId: String? = null

    fun openPhotoInbox(mode: CaregiverPhotoInbox?) { photoInbox = mode }

    fun storeFor(key: String): ViewModelStore = editorStores.getOrPut(key, ::ViewModelStore)

    fun clearEditor(key: String) { editorStores.remove(key)?.clear() }

    fun select(next: CaregiverElderContext?): Boolean {
        val changed = if (next == null) context != null else context?.isCurrentFor(next) != true
        if (changed) {
            photoInbox = null
            planToEdit = null
            deletingPlanId = null
            clearEditors()
        }
        context = next
        return changed
    }

    private fun clearEditors() {
        editorStores.values.forEach(ViewModelStore::clear)
        editorStores.clear()
    }

    override fun onCleared() { clearEditors() }
}
