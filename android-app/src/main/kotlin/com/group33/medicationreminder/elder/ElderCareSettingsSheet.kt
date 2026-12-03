package com.group33.medicationreminder.elder

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.group33.medicationreminder.R
import com.group33.medicationreminder.caregiver.CaregiverSettingsPresentation

/** Owns navigation and layout only. The host keeps every original command and state-bound view. */
internal class ElderCareSettingsSheet(
    private val activity: AppCompatActivity,
    home: LinearLayout,
    identity: TextView,
    status: TextView,
    controls: LinearLayout,
    pairing: LinearLayout,
    requests: LinearLayout,
    relationships: LinearLayout,
) {
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()
    private val dialog = BottomSheetDialog(activity)
    private lateinit var content: LinearLayout
    private val connectionPage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val accountPage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = NestedScrollView(activity).apply { isFillViewport = false }
    private val title = TextView(activity).apply {
        textSize = 20f
        gravity = Gravity.CENTER
        setTextColor(activity.getColor(R.color.group33_text_primary))
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        ViewCompat.setAccessibilityHeading(this, true)
    }
    private val accountLink = MaterialButton(activity).apply {
        setText(R.string.c1_account_relationships)
        CaregiverSettingsPresentation.action(this)
        textSize = 18f
        icon = activity.getDrawable(R.drawable.ic_c1_account)
        minHeight = dp(64)
        setOnClickListener { showPage(account = true) }
    }
    val entry = MaterialButton(activity).apply {
        setText(R.string.c1_care_settings)
        CaregiverSettingsPresentation.action(this)
        textSize = 18f
        minHeight = dp(64)
        icon = activity.getDrawable(R.drawable.ic_c1_link)
        setOnClickListener { open() }
        home.addView(this, 0, LinearLayout.LayoutParams(-1, -2))
    }

    init {
        fun move(view: View, parent: LinearLayout) {
            (view.parent as? ViewGroup)?.removeView(view)
            parent.addView(view, LinearLayout.LayoutParams(-1, -2))
        }
        // Requests precede code generation: an incoming consent decision stays easy to find.
        move(status, connectionPage)
        move(requests, connectionPage)
        move(controls, connectionPage)
        move(pairing, connectionPage)
        move(identity, accountPage)
        move(relationships, accountPage)
        identity.textSize = 18f
        status.textSize = 16f
        status.gravity = Gravity.CENTER
        status.setTextColor(activity.getColor(R.color.group33_text_secondary))
        pairing.background = null
        pairing.setPadding(0, dp(8), 0, dp(16))
        // The sheet title already identifies this section; avoid a repeated oversized heading.
        (pairing.getChildAt(0) as? TextView)?.isVisible = false
        val pages = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(24))
            addView(connectionPage)
            addView(accountLink, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
            addView(accountPage)
        }
        scroll.addView(pages)
        content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(activity.getColor(R.color.group33_background))
                cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f)
            }
        }
        val header = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(12), dp(12), dp(8))
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(androidx.appcompat.widget.AppCompatImageButton(activity).apply {
                setImageResource(R.drawable.ic_plan_card_close)
                imageTintList = android.content.res.ColorStateList.valueOf(activity.getColor(R.color.group33_action))
                setBackgroundResource(android.R.drawable.list_selector_background)
                contentDescription = activity.getString(R.string.c1_close_panel)
                setOnClickListener { dialog.dismiss() }
            }, LinearLayout.LayoutParams(dp(56), dp(64)))
        }
        content.addView(header)
        content.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        dialog.setContentView(content)
        dialog.setOnShowListener {
            resize()
            dialog.behavior.apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }
        showPage(account = false)
    }

    private fun showPage(account: Boolean) {
        title.setText(if (account) R.string.c1_account_relationships else R.string.c1_elder_pairing_title)
        accountPage.isVisible = account
        connectionPage.isVisible = !account
        accountLink.setText(if (account) R.string.c1_back_to_connection else R.string.c1_account_relationships)
        accountLink.setOnClickListener { showPage(!account) }
        scroll.scrollTo(0, 0)
        title.post { title.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) }
        scroll.post { resize() }
    }

    fun update(hasRequests: Boolean) {
        entry.setText(if (hasRequests) R.string.c1_care_settings_pending else R.string.c1_care_settings)
        if (dialog.isShowing) scroll.post { resize() }
    }

    private fun resize() {
        if (!dialog.isShowing) return
        val width = minOf(activity.resources.displayMetrics.widthPixels, dp(520))
        val maxHeight = (activity.resources.displayMetrics.heightPixels * .9).toInt()
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST))
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.apply {
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams.height = content.measuredHeight.coerceAtMost(maxHeight)
            layoutParams.width = width
            // BottomSheetBehavior supplies the vertical offset; bottom gravity would apply it twice.
            (layoutParams as? androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams)?.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            requestLayout()
        }
    }

    fun open() { showPage(account = false); dialog.show() }
    fun dismiss() = dialog.dismiss()
}
