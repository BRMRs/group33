package com.group33.medicationreminder.caregiver.plan

import androidx.lifecycle.ViewModel
import com.group33.shared.contract.MedicationText
import com.group33.shared.contract.PlanRecurrence
import com.group33.shared.contract.ReminderPlanDraft
import com.group33.shared.contract.daysUntilDose
import com.group33.shared.contract.isValid
import com.group33.shared.contract.matchesReminderTimes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal val ALL_PLAN_WEEKDAYS = DayOfWeek.values().toSet()

data class PlanFormInput(
    val displayName: String = "",
    val dosageText: String = "",
    val instructions: String = "",
    val localTimes: List<String> = emptyList(),
    val startDate: String = "",
    val endDate: String = "",
    val executionTimeZoneId: String = "",
    val dose: PlanDoseInput? = null,
    val cycle: PlanCycle? = null,
    val selectedWeekdays: Set<DayOfWeek> = ALL_PLAN_WEEKDAYS,
    val dosageByTime: Map<String, String>? = null,
)

data class PlanCycle(val onDays: Int, val offDays: Int)

internal fun PlanFormInput.planRecurrence(): PlanRecurrence? =
    cycle?.let { PlanRecurrence(onDays = it.onDays, offDays = it.offDays) }
        ?: selectedWeekdays.takeUnless { it == ALL_PLAN_WEEKDAYS }
            ?.let { PlanRecurrence(weekdays = it.map(DayOfWeek::getValue).sorted()) }

enum class PlanDoseUnit { PILL, TABLET, GRAM, MILLIGRAM, MILLILITER }

data class PlanDoseInput(
    val days: String = "",
    val dailyDoses: String = "",
    val pillsPerDose: String = "",
    val unit: PlanDoseUnit = PlanDoseUnit.PILL,
    // A non-null list holds the amounts for each reminder, in the same order as localTimes.
    val perTimeAmounts: List<String>? = null,
) {
    fun pillAmount(): String? = positiveDoseAmount(pillsPerDose)
}

private val DOSE_AMOUNT = Regex("[0-9]+(?:[.,][0-9]+)?")

internal fun parseDoseAmount(value: String) =
    value.takeIf(DOSE_AMOUNT::matches)?.replace(',', '.')?.toBigDecimalOrNull()

internal fun positiveDoseAmount(value: String): String? =
    parseDoseAmount(value)?.takeIf { it.signum() > 0 }?.stripTrailingZeros()?.toPlainString()

internal fun defaultReminderTimes(count: Int): List<String>? = when (count) {
    1 -> listOf("08:00")
    2 -> listOf("08:00", "19:00")
    3 -> listOf("08:00", "12:00", "19:00")
    else -> null
}

enum class PlanFormField { NAME, DOSAGE, COURSE_DAYS, DAILY_DOSES, TIMES, FREQUENCY, START_DATE, END_DATE, TIME_ZONE }
enum class PlanFormError {
    REQUIRED, INVALID_TIME, DUPLICATE_TIME, INVALID_DATE, END_BEFORE_START, INVALID_ZONE,
    INVALID_COURSE_DAYS, INVALID_DAILY_DOSES, DOSE_COUNT_MISMATCH, INVALID_PILL_AMOUNT, INVALID_TIMED_DOSES,
    WEEKDAYS_REQUIRED, INVALID_CYCLE, NO_SCHEDULED_DATES,
}

/** Locally valid fields only, not an authorized or confirmed plan. */
data class ValidatedPlanFields(val medication: MedicationText, val plan: ReminderPlanDraft)

data class PlanFormState(
    val input: PlanFormInput = PlanFormInput(),
    val errors: Map<PlanFormField, PlanFormError> = emptyMap(),
    val validatedFields: ValidatedPlanFields? = null,
)

/** Input preparation only. Photo readiness, timezone acknowledgement and saving belong to the editor integration. */
class PlanFormViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(PlanFormState())
    val state = mutableState.asStateFlow()

    fun updateInput(input: PlanFormInput) {
        mutableState.value = PlanFormState(input.copy(
            localTimes = input.localTimes.toList(),
            dose = input.dose?.let { it.copy(perTimeAmounts = it.perTimeAmounts?.toList()) },
            selectedWeekdays = input.selectedWeekdays.toSet(),
            dosageByTime = input.dosageByTime?.toMap(),
        ))
    }

    fun validate(): Boolean {
        val input = state.value.input
        val errors = mutableMapOf<PlanFormField, PlanFormError>()
        if (input.displayName.isBlank()) errors[PlanFormField.NAME] = PlanFormError.REQUIRED
        if (input.dosageText.isBlank()) errors[PlanFormField.DOSAGE] = PlanFormError.REQUIRED
        when {
            input.localTimes.isEmpty() -> errors[PlanFormField.TIMES] = PlanFormError.REQUIRED
            input.localTimes.any { !TIME.matches(it) } -> errors[PlanFormField.TIMES] = PlanFormError.INVALID_TIME
            input.localTimes.distinct().size != input.localTimes.size -> errors[PlanFormField.TIMES] = PlanFormError.DUPLICATE_TIME
        }
        val start = parsePlanDate(input.startDate)
        val end = input.endDate.takeIf { it.isNotEmpty() }?.let(::parsePlanDate)
        if (start == null) errors[PlanFormField.START_DATE] =
            if (input.startDate.isEmpty()) PlanFormError.REQUIRED else PlanFormError.INVALID_DATE
        if (input.endDate.isNotEmpty() && end == null) errors[PlanFormField.END_DATE] = PlanFormError.INVALID_DATE
        if (start != null && end != null && end < start) errors[PlanFormField.END_DATE] = PlanFormError.END_BEFORE_START
        val recurrence = input.planRecurrence()
        if (recurrence != null) {
            when {
                !recurrence.isValid() -> errors[PlanFormField.FREQUENCY] =
                    if (input.cycle == null) PlanFormError.WEEKDAYS_REQUIRED else PlanFormError.INVALID_CYCLE
                start != null && (end == null || end >= start) -> {
                    val last = end ?: LocalDate.of(9999, 12, 31)
                    val wait = checkNotNull(recurrence.daysUntilDose(start, start))
                    if (wait > last.toEpochDay() - start.toEpochDay()) {
                        errors[PlanFormField.FREQUENCY] = PlanFormError.NO_SCHEDULED_DATES
                    }
                }
            }
        }
        val timedDosage = input.dosageByTime
        if (timedDosage != null && !timedDosage.matchesReminderTimes(input.localTimes)) {
            errors[PlanFormField.DOSAGE] = PlanFormError.INVALID_TIMED_DOSES
        }
        input.dose?.let { dose ->
            val amounts = dose.perTimeAmounts
            when {
                amounts != null && (timedDosage == null || amounts.size != input.localTimes.size ||
                    amounts.any { positiveDoseAmount(it) == null }) ->
                    errors[PlanFormField.DOSAGE] = PlanFormError.INVALID_TIMED_DOSES
                amounts == null && dose.pillAmount() == null ->
                    errors[PlanFormField.DOSAGE] = PlanFormError.INVALID_PILL_AMOUNT
            }
            val dailyDoses = dose.dailyDoses.toIntOrNull()
            if (dailyDoses == null || dailyDoses !in 1..1440) {
                errors[PlanFormField.DAILY_DOSES] = PlanFormError.INVALID_DAILY_DOSES
            } else if (dailyDoses != input.localTimes.size) {
                errors[PlanFormField.DAILY_DOSES] = PlanFormError.DOSE_COUNT_MISMATCH
            }
            if (dose.days.isNotEmpty()) {
                val expectedEnd = courseEndDate(start, dose.days)
                if (dose.days.toIntOrNull()?.let { it > 0 } != true ||
                    (start != null && (expectedEnd == null || expectedEnd != end))) {
                    errors[PlanFormField.COURSE_DAYS] = PlanFormError.INVALID_COURSE_DAYS
                }
            }
        }
        if (input.executionTimeZoneId !in ZoneId.getAvailableZoneIds()) errors[PlanFormField.TIME_ZONE] =
            if (input.executionTimeZoneId.isBlank()) PlanFormError.REQUIRED else PlanFormError.INVALID_ZONE

        val fields = if (errors.isEmpty()) ValidatedPlanFields(
            // Only an empty editor means no instructions; preserve all supplied text for intent identity.
            MedicationText(input.displayName, input.dosageText, input.instructions.takeIf { it.isNotEmpty() }),
            ReminderPlanDraft(input.localTimes.toList(), input.startDate, input.executionTimeZoneId,
                input.endDate.takeIf { it.isNotEmpty() }, recurrence, timedDosage?.toSortedMap()),
        ) else null
        mutableState.value = PlanFormState(input, errors.toMap(), fields)
        return fields != null
    }

    private companion object {
        val TIME = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
    }
}

private val PLAN_DATE = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

internal fun parsePlanDate(value: String): LocalDate? {
    if (!PLAN_DATE.matches(value)) return null
    return try { LocalDate.parse(value) } catch (_: DateTimeParseException) { null }
}

internal fun courseEndDate(start: LocalDate?, days: String): LocalDate? {
    val count = days.toIntOrNull()?.takeIf { it > 0 } ?: return null
    return start?.plusDays(count.toLong() - 1)?.takeIf { it.year <= 9999 }
}

internal fun courseDays(start: LocalDate?, end: LocalDate?): String =
    if (start != null && end != null && end >= start) (ChronoUnit.DAYS.between(start, end) + 1).toString() else ""
