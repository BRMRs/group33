package com.group33.medicationreminder.caregiver

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.group33.medicationreminder.R
import com.group33.medicationreminder.core.data.contract.*
import com.group33.shared.contract.UserView
import com.group33.shared.model.DoseStatus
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
    init {
        text().apply {
            setText(R.string.dose_records_history)
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }
    }
    private val result = text().apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private val refresh = MaterialButton(activity).apply {
        setText(R.string.dose_records_refresh)
        setOnClickListener { overview?.refresh() }
        host.addView(this)
    }
    private val followUpHost = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        host.addView(this)
    }
    private val store = ViewModelStore()
    private var current: CaregiverElderContext? = null
    private var overview: CaregiverFeedbackViewModel? = null
    private var history: CaregiverHistoryViewModel? = null
    private var overviewJob: Job? = null
    private var historyJob: Job? = null

    private fun text() = TextView(activity).apply { textSize = 18f; host.addView(this) }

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
        val accepted = confirmedTakenRecords(historical.events)
        val authorized = state.access == AccessState.AUTHORIZED && cache?.access == AccessState.AUTHORIZED
        val followUps = pendingCaregiverFollowUps(cache?.value?.followUps.orEmpty())
        val hasLocalData = cache?.hasLocalData == true || followUps.isNotEmpty()
        result.text = when {
            !authorized || !hasLocalData -> activity.getString(
                if (state.isRefreshing || state.isLoading) R.string.dose_records_loading else R.string.dose_records_unavailable)
            accepted.isEmpty() -> activity.getString(R.string.dose_records_empty)
            else -> accepted.joinToString("\n\n", transform = ::formatTaken)
        }
        // Keep pending contact visible with the caregiver's records.
        if (authorized && followUps.isNotEmpty()) {
            result.append("\n" + activity.getString(R.string.c3_needs_contact))
        }
        followUpHost.removeAllViews()
        if (authorized) followUps.forEach { followUp ->
            followUpHost.addView(MaterialButton(activity).apply {
                setText(R.string.caregiver_follow_up_record_outcome)
                setOnClickListener { chooseOutcome(followUp, this) }
            })
        }
        if (authorized && state.isStale) {
            result.append("\n" + activity.getString(R.string.chain_stale))
        }
    }

    private fun chooseOutcome(followUp: com.group33.shared.contract.CaregiverFollowUpView, button: MaterialButton) {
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
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.caregiver_follow_up_title)
            .setItems(labels) { _, index -> submitOutcome(followUp, values[index], button) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun submitOutcome(
        followUp: com.group33.shared.contract.CaregiverFollowUpView,
        outcome: com.group33.shared.contract.CaregiverFollowUpOutcome,
        button: MaterialButton,
    ) {
        button.isEnabled = false
        val request = com.group33.shared.contract.CaregiverFollowUpOutcomeRequest(
            UUID.randomUUID().toString(), followUp.actionId, outcome, null,
            System.currentTimeMillis(), followUp.revision,
        )
        activity.lifecycleScope.launch {
            when (dashboard.recordFollowUpOutcome(followUp.elderId, request)) {
                is Outcome.Success -> Unit
                is Outcome.Failure -> {
                    button.isEnabled = true
                    Toast.makeText(activity, R.string.caregiver_follow_up_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun formatTaken(event: DoseEventState): String =
        activity.getString(R.string.dose_records_taken, event.medicationSnapshot.displayName,
            activity.caregiverInstant(checkNotNull(event.serverAcceptedTakenAtEpochMillis)))

    fun clear() {
        current = null
        overviewJob?.cancel()
        historyJob?.cancel()
        store.clear()
        overview = null
        history = null
        result.text = ""
    }
}

internal fun confirmedTakenRecords(rows: List<DoseEventState>): List<DoseEventState> = rows.filter {
    it.lastAcceptedStatus == DoseStatus.TAKEN && it.serverAcceptedTakenAtEpochMillis != null
}.sortedByDescending { it.serverAcceptedTakenAtEpochMillis }

internal fun pendingCaregiverFollowUps(rows: List<com.group33.shared.contract.CaregiverFollowUpView>) =
    rows.filter { it.state == com.group33.shared.contract.CaregiverFollowUpState.NEEDS_CONTACT }
