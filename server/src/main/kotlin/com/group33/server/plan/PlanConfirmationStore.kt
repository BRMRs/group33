package com.group33.server.plan

import com.group33.server.photo.PhotoMetadataStore
import com.group33.server.photo.PhotoMetadataTransaction
import com.group33.shared.contract.*
import java.util.Collections
import java.util.UUID

internal fun PlanRevisionView.medicationAt(localTime: String): MedicationText =
    dosageByTime?.let { medicationSnapshot.copy(dosageText = it.getValue(localTime)) } ?: medicationSnapshot

internal data class PlanConfirmationKey(val actorId: String, val operationId: UUID)
internal class PlanConfirmationOperation(val installationId: String, val elderId: String, val fingerprint: String,
    val receipt: ConfirmReminderPlanResponse? = null, val rejection: PlanConfirmationResult.Rejected? = null) {
    init { require((receipt == null) != (rejection == null)) }
    override fun toString() = "PlanConfirmationOperation(REDACTED)"
}

/** First-confirmation seam only; current relation, ready photo, resources, revision and receipt share one guard. */
internal interface PlanConfirmationStore : PhotoMetadataStore {
    fun <T> confirmationTransaction(work: (PlanConfirmationTransaction) -> T): T
    /** In-memory adapters retain their guard; persistent adapters provide a single read-only snapshot. */
    fun <T> planReadTransaction(work: (PlanReadTransaction) -> T): T = confirmationTransaction { work(it) }
}

/** Collection reads need current authorization and retained versions, never publication or receipt writes. */
internal interface PlanReadTransaction {
    fun activeRelationship(elderId: String): CareRelationshipView?
    fun medications(elderId: String): List<MedicationView>
    fun plans(elderId: String): List<ReminderPlanView>
    fun revisions(elderId: String): List<PlanRevisionView>
}

internal interface PlanConfirmationTransaction : PhotoMetadataTransaction, PlanReadTransaction {
    fun confirmationOperation(key: PlanConfirmationKey): PlanConfirmationOperation?
    fun putConfirmationOperation(key: PlanConfirmationKey, value: PlanConfirmationOperation)
    fun insertMedication(value: MedicationView)
    fun insertPlan(value: ReminderPlanView)
    fun insertRevision(value: PlanRevisionView)
}

/** Shared wire DTOs contain List, so the process-local store must detach and freeze caller-owned lists. */
internal object PlanConfirmationCopies {
    fun plan(value: ReminderPlanView) = value.copy(localTimes = Collections.unmodifiableList(value.localTimes.toList()),
        recurrence = value.recurrence.detached(), dosageByTime = value.dosageByTime.detachedDosages())
    fun revision(value: PlanRevisionView) = value.copy(localTimes = Collections.unmodifiableList(value.localTimes.toList()),
        recurrence = value.recurrence.detached(), dosageByTime = value.dosageByTime.detachedDosages())
    fun receipt(value: ConfirmReminderPlanResponse) = value.copy(plan = plan(value.plan))
    fun operation(value: PlanConfirmationOperation) = PlanConfirmationOperation(value.installationId, value.elderId,
        value.fingerprint, value.receipt?.let(::receipt), value.rejection?.copy(violations = value.rejection.violations.toList()))
    fun initialRevision(response: ConfirmReminderPlanResponse): PlanRevisionView {
        val p = response.plan; val m = response.medication
        return PlanRevisionView(p.id, p.elderId, p.medicationId, p.revision, p.localTimes.toList(), p.startDate,
            p.executionTimeZoneId, p.active, p.effectiveFromEpochMillis, p.confirmedAtEpochMillis,
            MedicationText(m.displayName, m.dosageText, m.instructions), p.endDate, p.recurrence.detached(),
            p.dosageByTime.detachedDosages())
    }
}
