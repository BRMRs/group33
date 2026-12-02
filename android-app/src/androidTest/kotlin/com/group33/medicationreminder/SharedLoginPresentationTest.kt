package com.group33.medicationreminder

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.core.data.contract.AuthReadiness
import com.group33.medicationreminder.core.data.contract.LanguageChoice
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression for visible debug/server prose while keeping both original role actions reachable. */
class SharedLoginPresentationTest {
    @Test fun englishRoleEntryHasNoDeveloperProse() = verify(LanguageChoice.ENGLISH)
    @Test fun chineseRoleEntryHasNoDeveloperProse() = verify(LanguageChoice.SIMPLIFIED_CHINESE)

    private fun verify(choice: LanguageChoice) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val app = context.applicationContext as Group33Application
        runBlocking {
            app.featureServices?.let { services ->
                services.signOut()
                withTimeout(5_000) { services.auth.observeSession().first { it.readiness == AuthReadiness.SIGNED_OUT } }
            }
            app.languageSettings.setChoice(choice)
        }
        instrumentation.runOnMainSync { Group33Application.applyLanguage(choice, app) }
        try {
            ActivityScenario.launch<SharedLoginActivity>(Intent(context, SharedLoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)).use { scenario ->
                onView(withId(R.id.test_access_button)).perform(scrollTo(), click())
                onView(withId(R.id.authentication_content)).perform(scrollTo()).check(matches(isDisplayed()))
                scenario.onActivity { activity ->
                    val host = activity.findViewById<ViewGroup>(R.id.authentication_content)
                    val all = descendants(host)
                    val labels = all.filterIsInstance<TextView>().map { it.text.toString() }
                    val prohibited = Regex("https?://|Debug|P0|anonymous|匿名|安装绑定|服务地址|测试服务", RegexOption.IGNORE_CASE)
                    assertFalse("Role entry must not render developer/server prose", labels.any(prohibited::containsMatchIn))
                    assertTrue(all.any { it.id == R.id.test_sign_in_elder })
                    assertTrue(all.any { it.id == R.id.test_sign_in_caregiver })
                }
                onView(withId(R.id.test_sign_in_submit)).perform(scrollTo(), click())
                onView(withId(R.id.test_sign_in_status)).check(matches(isDisplayed()))
                onView(withId(R.id.test_sign_in_elder)).perform(scrollTo(), click())
                onView(withId(R.id.test_sign_in_caregiver)).perform(scrollTo(), click())
                onView(withId(R.id.test_sign_in_caregiver)).check(matches(androidx.test.espresso.matcher.ViewMatchers.isChecked()))
                instrumentation.uiAutomation.takeScreenshot()?.let { screenshot ->
                    File(context.filesDir, "login-clean-${choice.name}.png").outputStream().use {
                        screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    screenshot.recycle()
                }
                onView(withId(R.id.other_methods_button)).perform(scrollTo(), click())
                onView(withId(R.id.alternative_methods)).check(matches(isDisplayed()))
                onView(withId(R.id.authentication_content)).check(matches(org.hamcrest.Matchers.not(isDisplayed())))
                onView(withId(R.id.sms_button)).perform(scrollTo(), click())
                onView(withId(R.id.request_code_button)).perform(scrollTo()).check(matches(isDisplayed()))
                scenario.onActivity { activity ->
                    val button = activity.findViewById<TextView>(R.id.request_code_button)
                    val label = button.layout
                    assertTrue("The code action label must be fully visible", label != null &&
                        label.getLineEnd(label.lineCount - 1) == button.text.length &&
                        (0 until label.lineCount).all { label.getEllipsisCount(it) == 0 } &&
                        label.height <= button.height - button.compoundPaddingTop - button.compoundPaddingBottom)
                }
            }
        } finally {
            runBlocking { app.languageSettings.setChoice(LanguageChoice.FOLLOW_SYSTEM) }
            instrumentation.runOnMainSync { Group33Application.applyLanguage(LanguageChoice.FOLLOW_SYSTEM, app) }
        }
    }

    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
}
