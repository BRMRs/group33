package com.group33.medicationreminder.caregiver.plan

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.group33.medicationreminder.R
import java.text.NumberFormat

internal fun planFrequencySheet(
    context: Context,
    initial: PlanCycle?,
    onConfirm: (PlanCycle?) -> Unit,
): BottomSheetDialog {
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    fun color(id: Int) = ContextCompat.getColor(context, id)
    val ink = color(R.color.group33_warm_text)
    val secondary = color(R.color.group33_warm_supporting)
    val accent = color(R.color.group33_warm_action)
    val neutral = color(R.color.group33_warm_background)
    val selected = color(R.color.group33_warm_selected)
    val white = color(R.color.group33_surface)
    fun rounded(fill: Int, radius: Int = 12) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
    }

    val dialog = BottomSheetDialog(context)
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(10), dp(20), dp(20))
    }
    content.addView(View(context).apply {
        background = rounded(color(R.color.group33_warm_outline), 2)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(dp(32), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL })
    val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }
    header.addView(TextView(context).apply {
        setText(R.string.c2_period_sheet_title)
        textSize = 21f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(ink)
        ViewCompat.setAccessibilityHeading(this, true)
    }, LinearLayout.LayoutParams(0, -2, 1f))
    header.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
        text = "×"
        textSize = 24f
        setPadding(0, 0, 0, 0)
        setTextColor(secondary)
        contentDescription = context.getString(R.string.c2_period_close)
        setOnClickListener { dialog.dismiss() }
    }, LinearLayout.LayoutParams(dp(48), dp(48)))

    val tabs = MaterialButtonToggleGroup(context).apply {
        isSingleSelection = true
        isSelectionRequired = true
        val checked = intArrayOf(android.R.attr.state_checked)
        listOf(R.id.c2_frequency_daily to R.string.c2_period_daily_option,
            R.id.c2_frequency_cycle to R.string.c2_period_cycle_option).forEach { (buttonId, title) ->
            addView(MaterialButton(context).apply {
                id = buttonId
                setText(title)
                setTypeface(typeface, Typeface.BOLD)
                isAllCaps = false
                minHeight = dp(48)
                strokeWidth = 0
                backgroundTintList = ColorStateList(arrayOf(checked, intArrayOf()), intArrayOf(selected, neutral))
                setTextColor(ColorStateList(arrayOf(checked, intArrayOf()), intArrayOf(accent, secondary)))
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        check(if (initial == null) R.id.c2_frequency_daily else R.id.c2_frequency_cycle)
        content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }
    var cycle = initial ?: PlanCycle(onDays = 1, offDays = 1)
    val dayNumber = NumberFormat.getIntegerInstance()
    val cycleContent = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        content.addView(this, LinearLayout.LayoutParams(-1, -2))
    }
    val summary = TextView(context).apply {
        textSize = 20f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(accent)
        gravity = Gravity.CENTER
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    fun updateSummary() {
        summary.text = context.getString(R.string.c2_period_cycle_summary, cycle.onDays, cycle.offDays)
    }
    fun counter(title: Int, read: () -> Int, write: (Int) -> Unit) {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            cycleContent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        val value = TextView(context).apply {
            id = View.generateViewId()
            textSize = 20f
            minWidth = dp(56)
            setPadding(dp(8), 0, dp(8), 0)
            gravity = Gravity.CENTER
            setTextColor(accent)
            background = rounded(selected)
        }
        row.addView(TextView(context).apply {
            setText(title)
            textSize = 16f
            setTextColor(ink)
            labelFor = value.id
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val buttons = listOf(-1, 1).map { change ->
            Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                text = if (change < 0) "−" else "+"
                textSize = 22f
                setPadding(0, 0, 0, 0)
                setTextColor(accent)
                contentDescription = context.getString(
                    if (change < 0) R.string.c2_period_decrease_days else R.string.c2_period_increase_days,
                    context.getString(title),
                )
            }.also { button ->
                row.addView(button, LinearLayout.LayoutParams(dp(48), dp(48)))
                if (change < 0) row.addView(value, LinearLayout.LayoutParams(-2, dp(48)))
            }
        }
        row.addView(TextView(context).apply {
            setText(R.string.c2_period_day_unit)
            textSize = 15f
            setTextColor(secondary)
        })
        fun renderCount() {
            val days = read()
            value.text = dayNumber.format(days)
            buttons[0].isEnabled = days > 1
            buttons[1].isEnabled = days < Int.MAX_VALUE
            buttons.forEach { it.alpha = if (it.isEnabled) 1f else 0.4f }
        }
        renderCount()
        buttons.forEachIndexed { index, button ->
            button.setOnClickListener {
                write(read() + if (index == 0) -1 else 1)
                renderCount()
                updateSummary()
            }
        }
    }
    counter(R.string.c2_period_on_days, { cycle.onDays }, { cycle = cycle.copy(onDays = it) })
    counter(R.string.c2_period_off_days, { cycle.offDays }, { cycle = cycle.copy(offDays = it) })
    cycleContent.addView(summary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
    cycleContent.addView(TextView(context).apply {
        setText(R.string.c2_period_cycle_note)
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(secondary)
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    updateSummary()
    cycleContent.isVisible = tabs.checkedButtonId == R.id.c2_frequency_cycle
    tabs.addOnButtonCheckedListener { _, id, checked ->
        if (checked) cycleContent.isVisible = id == R.id.c2_frequency_cycle
    }
    content.addView(MaterialButton(context).apply {
        id = R.id.c2_frequency_confirm
        setText(android.R.string.ok)
        setTypeface(typeface, Typeface.BOLD)
        isAllCaps = false
        minHeight = dp(52)
        cornerRadius = dp(12)
        backgroundTintList = ColorStateList.valueOf(accent)
        setTextColor(white)
        setOnClickListener {
            onConfirm(cycle.takeIf { tabs.checkedButtonId == R.id.c2_frequency_cycle })
            dialog.dismiss()
        }
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
    dialog.setContentView(ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        addView(content)
    })
    dialog.setOnShowListener {
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.backgroundTintList = ColorStateList.valueOf(white)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }
    return dialog
}
