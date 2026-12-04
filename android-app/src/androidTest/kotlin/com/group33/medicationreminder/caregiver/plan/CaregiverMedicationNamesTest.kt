package com.group33.medicationreminder.caregiver.plan

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.shared.contract.MedicationView
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaregiverMedicationNamesTest {
    @Test
    fun displaysKnownProductsInEnglishAndKeepsTheOriginalInChinese() {
        val english = names(Locale.US)
        val chinese = names(Locale.SIMPLIFIED_CHINESE)
        val products = mapOf(
            "京都念慈菴蜜煉川貝枇杷膏" to "Nin Jiom Pei Pa Koa",
            "999感冒灵颗粒" to "999 Ganmaoling Granules",
            "泰诺酚麻美敏片" to "Tylenol (Fenmameimin Tablets)",
        )
        for ((stored, displayed) in products) {
            val medication = medication(stored)
            assertEquals(displayed, english.display(medication))
            assertEquals(stored, chinese.display(medication))
            assertEquals(stored, medication.displayName)
        }
    }

    @Test
    fun doesNotInferTheProductFromAnUnverifiedShortNameOrAnotherFormulation() {
        val english = names(Locale.US)
        for (stored in listOf("美敏片", "感冒灵", "京都念慈安", "999感冒灵胶囊", "泰诺酚麻美敏口服溶液")) {
            assertEquals(stored, english.display(medication(stored)))
        }
    }

    private fun names(locale: Locale): CaregiverMedicationNames {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return CaregiverMedicationNames(context.createConfigurationContext(configuration))
    }

    private fun medication(name: String) = MedicationView(
        id = "test-medication",
        elderId = "test-elder",
        displayName = name,
        dosageText = "test",
        active = true,
        photoId = "another-photo",
    )
}
