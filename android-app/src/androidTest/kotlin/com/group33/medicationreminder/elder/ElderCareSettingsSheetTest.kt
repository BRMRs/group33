package com.group33.medicationreminder.elder

import android.graphics.Bitmap
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import com.group33.medicationreminder.Group33Application
import com.group33.medicationreminder.R
import com.group33.medicationreminder.SharedLoginActivity
import com.group33.medicationreminder.caregiver.CaregiverSettingsPresentation
import com.group33.medicationreminder.core.data.contract.LanguageChoice
import java.io.File
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.hamcrest.Matcher
import android.view.View
import kotlinx.coroutines.flow.first

/** Presentation fixture: no login, pairing, revoke or logout calls reach a repository. */
class ElderCareSettingsSheetTest {
    @Test fun chinesePagesKeepOriginalActionsAndFitCode() = verify(LanguageChoice.SIMPLIFIED_CHINESE)
    @Test fun englishPagesKeepOriginalActionsAndFitCode() = verify(LanguageChoice.ENGLISH)

    private fun verify(language: LanguageChoice) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val app = context.applicationContext as Group33Application
        val originalLanguage = runBlocking { app.languageSettings.observeChoice().first() }
        runBlocking { app.languageSettings.setChoice(language) }
        instrumentation.runOnMainSync { Group33Application.applyLanguage(language, app) }
        var sheet: ElderCareSettingsSheet? = null
        var hostActivity: SharedLoginActivity? = null
        var generated = 0
        var signedOut = 0
        lateinit var code: TextView
        try {
            ActivityScenario.launch(SharedLoginActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    hostActivity = activity
                    val home = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                    activity.setContentView(home)
                    fun section() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; home.addView(this) }
                    val identity = TextView(activity).apply { text = "C1 UI fixture"; home.addView(this) }
                    val status = TextView(activity).apply { setText(R.string.chain_code_ready); home.addView(this) }
                    val controls = section()
                    val pairing = section()
                    pairing.addView(MaterialButton(activity).apply {
                        setText(R.string.chain_issue)
                        minHeight = (64 * resources.displayMetrics.density).toInt()
                        setOnClickListener { generated++ }
                    })
                    code = TextView(activity).apply { text = "69737794"; pairing.addView(this) }
                    CaregiverSettingsPresentation.elderPairing(pairing, code)
                    val requests = section()
                    val relationships = section().apply {
                        addView(MaterialButton(activity).apply {
                            setText(R.string.chain_logout)
                            setOnClickListener { signedOut++ }
                        })
                    }
                    CaregiverSettingsPresentation.relationships(relationships, elder = true)
                    sheet = ElderCareSettingsSheet(activity, home, identity, status, controls, pairing, requests, relationships)
                    assertEquals("Home keeps one care entry, not the full settings form", 1, home.childCount)
                    sheet!!.update(hasRequests = true)
                    assertEquals(activity.getString(R.string.c1_care_settings_pending), sheet!!.entry.text.toString())
                    sheet!!.open()
                }
                onView(withText(R.string.chain_issue)).perform(settleSheet, scrollTo(), settleSheet, click())
                onView(withText("C1 UI fixture")).check(matches(not(isDisplayed())))
                scenario.onActivity {
                    assertEquals(1, generated)
                    assertEquals("Eight-digit code must stay on one line at the real system font scale", 1, code.lineCount)
                    assertTrue(code.layout.getLineWidth(0) <= code.width - code.paddingLeft - code.paddingRight)
                }
                capture("connection", language)
                onView(withText(R.string.c1_account_relationships)).perform(scrollTo(), settleSheet, click())
                onView(withText("C1 UI fixture")).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText(R.string.chain_issue)).check(matches(not(isDisplayed())))
                onView(withText(R.string.chain_logout)).perform(scrollTo(), settleSheet, click())
                scenario.onActivity { assertEquals(1, signedOut) }
                capture("account", language)
                onView(withText(R.string.c1_back_to_connection)).perform(scrollTo(), settleSheet, click())
                onView(withText(R.string.chain_issue)).perform(settleSheet, scrollTo()).check(matches(isDisplayed()))
                scenario.onActivity { sheet!!.dismiss() }
            }
        } finally {
            instrumentation.runOnMainSync { if (hostActivity?.isDestroyed == false) sheet?.dismiss() }
            runBlocking { app.languageSettings.setChoice(originalLanguage) }
            instrumentation.runOnMainSync { Group33Application.applyLanguage(originalLanguage, app) }
        }
    }

    private val settleSheet = object : ViewAction {
        override fun getConstraints(): Matcher<View> = org.hamcrest.Matchers.any(View::class.java)
        override fun getDescription() = "Wait for the sheet and nested-scroll animations before a physical tap"
        override fun perform(uiController: UiController, view: View) { uiController.loopMainThreadForAtLeast(500) }
    }

    private fun capture(page: String, language: LanguageChoice) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            val font = context.resources.configuration.fontScale
            File(context.filesDir, "care-sheet-$page-${language.name}-$font.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }
}
