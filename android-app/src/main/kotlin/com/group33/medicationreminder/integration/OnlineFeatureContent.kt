package com.group33.medicationreminder.integration

import android.content.DialogInterface
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.group33.medicationreminder.Group33Application
import com.group33.medicationreminder.R
import com.group33.medicationreminder.caregiver.CaregiverSettingsPresentation
import com.group33.medicationreminder.caregiver.CaregiverSettingsSection
import com.group33.medicationreminder.caregiver.CaregiverDestination
import com.group33.medicationreminder.caregiver.PairingRequestScreen
import com.group33.medicationreminder.caregiver.PairingWorkflowViewModel
import com.group33.medicationreminder.caregiver.plan.*
import com.group33.medicationreminder.caregiver.photo.*
import com.group33.medicationreminder.core.data.contract.*
import com.group33.medicationreminder.databinding.CaregiverPlanCardBinding
import com.group33.medicationreminder.databinding.CaregiverPhotoInboxBinding
import com.group33.medicationreminder.elder.photo.CaregiverPhotoTarget
import com.group33.medicationreminder.elder.ElderCareSettingsSheet
import com.group33.medicationreminder.elder.photo.CaregiverPlanPhotoSource
import com.group33.shared.contract.*
import com.group33.shared.model.UserRole
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/** Reusable business content in the real role Activities, independent of the login implementation. */
internal class OnlineFeatureContent private constructor(
    private val activity: AppCompatActivity,
    host: FrameLayout,
    private val role: UserRole,
    private val model: ChainViewModel,
    private val services: ChainServices,
    private val newPlanAction: View?,
    private val onPendingPhotos: (Int) -> Unit,
    private val capturePlanPhoto: (CaregiverElderContext, CaregiverPlanPhotoSource) -> Unit,
    private val openSettingsDetail: (Int, View, View) -> Unit,
    private val navigate: (CaregiverDestination) -> Unit,
) {
    private val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; host.addView(this) }
    private val photoNotice = activity.findViewById<View>(R.id.c2_photo_inbox_notice)
    private val pageContainer = activity.findViewById<View>(R.id.page_container) as? MaterialCardView
    private val pageContent = pageContainer?.getChildAt(0)
    private val caregiverProfile = activity.findViewById<ViewGroup>(R.id.c1_settings_profile)
    private val caregiverFooter = activity.findViewById<LinearLayout>(R.id.c1_settings_footer)
    private val caregiverFooterSpace = activity.findViewById<View>(R.id.c1_settings_footer_space)
    private val pagePadding = pageContent?.paddingTop ?: 0
    private val planEmptyState = activity.findViewById<View>(R.id.c2_plan_empty_state)
    private val inboxView = activity.findViewById<View>(R.id.c2_photo_inbox_screen)
        ?.let(CaregiverPhotoInboxBinding::bind)
    private val photoTriage by lazy { CaregiverPhotoTriage(activity) }
    private val planTimeZones by lazy { PlanTimeZoneSettings(activity) }
    private val planDoseText by lazy { PlanDoseText(activity) }
    private val medicationNames by lazy { CaregiverMedicationNames(activity) }
    private var photoFeedback: Snackbar? = null
    private var deleteConfirmation: androidx.appcompat.app.AlertDialog? = null
    private var photoSourceChoice: androidx.appcompat.app.AlertDialog? = null
    private fun dp(n: Int) = (n * activity.resources.displayMetrics.density).toInt()
    private fun section() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; column.addView(this) }
    private fun text(parent: LinearLayout, resource: Int? = null) = TextView(activity).apply {
        textSize = if (role == UserRole.ELDER) 24f else 18f
        setPadding(0, dp(8), 0, dp(8)); resource?.let(::setText); parent.addView(this)
    }
    private fun button(parent: LinearLayout, resource: Int, action: () -> Unit) = MaterialButton(activity).apply {
        setText(resource); minHeight = dp(if (role == UserRole.ELDER) 64 else 56)
        setOnClickListener { action() }; parent.addView(this)
    }
    private val identity = text(column)
    private val status = text(column).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private val controls = section()
    private val planTimeZoneButton = if (role == UserRole.CAREGIVER)
        button(controls, R.string.c2_plan_execution_zone) { openPlanTimeZoneSettings() } else null
    private val pairing = section()
    private val requests = section()
    private val relationships = section()
    private var renderedRelationships: List<CareRelationshipView>? = null
    private var revokeFeedback: Snackbar? = null
    private val data = section()
    private val planPhotos = if (role == UserRole.CAREGIVER)
        CaregiverPlanPhotos(activity, data, services.photos, ::canOpenPlanPhoto) else null
    private val editor = PlanEditorView(activity).apply { visibility = View.GONE; column.addView(this) }
    private val doseHost = section()
    private val dosePanel = if (role == UserRole.CAREGIVER && services.caregiverDashboard != null && services.doseEvents != null)
        com.group33.medicationreminder.caregiver.CaregiverDosePanel(activity, doseHost, services.caregiverDashboard, services.doseEvents)
        else null
    private val code: TextView
    private val signOutPanel = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        host.addView(this)
    }
    private val signOutStatus = text(signOutPanel).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val retrySignOut = button(signOutPanel, R.string.chain_retry_sign_out) { model.logout() }
    private val checkElderSubmission = if (role == UserRole.ELDER)
        button(controls, R.string.chain_recover) { model.recover() } else null
    private var editorKey: String? = null
    private val editorModels = ViewModelProvider(activity)[CaregiverEditorModels::class.java]
    private var destination = CaregiverDestination.PLANS
    private var signedIn = false
    private var elderCareSettings: ElderCareSettingsSheet? = null
    private var caregiverPairingSection: CaregiverSettingsSection? = null
    private var caregiverRelationshipsSection: CaregiverSettingsSection? = null
    private var caregiverDataSection: CaregiverSettingsSection? = null
    private var caregiverPreferencesSection: CaregiverSettingsSection? = null
    private var caregiverCareGroup: LinearLayout? = null
    private var caregiverAppGroup: LinearLayout? = null
    private val caregiverDataButtons = mutableListOf<MaterialButton>()
    private var caregiverDataStatus: TextView? = null
    private var caregiverDataProgress: Int? = null

    init {
        if (role == UserRole.CAREGIVER) {
            newPlanAction?.setOnClickListener { choosePlanPhotoSource() }
            photoNotice?.setOnClickListener { openPhotoInbox(CaregiverPhotoInbox.PENDING) }
            inboxView?.apply {
                ViewCompat.setAccessibilityHeading(c2InboxHeading, true)
                c2InboxBack.setOnClickListener { backToPlanList() }
                c2InboxPhoto.setOnClickListener { model.createPlanForViewedPhoto() }
                c2InboxPager.updateLayoutParams {
                    height = dp((activity.resources.configuration.screenHeightDp * .52).toInt().coerceIn(240, 480))
                }
            }
            column.removeView(data)
            column.addView(data, column.indexOfChild(identity) + 1)
            column.removeView(controls)
            column.addView(controls, column.indexOfChild(relationships) + 1)
            caregiverProfile?.let {
                column.removeView(identity)
                CaregiverSettingsPresentation.profile(it, identity)
            }
            CaregiverSettingsPresentation.controls(controls)
            controls.getChildAt(0).isVisible = false
            controls.setBackgroundResource(R.drawable.c1_settings_card)
            controls.setPadding(dp(16), 0, dp(16), dp(12))
            activity.findViewById<View>(R.id.c1_language_card)?.let { language ->
                (language.parent as? ViewGroup)?.removeView(language)
                controls.addView(language, 1, LinearLayout.LayoutParams(-1, -2))
            }
            CaregiverSettingsPresentation.status(status)
        }
        if (role == UserRole.ELDER) button(pairing, R.string.chain_issue) { model.issue() }
        code = text(pairing)
        if (role == UserRole.ELDER) {
            CaregiverSettingsPresentation.identity(identity, elder = true)
            CaregiverSettingsPresentation.elderPairing(pairing, code)
            elderCareSettings = ElderCareSettingsSheet(activity, column, identity, status, controls,
                pairing, requests, relationships)
        }
        if (role == UserRole.CAREGIVER) {
            val form = ViewModelProvider(activity, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    PairingWorkflowViewModel(services.pairing, services.commands, services.auth, services.trusted) as T
            })[PairingWorkflowViewModel::class.java]
            fun group(id: Int) = section().apply {
                this.id = id
                isVisible = false
                setBackgroundResource(R.drawable.c1_settings_card)
                setPadding(0, dp(6), 0, dp(6))
                (layoutParams as LinearLayout.LayoutParams).topMargin = dp(16)
            }
            fun move(view: View, into: LinearLayout) {
                column.removeView(view)
                into.addView(view, LinearLayout.LayoutParams(-1, -2))
            }
            val careGroup = group(R.id.c1_settings_care_group)
            caregiverCareGroup = careGroup
            move(pairing, careGroup)
            move(relationships, careGroup)
            pairing.addView(PairingRequestScreen(activity, form).view)
            caregiverPairingSection = CaregiverSettingsSection(careGroup, pairing,
                R.string.c1_settings_pairing, R.drawable.ic_c1_link, R.id.c1_settings_pairing_row, openSettingsDetail)
            caregiverRelationshipsSection = CaregiverSettingsSection(careGroup, relationships,
                R.string.c1_settings_relationships, R.drawable.ic_c1_account, R.id.c1_settings_relationships_row, openSettingsDetail)
            val appGroup = group(R.id.c1_settings_app_group)
            caregiverAppGroup = appGroup
            move(controls, appGroup)
            caregiverPreferencesSection = CaregiverSettingsSection(appGroup, controls,
                R.string.c1_app_settings_title, R.drawable.ic_c1_language,
                R.id.c1_settings_preferences_row, openSettingsDetail)
            val actions = section()
            move(actions, appGroup)
            fun dataAction(label: Int, help: Int, iconResource: Int, progress: Int, command: () -> Unit) {
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(4), dp(16), dp(12))
                    setBackgroundResource(R.drawable.c1_settings_card)
                }
                actions.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
                caregiverDataButtons += button(card, label) {
                    if (model.state.value.busy) return@button
                    caregiverDataProgress = progress
                    command()
                }.apply {
                    CaregiverSettingsPresentation.action(this)
                    icon = activity.getDrawable(iconResource)
                    iconPadding = dp(8)
                }
                text(card, help).apply {
                    setTextAppearance(R.style.TextAppearance_Group33_Supporting)
                    setPaddingRelative(0, 0, 0, 0)
                }
            }
            dataAction(R.string.chain_refresh, R.string.c1_sync_refresh_help,
                R.drawable.ic_c1_refresh, R.string.c1_sync_refreshing) { model.refresh() }
            dataAction(R.string.c1_sync_check_submissions, R.string.c1_sync_check_help,
                R.drawable.ic_c1_info, R.string.c1_sync_checking) { model.recover() }
            caregiverDataStatus = text(actions).apply {
                CaregiverSettingsPresentation.status(this)
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                isVisible = false
            }
            caregiverDataSection = CaregiverSettingsSection(appGroup, actions,
                R.string.c1_settings_data_tools, R.drawable.ic_c1_refresh, open = openSettingsDetail)
            caregiverFooter?.let { footer ->
                button(footer, R.string.chain_logout) { editor.clear(); model.logout() }.apply {
                    CaregiverSettingsPresentation.action(this, destructive = true)
                    icon = activity.getDrawable(R.drawable.ic_c1_logout)
                    iconPadding = dp(8)
                    setPaddingRelative(dp(16), paddingTop, dp(16), paddingBottom)
                    layoutParams = LinearLayout.LayoutParams(-2, -2)
                }
            }
        }
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) { model.state.collect(::render) }
        }
    }

    fun show(destination: CaregiverDestination) {
        this.destination = destination
        render(model.state.value)
    }

    private fun choosePlanPhotoSource() {
        val context = (model.state.value.context as? CaregiverContextState.Active)?.context ?: return
        if (photoSourceChoice?.isShowing == true) return
        fun launch(source: CaregiverPlanPhotoSource) {
            val active = (model.state.value.context as? CaregiverContextState.Active)?.context ?: return
            if (context.isCurrentFor(active) && destination == CaregiverDestination.PLANS &&
                newPlanAction?.isVisible == true) capturePlanPhoto(context, source)
        }
        val surface = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(ContextCompat.getColor(activity, R.color.group33_surface))
        }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setBackground(surface)
            .setTitle(R.string.c2_photo_source_prompt)
            .setPositiveButton(R.string.c2_photo_source_yes) { _, _ -> launch(CaregiverPlanPhotoSource.CAMERA) }
            .setNegativeButton(R.string.c2_photo_source_no, null)
            .setNeutralButton(R.string.c2_photo_source_gallery) { _, _ -> launch(CaregiverPlanPhotoSource.GALLERY) }
            .show()
        photoSourceChoice = dialog
        dialog.setOnDismissListener { if (photoSourceChoice === dialog) photoSourceChoice = null }
        listOf(DialogInterface.BUTTON_NEUTRAL, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_POSITIVE).forEach { which ->
            dialog.getButton(which).apply {
                minHeight = dp(48)
                isAllCaps = false
                setTextColor(ContextCompat.getColor(activity, if (which == DialogInterface.BUTTON_NEGATIVE)
                    R.color.group33_text_secondary else R.color.group33_action))
            }
        }
    }

    fun backToPlanList(): Boolean {
        val state = model.state.value
        if (editorModels.planToEdit != null) {
            editorKey?.let(editorModels::clearEditor)
            editorModels.planToEdit = null
            render(state)
        } else if (state.editorPhotoId != null) model.closePlanEditor()
        else if (editorModels.photoInbox != null) {
            model.closePlanEditor()
            editorModels.openPhotoInbox(null)
            render(state)
        } else return false
        activity.findViewById<NestedScrollView>(R.id.caregiver_scroll)?.scrollTo(0, 0)
        return true
    }

    fun finishPlanPhoto(target: CaregiverPhotoTarget, photoId: String?, browseShared: Boolean) {
        val active = (model.state.value.context as? CaregiverContextState.Active)?.context ?: return
        if (!target.matches(active)) return
        navigate(CaregiverDestination.PLANS)
        if (browseShared) openPhotoInbox(CaregiverPhotoInbox.ALL)
        else if (!photoId.isNullOrBlank()) {
            editorModels.openPhotoInbox(CaregiverPhotoInbox.ALL)
            model.createPlanForUploadedPhoto(photoId)
            render(model.state.value)
        }
    }

    private fun render(state: ChainUi) {
        val user = state.session.user
        if (state.signOut != SignOutStatus.IDLE || user == null || user.role != role) {
            caregiverDataProgress = null
            caregiverDataStatus?.isVisible = false
            caregiverProfile?.isVisible = false
            caregiverFooter?.isVisible = false
            caregiverFooterSpace?.isVisible = false
            elderCareSettings?.dismiss()
            photoFeedback?.dismiss()
            onPendingPhotos(0)
            showPhotoNotice(0)
            planEmptyState?.isVisible = false
            hidePhotoInbox()
            pageContainer?.isVisible = true
            showNewPlanAction(false)
            deleteConfirmation?.dismiss()
            photoSourceChoice?.dismiss()
            planPhotos?.bind(null, emptySet(), showOverview = false)
            data.removeAllViews()
            editorModels.select(null)
            dosePanel?.clear()
            editor.clear(); editorKey = null; column.visibility = View.GONE
            val clearing = state.signOut == SignOutStatus.CLEARING
            val failed = state.signOut == SignOutStatus.FAILED
            signOutPanel.visibility = if (clearing || failed) View.VISIBLE else View.GONE
            if (clearing || failed) {
                signOutStatus.setText(if (clearing) R.string.chain_working else R.string.chain_sign_out_failed)
                retrySignOut.visibility = if (failed) View.VISIBLE else View.GONE
            } else if (state.signOut == SignOutStatus.COMPLETE ||
                signedIn && state.session.readiness == AuthReadiness.SIGNED_OUT) openSharedLogin(activity)
            return
        }
        signOutPanel.visibility = View.GONE
        signedIn = true
        val settings = role == UserRole.ELDER || destination == CaregiverDestination.SETTINGS
        val plans = role == UserRole.ELDER || destination == CaregiverDestination.PLANS
        val records = role == UserRole.CAREGIVER && destination == CaregiverDestination.RECORDS
        column.visibility = if (settings || plans || records) View.VISIBLE else View.GONE
        val active = (state.context as? CaregiverContextState.Active)?.context
        if (editorModels.select(active)) {
            deleteConfirmation?.dismiss()
            photoSourceChoice?.dismiss()
            photoFeedback?.dismiss()
            editor.clear()
            editorKey = null
            editor.visibility = View.GONE
        }
        val unlinked = state.pendingMedicationPhotos()
        val dismissed = if (unlinked != null && active != null) photoTriage.dismissedPhotos(active) else emptySet()
        val pending = unlinked?.filterNot { it.id in dismissed }
        val canManage = plans && active != null && state.browser.access == AccessState.AUTHORIZED &&
            state.browser.scope == active.scope && state.browser.elderId == active.elderId
        val groups = if (canManage) state.browser.medicationPlanGroups() else emptyList()
        if (state.browser.access == AccessState.REVOKED) {
            deleteConfirmation?.dismiss()
            editorModels.planToEdit = null
        }
        val existing = editorModels.planToEdit.takeIf { canManage }
        onPendingPhotos(pending?.size ?: 0)
        val inbox = editorModels.photoInbox.takeIf { plans && active != null }
        val inboxPhotos = inbox?.let { photosFor(it, state, pending) }.orEmpty()
        val elder = state.relationships.firstOrNull { it.id == active?.relationshipId }?.elder
        val visiblePhoto = state.viewed?.takeIf { photo ->
            plans && role == UserRole.CAREGIVER && inbox != null &&
                photo.metadata.id == state.photo.selectedPhotoId &&
                (state.editorPhotoId == photo.metadata.id || inboxPhotos.any { it.id == photo.metadata.id })
        }
        val editingPhoto = visiblePhoto != null && state.editorPhotoId == visiblePhoto.metadata.id
        val editing = editingPhoto || existing != null
        val showingPhotoInbox = inbox != null && !editing
        val planOverview = plans && role == UserRole.CAREGIVER && active != null && inbox == null && !editing
        val photoContext = active?.takeIf { canManage && hasPlanPhotoAccess(state, it) }
        val linkedPhotos = if (photoContext == null) emptySet() else {
            val ids = groups.flatMap { group -> group.entries.mapNotNull { it.medication.photoId } }.toSet()
            state.photo.photos.filter { it.id in ids }.mapTo(mutableSetOf()) { it.id }
        }
        planPhotos?.bind(photoContext, linkedPhotos, planOverview)
        if (!planOverview) {
            deleteConfirmation?.dismiss()
            photoSourceChoice?.dismiss()
        }
        showNewPlanAction(planOverview)
        showPhotoNotice(if (planOverview) pending?.size ?: 0 else 0)
        if (role == UserRole.ELDER) controls.isVisible = settings
        planTimeZoneButton?.isVisible = settings && active != null
        if (active != null) planTimeZoneButton?.text =
            activity.getString(R.string.c2_settings_plan_zone_value, planTimeZones.zoneFor(active))
        if (role == UserRole.CAREGIVER) {
            status.isVisible = !plans && (!records || state.busy || state.message != R.string.chain_ready)
            status.setTextColor(ContextCompat.getColor(activity,
                if (records) R.color.c3_records_supporting else R.color.group33_text_primary))
        }
        identity.visibility = if (settings) View.VISIBLE else View.GONE
        caregiverProfile?.isVisible = settings
        caregiverFooter?.isVisible = settings
        caregiverFooterSpace?.isVisible = settings
        dosePanel?.show(active.takeIf { records }, elder)
        identity.text = if (role == UserRole.ELDER) {
            activity.getString(R.string.chain_elder_identity, user.displayName)
        } else {
            user.displayName
        }
        status.setText(if (state.busy) R.string.chain_working else state.message)
        caregiverDataStatus?.let { feedback ->
            caregiverDataProgress?.let { progress ->
                val message = when {
                    state.busy -> progress
                    state.message == R.string.chain_ready -> R.string.c1_sync_action_finished
                    else -> state.message
                }
                feedback.setText(message)
                feedback.isVisible = true
                if (!state.busy) caregiverDataProgress = null
            }
        }
        if (role == UserRole.CAREGIVER && settings) status.isVisible = state.busy || state.message != R.string.chain_ready
        // Session/cache refresh is automatic; Elders do not manage synchronization.
        if (role == UserRole.ELDER) {
            val message = when (state.message) {
                R.string.chain_code_ready, R.string.chain_code_expired -> state.message
                R.string.chain_failed -> R.string.chain_elder_failed
                R.string.chain_pending -> R.string.chain_elder_pending
                R.string.chain_confirmed_refresh_required, R.string.chain_rejected, R.string.chain_not_submitted,
                R.string.chain_pairing_accepted, R.string.chain_pairing_declined, R.string.chain_revoked -> state.message
                else -> null
            }
            status.visibility = if (message == null) View.GONE else View.VISIBLE
            message?.let(status::setText)
            checkElderSubmission?.visibility = if (state.hasPendingPairing) View.VISIBLE else View.GONE
        }
        if (role == UserRole.CAREGIVER) {
            caregiverPairingSection?.show(settings)
            caregiverRelationshipsSection?.show(settings)
            caregiverDataSection?.show(settings)
            caregiverPreferencesSection?.show(settings)
            caregiverCareGroup?.isVisible = settings
            caregiverAppGroup?.isVisible = settings
        } else {
            pairing.isVisible = settings
            relationships.isVisible = settings
        }
        requests.visibility = if (settings) View.VISIBLE else View.GONE
        data.visibility = if (plans && !editing) View.VISIBLE else View.GONE
        code.text = state.code?.let { if (role == UserRole.ELDER) it.code else activity.getString(R.string.chain_code, it.code) }.orEmpty()
        code.isVisible = state.code != null
        requests.removeAllViews(); data.removeAllViews()
        if (settings && role == UserRole.ELDER) state.requests.filter { it.status == PairingRequestStatus.PENDING }.forEach { request ->
            text(requests).text = activity.getString(R.string.chain_request_from, request.caregiver.displayName)
            button(requests, R.string.chain_accept) { model.respond(request.id, true) }
            button(requests, R.string.chain_reject) { model.respond(request.id, false) }
        }
        if (settings && role == UserRole.ELDER) CaregiverSettingsPresentation.elderRequests(requests)
        elderCareSettings?.update(state.requests.any { it.status == PairingRequestStatus.PENDING })
        if (settings) {
            val available = state.relationships.filter { it.status == CareRelationshipStatus.ACTIVE }
            val managed = if (role == UserRole.CAREGIVER)
                available.filter { it.id == active?.relationshipId } else available
            // Settings manages the selected relationship; selection has one fixed dropdown.
            if (managed != renderedRelationships) {
                renderedRelationships = managed
                relationships.removeAllViews()
                if (role == UserRole.CAREGIVER && managed.isEmpty())
                    text(relationships, R.string.caregiver_choose_elder_above)
                managed.forEach { relationship ->
                    if (role == UserRole.CAREGIVER)
                        text(relationships).text = activity.getString(R.string.chain_selected_name,
                            relationship.elder.displayName)
                    button(relationships, R.string.chain_revoke) {
                        editor.clear()
                        revokeFeedback?.dismiss()
                        revokeFeedback = Snackbar.make(column, R.string.chain_working, Snackbar.LENGTH_INDEFINITE)
                            .also { it.show() }
                        model.revoke(relationship.id)
                    }
                }
                if (role == UserRole.ELDER) {
                    button(relationships, R.string.chain_logout) { editor.clear(); model.logout() }
                }
                CaregiverSettingsPresentation.relationships(relationships, elder = role == UserRole.ELDER)
                if (role == UserRole.CAREGIVER) {
                    relationships.getChildAt(0).isVisible = false
                    relationships.setBackgroundResource(R.drawable.c1_settings_card)
                    relationships.setPadding(dp(16), dp(12), dp(16), dp(12))
                }
            }
        }
        if (!state.busy) revokeFeedback?.let { feedback ->
            feedback.setText(state.message).setDuration(Snackbar.LENGTH_LONG).show()
            revokeFeedback = null
        }
        if (plans && !editing) {
            if (role == UserRole.CAREGIVER && state.context !is CaregiverContextState.Active) {
                button(data, R.string.c1_plans_manage_elder) { navigate(CaregiverDestination.SETTINGS) }.apply {
                    CaregiverSettingsPresentation.action(this)
                    backgroundTintList = android.content.res.ColorStateList.valueOf(
                        activity.getColor(R.color.group33_navigation_selected),
                    )
                    setPaddingRelative(dp(16), paddingTop, dp(16), paddingBottom)
                    id = R.id.c1_plans_manage_elder_button
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                        gravity = android.view.Gravity.CENTER_HORIZONTAL
                        topMargin = dp(12)
                    }
                }
            } else if (inbox != null) renderPhotoInbox(state, inbox, unlinked, dismissed, inboxPhotos, visiblePhoto)
            else renderPlans(state, groups)
        }
        if (!showingPhotoInbox) hidePhotoInbox()
        val managingPlans = role == UserRole.CAREGIVER && plans && active != null && inbox == null && !editing
        val settingsSurface = role == UserRole.CAREGIVER && settings
        val needsElder = role == UserRole.CAREGIVER && plans && active == null
        val flatSurface = managingPlans || settingsSurface || needsElder || records
        pageContainer?.setCardBackgroundColor(if (flatSurface) android.graphics.Color.TRANSPARENT
            else ContextCompat.getColor(activity, R.color.group33_surface))
        val inset = if (flatSurface) 0 else pagePadding
        pageContent?.setPadding(inset, inset, inset, inset)
        pageContainer?.isVisible = !showingPhotoInbox && (!planOverview || data.childCount > 0)
        planEmptyState?.isVisible = planOverview && canManage && state.browser.plans?.hasLocalData == true &&
            state.browser.items.none { it.active } && !state.browser.loading && data.childCount == 0
        val viewed = visiblePhoto.takeIf { editingPhoto }
        val key = when {
            existing != null && active != null -> "update:${active.relationshipId}:${existing.plan.id}:${existing.plan.revision}"
            viewed != null -> "${viewed.scope}:${viewed.generation}:${active?.relationshipId}:${viewed.elderId}:${viewed.metadata.id}"
            else -> null
        }
        if (key != editorKey) {
            editorKey = key; editor.clear()
            editor.isVisible = key != null
            if (key != null && active != null) {
                fun <T : ViewModel> retained(type: Class<T>, create: () -> T): T =
                    ViewModelProvider(editorModels.storeFor(key), object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST") override fun <V : ViewModel> create(modelClass: Class<V>) = create() as V
                    })[type]
                val zone = planTimeZones.zoneFor(active)
                val original = existing?.let { storedPlanForm(activity, it.plan, it.medication) }
                val form = retained(PlanFormViewModel::class.java) {
                    PlanFormViewModel().apply {
                        updateInput(original ?: PlanFormInput(localTimes = listOf("08:00"),
                            startDate = LocalDate.now(ZoneId.of(zone)).toString(), executionTimeZoneId = zone))
                    }
                }
                val save = retained(PlanSaveViewModel::class.java) {
                    PlanSaveViewModel(active.elderId, active.scope, services.plans, services.commands, existing?.plan)
                }
                editor.showBackTo(if (existing == null) R.string.c2_ui_back_to_photos else R.string.c2_ui_back_to_plans) {
                    backToPlanList()
                }
                editor.bind(activity, active.elderDisplayName, viewed?.metadata, viewed?.bitmap,
                    ZoneId.systemDefault().id, null, form, save,
                    planTimeZone = original?.executionTimeZoneId ?: zone, storedInput = original,
                    displayedStoredName = existing?.medication?.let(medicationNames::display)) {
                    returnToPlansAfterSave(key, active, viewed?.metadata?.id)
                }
                scrollTo(editor)
            }
        }
        caregiverDataButtons.forEach { it.isEnabled = !state.busy }
        listOf(controls, pairing, requests, relationships).forEach { group ->
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child is Button && child.text != activity.getString(R.string.chain_logout)) child.isEnabled = !state.busy
            }
        }
    }

    private fun returnToPlansAfterSave(key: String, context: CaregiverElderContext, photoId: String?) {
        val state = model.state.value
        val current = (state.context as? CaregiverContextState.Active)?.context ?: return
        if (destination != CaregiverDestination.PLANS || key != editorKey ||
            state.editorPhotoId != photoId || !context.isCurrentFor(current)) return

        editorModels.clearEditor(key)
        editorModels.planToEdit = null
        editorModels.openPhotoInbox(null)
        model.closePlanEditor()
        render(model.state.value)
        WindowCompat.getInsetsController(activity.window, editor).hide(WindowInsetsCompat.Type.ime())
        activity.findViewById<NestedScrollView>(R.id.caregiver_scroll)?.scrollTo(0, 0)
        Snackbar.make(activity.findViewById(android.R.id.content), R.string.c2_plan_saved_title, Snackbar.LENGTH_SHORT)
            .setAnchorView(R.id.bottom_navigation)
            .show()
    }

    private fun openPlanTimeZoneSettings() {
        val elder = (model.state.value.context as? CaregiverContextState.Active)?.context ?: return
        val zones = ZoneId.getAvailableZoneIds()
        val entry = AutoCompleteTextView(activity).apply {
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setAdapter(ArrayAdapter(activity, android.R.layout.simple_dropdown_item_1line, zones.sorted()))
            setText(planTimeZones.zoneFor(elder), false)
            contentDescription = activity.getString(R.string.c2_plan_execution_zone)
        }
        val example = TextView(activity)
        fun updateExample() {
            val zone = entry.text.toString().trim().takeIf { it in zones }?.let(ZoneId::of)
            example.isVisible = zone != null
            if (zone == null) return
            val at = LocalDate.now(zone).atTime(8, 0).atZone(zone)
                .withZoneSameInstant(ZoneId.systemDefault())
            example.text = activity.getString(R.string.c2_settings_plan_zone_example,
                zone.id, at.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
        }
        val input = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(entry, LinearLayout.LayoutParams(-1, -2))
            addView(example, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        entry.doAfterTextChanged { updateExample() }
        updateExample()
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.c2_plan_execution_zone)
            .setMessage(R.string.c2_settings_plan_zone_hint)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.c2_plan_save, null)
            .show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val current = (model.state.value.context as? CaregiverContextState.Active)?.context
            if (destination != CaregiverDestination.SETTINGS || current == null || !elder.isCurrentFor(current)) {
                dialog.dismiss()
                return@setOnClickListener
            }
            val zone = entry.text.toString().trim()
            if (zone !in zones) {
                entry.error = activity.getString(R.string.c2_plan_zone_error)
                return@setOnClickListener
            }
            planTimeZones.setZone(elder, zone)
            planTimeZoneButton?.text = activity.getString(R.string.c2_settings_plan_zone_value, zone)
            dialog.dismiss()
        }
    }

    private fun showPhotoNotice(count: Int) {
        val notice = photoNotice ?: return
        notice.isVisible = count > 0
        if (count == 0) return
        val resources = activity.resources
        val title = resources.getQuantityString(R.plurals.c2_ui_pending_photo_title, count, count)
        notice.findViewById<TextView>(R.id.c2_photo_inbox_title).text = title
        notice.contentDescription = activity.getString(R.string.c2_ui_photo_notice_description,
            resources.getQuantityString(R.plurals.c2_ui_pending_photo_notice, count, count))
    }

    private fun showNewPlanAction(visible: Boolean) {
        if (newPlanAction == null || newPlanAction.isVisible == visible) return
        newPlanAction.isVisible = visible
        val inset = activity.resources.getDimensionPixelSize(R.dimen.c2_new_plan_scroll_inset)
        activity.findViewById<NestedScrollView>(R.id.caregiver_scroll).updatePadding(bottom = if (visible) inset else 0)
    }

    private fun scrollTo(anchor: View) {
        val scroll = activity.findViewById<NestedScrollView>(R.id.caregiver_scroll) ?: return
        scroll.post {
            if (anchor.isShown) {
                val bounds = Rect(0, 0, anchor.width, anchor.height)
                scroll.offsetDescendantRectToMyCoords(anchor, bounds)
                scroll.smoothScrollTo(0, (bounds.top - dp(12)).coerceAtLeast(0))
            }
        }
    }

    private fun planAction(parent: LinearLayout, title: Int, action: () -> Unit) =
        MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setText(title)
            minHeight = dp(48)
            isAllCaps = false
            setOnClickListener { action() }
            parent.addView(this, LinearLayout.LayoutParams(-1, -2))
        }

    private fun photosFor(mode: CaregiverPhotoInbox, state: ChainUi, pending: List<MedicationPhotoView>?) =
        (if (mode == CaregiverPhotoInbox.PENDING) pending.orEmpty() else state.photo.photos)
            .sortedByDescending { it.createdAtEpochMillis }

    private fun openPhotoInbox(mode: CaregiverPhotoInbox) {
        val state = model.state.value
        val context = (state.context as? CaregiverContextState.Active)?.context ?: return
        editorModels.openPhotoInbox(mode)
        val dismissed = photoTriage.dismissedPhotos(context)
        val pending = state.pendingMedicationPhotos()?.filterNot { it.id in dismissed }
        photosFor(mode, state, pending).firstOrNull()?.let { model.viewPhoto(it.id) }
        render(model.state.value)
        activity.findViewById<NestedScrollView>(R.id.caregiver_scroll)?.scrollTo(0, 0)
    }

    private fun hidePhotoInbox() {
        inboxView?.apply {
            root.isVisible = false
            c2InboxPhoto.setImageDrawable(null)
            c2InboxPager.onSwipe = null
            c2InboxPrevious.setOnClickListener(null)
            c2InboxNext.setOnClickListener(null)
            c2InboxOptions.setOnClickListener(null)
            c2InboxMessages.removeAllViews()
        }
    }

    private fun renderPhotoInbox(state: ChainUi, mode: CaregiverPhotoInbox, unlinked: List<MedicationPhotoView>?,
                                 dismissed: Set<String>, photos: List<MedicationPhotoView>, viewedPhoto: ViewedPhoto?) {
        val view = inboxView ?: return
        view.root.isVisible = true
        view.c2InboxHeading.setText(if (mode == CaregiverPhotoInbox.ALL) R.string.c2_ui_all_photos else R.string.browse_photos_title)
        val messages = view.c2InboxMessages
        messages.removeAllViews()
        val photo = state.photo
        val index = photos.indexOfFirst { it.id == photo.selectedPhotoId }
        val selected = photos.getOrNull(index)
        val context = (state.context as? CaregiverContextState.Active)?.context
        view.c2InboxOptions.isVisible = selected != null && unlinked != null && context != null
        if (selected != null && unlinked != null && context != null) {
            val action = when {
                unlinked.none { it.id == selected.id } -> R.string.c2_ui_photo_linked_plans
                selected.id in dismissed -> R.string.c2_ui_photo_restore
                else -> R.string.c2_ui_photo_delete
            }
            val canDelete = action == R.string.c2_ui_photo_delete
            view.c2InboxOptions.setImageResource(
                if (canDelete) R.drawable.ic_photo_inbox_delete else R.drawable.ic_photo_inbox_options,
            )
            view.c2InboxOptions.contentDescription = activity.getString(
                if (canDelete) R.string.c2_ui_photo_delete_title else R.string.c2_ui_photo_options,
            )
            view.c2InboxOptions.setOnClickListener { anchor ->
                if (canDelete) {
                    MaterialAlertDialogBuilder(activity)
                        .setTitle(R.string.c2_ui_photo_delete_title)
                        .setMessage(R.string.c2_ui_photo_delete_message)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(action) { _, _ -> applyPhotoOption(context, mode, selected.id, action) }
                        .show()
                        .getButton(DialogInterface.BUTTON_POSITIVE)
                        .apply { setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError)) }
                    return@setOnClickListener
                }
                PopupMenu(activity, anchor).apply {
                    menu.add(action)
                    setOnMenuItemClickListener {
                        applyPhotoOption(context, mode, selected.id, action)
                        true
                    }
                    show()
                }
            }
        } else view.c2InboxOptions.setOnClickListener(null)
        val bitmap = viewedPhoto?.bitmap.takeIf { index >= 0 }
        view.c2InboxPager.isVisible = index >= 0
        view.c2InboxPosition.isVisible = index >= 0
        view.c2InboxPosition.text = if (index >= 0)
            activity.getString(R.string.c2_ui_photo_position, index + 1, photos.size) else ""
        view.c2InboxHint.isVisible = bitmap != null
        view.c2InboxPhoto.apply {
            isVisible = bitmap != null
            isClickable = bitmap != null
            isFocusable = bitmap != null
            setImageBitmap(bitmap)
        }
        val turn: (Int) -> Unit = { delta -> photos.getOrNull(index + delta)?.let { model.viewPhoto(it.id) } }
        view.c2InboxPrevious.visibility = if (index > 0) View.VISIBLE else View.INVISIBLE
        view.c2InboxNext.visibility = if (index >= 0 && index + 1 < photos.size) View.VISIBLE else View.INVISIBLE
        view.c2InboxPrevious.setOnClickListener { turn(-1) }
        view.c2InboxNext.setOnClickListener { turn(1) }
        view.c2InboxPager.onSwipe = turn.takeIf { index >= 0 && photos.size > 1 }

        val message = when {
            photo.observationError != null -> R.string.browse_photos_unavailable
            photo.loading -> R.string.browse_loading
            photo.access == AccessState.REVOKED -> R.string.browse_access_revoked
            photo.access != AccessState.AUTHORIZED -> R.string.browse_access_unknown
            !photo.hasLocalData -> R.string.browse_no_local_data
            photo.photos.isEmpty() -> R.string.browse_photos_empty
            mode == CaregiverPhotoInbox.PENDING && unlinked == null -> R.string.c2_ui_pending_photos_unavailable
            photos.isEmpty() -> R.string.c2_ui_pending_photos_empty
            else -> null
        }
        message?.let { text(messages, it).id = R.id.photo_browser_status }
        if (photo.observationError != null) planAction(messages, R.string.browse_retry_observation) { model.retryPhotoObservation() }
        if (index >= 0) {
            renderPhotoResult(state, messages)
        } else if (photos.isNotEmpty()) {
            planAction(messages, R.string.c2_ui_photo_first) { model.viewPhoto(photos.first().id) }
        }
        if (mode == CaregiverPhotoInbox.PENDING && photo.access == AccessState.AUTHORIZED && photo.photos.isNotEmpty()) {
            planAction(messages, R.string.c2_ui_view_all_photos) { openPhotoInbox(CaregiverPhotoInbox.ALL) }
                .updateLayoutParams<LinearLayout.LayoutParams> {
                    width = WRAP_CONTENT
                    gravity = Gravity.CENTER_HORIZONTAL
                }
        }
        if (photo.isStale && photo.hasLocalData) text(messages, R.string.chain_stale)
        renderSharedDataRetry(state, messages)
    }

    private fun applyPhotoOption(context: CaregiverElderContext, mode: CaregiverPhotoInbox, photoId: String, action: Int) {
        val state = model.state.value
        val current = (state.context as? CaregiverContextState.Active)?.context ?: return
        if (!context.isCurrentFor(current) || destination != CaregiverDestination.PLANS ||
            editorModels.photoInbox != mode || state.editorPhotoId != null ||
            state.photo.selectedPhotoId != photoId || state.photo.photos.none { it.id == photoId }) return
        val unlinked = state.pendingMedicationPhotos() ?: return
        val dismissed = photoTriage.dismissedPhotos(current)
        if (unlinked.none { it.id == photoId }) {
            if (action == R.string.c2_ui_photo_linked_plans) showLinkedPlans(state, photoId)
            return
        }
        val remove = action == R.string.c2_ui_photo_delete && photoId !in dismissed
        val restore = action == R.string.c2_ui_photo_restore && photoId in dismissed
        if (!remove && !restore) return
        photoTriage.setDismissed(current, photoId, remove)
        if (remove && mode == CaregiverPhotoInbox.PENDING) {
            val before = photosFor(mode, state, unlinked.filterNot { it.id in dismissed })
            val index = before.indexOfFirst { it.id == photoId }
            (before.getOrNull(index + 1) ?: before.getOrNull(index - 1))?.let { model.viewPhoto(it.id) }
        }
        render(model.state.value)
        photoFeedback?.dismiss()
        val message = if (remove) R.string.c2_ui_photo_dismissed else R.string.c2_ui_photo_restored
        photoFeedback = Snackbar.make(activity.findViewById(android.R.id.content), message, Snackbar.LENGTH_LONG).apply {
            setAnchorView(R.id.bottom_navigation)
            if (remove) setAction(R.string.c2_ui_photo_undo) { undoPhotoDismissal(current, photoId) }
            show()
        }
    }

    private fun undoPhotoDismissal(context: CaregiverElderContext, photoId: String) {
        val state = model.state.value
        val current = (state.context as? CaregiverContextState.Active)?.context ?: return
        if (!context.isCurrentFor(current) || state.pendingMedicationPhotos()?.none { it.id == photoId } != false) return
        photoTriage.setDismissed(current, photoId, false)
        if (destination == CaregiverDestination.PLANS && editorModels.photoInbox == CaregiverPhotoInbox.PENDING &&
            state.editorPhotoId == null) model.viewPhoto(photoId)
        render(model.state.value)
    }

    private fun showLinkedPlans(state: ChainUi, photoId: String) {
        val medications = state.browser.medications?.value.orEmpty().filter { it.photoId == photoId }
            .associateBy { it.id }
        val plans = state.browser.items.filter { it.medicationId in medications }
        val entries = plans.map { plan ->
            activity.getString(R.string.c2_ui_photo_linked_plan_entry,
                medicationNames.display(medications.getValue(plan.medicationId)), plan.localTimes.sorted().joinToString(", "))
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.c2_ui_photo_linked_plans)
            .setMessage(if (entries.isEmpty()) activity.getString(R.string.c2_ui_photo_linked_plans_unavailable)
                else entries.joinToString("\n"))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun renderPhotoResult(state: ChainUi, card: LinearLayout) {
        val photo = state.photo
        when {
            state.photoDecodeFailed -> {
                text(card, R.string.browse_photo_decode_failed)
                planAction(card, R.string.browse_retry_photo) { model.retryPhotoDecode() }
            }
            photo.contentStatus == PhotoContentStatus.LOADING ||
                photo.contentStatus == PhotoContentStatus.AVAILABLE && state.viewed == null -> text(card, R.string.browse_photo_loading)
            photo.contentStatus == PhotoContentStatus.FAILED -> {
                text(card, R.string.browse_photo_failed)
                planAction(card, R.string.browse_retry_photo) { model.retryPhotoContent() }
            }
        }
    }

    private fun renderPlans(state: ChainUi, groups: List<MedicationPlanGroup>) {
        val browser = state.browser
        val browserMessage = if (browser.message == PlanBrowserMessage.EMPTY && browser.plans?.isStale == true)
            PlanBrowserMessage.UNAVAILABLE else browser.message
        if (role == UserRole.CAREGIVER) {
            renderCaregiverPlans(state, browserMessage, groups)
            return
        }
        val medications = browser.medications?.value.orEmpty().associateBy { it.id }
        browser.items.forEach { plan ->
            renderPlan(plan, medications[plan.medicationId])
        }
        val elderMessage = when (browserMessage) {
            PlanBrowserMessage.RESULTS -> null
            PlanBrowserMessage.EMPTY -> R.string.browse_elder_empty
            PlanBrowserMessage.LOADING -> R.string.browse_elder_loading
            else -> R.string.browse_elder_unavailable
        }
        elderMessage?.let { text(data, it).id = R.id.plan_browser_status }
    }

    private fun renderCaregiverPlans(state: ChainUi, browserMessage: PlanBrowserMessage, groups: List<MedicationPlanGroup>) {
        val browser = state.browser
        val message = when (browserMessage) {
            PlanBrowserMessage.SELECT_ELDER -> R.string.chain_manage_pairing
            PlanBrowserMessage.LOADING -> R.string.browse_loading
            PlanBrowserMessage.ACCESS_UNKNOWN -> R.string.browse_access_unknown
            PlanBrowserMessage.REVOKED -> R.string.browse_access_revoked
            PlanBrowserMessage.UNAVAILABLE -> R.string.browse_plans_unavailable
            PlanBrowserMessage.NO_LOCAL_DATA -> R.string.browse_no_local_data
            PlanBrowserMessage.EMPTY -> null
            PlanBrowserMessage.RESULTS -> R.string.browse_plans_unavailable.takeIf {
                browser.items.any(ReminderPlanView::active) && groups.isEmpty()
            }
        }
        message?.let { text(data, it).id = R.id.plan_browser_status }
        if (browser.observationFailed) planAction(data, R.string.browse_retry_observation) { model.retryPlanObservation() }
        val context = (state.context as? CaregiverContextState.Active)?.context
        if (context != null) groups.forEach { group ->
            group.entries.forEach { renderMedicationCard(it, context) }
        }
        renderSharedDataRetry(state, data)
        renderPlanStaleness(state)
    }

    private fun renderPlanStaleness(state: ChainUi) {
        if (listOfNotNull(state.browser.plans, state.browser.medications).any { it.isStale && it.hasLocalData })
            text(data, R.string.chain_stale)
    }

    private fun renderSharedDataRetry(state: ChainUi, parent: LinearLayout) {
        if (!state.sharedDataRefreshFailed || state.photo.access == AccessState.REVOKED ||
            state.browser.access == AccessState.REVOKED) return
        text(parent, if (state.busy) R.string.chain_working else R.string.c2_ui_shared_data_load_failed)
        planAction(parent, R.string.c2_ui_retry_shared_data) { model.refresh() }.isEnabled = !state.busy
    }

    private fun renderMedicationCard(entry: ManagedPlan, context: CaregiverElderContext) {
        val plan = entry.plan
        val name = medicationNames.display(entry.medication)
        val card = CaregiverPlanCardBinding.inflate(activity.layoutInflater, data, true)
        card.c2ManagedMedicationTitle.text = name

        val times = plan.localTimes.sorted()
        val doseLines = times.take(3).map { time ->
            val storedDose = plan.dosageByTime?.get(time) ?: entry.medication.dosageText
            activity.getString(R.string.c2_editor_timed_dose_detail, time, planDoseText.display(storedDose))
        }
        val extraTimes = (times.size - doseLines.size).takeIf { it > 0 }?.let {
            activity.resources.getQuantityString(R.plurals.c2_manage_plan_extra_times, it, it)
        }
        card.c2ManagedPlanDoses.text = (doseLines + listOfNotNull(extraTimes)).joinToString("\n")
        card.c2ManagedPlanDoses.isVisible = doseLines.isNotEmpty()
        val today = LocalDate.now(ZoneId.of(plan.executionTimeZoneId)).toString()
        val planStatus = when {
            plan.startDate > today -> activity.getString(R.string.c2_manage_plan_scheduled)
            plan.endDate?.let { it < today } == true -> activity.getString(R.string.c2_manage_plan_expired)
            else -> null
        }
        val frequency = recurrenceSummary(plan) ?: activity.getString(R.string.c2_period_every_day)
        val period = plan.endDate?.let { activity.getString(R.string.c2_manage_plan_date_range, plan.startDate, it) }
            ?: activity.getString(R.string.c2_manage_plan_open_ended, plan.startDate)
        val heading = listOfNotNull(planStatus, frequency).joinToString(" · ")
        card.c2ManagedPlanPeriod.text = listOf(heading, period).joinToString("\n")
        entry.medication.instructions?.takeIf(String::isNotBlank)?.let { notes ->
            text(card.c2ManagedPlanSummary).apply {
                text = notes
                textSize = 13f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(ContextCompat.getColor(activity, R.color.group33_text_secondary))
                setPadding(0, dp(5), 0, 0)
            }
        }

        val width = activity.resources.configuration.screenWidthDp
        card.c2ManagedPlanPhoto.updateLayoutParams<LinearLayout.LayoutParams> {
            this.width = dp(if (width >= 600) 142 else if (width < 360) 72 else 92)
            height = dp(if (width >= 600) 124 else 104)
        }
        val photoId = entry.medication.photoId
        val thumbnail = card.c2ManagedPlanPhoto
        if (photoId != null && planPhotos?.attachThumbnail(thumbnail, context, photoId) == true) {
            thumbnail.contentDescription = activity.getString(R.string.c2_manage_plan_open_photo, name)
            thumbnail.setOnClickListener { planPhotos.showPreview(context, photoId, name) }
        } else {
            thumbnail.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        val busy = editorModels.deletingPlanId != null
        val edit = View.OnClickListener {
            if (!isCurrentPlan(entry, context)) return@OnClickListener
            editorModels.planToEdit = entry
            render(model.state.value)
        }
        card.c2ManagedPlanEdit.apply {
            contentDescription = activity.getString(R.string.c2_manage_plan_edit_named, name)
            setOnClickListener(edit)
            isEnabled = !busy
        }
        card.c2ManagedPlanDetails.apply {
            ViewCompat.setScreenReaderFocusable(this, true)
            setOnClickListener(edit)
            isEnabled = !busy
        }

        val deletionKey = "delete:${plan.id}:${plan.revision}"
        val deletion = planSaveModel(deletionKey, context, plan, removing = true)
        val pending = deletion.state.value.status in setOf(PlanSaveStatus.AWAITING_CONFIRMATION, PlanSaveStatus.CONFIRMED)
        card.c2ManagedPlanDelete.apply {
            contentDescription = if (pending) activity.getString(R.string.c2_manage_plan_check_delete)
                else activity.getString(R.string.c2_manage_plan_delete_named, name)
            setOnClickListener {
                if (!isCurrentPlan(entry, context)) return@setOnClickListener
                if (pending) runPlanDeletion(entry, context, deletionKey, deletion, reconcile = true)
                else confirmPlanDeletion(entry, context, deletionKey, deletion)
            }
            isEnabled = !busy
        }
    }

    private fun hasPlanPhotoAccess(state: ChainUi, context: CaregiverElderContext) =
        state.photo.access == AccessState.AUTHORIZED && state.photo.scope == context.scope &&
            state.photo.elderId == context.elderId && state.photo.hasLocalData

    private fun canOpenPlanPhoto(context: CaregiverElderContext, photoId: String): Boolean {
        val state = model.state.value
        val active = (state.context as? CaregiverContextState.Active)?.context ?: return false
        return destination == CaregiverDestination.PLANS && state.signOut == SignOutStatus.IDLE &&
            editorModels.planToEdit == null && editorModels.photoInbox == null && context.isCurrentFor(active) &&
            state.browser.access == AccessState.AUTHORIZED && hasPlanPhotoAccess(state, active) &&
            state.photo.photos.any { it.id == photoId }
    }

    private fun planSaveModel(key: String, context: CaregiverElderContext, plan: ReminderPlanView, removing: Boolean) =
        ViewModelProvider(editorModels.storeFor(key), object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PlanSaveViewModel(context.elderId, context.scope, services.plans, services.commands, plan, removing) as T
        })[PlanSaveViewModel::class.java]

    private fun isCurrentPlan(entry: ManagedPlan, context: CaregiverElderContext): Boolean {
        val state = model.state.value
        val active = (state.context as? CaregiverContextState.Active)?.context ?: return false
        return destination == CaregiverDestination.PLANS && state.signOut == SignOutStatus.IDLE &&
            editorModels.photoInbox == null && editorModels.planToEdit == null && context.isCurrentFor(active) &&
            state.browser.scope == active.scope && state.browser.elderId == active.elderId &&
            state.browser.access == AccessState.AUTHORIZED &&
            state.browser.items.any { it.id == entry.plan.id && it.active && it.revision == entry.plan.revision }
    }

    private fun confirmPlanDeletion(entry: ManagedPlan, context: CaregiverElderContext, key: String, deletion: PlanSaveViewModel) {
        deleteConfirmation?.dismiss()
        deleteConfirmation = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.c2_manage_plan_delete_confirm)
            .setMessage(R.string.c2_manage_plan_delete_hint)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.c2_manage_plan_delete) { _, _ ->
                runPlanDeletion(entry, context, key, deletion, reconcile = false)
            }.show()
    }

    private fun runPlanDeletion(entry: ManagedPlan, context: CaregiverElderContext, key: String,
                                deletion: PlanSaveViewModel, reconcile: Boolean) {
        if (editorModels.deletingPlanId != null || !isCurrentPlan(entry, context)) return
        editorModels.deletingPlanId = entry.plan.id
        render(model.state.value)
        activity.lifecycleScope.launch {
            try {
                if (reconcile) deletion.reconcile() else deletion.deactivate()
            } finally {
                if (editorModels.deletingPlanId == entry.plan.id) editorModels.deletingPlanId = null
            }
            val current = (model.state.value.context as? CaregiverContextState.Active)?.context ?: return@launch
            if (!context.isCurrentFor(current)) return@launch
            val result = deletion.state.value
            val applied = result.status == PlanSaveStatus.CONFIRMED && result.cacheState == CacheState.APPLIED
            val message = when {
                applied -> R.string.c2_manage_plan_deleted
                result.status == PlanSaveStatus.AWAITING_CONFIRMATION || result.status == PlanSaveStatus.CONFIRMED ->
                    R.string.c2_manage_plan_check_delete
                (result.error as? RepositoryError.Remote)?.error?.code == "PLAN_VERSION_CONFLICT" ->
                    R.string.c2_manage_plan_conflict
                else -> R.string.c2_manage_plan_delete_error
            }
            if (applied || result.status == PlanSaveStatus.REJECTED) editorModels.clearEditor(key)
            render(model.state.value)
            if (destination == CaregiverDestination.PLANS) Snackbar.make(column, message, Snackbar.LENGTH_LONG)
                .setAnchorView(R.id.bottom_navigation).show()
        }
    }

    private fun renderPlan(plan: ReminderPlanView, medication: MedicationView?) {
        if (medication == null) { text(data, R.string.browse_medication_unknown); return }
        text(data).text = activity.getString(R.string.chain_plan, medication.displayName, medication.dosageText,
            plan.localTimes.joinToString(", "), plan.startDate,
            plan.endDate ?: activity.getString(R.string.chain_no_end),
            activity.getString(if (plan.active) R.string.chain_active else R.string.chain_inactive))
        plan.dosageByTime?.toSortedMap()?.forEach { (time, dosage) ->
            text(data).text = activity.getString(R.string.c2_editor_timed_dose_detail, time, dosage)
        }
        recurrenceSummary(plan)?.let { text(data).text = it }
        medication.instructions?.let { text(data).text = it }
    }

    private fun recurrenceSummary(plan: ReminderPlanView): String? {
        val rule = plan.recurrence ?: return null
        val weekdays = rule.weekdays
        return if (weekdays != null) {
            val labels = activity.resources.getStringArray(R.array.c2_period_weekdays)
            activity.getString(R.string.c2_period_plan_weekdays, weekdays.sorted().mapNotNull { labels.getOrNull(it - 1) }.joinToString(" · "))
        } else {
            activity.getString(R.string.c2_period_cycle_summary, rule.onDays, rule.offDays)
        }
    }

    fun close() {
        elderCareSettings?.dismiss()
        planPhotos?.close()
        photoSourceChoice?.dismiss()
        deleteConfirmation?.dismiss()
        revokeFeedback?.dismiss()
        revokeFeedback = null
        dosePanel?.clear()
        editor.clear()
        hidePhotoInbox()
    }
    companion object {
        fun install(activity: AppCompatActivity, host: FrameLayout, role: UserRole,
                    newPlanAction: View? = null,
                    onPendingPhotos: (Int) -> Unit = {},
                    capturePlanPhoto: (CaregiverElderContext, CaregiverPlanPhotoSource) -> Unit = { _, _ -> },
                    openSettingsDetail: (Int, View, View) -> Unit = { _, _, _ -> },
                    navigate: (CaregiverDestination) -> Unit = {}): OnlineFeatureContent? {
            val services = (activity.application as Group33Application).featureServices ?: return null
            return OnlineFeatureContent(activity, host, role, checkNotNull(featureModel(activity)), services,
                newPlanAction, onPendingPhotos, capturePlanPhoto, openSettingsDetail, navigate)
        }
    }
}
