package com.group33.medicationreminder.caregiver

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.group33.medicationreminder.R

/** Styling for existing C1 controls; command callbacks and availability stay with their host. */
internal object CaregiverSettingsPresentation {
    fun profile(host: android.view.ViewGroup, name: TextView) {
        val context = host.context
        val inset = host.resources.getDimensionPixelSize(R.dimen.c1_settings_inset)
        val avatarSize = host.resources.getDimensionPixelSize(R.dimen.group33_touch_min_height)
        val profile = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(inset, inset, inset, inset)
            background = GradientDrawable().apply {
                setColor(context.getColor(R.color.group33_surface_tonal))
                cornerRadius = host.resources.getDimension(R.dimen.c1_card_radius)
            }
        }
        profile.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_c1_account)
            setPadding(inset, inset, inset, inset)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(context.getColor(R.color.group33_navigation_selected))
            }
        }, LinearLayout.LayoutParams(avatarSize, avatarSize))
        val labels = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        profile.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = inset })
        name.setPadding(0, 0, 0, 0)
        name.setTextAppearance(R.style.TextAppearance_Group33_C1_Section)
        labels.addView(name, LinearLayout.LayoutParams(-1, -2))
        labels.addView(TextView(context).apply {
            setText(R.string.c1_settings_role_caregiver)
            setTextAppearance(R.style.TextAppearance_Group33_Supporting)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = inset / 4 })
        host.addView(profile)
    }

    fun panel(view: View) {
        val resources = view.resources
        val inset = resources.getDimensionPixelSize(R.dimen.c1_settings_inset)
        view.setPadding(0, inset, 0, inset)
        view.setBackgroundResource(R.drawable.c1_section_divider)
        (view.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.topMargin = resources.getDimensionPixelSize(R.dimen.c1_section_gap)
        }
    }

    fun identity(view: TextView, elder: Boolean = false) {
        panel(view)
        view.setTextAppearance(R.style.TextAppearance_Group33_C1_Section)
        ViewCompat.setAccessibilityHeading(view, true)
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_c1_account, 0, 0, 0)
        view.compoundDrawablePadding = view.resources.getDimensionPixelSize(R.dimen.c1_settings_inset)
        if (elder) view.setTextAppearance(R.style.TextAppearance_Group33_C1_ElderSection)
    }

    fun controls(group: LinearLayout) {
        panel(group)
        val title = TextView(group.context).apply {
            setText(R.string.c1_app_settings_title)
            setTextAppearance(R.style.TextAppearance_Group33_C1_Section)
            ViewCompat.setAccessibilityHeading(this, true)
        }
        group.addView(title, 0)
        for (index in 0 until group.childCount) {
            val button = group.getChildAt(index) as? MaterialButton ?: continue
            // Style the shared settings row without changing C2's text or time-zone action.
            action(button)
            button.icon = group.context.getDrawable(when (button.text) {
                group.context.getString(R.string.chain_refresh) -> R.drawable.ic_c1_refresh
                group.context.getString(R.string.chain_recover) -> R.drawable.ic_c1_info
                else -> R.drawable.ic_dose_time
            })
        }
    }

    fun relationships(group: LinearLayout, elder: Boolean = false) {
        panel(group)
        val heading = TextView(group.context).apply {
            val hasRelationship = (0 until group.childCount).any { index ->
                (group.getChildAt(index) as? MaterialButton)?.text == group.context.getString(R.string.chain_revoke)
            }
            setText(if (elder && !hasRelationship) R.string.c1_account_title else R.string.c1_relationships_title)
            setTextAppearance(R.style.TextAppearance_Group33_C1_Section)
            ViewCompat.setAccessibilityHeading(this, true)
            if (elder) textSize = 20f
        }
        group.addView(heading, 0)
        for (index in 1 until group.childCount) {
            val child = group.getChildAt(index)
            if (child is MaterialButton) {
                action(child, destructive = true)
                if (elder) {
                    child.minHeight = group.resources.getDimensionPixelSize(R.dimen.group33_action_min_height)
                    child.minimumHeight = child.minHeight
                    child.textSize = 18f
                }
                child.icon = group.context.getDrawable(if (child.text == group.context.getString(R.string.chain_logout))
                    R.drawable.ic_c1_logout else R.drawable.ic_c1_link)
            }
            else if (child is TextView) child.setTextAppearance(if (elder)
                R.style.TextAppearance_Group33_Body else R.style.TextAppearance_Group33_C1_Body)
        }
    }

    fun action(button: MaterialButton, destructive: Boolean = false) {
        val context = button.context
        button.setTextAppearance(R.style.TextAppearance_Group33_C1_Body)
        val foreground = if (destructive)
            MaterialColors.getColor(button, androidx.appcompat.R.attr.colorError)
        else context.getColor(R.color.group33_action)
        val disabled = context.getColor(R.color.group33_text_secondary)
        val states = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
        button.setTextColor(ColorStateList(states, intArrayOf(disabled, foreground)))
        button.backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
        button.iconTint = ColorStateList(states, intArrayOf(disabled, foreground))
        button.strokeColor = ColorStateList(states, intArrayOf(disabled, foreground))
        button.strokeWidth = 0
        button.cornerRadius = button.resources.getDimensionPixelSize(R.dimen.c1_button_radius)
        button.isAllCaps = false
        button.setSingleLine(false)
        button.maxLines = 4
        button.gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
        button.minHeight = button.resources.getDimensionPixelSize(R.dimen.group33_touch_min_height)
        button.minimumHeight = button.minHeight
        button.setPaddingRelative(0, button.paddingTop, 0, button.paddingBottom)
    }

    fun status(view: TextView) {
        view.setTextAppearance(R.style.TextAppearance_Group33_C1_Body)
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_c1_info, 0, 0, 0)
        view.compoundDrawablePadding = view.resources.getDimensionPixelSize(R.dimen.c1_settings_inset)
    }

    fun elderPairing(group: LinearLayout, code: TextView) {
        panel(group)
        val title = TextView(group.context).apply {
            setText(R.string.c1_elder_pairing_title)
            setTextAppearance(R.style.TextAppearance_Group33_C1_ElderSection)
            ViewCompat.setAccessibilityHeading(this, true)
        }
        group.addView(title, 0)
        code.setTextAppearance(R.style.TextAppearance_Group33_C1_ElderSection)
        code.typeface = android.graphics.Typeface.MONOSPACE
        code.gravity = android.view.Gravity.CENTER
        code.setBackgroundResource(R.drawable.c1_login_notice)
        val codePadding = group.resources.getDimensionPixelSize(R.dimen.c1_settings_inset)
        code.setPadding(0, codePadding, 0, codePadding)
        group.removeView(code)
        group.addView(code, 1, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = codePadding
        })
        for (index in 0 until group.childCount) {
            (group.getChildAt(index) as? MaterialButton)?.let { button ->
                button.cornerRadius = group.resources.getDimensionPixelSize(R.dimen.c1_button_radius)
                button.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL }
                button.minWidth = group.resources.getDimensionPixelSize(R.dimen.c1_action_min_width)
                button.maxWidth = group.resources.getDimensionPixelSize(R.dimen.c1_action_max_width)
                button.setTextAppearance(R.style.TextAppearance_Group33_Body)
                button.setTextColor(group.context.getColor(R.color.group33_surface))
            }
        }
    }

    fun elderRequests(group: LinearLayout) {
        if (group.childCount == 0) {
            group.background = null
            group.setPadding(0, 0, 0, 0)
            (group.layoutParams as? LinearLayout.LayoutParams)?.topMargin = 0
            return
        }
        panel(group)
        for (index in 0 until group.childCount) {
            val child = group.getChildAt(index)
            if (child is TextView) child.textSize = 18f
            if (child is MaterialButton) {
                val reject = child.text == group.context.getString(R.string.chain_reject)
                if (reject) action(child)
                child.minHeight = group.resources.getDimensionPixelSize(R.dimen.group33_action_min_height)
                child.minimumHeight = child.minHeight
                child.setTextAppearance(R.style.TextAppearance_Group33_Body)
                child.setTextColor(group.context.getColor(if (reject) R.color.group33_action else R.color.group33_surface))
                child.cornerRadius = group.resources.getDimensionPixelSize(R.dimen.c1_button_radius)
            }
        }
    }
}
