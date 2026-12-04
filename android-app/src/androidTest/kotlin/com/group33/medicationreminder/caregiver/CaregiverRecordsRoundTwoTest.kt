package com.group33.medicationreminder.caregiver

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.group33.medicationreminder.R
import com.group33.medicationreminder.core.data.contract.*
import com.group33.medicationreminder.core.reminder.stableReminderId
import com.group33.medicationreminder.integration.ChainUi
import com.group33.shared.contract.*
import com.group33.shared.model.DoseStatus
import com.group33.shared.model.User
import com.group33.shared.model.UserRole
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Test

/** Isolated fixtures only. Never signs out, changes app preferences or writes real account data. */
class CaregiverRecordsRoundTwoTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun recordsMinutesPreserveDateLocaleAndDeviceZoneWithoutChangingOtherCallers() {
        val instant = Instant.parse("2026-12-01T06:35:47Z")
        for (language in listOf("zh", "en")) {
            val locale = Locale.forLanguageTag(language)
            val localized = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
            val expected = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(locale).withZone(ZoneId.systemDefault()).format(instant)
            assertEquals(expected, localized.caregiverInstant(instant.toEpochMilli(), minutePrecision = true))
            assertEquals(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale)
                .withZone(ZoneId.systemDefault()).format(instant), localized.caregiverInstant(instant.toEpochMilli()))
            assertNotEquals(localized.caregiverInstant(instant.toEpochMilli()), expected)
        }
    }

    @Test fun staleRefreshPreservesRowsUntilFreshAndRetainsWarningOnFailureOrStaleSuccess() {
        for (keepStale in listOf(false, true)) {
            ActivityScenario.launch<AppCompatActivity>(preview(8).putExtra("C3_PREVIEW_KEEP_STALE", keepStale)).use { scenario ->
                awaitUi(scenario) { it.findViewById<View>(R.id.c3_records_refresh).isEnabled && hasStale(it) }
                var first: View? = null
                var syncBefore = ""
                scenario.onActivity {
                    first = it.findViewById(R.id.c3_record_row)
                    syncBefore = it.findViewById<TextView>(R.id.c3_records_last_sync).text.toString()
                    it.findViewById<View>(R.id.c3_records_refresh).performClick()
                    assertTrue(hasStale(it))
                    assertEquals(syncBefore, it.findViewById<TextView>(R.id.c3_records_last_sync).text.toString())
                }
                awaitUi(scenario) { !it.findViewById<View>(R.id.c3_records_refresh).isEnabled }
                scenario.onActivity { assertSame(first, it.findViewById(R.id.c3_record_row)); assertTrue(hasStale(it)) }
                awaitUi(scenario) { it.findViewById<View>(R.id.c3_records_refresh).isEnabled && hasStale(it) == keepStale }
                scenario.onActivity {
                    assertSame(first, it.findViewById(R.id.c3_record_row))
                    assertNotEquals(syncBefore, it.findViewById<TextView>(R.id.c3_records_last_sync).text.toString())
                }
            }
        }
        ActivityScenario.launch<AppCompatActivity>(preview(9)).use { scenario ->
            awaitUi(scenario) { it.findViewById<View>(R.id.c3_records_refresh).isEnabled && hasStale(it) }
            var first: View? = null
            var stamp = ""
            scenario.onActivity {
                first = it.findViewById(R.id.c3_record_row)
                stamp = it.findViewById<TextView>(R.id.c3_records_last_sync).text.toString()
                it.findViewById<View>(R.id.c3_records_refresh).performClick()
            }
            awaitUi(scenario) { !it.findViewById<View>(R.id.c3_records_refresh).isEnabled }
            awaitUi(scenario) { it.findViewById<View>(R.id.c3_records_refresh).isEnabled }
            scenario.onActivity {
                assertTrue(hasStale(it))
                assertSame(first, it.findViewById(R.id.c3_record_row))
                assertEquals(stamp, it.findViewById<TextView>(R.id.c3_records_last_sync).text.toString())
            }
        }
        ActivityScenario.launch<AppCompatActivity>(preview(5).putExtra("C3_PREVIEW_NO_SYNC_TIME", true)).use { scenario ->
            awaitUi(scenario) { it.findViewById<View>(R.id.c3_records_refresh).isEnabled && rowCount(it) == 8 }
            scenario.onActivity {
                assertEquals(View.GONE, it.findViewById<View>(R.id.c3_records_last_sync).visibility)
                it.findViewById<View>(R.id.c3_records_refresh).performClick()
            }
            awaitUi(scenario) { !it.findViewById<View>(R.id.c3_records_refresh).isEnabled }
            awaitUi(scenario) { it.findViewById<View>(R.id.c3_records_refresh).isEnabled }
            scenario.onActivity { assertEquals(View.GONE, it.findViewById<View>(R.id.c3_records_last_sync).visibility) }
        }
    }

    @Test fun mixedVisualRowsReuseProductionLayoutInBothLanguagesAtNarrowLargeFont() {
        for (language in listOf("zh", "en")) {
            ActivityScenario.launch<AppCompatActivity>(preview(15).putExtra("C3_PREVIEW_LANGUAGE", language)
                .putExtra("C3_PREVIEW_WIDTH_DP", 320).putExtra("C3_PREVIEW_FONT_SCALE", 2f)
                .putExtra("C3_PREVIEW_LONG_NAME", true)).use { scenario ->
                awaitUi(scenario) { rowCount(it) == 4 && it.findViewById<View>(R.id.c3_record_row).width > 0 }
                scenario.onActivity { activity ->
                    val rows = descendants(activity.window.decorView).filter { it.id == R.id.c3_record_row }.toList()
                    val labels = listOf(R.string.c3_records_taken, R.string.c3_records_due, R.string.c3_records_snoozed, R.string.c3_records_missed)
                    rows.forEachIndexed { index, row ->
                        assertFalse(row.isClickable)
                        assertEquals(row.context.getString(labels[index]), row.findViewById<TextView>(R.id.c3_record_status).text.toString())
                        val time = row.findViewById<TextView>(R.id.c3_record_time).text.toString()
                        assertTrue(time.startsWith(row.context.getString(if (index == 0) R.string.c3_records_report_time
                            else R.string.c3_records_plan_time, "").trim()))
                    }
                    assertNotNull(activity.findViewById<MaterialButton>(R.id.c3_records_switch).icon)
                    val ids = setOf(R.id.c3_records_elder, R.id.c3_records_switch, R.id.c3_records_last_sync,
                        R.id.c3_record_medication, R.id.c3_record_time, R.id.c3_record_status)
                    descendants(activity.window.decorView).filterIsInstance<TextView>().filter { it.id in ids }.forEach { text ->
                        val layout = checkNotNull(text.layout)
                        assertEquals("Truncated: ${text.text}", text.text.length, layout.getLineEnd(layout.lineCount - 1))
                        assertTrue("Height clips: ${text.text}", layout.height <= text.height - text.compoundPaddingTop - text.compoundPaddingBottom)
                        assertTrue("Horizontal overflow: ${text.text}", text.left >= 0 && text.right <= (text.parent as View).width)
                    }
                }
                capture("mixed-$language-320-200")
            }
        }
    }

    @Test fun isolatedRevocationClearsRecordsButLeavesHostNameUntilHostContextChanges() {
        // LOCAL_NAV_DEMO avoids OnlineFeatureContent and all real session observers. Reflection
        // below invokes the unchanged formal header renderer with isolated ChainUi snapshots.
        val launch = Intent(context, CaregiverHomeActivity::class.java)
            .putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)
        ActivityScenario.launch<CaregiverHomeActivity>(launch).use { scenario ->
            val fixture = RevocationFixture()
            var panel: CaregiverDosePanel? = null
            scenario.onActivity { activity ->
                activity.findViewById<BottomNavigationView>(R.id.bottom_navigation).selectedItemId = R.id.nav_records
                val demo = CaregiverHomeActivity::class.java.getDeclaredField("localDemo\$delegate").apply { isAccessible = true }
                demo.set(activity, lazyOf(false))
                renderHost(activity, fixture.elderContext)
                val host = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                activity.findViewById<ViewGroup>(R.id.feature_content).addView(host)
                panel = CaregiverDosePanel(activity, host, fixture, fixture).also { it.show(fixture.elderContext, fixture.elder) }
            }
            awaitUi(scenario) { rowCount(it) == 1 && it.findViewById<View>(R.id.c3_records_last_sync).isShown }
            scenario.onActivity { fixture.revoke() }
            awaitUi(scenario) { rowCount(it) == 0 && !it.findViewById<View>(R.id.c3_records_last_sync).isShown }
            scenario.onActivity { activity ->
                assertEquals("Isolated Elder A", activity.findViewById<TextView>(R.id.c3_records_elder).text.toString())
                assertTrue(activity.findViewById<View>(R.id.c3_records_context).isShown)
                println("RISK2_REPRO: REVOKED clears rows/sync, formal host still shows Isolated Elder A")
            }
            capture("risk2-revoked-name-remains")
            scenario.onActivity { activity ->
                renderHost(activity, null)
                panel!!.clear()
                assertEquals("", activity.findViewById<TextView>(R.id.c3_records_elder).text.toString())
                assertEquals(View.GONE, activity.findViewById<View>(R.id.c3_records_context).visibility)
                renderHost(activity, fixture.elderContext.copy(elderId = "isolated-b", elderDisplayName = "Isolated Elder B"))
                assertEquals("Isolated Elder B", activity.findViewById<TextView>(R.id.c3_records_elder).text.toString())
                assertEquals(0, rowCount(activity))
                println("RISK2_CONTROL: SignedOut clears name; Active B replaces A; no real account changes")
                CaregiverHomeActivity::class.java.getDeclaredField("localDemo\$delegate").apply { isAccessible = true }
                    .set(activity, lazyOf(true))
            }
        }
    }

    private fun renderHost(activity: CaregiverHomeActivity, elder: CaregiverElderContext?) {
        CaregiverHomeActivity::class.java.getDeclaredField("selectorState").apply { isAccessible = true }
            .set(activity, ChainUi(
                session = if (elder == null) SessionView(AuthReadiness.SIGNED_OUT, null)
                    else SessionView(AuthReadiness.READY, User("isolated-caregiver", "Isolated caregiver", UserRole.CAREGIVER)),
                context = elder?.let { CaregiverContextState.Active(it) } ?: CaregiverContextState.SignedOut))
        CaregiverHomeActivity::class.java.getDeclaredMethod("renderElderSelector", CaregiverNavigationContext::class.java)
            .apply { isAccessible = true }.invoke(activity, CaregiverNavigationContext.NoActiveElder)
    }

    @Test fun productionContactRequiresSelectionAndConfirmationAndKeepsUnknownPending() {
        val language = InstrumentationRegistry.getArguments().getString("RECORDS_LANGUAGE") ?: "en"
        val context = this.context.createConfigurationContext(Configuration(this.context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
        })
        instrumentation.runOnMainSync {
            com.group33.medicationreminder.Group33Application.applyLanguage(
                if (language == "zh") LanguageChoice.SIMPLIFIED_CHINESE else LanguageChoice.ENGLISH, this.context)
        }
        val fixture = RevocationFixture()
        fixture.addContact()
        val launch = Intent(context, CaregiverHomeActivity::class.java)
            .putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)
        ActivityScenario.launch<CaregiverHomeActivity>(launch).use { scenario ->
            var panel: CaregiverDosePanel? = null
            scenario.onActivity { activity ->
                assertEquals(language, activity.resources.configuration.locales[0].language)
                activity.findViewById<BottomNavigationView>(R.id.bottom_navigation).selectedItemId = R.id.nav_records
                val host = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                activity.findViewById<ViewGroup>(R.id.feature_content).addView(host)
                panel = CaregiverDosePanel(activity, host, fixture, fixture).also {
                    it.show(fixture.elderContext, fixture.elder)
                }
            }
            awaitUi(scenario) { activity -> descendants(activity.window.decorView).filterIsInstance<TextView>()
                .any { it.text.toString() == activity.getString(R.string.c3_contacts_count, 1) } }
            fun clickText(value: String) = androidx.test.espresso.Espresso.onView(
                androidx.test.espresso.matcher.ViewMatchers.withText(value)).perform(
                object : androidx.test.espresso.ViewAction {
                    override fun getDescription() = "Reveal the action within its scroll container"
                    override fun getConstraints(): org.hamcrest.Matcher<View> =
                        androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom(View::class.java)
                    override fun perform(controller: androidx.test.espresso.UiController, view: View) {
                        view.requestRectangleOnScreen(android.graphics.Rect(0, 0, view.width, view.height), true)
                        controller.loopMainThreadUntilIdle()
                    }
                },
                androidx.test.espresso.action.ViewActions.click())
            clickText(context.getString(R.string.c3_contacts_count, 1))
            capture("production-contacts-$language-${context.resources.configuration.screenWidthDp}-${context.resources.configuration.fontScale}")
            clickText(context.getString(R.string.c3_contacts_item, "Isolated medicine",
                context.caregiverInstant(fixture.contactTime, minutePrecision = true)))
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText(
                R.string.c3_contacts_confirm)).check(androidx.test.espresso.assertion.ViewAssertions.matches(
                org.hamcrest.Matchers.not(androidx.test.espresso.matcher.ViewMatchers.isEnabled())))
            assertTrue(fixture.submissions.isEmpty())
            capture("production-outcome-unselected-$language-${context.resources.configuration.screenWidthDp}-${context.resources.configuration.fontScale}")
            clickText(context.getString(R.string.caregiver_follow_up_unable))
            capture("production-outcome-selected-$language-${context.resources.configuration.screenWidthDp}-${context.resources.configuration.fontScale}")
            assertTrue(fixture.submissions.isEmpty())
            clickText(context.getString(R.string.c3_contacts_confirm))
            instrumentation.waitForIdleSync()
            assertEquals(listOf(CaregiverFollowUpOutcome.UNABLE_TO_CONFIRM), fixture.submissions)
            assertEquals(CaregiverFollowUpState.NEEDS_CONTACT, fixture.contactState)
            // The unresolved request remains available for another result, and Back never submits.
            val item = context.getString(R.string.c3_contacts_item, "Isolated medicine",
                context.caregiverInstant(fixture.contactTime, minutePrecision = true))
            clickText(item)
            clickText(context.getString(R.string.c3_contacts_back))
            assertEquals(1, fixture.submissions.size)
            clickText(item)
            clickText(context.getString(R.string.caregiver_follow_up_taken))
            clickText(context.getString(R.string.c3_contacts_confirm))
            instrumentation.waitForIdleSync()
            assertEquals(CaregiverFollowUpState.RESOLVED, fixture.contactState)
            assertEquals(listOf(CaregiverFollowUpOutcome.UNABLE_TO_CONFIRM,
                CaregiverFollowUpOutcome.TAKEN), fixture.submissions)
            scenario.onActivity { panel!!.clear() }
        }
    }

    @Test fun delayedOutcomeCannotResubmitOrReopenAfterRecordsRebind() = contactRace(false)
    @Test fun failedReadAfterAcceptedOutcomeKeepsRetryIdentityAcrossRecordsRebind() = contactRace(true)

    @Test fun groupedMedicinesAndDistinctRequestsCanBeProcessedSuccessively() {
        val fixture = RevocationFixture().apply { addGroupedContacts() }
        val launch = Intent(context, CaregiverHomeActivity::class.java)
            .putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)
        ActivityScenario.launch<CaregiverHomeActivity>(launch).use { scenario ->
            lateinit var panel: CaregiverDosePanel
            scenario.onActivity { activity ->
                activity.findViewById<BottomNavigationView>(R.id.bottom_navigation).selectedItemId = R.id.nav_records
                val host = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                activity.findViewById<ViewGroup>(R.id.feature_content).addView(host)
                panel = CaregiverDosePanel(activity, host, fixture, fixture).also {
                    it.show(fixture.elderContext, fixture.elder)
                }
            }
            awaitUi(scenario) { rowCount(it) == 3 }
            fun click(value: String) {
                val interaction = androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText(value))
                interaction.perform(object : androidx.test.espresso.ViewAction {
                    override fun getDescription() = "Reveal request action"
                    override fun getConstraints(): org.hamcrest.Matcher<View> = androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom(View::class.java)
                    override fun perform(controller: androidx.test.espresso.UiController, view: View) {
                        view.requestRectangleOnScreen(android.graphics.Rect(0, 0, view.width, view.height), true)
                        controller.loopMainThreadUntilIdle()
                    }
                }, androidx.test.espresso.action.ViewActions.click())
            }
            click(context.getString(R.string.c3_contacts_count, 2))
            for ((name, outcome) in listOf("Isolated medicine, Second medicine" to R.string.caregiver_follow_up_taken,
                    "Third medicine" to R.string.caregiver_follow_up_not_taken)) {
                click(context.getString(R.string.c3_contacts_item, name,
                    context.caregiverInstant(fixture.contactTime, minutePrecision = true)))
                click(context.getString(outcome))
                click(context.getString(R.string.c3_contacts_confirm))
                instrumentation.waitForIdleSync()
            }
            assertEquals(listOf(CaregiverFollowUpOutcome.TAKEN, CaregiverFollowUpOutcome.NOT_TAKEN), fixture.submissions)
            assertTrue(fixture.contacts.all { it.state == CaregiverFollowUpState.RESOLVED })
            scenario.onActivity { panel.clear() }
        }
    }

    private fun contactRace(failAfterCommit: Boolean) {
        val fixture = RevocationFixture().apply {
            addContact()
            if (failAfterCommit) failCommittedResponse = true
            else hold = kotlinx.coroutines.CompletableDeferred()
        }
        val launch = Intent(context, CaregiverHomeActivity::class.java)
            .putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)
        ActivityScenario.launch<CaregiverHomeActivity>(launch).use { scenario ->
            lateinit var panel: CaregiverDosePanel
            lateinit var action: MaterialButton
            lateinit var original: CaregiverFollowUpView
            val submit = CaregiverDosePanel::class.java.getDeclaredMethod("submitOutcome",
                CaregiverFollowUpView::class.java, CaregiverFollowUpOutcome::class.java,
                MaterialButton::class.java).apply { isAccessible = true }
            scenario.onActivity { activity ->
                val host = LinearLayout(activity)
                activity.findViewById<ViewGroup>(R.id.feature_content).addView(host)
                panel = CaregiverDosePanel(activity, host, fixture, fixture)
                panel.show(fixture.elderContext, fixture.elder)
                action = MaterialButton(activity)
                original = fixture.contacts.single()
                submit.invoke(panel, original, CaregiverFollowUpOutcome.TAKEN, action)
            }
            awaitUi(scenario) { fixture.requests.size == 1 }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                panel.clear()
                panel.show(fixture.elderContext, fixture.elder)
                submit.invoke(panel, original, CaregiverFollowUpOutcome.TAKEN, action)
            }
            instrumentation.waitForIdleSync()
            if (failAfterCommit) {
                awaitUi(scenario) { fixture.requests.size == 2 }
                assertEquals(fixture.requests[0], fixture.requests[1])
                assertEquals(1, fixture.businessWrites)
            } else {
                assertEquals(1, fixture.requests.size)
                scenario.onActivity { fixture.hold!!.complete(Unit) }
                awaitUi(scenario) { fixture.contactState == CaregiverFollowUpState.RESOLVED }
                scenario.onActivity {
                    val field = CaregiverDosePanel::class.java.getDeclaredField("contactDialog").apply { isAccessible = true }
                    assertTrue((field.get(panel) as? androidx.appcompat.app.AlertDialog)?.isShowing != true)
                }
            }
            scenario.onActivity { panel.clear() }
        }
    }

    private class RevocationFixture : CaregiverDashboardRepository, DoseEventRepository {
        val elder = User("isolated-a", "Isolated Elder A", UserRole.ELDER)
        private val scope = RepositoryScope("isolated", "isolated-install", "isolated-caregiver")
        val elderContext = CaregiverElderContext(scope, 1, "isolated-relationship", elder.id, elder.displayName)
        private val now = System.currentTimeMillis()
        private val occurrence = OccurrenceKey("isolated-plan", LocalDate.now(ZoneOffset.UTC).toString(), "08:00")
        private val event = DoseEventState(occurrence, "isolated-event", OccurrenceGenerationEvidence(
            "isolated-generation", occurrence, 1, 1, "Asia/Shanghai", now, 28_800,
            TimeResolutionPolicy.P0_TIME_V1, "isolated-snapshot", now), "isolated-medication",
            MedicationText("Isolated medicine", "", null), now, DoseStatus.TAKEN, DoseStatus.TAKEN,
            emptyList(), serverAcceptedTakenAtEpochMillis = now)
        private val overview = MutableStateFlow(Cached(ElderOverview(elder, emptyList(), listOf(event), null, emptyList()), true, now, false, AccessState.AUTHORIZED))
        private val events = MutableStateFlow(Cached(listOf(event), true, now, false, AccessState.AUTHORIZED))
        val contactTime get() = now
        val contactState get() = overview.value.value.followUps.single().state
        val contacts get() = overview.value.value.followUps
        val submissions = mutableListOf<CaregiverFollowUpOutcome>()
        val requests = mutableListOf<CaregiverFollowUpOutcomeRequest>()
        var hold: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        var failCommittedResponse = false
        var businessWrites = 0
        private val committed = mutableMapOf<String, CaregiverFollowUpView>()
        fun addContact() {
            overview.value = overview.value.copy(value = overview.value.value.copy(followUps = listOf(
                CaregiverFollowUpView(java.util.UUID.randomUUID().toString(), "group", elder.id,
                    listOf(occurrence.stableReminderId()), now, now))))
        }
        fun addGroupedContacts() {
            fun extra(plan: String, name: String) = event.copy(
                occurrence = occurrence.copy(planId = plan), serverEventId = plan,
                generationEvidence = event.generationEvidence.copy(occurrence = occurrence.copy(planId = plan)),
                medicationSnapshot = MedicationText(name, "", null))
            val second = extra("second-plan", "Second medicine")
            val third = extra("third-plan", "Third medicine")
            val all = listOf(event, second, third)
            events.value = events.value.copy(value = all)
            fun followUp(rows: List<DoseEventState>) = CaregiverFollowUpView(
                java.util.UUID.randomUUID().toString(), rows.first().occurrence.planId, elder.id,
                rows.map { it.occurrence.stableReminderId() }, now, now)
            overview.value = overview.value.copy(value = overview.value.value.copy(
                events = all, followUps = listOf(followUp(all.take(2)), followUp(listOf(third)))))
        }
        override suspend fun recordFollowUpOutcome(elderId: String, request: CaregiverFollowUpOutcomeRequest): Outcome<CaregiverFollowUpView> {
            requests += request
            hold?.await()
            committed[request.entryId]?.let { saved ->
                overview.value = overview.value.copy(value = overview.value.value.copy(followUps = contacts.map { if (it.actionId == saved.actionId) saved else it }))
                return Outcome.Success(saved)
            }
            submissions += request.outcome
            businessWrites++
            val old = contacts.first { it.actionId == request.followUpActionId }
            val updated = old.copy(revision = old.revision + 1,
                state = if (request.outcome == CaregiverFollowUpOutcome.UNABLE_TO_CONFIRM)
                    CaregiverFollowUpState.NEEDS_CONTACT else CaregiverFollowUpState.RESOLVED,
                currentOutcome = CaregiverFollowUpOutcomeEntry(request.entryId, old.actionId, elder.id,
                    "isolated-caregiver", request.outcome, null, request.enteredAtEpochMillis,
                    request.enteredAtEpochMillis, old.revision + 1))
            committed[request.entryId] = updated
            if (failCommittedResponse) {
                failCommittedResponse = false
                return Outcome.Failure(RepositoryError.Local(LocalFailureCode.OFFLINE))
            }
            overview.value = overview.value.copy(value = overview.value.value.copy(followUps = contacts.map { if (it.actionId == updated.actionId) updated else it }))
            return Outcome.Success(updated)
        }
        fun revoke() {
            overview.value = overview.value.copy(access = AccessState.REVOKED)
            events.value = events.value.copy(access = AccessState.REVOKED)
        }
        override fun observeOverview(elderId: String, range: LocalDateRange) = overview
        override fun observeEvents(elderId: String, range: LocalDateRange) = events
        override suspend fun refresh(elderId: String, range: LocalDateRange): Outcome<SyncSummary> =
            Outcome.Success(SyncSummary(scope, elder.id, SyncCompletion.COMPLETE, now, null))
        override fun observeLocalAction(actionId: String) = flowOf<LocalActionReceipt?>(null)
        override suspend fun recordAction(occurrence: OccurrenceKey, kind: DoseActionKind): Outcome<LocalActionReceipt> = error("Read-only fixture")
        override suspend fun retryAction(actionId: String): Outcome<RetryQueued> = error("Read-only fixture")
    }

    private fun preview(scene: Int) = Intent().setClassName(context.packageName,
        "${context.packageName}.caregiver.CaregiverNavigationPreviewActivity")
        .putExtra("C3_RECORDS_PREVIEW", true).putExtra("C3_RECORDS_SCENARIO", scene)
    private fun hasStale(activity: AppCompatActivity) = descendants(activity.window.decorView).filterIsInstance<TextView>()
        .any { it.isShown && it.text == it.context.getString(R.string.c3_records_stale) }
    private fun rowCount(activity: AppCompatActivity) = descendants(activity.window.decorView).count { it.id == R.id.c3_record_row }
    private fun descendants(root: View): Sequence<View> = sequence {
        yield(root)
        if (root is ViewGroup) for (index in 0 until root.childCount) yieldAll(descendants(root.getChildAt(index)))
    }
    private fun awaitUi(scenario: ActivityScenario<out AppCompatActivity>, predicate: (AppCompatActivity) -> Boolean) {
        val deadline = android.os.SystemClock.uptimeMillis() + 8_000
        var ready = false
        while (!ready && android.os.SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { ready = predicate(it) }
            if (!ready) Thread.sleep(30)
        }
        assertTrue("UI did not settle", ready)
    }
    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val directory = File(context.getExternalFilesDir(null), "records-round2-evidence").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screenshot.recycle()
    }
}
