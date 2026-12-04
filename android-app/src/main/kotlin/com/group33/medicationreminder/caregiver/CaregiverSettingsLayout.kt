package com.group33.medicationreminder.caregiver

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import com.group33.medicationreminder.R
import com.group33.medicationreminder.databinding.ActivityCaregiverHomeBinding

/** Presents settings pages without changing the actions or state owned by their original views. */
internal class CaregiverSettingsLayout(
    private val binding: ActivityCaregiverHomeBinding,
    private val selectElder: (Int) -> Unit,
) {
    private val context = binding.root.context
    private val scrollContent = binding.caregiverScroll.getChildAt(0) as LinearLayout
    private val originalScrollParams = scrollContent.layoutParams
    private val pagePadding = context.resources.getDimensionPixelSize(R.dimen.group33_screen_padding)
    private val maximumWidth = context.resources.getDimensionPixelSize(R.dimen.c1_settings_max_width)
    private val elderList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val elderSection: CaregiverSettingsSection
    private var settings = false
    private var detail: Detail? = null
    private var elders: ElderListState? = null

    private data class Detail(
        val view: View,
        val parent: ViewGroup,
        val index: Int,
        val params: ViewGroup.LayoutParams,
        val screen: NestedScrollView,
        val focusReturn: View?,
    )

    private data class ElderListState(
        val names: List<String>,
        val selected: Int?,
        val enabled: Boolean,
        val emptyMessage: Int,
    )

    init {
        scrollContent.addView(elderList, scrollContent.indexOfChild(binding.c1SettingsProfile) + 1)
        elderSection = CaregiverSettingsSection(
            scrollContent, elderList, R.string.c1_settings_choose_elder,
            R.drawable.ic_c1_account, R.id.c1_settings_choose_elder_row, ::open,
        )
        binding.caregiverScroll.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (settings && right - left != oldRight - oldLeft) fitWidth()
        }
    }

    fun show(isSettings: Boolean) {
        settings = isSettings
        if (!settings) closeDetail()
        elderSection.show(settings)
        binding.c1LanguageCard.isVisible = settings
        if (settings) {
            binding.root.findViewById<LinearLayout>(R.id.c1_settings_care_group)?.let(elderSection::moveTo)
            fitWidth()
            binding.pageContainer.setCardBackgroundColor(Color.TRANSPARENT)
            binding.pageContainer.getChildAt(0).setPadding(0, 0, 0, 0)
        } else if (scrollContent.layoutParams !== originalScrollParams) {
            scrollContent.layoutParams = originalScrollParams
        }
    }

    fun updateElders(names: List<String>, selected: Int?, enabled: Boolean, emptyMessage: Int) {
        val state = ElderListState(names, selected, enabled, emptyMessage)
        if (elders == state) return
        elders = state
        elderList.removeAllViews()
        if (names.isEmpty()) {
            elderList.addView(TextView(context).apply {
                setText(emptyMessage)
                setTextAppearance(R.style.TextAppearance_Group33_Body)
            })
        }
        names.forEachIndexed { index, name ->
            elderList.addView(MaterialButton(context).apply {
                text = if (index == selected) context.getString(R.string.c1_settings_current_selection, name) else name
                CaregiverSettingsPresentation.action(this)
                isEnabled = enabled
                setOnClickListener { selectElder(index) }
            }, LinearLayout.LayoutParams(-1, -2))
        }
    }

    fun open(title: Int, view: View, focusReturn: View) {
        if (!settings || detail != null) return
        val parent = view.parent as? ViewGroup ?: return
        val index = parent.indexOfChild(view)
        val params = view.layoutParams
        parent.removeView(view)
        view.isVisible = true
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pagePadding, pagePadding, pagePadding, pagePadding)
            addView(MaterialButton(context).apply {
                id = R.id.c1_settings_back
                setText(R.string.login_back_to_methods)
                CaregiverSettingsPresentation.action(this)
                icon = context.getDrawable(R.drawable.ic_photo_inbox_back)
                iconPadding = pagePadding / 3
                setOnClickListener { closeDetail() }
            }, LinearLayout.LayoutParams(-2, -2))
            addView(TextView(context).apply {
                setText(title)
                setTextAppearance(R.style.TextAppearance_Group33_Title)
                ViewCompat.setAccessibilityHeading(this, true)
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = pagePadding / 2 })
            addView(view, LinearLayout.LayoutParams(-1, -2))
        }
        val screen = NestedScrollView(context).apply {
            setBackgroundColor(context.getColor(R.color.group33_background))
            addView(body, FrameLayout.LayoutParams(minOf(binding.caregiverScroll.width, maximumWidth),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
        detail = Detail(view, parent, index, params, screen, focusReturn)
        binding.caregiverScroll.isVisible = false
        (binding.caregiverScroll.parent as ViewGroup).addView(screen, FrameLayout.LayoutParams(-1, -1))
        ViewCompat.setAccessibilityPaneTitle(screen, context.getString(title))
    }

    fun closeDetail(): Boolean {
        val current = detail ?: return false
        ViewCompat.getWindowInsetsController(current.screen)?.hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        current.view.clearFocus()
        (current.view.parent as ViewGroup).removeView(current.view)
        current.view.isVisible = false
        current.parent.addView(current.view, current.index, current.params)
        (current.screen.parent as ViewGroup).removeView(current.screen)
        detail = null
        binding.caregiverScroll.isVisible = true
        if (settings) current.focusReturn?.requestFocus()
        return true
    }

    private fun fitWidth() {
        val available = binding.caregiverScroll.width
        if (available <= 0) return
        val width = minOf(available, maximumWidth)
        if (scrollContent.layoutParams.width != width) {
            scrollContent.layoutParams = FrameLayout.LayoutParams(width,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        }
    }
}
