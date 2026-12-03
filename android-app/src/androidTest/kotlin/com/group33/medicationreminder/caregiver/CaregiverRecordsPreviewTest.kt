package com.group33.medicationreminder.caregiver

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import androidx.test.espresso.Espresso.onData
import androidx.test.espresso.action.ViewActions.click
import org.hamcrest.Matchers.hasToString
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
    @Test fun contactPreviewKeepsUnconfirmedAndRemovesOnlyTheSelectedItem() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val output = File(context.getExternalFilesDir(null), "contact-preview").apply { mkdirs() }
        for (language in listOf("zh", "en")) for (scene in listOf(16, 17)) {
            val intent = Intent().setClassName(context.packageName,
                "${context.packageName}.caregiver.CaregiverNavigationPreviewActivity")
                .putExtra("C3_RECORDS_PREVIEW", true).putExtra("C3_RECORDS_SCENARIO", scene)
                .putExtra("C3_PREVIEW_LANGUAGE", language).putExtra("C3_PREVIEW_WIDTH_DP", 320)
                .putExtra("C3_PREVIEW_FONT_SCALE", 2f)
            ActivityScenario.launch<AppCompatActivity>(intent).use { scenario ->
                val count = if (scene == 16) 1 else 3
                fun button(activity: AppCompatActivity) = activity.findViewById<MaterialButton>(
                    activity.resources.getIdentifier("c3_preview_contacts_open", "id", activity.packageName))
                fun remaining(activity: AppCompatActivity): Int =
                    if (button(activity) == null) 0 else button(activity).tag as Int
                awaitUi(scenario) { remaining(it) == count }
                instrumentation.waitForIdleSync()
                val screenshot = instrumentation.uiAutomation.takeScreenshot()
                File(output, "$language-$scene.png").outputStream().use {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                screenshot.recycle()
                scenario.onActivity { activity ->
                    assertTrue(button(activity).height >= 48 * activity.resources.displayMetrics.density)
                    button(activity).performClick()
                }
                instrumentation.waitForIdleSync()
                fun choose(text: String) {
                    var found: android.view.accessibility.AccessibilityNodeInfo? = null
                    val deadline = android.os.SystemClock.uptimeMillis() + 4_000
                    while (found == null && android.os.SystemClock.uptimeMillis() < deadline) {
                        found = instrumentation.uiAutomation.rootInActiveWindow
                            ?.findAccessibilityNodeInfosByText(text)
                            ?.firstOrNull { (it.text?.toString()?.startsWith(text, ignoreCase = true) == true ||
                                it.contentDescription?.toString() == text) && it.isEnabled }
                        if (found == null) Thread.sleep(30)
                    }
                    var option = checkNotNull(found) { "No enabled option: $text" }
                    while (!option.isClickable && option.parent != null) option = option.parent
                    assertTrue(option.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                    instrumentation.waitForIdleSync()
                }
                choose(if (language == "zh") "示例药品 1" else "Sample medication 1")
                val confirm = if (language == "zh") "确认登记" else "Confirm outcome"
                assertFalse(instrumentation.uiAutomation.rootInActiveWindow
                    .findAccessibilityNodeInfosByText(confirm).first().isEnabled)
                choose(if (language == "zh") "无法确认" else "Unable to confirm")
                choose(if (language == "zh") "返回求助事项" else "Back to help requests")
                choose(if (language == "zh") "示例药品 1" else "Sample medication 1")
                assertFalse(instrumentation.uiAutomation.rootInActiveWindow
                    .findAccessibilityNodeInfosByText(confirm).first().isEnabled)
                choose(if (language == "zh") "无法确认" else "Unable to confirm")
                choose(confirm)
                awaitUi(scenario) { remaining(it) == count }
                choose(if (language == "zh") "示例药品 1" else "Sample medication 1")
                choose(if (language == "zh") "已服用" else "Taken")
                choose(confirm)
                awaitUi(scenario) { remaining(it) == count - 1 }
                scenario.onActivity { activity ->
                    assertEquals(3, descendants(activity.window.decorView).count { it.id == R.id.c3_record_row })
                }
            }
        }
    }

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

    @Test fun continuousFlowsKeepLabelsAndIdentityConsistentInNarrowLargeText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val launch = Intent().setClassName(context.packageName,
            "${context.packageName}.caregiver.CaregiverNavigationPreviewActivity")
        assumeTrue(context.packageManager.resolveActivity(launch, 0) != null)
        for (language in listOf("zh", "en")) for (scene in listOf(3, 7, 13)) {
            ActivityScenario.launch<AppCompatActivity>(Intent(launch).putExtra("C3_RECORDS_PREVIEW", true)
                .putExtra("C3_RECORDS_SCENARIO", scene).putExtra("C3_PREVIEW_LANGUAGE", language)
                .putExtra("C3_PREVIEW_WIDTH_DP", 320).putExtra("C3_PREVIEW_FONT_SCALE", 2f)
                .putExtra("C3_PREVIEW_LONG_NAME", true)).use { scenario ->
                awaitUi(scenario) { activity ->
                    if (scene == 3) hasText(activity, R.string.c3_records_loading) && !refreshEnabled(activity)
                    else recordCount(activity) == 3 && (scene != 13 || refreshEnabled(activity))
                }
                var first: View? = null
                var oldName = ""
                var oldStamp = ""
                scenario.onActivity { activity ->
                    first = activity.findViewById(R.id.c3_record_row)
                    oldName = activity.findViewById<TextView>(R.id.c3_records_elder).text.toString()
                    oldStamp = activity.findViewById<TextView>(R.id.c3_records_last_sync).text.toString()
                    if (scene == 3) assertLoadingIsSingle(activity)
                }
                captureFlow("$language-$scene-start")
                if (scene == 13) {
                    awaitUi(scenario) { activity -> activity.findViewById<TextView>(R.id.c3_records_elder).text.toString() != oldName &&
                        recordCount(activity) == 0 && !refreshEnabled(activity) }
                    scenario.onActivity { activity ->
                        assertLoadingIsSingle(activity)
                        assertEquals("", activity.findViewById<TextView>(R.id.c3_records_last_sync).text.toString())
                        assertFalse(activity.findViewById<View>(R.id.c3_records_last_sync).isShown)
                    }
                    captureFlow("$language-$scene-wait")
                    awaitUi(scenario) { recordCount(it) == 1 && refreshEnabled(it) }
                    scenario.onActivity { activity ->
                        assertNotEquals(oldName, activity.findViewById<TextView>(R.id.c3_records_elder).text.toString())
                        assertNotEquals(oldStamp, activity.findViewById<TextView>(R.id.c3_records_last_sync).text.toString())
                        assertTrue(activity.findViewById<TextView>(R.id.c3_record_medication).text.endsWith("21"))
                    }
                } else {
                    awaitUi(scenario) { refreshEnabled(it) && if (scene == 3) hasText(it, R.string.dose_records_unavailable)
                        else hasText(it, R.string.c3_records_contact) && hasText(it, R.string.c3_records_stale) }
                    scenario.onActivity { activity ->
                        assertFalse(hasText(activity, R.string.c3_records_loading))
                        assertFalse(hasText(activity, R.string.c3_refreshing))
                        assertEquals(oldStamp, activity.findViewById<TextView>(R.id.c3_records_last_sync).text.toString())
                        if (scene == 7) {
                            assertSame(first, activity.findViewById(R.id.c3_record_row))
                            assertTrue(hasText(activity, R.string.c3_records_contact))
                        } else assertEquals(0, recordCount(activity))
                    }
                    captureFlow("$language-$scene-failure")
                    scenario.onActivity { it.findViewById<View>(R.id.c3_records_refresh).performClick() }
                    awaitUi(scenario) { !refreshEnabled(it) }
                    scenario.onActivity { activity ->
                        if (scene == 3) assertLoadingIsSingle(activity)
                        else {
                            assertTrue(hasText(activity, R.string.c3_refreshing))
                            assertFalse(hasText(activity, R.string.c3_records_loading))
                            assertTrue(hasText(activity, R.string.c3_records_stale))
                            assertSame(first, activity.findViewById(R.id.c3_record_row))
                        }
                    }
                    awaitUi(scenario) { refreshEnabled(it) && recordCount(it) == 3 && !hasText(it, R.string.c3_records_stale) }
                    scenario.onActivity { activity ->
                        if (scene == 7) {
                            assertSame(first, activity.findViewById(R.id.c3_record_row))
                            assertTrue("A refresh does not resolve a contact request", hasText(activity, R.string.c3_records_contact))
                        }
                        assertNotEquals(oldStamp, activity.findViewById<TextView>(R.id.c3_records_last_sync).text.toString())
                    }
                }
                awaitUi(scenario) { it.findViewById<View>(R.id.c3_record_row)?.width?.let { width -> width > 0 } == true }
                scenario.onActivity { activity ->
                    val ids = setOf(R.id.c3_record_medication, R.id.c3_record_time, R.id.c3_record_status,
                        R.id.c3_records_elder, R.id.c3_records_last_sync, R.id.c3_records_refresh)
                    descendants(activity.window.decorView).filterIsInstance<TextView>().filter { it.id in ids && it.visibility == View.VISIBLE }.forEach { text ->
                        val layout = checkNotNull(text.layout)
                        assertEquals("Truncated: ${text.text}", text.text.length, layout.getLineEnd(layout.lineCount - 1))
                        assertTrue("Height clips: ${text.text}", layout.height <= text.height - text.compoundPaddingTop - text.compoundPaddingBottom)
                        assertTrue("Horizontal overflow: ${text.text}", text.left >= 0 && text.right <= (text.parent as View).width)
                        if (text.id == R.id.c3_record_time) assertTrue(text.text.startsWith(text.context.getString(R.string.c3_records_report_time, "").trim()))
                    }
                }
                captureFlow("$language-$scene-recovered")
            }
        }
    }

    @Test fun choosingAnotherSceneCancelsThePendingElderSwitch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val launch = Intent().setClassName(context.packageName,
            "${context.packageName}.caregiver.CaregiverNavigationPreviewActivity")
            .putExtra("C3_RECORDS_PREVIEW", true).putExtra("C3_RECORDS_SCENARIO", 13)
        assumeTrue(context.packageManager.resolveActivity(launch, 0) != null)
        ActivityScenario.launch<AppCompatActivity>(launch).use { scenario ->
            awaitUi(scenario) { recordCount(it) == 3 }
            var menuText = ""
            scenario.onActivity { activity ->
                val uiContext = activity.findViewById<View>(R.id.c3_records_section).context
                val array = uiContext.resources.getIdentifier("c3_records_preview_scenarios", "array", context.packageName)
                menuText = uiContext.resources.getStringArray(array)[5]
                val label = uiContext.resources.getIdentifier("c3_preview_debug", "string", context.packageName)
                descendants(activity.window.decorView).filterIsInstance<MaterialButton>()
                    .single { it.text == uiContext.getString(label) }.performClick()
            }
            onData(hasToString(menuText)).perform(click())
            awaitUi(scenario) { recordCount(it) == 8 && refreshEnabled(it) }
            Thread.sleep(3_000)
            scenario.onActivity { assertEquals(8, recordCount(it)) }
        }
    }

    private fun hasText(activity: AppCompatActivity, id: Int) = descendants(activity.window.decorView)
        .filterIsInstance<TextView>().any { it.isShown && it.text.toString() == it.context.getString(id) }
    private fun recordCount(activity: AppCompatActivity) = descendants(activity.window.decorView).count { it.id == R.id.c3_record_row }
    private fun refreshEnabled(activity: AppCompatActivity) = activity.findViewById<View>(R.id.c3_records_refresh).isEnabled
    private fun assertLoadingIsSingle(activity: AppCompatActivity) {
        assertTrue(hasText(activity, R.string.c3_records_loading))
        assertFalse(hasText(activity, R.string.c3_refreshing))
        assertEquals(0, recordCount(activity))
        assertFalse(activity.findViewById<View>(R.id.c3_records_last_sync).isShown)
    }
    private fun captureFlow(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "records-final-flow-evidence").apply { mkdirs() }
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(directory, "$name.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screenshot.recycle()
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
                            3 -> has(R.string.c3_records_loading) && !refresh.isEnabled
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
