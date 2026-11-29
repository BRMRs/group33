package com.group33.medicationreminder.elder

import android.content.IntentFilter
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ElderSettingsUiTest {
    @Test fun elderSettingsShowsDeviceTimeZoneAndOpensAndroidDateSettings() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dateSettings = instrumentation.addMonitor(IntentFilter(Settings.ACTION_DATE_SETTINGS), null, true)
        try {
            ActivityScenario.launch(ElderHomeActivity::class.java).use { scenario ->
                lateinit var zoneSummary: String
                scenario.onActivity { activity ->
                    zoneSummary = activity.getString(R.string.elder_settings_current_time_zone, ZoneId.systemDefault().id)
                }
                onView(withId(R.id.elder_settings_button)).perform(click())
                onView(withText(zoneSummary)).inRoot(isDialog()).check(matches(isDisplayed()))
                onView(withText(R.string.elder_settings_select_time_zone)).inRoot(isDialog()).perform(click())
                assertEquals(1, dateSettings.hits)
            }
        } finally {
            instrumentation.removeMonitor(dateSettings)
        }
    }
}
