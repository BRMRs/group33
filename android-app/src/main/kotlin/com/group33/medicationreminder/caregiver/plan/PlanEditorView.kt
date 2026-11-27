package com.group33.medicationreminder.caregiver.plan

import android.content.Context
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.res.ColorStateList
import android.text.InputType
import android.util.AttributeSet
import android.view.View
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.group33.medicationreminder.R
import com.group33.medicationreminder.core.data.contract.OnlineCommandState
import com.group33.shared.contract.MedicationPhotoView
import com.group33.shared.contract.TimeZoneAcknowledgement
import kotlinx.coroutines.*
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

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
    private val heading = label(column, 28f).apply {
        setText(R.string.c2_editor_heading); setTypeface(typeface, Typeface.BOLD)
        androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
    }
    private val elder = label(column, 16f).apply {
        setTextColor(color(R.color.group33_text_secondary)); setPadding(0, dp(8), 0, dp(20))
    }
    private fun section(title: Int): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(18), dp(16), dp(18))
        background = surface(color(R.color.group33_surface))
        column.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
        label(this, 18f).apply {
            setText(title); setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(16))
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }
    }
    private val photoSection = section(R.string.c2_editor_section_photo)
    private val photo = ImageView(context).apply {
        adjustViewBounds = true
        scaleType = ImageView.ScaleType.FIT_CENTER
        background = surface(color(R.color.group33_background))
        clipToOutline = true
        setPadding(dp(8), dp(8), dp(8), dp(8))
        photoSection.addView(this, LinearLayout.LayoutParams(-1, dp(156)))
    }
    private val viewed = CheckBox(context).apply {
        setText(R.string.c2_editor_photo_viewed); textSize = 16f
        setTextColor(color(R.color.group33_text_primary))
        buttonTintList = ColorStateList.valueOf(color(R.color.group33_action))
        minHeight = dp(48)

    }
    private val fields = linkedMapOf<PlanFormField, EditText>()
    private fun field(parent: LinearLayout, key: PlanFormField?, title: Int, hint: Int? = null): EditText {
        val edit = EditText(context).apply {
            id = when (key) {
                PlanFormField.NAME -> R.id.c2_editor_name
                PlanFormField.DOSAGE -> R.id.c2_editor_pills
                PlanFormField.COURSE_DAYS -> R.id.c2_editor_course_days
                PlanFormField.DAILY_DOSES -> R.id.c2_editor_daily_doses
                PlanFormField.TIMES -> R.id.c2_editor_times
                PlanFormField.START_DATE -> R.id.c2_editor_start_date
                PlanFormField.END_DATE -> R.id.c2_editor_end_date
                PlanFormField.TIME_ZONE -> R.id.c2_editor_zone
                null -> R.id.c2_editor_instructions
            }
            textSize = 16f; minHeight = dp(56); minimumHeight = dp(56)
            setTextColor(color(R.color.group33_text_primary))
            setHintTextColor(color(R.color.group33_text_secondary))
            background = surface(color(R.color.group33_background))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setOnFocusChangeListener { _, focused ->
                background = surface(color(R.color.group33_background),
                    if (focused) color(R.color.group33_action) else null)
            }
        }
        label(parent, 14f).apply {
            setText(title); labelFor = edit.id; setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        }
        hint?.let { edit.setHint(it) }
        parent.addView(edit, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
        key?.let { fields[it] = edit }
        return edit
    }
    private val medicationSection = section(R.string.c2_editor_section_medication)
    private val name = field(medicationSection, PlanFormField.NAME, R.string.c2_plan_medication_name)
    private val days = field(medicationSection, PlanFormField.COURSE_DAYS, R.string.c2_editor_course_days,
        R.string.c2_editor_course_days_hint).apply { inputType = InputType.TYPE_CLASS_NUMBER }
    private val dailyDoses = field(medicationSection, PlanFormField.DAILY_DOSES, R.string.c2_editor_daily_doses).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
    }
    private val pills = field(medicationSection, PlanFormField.DOSAGE, R.string.c2_editor_pills_per_dose).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    }
    private val instructions = field(medicationSection, null, R.string.c2_plan_instructions).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }
    private val scheduleSection = section(R.string.c2_editor_section_schedule)
    private val doseScheduleHelp = label(scheduleSection, 14f).apply {
        setText(R.string.c2_editor_daily_schedule_help)
        setTextColor(color(R.color.group33_text_secondary))
    }
    private val times = field(scheduleSection, PlanFormField.TIMES, R.string.c2_plan_times, R.string.c2_editor_times_hint).apply {
        keyListener = null; showSoftInputOnFocus = false; isCursorVisible = false
        visibility = View.GONE
    }
    private val timeRows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; scheduleSection.addView(this) }
    private val timeError = label(scheduleSection).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private val addTime = Button(context).apply {
        setText(R.string.c2_editor_add_time); minHeight = dp(48); isAllCaps = false
        scheduleSection.addView(this); setOnClickListener { openTimePicker(null) }
    }
    private val start = field(scheduleSection, PlanFormField.START_DATE, R.string.c2_plan_start_date, R.string.c2_editor_date_placeholder).apply { calendarField(this, false) }
    private val end = field(scheduleSection, PlanFormField.END_DATE, R.string.c2_plan_end_date, R.string.c2_editor_date_placeholder).apply { calendarField(this, true) }
    private val dateHelp = label(scheduleSection, 14f).apply {
        setText(R.string.c2_editor_calendar_help); setTextColor(color(R.color.group33_text_secondary))
    }
    private val zoneSection = section(R.string.c2_editor_section_zone)
    private val zone = field(zoneSection, PlanFormField.TIME_ZONE, R.string.c2_plan_execution_zone).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }
    private val comparison = label(zoneSection, 14f).apply {
        setTextColor(color(R.color.group33_text_secondary))
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = surface(color(R.color.group33_background))
    }
    private val acknowledgement = CheckBox(context).apply {
        setText(R.string.c2_plan_zone_acknowledgement); textSize = 16f
        setTextColor(color(R.color.group33_text_primary))
        buttonTintList = ColorStateList.valueOf(color(R.color.group33_action))
        minHeight = dp(48); zoneSection.addView(this)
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
    private var rejectionReviewed = false
    private var updating = false
    private var generation = 0
    private var dateDialog: DatePickerDialog? = null
    private var timeDialog: TimePickerDialog? = null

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
                if (index == null) updated.add(value) else if (index in updated.indices) updated[index] = value
                times.setText(updated.joinToString("\n"))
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
        input().localTimes.forEachIndexed { index, value ->
            val row = LinearLayout(context)
            val edit = Button(context).apply {
                text = value; minHeight = dp(48); isAllCaps = false; isEnabled = times.isEnabled
                contentDescription = context.getString(R.string.c2_editor_edit_time, value)
                setOnClickListener { openTimePicker(index) }
            }
            row.addView(edit, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Button(context).apply {
                setText(R.string.c2_editor_remove_time); minHeight = dp(48); isAllCaps = false; isEnabled = times.isEnabled
                contentDescription = context.getString(R.string.c2_editor_remove_named_time, value)
                setOnClickListener {
                    if (times.isEnabled) times.setText(input().localTimes.filterIndexed { i, _ -> i != index }.joinToString("\n"))
                }
            })
            timeRows.addView(row)
        }
        addTime.isEnabled = times.isEnabled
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
        column.setPadding(dp(16), dp(16), dp(16), dp(24))
        column.isFocusableInTouchMode = true
        column.descendantFocusability = android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
        setBackgroundColor(color(R.color.group33_background))
        addView(column)
        isFillViewport = true
        (fields.values + instructions).forEach { edit -> edit.doAfterTextChanged {
            if (!updating) {
                syncCourseDates(edit)
                form?.updateInput(input())
                acknowledgement.isChecked = false
                renderZones()
                if (edit === times) renderTimes()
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
             formModel: PlanFormViewModel, saveModel: PlanSaveViewModel) {
        clear()
        val boundGeneration = generation
        form = formModel; save = saveModel
        caregiverZone = caregiverTimeZone; elderZone = elderTimeZone
        elder.text = context.getString(R.string.c2_editor_for_elder, elderName)
        photo.contentDescription = context.getString(R.string.c2_editor_photo_description, elderName)
        val usablePhoto = metadata != null && decodedPhoto != null && !decodedPhoto.isRecycled
        photoMetadata = metadata.takeIf { usablePhoto }
        if (usablePhoto) photo.setImageBitmap(decodedPhoto) else photo.setImageDrawable(null)
        viewed.isEnabled = usablePhoto
        val initial = formModel.state.value.input
        updating = true
        name.setText(initial.displayName)
        days.setText(initial.dose?.days ?: courseDays(parsePlanDate(initial.startDate), parsePlanDate(initial.endDate)))
        dailyDoses.setText(initial.dose?.dailyDoses ?: initial.localTimes.size.takeIf { it > 0 }?.toString().orEmpty())
        pills.setText(initial.dose?.pillsPerDose.orEmpty())
        instructions.setText(initial.instructions); times.setText(initial.localTimes.joinToString("\n"))
        start.setText(initial.startDate); end.setText(initial.endDate); zone.setText(initial.executionTimeZoneId)
        updating = false
        renderTimes()
        renderZones()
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
                    if (!formModel.validate()) return@setOnClickListener
                    if (!viewed.isChecked || !photo.isShown || photoMetadata == null) {
                        status.setText(R.string.c2_plan_photo_required); return@setOnClickListener
                    }
                    if (acknowledgement.visibility == View.VISIBLE && !acknowledgement.isChecked) {
                        status.setText(R.string.c2_editor_zone_required); return@setOnClickListener
                    }
                    val ack = TimeZoneAcknowledgement(zone.text.toString(), acknowledgement.isChecked, caregiverZone, elderZone)
                    operation = owner.lifecycleScope.launch { saveModel.save(input(), photoMetadata, ack) }
                }
                PlanDisplayAction.NONE -> Unit
            }
        }
        binding = owner.lifecycleScope.launch {
            try {
                owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    launch { formModel.state.collect { state ->
                        fields.forEach { (key, edit) -> edit.error = state.errors[key]?.let { context.getString(errorResource(it)) } }
                        timeError.text = state.errors[PlanFormField.TIMES]?.let { context.getString(errorResource(it)) }.orEmpty()
                    } }
                    launch { saveModel.state.collect { renderSave(it) } }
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
        rejectionReviewed = false
        form = null; save = null
        binding?.cancel(); binding = null
        operation?.cancel(); operation = null
        photoMetadata = null; caregiverZone = null; elderZone = null
        photo.setImageDrawable(null); photo.contentDescription = null
        viewed.isChecked = false; viewed.isEnabled = false
        acknowledgement.isChecked = false; acknowledgement.visibility = View.GONE
        updating = true
        (fields.values + instructions).forEach { it.setText(""); it.error = null; it.isEnabled = false }
        updating = false
        renderTimes(); timeError.text = ""
        elder.text = ""; comparison.text = ""
        status.setText(R.string.c2_editor_no_context)
        action.isEnabled = false; action.setText(R.string.c2_plan_save); action.setOnClickListener(null)
    }

    private fun input(): PlanFormInput {
        val dose = PlanDoseInput(days.text.toString(), dailyDoses.text.toString(), pills.text.toString())
        val dosageText = dose.pillAmount()?.let { context.getString(R.string.c2_editor_dosage_per_dose, it) }.orEmpty()
        return PlanFormInput(name.text.toString(), dosageText, instructions.text.toString(),
            times.text.toString().split('\n').filter { it.isNotEmpty() }, start.text.toString(), end.text.toString(),
            zone.text.toString(), dose)
    }

    private fun renderZones() {
        val execution = zone.text.toString()
        val known = ZoneId.getAvailableZoneIds()
        val unknown = context.getString(R.string.c2_plan_zone_unknown)
        val matched = execution in known && caregiverZone == execution && elderZone == execution
        acknowledgement.visibility = if (matched) View.GONE else View.VISIBLE
        val summary = context.getString(R.string.c2_plan_zone_comparison,
            caregiverZone?.takeIf { it in known } ?: unknown, elderZone?.takeIf { it in known } ?: unknown,
            execution.takeIf { it in known } ?: unknown)
        val example = runCatching {
            val at = LocalDate.parse(start.text).atTime(LocalTime.parse(input().localTimes.first())).atZone(ZoneId.of(execution))
            val format = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm XXX")
            fun inZone(id: String?) = id?.takeIf { it in known }?.let { at.withZoneSameInstant(ZoneId.of(it)).format(format) } ?: unknown
            context.getString(R.string.c2_editor_zone_example, at.format(format), inZone(caregiverZone), inZone(elderZone))
        }.getOrElse { context.getString(R.string.c2_editor_example_pending) }
        comparison.text = "$summary\n$example"
    }

    private fun renderSave(state: PlanSaveState) {
        val savePresentation = presentation(state)
        status.text = context.getString(savePresentation.title) + "\n" + context.getString(savePresentation.description)
        action.text = if (state.status == PlanSaveStatus.REJECTED && rejectionReviewed) context.getString(R.string.c2_plan_save)
            else savePresentation.actionLabel?.let(context::getString) ?: context.getString(savePresentation.title)
        if (state.inputError != null) status.append("\n" + context.getString(when (state.inputError) {
            PlanSaveInputError.PHOTO_REQUIRED -> R.string.c2_plan_photo_required
            PlanSaveInputError.TIME_ZONE_CONFIRMATION_REQUIRED -> R.string.c2_editor_zone_required
            PlanSaveInputError.WRONG_ELDER -> R.string.c2_editor_no_context
            PlanSaveInputError.INVALID_FIELDS -> R.string.c2_plan_required_error
        }))
        action.isEnabled = savePresentation.action != PlanDisplayAction.NONE
        val editable = state.status in setOf(PlanSaveStatus.IDLE, PlanSaveStatus.NOT_SUBMITTED, PlanSaveStatus.REJECTED)
        (fields.values + instructions).forEach { it.isEnabled = editable }
        renderTimes()
        if (!editable) { timeDialog?.dismiss(); timeDialog = null }
        acknowledgement.isEnabled = editable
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
    }
}
