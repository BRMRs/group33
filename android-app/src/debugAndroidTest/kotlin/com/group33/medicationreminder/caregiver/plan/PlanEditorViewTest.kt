package com.group33.medicationreminder.caregiver.plan

import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class PlanEditorViewTest {
    @Test fun weekdayTilesToggleAndSaveSelectedDays() = withBoundEditor { host, editor, fixture ->
        val dayLabels = host.resources.getStringArray(R.array.c2_period_weekdays).toList()
        fun summary(value: String) = host.getString(R.string.c2_period_frequency_summary, value)
        fun shows(expected: String) = descendants(editor).filterIsInstance<TextView>().any { it.text.toString() == expected }
        onUi {
            val tiles = checks(editor).filter { it.text.toString() in dayLabels }
            assertEquals(dayLabels, tiles.map { it.text.toString() })
            assertTrue(tiles.all { it.isChecked })
            tiles.subList(2, 5).forEach { it.performClick() }
            assertEquals(listOf(0, 1, 5, 6), tiles.indices.filter { tiles[it].isChecked })
            assertTrue(shows(summary(host.resources.getQuantityString(R.plurals.c2_period_weekly_count, 4, 4))))
            tiles.filter { it.isChecked }.forEach { it.performClick() }
            assertTrue(shows(summary(host.getString(R.string.c2_period_select_weekdays))))
            tiles.forEach { it.performClick() }
            assertTrue(shows(summary(host.getString(R.string.c2_period_every_day))))
            tiles.subList(2, 5).forEach { it.performClick() }
            checks(editor).first().isChecked = true
            action(editor).performClick()
        }
        onUi {
            assertEquals(1, fixture.calls.size)
            assertEquals(listOf(1, 2, 6, 7), fixture.captured?.plan?.recurrence?.weekdays)
        }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun frequencySheetPreviewsCyclesAndRestoresDailySchedule() = withBoundEditor { host, editor, _ ->
        fun sheetControls() = android.view.inspector.WindowInspector.getGlobalWindowViews()
            .filter { it !== host.window.decorView }.flatMap { descendants(it) }
        fun text(value: String) = descendants(editor).filterIsInstance<TextView>().single { it.text.toString() == value }
        val daily = host.getString(R.string.c2_period_frequency_summary, host.getString(R.string.c2_period_every_day))
        val preview = host.getString(R.string.c2_period_cycle_summary, 2, 1)
        val frequency = editor.findViewById<View>(R.id.c2_editor_frequency)
        onUi {
            val headings = descendants(editor).filterIsInstance<TextView>().map { it.text.toString() }
            val period = headings.indexOf(host.getString(R.string.c2_ui_period))
            assertTrue(period >= 0 && period < headings.indexOf(host.getString(R.string.c2_editor_section_feedback)))
            assertTrue(text(daily).isShown)
            frequency.performClick()
        }
        onUi {
            sheetControls().single { it.id == R.id.c2_frequency_cycle }.performClick()
            val increase = host.getString(R.string.c2_period_increase_days, host.getString(R.string.c2_period_on_days))
            sheetControls().single { it.contentDescription == increase }.performClick()
            assertTrue(sheetControls().filterIsInstance<TextView>().any { it.isShown && it.text.toString() == preview })
            sheetControls().single { it.id == R.id.c2_frequency_confirm }.performClick()
        }
        onUi {
            assertTrue(text(host.getString(R.string.c2_period_frequency_summary, preview)).isShown)
            frequency.performClick()
        }
        onUi {
            sheetControls().single { it.id == R.id.c2_frequency_daily }.performClick()
            sheetControls().single { it.id == R.id.c2_frequency_confirm }.performClick()
        }
        onUi { assertTrue(text(daily).isShown) }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun dailyDoseDialogAppliesPresetsOnlyAfterConfirmation() = withBoundEditor { host, editor, _ ->
        fun controls() = android.view.inspector.WindowInspector.getGlobalWindowViews().flatMap { descendants(it) }
        fun setting() = descendants(editor).filterIsInstance<Button>().single {
            it.text == host.getString(R.string.c2_ui_daily_value, "1")
        }
        fun input() = controls().filterIsInstance<EditText>().single { it.isShown &&
            it.hint == host.getString(R.string.c2_editor_daily_doses) }
        onUi { assertTrue(setting().performClick()) }
        onUi {
            assertNull(input().background)
            assertFalse(controls().filterIsInstance<Button>().single {
                it.isShown && it.contentDescription == host.getString(R.string.c2_editor_reduce_count)
            }.isEnabled)
            input().setText("3")
            controls().filterIsInstance<Button>().single {
                it.isShown && it.id == R.id.c2_dose_count_cancel
            }.performClick()
        }
        onUi {
            assertEquals("1", field(editor, R.id.c2_editor_daily_doses).text.toString())
            assertTrue(setting().performClick())
        }
        onUi {
            input().setText("3")
            controls().filterIsInstance<Button>().single {
                it.isShown && it.id == R.id.c2_dose_count_confirm
            }.performClick()
        }
        onUi {
            assertEquals("3", field(editor, R.id.c2_editor_daily_doses).text.toString())
            assertEquals("08:00\n12:00\n19:00", field(editor, R.id.c2_editor_times).text.toString())
        }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun differentDoseRowsKeepTheirAmountsWhenEditedOrRemovedAndSaveByTime() = withBoundEditor { host, editor, fixture ->
        fun controls() = android.view.inspector.WindowInspector.getGlobalWindowViews().flatMap { descendants(it) }
        fun dose(time: String) = descendants(editor).filterIsInstance<EditText>().single {
            it.contentDescription == host.getString(R.string.c2_editor_slot_amount, time)
        }
        onUi {
            descendants(editor).filterIsInstance<Button>().single {
                it.text == host.getString(R.string.c2_ui_daily_value, "1")
            }.performClick()
        }
        onUi {
            controls().filterIsInstance<EditText>().single {
                it.isShown && it.hint == host.getString(R.string.c2_editor_daily_doses)
            }.setText("3")
            controls().filterIsInstance<Button>().single {
                it.isShown && it.text == host.getString(R.string.c2_editor_dose_different)
            }.performClick()
            controls().single { it.id == R.id.c2_dose_count_confirm }.performClick()
        }
        onUi {
            assertEquals("08:00\n12:00\n19:00", field(editor, R.id.c2_editor_times).text.toString())
            assertFalse(field(editor, R.id.c2_editor_pills).isShown)
            dose("08:00").setText("0.5")
            dose("12:00").setText("1.5")
            descendants(editor).filterIsInstance<Button>().single {
                it.contentDescription == host.getString(R.string.c2_editor_slot_increase, "19:00")
            }.performClick()
            assertEquals("1", dose("19:00").text.toString())
            descendants(editor).filterIsInstance<Button>().single { it.text == "19:00" }.performClick()
        }
        onUi {
            controls().filterIsInstance<android.widget.TimePicker>().single().apply { hour = 18; minute = 30 }
            controls().single { it.id == android.R.id.button1 }.performClick()
        }
        onUi {
            assertEquals("1", dose("18:30").text.toString())
            descendants(editor).filterIsInstance<Button>().single {
                it.contentDescription == host.getString(R.string.c2_editor_remove_named_time, "08:00")
            }.performClick()
            assertEquals("12:00\n18:30", field(editor, R.id.c2_editor_times).text.toString())
            assertEquals("1", dose("18:30").text.toString())
            checks(editor).first().isChecked = true
            action(editor).performClick()
        }
        onUi {
            assertEquals(1, fixture.calls.size)
            assertEquals(mapOf(
                "12:00" to host.getString(R.string.c2_editor_dosage_per_dose, "1.5"),
                "18:30" to host.getString(R.string.c2_editor_dosage_per_dose, "1"),
            ), fixture.captured?.plan?.dosageByTime)
        }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun timePickerAddsEditsRemovesAndRejectsDuplicates() = withBoundEditor { host, editor, fixture ->
        fun controls() = android.view.inspector.WindowInspector.getGlobalWindowViews().flatMap { descendants(it) }
        fun add() = descendants(editor).filterIsInstance<Button>().single {
            it.contentDescription == host.getString(R.string.c2_editor_add_time)
        }
        onUi { add().performClick() }
        onUi {
            controls().filterIsInstance<android.widget.TimePicker>().single().apply {
                assertTrue(is24HourView)
                assertEquals(2, descendants(this).filterIsInstance<android.widget.NumberPicker>().count { it.isShown })
                hour = 18; minute = 5
            }
        }
        onUi { controls().single { it.id == android.R.id.button1 }.performClick() }
        onUi {
            assertEquals("08:00\n18:05", field(editor, R.id.c2_editor_times).text.toString())
            descendants(editor).filterIsInstance<Button>().single { it.text == "18:05" }.performClick()
        }
        onUi { controls().filterIsInstance<android.widget.TimePicker>().single().apply { hour = 8; minute = 0 } }
        onUi { controls().single { it.id == android.R.id.button1 }.performClick() }
        onUi { checks(editor).first().isChecked = true; action(editor).performClick() }
        onUi {
            assertEquals(0, fixture.begins)
            assertNotNull(field(editor, R.id.c2_editor_times).error)
            descendants(editor).filterIsInstance<Button>().last {
                it.contentDescription == host.getString(R.string.c2_editor_remove_named_time, "08:00")
            }.performClick()
            assertEquals("08:00", field(editor, R.id.c2_editor_times).text.toString())
            add().performClick()
        }
        onUi { controls().single { it.id == android.R.id.button2 }.performClick() }
        onUi {
            assertEquals("08:00", field(editor, R.id.c2_editor_times).text.toString())
            val parent = action(editor).parent as ViewGroup
            assertSame(checks(editor).first(), parent.getChildAt(parent.indexOfChild(action(editor)) - 1))
            add().performClick()
            editor.clear()
        }
        onUi { assertTrue(controls().filterIsInstance<android.widget.TimePicker>().isEmpty()); assertEquals("", field(editor, R.id.c2_editor_times).text.toString()) }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun calendarSelectionUsesIsoFormatAndOptionalEndCanBeCleared() = withBoundEditor { _, editor, _ ->
        fun dialogControls() = android.view.inspector.WindowInspector.getGlobalWindowViews().flatMap { descendants(it) }
        onUi {
            assertNull(field(editor, R.id.c2_editor_start_date).keyListener)
            assertFalse(field(editor, R.id.c2_editor_start_date).showSoftInputOnFocus)
            field(editor, R.id.c2_editor_start_date).performClick()
        }
        onUi {
            dialogControls().filterIsInstance<android.widget.DatePicker>().single().apply {
                clearFocus()
                updateDate(2028, 1, 29)
            }
        }
        onUi {
            dialogControls().single { it.id == android.R.id.button1 }.performClick()
        }
        onUi {
            assertEquals("2028-02-29", field(editor, R.id.c2_editor_start_date).text.toString())
            field(editor, R.id.c2_editor_end_date).setText("2028-03-01")
            field(editor, R.id.c2_editor_end_date).performClick()
        }
        onUi { dialogControls().single { it.id == android.R.id.button2 }.performClick() }
        onUi {
            assertEquals("2028-03-01", field(editor, R.id.c2_editor_end_date).text.toString())
            field(editor, R.id.c2_editor_end_date).performClick()
        }
        onUi { dialogControls().single { it.id == android.R.id.button3 }.performClick() }
        onUi { assertEquals("", field(editor, R.id.c2_editor_end_date).text.toString()) }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun calendarFallbackUsesInjectedClock() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val host = instrumentation.startActivitySync(android.content.Intent(instrumentation.targetContext,
            PlanEditorDebugActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as PlanEditorDebugActivity
        val bitmap = android.graphics.Bitmap.createBitmap(20, 20, android.graphics.Bitmap.Config.ARGB_8888)
        lateinit var editor: PlanEditorView
        try {
            onUi {
                editor = PlanEditorView(host, null,
                    Clock.fixed(Instant.parse("2030-05-06T00:00:00Z"), ZoneOffset.UTC))
                host.setContentView(editor)
                val form = PlanFormViewModel().apply { updateInput(PlanFormInput("Test name", dose = PlanDoseInput(pillsPerDose = "1", dailyDoses = "1"),
                    localTimes = listOf("08:00"), startDate = "", executionTimeZoneId = "Asia/Shanghai")) }
                editor.bind(host, "Test Elder",
                    com.group33.shared.contract.MedicationPhotoView("test-photo", "elder", "image/png", 1),
                    bitmap, "Asia/Shanghai", "Asia/Shanghai", form, PlanEditorFixture().model)
                field(editor, R.id.c2_editor_start_date).performClick()
            }
            onUi {
                val picker = android.view.inspector.WindowInspector.getGlobalWindowViews()
                    .flatMap { descendants(it) }.filterIsInstance<android.widget.DatePicker>().single()
                assertEquals(2030, picker.year)
                assertEquals(4, picker.month)
                assertEquals(6, picker.dayOfMonth)
            }
        } finally {
            onUi {
                android.view.inspector.WindowInspector.getGlobalWindowViews().flatMap { descendants(it) }
                    .firstOrNull { it.id == android.R.id.button2 }?.performClick()
                editor.clear()
                host.finish()
            }
            bitmap.recycle()
        }
    }
    @Test fun explicitDebugFixtureCanBindAndSave() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val host = instrumentation.startActivitySync(android.content.Intent(instrumentation.targetContext,
            PlanEditorDebugActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    val editor = descendants(host.window.decorView).filterIsInstance<PlanEditorView>().single()
                    val controls = descendants(editor)
                    assertEquals(8, controls.filterIsInstance<EditText>().size)
                    assertTrue(controls.filterIsInstance<EditText>().all { it.isEnabled })
                    controls.filterIsInstance<CheckBox>().single { it.visibility == View.VISIBLE }.isChecked = true
                    controls.filterIsInstance<Button>().filterNot { it is CheckBox }.last().performClick()
                }
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    val editor = descendants(host.window.decorView).filterIsInstance<PlanEditorView>().single()
                    assertTrue(descendants(editor).filterIsInstance<EditText>().none { it.isEnabled })
                    assertFalse(descendants(editor).filterIsInstance<Button>().filterNot { it is CheckBox }.last().isEnabled)
                }
        } finally { host.finish() }
    }

    @Test fun unboundEditorCannotSubmitAndClearRemovesSensitiveInputAndImage() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = PlanEditorView(ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Group33))
            val controls = descendants(view)
            assertEquals(8, controls.filterIsInstance<EditText>().size)
            assertFalse(controls.filterIsInstance<Button>().filterNot { it is CheckBox }.last().isEnabled)
            controls.filterIsInstance<EditText>().forEach { it.setText("private draft"); it.error = "error" }
            view.findViewById<ImageView>(R.id.c2_editor_photo).setImageResource(android.R.drawable.ic_menu_camera)
            view.clear()
            controls.filterIsInstance<EditText>().forEach {
                assertEquals("", it.text.toString()); assertNull(it.error); assertFalse(it.isEnabled)
            }
            assertNull(view.findViewById<ImageView>(R.id.c2_editor_photo).drawable)
            assertTrue(controls.filterIsInstance<CheckBox>().none { it.isChecked })
        }
    }

    @Test fun eachEditorHasAPersistentAssociatedLabel() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = PlanEditorView(ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Group33))
            val controls = descendants(view)
            controls.filterIsInstance<EditText>().forEach { edit ->
                assertTrue(controls.any { it !== edit && it.labelFor == edit.id })
                assertTrue(edit.minimumHeight >= (48 * view.resources.displayMetrics.density).toInt())
            }
            val name = field(view, R.id.c2_editor_name)
            val associated = controls.filterIsInstance<TextView>().single { it.labelFor == name.id }
            assertEquals(view.context.getString(R.string.c2_editor_section_medication), associated.text.toString())
            assertEquals(view.context.getString(R.string.c2_editor_name_hint), name.hint.toString())
            assertEquals(view.context.getColor(R.color.group33_required_field_background),
                (name.background as GradientDrawable).color?.defaultColor)
        }
    }

    @Test fun unknownAndCachePendingOnlyReconcileOriginalOperation() {
        for (pendingCache in listOf(false, true)) withBoundEditor { host, editor, fixture ->
            fixture.resultState = if (pendingCache) com.group33.medicationreminder.core.data.contract.OnlineCommandState.CONFIRMED
                else com.group33.medicationreminder.core.data.contract.OnlineCommandState.AWAITING_CONFIRMATION
            fixture.cache = com.group33.medicationreminder.core.data.contract.CacheState.REFRESH_REQUIRED
            onUi { checks(editor).first().isChecked = true; action(editor).performClick() }
            onUi {
                assertEquals(host.getString(if (pendingCache) R.string.c2_plan_refresh_cache else R.string.c2_plan_check_result), action(editor).text.toString())
                assertTrue(edits(editor).none { it.isEnabled })
                action(editor).performClick()
            }
            onUi {
                assertEquals(1, fixture.begins)
                assertEquals(1, fixture.calls.size)
                assertEquals(listOf(fixture.calls.single().operationId), fixture.resumes)
                assertFalse(action(editor).isEnabled)
            }
        }
    }

    @Test fun unsentRetryRetainsIntentAndRejectedRequiresChangedInput() {
        for (rejected in listOf(false, true)) withBoundEditor { _, editor, fixture ->
            fixture.resultState = if (rejected) com.group33.medicationreminder.core.data.contract.OnlineCommandState.REJECTED
                else com.group33.medicationreminder.core.data.contract.OnlineCommandState.NOT_SUBMITTED
            onUi { checks(editor).first().isChecked = true; action(editor).performClick() }
            onUi {
                assertTrue(edits(editor).all { it.isEnabled })
                assertEquals("Test name", edits(editor).first().text.toString())
                action(editor).performClick()
            }
            if (rejected) {
                onUi { action(editor).performClick() }
                onUi {
                    assertEquals(1, fixture.calls.size)
                    edits(editor).first().setText("Corrected name")
                    action(editor).performClick()
                }
                onUi { assertEquals(2, fixture.begins); assertEquals(2, fixture.calls.size) }
            } else onUi {
                assertEquals(1, fixture.begins)
                assertEquals(2, fixture.calls.size)
                assertEquals(fixture.calls[0].operationId, fixture.calls[1].operationId)
            }
        }
    }

    @Test fun invalidFieldsDoNotSubmitAndValidPlanUsesShanghaiWhenElderZoneIsUnknown() =
        withBoundEditor(elderZone = null, draftZone = "") { host, editor, fixture ->
        onUi {
            checks(editor).first().isChecked = true
            field(editor, R.id.c2_editor_name).setText("   ")
            action(editor).performClick()
        }
        onUi {
            assertEquals(0, fixture.begins)
            assertEquals(host.getString(R.string.c2_editor_name_required),
                field(editor, R.id.c2_editor_name).error?.toString())
            field(editor, R.id.c2_editor_name).setText("")
            field(editor, R.id.c2_editor_times).setText("25:00")
            field(editor, R.id.c2_editor_end_date).setText("2026-01-01")
            action(editor).performClick()
        }
        onUi {
            assertEquals(0, fixture.begins)
            for (id in listOf(R.id.c2_editor_name, R.id.c2_editor_times, R.id.c2_editor_end_date)) assertNotNull(field(editor, id).error)
            assertEquals("25:00", field(editor, R.id.c2_editor_times).text.toString())
            field(editor, R.id.c2_editor_name).setText("Test name")
            field(editor, R.id.c2_editor_times).setText("08:00")
            field(editor, R.id.c2_editor_end_date).setText("")
            assertNull(editor.findViewById<View>(R.id.c2_editor_zone))
            action(editor).performClick()
        }
        onUi {
            assertEquals(1, fixture.begins)
            val request = checkNotNull(fixture.model.state.value.request)
            assertEquals("Asia/Shanghai", request.plan.executionTimeZoneId)
            assertNull(request.timeZoneAcknowledgement.observedElderTimeZoneId)
            assertTrue(request.timeZoneAcknowledgement.mismatchAcknowledged)
        }
    }

    @Test fun configuredReminderZoneAppliesToAnExistingDraftOnSave() =
        withBoundEditor(planTimeZone = "Europe/London") { _, editor, fixture ->
            onUi {
                checks(editor).first().isChecked = true
                assertTrue(action(editor).performClick())
            }
            onUi {
                val request = checkNotNull(fixture.model.state.value.request)
                assertEquals("Europe/London", request.plan.executionTimeZoneId)
                assertEquals("Asia/Shanghai", request.timeZoneAcknowledgement.caregiverTimeZoneId)
                assertTrue(request.timeZoneAcknowledgement.mismatchAcknowledged)
            }
        }

    @Test fun structuredDoseSavesOnlyWithMatchingReminderCount() = withBoundEditor(unit = PlanDoseUnit.MILLILITER) { host, editor, fixture ->
        onUi {
            checks(editor).first().isChecked = true
            field(editor, R.id.c2_editor_course_days).setText("3")
            field(editor, R.id.c2_editor_daily_doses).setText("2")
            field(editor, R.id.c2_editor_pills).setText("0")
            action(editor).performClick()
        }
        onUi {
            assertEquals(0, fixture.begins)
            assertEquals("2026-10-31", field(editor, R.id.c2_editor_end_date).text.toString())
            assertNotNull(field(editor, R.id.c2_editor_daily_doses).error)
            assertNotNull(field(editor, R.id.c2_editor_pills).error)
            field(editor, R.id.c2_editor_pills).setText("0.5")
            field(editor, R.id.c2_editor_times).setText("08:00\n20:00")
            action(editor).performClick()
        }
        onUi {
            val request = checkNotNull(fixture.model.state.value.request)
            assertEquals(1, fixture.begins)
            assertEquals("2026-10-31", request.plan.endDate)
            assertEquals(listOf("08:00", "20:00"), request.plan.localTimes)
            assertEquals(host.getString(R.string.c2_editor_dose_with_unit, "0.5",
                host.getString(R.string.c2_editor_unit_ml)), request.medication.dosageText)
        }
    }

    @Test fun rebindingCancelsOldSaveAndClearsPhotoConfirmation() = withBoundEditor { host, editor, old ->
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        old.gate = gate
        onUi { checks(editor).first().isChecked = true; action(editor).performClick() }
        onUi { assertEquals(1, old.calls.size) }
        val replacement = PlanEditorFixture()
        onUi {
            val form = PlanFormViewModel().apply { updateInput(PlanFormInput("New context", dose = PlanDoseInput(pillsPerDose = "1", dailyDoses = "1"),
                localTimes = listOf("09:00"), startDate = "2026-10-30", executionTimeZoneId = "Asia/Shanghai")) }
            editor.bind(host, "Another context", null, null, "Asia/Shanghai", "Asia/Shanghai", form, replacement.model)
            gate.complete(Unit)
        }
        onUi {
            assertEquals("New context", edits(editor).first().text.toString())
            assertTrue(edits(editor).all { it.isEnabled })
            assertFalse(checks(editor).first().isChecked)
            assertFalse(checks(editor).first().isEnabled)
            assertNull(editor.findViewById<ImageView>(R.id.c2_editor_photo).drawable)
            action(editor).performClick()
        }
        onUi { assertEquals(0, replacement.begins); assertEquals(1, old.calls.size) }
    }

    @Test fun destroyingHostClearsDraftAndDisablesActions() = withBoundEditor { host, editor, fixture ->
        onUi { edits(editor).first().setText("Private draft"); host.finish() }
        val deadline = android.os.SystemClock.uptimeMillis() + 5000
        var destroyed = false
        while (!destroyed && android.os.SystemClock.uptimeMillis() < deadline) {
            onUi { destroyed = host.isDestroyed }
            if (!destroyed) android.os.SystemClock.sleep(50)
        }
        assertTrue("Host destruction must finish before checking cleanup", destroyed)
        onUi {
            assertTrue(edits(editor).all { it.text.isEmpty() && !it.isEnabled })
            assertNull(editor.findViewById<ImageView>(R.id.c2_editor_photo).drawable)
            assertFalse(action(editor).isEnabled)
            action(editor).performClick()
            assertEquals(0, fixture.begins)
        }
    }

    private fun onUi(block: () -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync(block)
        instrumentation.waitForIdleSync()
    }
    private fun field(editor: PlanEditorView, id: Int): EditText = editor.findViewById(id)
    private fun edits(editor: PlanEditorView) = descendants(editor).filterIsInstance<EditText>()
    private fun checks(editor: PlanEditorView) = descendants(editor).filterIsInstance<CheckBox>().sortedBy { if (it.text == editor.context.getString(R.string.c2_editor_photo_viewed)) 0 else 1 }
    private fun action(editor: PlanEditorView) = descendants(editor).filterIsInstance<Button>().filterNot { it is CheckBox }.last()

    private fun withBoundEditor(
        elderZone: String? = "Asia/Shanghai",
        unit: PlanDoseUnit = PlanDoseUnit.PILL,
        draftZone: String = "Asia/Shanghai",
        planTimeZone: String? = null,
        test: (PlanEditorDebugActivity, PlanEditorView, PlanEditorFixture) -> Unit,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val host = instrumentation.startActivitySync(android.content.Intent(instrumentation.targetContext,
            PlanEditorDebugActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as PlanEditorDebugActivity
        val fixture = PlanEditorFixture()
        val bitmap = android.graphics.Bitmap.createBitmap(20, 20, android.graphics.Bitmap.Config.ARGB_8888)
        lateinit var editor: PlanEditorView
        try {
            onUi {
                editor = descendants(host.window.decorView).filterIsInstance<PlanEditorView>().single()
                val form = PlanFormViewModel().apply { updateInput(PlanFormInput("Test name", dose = PlanDoseInput(pillsPerDose = "1", dailyDoses = "1", unit = unit),
                    localTimes = listOf("08:00"), startDate = "2026-10-29", executionTimeZoneId = draftZone)) }
                editor.bind(host, "Test Elder", com.group33.shared.contract.MedicationPhotoView("test-photo", "elder", "image/png", 1),
                    bitmap, "Asia/Shanghai", elderZone, form, fixture.model, planTimeZone)
            }
            test(host, editor, fixture)
        } finally { onUi { editor.clear(); host.finish() }; bitmap.recycle() }
    }

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
}
