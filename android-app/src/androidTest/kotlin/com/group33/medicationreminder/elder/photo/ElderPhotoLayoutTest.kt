package com.group33.medicationreminder.elder.photo

import android.content.res.Configuration
import android.graphics.Rect
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.R
import kotlin.math.roundToInt
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class ElderPhotoLayoutTest {
    @Test fun englishAt320dpAnd200Percent() = check(Locale.US)
    @Test fun chineseAt320dpAnd200Percent() = check(Locale.SIMPLIFIED_CHINESE)
    @Test fun caregiverEnglishAt320dpAnd200Percent() = checkCaregiver(Locale.US)
    @Test fun caregiverChineseAt320dpAnd200Percent() = checkCaregiver(Locale.SIMPLIFIED_CHINESE)

    private fun checkCaregiver(locale: Locale) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val config = Configuration(instrumentation.targetContext.resources.configuration).apply {
                setLocale(locale)
                fontScale = 2f
                densityDpi = 540
                screenWidthDp = 320
            }
            val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_Group33)
            val root = LayoutInflater.from(context).inflate(R.layout.activity_caregiver_photo, null)
            val preview = root.findViewById<View>(R.id.photo_preview_frame)
            val use = root.findViewById<TextView>(R.id.photo_use)
            assertEquals(View.GONE, preview.visibility)
            assertEquals(View.GONE, use.visibility)
            assertEquals(View.GONE, root.findViewById<View>(R.id.photo_status).visibility)
            assertNull(root.findViewById<View>(R.id.photo_instruction))
            preview.visibility = View.VISIBLE
            use.visibility = View.VISIBLE
            root.findViewById<TextView>(R.id.photo_camera).setText(R.string.c2_photo_retake)
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1080, 2400)
            val density = context.resources.displayMetrics.density
            for (id in listOf(R.id.photo_camera, R.id.photo_choose, R.id.photo_use, R.id.photo_browse_shared)) {
                val button = root.findViewById<TextView>(id)
                assertTrue(button.height >= (48 * density).roundToInt())
                val textLayout = button.layout
                assertTrue((0 until textLayout.lineCount).all { textLayout.getEllipsisCount(it) == 0 })
                assertEquals(button.text.length, textLayout.getLineEnd(textLayout.lineCount - 1))
            }
            val camera = root.findViewById<View>(R.id.photo_camera)
            val gallery = root.findViewById<View>(R.id.photo_choose)
            assertEquals((116 * density).roundToInt(), camera.width)
            assertEquals(camera.width, gallery.width)
            assertTrue(camera.right <= gallery.left)

            val roomyHeight = (900 * density).roundToInt()
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(roomyHeight, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1080, roomyHeight)
            assertTrue("The preview should grow to use free vertical space", preview.height > (272 * density).roundToInt())
            val lastAction = root.findViewById<View>(R.id.photo_browse_shared)
            val actionBounds = Rect(0, 0, lastAction.width, lastAction.height)
            (root as ViewGroup).offsetDescendantRectToMyCoords(lastAction, actionBounds)
            assertTrue("The actions should reach the bottom of the viewport",
                root.height - actionBounds.bottom in 0..(24 * density).roundToInt())

            val shortHeight = (340 * density).roundToInt()
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(shortHeight, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1080, shortHeight)
            assertTrue(preview.height >= (200 * density).roundToInt())
            assertTrue(root.findViewById<NestedScrollView>(R.id.photo_confirmation_scroll).canScrollVertically(1))
        }
    }

    private fun check(locale: Locale) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val config = Configuration(instrumentation.targetContext.resources.configuration).apply {
                setLocale(locale); fontScale = 2f; densityDpi = 540; screenWidthDp = 320
            }
            val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_Group33)
            val root = LayoutInflater.from(context).inflate(R.layout.activity_elder_photo, null)
            root.findViewById<View>(R.id.photo_use).visibility = View.VISIBLE
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1080, 2400)
            for (id in listOf(R.id.photo_camera, R.id.photo_choose, R.id.photo_use, R.id.photo_replace)) {
                val button = root.findViewById<TextView>(id)
                assertTrue(button.height >= (64 * context.resources.displayMetrics.density).toInt())
                assertTrue((0 until button.layout.lineCount).all { button.layout.getEllipsisCount(it) == 0 })
            }
            val status = root.findViewById<TextView>(R.id.photo_status)
            val minimum = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 24f, context.resources.displayMetrics)
            assertTrue("Status must be at least 24sp", status.textSize + 0.1f >= minimum)
        }
    }
}
