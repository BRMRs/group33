package com.group33.medicationreminder.caregiver

import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.After
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaregiverNavigationUiTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun useEnglishAndClearSavedLanguage() {
        kotlinx.coroutines.runBlocking {
            (context.applicationContext as com.group33.medicationreminder.Group33Application).featureServices?.signOut?.invoke()
        }
        context.getSharedPreferences("language_settings", 0).edit().clear().commit()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
    }

    @After
    fun restoreSystemLanguage() {
        context.getSharedPreferences("language_settings", 0).edit().clear().commit()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
    }

    @Test
    fun bottomNavigationSwitchesDestinationsAndShowsNoElderGuidance() {
        ActivityScenario.launch<CaregiverHomeActivity>(Intent(context, CaregiverHomeActivity::class.java)).use { scenario ->
            onView(withId(R.id.bottom_navigation)).check(matches(isDisplayed()))
            onView(withId(R.id.caregiver_header)).check(matches(not(isDisplayed())))
            onView(withId(R.id.current_elder_card)).check(matches(not(isDisplayed())))
            onView(withId(R.id.page_title)).check(matches(not(isDisplayed())))
            onView(withId(R.id.caregiver_new_plan)).check(matches(not(isDisplayed())))
            onView(withId(R.id.page_message)).check(matches(withText(R.string.caregiver_context_unavailable)))

            onView(withId(R.id.nav_records)).perform(click())
            onView(withId(R.id.c3_records_title)).check(matches(withText(R.string.c3_records_title)))
            onView(withId(R.id.caregiver_header)).check(matches(not(isDisplayed())))
            onView(withId(R.id.current_elder_card)).check(matches(not(isDisplayed())))
            onView(withId(R.id.page_message)).check(matches(not(isDisplayed())))
            onView(withId(R.id.c3_records_empty_title)).check(matches(withText(R.string.c3_records_context_title)))
            onView(withId(R.id.c3_records_elder)).check(matches(not(isDisplayed())))
            scenario.onActivity { activity ->
                assertSelectedDestination(activity, R.id.nav_records)
            }

            onView(withId(R.id.c3_records_settings)).perform(click())
            onView(withId(R.id.c3_records_section)).check(matches(not(isDisplayed())))
            onView(withId(R.id.caregiver_header)).check(matches(not(isDisplayed())))
            onView(withId(R.id.current_elder_card)).check(matches(not(isDisplayed())))
            onView(withId(R.id.c1_settings_choose_elder_row)).check(matches(isDisplayed()))
            scenario.onActivity { activity ->
                assertSelectedDestination(activity, R.id.nav_settings)
                val selector = activity.findViewById<MaterialAutoCompleteTextView>(R.id.current_elder_value)
                assertFalse(selector.isEnabled)
                assertNull("Selection must not open a text keyboard", selector.keyListener)
            }
            onView(withId(R.id.page_title)).check(matches(withText(R.string.caregiver_settings_title)))
            onView(withId(R.id.c1_settings_preferences_row)).check(matches(not(isDisplayed())))

            onView(withId(R.id.nav_plans)).perform(click())
            onView(withId(R.id.page_title)).check(matches(not(isDisplayed())))
            onView(withId(R.id.caregiver_header)).check(matches(not(isDisplayed())))
            onView(withId(R.id.current_elder_card)).check(matches(not(isDisplayed())))
            onView(withId(R.id.language_button)).check(matches(not(isDisplayed())))
        }
    }

    @Test
    fun changingLanguageFromSettingsKeepsSettingsSelected() {
        ActivityScenario.launch<CaregiverHomeActivity>(Intent(context, CaregiverHomeActivity::class.java)
            .putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)).use { scenario ->
            onView(withId(R.id.nav_settings)).perform(click())
            onView(withId(R.id.language_button)).check(matches(withText(R.string.language_english)))
            onView(withId(R.id.language_button)).perform(click())
            onView(withText("Chinese")).check(matches(isDisplayed())).perform(click())
            onView(withId(R.id.page_title)).check(matches(withText(R.string.caregiver_settings_title)))
            onView(withId(R.id.language_button)).check(matches(withText(R.string.language_chinese)))
            scenario.onActivity { activity ->
                assertSelectedDestination(activity, R.id.nav_settings)
                assertEquals("计划", activity.findViewById<BottomNavigationView>(R.id.bottom_navigation)
                    .menu.findItem(R.id.nav_plans).title.toString())
            }
            onView(withId(R.id.language_button)).perform(click())
            onView(withText("English")).check(matches(isDisplayed())).perform(click())
            onView(withId(R.id.language_button)).check(matches(withText(R.string.language_english)))
        }
    }

    @Test
    fun localPreviewLabelsSampleElderWithoutCreatingARealRelationship() {
        val intent = Intent(context, CaregiverHomeActivity::class.java)
            .putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)
        ActivityScenario.launch<CaregiverHomeActivity>(intent).use {
            onView(withId(R.id.demo_banner)).check(matches(isDisplayed()))
            onView(withId(R.id.current_elder_card)).check(matches(not(isDisplayed())))
            onView(withId(R.id.nav_settings)).perform(click())
            onView(withId(R.id.c1_settings_choose_elder_row)).perform(click())
            onView(withText(context.getString(R.string.c1_settings_current_selection, "Demo elder")))
                .check(matches(isDisplayed()))
        }
    }

    private fun assertSelectedDestination(activity: CaregiverHomeActivity, expectedId: Int) {
        assertEquals(expectedId, activity.findViewById<BottomNavigationView>(R.id.bottom_navigation).selectedItemId)
    }
}
