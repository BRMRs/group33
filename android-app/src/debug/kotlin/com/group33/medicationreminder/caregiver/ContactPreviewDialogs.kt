package com.group33.medicationreminder.caregiver

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.*
import androidx.core.view.ViewCompat
import com.group33.medicationreminder.R
import kotlin.math.roundToInt

/** Shared geometry for the two debug follow-up dialogs. */
internal class ContactPreviewDialogs(private val context: Context) {
    private val largeNarrow = context.resources.configuration.let { it.screenWidthDp <= 360 && it.fontScale >= 1.5f }
    private val cream = Color.rgb(255, 244, 231)
    private val paper = Color.rgb(255, 250, 244)
    private val border = Color.rgb(236, 213, 191)
    private val peach = Color.rgb(255, 225, 194)
    private val ink = context.getColor(R.color.c3_records_text)
    private val secondary = context.getColor(R.color.c3_records_supporting)
    private val orange = context.getColor(R.color.c3_records_action)
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    private fun box(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }
    private fun text(value: String, size: Int, tone: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(tone)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.stack(view: View, gap: Int = 0) =
        addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(gap) })
    private fun action(label: Int) = Button(context).apply {
        setText(label)
        isAllCaps = false
        textSize = 16f
        minHeight = dp(48)
        stateListAnimator = null
        elevation = 0f
        backgroundTintList = null
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setTextColor(orange)
        background = ColorDrawable(Color.TRANSPARENT)
    }

    private inner class Sheet(title: Int, backToList: Boolean = false) {
        val dialog = Dialog(context)
        val content = column()
        val footer = LinearLayout(context).apply { gravity = Gravity.END }
        private val root = column().apply {
            background = box(cream, 20)
            val side = dp(if (largeNarrow) 16 else 24)
            setPadding(side, dp(22), side, dp(20))
        }
        init {
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val heading = text(context.getString(title), 22, ink, true).also {
                ViewCompat.setAccessibilityHeading(it, true)
            }
            if (backToList) {
                root.stack(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(ImageButton(context).apply {
                        setImageResource(R.drawable.ic_c3_records_chevron)
                        scaleX = -1f
                        background = box(cream, 10)
                        contentDescription = context.getString(R.string.c3_preview_back_to_requests)
                        setOnClickListener { dialog.dismiss() }
                    }, dp(48), dp(48))
                    addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
                })
            } else root.stack(heading)
            root.addView(ScrollView(context).apply { addView(content) },
                LinearLayout.LayoutParams(-1, -2, 1f).apply { topMargin = dp(8) })
            root.stack(footer, 18)
            dialog.setContentView(root)
        }
        fun open() {
            dialog.show()
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setDimAmount(.42f)
                val width = minOf(context.resources.configuration.screenWidthDp - 24, 500)
                setLayout(dp(width), -2)
            }
        }
    }

    private fun drug(label: String, selectable: Boolean): LinearLayout {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(if (selectable) dp(14) else 0, dp(10), if (selectable) dp(14) else 0, dp(10))
        }
        if (!largeNarrow) row.addView(ImageView(context).apply {
            background = box(peach, 10)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setImageResource(R.drawable.ic_c3_preview_medication)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, dp(44), dp(44))
        val info = column().apply {
            stack(text(label.substringBefore('\n'), 18, ink, true))
            stack(text(label.substringAfter('\n'), 14, secondary), 3)
        }
        row.addView(info, LinearLayout.LayoutParams(0, -2, 1f).apply { if (!largeNarrow) marginStart = dp(12) })
        if (selectable) row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_c3_records_chevron)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, dp(20), dp(20))
        return row
    }
    fun show(labels: List<String>, submit: (Int, Int) -> Unit) {
        val sheet = Sheet(R.string.c3_preview_contacts_title)
        sheet.content.stack(text(context.getString(R.string.c3_preview_contact_instruction), 16, secondary))
        val list = column().apply { background = box(paper, 14) }
        sheet.content.stack(list, 16)
        labels.forEachIndexed { index, label ->
            if (index > 0) list.addView(View(context).apply { setBackgroundColor(border) },
                LinearLayout.LayoutParams(-1, dp(1)).apply { marginStart = dp(if (largeNarrow) 14 else 70); marginEnd = dp(14) })
            list.stack(drug(label, true).apply {
                setOnClickListener {
                    sheet.dialog.hide()
                    outcome(label, onReturn = {
                        if (list.childCount > 0) sheet.dialog.show()
                    }) { choice ->
                        submit(index, choice)
                        if (choice < 2) {
                            val position = list.indexOfChild(this)
                            if (position > 0) list.removeViewAt(position - 1)
                            else if (list.childCount > 1) list.removeViewAt(1)
                            list.removeView(this)
                            if (list.childCount == 0) sheet.dialog.dismiss()
                        }
                    }
                }
            })
        }
        sheet.footer.addView(action(R.string.c3_preview_close).apply { setOnClickListener { sheet.dialog.dismiss() } })
        sheet.open()
    }
    private fun outcome(label: String, onReturn: () -> Unit, submit: (Int) -> Unit) {
        val sheet = Sheet(R.string.c3_preview_record_outcome, backToList = true)
        sheet.content.stack(drug(label, false))
        val confirm = action(R.string.c3_preview_confirm_outcome)
        val choices = RadioGroup(context)
        choices.background = box(paper, 14)
        sheet.content.stack(choices, 8)
        context.resources.getStringArray(R.array.c3_preview_contact_outcomes).forEachIndexed { index, value ->
            choices.addView(RadioButton(context).apply {
                id = View.generateViewId()
                tag = index
                text = value
                textSize = 16f
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                setTextColor(ink)
                buttonDrawable = android.graphics.drawable.InsetDrawable(buttonDrawable, dp(12), 0, 0, 0)
                buttonTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(orange, secondary))
                setPadding(dp(8), dp(6), dp(12), dp(6))
                background = box(paper, 12)
                minimumHeight = dp(52)
                setOnCheckedChangeListener { _, checked -> background = box(if (checked) peach else paper, 12) }
            }, RadioGroup.LayoutParams(-1, -2))
        }
        val cancel = action(android.R.string.cancel).apply {
            background = box(cream, 10, border)
            setOnClickListener { sheet.dialog.dismiss() }
        }
        if (largeNarrow) {
            sheet.footer.orientation = LinearLayout.VERTICAL
            sheet.footer.stack(cancel)
            sheet.footer.stack(confirm, 6)
        } else {
            sheet.footer.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f))
            sheet.footer.addView(confirm, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
        }
        confirm.isEnabled = false
        confirm.background = box(border, 10)
        confirm.setTextColor(secondary)
        choices.setOnCheckedChangeListener { _, _ ->
            confirm.isEnabled = true
            confirm.background = box(orange, 10)
            confirm.setTextColor(Color.WHITE)
        }
        confirm.setOnClickListener {
            val selected = choices.findViewById<RadioButton>(choices.checkedRadioButtonId)
            sheet.dialog.dismiss()
            submit(selected.tag as Int)
        }
        sheet.dialog.setOnDismissListener { onReturn() }
        sheet.open()
    }
}
