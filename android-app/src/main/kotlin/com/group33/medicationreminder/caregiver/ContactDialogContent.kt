package com.group33.medicationreminder.caregiver

import android.content.Context
import android.content.res.ColorStateList
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import com.group33.medicationreminder.R

/** Scrollable production counterpart of C3's contact preview, using shared brand tokens. */
internal class ContactDialogContent(private val context: Context) {
    private val inset = context.resources.getDimensionPixelSize(R.dimen.c1_settings_inset)
    val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(inset, inset, inset, inset)
        setBackgroundColor(ContextCompat.getColor(context, R.color.group33_background))
    }
    val view = ScrollView(context).apply { addView(column) }

    fun heading(value: String) {
        column.addView(TextView(context).apply {
            text = value
            setTextAppearance(R.style.TextAppearance_Group33_C1_Section)
            setPadding(0, 0, 0, inset)
            ViewCompat.setAccessibilityHeading(this, true)
        })
    }

    fun action(label: Int, primary: Boolean = false, perform: () -> Unit): MaterialButton =
        MaterialButton(context, null, if (primary) com.google.android.material.R.attr.materialButtonStyle
            else com.google.android.material.R.attr.borderlessButtonStyle).apply {
            setText(label)
            isAllCaps = false
            minHeight = context.resources.getDimensionPixelSize(R.dimen.group33_touch_min_height)
            setOnClickListener { perform() }
            column.addView(this, LinearLayout.LayoutParams(-2, -2).apply {
                gravity = android.view.Gravity.END
                topMargin = inset
            })
        }

    fun medication(label: String) {
        column.addView(TextView(context).apply {
            text = label
            setTextAppearance(R.style.TextAppearance_Group33_Body)
            setTextColor(ContextCompat.getColor(context, R.color.group33_text_primary))
            setPadding(0, 0, 0, inset)
            ViewCompat.setScreenReaderFocusable(this, true)
        })
    }

    fun request(label: String, select: () -> Unit) {
        if (column.childCount > 0) column.addView(android.view.View(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.group33_outline_subtle))
        }, LinearLayout.LayoutParams(-1, context.resources.displayMetrics.density.toInt().coerceAtLeast(1)))
        column.addView(MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = label
            isAllCaps = false
            gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            minHeight = context.resources.getDimensionPixelSize(R.dimen.group33_touch_min_height)
            setPadding(inset, inset, inset, inset)
            setTextColor(ContextCompat.getColor(context, R.color.group33_text_primary))
            icon = ContextCompat.getDrawable(context, R.drawable.ic_c3_records_chevron)
            iconTint = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.group33_action))
            iconGravity = MaterialButton.ICON_GRAVITY_END
            setOnClickListener { select() }
        }, LinearLayout.LayoutParams(-1, -2))
    }
}
