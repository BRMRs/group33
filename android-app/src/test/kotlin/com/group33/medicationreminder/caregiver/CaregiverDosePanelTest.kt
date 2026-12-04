package com.group33.medicationreminder.caregiver

import com.group33.medicationreminder.core.data.contract.DoseEventState
import com.group33.shared.contract.MedicationText
import com.group33.shared.contract.OccurrenceGenerationEvidence
import com.group33.shared.contract.OccurrenceKey
import com.group33.shared.contract.TimeResolutionPolicy
import com.group33.shared.model.DoseStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.group33.shared.contract.CaregiverFollowUpState
import com.group33.shared.contract.CaregiverFollowUpView
import com.group33.shared.contract.CaregiverFollowUpOutcome
import com.group33.shared.contract.CaregiverFollowUpOutcomeEntry
import java.util.UUID

class CaregiverDosePanelTest {
    private val occurrence = OccurrenceKey("plan", "2026-11-11", "08:00")
    private val evidence = OccurrenceGenerationEvidence(
        "generation", occurrence, 1, 1, "Asia/Shanghai", 1, 28_800,
        TimeResolutionPolicy.P0_TIME_V1, "snapshot", 1,
    )

    private fun event(status: DoseStatus, acceptedAt: Long? = null) = DoseEventState(
        occurrence, "event-$status", evidence, "medication", MedicationText("Medicine", "1", null),
        10, status, status, emptyList(), serverAcceptedTakenAtEpochMillis = acceptedAt,
    )

    @Test fun onlyMissedRecordsProduceNoConfirmedDose() {
        assertTrue(confirmedTakenRecords(listOf(event(DoseStatus.MISSED))).isEmpty())
    }

    @Test fun historyIncludesEveryAcceptedReminderStateButNotScheduledCandidates() {
        val rows = DoseStatus.values().map { event(it) }
        assertEquals(setOf(DoseStatus.DUE, DoseStatus.SNOOZED, DoseStatus.TAKEN, DoseStatus.MISSED),
            recordsHistory(rows).map { it.lastAcceptedStatus }.toSet())
        assertTrue(recordsHistory(listOf(event(DoseStatus.DUE).copy(serverEventId = null))).isEmpty())
    }

    @Test fun localTakenDoesNotRepaintAcceptedMissedHistory() {
        val row = event(DoseStatus.MISSED).copy(effectiveStatus = DoseStatus.TAKEN)
        assertEquals(DoseStatus.MISSED, recordsHistory(listOf(row)).single().lastAcceptedStatus)
    }

    @Test fun historyOrderUsesPlannedTimeThenStableEventIdentity() {
        val older = event(DoseStatus.DUE)
        val newer = event(DoseStatus.SNOOZED).copy(
            generationEvidence = evidence.copy(plannedAtEpochMillis = 2))
        assertEquals(listOf(newer, older), recordsHistory(listOf(older, newer)))
    }

    @Test fun newerMissedRecordDoesNotReplaceLatestConfirmedTakenDose() {
        val confirmed = event(DoseStatus.TAKEN, acceptedAt = 100)
        assertEquals(listOf(confirmed), confirmedTakenRecords(listOf(event(DoseStatus.MISSED), confirmed)))
    }

    @Test fun resolvedFollowUpIsNotPresentedAsPendingContact() {
        fun followUp(state: CaregiverFollowUpState): CaregiverFollowUpView {
            val actionId = UUID.randomUUID().toString()
            val outcome = if (state == CaregiverFollowUpState.RESOLVED) CaregiverFollowUpOutcomeEntry(
                UUID.randomUUID().toString(), actionId, "elder", "caregiver",
                CaregiverFollowUpOutcome.TAKEN, null, 3, 3, 1,
            ) else null
            return CaregiverFollowUpView(actionId, "group", "elder", listOf("occurrence"), 1, 2,
                state, if (outcome == null) 0 else 1, outcome)
        }
        val pending = followUp(CaregiverFollowUpState.NEEDS_CONTACT)
        assertEquals(listOf(pending), pendingCaregiverFollowUps(listOf(
            pending, followUp(CaregiverFollowUpState.RESOLVED))))
    }
}
