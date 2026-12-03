package com.group33.medicationreminder

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.ConfigurationCompat
import androidx.core.view.ViewCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.radiobutton.MaterialRadioButton
import com.group33.medicationreminder.core.data.contract.LanguageChoice
import com.group33.medicationreminder.core.data.contract.Outcome
import kotlinx.coroutines.launch

internal fun AppCompatActivity.bindLanguagePicker(anchor: MaterialButton, alignment: Int = Gravity.START) {
    val language = ConfigurationCompat.getLocales(resources.configuration)[0]?.language.orEmpty()
    val other = nextLanguageChoice(language)
    val current = if (other == LanguageChoice.ENGLISH) LanguageChoice.SIMPLIFIED_CHINESE else LanguageChoice.ENGLISH
    anchor.setText(if (current == LanguageChoice.ENGLISH) R.string.language_english else R.string.language_chinese)
    anchor.contentDescription = getString(R.string.c1_settings_language_current, anchor.text)
    val arrow = getDrawable(R.drawable.ic_c1_language_dropdown)
    anchor.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, arrow, null)
    anchor.setOnClickListener {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val surface = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(getColor(R.color.group33_surface_warm))
            setStroke(dp(1), getColor(R.color.group33_outline_subtle))
        }
        val options = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        ViewCompat.setAccessibilityPaneTitle(options, getString(R.string.c1_language_title))
        val popup = PopupWindow(options, dp(184), ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(surface)
            elevation = dp(8).toFloat()
            isOutsideTouchable = true
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        }

        listOf(current, other).forEach { choice ->
            val selected = choice == current
            val option = MaterialRadioButton(this).apply {
                setText(if (choice == LanguageChoice.ENGLISH) R.string.language_english else R.string.c1_settings_chinese_option)
                setTextAppearance(R.style.TextAppearance_Group33_Body)
                setTextColor(getColor(R.color.group33_text_primary))
                minHeight = dp(52)
                setPaddingRelative(dp(8), dp(4), dp(8), dp(4))
                buttonTintList = ColorStateList.valueOf(getColor(R.color.group33_action))
                isChecked = selected
                if (selected) {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        setColor(getColor(R.color.group33_surface_tonal))
                    }
                }
                setOnClickListener {
                    popup.dismiss()
                    if (!selected) savePickerLanguage(anchor, choice)
                }
            }
            options.addView(option, LinearLayout.LayoutParams(-1, -2))
        }
        popup.showAsDropDown(anchor, 0, dp(6), alignment)
    }
}

private fun AppCompatActivity.savePickerLanguage(anchor: View, choice: LanguageChoice) {
    anchor.isEnabled = false
    lifecycleScope.launch {
        val settings = (application as Group33Application).languageSettings
        when (settings.setChoice(choice)) {
            is Outcome.Success -> Group33Application.applyLanguage(choice, this@savePickerLanguage)
            is Outcome.Failure -> {
                anchor.isEnabled = true
                Toast.makeText(this@savePickerLanguage, R.string.language_save_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
}
