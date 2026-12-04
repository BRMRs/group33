package com.group33.medicationreminder.caregiver.plan

import android.content.Context
import android.graphics.Color
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.content.res.ColorStateList
import android.text.InputType
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.os.ConfigurationCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.group33.medicationreminder.R
import com.group33.medicationreminder.core.data.contract.CacheState
import com.group33.medicationreminder.core.data.contract.OnlineCommandState
import com.group33.medicationreminder.core.data.contract.RepositoryError
import com.group33.shared.contract.MedicationPhotoView
import com.group33.shared.contract.TimeZoneAcknowledgement
import kotlinx.coroutines.*
import java.math.BigDecimal
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Unregistered component. A trusted host owns access, decoding and scope-bound ViewModels.
 * Bind a new pair of ViewModels for each account/Elder editor; call clear on access loss.
 * A bitmap is actual decoded content, not a PhotoContent handle or authorization evidence.
 */
class PlanEditorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    private val clock: Clock = Clock.systemDefaultZone(),
) :
    ScrollView(context, attrs) {
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = androidx.core.content.ContextCompat.getColor(context, id)
    private fun surface(fill: Int, border: Int? = null) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(16).toFloat()
        border?.let { setStroke(dp(1), it) }
    }
    private fun label(parent: LinearLayout, size: Float = 16f) = TextView(context).apply {
        textSize = size; setTextColor(color(R.color.group33_text_primary))
        setLineSpacing(dp(3).toFloat(), 1f)
        parent.addView(this, LinearLayout.LayoutParams(-1, -2))
    }
    private val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        column.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }
    private val back = LayoutInflater.from(context).inflate(R.layout.caregiver_plan_editor_back, header, false).also {
        header.addView(it)
    }
    private val heading = label(header, 22f).apply {
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        setText(R.string.c2_editor_heading); setTypeface(typeface, Typeface.BOLD)
        androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
    }

    internal fun showBackTo(description: Int, onBack: () -> Unit) {
        back.contentDescription = context.getString(description)
        back.setOnClickListener { onBack() }
        back.isVisible = true
    }

    private fun section(title: Int, labelForId: Int = View.NO_ID, accented: Boolean = false): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = surface(color(R.color.group33_surface_card), color(R.color.group33_outline_subtle))
        column.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        label(this, 18f).apply {
            setText(title); setTypeface(typeface, Typeface.BOLD)
            labelFor = labelForId
            if (accented) {
                val marker = GradientDrawable().apply {
                    setColor(color(R.color.group33_action))
                    cornerRadius = dp(2).toFloat()
                    setBounds(0, 0, dp(4), dp(16))
                }
                setCompoundDrawablesRelative(marker, null, null, null)
                compoundDrawablePadding = dp(8)
            }
            setPadding(0, 0, 0, dp(12))
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }
    }

    private fun addFeedbackRow(parent: LinearLayout, icon: Int, title: Int, description: Int) {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            background = surface(color(R.color.group33_background))
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val spacing = if (parent.childCount > 1) dp(8) else 0
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = spacing })
        row.addView(ImageView(context).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(color(R.color.group33_action))
            background = surface(color(R.color.group33_navigation_selected)).apply {
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(10), dp(10), dp(10), dp(10))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
        val copy = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        label(copy, 16f).apply {
            setText(title)
            setTypeface(typeface, Typeface.BOLD)
        }
        label(copy, 14f).apply {
            setText(description)
            setTextColor(color(R.color.group33_text_secondary))
            setPadding(0, dp(2), 0, 0)
        }
    }

    private val photo = ImageView(context).apply {
        id = R.id.c2_editor_photo
        scaleType = ImageView.ScaleType.FIT_CENTER
        background = surface(color(R.color.group33_surface_card), color(R.color.group33_outline_subtle))
        clipToOutline = true
        setPadding(dp(8), dp(8), dp(8), dp(8))
        column.addView(this, LinearLayout.LayoutParams(-1, dp(164)).apply { bottomMargin = dp(12) })
    }
    private val viewed = CheckBox(context).apply {
        setText(R.string.c2_editor_photo_viewed); textSize = 16f
        setTextColor(color(R.color.group33_text_primary))
        buttonTintList = ColorStateList.valueOf(color(R.color.group33_action))
        minHeight = dp(48)

    }
    private val fields = linkedMapOf<PlanFormField, EditText>()
    private fun field(parent: LinearLayout, key: PlanFormField?, title: Int?, hint: Int? = null,
                      inlineLabel: Boolean = false, showLabel: Boolean = true): EditText {
        val fill = color(if (key == PlanFormField.NAME || key == PlanFormField.DOSAGE) R.color.group33_required_field_background
            else R.color.group33_background)
        val edit = EditText(context).apply {
            id = when (key) {
                PlanFormField.NAME -> R.id.c2_editor_name
                PlanFormField.DOSAGE -> R.id.c2_editor_pills
                PlanFormField.COURSE_DAYS -> R.id.c2_editor_course_days
                PlanFormField.DAILY_DOSES -> R.id.c2_editor_daily_doses
                PlanFormField.TIMES -> R.id.c2_editor_times
                PlanFormField.FREQUENCY -> R.id.c2_editor_frequency
                PlanFormField.START_DATE -> R.id.c2_editor_start_date
                PlanFormField.END_DATE -> R.id.c2_editor_end_date
                PlanFormField.TIME_ZONE -> R.id.c2_editor_zone
                null -> R.id.c2_editor_instructions
            }
            textSize = 16f; minHeight = dp(48); minimumHeight = dp(48)
            setTextColor(color(R.color.group33_text_primary))
            setHintTextColor(color(R.color.group33_text_secondary))
            background = surface(fill)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setOnFocusChangeListener { _, focused ->
                background = surface(fill, if (focused) color(R.color.group33_action) else null)
            }
        }
        if (title != null) {
            label(parent, 14f).apply {
                setText(title); labelFor = edit.id; setTypeface(typeface, Typeface.BOLD)
                isVisible = showLabel
                if (key == PlanFormField.DOSAGE) {
                    val requiredLabel = SpannableString("* ${context.getString(title)}")
                    val error = com.google.android.material.color.MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError)
                    requiredLabel.setSpan(ForegroundColorSpan(error), 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    text = requiredLabel
                }
                if (inlineLabel) layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    .apply { marginEnd = dp(8) }
                else setPadding(0, 0, 0, dp(6))
            }
        }
        hint?.let { edit.setHint(it) }
        parent.addView(edit, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        key?.let { fields[it] = edit }
        return edit
    }
    private data class DoseSetting(
        val field: EditText,
        val button: MaterialButton,
        val error: TextView,
        val title: Int,
        val format: Int,
        val empty: Int,
    )

    private val doseSettings = mutableListOf<DoseSetting>()
    private val medicationSection = section(R.string.c2_editor_section_medication, R.id.c2_editor_name)
    private val name = field(medicationSection, PlanFormField.NAME, title = null,
        hint = R.string.c2_editor_name_hint).apply { setSingleLine(true) }
    private val elder = label(medicationSection, 14f).apply {
        setTextColor(color(R.color.group33_text_secondary))
    }
    private val scheduleSection = section(R.string.c2_editor_section_schedule, accented = true)
    private val dailyDoses = doseSetting(scheduleSection, PlanFormField.DAILY_DOSES,
        R.string.c2_editor_dose_count_label, R.string.c2_ui_daily_value)
    private val separateUnitRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), 0, dp(4), 0)
        background = surface(color(R.color.group33_background))
        scheduleSection.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        label(this).apply {
            setText(R.string.c2_editor_unit_label)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        isVisible = false
    }
    private val times = field(scheduleSection, PlanFormField.TIMES, R.string.c2_plan_times, R.string.c2_editor_times_hint,
        showLabel = false).apply {
        keyListener = null; showSoftInputOnFocus = false; isCursorVisible = false
        visibility = View.GONE
    }
    private val timeRows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; scheduleSection.addView(this) }
    private val timeError = label(scheduleSection).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        isVisible = false
    }
    private val doseRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        setPadding(dp(8), dp(4), dp(8), dp(4))
        background = surface(color(R.color.group33_required_field_background))
        scheduleSection.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }
    private val pills = field(doseRow, PlanFormField.DOSAGE, R.string.c2_editor_pills_per_dose,
        R.string.c2_editor_amount_hint, inlineLabel = true).apply {
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        updateLayoutParams<LinearLayout.LayoutParams> {
            width = 0
            weight = 1.3f
            bottomMargin = 0
        }
    }
    private var doseUnit = PlanDoseUnit.PILL
    private var perTimeAmounts: MutableList<String>? = null
    private var unitMenu: PopupMenu? = null
    private val unitButton = MaterialButton(context).apply {
        minHeight = dp(48)
        maxWidth = dp(146)
        isAllCaps = false
        setTextColor(color(R.color.group33_action))
        backgroundTintList = ColorStateList.valueOf(color(R.color.group33_navigation_selected))
        setIconResource(R.drawable.ic_photo_inbox_open)
        iconGravity = MaterialButton.ICON_GRAVITY_TEXT_END
        iconTint = ColorStateList.valueOf(color(R.color.group33_action))
        iconSize = dp(14)
        doseRow.addView(this, LinearLayout.LayoutParams(-2, -2))
        setOnClickListener { openUnitMenu() }
    }
    private var cycle: PlanCycle? = null
    private var selectedWeekdays = ALL_PLAN_WEEKDAYS
    private val periodSection = section(R.string.c2_ui_period, accented = true)
    private val frequencyRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        orientation = if (resources.configuration.fontScale >= 1.3f) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        isBaselineAligned = false
        periodSection.addView(this, LinearLayout.LayoutParams(-1, -2))
    }
    private val frequencySummary = label(frequencyRow, 15f).apply {
        if (frequencyRow.orientation == LinearLayout.HORIZONTAL) layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(color(R.color.group33_text_primary))
    }
    private val frequency = MaterialButton(context).apply {
        id = R.id.c2_editor_frequency
        minHeight = dp(48)
        isAllCaps = false
        setText(R.string.c2_period_interval_settings)
        setTextColor(color(R.color.group33_action))
        backgroundTintList = ColorStateList.valueOf(color(R.color.group33_background))
        cornerRadius = dp(12)
        iconGravity = MaterialButton.ICON_GRAVITY_END
        setIconResource(R.drawable.ic_photo_inbox_open)
        iconTint = ColorStateList.valueOf(color(R.color.group33_action))
        iconSize = dp(14)
        frequencyRow.addView(this, LinearLayout.LayoutParams(-2, -2))
        setOnClickListener { openFrequency() }
    }
    private val weekdays = LinearLayout(context).apply {
        isBaselineAligned = false
        periodSection.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }
    private val weekdayTiles = run {
        val labels = resources.getStringArray(R.array.c2_period_weekdays)
        val locale = ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()
        ALL_PLAN_WEEKDAYS.mapIndexed { index, day ->
            val tile = FrameLayout(context)
            val control = CheckBox(context).apply {
                buttonDrawable = null
                text = labels[index]
                contentDescription = day.getDisplayName(TextStyle.FULL, locale)
                textSize = 14f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(6), 0, 0)
                val checked = intArrayOf(android.R.attr.state_checked)
                setTextColor(ColorStateList(arrayOf(checked, intArrayOf()),
                    intArrayOf(color(R.color.group33_action), color(R.color.group33_text_secondary))))
                background = RippleDrawable(
                    ColorStateList.valueOf(color(R.color.group33_outline_subtle)),
                    StateListDrawable().apply {
                        addState(checked, surface(color(R.color.group33_navigation_selected)))
                        addState(intArrayOf(), surface(color(R.color.group33_background), color(R.color.group33_outline_subtle)))
                    },
                    null,
                )
                setOnClickListener {
                    selectedWeekdays = if (isChecked) selectedWeekdays + day else selectedWeekdays - day
                    form?.updateInput(input())
                    renderFrequency()
                }
            }
            tile.addView(control, FrameLayout.LayoutParams(-1, -1))
            val badge = TextView(context).apply {
                text = "✓"
                textSize = 9f
                includeFontPadding = false
                gravity = Gravity.CENTER
                setTextColor(color(R.color.group33_surface))
                background = surface(color(R.color.group33_action))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            tile.addView(badge, FrameLayout.LayoutParams(dp(14), dp(14), Gravity.TOP or Gravity.END).apply {
                marginEnd = dp(3)
                topMargin = dp(3)
            })
            weekdays.addView(tile, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (index > 0) marginStart = dp(4) })
            WeekdayTile(day, control, badge)
        }
    }
    init {
        periodSection.addView(View(context).apply {
            setBackgroundColor(color(R.color.group33_outline_subtle))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(16); bottomMargin = dp(12) })
        label(periodSection, 15f).apply {
            setText(R.string.c2_period_dates)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.group33_text_secondary))
            setPadding(0, 0, 0, dp(8))
        }
    }
    private val dateFields = LinearLayout(context).apply {
        orientation = if (resources.configuration.fontScale >= 1.3f || resources.configuration.screenWidthDp < 360)
            LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        isBaselineAligned = false
        periodSection.addView(this, LinearLayout.LayoutParams(-1, -2))
    }
    private val start = dateField(PlanFormField.START_DATE, R.string.c2_plan_start_date,
        R.string.c2_editor_date_placeholder, optional = false)
    init {
        if (dateFields.orientation == LinearLayout.HORIZONTAL) label(dateFields, 16f).apply {
            text = "–"
            gravity = Gravity.CENTER
            setTextColor(color(R.color.group33_text_secondary))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(52)).apply { gravity = Gravity.BOTTOM; bottomMargin = dp(8) }
        }
    }
    private val end = dateField(PlanFormField.END_DATE, R.string.c2_plan_end_date,
        R.string.c2_period_end_empty, optional = true)
    private val days = doseSetting(periodSection, PlanFormField.COURSE_DAYS, R.string.c2_editor_course_days,
        R.string.c2_ui_days_value, R.string.c2_editor_no_end)
    init {
        section(R.string.c2_editor_section_feedback, accented = true).apply {
            addFeedbackRow(
                this, R.drawable.ic_plan_reminder, R.string.c2_editor_elder_reminder_title,
                R.string.c2_editor_elder_reminder,
            )
            addFeedbackRow(
                this, R.drawable.ic_navigation_records, R.string.c2_editor_caregiver_feedback_title,
                R.string.c2_editor_caregiver_feedback,
            )
        }
    }
    private val notesSection = section(R.string.c2_editor_section_notes)
    private val instructions = field(notesSection, null, R.string.c2_plan_instructions, R.string.c2_editor_notes_hint).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        gravity = Gravity.TOP or Gravity.START
        minLines = 2
    }
    private val status = label(column).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = surface(color(R.color.group33_navigation_selected))
    }
    private val photoConfirmation = viewed.also { column.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }) }
    private val action = Button(context).apply {
        minHeight = dp(56); textSize = 16f; isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(color(R.color.group33_surface), color(R.color.group33_text_secondary))))
        background = surface(color(R.color.group33_action))
        backgroundTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(color(R.color.group33_action), color(R.color.group33_navigation_selected)))
        column.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
    }
    private var binding: Job? = null
    private var operation: Job? = null
    private var form: PlanFormViewModel? = null
    private var save: PlanSaveViewModel? = null
    private var photoMetadata: MedicationPhotoView? = null
    private var caregiverZone: String? = null
    private var elderZone: String? = null
    private var executionZone = ""
    private var existingInput: PlanFormInput? = null
    private var displayedOriginalName: String? = null
    private var useDoseText = false
    private var rejectionReviewed = false
    private var updating = false
    private var generation = 0
    private var dateDialog: DatePickerDialog? = null
    private var timeDialog: TimePickerDialog? = null
    private var doseDialog: BottomSheetDialog? = null
    private var countDialog: AlertDialog? = null
    private var frequencyDialog: BottomSheetDialog? = null

    private fun doseSetting(parent: LinearLayout, key: PlanFormField, title: Int, format: Int,
                            empty: Int = R.string.c2_ui_choose_value): EditText {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            if (key == PlanFormField.DAILY_DOSES) {
                setPadding(dp(12), 0, dp(4), 0)
                background = surface(color(R.color.group33_background))
            }
            parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        val backing = field(row, key, title, inlineLabel = true).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val button = MaterialButton(context).apply {
            minHeight = dp(48)
            isAllCaps = false
            setTextColor(color(R.color.group33_action))
            if (key == PlanFormField.DAILY_DOSES) {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                setIconResource(R.drawable.ic_photo_inbox_open)
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_END
                iconTint = ColorStateList.valueOf(color(R.color.group33_text_secondary))
                iconSize = dp(16)
            } else {
                backgroundTintList = ColorStateList.valueOf(color(R.color.group33_navigation_selected))
            }
            row.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val error = label(parent, 14f).apply {
            setTextColor(com.google.android.material.color.MaterialColors.getColor(button, androidx.appcompat.R.attr.colorError))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        val setting = DoseSetting(backing, button, error, title, format, empty)
        doseSettings += setting
        button.setOnClickListener {
            if (key == PlanFormField.DAILY_DOSES) openCountDialog() else openDoseSetting(setting)
        }
        if (key == PlanFormField.DAILY_DOSES) {
            row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            row.setOnClickListener { openCountDialog() }
        }
        return backing
    }

    private fun dateField(key: PlanFormField, title: Int, hint: Int, optional: Boolean): EditText {
        val group = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            dateFields.addView(this, if (dateFields.orientation == LinearLayout.VERTICAL) LinearLayout.LayoutParams(-1, -2)
                else LinearLayout.LayoutParams(0, -2, 1f))
        }
        return field(group, key, title, hint).apply {
            gravity = Gravity.CENTER
            minHeight = dp(52)
            setTextColor(color(R.color.group33_action))
            calendarField(this, optional)
        }
    }

    private data class WeekdayTile(val day: DayOfWeek, val control: CheckBox, val badge: View)

    private fun renderFrequency() {
        val repeating = cycle
        val summary = when {
            repeating != null -> context.getString(R.string.c2_period_cycle_summary, repeating.onDays, repeating.offDays)
            selectedWeekdays == ALL_PLAN_WEEKDAYS -> context.getString(R.string.c2_period_every_day)
            selectedWeekdays.isEmpty() -> context.getString(R.string.c2_period_select_weekdays)
            else -> resources.getQuantityString(R.plurals.c2_period_weekly_count, selectedWeekdays.size, selectedWeekdays.size)
        }
        val text = context.getString(R.string.c2_period_frequency_summary, summary)
        frequencySummary.text = SpannableString(text).apply {
            if (text.endsWith(summary)) setSpan(ForegroundColorSpan(color(R.color.group33_action)),
                text.length - summary.length, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        weekdays.isVisible = cycle == null
        frequency.isEnabled = start.isEnabled
        weekdayTiles.forEach { (day, control, badge) ->
            control.isEnabled = frequency.isEnabled
            control.isChecked = day in selectedWeekdays
            badge.isVisible = control.isChecked
        }
    }

    private fun openFrequency() {
        if (!frequency.isEnabled || form == null || frequencyDialog?.isShowing == true) return
        val token = generation
        val dialog = planFrequencySheet(context, cycle) { selection ->
            if (token == generation && frequency.isEnabled) {
                cycle = selection
                selectedWeekdays = ALL_PLAN_WEEKDAYS
                form?.updateInput(input())
                renderFrequency()
            }
        }
        frequencyDialog = dialog
        dialog.setOnDismissListener { if (frequencyDialog === dialog) frequencyDialog = null }
        dialog.show()
    }

    private fun renderDoseSettings() {
        val different = perTimeAmounts != null
        val unitParent = if (different) separateUnitRow else doseRow
        if (unitButton.parent !== unitParent) {
            (unitButton.parent as ViewGroup).removeView(unitButton)
            unitParent.addView(unitButton, LinearLayout.LayoutParams(-2, -2))
        }
        separateUnitRow.isVisible = different
        if (useDoseText) separateUnitRow.isVisible = false
        doseRow.isVisible = !different
        unitButton.isVisible = !useDoseText
        val currentUnit = context.getString(doseUnit.labelResource())
        unitButton.text = if (different) currentUnit else context.getString(R.string.c2_editor_unit_current, currentUnit)
        unitButton.contentDescription = context.getString(R.string.c2_editor_select_unit, currentUnit)
        unitButton.isEnabled = pills.isEnabled
        doseSettings.forEach { setting ->
            val value = setting.field.text.toString()
            val format = if (setting.field === dailyDoses && different) R.string.c2_editor_different_count
                else setting.format
            setting.button.text = if (value.isEmpty()) context.getString(setting.empty) else context.getString(format, value)
            setting.button.contentDescription = context.getString(R.string.c2_ui_setting_label,
                context.getString(setting.title), setting.button.text)
            setting.button.isEnabled = setting.field.isEnabled
            setting.error.text = setting.field.error
            setting.error.visibility = if (setting.field.error == null) View.GONE else View.VISIBLE
        }
    }

    private fun openUnitMenu() {
        if (!pills.isEnabled || form == null) return
        val token = generation
        val popup = PopupMenu(context, unitButton, Gravity.END)
        PlanDoseUnit.entries.forEach { unit ->
            popup.menu.add(0, unit.ordinal, unit.ordinal, unit.labelResource())
        }
        popup.menu.setGroupCheckable(0, true, true)
        popup.menu.findItem(doseUnit.ordinal).isChecked = true
        popup.setOnMenuItemClickListener {
            if (token == generation && pills.isEnabled) {
                doseUnit = PlanDoseUnit.entries[it.itemId]
                form?.updateInput(input())
                renderDoseSettings()
            }
            true
        }
        popup.setOnDismissListener { if (unitMenu === popup) unitMenu = null }
        unitMenu = popup
        popup.show()
    }

    private fun openDoseSetting(setting: DoseSetting) {
        val backing = setting.field
        if (!backing.isEnabled || form == null) return
        doseDialog?.dismiss()
        val token = generation
        val dialog = BottomSheetDialog(context)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(24))
        }
        label(content, 22f).apply {
            setText(setting.title); setTypeface(typeface, Typeface.BOLD)
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }
        if (backing === days) label(content, 14f).apply {
            setText(R.string.c2_editor_course_days_hint)
            setPadding(0, dp(8), 0, 0)
        }
        val entry = EditText(context).apply {
            inputType = backing.inputType
            setHint(setting.title)
            setSingleLine(true)
            setText(backing.text)
            selectAll()
            minHeight = dp(56)
            content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        val buttons = LinearLayout(context).apply {
            gravity = Gravity.END
            content.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        buttons.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            setText(android.R.string.cancel); setOnClickListener { dialog.dismiss() }
            setTextColor(color(R.color.group33_action)); isAllCaps = false
        })
        buttons.addView(MaterialButton(context).apply {
            setText(R.string.c2_editor_confirm_date)
            setOnClickListener {
                if (generation == token && backing.isEnabled) backing.setText(entry.text.toString())
                dialog.dismiss()
            }
        })
        dialog.setContentView(content)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        doseDialog = dialog
        dialog.setOnDismissListener { if (doseDialog === dialog) doseDialog = null }
        entry.requestFocus()
        dialog.show()
    }

    private fun openCountDialog() {
        if (!dailyDoses.isEnabled || form == null || countDialog?.isShowing == true) return
        val token = generation
        val compactWidth = minOf(dp(408), resources.displayMetrics.widthPixels - dp(32))
        val stacked = compactWidth < dp(324) || resources.configuration.fontScale >= 1.3f
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(20))
            isFocusableInTouchMode = true
        }
        label(content, 20f).apply {
            setText(R.string.c2_editor_section_schedule)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }
        fun settingRow(title: Int, control: View, fieldId: Int = View.NO_ID) {
            LinearLayout(context).apply {
                orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isBaselineAligned = false
                label(this, 15f).apply {
                    setText(title)
                    setTextColor(color(R.color.group33_text_secondary))
                    labelFor = fieldId
                    if (!stacked) layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                addView(control, LinearLayout.LayoutParams(-2, -2).apply {
                    if (stacked) topMargin = dp(6) else marginStart = dp(10)
                })
                content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
            }
        }
        val stepper = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            background = surface(color(R.color.group33_background))
        }
        val count = EditText(context).apply {
            id = View.generateViewId()
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            gravity = Gravity.CENTER
            setHint(R.string.c2_editor_daily_doses)
            setHintTextColor(Color.TRANSPARENT)
            setText(dailyDoses.text)
            setTextColor(color(R.color.group33_text_primary))
            setTextSize(16f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, 0)
            background = null
        }
        val stepButtons = listOf(-1, 1).map { change ->
            val step = Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                text = if (change < 0) "−" else "+"
                textSize = 20f
                setPadding(0, 0, 0, 0)
                setTextColor(color(R.color.group33_action))
                contentDescription = context.getString(if (change < 0)
                    R.string.c2_editor_reduce_count else R.string.c2_editor_increase_count)
                setOnClickListener {
                    val value = count.text.toString().toLongOrNull() ?: 1L
                    count.setText((value.coerceIn(1L, 1440L) + change).coerceIn(1L, 1440L).toString())
                }
            }
            stepper.addView(step, LinearLayout.LayoutParams(dp(48), dp(48)))
            if (change < 0) stepper.addView(count, LinearLayout.LayoutParams(dp(52), dp(48)))
            step
        }
        settingRow(R.string.c2_editor_dose_count_label, stepper, count.id)
        val countError = label(content, 13f).apply {
            setText(R.string.c2_editor_invalid_daily_doses)
            setTextColor(com.google.android.material.color.MaterialColors.getColor(count, androidx.appcompat.R.attr.colorError))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            isVisible = false
        }
        fun updateStepButtons() {
            val value = count.text.toString().toIntOrNull()
            stepButtons[0].isEnabled = value != 1
            stepButtons[1].isEnabled = value != 1440
            stepButtons.forEach { it.alpha = if (it.isEnabled) 1f else 0.48f }
        }
        updateStepButtons()
        count.doAfterTextChanged {
            updateStepButtons()
            countError.isVisible = false
        }

        val sameId = View.generateViewId()
        val differentId = View.generateViewId()
        val mode = RadioGroup(context).apply {
            orientation = RadioGroup.HORIZONTAL
            listOf(sameId to R.string.c2_editor_dose_same, differentId to R.string.c2_editor_dose_different)
                .forEach { (buttonId, title) ->
                    addView(RadioButton(context).apply {
                        id = buttonId
                        buttonDrawable = null
                        setText(title)
                        setTextSize(14f)
                        setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        setPadding(dp(12), dp(8), dp(12), dp(8))
                        minHeight = dp(48)
                        minWidth = dp(68)
                        val checked = intArrayOf(android.R.attr.state_checked)
                        val selected = surface(color(R.color.group33_navigation_selected)).apply {
                            cornerRadius = dp(10).toFloat()
                        }
                        val unselected = surface(color(R.color.group33_background)).apply {
                            cornerRadius = dp(10).toFloat()
                        }
                        setTextColor(ColorStateList(
                            arrayOf(checked, intArrayOf()),
                            intArrayOf(color(R.color.group33_action), color(R.color.group33_text_secondary)),
                        ))
                        background = RippleDrawable(
                            ColorStateList.valueOf(color(R.color.group33_outline_subtle)),
                            StateListDrawable().apply {
                                addState(checked, selected)
                                addState(intArrayOf(), unselected)
                            },
                            null,
                        )
                    }, RadioGroup.LayoutParams(-2, -2).apply { if (buttonId == differentId) marginStart = dp(6) })
                }
            check(if (perTimeAmounts == null) sameId else differentId)
        }
        settingRow(R.string.c2_editor_dose_mode, mode)
        val actions = LinearLayout(context).apply {
            isBaselineAligned = false
            content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
        }
        fun actionButton(buttonId: Int, title: Int, fill: Int, textColor: Int) = MaterialButton(context).apply {
            id = buttonId
            setText(title)
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(textColor))
            backgroundTintList = ColorStateList.valueOf(color(fill))
            cornerRadius = dp(12)
            minHeight = dp(50)
            actions.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (buttonId == R.id.c2_dose_count_confirm) marginStart = dp(10)
            })
        }
        val cancel = actionButton(R.id.c2_dose_count_cancel, android.R.string.cancel,
            R.color.group33_background, R.color.group33_text_secondary)
        val confirm = actionButton(R.id.c2_dose_count_confirm, android.R.string.ok,
            R.color.group33_action, R.color.group33_surface)
        val dialog = MaterialAlertDialogBuilder(context)
            .setBackground(surface(color(R.color.group33_surface)).apply { cornerRadius = dp(22).toFloat() })
            .setBackgroundInsetStart(0)
            .setBackgroundInsetEnd(0)
            .setBackgroundInsetTop(0)
            .setBackgroundInsetBottom(0)
            .setView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(content) })
            .create()
        countDialog = dialog
        dialog.setOnDismissListener { if (countDialog === dialog) countDialog = null }
        dialog.show()
        dialog.window?.setLayout(compactWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        content.requestFocus()
        cancel.setOnClickListener { dialog.dismiss() }
        confirm.setOnClickListener {
            if (generation != token || !dailyDoses.isEnabled) {
                dialog.dismiss()
                return@setOnClickListener
            }
            val requested = count.text.toString().toIntOrNull()
            if (requested == null || requested !in 1..1440) {
                countError.isVisible = true
                return@setOnClickListener
            }
            val current = input().localTimes
            val countChanged = requested != dailyDoses.text.toString().toIntOrNull()
            val updated = if (countChanged) defaultReminderTimes(requested) ?: current.take(requested)
                else current.ifEmpty { defaultReminderTimes(requested).orEmpty() }
            perTimeAmounts = if (mode.checkedRadioButtonId == differentId) {
                val previous = perTimeAmounts
                updated.mapIndexed { index, time ->
                    val previousIndex = if (current == updated) index else current.indexOf(time)
                    previous?.getOrNull(previousIndex).orEmpty()
                }.toMutableList()
            } else null
            updateSchedule(requested, updated)
            dialog.dismiss()
        }
    }

    private fun updateSchedule(count: Int, entries: List<String>) {
        updating = true
        try {
            dailyDoses.setText(count.toString())
            times.setText(entries.joinToString("\n"))
        } finally {
            updating = false
        }
        form?.updateInput(input())
        renderTimes()
        renderDoseSettings()
    }

    private fun changeReminderTimes(before: List<String>, after: List<String>) {
        val count = dailyDoses.text.toString().toIntOrNull() ?: 1
        val newCount = when {
            count == before.size -> after.size.coerceAtLeast(1)
            after.size > before.size -> count.coerceAtLeast(after.size)
            else -> count
        }
        updateSchedule(newCount, after)
    }

    private fun openTimePicker(index: Int?) {
        if (!times.isEnabled || form == null) return
        timeDialog?.dismiss()
        val token = generation
        val entries = input().localTimes
        val selected = index?.let { entries.getOrNull(it) }?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(8, 0)
        val dialog = TimePickerDialog(context, R.style.C2TimeDialog, { _, hour, minute ->
            if (token == generation && times.isEnabled && form != null) {
                val value = String.format(java.util.Locale.ROOT, "%02d:%02d", hour, minute)
                val updated = input().localTimes.toMutableList()
                if (index == null) {
                    updated.add(value)
                    perTimeAmounts?.add("")
                } else if (index in updated.indices) {
                    updated[index] = value
                }
                changeReminderTimes(entries, updated)
            }
        }, selected.hour, selected.minute, true)
        timeDialog = dialog
        dialog.setOnDismissListener { if (timeDialog === dialog) timeDialog = null }
        dialog.show()
        listOf(android.content.DialogInterface.BUTTON_POSITIVE, android.content.DialogInterface.BUTTON_NEGATIVE).forEach {
            dialog.getButton(it).apply {
                setTextColor(color(R.color.group33_action)); minHeight = dp(48)
                backgroundTintList = ColorStateList.valueOf(color(R.color.group33_surface))
                isAllCaps = false
            }
        }
    }

    private fun renderTimes() {
        timeRows.removeAllViews()
        val entries = input().localTimes
        val target = dailyDoses.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
        val pending = (target - entries.size).coerceAtLeast(0)
        val shownPending = pending.coerceAtMost(3)
        val different = perTimeAmounts != null
        val columns = when {
            different || resources.configuration.fontScale >= 1.3f -> 1
            resources.configuration.screenWidthDp >= 560 -> 3
            resources.configuration.screenWidthDp >= 360 -> 2
            else -> 1
        }
        val addIndex = entries.size + shownPending
        (0..addIndex).chunked(columns).forEach { indices ->
            val row = LinearLayout(context).apply { isBaselineAligned = false }
            indices.forEach { index ->
                val value = entries.getOrNull(index)
                val adding = index == addIndex
                val separateAmount = different && value != null
                val stacked = separateAmount && (resources.configuration.screenWidthDp < 380 ||
                    resources.configuration.fontScale >= 1.3f)
                val tile = LinearLayout(context).apply {
                    orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isBaselineAligned = false
                    background = when {
                        adding -> surface(color(R.color.group33_surface)).apply {
                            setStroke(dp(1), color(R.color.group33_action), dp(4).toFloat(), dp(3).toFloat())
                        }
                        value == null -> surface(color(R.color.group33_surface), color(R.color.group33_outline_subtle))
                        else -> surface(color(R.color.group33_background), color(R.color.group33_outline_subtle))
                    }
                    row.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply {
                        if (columns > 1) marginEnd = dp(6)
                        bottomMargin = dp(8)
                    })
                }
                val timeControls = if (separateAmount) LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    tile.addView(this, if (stacked) LinearLayout.LayoutParams(-1, -2)
                        else LinearLayout.LayoutParams(0, -2, 1f))
                } else tile
                timeControls.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                    text = if (adding) "+" else value ?: context.getString(R.string.c2_ui_time_pending)
                    textSize = if (adding) 26f else if (value == null) 14f else 17f
                    setTextColor(color(R.color.group33_action))
                    minHeight = dp(56)
                    setPadding(dp(3), 0, dp(3), 0)
                    isAllCaps = false; isEnabled = times.isEnabled
                    if (value != null) {
                        setTypeface(typeface, Typeface.BOLD)
                        setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_dose_time, 0, 0, 0)
                        compoundDrawableTintList = ColorStateList.valueOf(color(R.color.group33_action))
                        compoundDrawablePadding = dp(3)
                        gravity = if (separateAmount) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
                        if (separateAmount) setPadding(dp(12), 0, dp(4), 0)
                    }
                    contentDescription = when {
                        adding -> context.getString(R.string.c2_editor_add_time)
                        value == null -> context.getString(R.string.c2_ui_time_slot, index + 1)
                        else -> context.getString(R.string.c2_editor_edit_time, value)
                    }
                    setOnClickListener { openTimePicker(index.takeIf { value != null }) }
                }, if (separateAmount) LinearLayout.LayoutParams(-2, -2) else LinearLayout.LayoutParams(0, -2, 1f))
                if (value != null) timeControls.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                    text = "×"
                    textSize = 20f
                    minHeight = dp(48)
                    minWidth = dp(48)
                    minimumWidth = dp(48)
                    setPadding(0, 0, 0, 0)
                    isEnabled = times.isEnabled
                    setTextColor(color(R.color.group33_text_secondary))
                    contentDescription = context.getString(R.string.c2_editor_remove_named_time, value)
                    setOnClickListener {
                        if (times.isEnabled) {
                            perTimeAmounts?.removeAt(index)
                            changeReminderTimes(entries, entries.filterIndexed { i, _ -> i != index })
                        }
                    }
                }, LinearLayout.LayoutParams(-2, -2))
                if (separateAmount && value != null) addTimeAmountControls(tile, index, value)
            }
            repeat(columns - indices.size) { row.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f)) }
            timeRows.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        if (pending > shownPending) label(timeRows, 14f).apply {
            text = context.getString(R.string.c2_ui_times_remaining, pending - shownPending)
            setPadding(0, 0, 0, dp(8))
        }
    }

    private fun addTimeAmountControls(tile: LinearLayout, index: Int, time: String) {
        val controls = LinearLayout(context).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            tile.addView(this, LinearLayout.LayoutParams(-2, -2))
        }
        val amount = EditText(context).apply {
            inputType = if (useDoseText) InputType.TYPE_CLASS_TEXT else InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
            gravity = Gravity.CENTER
            setTextSize(16f)
            minHeight = dp(48)
            setHint(R.string.c2_editor_slot_empty)
            setText(perTimeAmounts?.getOrNull(index).orEmpty())
            contentDescription = context.getString(R.string.c2_editor_slot_amount, time)
            isEnabled = times.isEnabled
        }
        fun updateBackground() {
            val entered = if (useDoseText) amount.text.isNotBlank() else (parseDoseAmount(amount.text.toString())?.signum() ?: 0) > 0
            val fill = if (entered) R.color.group33_background else R.color.group33_required_field_background
            tile.background = surface(color(fill), color(R.color.group33_outline_subtle))
        }
        if (useDoseText) controls.addView(amount, LinearLayout.LayoutParams(dp(128), -2))
        else listOf(-1, 1).forEach { change ->
            controls.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                text = if (change < 0) "−" else "+"
                textSize = 20f
                contentDescription = context.getString(if (change < 0) R.string.c2_editor_slot_reduce
                    else R.string.c2_editor_slot_increase, time)
                setTextColor(color(R.color.group33_action))
                setPadding(0, 0, 0, 0)
                isEnabled = times.isEnabled
                setOnClickListener {
                    val value = parseDoseAmount(amount.text.toString()) ?: BigDecimal.ZERO
                    val updated = (value + BigDecimal.valueOf(change.toLong())).max(BigDecimal.ZERO)
                    amount.setText(updated.stripTrailingZeros().toPlainString())
                }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            if (change < 0) controls.addView(amount, LinearLayout.LayoutParams(dp(60), -2))
        }
        amount.doAfterTextChanged {
            perTimeAmounts?.set(index, it.toString())
            updateBackground()
            form?.updateInput(input())
        }
        updateBackground()
    }

    private fun calendarField(edit: EditText, optional: Boolean) {
        edit.keyListener = null
        edit.showSoftInputOnFocus = false
        edit.isCursorVisible = false
        edit.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.c2_calendar, 0)
        edit.compoundDrawablePadding = dp(12)
        edit.setOnClickListener {
            if (!edit.isEnabled) return@setOnClickListener
            dateDialog?.dismiss()
            val requestedGeneration = generation
            val selected = runCatching { LocalDate.parse(edit.text) }.getOrElse {
                runCatching { LocalDate.parse(start.text) }.getOrElse { LocalDate.now(clock) }
            }
            fun stillCurrent() = generation == requestedGeneration && edit.isEnabled && form != null
            val dialog = DatePickerDialog(context, R.style.C2CalendarDialog,
                { _, year, month, day ->
                    if (stillCurrent()) edit.setText(LocalDate.of(year, month + 1, day).toString())
                }, selected.year, selected.monthValue - 1, selected.dayOfMonth)
            dialog.setTitle(if (optional) R.string.c2_plan_end_date else R.string.c2_plan_start_date)
            if (optional) dialog.setButton(android.content.DialogInterface.BUTTON_NEUTRAL,
                context.getString(R.string.c2_editor_no_end)) { _, _ ->
                if (stillCurrent()) edit.setText("")
            }
            dialog.setOnDismissListener { if (dateDialog === dialog) dateDialog = null }
            dateDialog = dialog
            dialog.show()
            // Explicit contrast: platform dialog buttons can inherit unsuitable text styling.
            listOf(android.content.DialogInterface.BUTTON_POSITIVE,
                android.content.DialogInterface.BUTTON_NEGATIVE,
                android.content.DialogInterface.BUTTON_NEUTRAL).forEach { which ->
                dialog.getButton(which)?.apply {
                    setTextColor(color(R.color.group33_action))
                    backgroundTintList = ColorStateList.valueOf(color(R.color.group33_surface))
                    minHeight = dp(48)
                    textSize = 16f
                    isAllCaps = false
                }
            }
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).apply {
                setText(R.string.c2_editor_confirm_date)
                setTextColor(color(R.color.group33_surface))
                backgroundTintList = null
                background = surface(color(R.color.group33_action))
            }
        }
    }

    init {
        column.setPadding(dp(12), dp(8), dp(12), dp(24))
        column.isFocusableInTouchMode = true
        column.descendantFocusability = android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
        setBackgroundColor(color(R.color.group33_background))
        addView(column)
        isFillViewport = true
        (fields.values + instructions).forEach { edit -> edit.doAfterTextChanged {
            if (!updating) {
                syncCourseDates(edit)
                form?.updateInput(input())
                if (edit === times || edit === dailyDoses) renderTimes()
            }
        } }
        clear()
        column.requestFocus()
    }

    private fun syncCourseDates(changed: EditText) {
        if (changed !== days && changed !== start && changed !== end) return
        val startDate = parsePlanDate(start.text.toString())
        updating = true
        try {
            if (changed === days || (changed === start && days.text.isNotBlank())) {
                end.setText(courseEndDate(startDate, days.text.toString())?.toString().orEmpty())
            } else {
                days.setText(courseDays(startDate, parsePlanDate(end.text.toString())))
            }
        } finally {
            updating = false
        }
    }

    /** decodedPhoto must match metadata and have been obtained by the trusted host. */
    fun bind(owner: LifecycleOwner, elderName: String, metadata: MedicationPhotoView?, decodedPhoto: Bitmap?,
             caregiverTimeZone: String?, elderTimeZone: String?,
             formModel: PlanFormViewModel, saveModel: PlanSaveViewModel, planTimeZone: String? = null,
             storedInput: PlanFormInput? = null,
             displayedStoredName: String? = null,
             onSaved: () -> Unit = {}) {
        clear()
        val boundGeneration = generation
        existingInput = storedInput
        useDoseText = storedInput != null && storedInput.dose == null
        heading.setText(if (storedInput == null) R.string.c2_editor_heading else R.string.c2_manage_plan_edit)
        photoConfirmation.isVisible = storedInput == null
        pills.inputType = if (useDoseText) InputType.TYPE_CLASS_TEXT else InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        form = formModel; save = saveModel
        caregiverZone = caregiverTimeZone; elderZone = elderTimeZone
        elder.text = context.getString(R.string.c2_editor_for_elder, elderName)
        photo.contentDescription = context.getString(R.string.c2_editor_photo_description, elderName)
        val usablePhoto = metadata != null && decodedPhoto != null && !decodedPhoto.isRecycled
        photoMetadata = metadata.takeIf { usablePhoto }
        photo.isVisible = usablePhoto
        if (usablePhoto) photo.setImageBitmap(decodedPhoto) else photo.setImageDrawable(null)
        viewed.isEnabled = usablePhoto
        val initial = formModel.state.value.input
        cycle = initial.cycle
        selectedWeekdays = initial.selectedWeekdays
        updating = true
        displayedOriginalName = displayedStoredName?.takeIf { storedInput?.displayName == initial.displayName }
        name.setText(displayedOriginalName ?: initial.displayName)
        days.setText(initial.dose?.days ?: courseDays(parsePlanDate(initial.startDate), parsePlanDate(initial.endDate)))
        dailyDoses.setText(initial.dose?.dailyDoses ?: initial.localTimes.size.takeIf { it > 0 }?.toString().orEmpty())
        pills.setText(if (useDoseText && initial.dosageByTime == null) initial.dosageText else initial.dose?.pillsPerDose.orEmpty())
        doseUnit = initial.dose?.unit ?: PlanDoseUnit.PILL
        perTimeAmounts = initial.dose?.perTimeAmounts?.let { amounts ->
            initial.localTimes.mapIndexed { index, _ -> amounts.getOrNull(index).orEmpty() }.toMutableList()
        }
        if (useDoseText && initial.dosageByTime != null)
            perTimeAmounts = initial.localTimes.map { initial.dosageByTime[it].orEmpty() }.toMutableList()
        instructions.setText(initial.instructions); times.setText(initial.localTimes.joinToString("\n"))
        start.setText(initial.startDate); end.setText(initial.endDate)
        executionZone = planTimeZone ?: initial.executionTimeZoneId.ifBlank {
            elderTimeZone?.takeIf { it in ZoneId.getAvailableZoneIds() } ?: DEFAULT_PLAN_TIME_ZONE
        }
        updating = false
        renderTimes()
        renderFrequency()
        post { if (generation == boundGeneration) scrollTo(0, 0) }
        action.setOnClickListener {
            if (operation?.isActive == true || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@setOnClickListener
            if (saveModel.state.value.status == PlanSaveStatus.REJECTED && !rejectionReviewed) {
                rejectionReviewed = true
                name.requestFocus()
                action.setText(R.string.c2_plan_save)
                return@setOnClickListener
            }
            when (presentation(saveModel.state.value).action) {
                PlanDisplayAction.CHECK_RESULT, PlanDisplayAction.REFRESH_CACHE ->
                    operation = owner.lifecycleScope.launch { saveModel.reconcile() }
                PlanDisplayAction.SAVE, PlanDisplayAction.RETRY_UNSENT, PlanDisplayAction.REVIEW_INPUT -> {
                    formModel.updateInput(input())
                    val valid = formModel.validate()
                    val errors = formModel.state.value.errors
                    if (!valid) {
                        if (PlanFormField.NAME in errors) name.requestFocus()
                        else if (PlanFormField.FREQUENCY in errors) {
                            val error = errors.getValue(PlanFormField.FREQUENCY)
                            Snackbar.make(this, errorResource(error), Snackbar.LENGTH_LONG).show()
                        }
                        else if (errors[PlanFormField.DOSAGE] == PlanFormError.INVALID_TIMED_DOSES) {
                            Snackbar.make(this, R.string.c2_editor_invalid_timed_dose, Snackbar.LENGTH_LONG).show()
                        } else if (PlanFormField.DOSAGE in errors) pills.requestFocus()
                        else if (PlanFormField.TIME_ZONE in errors) {
                            Snackbar.make(this, R.string.c2_editor_zone_required, Snackbar.LENGTH_LONG).show()
                        }
                        return@setOnClickListener
                    }
                    if (storedInput == null && (!viewed.isChecked || !photo.isShown || photoMetadata == null)) {
                        status.isVisible = true
                        status.setText(R.string.c2_plan_photo_required); return@setOnClickListener
                    }
                    submit(owner, saveModel)
                }
                PlanDisplayAction.NONE -> Unit
            }
        }
        binding = owner.lifecycleScope.launch {
            try {
                owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    launch { formModel.state.collect { state ->
                        fields.forEach { (key, edit) ->
                            edit.error = state.errors[key]?.takeUnless {
                                it == PlanFormError.INVALID_TIMED_DOSES
                            }?.let { error ->
                                context.getString(if (key == PlanFormField.NAME && error == PlanFormError.REQUIRED)
                                    R.string.c2_editor_name_required else errorResource(error))
                            }
                        }
                        renderDoseSettings()
                        val timeMessage = state.errors[PlanFormField.TIMES]?.let { context.getString(errorResource(it)) }
                        timeError.text = timeMessage
                        timeError.isVisible = timeMessage != null
                    } }
                    launch {
                        saveModel.state.collect { state ->
                            renderSave(state)
                            if (state.status == PlanSaveStatus.CONFIRMED && state.cacheState == CacheState.APPLIED) onSaved()
                        }
                    }
                }
            } finally {
                if (generation == boundGeneration) clear()
            }
        }
    }

    fun clear() {
        generation++
        dateDialog?.dismiss(); dateDialog = null
        timeDialog?.dismiss(); timeDialog = null
        doseDialog?.dismiss(); doseDialog = null
        countDialog?.dismiss(); countDialog = null
        frequencyDialog?.dismiss(); frequencyDialog = null
        unitMenu?.dismiss(); unitMenu = null
        rejectionReviewed = false
        form = null; save = null
        binding?.cancel(); binding = null
        operation?.cancel(); operation = null
        photoMetadata = null; caregiverZone = null; elderZone = null
        existingInput = null
        displayedOriginalName = null
        useDoseText = false
        executionZone = ""
        doseUnit = PlanDoseUnit.PILL
        perTimeAmounts = null
        cycle = null
        selectedWeekdays = ALL_PLAN_WEEKDAYS
        photo.setImageDrawable(null); photo.contentDescription = null
        photo.isVisible = false
        viewed.isChecked = false; viewed.isEnabled = false
        updating = true
        (fields.values + instructions).forEach { it.setText(""); it.error = null; it.isEnabled = false }
        updating = false
        renderTimes()
        timeError.text = null
        timeError.isVisible = false
        renderDoseSettings()
        renderFrequency()
        elder.text = ""
        status.isVisible = true
        status.setText(R.string.c2_editor_no_context)
        action.isEnabled = false; action.setText(R.string.c2_plan_save); action.setOnClickListener(null)
    }

    private fun input(): PlanFormInput {
        val localTimes = times.text.toString().split('\n').filter { it.isNotEmpty() }
        val original = existingInput
        val enteredName = name.text.toString()
        val savedName = original?.displayName?.takeIf { enteredName == displayedOriginalName } ?: enteredName
        if (useDoseText) {
            val timed = perTimeAmounts?.let { amounts -> localTimes.zip(amounts).toMap() }
            val dosage = if (timed == null) pills.text.toString() else original?.dosageText
                ?.takeIf { original.dosageByTime != null } ?: context.getString(R.string.c2_editor_timed_dose_summary)
            return PlanFormInput(savedName, dosage, instructions.text.toString(), localTimes,
                start.text.toString(), end.text.toString(), executionZone, cycle = cycle,
                selectedWeekdays = selectedWeekdays, dosageByTime = timed)
        }
        val dose = PlanDoseInput(days.text.toString(), dailyDoses.text.toString(), pills.text.toString(),
            doseUnit, perTimeAmounts?.toList())
        fun dosage(amount: String) = context.formatPlanDose(amount, dose.unit)
        val originalDose = original?.dose?.takeIf { it.unit == dose.unit }
        val originalTimedAmounts = originalDose?.perTimeAmounts?.let { original.localTimes.zip(it).toMap() }
        val timedDosage = dose.perTimeAmounts?.let { amounts ->
            localTimes.zip(amounts).mapNotNull { (time, amount) ->
                positiveDoseAmount(amount)?.let { normalized ->
                    val previous = original?.dosageByTime?.get(time)?.takeIf { originalTimedAmounts?.get(time) == normalized }
                    time to (previous ?: dosage(normalized))
                }
            }.toMap()
        }
        val dosageText = if (timedDosage != null) {
            original?.dosageText?.takeIf { original.dosageByTime != null } ?: context.getString(R.string.c2_editor_timed_dose_summary)
        } else dose.pillAmount()?.let { normalized ->
            original?.dosageText?.takeIf { originalDose?.pillAmount() == normalized } ?: dosage(normalized)
        }.orEmpty()
        return PlanFormInput(savedName, dosageText, instructions.text.toString(),
            localTimes, start.text.toString(), end.text.toString(),
            executionZone, dose, cycle, selectedWeekdays, timedDosage)
    }

    private fun submit(owner: LifecycleOwner, saveModel: PlanSaveViewModel) {
        val draft = input()
        val zone = draft.executionTimeZoneId
        val knownZones = ZoneId.getAvailableZoneIds()
        val caregiver = caregiverZone?.takeIf { it in knownZones }
        val elder = elderZone?.takeIf { it in knownZones }
        // Save accepts scheduling in the configured zone, including when device zones differ or are unknown.
        val ack = TimeZoneAcknowledgement(zone, caregiver != zone || elder != zone, caregiver, elder)
        operation = owner.lifecycleScope.launch { saveModel.save(draft, photoMetadata, ack) }
    }

    private fun renderSave(state: PlanSaveState) {
        val savePresentation = presentation(state)
        status.isVisible = state.status != PlanSaveStatus.IDLE || state.inputError != null
        status.text = context.getString(savePresentation.title) + "\n" + context.getString(savePresentation.description)
        action.text = if (state.status == PlanSaveStatus.REJECTED && rejectionReviewed) context.getString(R.string.c2_plan_save)
            else savePresentation.actionLabel?.let(context::getString) ?: context.getString(savePresentation.title)
        if (state.inputError != null) status.append("\n" + context.getString(when (state.inputError) {
            PlanSaveInputError.PHOTO_REQUIRED -> R.string.c2_plan_photo_required
            PlanSaveInputError.TIME_ZONE_CONFIRMATION_REQUIRED -> R.string.c2_editor_zone_required
            PlanSaveInputError.WRONG_ELDER -> R.string.c2_editor_no_context
            PlanSaveInputError.INVALID_FIELDS -> R.string.c2_plan_required_error
        }))
        val remoteFields = (state.error as? RepositoryError.Remote)?.error?.fieldErrors.orEmpty()
        if ((state.error as? RepositoryError.Remote)?.error?.code == "PLAN_VERSION_CONFLICT") {
            status.append("\n" + context.getString(R.string.c2_manage_plan_conflict))
        }
        if (remoteFields.any { it.field == "plan.recurrence" && it.code == "RECURRENCE_UNAVAILABLE" }) {
            status.append("\n" + context.getString(R.string.c2_period_recurrence_unavailable))
        }
        if (remoteFields.any { it.field == "plan.dosageByTime" && it.code == "TIMED_DOSES_UNAVAILABLE" }) {
            status.append("\n" + context.getString(R.string.c2_editor_timed_dose_unavailable))
        }
        action.isEnabled = savePresentation.action != PlanDisplayAction.NONE
        val editable = state.status in setOf(PlanSaveStatus.IDLE, PlanSaveStatus.NOT_SUBMITTED, PlanSaveStatus.REJECTED)
        (fields.values + instructions).forEach { it.isEnabled = editable }
        renderTimes()
        renderDoseSettings()
        renderFrequency()
        if (!editable) {
            timeDialog?.dismiss()
            doseDialog?.dismiss()
            countDialog?.dismiss()
            frequencyDialog?.dismiss()
            unitMenu?.dismiss()
        }
        viewed.isEnabled = editable && photoMetadata != null
    }

    private fun presentation(state: PlanSaveState): PlanSavePresentation = when (state.status) {
        PlanSaveStatus.IDLE -> PlanSavePresentations.editing()
        PlanSaveStatus.SUBMITTING -> PlanSavePresentations.submitting()
        else -> PlanSavePresentations.forCommand(OnlineCommandState.valueOf(state.status.name), state.cacheState)
    }

    private fun errorResource(error: PlanFormError) = when (error) {
        PlanFormError.REQUIRED -> R.string.c2_plan_required_error
        PlanFormError.INVALID_TIME -> R.string.c2_plan_time_error
        PlanFormError.DUPLICATE_TIME -> R.string.c2_plan_duplicate_time_error
        PlanFormError.INVALID_DATE -> R.string.c2_plan_date_error
        PlanFormError.END_BEFORE_START -> R.string.c2_plan_date_order_error
        PlanFormError.INVALID_ZONE -> R.string.c2_plan_zone_error
        PlanFormError.INVALID_COURSE_DAYS -> R.string.c2_editor_invalid_course_days
        PlanFormError.INVALID_DAILY_DOSES -> R.string.c2_editor_invalid_daily_doses
        PlanFormError.DOSE_COUNT_MISMATCH -> R.string.c2_editor_dose_count_mismatch
        PlanFormError.INVALID_PILL_AMOUNT -> R.string.c2_editor_invalid_pill_amount
        PlanFormError.INVALID_TIMED_DOSES -> R.string.c2_editor_invalid_timed_dose
        PlanFormError.WEEKDAYS_REQUIRED -> R.string.c2_period_select_weekdays
        PlanFormError.INVALID_CYCLE -> R.string.c2_period_invalid_cycle
        PlanFormError.NO_SCHEDULED_DATES -> R.string.c2_period_no_scheduled_dates
    }
}
