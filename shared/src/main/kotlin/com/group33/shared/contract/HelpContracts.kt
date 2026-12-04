package com.group33.shared.contract

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable enum class HelpActionSyncState { PENDING, ACCEPTED, RETRY, REJECTED }
@Serializable data class HelpRequest(
    val actionId: String,
    val elderId: String,
    val groupId: String,
    val occurrenceIds: List<String>,
    val occurredAtEpochMillis: Long,
) {
    init {
        require(UUID.fromString(actionId).toString() == actionId)
        require(elderId.isNotBlank() && groupId.isNotBlank())
        require(occurrenceIds.isNotEmpty() && occurrenceIds.distinct().size == occurrenceIds.size)
        require(occurrenceIds.all { it.isNotBlank() })
        require(occurredAtEpochMillis >= 0)
    }
}

@Serializable data class HelpReceipt(
    val actionId: String,
    val groupId: String,
    val status: HelpActionSyncState,
    val receivedAtEpochMillis: Long,
) {
    init {
        require(UUID.fromString(actionId).toString() == actionId)
        require(groupId.isNotBlank() && status == HelpActionSyncState.ACCEPTED)
        require(receivedAtEpochMillis >= 0)
    }
}

@Serializable enum class CaregiverFollowUpState { NEEDS_CONTACT, RESOLVED }
@Serializable enum class CaregiverFollowUpOutcome { TAKEN, NOT_TAKEN, UNABLE_TO_CONFIRM }

@Serializable data class CaregiverFollowUpOutcomeRequest(
    val entryId: String,
    val followUpActionId: String,
    val outcome: CaregiverFollowUpOutcome,
    /** Null is an explicit statement that the actual dose time is unknown. */
    val actualAtEpochMillis: Long?,
    val enteredAtEpochMillis: Long,
    val expectedRevision: Int,
) {
    init {
        require(UUID.fromString(entryId).toString() == entryId)
        require(UUID.fromString(followUpActionId).toString() == followUpActionId)
        require(enteredAtEpochMillis >= 0 && expectedRevision >= 0)
        require(actualAtEpochMillis == null || actualAtEpochMillis in 0..enteredAtEpochMillis)
    }
}

@Serializable data class CaregiverFollowUpOutcomeEntry(
    val entryId: String,
    val followUpActionId: String,
    val elderId: String,
    val caregiverId: String,
    val outcome: CaregiverFollowUpOutcome,
    val actualAtEpochMillis: Long?,
    val enteredAtEpochMillis: Long,
    val receivedAtEpochMillis: Long,
    val revision: Int,
) {
    init {
        require(UUID.fromString(entryId).toString() == entryId)
        require(UUID.fromString(followUpActionId).toString() == followUpActionId)
        require(elderId.isNotBlank() && caregiverId.isNotBlank())
        require(enteredAtEpochMillis >= 0 && receivedAtEpochMillis >= enteredAtEpochMillis)
        require(actualAtEpochMillis == null || actualAtEpochMillis in 0..enteredAtEpochMillis)
        require(revision > 0)
    }
}

@Serializable data class CaregiverFollowUpView(
    val actionId: String,
    val groupId: String,
    val elderId: String,
    val occurrenceIds: List<String>,
    val occurredAtEpochMillis: Long,
    val receivedAtEpochMillis: Long,
    val state: CaregiverFollowUpState = CaregiverFollowUpState.NEEDS_CONTACT,
    val revision: Int = 0,
    val currentOutcome: CaregiverFollowUpOutcomeEntry? = null,
) {
    init {
        require(UUID.fromString(actionId).toString() == actionId)
        require(groupId.isNotBlank() && elderId.isNotBlank())
        require(occurrenceIds.isNotEmpty() && occurrenceIds.distinct().size == occurrenceIds.size)
        require(occurrenceIds.all { it.isNotBlank() })
        require(occurredAtEpochMillis >= 0 && receivedAtEpochMillis >= occurredAtEpochMillis)
        require(revision >= 0 && (currentOutcome == null) == (revision == 0))
        currentOutcome?.let {
            require(it.followUpActionId == actionId && it.elderId == elderId && it.revision == revision)
            require(state == if (it.outcome == CaregiverFollowUpOutcome.UNABLE_TO_CONFIRM)
                CaregiverFollowUpState.NEEDS_CONTACT else CaregiverFollowUpState.RESOLVED)
        }
    }
}
