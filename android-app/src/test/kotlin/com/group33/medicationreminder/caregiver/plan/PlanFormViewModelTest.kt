package com.group33.medicationreminder.caregiver.plan

import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import com.group33.shared.contract.PlanRecurrence

class PlanFormViewModelTest {
    private val valid = PlanFormInput("Demo medication", "Demo dose", "With fictional meal",
        listOf("08:00", "20:00"), "2024-02-29", "", "Asia/Shanghai")

    private fun check(input: PlanFormInput) = PlanFormViewModel().apply {
        updateInput(input)
        validate()
    }

    @Test fun `a repeating cycle is carried by the save draft`() {
        val input = valid.copy(cycle = PlanCycle(onDays = 2, offDays = 1))
        val form = check(input)
        assertTrue(form.state.value.errors.isEmpty())
        assertEquals(input.cycle, form.state.value.input.cycle)
        assertEquals(PlanRecurrence(onDays = 2, offDays = 1), form.state.value.validatedFields?.plan?.recurrence)
        assertNull(check(input.copy(cycle = null)).state.value.validatedFields!!.plan.recurrence)
    }

    @Test fun `daily counts one through three have fixed reminder presets`() {
        assertEquals(listOf("08:00"), defaultReminderTimes(1))
        assertEquals(listOf("08:00", "19:00"), defaultReminderTimes(2))
        assertEquals(listOf("08:00", "12:00", "19:00"), defaultReminderTimes(3))
        assertNull(defaultReminderTimes(4))
    }

    @Test fun `weekday selections are copied and saved in ISO order`() {
        val weekdays = linkedSetOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY)
        val form = PlanFormViewModel()
        form.updateInput(valid.copy(selectedWeekdays = weekdays))
        weekdays.clear()

        assertTrue(form.validate())
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), form.state.value.input.selectedWeekdays)
        assertEquals(PlanRecurrence(weekdays = listOf(1, 7)), form.state.value.validatedFields?.plan?.recurrence)
        assertEquals(PlanFormError.WEEKDAYS_REQUIRED,
            check(valid.copy(selectedWeekdays = emptySet())).state.value.errors[PlanFormField.FREQUENCY])
        val thursday = "2024-02-29"
        assertEquals(PlanFormError.NO_SCHEDULED_DATES,
            check(valid.copy(endDate = thursday, selectedWeekdays = setOf(DayOfWeek.MONDAY)))
                .state.value.errors[PlanFormField.FREQUENCY])
        assertNull(check(valid).state.value.validatedFields!!.plan.recurrence)
    }

    @Test fun `separate amounts save by time and missing or zero amounts are rejected`() {
        val amounts = mutableListOf("1", "0.5")
        val doses = linkedMapOf("20:00" to "0.5 mL", "08:00" to "1 mL")
        val input = valid.copy(dose = PlanDoseInput(dailyDoses = "2", perTimeAmounts = amounts), dosageByTime = doses)
        val form = PlanFormViewModel()
        form.updateInput(input)
        amounts[1] = "0"
        doses.remove("20:00")

        assertTrue(form.validate())
        val saved = checkNotNull(form.state.value.validatedFields).plan.dosageByTime
        assertEquals(mapOf("08:00" to "1 mL", "20:00" to "0.5 mL"), saved)
        assertEquals(listOf("08:00", "20:00"), saved?.keys?.toList())
        assertEquals(PlanFormError.INVALID_TIMED_DOSES, check(input).state.value.errors[PlanFormField.DOSAGE])
        assertEquals(PlanFormError.INVALID_TIMED_DOSES,
            check(input.copy(dosageByTime = saved)).state.value.errors[PlanFormField.DOSAGE])
    }

    @Test fun `valid fields map to existing draft without changing entered text`() {
        val result = check(valid).state.value.validatedFields!!
        assertEquals(valid.displayName, result.medication.displayName)
        assertEquals(valid.dosageText, result.medication.dosageText)
        assertEquals(valid.instructions, result.medication.instructions)
        assertEquals(valid.localTimes, result.plan.localTimes)
        assertEquals(valid.startDate, result.plan.startDate)
        assertEquals(valid.executionTimeZoneId, result.plan.executionTimeZoneId)
        assertNull(result.plan.endDate)
    }

    @Test fun `whitespace instructions remain exact user text`() {
        for (instructions in listOf(" ", "\t", " \t ", "  With meal\t")) {
            val result = check(valid.copy(instructions = instructions)).state.value
            assertTrue(result.errors.isEmpty())
            assertEquals(instructions, result.validatedFields!!.medication.instructions)
            assertEquals(instructions, result.input.instructions)
        }
    }

    @Test fun `required fields produce errors and preserve input`() {
        val input = PlanFormInput(displayName = " ", dosageText = "\t")
        val state = check(input).state.value
        assertEquals(input, state.input)
        assertEquals(setOf(PlanFormField.NAME, PlanFormField.DOSAGE, PlanFormField.TIMES,
            PlanFormField.START_DATE, PlanFormField.TIME_ZONE), state.errors.keys)
        assertTrue(state.errors.values.all { it == PlanFormError.REQUIRED })
        assertNull(state.validatedFields)
    }

    @Test fun `times require exact format and reject duplicates`() {
        for (time in listOf("8:00", "24:00", "12:60", "08:00:00", " 08:00")) {
            assertEquals(time, PlanFormError.INVALID_TIME,
                check(valid.copy(localTimes = listOf(time))).state.value.errors[PlanFormField.TIMES])
        }
        assertEquals(PlanFormError.DUPLICATE_TIME,
            check(valid.copy(localTimes = listOf("08:00", "08:00"))).state.value.errors[PlanFormField.TIMES])
        assertNotNull(check(valid.copy(localTimes = listOf("00:00", "23:59"))).state.value.validatedFields)
    }

    @Test fun `invalid calendar dates in either endpoint are rejected`() {
        for (date in listOf("2026-02-29", "2024-04-31", "2024-2-29", "not-date")) {
            assertEquals(date, PlanFormError.INVALID_DATE,
                check(valid.copy(startDate = date)).state.value.errors[PlanFormField.START_DATE])
            assertEquals(date, PlanFormError.INVALID_DATE,
                check(valid.copy(endDate = date)).state.value.errors[PlanFormField.END_DATE])
        }
    }

    @Test fun `inclusive same day is allowed but reversed dates are rejected`() {
        assertNotNull(check(valid.copy(endDate = valid.startDate)).state.value.validatedFields)
        val state = check(valid.copy(endDate = "2024-02-28")).state.value
        assertEquals(PlanFormError.END_BEFORE_START, state.errors[PlanFormField.END_DATE])
        assertEquals("2024-02-28", state.input.endDate)
        assertNull(state.validatedFields)
    }

    @Test fun `zone must be a known region rather than a raw offset`() {
        for (zone in listOf("Unknown/City", "+08:00")) {
            assertEquals(PlanFormError.INVALID_ZONE,
                check(valid.copy(executionTimeZoneId = zone)).state.value.errors[PlanFormField.TIME_ZONE])
        }
    }

    @Test fun `editing clears previously validated fields and errors`() {
        val model = check(valid)
        model.updateInput(valid.copy(displayName = ""))
        assertNull(model.state.value.validatedFields)
        assertFalse(model.validate())
        model.updateInput(valid)
        assertTrue(model.state.value.errors.isEmpty())
        assertTrue(model.validate())
    }

    @Test fun `structured dose uses inclusive course dates and the requested number of times`() {
        val dose = PlanDoseInput("2", "2", "0,50")
        val input = valid.copy(dose = dose, endDate = "2024-03-01")
        assertEquals("0.5", dose.pillAmount())
        assertEquals("2024-03-01", courseEndDate(parsePlanDate(input.startDate), dose.days).toString())
        assertEquals("2", courseDays(parsePlanDate(input.startDate), parsePlanDate(input.endDate)))
        assertNotNull(check(input).state.value.validatedFields)
        assertNull(check(input.copy(dose = dose.copy(days = ""), endDate = ""))
            .state.value.validatedFields!!.plan.endDate)
        val mismatch = check(input.copy(dose = dose.copy(dailyDoses = "1"))).state.value
        assertEquals(PlanFormError.DOSE_COUNT_MISMATCH, mismatch.errors[PlanFormField.DAILY_DOSES])
        assertNull(mismatch.validatedFields)
    }

    @Test fun `structured dose rejects invalid days pills or a course beyond supported dates`() {
        val errors = check(valid.copy(dose = PlanDoseInput("0", "0", "0"))).state.value.errors
        assertEquals(PlanFormError.INVALID_COURSE_DAYS, errors[PlanFormField.COURSE_DAYS])
        assertEquals(PlanFormError.INVALID_DAILY_DOSES, errors[PlanFormField.DAILY_DOSES])
        assertEquals(PlanFormError.INVALID_PILL_AMOUNT, errors[PlanFormField.DOSAGE])
        assertNull(courseEndDate(parsePlanDate("9999-12-31"), "2"))
    }

    @Test fun `caller list changes cannot silently change the form`() {
        val times = mutableListOf("08:00")
        val model = check(valid.copy(localTimes = times, instructions = ""))
        times.add("24:00")
        assertEquals(listOf("08:00"), model.state.value.input.localTimes)
        assertEquals(listOf("08:00"), model.state.value.validatedFields!!.plan.localTimes)
        assertNull(model.state.value.validatedFields!!.medication.instructions)
    }
}
