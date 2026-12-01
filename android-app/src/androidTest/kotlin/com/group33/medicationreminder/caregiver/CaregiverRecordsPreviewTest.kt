package com.group33.medicationreminder.caregiver

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Actual Records panel + debug fixtures; screenshots are not Room/HTTP or production evidence. */
class CaregiverRecordsPreviewTest {
    @Test fun normalRefreshEndsAndKeepsRecordViews() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val launch = Intent().setClassName(context.packageName,
            "${context.packageName}.caregiver.CaregiverNavigationPreviewActivity")
            .putExtra("C3_RECORDS_PREVIEW", true)
        assumeTrue(context.packageManager.resolveActivity(launch, 0) != null)
        ActivityScenario.launch<AppCompatActivity>(launch).use { scenario ->
            var first: View? = null
            awaitUi(scenario) { activity -> activity.findViewById<View>(R.id.c3_records_refresh).isEnabled &&
                descendants(activity.window.decorView).count { it.id == R.id.c3_record_row } == 8 }
            scenario.onActivity { activity ->
                first = activity.findViewById(R.id.c3_record_row)
                assertFalse(first!!.isClickable)
                activity.findViewById<View>(R.id.c3_records_refresh).performClick()
                activity.findViewById<View>(R.id.c3_records_refresh).performClick()
            }
            awaitUi(scenario) { activity -> !activity.findViewById<View>(R.id.c3_records_refresh).isEnabled }
            scenario.onActivity { activity -> assertSame(first, activity.findViewById(R.id.c3_record_row)) }
            awaitUi(scenario) { activity -> activity.findViewById<View>(R.id.c3_records_refresh).isEnabled }
            scenario.onActivity { activity -> assertSame(first, activity.findViewById(R.id.c3_record_row)) }
        }
    }

    @Test fun bilingualNarrowViewportsAndLargePreviewFontDoNotTruncateText() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val launch = Intent().setClassName(context.packageName,
            "${context.packageName}.caregiver.CaregiverNavigationPreviewActivity")
        assumeTrue(context.packageManager.resolveActivity(launch, 0) != null)
        val output = File(context.getExternalFilesDir(null), "records-preview-v2").apply { mkdirs() }
        for (language in listOf("zh", "en")) for (width in listOf(320, 360)) for (scale in listOf(1f, 2f)) {
            val intent = Intent(launch).putExtra("C3_RECORDS_PREVIEW", true)
                .putExtra("C3_PREVIEW_LANGUAGE", language).putExtra("C3_PREVIEW_WIDTH_DP", width)
                .putExtra("C3_PREVIEW_FONT_SCALE", scale).putExtra("C3_PREVIEW_LONG_NAME", true)
            ActivityScenario.launch<AppCompatActivity>(intent).use { scenario ->
                awaitUi(scenario) { activity -> descendants(activity.window.decorView).count { it.id == R.id.c3_record_row } == 8 &&
                    activity.findViewById<View>(R.id.c3_records_refresh).isEnabled }
                scenario.onActivity { activity ->
                    assertEquals(scale, activity.findViewById<View>(R.id.c3_records_section).resources.configuration.fontScale, .01f)
                    val navigation = activity.findViewById<View>(R.id.bottom_navigation)
                    assertEquals((width * activity.resources.displayMetrics.density).toInt(), (navigation.parent as View).width)
                    for (view in descendants(activity.window.decorView).filterIsInstance<TextView>().filter {
                        it.id in listOf(R.id.c3_records_title, R.id.c3_records_elder, R.id.c3_record_medication,
                            R.id.c3_record_time, R.id.c3_record_status, R.id.c3_records_refresh, R.id.c3_records_switch)
                    }) {
                        val layout = view.layout
                        assertNotNull("Text has no layout: ${view.text}", layout)
                        assertEquals("Truncated text: ${view.text}", view.text.length, layout.getLineEnd(layout.lineCount - 1))
                        assertTrue("Text height clips: ${view.text}", layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
                        assertTrue("Horizontal overflow: ${view.text}", view.left >= 0 && view.right <= (view.parent as View).width)
                    }
                    for (id in listOf(R.id.c3_records_refresh, R.id.c3_records_switch)) {
                        val action = activity.findViewById<View>(id)
                        assertTrue(action.height >= 48 * activity.resources.displayMetrics.density)
                    }
                }
                instrumentation.waitForIdleSync()
                val screenshot = instrumentation.uiAutomation.takeScreenshot()
                File(output, "$language-$width-${(scale * 100).toInt()}.png").outputStream().use {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                screenshot.recycle()
            }
        }
    }

    private fun awaitUi(scenario: ActivityScenario<AppCompatActivity>, predicate: (AppCompatActivity) -> Boolean) {
        val deadline = android.os.SystemClock.uptimeMillis() + 8_000
        var ready = false
        while (!ready && android.os.SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { ready = predicate(it) }
            if (!ready) Thread.sleep(30)
        }
        assertTrue("UI did not settle", ready)
    }

    @Test fun allFifteenScenesRenderAndCaptureWithoutRealPairing() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val launch = Intent().setClassName(context.packageName,
            "${context.packageName}.caregiver.CaregiverNavigationPreviewActivity")
        assumeTrue("Debug-only preview", context.packageManager.resolveActivity(launch, 0) != null)
        val output = File(context.getExternalFilesDir(null), "records-preview-evidence").apply { mkdirs() }
        for (scene in 0..14) {
            val intent = Intent(launch).putExtra("C3_RECORDS_PREVIEW", true).putExtra("C3_RECORDS_SCENARIO", scene)
            ActivityScenario.launch<AppCompatActivity>(intent).use { scenario ->
                var ready = false
                val deadline = android.os.SystemClock.uptimeMillis() + 8_000
                while (!ready && android.os.SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { activity ->
                        fun has(id: Int) = descendants(activity.window.decorView).filterIsInstance<TextView>()
                            .any { it.isShown && it.text.contains(activity.getString(id)) }
                        val refresh = activity.findViewById<View>(R.id.c3_records_refresh)
                        ready = when (scene) {
                            0 -> has(R.string.c3_records_connect_title)
                            1 -> has(R.string.c3_records_select_title)
                            2 -> has(R.string.c3_records_context_title)
                            3 -> has(R.string.dose_records_loading) && !refresh.isEnabled
                            4 -> has(R.string.dose_records_empty)
                            7 -> has(R.string.c3_records_contact)
                            8, 9 -> has(R.string.c3_records_stale)
                            10 -> has(R.string.dose_records_unavailable) && refresh.isEnabled
                            11 -> has(R.string.dose_records_unavailable)
                            14 -> has(R.string.dose_records_empty) && has(R.string.c3_records_contact)
                            else -> {
                                val nameId = activity.resources.getIdentifier(if (scene == 12)
                                    "c3_preview_long_medication" else "c3_preview_medication", "string", context.packageName)
                                val name = activity.getString(nameId, if (scene == 13) 21 else 1)
                                descendants(activity.window.decorView).filterIsInstance<TextView>()
                                    .any { it.isShown && it.text.contains(name) } && (scene != 6 || !refresh.isEnabled)
                            }
                        }
                    }
                    if (!ready) Thread.sleep(30)
                }
                assertTrue("Scene ${scene + 1} did not reach its expected UI", ready)
                instrumentation.waitForIdleSync()
                val screenshot = instrumentation.uiAutomation.takeScreenshot()
                assertNotNull(screenshot)
                File(output, "scene-${scene + 1}.png").outputStream().use {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                screenshot.recycle()
                println("RECORDS_PREVIEW_SCENE ${scene + 1} PASS")
            }
        }
    }

    private fun descendants(root: View): Sequence<View> = sequence {
        yield(root)
        if (root is ViewGroup) for (index in 0 until root.childCount) yieldAll(descendants(root.getChildAt(index)))
    }
}
