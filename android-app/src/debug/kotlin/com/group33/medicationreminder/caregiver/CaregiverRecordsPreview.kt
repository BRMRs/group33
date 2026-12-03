package com.group33.medicationreminder.caregiver

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import java.util.Locale
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.appcompat.widget.PopupMenu
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.group33.medicationreminder.R
import com.group33.medicationreminder.core.data.contract.*
import com.group33.medicationreminder.databinding.ActivityCaregiverHomeBinding
import com.group33.shared.contract.*
import com.group33.shared.model.DoseStatus
import com.group33.shared.model.User
import com.group33.shared.model.UserRole
import java.time.Instant
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** Debug-only fixtures feed the real Records panel. Never registered in application services. */
internal class CaregiverRecordsPreview(private val activity: CaregiverNavigationPreviewActivity) {
    private val uiContext = ContextThemeWrapper(activity.createConfigurationContext(
        Configuration(activity.resources.configuration).apply {
            activity.intent.getStringExtra("C3_PREVIEW_LANGUAGE")?.takeIf { it in listOf("zh", "en") }
                ?.let { setLocale(Locale.forLanguageTag(it)) }
            if (activity.intent.hasExtra("C3_PREVIEW_FONT_SCALE")) fontScale = activity.intent.getFloatExtra("C3_PREVIEW_FONT_SCALE", 1f).coerceIn(1f, 2f)
            if (activity.intent.hasExtra("C3_PREVIEW_WIDTH_DP")) {
                screenWidthDp = activity.intent.getIntExtra("C3_PREVIEW_WIDTH_DP", 360).coerceIn(320, 600)
                smallestScreenWidthDp = screenWidthDp
            }
        }), R.style.Theme_Group33)
    private val binding = ActivityCaregiverHomeBinding.inflate(LayoutInflater.from(uiContext))
    private val scope = RepositoryScope("ui-preview", "fictional-install", "fictional-caregiver")
    private var panel: CaregiverDosePanel? = null
    private var selected = -1
    private var sceneJob: Job? = null
    private val now = Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()

    fun install() {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = LinearLayout(uiContext).apply { orientation = LinearLayout.VERTICAL }
        activity.setContentView(root)
        WindowCompat.getInsetsController(activity.window, root).isAppearanceLightStatusBars = true
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(top = bars.top, bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        root.setBackgroundColor(color(R.color.c3_records_background))
        val tools = LinearLayout(uiContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        root.addView(tools)
        tools.addView(TextView(uiContext).apply {
            id = View.generateViewId()
            setText(R.string.c3_preview_banner)
            textSize = 14f
            setTextColor(color(R.color.c3_records_text))
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        tools.addView(MaterialButton(uiContext, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            setText(R.string.c3_preview_debug)
            setTextColor(color(R.color.c3_records_action))
            textSize = 14f
            minimumHeight = dp(48)
            setOnClickListener { anchor ->
                PopupMenu(uiContext, anchor).apply {
                    uiContext.resources.getStringArray(R.array.c3_records_preview_scenarios).forEachIndexed { index, title ->
                        menu.add(0, index, index, title)
                    }
                    setOnMenuItemClickListener { show(it.itemId); true }
                }.show()
            }
        })
        val viewport = FrameLayout(uiContext)
        root.addView(viewport, LinearLayout.LayoutParams(-1, 0, 1f))
        val width = activity.intent.getIntExtra("C3_PREVIEW_WIDTH_DP", 0)
        viewport.addView(binding.root, FrameLayout.LayoutParams(if (width == 0) -1 else dp(width.coerceIn(320, 600)), -1,
            android.view.Gravity.CENTER_HORIZONTAL))
        binding.root.setBackgroundColor(color(R.color.c3_records_background))
        binding.caregiverContextHeader.isVisible = false
        binding.pageTitle.isVisible = false
        binding.pageMessage.isVisible = false
        binding.languageButton.isVisible = false
        binding.pageContainer.setCardBackgroundColor(Color.TRANSPARENT)
        binding.pageContainer.getChildAt(0).setPadding(0, 0, 0, 0)
        binding.c3RecordsSection.root.isVisible = true
        ViewCompat.setAccessibilityHeading(binding.c3RecordsSection.c3RecordsTitle, true)
        ViewCompat.setAccessibilityHeading(binding.c3RecordsSection.c3RecordsEmptyTitle, true)
        binding.c3RecordsSection.root.adaptRecordsHeader()
        binding.bottomNavigation.apply {
            selectedItemId = R.id.nav_records
            itemIconTintList = ContextCompat.getColorStateList(uiContext, R.color.c3_records_navigation)
            itemTextColor = itemIconTintList
            itemActiveIndicatorColor = ColorStateList.valueOf(color(R.color.c3_records_accent_surface))
            setOnItemSelectedListener { item ->
                if (item.itemId != R.id.nav_records) Toast.makeText(uiContext,
                    R.string.c3_preview_other_page, Toast.LENGTH_LONG).show()
                item.itemId == R.id.nav_records
            }
        }
        binding.c3RecordsSection.c3RecordsSwitch.setOnClickListener {
            Toast.makeText(uiContext, R.string.c3_preview_settings_unavailable, Toast.LENGTH_LONG).show()
        }
        binding.c3RecordsSection.c3RecordsSettings.setOnClickListener {
            Toast.makeText(uiContext, R.string.c3_preview_settings_unavailable, Toast.LENGTH_LONG).show()
        }
        val initial = activity.intent.getIntExtra("C3_RECORDS_SCENARIO", 5).coerceIn(0, 17)
        show(initial)
    }

    private fun show(index: Int) {
        if (selected == index && index !in setOf(3, 7, 13, 16, 17)) return
        sceneJob?.cancel()
        selected = index
        panel?.clear()
        panel = null
        binding.featureContent.removeAllViews()
        binding.caregiverScroll.scrollTo(0, 0)
        val header = binding.c3RecordsSection
        header.c3RecordsLastSync.text = ""
        header.c3RecordsLastSync.isVisible = false
        val hasElder = index >= 3
        header.c3RecordsContext.isVisible = hasElder
        header.c3RecordsRefresh.isVisible = hasElder
        header.c3RecordsEmptyContext.isVisible = !hasElder
        val title = when (index) {
            1 -> R.string.c3_records_select_title
            2 -> R.string.c3_records_context_title
            else -> R.string.c3_records_connect_title
        }
        val message = when (index) {
            1 -> R.string.c3_records_select_message
            2 -> R.string.c3_records_context_message
            else -> R.string.c3_records_connect_message
        }
        header.c3RecordsEmptyTitle.setText(title)
        header.c3RecordsEmptyMessage.setText(message)
        val elder = User("elder-a", uiContext.getString(when {
            activity.intent.getBooleanExtra("C3_PREVIEW_LONG_NAME", false) -> R.string.c3_preview_long_elder
            else -> R.string.c3_preview_elder_a
        }), UserRole.ELDER)
        header.c3RecordsElder.text = if (hasElder) elder.displayName else ""
        header.c3RecordsElder.contentDescription = if (hasElder) uiContext.getString(R.string.c3_records_elder, elder.displayName) else null
        if (!hasElder) return
        val host = LinearLayout(uiContext).apply { orientation = LinearLayout.VERTICAL }
        binding.featureContent.addView(host)
        if (index == 15) {
            header.c3RecordsRefresh.isVisible = false
            header.c3RecordsLastSync.text = uiContext.getString(R.string.c3_records_last_sync,
                uiContext.caregiverInstant(now, minutePrecision = true))
            header.c3RecordsLastSync.isVisible = true
            showMixedRows(host)
            return
        }
        attachPanel(host, Fixtures(index, elder), elder)
        if (index == 16 || index == 17) showContactPreview(host, if (index == 16) 1 else 3)
        if (index == 13) sceneJob = activity.lifecycleScope.launch {
            delay(2_500)
            panel?.clear()
            host.removeAllViews()
            val nextElder = User("elder-b", uiContext.getString(R.string.c3_preview_elder_b), UserRole.ELDER)
            header.c3RecordsElder.text = nextElder.displayName
            header.c3RecordsElder.contentDescription = uiContext.getString(R.string.c3_records_elder, nextElder.displayName)
            attachPanel(host, Fixtures(index, nextElder), nextElder)
        }
    }

    private fun attachPanel(host: LinearLayout, fixtures: Fixtures, elder: UserView) {
        panel = CaregiverDosePanel(activity, host, fixtures, fixtures).also {
            it.show(CaregiverElderContext(scope, 1, "preview-${elder.id}", elder.id, elder.displayName), elder)
        }
    }

    /** Local visual state only. No repository mutation or real follow-up request. */
    private fun showContactPreview(host: LinearLayout, count: Int) {
        val pending = (0 until count).map { now - it * 86_400_000L }.toMutableList()
        val section = LinearLayout(uiContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(16), dp(4), dp(8), dp(4))
            setBackgroundResource(R.drawable.c3_records_notice_background)
        }
        host.addView(section, 0, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
        fun render() {
            section.removeAllViews()
            section.isVisible = pending.isNotEmpty()
            if (pending.isEmpty()) return
            section.addView(ImageView(uiContext).apply {
                setImageResource(R.drawable.ic_c3_status_missed)
                imageTintList = ColorStateList.valueOf(color(R.color.c3_records_action))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) })
            section.addView(TextView(uiContext).apply {
                text = uiContext.getString(R.string.c3_preview_contact_summary, pending.size)
                textSize = 16f
                setTextColor(color(R.color.c3_records_action))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            section.addView(MaterialButton(uiContext, null,
                com.google.android.material.R.attr.borderlessButtonStyle).apply {
                    id = R.id.c3_preview_contacts_open
                    tag = pending.size
                    setText(R.string.c3_preview_view_contacts)
                    contentDescription = uiContext.getString(R.string.c3_preview_contact_summary, pending.size) +
                        ", " + uiContext.getString(R.string.c3_preview_view_contacts)
                    textSize = 16f
                    isSingleLine = false
                    maxLines = 3
                    minimumHeight = dp(48)
                    setTextColor(color(R.color.c3_records_action))
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    icon = ContextCompat.getDrawable(uiContext, R.drawable.ic_c3_records_chevron)
                    iconGravity = MaterialButton.ICON_GRAVITY_TEXT_END
                    iconTint = ColorStateList.valueOf(color(R.color.c3_records_action))
                    setOnClickListener {
                        val dialogContext = ContextThemeWrapper(activity, R.style.ThemeOverlay_C3Preview_ContactDialog).apply {
                            applyOverrideConfiguration(Configuration(uiContext.resources.configuration))
                        }
                        val items = pending.toList()
                        val labels = items.map { timestamp ->
                            var medication = uiContext.getString(R.string.c3_preview_medication,
                                ((now - timestamp) / 86_400_000L).toInt() + 1)
                            if (count > 1 && timestamp == now) medication += ", " +
                                uiContext.getString(R.string.c3_preview_medication, 4)
                            medication + "\n" + uiContext.caregiverInstant(timestamp, minutePrecision = true)
                        }
                        ContactPreviewDialogs(dialogContext).show(labels) { item, choice ->
                            if (choice < 2) pending.remove(items[item])
                            render()
                            Toast.makeText(uiContext, if (choice < 2) R.string.c3_preview_contact_closed
                                else R.string.c3_preview_contact_pending, Toast.LENGTH_LONG).show()
                        }
                    }
                }, LinearLayout.LayoutParams(-2, -2))
        }
        render()
    }

    private fun showMixedRows(host: LinearLayout) {
        host.addView(TextView(uiContext).apply {
            setText(R.string.c3_preview_mixed)
            textSize = 20f
            setTextColor(color(R.color.c3_records_text))
            setPadding(0, 0, 0, dp(12))
            ViewCompat.setAccessibilityHeading(this, true)
        })
        val list = LinearLayout(uiContext).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.c3_records_list_background)
        }
        host.addView(list)
        val styles = listOf(
            Triple(R.string.c3_records_taken, R.color.c3_records_taken_text, R.color.c3_records_taken_surface),
            Triple(R.string.c3_records_due, R.color.c3_records_due_text, R.color.c3_records_due_surface),
            Triple(R.string.c3_records_snoozed, R.color.c3_records_snoozed_text, R.color.c3_records_snoozed_surface),
            Triple(R.string.c3_records_missed, R.color.c3_records_missed_text, R.color.c3_records_missed_surface))
        styles.forEachIndexed { index, (label, foreground, background) ->
            val name = uiContext.getString(if (index == 1 || index == 3) R.string.c3_preview_long_medication
                else R.string.c3_preview_medication, index + 1)
            val time = uiContext.getString(if (index == 0) R.string.c3_records_report_time else R.string.c3_records_plan_time,
                uiContext.caregiverInstant(now - index * 3_600_000L, minutePrecision = true))
            list.addRecordsRow(name, time, listOf(name, uiContext.getString(label), time).joinToString(". "),
                label, foreground, background)
        }
    }

    private inner class Fixtures(private val scene: Int, private val elder: UserView) :
        CaregiverDashboardRepository, DoseEventRepository {
        private val loadingElderB = scene == 13 && elder.id == "elder-b"
        private val available = scene !in listOf(3, 10, 11) && !loadingElderB
        private val access = when {
            scene == 3 || scene == 10 || loadingElderB -> AccessState.UNKNOWN
            scene == 11 -> AccessState.REVOKED
            else -> AccessState.AUTHORIZED
        }
        private val records = when (scene) {
            4, 10, 11, 14 -> emptyList()
            12 -> (1..20).map { event(it, true) }
            13 -> if (loadingElderB) listOf(event(21)) else (1..3).map { event(it) }
            5 -> (1..8).map { event(it, it == 2 || it == 6) }
            else -> (1..3).map { event(it) }
        }
        private val contacts = if (scene == 7 || scene == 14) listOf(CaregiverFollowUpView(
            "00000000-0000-0000-0000-000000000001", "preview-group", elder.id,
            listOf("preview-event"), now, now)) else emptyList()
        private val overview = MutableStateFlow(Cached(ElderOverview(elder, emptyList(), records, null,
            if (scene == 7) emptyList() else contacts),
            available, if (available && !activity.intent.getBooleanExtra("C3_PREVIEW_NO_SYNC_TIME", false)) now else null, scene == 8, access))
        private val eventCache = MutableStateFlow(Cached(records, available, if (available) now else null, scene == 8, access))

        override fun observeOverview(elderId: String, range: LocalDateRange) = overview
        override fun observeEvents(elderId: String, range: LocalDateRange) = eventCache
        override fun observeLocalAction(actionId: String) = flowOf<LocalActionReceipt?>(null)
        override suspend fun recordAction(occurrence: OccurrenceKey, kind: DoseActionKind): Outcome<LocalActionReceipt> =
            error("Read-only UI preview")
        override suspend fun retryAction(actionId: String): Outcome<RetryQueued> = error("Read-only UI preview")
        private var refreshCalls = 0
        override suspend fun refresh(elderId: String, range: LocalDateRange): Outcome<SyncSummary> {
            val attempt = refreshCalls++
            if (scene == 6) awaitCancellation()
            if (scene == 3 || scene == 7) {
                delay(if (attempt == 0) 2_500 else 1_200)
                if (attempt == 0) {
                    if (scene == 7) overview.value = overview.value.copy(
                        value = overview.value.value.copy(followUps = contacts), isStale = true)
                    return Outcome.Failure(RepositoryError.Local(LocalFailureCode.OFFLINE))
                }
                publishFresh(now + 60_000)
            } else if (loadingElderB) {
                delay(1_800)
                publishFresh(now + 180_000)
            }
            if (scene == 9 || scene == 10) {
                if (attempt > 0) delay(650)
                return Outcome.Failure(RepositoryError.Local(LocalFailureCode.OFFLINE))
            }
            if (attempt > 0 && scene !in setOf(3, 7) && !loadingElderB) {
                delay(650)
                overview.value = overview.value.copy(
                    isStale = activity.intent.getBooleanExtra("C3_PREVIEW_KEEP_STALE", false),
                    lastSuccessfulSyncAtEpochMillis = if (activity.intent.getBooleanExtra("C3_PREVIEW_NO_SYNC_TIME", false)) null else now + 60_000)
            }
            return Outcome.Success(SyncSummary(scope, elder.id, SyncCompletion.COMPLETE, now, null))
        }

        private fun publishFresh(timestamp: Long) {
            val stamp = timestamp.takeUnless { activity.intent.getBooleanExtra("C3_PREVIEW_NO_SYNC_TIME", false) }
            eventCache.value = Cached(records, true, stamp, false, AccessState.AUTHORIZED)
            overview.value = overview.value.copy(hasLocalData = true, access = AccessState.AUTHORIZED,
                isStale = false, lastSuccessfulSyncAtEpochMillis = stamp)
        }

        private fun event(index: Int, longName: Boolean = false): DoseEventState {
            val occurrence = OccurrenceKey("preview-plan-$index", "2026-12-01", "08:00")
            return DoseEventState(occurrence, "preview-event-$index", OccurrenceGenerationEvidence(
                "preview-generation", occurrence, 1, 1, "Asia/Shanghai", now, 28_800,
                TimeResolutionPolicy.P0_TIME_V1, "preview-snapshot", now), "preview-medication-$index",
                MedicationText(uiContext.getString(if (longName) R.string.c3_preview_long_medication
                    else R.string.c3_preview_medication, index), "", null), now + 7_200_000,
                DoseStatus.TAKEN, DoseStatus.TAKEN, emptyList(), serverAcceptedTakenAtEpochMillis = now - index * 3_600_000L)
        }
    }

    fun close() { sceneJob?.cancel(); panel?.clear() }
    private fun color(id: Int) = ContextCompat.getColor(uiContext, id)
    private fun dp(value: Int) = (value * uiContext.resources.displayMetrics.density).toInt()
}
