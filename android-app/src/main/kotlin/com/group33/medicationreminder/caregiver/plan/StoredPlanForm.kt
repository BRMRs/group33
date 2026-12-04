package com.group33.medicationreminder.caregiver.plan

import android.content.Context
import android.content.res.Configuration
import com.group33.medicationreminder.R
import com.group33.shared.contract.MedicationView
import com.group33.shared.contract.ReminderPlanView
import java.time.DayOfWeek
import java.util.Locale

internal fun PlanDoseUnit.labelResource() = when (this) {
    PlanDoseUnit.PILL -> R.string.c2_editor_unit_pill
    PlanDoseUnit.TABLET -> R.string.c2_editor_unit_tablet
    PlanDoseUnit.GRAM -> R.string.c2_editor_unit_gram
    PlanDoseUnit.MILLIGRAM -> R.string.c2_editor_unit_mg
    PlanDoseUnit.MILLILITER -> R.string.c2_editor_unit_ml
}

internal fun Context.formatPlanDose(amount: String, unit: PlanDoseUnit): String =
    if (unit == PlanDoseUnit.PILL) getString(R.string.c2_editor_dosage_per_dose, amount)
    else getString(R.string.c2_editor_dose_with_unit, amount, getString(unit.labelResource()))

/** Recognizes app-generated dose text without changing free-form doses from older plans. */
internal class PlanDoseText(private val context: Context) {
    private val patternsByUnit by lazy {
        val locales = listOf(Locale.US, Locale.SIMPLIFIED_CHINESE).map { locale ->
            context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
        }
        val placeholder = "__AMOUNT__"
        PlanDoseUnit.entries.associateWith { unit ->
            locales.map { localized ->
                val (before, after) = localized.formatPlanDose(placeholder, unit).split(placeholder, limit = 2)
                Regex("${Regex.escape(before)}([0-9]+(?:[.,][0-9]+)?)${Regex.escape(after)}")
            }
        }
    }

    fun amount(text: String, unit: PlanDoseUnit): String? =
        patternsByUnit.getValue(unit).firstNotNullOfOrNull { pattern ->
            pattern.matchEntire(text)?.groupValues?.get(1)?.let(::positiveDoseAmount)
        }

    fun display(text: String): String = PlanDoseUnit.entries.firstNotNullOfOrNull { unit ->
        amount(text, unit)?.let { context.formatPlanDose(it, unit) }
    } ?: text
}

internal fun storedPlanForm(context: Context, plan: ReminderPlanView, medication: MedicationView): PlanFormInput {
    val timed = plan.dosageByTime
    val amounts = if (timed == null) listOf(medication.dosageText) else plan.localTimes.map { timed[it].orEmpty() }
    val doseText = PlanDoseText(context)
    val structured = PlanDoseUnit.entries.firstNotNullOfOrNull { unit ->
        val values = amounts.mapNotNull { text -> doseText.amount(text, unit) }
        if (values.size != amounts.size || values.isEmpty()) null else PlanDoseInput(
            days = courseDays(parsePlanDate(plan.startDate), plan.endDate?.let(::parsePlanDate)),
            dailyDoses = plan.localTimes.size.toString(),
            pillsPerDose = if (timed == null) values.single() else "",
            unit = unit,
            perTimeAmounts = values.takeIf { timed != null },
        )
    }
    val recurrence = plan.recurrence
    val cycle = recurrence?.onDays?.let { on -> recurrence.offDays?.let { off -> PlanCycle(on, off) } }
    return PlanFormInput(
        displayName = medication.displayName,
        dosageText = medication.dosageText,
        instructions = medication.instructions.orEmpty(),
        localTimes = plan.localTimes,
        startDate = plan.startDate,
        endDate = plan.endDate.orEmpty(),
        executionTimeZoneId = plan.executionTimeZoneId,
        dose = structured,
        cycle = cycle,
        selectedWeekdays = recurrence?.weekdays?.map(DayOfWeek::of)?.toSet() ?: ALL_PLAN_WEEKDAYS,
        dosageByTime = timed,
    )
}
