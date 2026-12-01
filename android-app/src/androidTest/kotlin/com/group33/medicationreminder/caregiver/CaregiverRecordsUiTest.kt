package com.group33.medicationreminder.caregiver

import android.content.Intent
import android.view.View
import android.widget.TextView
import android.graphics.drawable.ColorDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Local navigation preview only: no sign-out, pairing mutation or language-preference reset. */
@RunWith(AndroidJUnit4::class)
class CaregiverRecordsUiTest {
    @Test
    fun recordsRoutesContextManagementToSettingsAndRestoresPlanPalette() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, CaregiverHomeActivity::class.java)
            .putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)
        ActivityScenario.launch<CaregiverHomeActivity>(intent).use { scenario ->
            onView(withId(R.id.nav_records)).perform(click())
            onView(withId(R.id.c3_records_title)).check(matches(isDisplayed()))
            onView(withId(R.id.caregiver_header)).check(matches(not(isDisplayed())))
            onView(withId(R.id.current_elder_card)).check(matches(not(isDisplayed())))
            onView(withId(R.id.page_title)).check(matches(not(isDisplayed())))
            var hasElder = false
            scenario.onActivity { activity ->
                // Debug supplies a fictional elder; releaseAcceptance keeps the real session context.
                hasElder = activity.findViewById<View>(R.id.c3_records_context).visibility == View.VISIBLE
                val label = activity.findViewById<TextView>(R.id.c3_records_elder).text
                if (hasElder) {
                    val selected = activity.findViewById<TextView>(R.id.current_elder_value).text
                    assertEquals(selected.toString(), label.toString())
                    assertEquals(activity.getString(R.string.c3_records_elder, selected),
                        activity.findViewById<TextView>(R.id.c3_records_elder).contentDescription)
                } else assertEquals("", label.toString())
                assertEquals(if (hasElder) View.GONE else View.VISIBLE,
                    activity.findViewById<View>(R.id.c3_records_empty_context).visibility)
                val root = activity.findViewById<View>(R.id.bottom_navigation).parent as View
                assertEquals(ContextCompat.getColor(activity, R.color.c3_records_background),
                    (root.background as ColorDrawable).color)
            }
            onView(withId(if (hasElder) R.id.c3_records_switch else R.id.c3_records_settings)).perform(click())
            onView(withId(R.id.current_elder_card)).check(matches(isDisplayed()))
            onView(withId(R.id.c3_records_section)).check(matches(not(isDisplayed())))
            scenario.onActivity { activity ->
                assertEquals(R.id.nav_settings, activity.findViewById<BottomNavigationView>(R.id.bottom_navigation).selectedItemId)
            }
            onView(withId(R.id.nav_plans)).perform(click())
            onView(withId(R.id.c3_records_section)).check(matches(not(isDisplayed())))
            scenario.onActivity { activity ->
                val navigation = activity.findViewById<BottomNavigationView>(R.id.bottom_navigation)
                assertEquals(ContextCompat.getColor(activity, R.color.group33_background),
                    ((navigation.parent as View).background as ColorDrawable).color)
                assertEquals(ContextCompat.getColor(activity, R.color.group33_navigation_selected),
                    navigation.itemActiveIndicatorColor?.defaultColor)
            }
        }
    }
}
