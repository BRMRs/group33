package com.group33.medicationreminder.caregiver

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import com.google.android.material.button.MaterialButton
import com.group33.medicationreminder.R

/** A settings entry whose detail view is mounted by the settings page host. */
internal class CaregiverSettingsSection(
    parent: LinearLayout,
    private val content: View,
    @StringRes private val title: Int,
    @DrawableRes leadingIcon: Int,
    rowId: Int = View.NO_ID,
    private val open: (Int, View, View) -> Unit,
) {
    private val context = parent.context
    private val icon = context.getDrawable(leadingIcon)?.mutate()?.apply {
        setTint(context.getColor(R.color.group33_action))
    }
    private val container = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isVisible = false
    }
    private val row = MaterialButton(context).apply {
        id = rowId
        setText(title)
        CaregiverSettingsPresentation.action(this)
        textSize = 18f
        minHeight = resources.getDimensionPixelSize(R.dimen.group33_action_min_height)
        minimumHeight = minHeight
        setTextColor(context.getColor(R.color.group33_text_primary))
        compoundDrawablePadding = resources.getDimensionPixelSize(R.dimen.group33_spacing_medium)
        val inset = resources.getDimensionPixelSize(R.dimen.c1_settings_inset)
        setPaddingRelative(inset, paddingTop, inset, paddingBottom)
        val arrow = context.getDrawable(R.drawable.ic_photo_inbox_open)?.mutate()
        arrow?.setTint(context.getColor(R.color.group33_action))
        setCompoundDrawablesRelativeWithIntrinsicBounds(this@CaregiverSettingsSection.icon, null, arrow, null)
        setOnClickListener { open(title, content, this) }
    }

    init {
        val index = parent.indexOfChild(content)
        require(index >= 0)
        parent.removeView(content)
        parent.addView(container, index, LinearLayout.LayoutParams(-1, -2))
        container.addView(row, LinearLayout.LayoutParams(-1, -2))
        container.addView(content, LinearLayout.LayoutParams(-1, -2))
        content.isVisible = false
    }

    fun show(visible: Boolean) {
        container.isVisible = visible
    }

    fun moveTo(parent: LinearLayout) {
        if (container.parent === parent) return
        (container.parent as ViewGroup).removeView(container)
        parent.addView(container, 0, LinearLayout.LayoutParams(-1, -2))
    }
}
