package com.group33.medicationreminder.caregiver.plan

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanDoseTextTest {
    @Test
    fun displaysStoredDosesInEitherLanguage() {
        val english = formatter(Locale.US)
        val chinese = formatter(Locale.SIMPLIFIED_CHINESE)
        val translations = mapOf(
            "每次 2 粒" to "Pills per dose: 2",
            "每次 0.5 片" to "0.5 Tablets per dose",
            "每次 3 克 (g)" to "3 g per dose",
            "每次 125 毫克 (mg)" to "125 mg per dose",
            "每次 15 毫升 (mL)" to "15 mL per dose",
        )
        for ((zh, en) in translations) {
            assertEquals(en, english.display(zh))
            assertEquals(zh, chinese.display(en))
        }
    }

    @Test
    fun preservesFreeFormDosesIncludingInstructions() {
        val english = formatter(Locale.US)
        val chinese = formatter(Locale.SIMPLIFIED_CHINESE)
        val chineseWithNote = "每次 2 粒，随餐"
        val englishWithNote = "15 mL per dose after dinner"
        assertEquals(chineseWithNote, english.display(chineseWithNote))
        assertEquals(englishWithNote, chinese.display(englishWithNote))
    }

    private fun formatter(locale: Locale): PlanDoseText {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return PlanDoseText(context.createConfigurationContext(configuration))
    }
}
