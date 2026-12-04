package com.group33.medicationreminder.caregiver

import android.view.View
import android.view.LayoutInflater
import android.graphics.Typeface
import android.view.Gravity
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.group33.medicationreminder.R
import com.group33.medicationreminder.databinding.ItemC3RecordsEventBinding
import com.group33.medicationreminder.core.data.contract.*
import com.group33.shared.contract.UserView
import com.group33.shared.contract.OccurrenceKey
import com.group33.shared.model.DoseStatus
import com.group33.medicationreminder.core.reminder.stableReminderId
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The Records page presents accepted reports from the session-bound cache. */
internal class CaregiverDosePanel(
    private val activity: AppCompatActivity,
    private val host: LinearLayout,
    private val dashboard: CaregiverDashboardRepository,
    private val events: DoseEventRepository,
) {
    private val uiContext = host.context
    private val heading = text().apply {
        setText(R.string.c3_records_confirmed)
        textSize = 20f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(ContextCompat.getColor(uiContext, R.color.c3_records_text))
        androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
    }
    private val progress = text().apply {
        setText(R.string.c3_refreshing)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        isVisible = false
    }
    private val result = text().apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private val contact = text().apply {
        setText(R.string.c3_records_contact)
        setBackgroundResource(R.drawable.c3_records_notice_background)
        val padding = uiContext.resources.getDimensionPixelSize(R.dimen.c3_records_gap)
        setPadding(padding, padding, padding, padding)
        isVisible = false
    }
    private val stale = text().apply { setText(R.string.c3_records_stale); isVisible = false }
    private val rows = LinearLayout(uiContext).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.c3_records_list_background)
        host.addView(this)
    }
    private val followUpHost = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        host.addView(this)
    }
    private var renderedRows: List<Pair<OccurrenceKey, String>> = emptyList()
    private val refresh = activity.findViewById<MaterialButton>(R.id.c3_records_refresh).apply {
        setOnClickListener { overview?.refresh() }
    }
    private val lastSync = activity.findViewById<TextView>(R.id.c3_records_last_sync)
    private val store = ViewModelStore()
    private var current: CaregiverElderContext? = null
    private var overview: CaregiverFeedbackViewModel? = null
    private var history: CaregiverHistoryViewModel? = null
    private var overviewJob: Job? = null
    private var historyJob: Job? = null
    private var contactDialog: androidx.appcompat.app.AlertDialog? = null
    private var outcomeDialog: androidx.appcompat.app.AlertDialog? = null
    private var pendingContacts = emptyList<com.group33.shared.contract.CaregiverFollowUpView>()
    private var contactEvents = emptyList<DoseEventState>()
    private var bindingGeneration = Any()
    private val submittingContacts = mutableSetOf<Pair<RepositoryScope, String>>()
    private data class OutcomeRequestKey(val scope: RepositoryScope, val actionId: String,
        val revision: Int, val outcome: com.group33.shared.contract.CaregiverFollowUpOutcome)
    private val outcomeRequests = mutableMapOf<OutcomeRequestKey, com.group33.shared.contract.CaregiverFollowUpOutcomeRequest>()

    private fun text() = TextView(uiContext).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, uiContext.resources.getDimension(R.dimen.c3_records_body))
        setTextColor(ContextCompat.getColor(uiContext, R.color.c3_records_supporting))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = uiContext.resources.getDimensionPixelSize(R.dimen.c3_records_gap)
        }
        host.addView(this)
    }

    fun show(context: CaregiverElderContext?, elder: UserView?) {
        host.isVisible = context != null && elder != null
        if (context != current) {
            clear()
            if (context == null || elder == null) return
            current = context
            // Cover the current day in any plan zone without inferring one from the caregiver device.
            val today = LocalDate.now(ZoneOffset.UTC)
            val range = LocalDateRange(today.minusDays(29).toString(), today.plusDays(1).toString())
            val models = ViewModelProvider.create(store, viewModelFactory {
                initializer { CaregiverFeedbackViewModel(dashboard, elder.id, range, context.scope) }
                initializer { CaregiverHistoryViewModel(events, context.scope, elder, range) }
            })
            val overviewModel = models[CaregiverFeedbackViewModel::class]
            val historyModel = models[CaregiverHistoryViewModel::class]
            overview = overviewModel
            history = historyModel
            overviewJob = activity.lifecycleScope.launch { overviewModel.state.collect { render() } }
            historyJob = activity.lifecycleScope.launch { historyModel.state.collect { render() } }
            overviewModel.refresh()
        }
        render()
    }

    private fun render() {
        val state = overview?.state?.value ?: return
        val historical = history?.state?.value ?: return
        refresh.isEnabled = !state.isRefreshing
        val cache = state.overview
        val accepted = recordsHistory(historical.events)
        val authorized = state.access == AccessState.AUTHORIZED && cache?.access == AccessState.AUTHORIZED
        val followUps = pendingCaregiverFollowUps(cache?.value?.followUps.orEmpty())
        val stamp = cache?.takeIf { authorized && it.hasLocalData }?.lastSuccessfulSyncAtEpochMillis
        lastSync.isVisible = stamp != null
        lastSync.text = stamp?.let { uiContext.getString(R.string.c3_records_last_sync,
            uiContext.caregiverInstant(it, minutePrecision = true)) }.orEmpty()
        
        val hasLocalData = cache?.hasLocalData == true || followUps.isNotEmpty()
        val visibleRows = if (authorized && hasLocalData) accepted else emptyList()
        progress.isVisible = state.isRefreshing && visibleRows.isNotEmpty()
        result.text = when {
            !authorized || !hasLocalData -> uiContext.getString(
                if (state.isRefreshing || state.isLoading) R.string.c3_records_loading else R.string.dose_records_unavailable)
            accepted.isEmpty() && (state.isRefreshing || state.isLoading) -> uiContext.getString(R.string.c3_records_loading)
            accepted.isEmpty() -> uiContext.getString(R.string.dose_records_empty)
            else -> ""
        }
        // Keep pending contact visible with the caregiver's records and expose an outcome action.
        contact.isVisible = authorized && followUps.isNotEmpty()
        pendingContacts = if (authorized) followUps else emptyList()
        contactEvents = if (authorized) historical.events else emptyList()
        if (!authorized) {
            contactDialog?.dismiss()
            outcomeDialog?.dismiss()
        }
        followUpHost.removeAllViews()
        if (pendingContacts.isNotEmpty()) {
            followUpHost.addView(MaterialButton(uiContext).apply {
                text = uiContext.getString(R.string.c3_contacts_count, pendingContacts.size)
                layoutParams = LinearLayout.LayoutParams(-2, -2)
                setOnClickListener { showContacts() }
            })
        }
        stale.isVisible = authorized && state.isStale
        result.isVisible = result.text.isNotEmpty()
        val nextRows = visibleRows.map { it.occurrence to formatRecord(it) }
        // Refresh feedback must not replace unchanged event views or their accessibility focus.
        if (nextRows != renderedRows) {
            rows.removeAllViews()
            visibleRows.forEach { event ->
                val (label, color, surface) = recordStatus(event)
                rows.addRecordsRow(event.medicationSnapshot.displayName,
                    uiContext.getString(R.string.c3_records_server_state, recordTime(event)),
                    formatRecord(event), label, color, surface)
            }
            renderedRows = nextRows
        }
        rows.isVisible = nextRows.isNotEmpty()
    }

    private fun chooseOutcome(followUp: com.group33.shared.contract.CaregiverFollowUpView, button: MaterialButton) {
        if ((current?.scope to followUp.actionId) in submittingContacts) return
        val values = arrayOf(
            com.group33.shared.contract.CaregiverFollowUpOutcome.TAKEN,
            com.group33.shared.contract.CaregiverFollowUpOutcome.NOT_TAKEN,
            com.group33.shared.contract.CaregiverFollowUpOutcome.UNABLE_TO_CONFIRM,
        )
        val labels = arrayOf(
            activity.getString(R.string.caregiver_follow_up_taken),
            activity.getString(R.string.caregiver_follow_up_not_taken),
            activity.getString(R.string.caregiver_follow_up_unable),
        )
        var selection = -1
        val content = ContactDialogContent(activity)
        content.heading(activity.getString(R.string.caregiver_follow_up_title))
        content.medication(contactLabel(followUp))
        val choices = android.widget.RadioGroup(activity)
        labels.forEachIndexed { index, label ->
            choices.addView(com.google.android.material.radiobutton.MaterialRadioButton(activity).apply {
                id = View.generateViewId()
                tag = index
                text = label
                minHeight = resources.getDimensionPixelSize(R.dimen.group33_touch_min_height)
                setTextAppearance(R.style.TextAppearance_Group33_C1_Body)
                buttonTintList = android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(activity, R.color.group33_action))
                setOnCheckedChangeListener { _, selected ->
                    setBackgroundColor(ContextCompat.getColor(activity,
                        if (selected) R.color.group33_navigation_selected else R.color.group33_background))
                }
            }, android.widget.RadioGroup.LayoutParams(-1, -2))
        }
        content.column.addView(choices)
        val confirm = content.action(R.string.c3_contacts_confirm, primary = true) {
            val latest = pendingContacts.firstOrNull { it.actionId == followUp.actionId }
            outcomeDialog?.dismiss()
            if (selection >= 0 && latest?.revision == followUp.revision && (current?.scope to followUp.actionId) !in submittingContacts) {
                submitOutcome(followUp, values[selection], button)
            } else showContacts()
        }.apply { isEnabled = false }
        content.action(R.string.c3_contacts_back) {
            outcomeDialog?.dismiss()
            showContacts()
        }
        choices.setOnCheckedChangeListener { group, checked ->
            selection = group.findViewById<View>(checked).tag as Int
            confirm.isEnabled = true
        }
        outcomeDialog = MaterialAlertDialogBuilder(activity)
            .setBackground(android.graphics.drawable.ColorDrawable(ContextCompat.getColor(activity, R.color.group33_background)))
            .setView(content.view)
            .create().also { dialog ->
                dialog.setOnCancelListener { if (current != null) showContacts() }
                dialog.show()
            }
    }

    private fun contactLabel(followUp: com.group33.shared.contract.CaregiverFollowUpView): String {
        val names = contactEvents.filter { it.occurrence.stableReminderId() in followUp.occurrenceIds }
            .map { it.medicationSnapshot.displayName }.distinct()
        return uiContext.getString(R.string.c3_contacts_item,
            names.joinToString(", ").ifEmpty { uiContext.getString(R.string.caregiver_follow_up_title) },
            uiContext.caregiverInstant(followUp.occurredAtEpochMillis, minutePrecision = true))
    }

    private fun showContacts() {
        contactDialog?.dismiss()
        if (pendingContacts.isEmpty()) return
        val items = pendingContacts.toList()
        val content = ContactDialogContent(activity)
        content.heading(uiContext.getString(R.string.c3_contacts_count, items.size))
        items.forEach { item ->
            content.request(contactLabel(item)) {
                val latest = pendingContacts.firstOrNull { it.actionId == item.actionId }
                if (latest != null) {
                    contactDialog?.dismiss()
                    chooseOutcome(latest, refresh)
                }
            }
        }
        content.action(android.R.string.cancel) { contactDialog?.dismiss() }
        contactDialog = MaterialAlertDialogBuilder(activity)
            .setBackground(android.graphics.drawable.ColorDrawable(ContextCompat.getColor(activity, R.color.group33_background)))
            .setView(content.view)
            .show()
    }

    private fun submitOutcome(
        followUp: com.group33.shared.contract.CaregiverFollowUpView,
        outcome: com.group33.shared.contract.CaregiverFollowUpOutcome,
        button: MaterialButton,
    ) {
        val context = current ?: return
        val generation = bindingGeneration
        val submissionKey = context.scope to followUp.actionId
        if (!submittingContacts.add(submissionKey)) return
        button.isEnabled = false
        val requestKey = OutcomeRequestKey(context.scope, followUp.actionId, followUp.revision, outcome)
        val request = outcomeRequests.getOrPut(requestKey) { com.group33.shared.contract.CaregiverFollowUpOutcomeRequest(
            UUID.randomUUID().toString(), followUp.actionId, outcome, null,
            System.currentTimeMillis(), followUp.revision,
        ) }
        activity.lifecycleScope.launch {
            when (val response = dashboard.recordFollowUpOutcome(followUp.elderId, request)) {
                is Outcome.Success -> {
                    submittingContacts.remove(submissionKey)
                    outcomeRequests.remove(requestKey)
                    if (bindingGeneration === generation && current == context) {
                        pendingContacts = pendingCaregiverFollowUps(pendingContacts.map {
                            if (it.actionId == response.value.actionId) response.value else it
                        })
                        button.isEnabled = true
                        overview?.refresh()
                        showContacts()
                    }
                }
                is Outcome.Failure -> {
                    submittingContacts.remove(submissionKey)
                    if (bindingGeneration !== generation || current != context) return@launch
                    button.isEnabled = true
                    Toast.makeText(activity, R.string.caregiver_follow_up_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun recordTime(event: DoseEventState): String = uiContext.getString(
        if (event.lastAcceptedStatus == DoseStatus.TAKEN && event.serverAcceptedTakenAtEpochMillis != null)
            R.string.c3_records_report_time else R.string.c3_records_plan_time,
        uiContext.caregiverInstant(if (event.lastAcceptedStatus == DoseStatus.TAKEN)
            event.serverAcceptedTakenAtEpochMillis ?: event.generationEvidence.plannedAtEpochMillis
            else event.generationEvidence.plannedAtEpochMillis, minutePrecision = true))

    private fun formatRecord(event: DoseEventState): String = listOf(
        event.medicationSnapshot.displayName, uiContext.getString(recordStatus(event).first),
        uiContext.getString(R.string.c3_records_server_state, recordTime(event))
    ).joinToString(". ")

    fun clear() {
        bindingGeneration = Any()
        current = null
        // Destination changes must not discard in-flight guards or retry identities.
        contactDialog?.dismiss()
        outcomeDialog?.dismiss()
        contactDialog = null
        outcomeDialog = null
        pendingContacts = emptyList()
        contactEvents = emptyList()
        current = null
        overviewJob?.cancel()
        historyJob?.cancel()
        store.clear()
        overview = null
        history = null
        result.text = ""
        lastSync.text = ""
        lastSync.isVisible = false
        progress.isVisible = false
        contact.isVisible = false
        stale.isVisible = false
        rows.removeAllViews()
        followUpHost.removeAllViews()
        renderedRows = emptyList()
        refresh.isEnabled = false
    }
}

/** Shared row presentation for live history and visual fixtures. */
internal fun LinearLayout.addRecordsRow(
    medication: String,
    time: String,
    spokenText: String,
    statusLabel: Int = R.string.c3_records_taken,
    statusColor: Int = R.color.c3_records_taken_text,
    statusSurface: Int = R.color.c3_records_taken_surface,
): View {
    if (childCount > 0) addView(View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, R.color.c3_records_outline))
    }, LinearLayout.LayoutParams(-1, resources.displayMetrics.density.toInt().coerceAtLeast(1)).apply {
        val inset = resources.getDimensionPixelSize(R.dimen.c3_records_row_padding)
        marginStart = inset
        marginEnd = inset
    })
    val row = ItemC3RecordsEventBinding.inflate(LayoutInflater.from(context), this, false)
    row.c3RecordMedication.text = medication
    row.c3RecordTime.text = time
    row.c3RecordStatus.setText(statusLabel)
    val icon = when (statusLabel) {
        R.string.c3_records_due -> R.drawable.ic_c3_status_due
        R.string.c3_records_snoozed -> R.drawable.ic_c3_status_snoozed
        R.string.c3_records_missed -> R.drawable.ic_c3_status_missed
        else -> R.drawable.ic_c3_status_taken
    }
    row.c3RecordStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
    row.c3RecordStatus.setTextColor(ContextCompat.getColor(context, statusColor))
    row.c3RecordStatus.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(context, statusSurface))
    row.root.contentDescription = spokenText
    androidx.core.view.ViewCompat.setScreenReaderFocusable(row.root, true)
    val configuration = resources.configuration
    if (configuration.screenWidthDp / configuration.fontScale < 360) {
        row.root.orientation = LinearLayout.VERTICAL
        row.c3RecordDetails.layoutParams = LinearLayout.LayoutParams(-1, -2)
        row.c3RecordStatus.layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.END
            topMargin = resources.getDimensionPixelSize(R.dimen.c3_records_gap)
        }
    }
    addView(row.root)
    return row.root
}

/** Presentation-only fallback: keep title and action readable at large font sizes. */
internal fun View.adaptRecordsHeader() {
    val configuration = resources.configuration
    if (configuration.screenWidthDp / configuration.fontScale >= 280) return
    findViewById<LinearLayout>(R.id.c3_records_title_row).orientation = LinearLayout.VERTICAL
    findViewById<TextView>(R.id.c3_records_title).layoutParams = LinearLayout.LayoutParams(-1, -2)
    findViewById<MaterialButton>(R.id.c3_records_refresh).layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
        gravity = Gravity.END
        topMargin = resources.getDimensionPixelSize(R.dimen.c3_records_gap)
    }
    findViewById<LinearLayout>(R.id.c3_records_context).apply {
        orientation = LinearLayout.VERTICAL
        getChildAt(0).layoutParams = LinearLayout.LayoutParams(-1, -2)
    }
    findViewById<MaterialButton>(R.id.c3_records_switch).layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
        gravity = Gravity.END
    }
}

internal fun confirmedTakenRecords(rows: List<DoseEventState>): List<DoseEventState> = rows.filter {
    it.lastAcceptedStatus == DoseStatus.TAKEN && it.serverAcceptedTakenAtEpochMillis != null
}.sortedByDescending { it.serverAcceptedTakenAtEpochMillis }

/** Only server-accepted events that reached the reminder stage belong in Records. */
internal fun recordsHistory(rows: List<DoseEventState>): List<DoseEventState> = rows.filter {
    it.serverEventId != null && it.lastAcceptedStatus in setOf(DoseStatus.DUE, DoseStatus.SNOOZED, DoseStatus.MISSED, DoseStatus.TAKEN)
}.sortedWith(compareByDescending<DoseEventState> { it.generationEvidence.plannedAtEpochMillis }
    .thenBy { it.serverEventId })

internal fun recordStatus(event: DoseEventState): Triple<Int, Int, Int> = when (event.lastAcceptedStatus) {
    DoseStatus.DUE -> Triple(R.string.c3_records_due, R.color.c3_records_due_text, R.color.c3_records_due_surface)
    DoseStatus.SNOOZED -> Triple(R.string.c3_records_snoozed, R.color.c3_records_snoozed_text, R.color.c3_records_snoozed_surface)
    DoseStatus.MISSED -> Triple(R.string.c3_records_missed, R.color.c3_records_missed_text, R.color.c3_records_missed_surface)
    else -> Triple(R.string.c3_records_taken, R.color.c3_records_taken_text, R.color.c3_records_taken_surface)
}

internal fun pendingCaregiverFollowUps(rows: List<com.group33.shared.contract.CaregiverFollowUpView>) =
    rows.filter { it.state == com.group33.shared.contract.CaregiverFollowUpState.NEEDS_CONTACT }
