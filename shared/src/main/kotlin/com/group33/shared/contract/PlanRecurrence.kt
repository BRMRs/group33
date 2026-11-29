package com.group33.shared.contract

import java.time.LocalDate
import kotlinx.serialization.Serializable

/** ISO weekdays (Monday = 1) or a repeating interval anchored at the plan's inclusive start date. */
@Serializable
data class PlanRecurrence(
    val weekdays: List<Int>? = null,
    val onDays: Int? = null,
    val offDays: Int? = null,
)

fun PlanRecurrence.isValid(): Boolean = if (weekdays != null) {
    val values: List<*> = weekdays
    values.isNotEmpty() && values.all { it is Int && it in 1..7 } && values.distinct().size == values.size &&
        onDays == null && offDays == null
} else {
    onDays != null && onDays > 0 && offDays != null && offDays > 0
}

/** Null denotes the existing daily schedule. An invalid non-null rule never schedules a dose. */
fun PlanRecurrence?.includes(start: LocalDate, date: LocalDate): Boolean =
    date >= start && daysUntilDose(start, date) == 0L

fun PlanRecurrence?.daysUntilDose(start: LocalDate, date: LocalDate): Long? {
    val first = maxOf(start, date)
    val wait = first.toEpochDay() - date.toEpochDay()
    if (this == null) return wait
    if (!isValid()) return null
    val weekdays = weekdays
    if (weekdays != null) {
        val current = first.dayOfWeek.value
        return wait + weekdays.minOf { (it + 7 - current) % 7 }
    }
    val on = checkNotNull(onDays).toLong()
    val full = on + checkNotNull(offDays)
    val day = (first.toEpochDay() - start.toEpochDay()) % full
    return wait + if (day < on) 0 else full - day
}

fun PlanRecurrence?.periodDays(): Long = when {
    this == null -> 1L
    weekdays != null -> 7L
    else -> checkNotNull(onDays).toLong() + checkNotNull(offDays)
}
