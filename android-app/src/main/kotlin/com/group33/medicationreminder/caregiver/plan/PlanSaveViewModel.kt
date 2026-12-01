package com.group33.medicationreminder.caregiver.plan

import androidx.lifecycle.ViewModel
import com.group33.medicationreminder.core.data.contract.*
import com.group33.shared.contract.*
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex

enum class PlanSaveStatus { IDLE, SUBMITTING, NOT_SUBMITTED, REJECTED, AWAITING_CONFIRMATION, CONFIRMED }
enum class PlanSaveInputError { INVALID_FIELDS, PHOTO_REQUIRED, WRONG_ELDER, TIME_ZONE_CONFIRMATION_REQUIRED }

data class PlanSaveState(
    val status: PlanSaveStatus = PlanSaveStatus.IDLE,
    val request: ConfirmReminderPlanRequest? = null,
    val operationId: String? = null,
    val error: RepositoryError? = null,
    val inputError: PlanSaveInputError? = null,
    val cacheState: CacheState? = null,
    val updateRequest: UpdateReminderPlanRequest? = null,
)

internal fun planMutationTarget(plan: ReminderPlanView) = "${plan.elderId}/${plan.id}"

/** One plan operation, bound to one authenticated scope and Elder. */
class PlanSaveViewModel(
    private val elderId: String,
    private val scope: RepositoryScope,
    private val plans: ReminderPlanRepository,
    private val commands: OnlineCommandRepository,
    private val existingPlan: ReminderPlanView? = null,
    private val removing: Boolean = false,
) : ViewModel() {
    private val mutableState = MutableStateFlow(PlanSaveState())
    val state = mutableState.asStateFlow()
    private val lock = Mutex()
    private var context: CommandContext? = null
    private val kind = when {
        removing -> OnlineCommandKind.DEACTIVATE_PLAN
        existingPlan != null -> OnlineCommandKind.UPDATE_PLAN
        else -> OnlineCommandKind.CONFIRM_PLAN
    }
    private val targetId = existingPlan?.let(::planMutationTarget) ?: elderId

    init {
        require(elderId.isNotBlank())
        require(existingPlan == null || existingPlan.elderId == elderId)
        require(!removing || existingPlan != null)
    }

    /** Call from the UI coroutine. Duplicate taps and unresolved/confirmed saves never start another intent. */
    suspend fun save(input: PlanFormInput, photo: MedicationPhotoView?, acknowledgement: TimeZoneAcknowledgement) {
        check(!removing)
        submit {
            val form = PlanFormViewModel().apply { updateInput(input) }
            val invalid = when {
                !form.validate() -> PlanSaveInputError.INVALID_FIELDS
                existingPlan == null && (photo == null || photo.id.isBlank()) -> PlanSaveInputError.PHOTO_REQUIRED
                photo != null && photo.elderId != elderId -> PlanSaveInputError.WRONG_ELDER
                !validAcknowledgement(input.executionTimeZoneId, acknowledgement) -> PlanSaveInputError.TIME_ZONE_CONFIRMATION_REQUIRED
                else -> null
            }
            if (invalid != null) {
                mutableState.value = state.value.copy(inputError = invalid)
                return@submit null
            }
            val fields = checkNotNull(form.state.value.validatedFields)
            // P0_CANONICAL_V1: validate duplicates first, then sort times for intent equality.
            // Preserve medication text exactly; the form still retains the user's display order.
            val canonicalPlan = fields.plan.copy(localTimes = fields.plan.localTimes.sorted())
            val plan = existingPlan
            if (plan == null) {
                val request = ConfirmReminderPlanRequest(checkNotNull(photo).id, fields.medication, canonicalPlan, acknowledgement)
                Submission(request = request) { plans.confirm(elderId, request, it) }
            } else {
                val request = UpdateReminderPlanRequest(plan.revision, canonicalPlan, acknowledgement, fields.medication)
                Submission(update = request) { plans.update(plan.id, request, it) }
            }
        }
    }

    internal suspend fun deactivate() {
        check(removing)
        val plan = checkNotNull(existingPlan)
        submit { Submission { plans.deactivate(plan.id, plan.revision, it) } }
    }

    private data class Submission(
        val request: ConfirmReminderPlanRequest? = null,
        val update: UpdateReminderPlanRequest? = null,
        val send: suspend (CommandContext) -> OnlineCommandResult<*>,
    )

    private suspend fun submit(prepare: () -> Submission?) {
        if (!lock.tryLock()) return
        var dispatched = false
        try {
            if (state.value.status in setOf(PlanSaveStatus.AWAITING_CONFIRMATION, PlanSaveStatus.CONFIRMED)) return
            val submission = prepare() ?: return
            if (context == null && existingPlan != null && restorePendingMutation()) return
            val previous = state.value
            val unchanged = previous.request == submission.request && previous.updateRequest == submission.update
            // Unchanged rejections need the journal's explicit retryRejected flow, not another confirm call.
            if (previous.status == PlanSaveStatus.REJECTED && unchanged) return
            // Same unsent payload keeps its original intent; changed content starts a new one.
            if (!unchanged) context = null
            mutableState.value = PlanSaveState(PlanSaveStatus.SUBMITTING, submission.request, context?.operationId,
                updateRequest = submission.update)
            if (context == null) {
                when (val begun = commands.begin(kind, targetId)) {
                    is Outcome.Failure -> {
                        mutableState.value = state.value.copy(status = PlanSaveStatus.NOT_SUBMITTED, error = begun.error)
                        return
                    }
                    is Outcome.Success -> {
                        val value = begun.value
                        require(value.scope == scope && value.commandKind == kind && value.targetId == targetId)
                        context = value
                        mutableState.value = state.value.copy(operationId = value.operationId)
                    }
                }
            }
            val command = checkNotNull(context)
            // Once dispatch may have started, exceptions/cancellation cannot prove that no save occurred.
            dispatched = true
            val result = submission.send(command)
            require(result.operationId == command.operationId)
            mutableState.value = when (result) {
                is OnlineCommandResult.Confirmed -> state.value.copy(status = PlanSaveStatus.CONFIRMED, cacheState = result.cacheState)
                is OnlineCommandResult.AwaitingConfirmation -> state.value.copy(status = PlanSaveStatus.AWAITING_CONFIRMATION)
                is OnlineCommandResult.Rejected -> state.value.copy(status = PlanSaveStatus.REJECTED, error = result.error)
                is OnlineCommandResult.NotSubmitted -> state.value.copy(status = PlanSaveStatus.NOT_SUBMITTED, error = result.error)
            }
        } catch (cancelled: CancellationException) {
            if (state.value.status == PlanSaveStatus.SUBMITTING) mutableState.value = state.value.copy(
                status = if (dispatched) PlanSaveStatus.AWAITING_CONFIRMATION else PlanSaveStatus.NOT_SUBMITTED)
            throw cancelled
        } catch (_: Exception) {
            if (state.value.status == PlanSaveStatus.SUBMITTING) mutableState.value = state.value.copy(
                status = if (dispatched) PlanSaveStatus.AWAITING_CONFIRMATION else PlanSaveStatus.NOT_SUBMITTED,
                error = if (dispatched) null else RepositoryError.Local(LocalFailureCode.STORAGE_UNAVAILABLE))
            // Unexpected adapter errors after dispatch remain unknown; no raw error text reaches the UI.
        } finally { lock.unlock() }
    }

    private suspend fun restorePendingMutation(): Boolean {
        val pending = commands.observeCommands().first().firstOrNull {
            it.scope == scope && it.commandKind == kind && it.targetId == targetId &&
                (it.state == OnlineCommandState.AWAITING_CONFIRMATION ||
                    it.state == OnlineCommandState.CONFIRMED && it.cacheState == CacheState.REFRESH_REQUIRED)
        } ?: return false
        context = CommandContext(pending.operationId, scope, kind, targetId)
        mutableState.value = PlanSaveState(
            status = PlanSaveStatus.valueOf(pending.state.name),
            operationId = pending.operationId,
            cacheState = pending.cacheState,
            error = pending.error,
        )
        return true
    }

    /** Reconcile only the original unknown save or confirmed cache update, never create or replay a rejected intent. */
    suspend fun reconcile() {
        if (!lock.tryLock()) return
        try {
            val current = state.value
            val command = context ?: return
            if (current.status != PlanSaveStatus.AWAITING_CONFIRMATION &&
                !(current.status == PlanSaveStatus.CONFIRMED && current.cacheState == CacheState.REFRESH_REQUIRED)) return
            when (val outcome = commands.resume(command.operationId)) {
                is Outcome.Failure -> mutableState.value = current.copy(error = outcome.error)
                is Outcome.Success -> {
                    val record = outcome.value
                    require(record.operationId == command.operationId && record.scope == scope &&
                        record.commandKind == command.commandKind && record.targetId == targetId)
                    // A confirmed service write cannot be downgraded by stale recovery data.
                    if (current.status == PlanSaveStatus.CONFIRMED && record.state != OnlineCommandState.CONFIRMED) return
                    mutableState.value = current.copy(
                        status = when (record.state) {
                            OnlineCommandState.CONFIRMED -> PlanSaveStatus.CONFIRMED
                            OnlineCommandState.AWAITING_CONFIRMATION -> PlanSaveStatus.AWAITING_CONFIRMATION
                            OnlineCommandState.REJECTED -> PlanSaveStatus.REJECTED
                            OnlineCommandState.NOT_SUBMITTED -> PlanSaveStatus.NOT_SUBMITTED
                        },
                        cacheState = record.cacheState, error = record.error,
                    )
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) {
            // Retain the known status and original ID when recovery cannot be trusted.
        } finally { lock.unlock() }
    }

    private fun validAcknowledgement(zone: String, ack: TimeZoneAcknowledgement): Boolean {
        if (ack.executionTimeZoneId != zone) return false
        val known = ZoneId.getAvailableZoneIds()
        val matched = ack.caregiverTimeZoneId in known && ack.observedElderTimeZoneId in known &&
            ack.caregiverTimeZoneId == zone && ack.observedElderTimeZoneId == zone
        return matched || ack.mismatchAcknowledged
    }
}
