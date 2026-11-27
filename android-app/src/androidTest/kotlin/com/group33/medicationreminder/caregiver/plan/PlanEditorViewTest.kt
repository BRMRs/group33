package com.group33.medicationreminder.caregiver.plan

import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class PlanEditorViewTest {
    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun timePickerAddsEditsRemovesAndRejectsDuplicates() = withBoundEditor { host, editor, fixture ->
        fun controls() = android.view.inspector.WindowInspector.getGlobalWindowViews().flatMap { descendants(it) }
        fun add() = descendants(editor).filterIsInstance<Button>().single { it.text == host.getString(R.string.c2_editor_add_time) }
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
            descendants(editor).filterIsInstance<Button>().last { it.text == host.getString(R.string.c2_editor_remove_time) }.performClick()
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
                    assertEquals(9, controls.filterIsInstance<EditText>().size)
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
            assertEquals(9, controls.filterIsInstance<EditText>().size)
            assertFalse(controls.filterIsInstance<Button>().filterNot { it is CheckBox }.last().isEnabled)
            controls.filterIsInstance<EditText>().forEach { it.setText("private draft"); it.error = "error" }
            controls.filterIsInstance<ImageView>().single().setImageResource(android.R.drawable.ic_menu_camera)
            view.clear()
            controls.filterIsInstance<EditText>().forEach {
                assertEquals("", it.text.toString()); assertNull(it.error); assertFalse(it.isEnabled)
            }
            assertNull(controls.filterIsInstance<ImageView>().single().drawable)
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

    @Test fun invalidFieldsAndUnacknowledgedZoneDoNotSubmit() = withBoundEditor { _, editor, fixture ->
        onUi {
            checks(editor).first().isChecked = true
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
            field(editor, R.id.c2_editor_zone).setText("Europe/London")
            action(editor).performClick()
        }
        onUi {
            assertEquals(0, fixture.begins)
            assertEquals(View.VISIBLE, checks(editor).last().visibility)
            checks(editor).last().isChecked = true
            action(editor).performClick()
        }
        onUi { assertEquals(1, fixture.begins) }
    }

    @Test fun structuredDoseSavesOnlyWithMatchingReminderCount() = withBoundEditor { host, editor, fixture ->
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
            assertEquals(host.getString(R.string.c2_editor_dosage_per_dose, "0.5"), request.medication.dosageText)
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
            assertNull(descendants(editor).filterIsInstance<ImageView>().single().drawable)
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
            assertNull(descendants(editor).filterIsInstance<ImageView>().single().drawable)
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

    private fun withBoundEditor(test: (PlanEditorDebugActivity, PlanEditorView, PlanEditorFixture) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val host = instrumentation.startActivitySync(android.content.Intent(instrumentation.targetContext,
            PlanEditorDebugActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as PlanEditorDebugActivity
        val fixture = PlanEditorFixture()
        val bitmap = android.graphics.Bitmap.createBitmap(20, 20, android.graphics.Bitmap.Config.ARGB_8888)
        lateinit var editor: PlanEditorView
        try {
            onUi {
                editor = descendants(host.window.decorView).filterIsInstance<PlanEditorView>().single()
                val form = PlanFormViewModel().apply { updateInput(PlanFormInput("Test name", dose = PlanDoseInput(pillsPerDose = "1", dailyDoses = "1"),
                    localTimes = listOf("08:00"), startDate = "2026-10-29", executionTimeZoneId = "Asia/Shanghai")) }
                editor.bind(host, "Test Elder", com.group33.shared.contract.MedicationPhotoView("test-photo", "elder", "image/png", 1),
                    bitmap, "Asia/Shanghai", "Asia/Shanghai", form, fixture.model)
            }
            test(host, editor, fixture)
        } finally { onUi { editor.clear(); host.finish() }; bitmap.recycle() }
    }

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
}
