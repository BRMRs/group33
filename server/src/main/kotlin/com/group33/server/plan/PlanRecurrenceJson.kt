package com.group33.server.plan

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.databind.ObjectMapper
import com.group33.shared.contract.PlanRecurrence
import com.group33.shared.contract.PlanRevisionView
import com.group33.shared.contract.ReminderPlanDraft
import com.group33.shared.contract.ReminderPlanView
import java.util.Collections

private interface OptionalPlanRecurrence {
    @get:JsonInclude(JsonInclude.Include.NON_NULL)
    val recurrence: PlanRecurrence?
}

/** Preserve the v1 daily payload and the fingerprints already stored for its commands. */
internal fun ObjectMapper.omitAbsentPlanRecurrence() = apply {
    addMixIn(ReminderPlanDraft::class.java, OptionalPlanRecurrence::class.java)
    addMixIn(ReminderPlanView::class.java, OptionalPlanRecurrence::class.java)
    addMixIn(PlanRevisionView::class.java, OptionalPlanRecurrence::class.java)
}

internal fun PlanRecurrence?.detached(): PlanRecurrence? =
    this?.copy(weekdays = weekdays?.let { Collections.unmodifiableList(it.toList()) })

internal fun ReminderPlanDraft.detached(): ReminderPlanDraft =
    copy(localTimes = localTimes.toList(), recurrence = recurrence.detached())

internal fun ReminderPlanDraft.canonical(): ReminderPlanDraft =
    copy(localTimes = localTimes.sorted(),
        recurrence = recurrence?.let { it.copy(weekdays = it.weekdays?.sortedWith(nullsLast(naturalOrder<Int>()))) })
