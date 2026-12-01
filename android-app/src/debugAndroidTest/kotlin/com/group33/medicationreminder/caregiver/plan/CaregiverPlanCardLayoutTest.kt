package com.group33.medicationreminder.caregiver.plan

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import com.group33.medicationreminder.databinding.CaregiverPlanCardBinding
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaregiverPlanCardLayoutTest {
    @Test fun separatesPhotoTextAndActionsOnANarrowScreenWithLargeText() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val config = Configuration(instrumentation.targetContext.resources.configuration).apply {
                setLocale(Locale.SIMPLIFIED_CHINESE)
                screenWidthDp = 320
                densityDpi = 320
                fontScale = 2f
            }
            val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_Group33)
            val card = CaregiverPlanCardBinding.inflate(LayoutInflater.from(context), null, false)
            val density = context.resources.displayMetrics.density
            val width = (272 * density).roundToInt()
            (card.c2ManagedPlanPhoto.layoutParams as LinearLayout.LayoutParams).width = (72 * density).roundToInt()
            card.c2ManagedMedicationTitle.text = "用药计划测试药品名称"
            card.c2ManagedPlanDoses.text = "08:00 · 每次 1 粒\n19:00 · 每次 2 粒"
            card.c2ManagedPlanPeriod.text = "每天\n2026-11-30 起"
            card.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            card.root.layout(0, 0, width, card.root.measuredHeight)
            assertTrue(card.c2ManagedPlanPhoto.right <= card.c2ManagedPlanDetails.left)
            val delete = card.c2ManagedPlanDelete
            val edit = card.c2ManagedPlanEdit
            assertEquals((48 * density).roundToInt(), delete.width)
            assertEquals((48 * density).roundToInt(), edit.height)
            assertTrue(delete.bottom <= edit.top)
            assertTrue(card.c2ManagedPlanSummary.right <= delete.left)
            assertTrue(card.c2ManagedPlanSummary.right <= edit.left)
            val title = card.c2ManagedMedicationTitle
            assertEquals(title.text.length, title.layout.getLineEnd(title.layout.lineCount - 1))
        }
    }
}
