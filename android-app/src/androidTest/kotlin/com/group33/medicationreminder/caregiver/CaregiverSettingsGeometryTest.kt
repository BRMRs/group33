package com.group33.medicationreminder.caregiver

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.hamcrest.Matchers.not

/** Run at normal and 200% system font: settings must not strand its final action off-screen. */
class CaregiverSettingsGeometryTest {
    @Test fun settingsUsesAnElderDetailPageAndKeepsTheRecordsHeader() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<CaregiverHomeActivity>(Intent(context, CaregiverHomeActivity::class.java)
            .putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)).use { scenario ->
            onView(withId(R.id.nav_settings)).perform(click())
            onView(withId(R.id.current_elder_value)).check(matches(not(isDisplayed())))
            onView(withId(R.id.c1_settings_choose_elder_row)).perform(scrollTo(), click())
            onView(withId(R.id.c1_settings_back)).check(matches(isDisplayed()))
            onView(withId(R.id.c1_settings_choose_elder_row)).check(matches(not(isDisplayed())))
            onView(withId(R.id.c1_settings_back)).perform(click())
            onView(withId(R.id.language_button)).perform(scrollTo()).check(matches(isDisplayed()))
            scenario.onActivity { activity ->
                val scroll = activity.findViewById<ViewGroup>(R.id.caregiver_scroll)
                val header = activity.findViewById<View>(R.id.caregiver_context_header)
                assertFalse("The Records dropdown must stay outside settings", isDescendant(header, scroll))
                val widthLimit = activity.resources.getDimensionPixelSize(R.dimen.c1_settings_max_width)
                assertTrue("Tablet settings must have a readable width", scroll.getChildAt(0).width <= widthLimit)
            }
            onView(withId(R.id.nav_records)).perform(click())
            scenario.onActivity { activity ->
                assertFalse("Records keeps its original context header geometry", isDescendant(
                    activity.findViewById(R.id.caregiver_context_header), activity.findViewById(R.id.caregiver_scroll)))
                val scroll = activity.findViewById<ViewGroup>(R.id.caregiver_scroll)
                assertEquals("Records must regain full width", scroll.width, scroll.getChildAt(0).width)
            }
            onView(withId(R.id.nav_settings)).perform(click())
            onView(withId(R.id.language_button)).perform(scrollTo()).check(matches(isDisplayed()))
        }
    }

    private fun isDescendant(view: View, ancestor: View): Boolean {
        var current = view.parent
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent
        }
        return false
    }
}
