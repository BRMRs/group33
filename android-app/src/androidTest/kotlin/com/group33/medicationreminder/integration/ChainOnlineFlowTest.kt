package com.group33.medicationreminder.integration

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.content.FileProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.BuildConfig
import com.group33.medicationreminder.Group33Application
import com.group33.medicationreminder.SharedLoginActivity
import com.group33.medicationreminder.caregiver.CaregiverHomeActivity
import com.group33.medicationreminder.elder.ElderHomeActivity
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.group33.medicationreminder.R
import com.group33.medicationreminder.caregiver.plan.PlanEditorView
import com.group33.medicationreminder.caregiver.caregiverInstant
import com.group33.medicationreminder.core.data.contract.*
import com.group33.medicationreminder.elder.photo.*
import com.group33.shared.contract.*
import com.group33.shared.model.UserRole
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in two-installation causal sequence against the local real service; never a public service. */
class ChainOnlineFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as ChainApplication
    private val repository get() = app.repository
    private val s get() = repository.services
    private val bridge get() = File(app.noBackupFilesDir, "chain-bridge.json")
    private fun read() = JSONObject(bridge.readText())
    private fun write(data: JSONObject) { bridge.writeText(data.toString()) }
    private fun screenshot(activity: Activity, name: String) {
        instrumentation.runOnMainSync {
            val root = descendants(activity.window.decorView).firstOrNull { it is androidx.core.widget.NestedScrollView || it is ScrollView }
            when (root) {
                is androidx.core.widget.NestedScrollView -> root.fullScroll(View.FOCUS_DOWN)
                is ScrollView -> root.fullScroll(View.FOCUS_DOWN)
            }
        }
        instrumentation.waitForIdleSync()
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(app.noBackupFilesDir, "chain-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private suspend fun foreground(type: Class<out Activity>): Activity {
        var result: Activity? = null
        waitUntil { instrumentation.runOnMainSync {
            result = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .firstOrNull { type.isInstance(it) }
        }; result != null }
        return checkNotNull(result)
    }
    private suspend fun launch(): Activity {
        val intent = checkNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        instrumentation.startActivitySync(intent)
        val session = withTimeout(10_000) { s.auth.observeSession().first { it.readiness != AuthReadiness.RESTORING } }
        val activity = foreground(when (session.user?.role) {
            UserRole.ELDER -> ElderHomeActivity::class.java
            UserRole.CAREGIVER -> CaregiverHomeActivity::class.java
            null -> SharedLoginActivity::class.java
        })
        val choice = app.languageSettings.observeChoice().first()
        if (choice != LanguageChoice.FOLLOW_SYSTEM) instrumentation.runOnMainSync {
            assertEquals("Actual Activity locale must match the saved preference",
                if (choice == LanguageChoice.SIMPLIFIED_CHINESE) "zh" else "en",
                androidx.core.os.ConfigurationCompat.getLocales(activity.resources.configuration)[0]?.language)
        }
        return activity
    }
    private fun nav(activity: Activity, id: Int) = instrumentation.runOnMainSync {
        activity.findViewById<View>(id).performClick()
    }
    private suspend fun click(activity: Activity, resource: Int) = waitUntil {
        var clicked = false
        instrumentation.runOnMainSync {
            descendants(activity.window.decorView).filterIsInstance<Button>()
                .firstOrNull { it.text == activity.getString(resource) && it.isShown && it.isEnabled }
                ?.let { clicked = it.performClick() }
        }
        clicked
    }
    private suspend fun ready() = withTimeout(30_000) { s.auth.observeSession().first { it.readiness == AuthReadiness.READY } }
    private fun signInFromUi(roleId: Int) {
        onView(withId(R.id.test_access_button)).perform(ViewActions.scrollTo(), ViewActions.click())
        onView(withId(roleId)).perform(ViewActions.scrollTo(), ViewActions.click())
        onView(withId(R.id.test_sign_in_submit)).perform(ViewActions.scrollTo(), ViewActions.click())
    }

    private fun elderCareAction(resource: Int) {
        onView(withText(resource)).inRoot(isDialog())
            .perform(settleSheet, ViewActions.scrollTo(), settleSheet, ViewActions.click())
    }

    private fun openElderCare() {
        onView(org.hamcrest.Matchers.anyOf(
            withText(R.string.c1_care_settings), withText(R.string.c1_care_settings_pending),
        )).perform(ViewActions.scrollTo(), settleSheet, ViewActions.click())
        // The care settings sheet owns the pairing/relationship actions now, so wait until its
        // connection page is on screen before asking for a control inside it. The old pairing
        // heading stays in the hierarchy as GONE with the same text.
        onView(org.hamcrest.Matchers.allOf(
            withText(R.string.c1_elder_pairing_title), isDisplayed(),
        )).inRoot(isDialog()).check(matches(isDisplayed()))
    }

    /** Wait for bottom-sheet and nested-scroll animations before a physical test tap. */
    private val settleSheet = object : ViewAction {
        override fun getConstraints() = org.hamcrest.Matchers.any(View::class.java)
        override fun getDescription() = "wait for sheet and nested-scroll animations"
        override fun perform(uiController: UiController, view: View) {
            uiController.loopMainThreadForAtLeast(500)
        }
    }

    /** Opens the nested settings detail page that hosts the language control. */
    private suspend fun openCaregiverPreferences(activity: Activity) {
        waitUntil {
            var opened = false
            instrumentation.runOnMainSync {
                activity.findViewById<View>(R.id.c1_settings_preferences_row)?.let {
                    opened = it.isShown && it.performClick()
                }
            }
            opened
        }
        waitUntil {
            var shown = false
            instrumentation.runOnMainSync {
                shown = activity.findViewById<View>(R.id.language_button)?.isShown == true
            }
            shown
        }
    }

    /** Switches the saved language through the settings detail page and its dropdown. */
    private suspend fun switchCaregiverLanguage(activity: Activity, option: Int) {
        openCaregiverPreferences(activity)
        waitUntil {
            var opened = false
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.language_button)?.let {
                    opened = it.isShown && it.isEnabled && it.performClick()
                }
            }
            opened
        }
        onView(withText(option)).check(matches(isDisplayed())).perform(ViewActions.click())
    }

    private suspend fun waitUntil(
        label: String = "condition",
        diagnostic: () -> String = { "" },
        check: suspend () -> Boolean,
    ) {
        try {
            withTimeout(60_000) { while (!check()) delay(50) }
        } catch (timeout: TimeoutCancellationException) {
            throw AssertionError("Timed out waiting for $label; ${diagnostic()}", timeout)
        }
    }
    /** Remote acceptance uses the real Server clock; never advance it past wall time. */
    private suspend fun waitReal(epochMillis: Long, label: String) {
        val deadline = System.currentTimeMillis() + 20 * 60_000
        while (System.currentTimeMillis() < epochMillis) {
            if (System.currentTimeMillis() >= deadline) fail("Real-time wait for $label timed out")
            delay(1000)
        }
    }
    private fun <T> success(outcome: Outcome<T>, operation: String = "repository operation"): T {
        // Only bounded error codes: never log server messages, request IDs or response data.
        val detail = when (val error = (outcome as? Outcome.Failure)?.error) {
            is RepositoryError.Local -> "local=${error.code}"
            is RepositoryError.Remote -> "remote=${error.error.code.takeIf { it.matches(Regex("[A-Z0-9_]{1,64}")) } ?: "UNRECOGNIZED"}, retryable=${error.error.retryable}"
            null -> "success"
        }
        assertTrue("Expected successful $operation ($detail)", outcome is Outcome.Success)
        return (outcome as Outcome.Success).value
    }

    /**
     * Doses from the whole-hour plans created by earlier phases stay respondable for a while.
     * Retire them as taken before a live phase so the expected occurrence is the earliest due
     * group instead of racing an unrelated one.
     */
    private suspend fun retireEarlierDoses(
        trusted: TrustedSessionContext,
        clock: java.time.Clock,
        until: Long,
    ) {
        while (true) {
            val snapshot = success(repository.localElderDoses(trusted, clock)).occurrences
            val due = com.group33.medicationreminder.elder.dueElderDose(snapshot, clock) ?: return
            if (due.plannedAt >= until) return
            val retired = success(repository.localElderDoses(
                trusted, clock, due to DoseActionKind.TAKEN,
            ))
            assertTrue("Earlier due group must accept Taken", retired.actionRecorded)
        }
    }

    @Test fun configureLanguage(): Unit = runBlocking<Unit> {
        val tag = InstrumentationRegistry.getArguments().getString("chainLanguage")
        assumeTrue("Locale setup is explicit", tag != null)
        val choice = if (tag!!.startsWith("zh")) LanguageChoice.SIMPLIFIED_CHINESE else LanguageChoice.ENGLISH
        success(app.languageSettings.setChoice(choice))
        instrumentation.runOnMainSync { Group33Application.applyLanguage(choice, app) }
    }

    @Test fun realOnlinePhase(): Unit = runBlocking<Unit> {
        val phase = InstrumentationRegistry.getArguments().getString("chainPhase")
        assumeTrue("Run using the documented local two-emulator harness", phase != null)
        val realClock = InstrumentationRegistry.getArguments().getString("realClock") == "true"
        when (phase) {
            "elder-login" -> {
                val entry = launch()
                assertTrue(entry is SharedLoginActivity)
                signInFromUi(R.id.test_sign_in_elder)
                val session = ready()
                var original: PairingCodeView? = null
                val transport = object : ChainHttp(BuildConfig.SERVER_URL) {
                    override suspend fun call(method: String, path: String, token: String?, operationId: String?,
                        json: String?, photo: File?, photoType: String?): Reply {
                        val actual = super.call(method, path, token, operationId, json, photo, photoType)
                        if (path == "/api/v1/pairing-codes") println("PAIRING_CODE status=${actual.status}")
                        if (path == "/api/v1/pairing-codes" && actual.status == 201) {
                            original = ContractProtocol.json.decodeFromString(PairingCodeView.serializer(), actual.text())
                            throw IOException("Test pairing response delivery failure")
                        }
                        return actual
                    }
                }
                val fault = ChainRepository(app, BuildConfig.SERVER_URL, http = transport)
                try {
                    withTimeout(10_000) { fault.observeSession().first { it.readiness == AuthReadiness.READY } }
                    val command = success(fault.begin(OnlineCommandKind.ISSUE_PAIRING_CODE, null))
                    val result = fault.issueCode(command)
                    assertTrue(result is OnlineCommandResult.AwaitingConfirmation)
                    assertEquals(command.operationId, result.operationId)
                    val code = checkNotNull(original)
                    write(JSONObject().put("code", code.code).put("codeId", code.id)
                        .put("codeExpiry", code.expiresAtEpochMillis).put("codeOperation", command.operationId)
                        .put("codePid", android.os.Process.myPid()).put("elderId", session.user!!.id)
                        .put("elderName", session.user.displayName))
                } finally { fault.close() }
            }
            "elder-recover-code" -> {
                val b = read()
                val operationId = b.getString("codeOperation")
                assertNotEquals(b.getInt("codePid"), android.os.Process.myPid())
                assertEquals(b.getString("elderId"), ready().user!!.id)
                val activity = launch() as ElderHomeActivity
                val model = checkNotNull(featureModel(activity))
                val before = s.commands.observeCommands().first().single { it.operationId == operationId }
                assertEquals(OnlineCommandState.AWAITING_CONFIRMATION, before.state)
                // A command only starts when the host is idle; let startup recovery settle first.
                withTimeout(30_000) { model.state.first { !it.busy } }
                openElderCare()

                // Repeating Issue must not allocate a new ID or remove the durable recovery entry.
                elderCareAction(R.string.chain_issue)
                waitUntil { model.state.value.message == R.string.chain_not_submitted }
                assertTrue(model.state.value.hasPendingPairing)
                elderCareAction(R.string.chain_recover)
                val state = withTimeout(45_000) { model.state.first { it.code != null && !it.busy } }
                val code = checkNotNull(state.code)
                assertTrue("Recovered code must match the original", b.getString("code") == code.code)
                assertEquals(b.getString("codeId"), code.id)
                assertEquals(b.getLong("codeExpiry"), code.expiresAtEpochMillis)
                val journal = s.commands.observeCommands().first().filter {
                    it.commandKind == OnlineCommandKind.ISSUE_PAIRING_CODE
                }.single()
                assertEquals(operationId, journal.operationId)
                assertEquals(OnlineCommandState.CONFIRMED, journal.state)
                assertEquals(CacheState.APPLIED, journal.cacheState)
                onView(withText(code.code)).inRoot(isDialog()).perform(ViewActions.scrollTo()).check(matches(isDisplayed()))
                listOf("codeId", "codeExpiry", "codeOperation", "codePid").forEach { b.remove(it) }
                write(b)
            }
            "caregiver-request" -> {
                val b = read(); val entry = launch()
                assertTrue(entry is SharedLoginActivity)
                signInFromUi(R.id.test_sign_in_caregiver)
                val session = ready()
                val activity = foreground(CaregiverHomeActivity::class.java)
                nav(activity, R.id.nav_settings)
                waitUntil {
                    var enabled = false
                    instrumentation.runOnMainSync {
                        enabled = activity.findViewById<View>(R.id.pairing_submit_button)?.isEnabled == true
                    }
                    enabled
                }
                instrumentation.runOnMainSync {
                    activity.findViewById<EditText>(R.id.pairing_code_input).setText(b.getString("code"))
                }
                click(activity, R.string.c1_settings_pairing)
                click(activity, R.string.pairing_submit)
                val request = withTimeout(45_000) { s.pairing.observeRequests().first { row ->
                    row.access == AccessState.AUTHORIZED && row.value.any { it.status == PairingRequestStatus.PENDING }
                } }.value.single { it.status == PairingRequestStatus.PENDING }
                assertEquals(b.getString("elderId"), request.elderId)
                val relationships = s.pairing.observeRelationships().first { it.access == AccessState.AUTHORIZED }
                assertTrue(relationships.value.none { it.status == CareRelationshipStatus.ACTIVE })
                assertFalse(CaregiverContextResolver.resolve(session, s.trusted.value, relationships, null) is CaregiverContextState.Active)
                assertTrue(s.photos.loadContent("unknown-photo") is Outcome.Failure)
                assertEquals(AuthReadiness.READY, s.auth.observeSession().first().readiness)
                write(b.put("requestId", request.id).put("caregiverId", session.user!!.id))
            }
            "elder-accept" -> {
                val b = read(); ready()
                val activity = launch() as ElderHomeActivity
                success(s.pairing.refresh())
                waitUntil { s.pairing.observeRequests().first().value.any { it.id == b.getString("requestId") } }
                instrumentation.waitForIdleSync()
                // Pairing commands are ignored while the host is still busy with startup refreshes.
                val model = checkNotNull(featureModel(activity))
                withTimeout(30_000) { model.state.first { !it.busy } }
                openElderCare()
                elderCareAction(R.string.chain_accept)
                val relationship = withTimeout(45_000) { s.pairing.observeRelationships().first { r ->
                    r.access == AccessState.AUTHORIZED && r.value.any { it.status == CareRelationshipStatus.ACTIVE }
                } }.value.single { it.status == CareRelationshipStatus.ACTIVE }
                assertEquals(b.getString("caregiverId"), relationship.caregiverId)
                write(b.put("relationshipId", relationship.id))
            }
            "elder-photo" -> {
                val b = read(); ready(); val activity = launch()
                val monitor = instrumentation.addMonitor(ElderPhotoActivity::class.java.name, null, false)
                click(activity, R.string.photo_title)
                val photoActivity = instrumentation.waitForMonitorWithTimeout(monitor, 5000)
                assertNotNull(photoActivity)
                val source = File(app.cacheDir, "elder-camera/fictional-source.png").apply { parentFile!!.mkdirs() }
                val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
                source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
                val bytes = source.readBytes()
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.elderphotos", source)
                lateinit var model: ElderPhotoSubmitViewModel
                instrumentation.runOnMainSync {
                    model = ViewModelProvider(photoActivity!! as ElderPhotoActivity)[ElderPhotoSubmitViewModel::class.java]
                    model.select(uri.toString())
                }
                withTimeout(10_000) { model.state.first { it.stage == PhotoStage.PREVIEW } }
                instrumentation.runOnMainSync { photoActivity!!.findViewById<View>(R.id.photo_use).performClick() }
                withTimeout(45_000) { model.state.first { it.stage == PhotoStage.CONFIRMED } }
                val record = s.commands.observeCommands().first().single { it.commandKind == OnlineCommandKind.SUBMIT_PHOTO }
                assertEquals(OnlineCommandState.CONFIRMED, record.state)
                assertEquals(CacheState.APPLIED, record.cacheState)
                val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                write(b.put("photoId", record.resultRef!!.id).put("photoHash", hash).put("photoOperation", record.operationId))
                instrumentation.runOnMainSync { photoActivity!!.finish() }
                instrumentation.removeMonitor(monitor)
            }
            "caregiver-plan-ui", "caregiver-capture-plan-ui" -> {
                val b = read(); ready(); val activity = launch()
                success(s.pairing.refresh(), "plan UI pairing refresh")
                success(s.photos.refresh(b.getString("elderId")), "plan UI photo refresh")
                val relationships = s.pairing.observeRelationships().first { it.access == AccessState.AUTHORIZED }
                val active = CaregiverContextResolver.resolve(s.auth.observeSession().first(), s.trusted.value,
                    relationships, b.getString("relationshipId")) as CaregiverContextState.Active
                assertEquals(b.getString("elderId"), active.context.elderId)
                val ownPhoto = phase == "caregiver-capture-plan-ui"
                if (ownPhoto) {
                    val source = File(app.cacheDir, "elder-camera/caregiver-fictional.png").apply { parentFile!!.mkdirs() }
                    val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
                    source.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    image.recycle()
                    val hash = MessageDigest.getInstance("SHA-256").digest(source.readBytes()).joinToString("") { "%02x".format(it) }
                    val uri = FileProvider.getUriForFile(app, "${app.packageName}.elderphotos", source)
                    waitUntil {
                        var clicked = false
                        instrumentation.runOnMainSync {
                            val add = activity.findViewById<View>(R.id.caregiver_new_plan)
                            if (add.isShown) clicked = add.performClick()
                        }
                        clicked
                    }
                    val picker = instrumentation.addMonitor(IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        addDataType("*/*")
                    }, Instrumentation.ActivityResult(Activity.RESULT_OK,
                        Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)), true)
                    try {
                        onView(withText(R.string.c2_photo_source_gallery)).inRoot(isDialog()).perform(ViewActions.click())
                        assertTrue(instrumentation.checkMonitorHit(picker, 1))
                    } finally {
                        instrumentation.removeMonitor(picker)
                    }
                    val camera = foreground(ElderPhotoActivity::class.java) as ElderPhotoActivity
                    lateinit var photoModel: ElderPhotoSubmitViewModel
                    instrumentation.runOnMainSync {
                        photoModel = ViewModelProvider(camera)[ElderPhotoSubmitViewModel::class.java]
                        assertTrue(camera.findViewById<View>(R.id.photo_camera).isShown)
                        assertTrue(camera.findViewById<View>(R.id.photo_choose).isShown)
                    }
                    withTimeout(10_000) { photoModel.state.first { it.stage == PhotoStage.PREVIEW } }
                    click(camera, R.string.c2_photo_continue)
                    val uploaded = withTimeout(20_000) {
                        s.commands.observeCommands().first { rows ->
                            rows.any { it.commandKind == OnlineCommandKind.SUBMIT_PHOTO &&
                                it.state == OnlineCommandState.CONFIRMED && it.cacheState == CacheState.APPLIED }
                        }.single { it.commandKind == OnlineCommandKind.SUBMIT_PHOTO }
                    }
                    assertEquals(active.context.elderId, uploaded.targetId)
                    b.put("photoId", checkNotNull(uploaded.resultRef).id).put("photoHash", hash)
                }
                val content = success(s.photos.loadContent(b.getString("photoId")))
                val hash = content.openStream().use { MessageDigest.getInstance("SHA-256").digest(it.readBytes()) }
                    .joinToString("") { "%02x".format(it) }
                assertEquals(b.getString("photoHash"), hash)
                val nav = activity.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottom_navigation)
                if (!ownPhoto) {
                    waitUntil {
                        var exists = false
                        instrumentation.runOnMainSync {
                            exists = activity.findViewById<View>(R.id.c2_photo_inbox_notice)?.isShown == true &&
                                nav.getBadge(R.id.nav_plans)?.number == 1
                        }
                        exists
                    }
                    instrumentation.runOnMainSync { assertTrue(activity.findViewById<View>(R.id.c2_photo_inbox_notice).performClick()) }
                    waitUntil {
                        var opened = false
                        instrumentation.runOnMainSync {
                            val image = activity.findViewById<ImageView>(R.id.c2_inbox_photo)
                            if (image.isShown && image.isClickable && image.drawable != null) opened = image.performClick()
                        }
                        opened
                    }
                }
                waitUntil {
                    var bound = false
                    instrumentation.runOnMainSync {
                        val editor = descendants(activity.window.decorView).filterIsInstance<PlanEditorView>().single()
                        bound = editor.isShown && descendants(editor).filterIsInstance<EditText>().all { it.isEnabled }
                    }; bound
                }
                instrumentation.runOnMainSync {
                    val editor = descendants(activity.window.decorView).filterIsInstance<PlanEditorView>().single()
                    editor.findViewById<EditText>(R.id.c2_editor_name).setText("Fictional medicine")
                    editor.findViewById<EditText>(R.id.c2_editor_course_days).setText("3")
                    editor.findViewById<EditText>(R.id.c2_editor_daily_doses).setText("1")
                    editor.findViewById<EditText>(R.id.c2_editor_pills).setText("1")
                    descendants(editor).filterIsInstance<CheckBox>().filter { it.visibility == View.VISIBLE }.forEach { it.isChecked = true }
                    val save = descendants(editor).filterIsInstance<Button>()
                        .single { it.text == activity.getString(R.string.c2_plan_save) && it.isShown && it.isEnabled }
                    assertTrue(save.performClick())
                }
                val plans = withTimeout(45_000) { s.plans.observePlans(b.getString("elderId")).first { it.access == AccessState.AUTHORIZED && it.value.isNotEmpty() } }
                assertEquals(1, plans.value.size)
                assertEquals("Asia/Shanghai", plans.value.single().executionTimeZoneId)
                val medicationId = plans.value.single().medicationId
                val dose = withTimeout(20_000) {
                    s.plans.observeMedications(b.getString("elderId"))
                        .first { it.access == AccessState.AUTHORIZED && it.value.any { med -> med.id == medicationId } }
                        .value.single { it.id == medicationId }.dosageText
                }
                assertEquals(activity.getString(R.string.c2_editor_dosage_per_dose, "1"), dose)
                val record = s.commands.observeCommands().first().single { it.commandKind == OnlineCommandKind.CONFIRM_PLAN }
                assertEquals(OnlineCommandState.CONFIRMED, record.state)
                success(s.commands.resume(record.operationId))
                assertEquals(1, s.plans.observePlans(b.getString("elderId")).first().value.size)
                waitUntil {
                    var returned = false
                    instrumentation.runOnMainSync {
                        returned = nav.selectedItemId == R.id.nav_plans && nav.getBadge(R.id.nav_plans) == null &&
                            activity.findViewById<View>(R.id.caregiver_new_plan).isShown &&
                            !activity.findViewById<View>(R.id.c2_photo_inbox_screen).isShown &&
                            descendants(activity.window.decorView).filterIsInstance<PlanEditorView>().none { it.isShown } &&
                            descendants(activity.window.decorView).filterIsInstance<TextView>()
                                .any { it.isShown && it.text.contains("Fictional medicine") }
                    }
                    returned
                }
                write(b.put("planId", plans.value.single().id).put("planOperation", record.operationId).put("doseText", dose)
                    .put("caregiverPid", android.os.Process.myPid()))
                screenshot(activity, "caregiver-plan")
            }
            "caregiver-restart" -> {
                val b = read(); val session = ready()
                assertNotEquals(b.getInt("caregiverPid"), android.os.Process.myPid())
                assertEquals(b.getString("caregiverId"), session.user!!.id)
                // No Activity or refresh yet: these are real Room rows recovered after force-stop.
                val saved = s.plans.observePlans(b.getString("elderId")).first()
                assertTrue(saved.hasLocalData); assertEquals(b.getString("planId"), saved.value.single().id)
                val record = s.commands.observeCommands().first().single { it.operationId == b.getString("planOperation") }
                assertEquals(OnlineCommandState.CONFIRMED, record.state)
                launch()
                success(s.pairing.refresh(), "restart pairing refresh")
                success(s.photos.refresh(b.getString("elderId")), "restart photo refresh")
            }
            "caregiver-browser" -> {
                val b = read(); ready()
                var activity = launch()
                var host: ChainViewModel? = null
                val browserDiagnostic = {
                    val state = host?.state?.value
                    "busy=${state?.busy}, refreshFailed=${state?.sharedDataRefreshFailed}, " +
                        "access=${state?.browser?.access}, loading=${state?.browser?.loading}, " +
                        "observationFailed=${state?.browser?.observationFailed}, plansStale=${state?.browser?.plans?.isStale}"
                }
                waitUntil("browser plan restored", browserDiagnostic) {
                    instrumentation.runOnMainSync { host = featureModel(activity as CaregiverHomeActivity) }
                    host!!.state.value.browser.items.any { it.id == b.getString("planId") }
                }
                instrumentation.runOnMainSync {
                    val row = descendants(activity.window.decorView).filterIsInstance<TextView>()
                        .single { it.isShown && it.text.contains("Fictional medicine") }
                    assertFalse(row.isClickable)
                    assertNull(activity.findViewById<TextView>(R.id.plan_preview_status))
                    assertTrue(descendants(activity.window.decorView).filterIsInstance<PlanEditorView>().none { it.isShown })
                    activity.recreate()
                }
                val previous = activity
                waitUntil("recreated browser Activity shows plan", browserDiagnostic) {
                    activity = foreground(CaregiverHomeActivity::class.java)
                    var selected = false
                    instrumentation.runOnMainSync {
                        host = featureModel(activity as CaregiverHomeActivity)
                        selected = activity !== previous && descendants(activity.window.decorView)
                            .filterIsInstance<TextView>().any {
                                it.isShown && !it.isClickable && it.text.contains("Fictional medicine")
                            }
                    }; selected
                }
                waitUntil("recreated browser refresh completes", browserDiagnostic) {
                    !host!!.state.value.busy && host!!.state.value.browser.plans?.isStale == false
                }
                instrumentation.waitForIdleSync()
                screenshot(activity, "caregiver-browser")
                instrumentation.runOnMainSync {
                    assertTrue(activity.findViewById<View>(R.id.caregiver_new_plan).performClick())
                }
                onView(withText(R.string.c2_photo_source_prompt)).inRoot(isDialog()).check(matches(isDisplayed()))
                onView(withText(R.string.c2_photo_source_no)).inRoot(isDialog()).perform(ViewActions.click())
                waitUntil("managed plan photo decoded", browserDiagnostic) {
                    var readyPhoto = false
                    instrumentation.runOnMainSync {
                        val photo = activity.findViewById<ImageView>(R.id.c2_managed_plan_photo)
                        readyPhoto = photo?.isClickable == true && photo.drawable is android.graphics.drawable.BitmapDrawable
                    }
                    readyPhoto
                }
                instrumentation.runOnMainSync {
                    assertTrue(activity.findViewById<View>(R.id.c2_managed_plan_photo).performClick())
                    assertTrue(descendants(activity.window.decorView).filterIsInstance<PlanEditorView>().none { it.isShown })
                }
                screenshot(activity, "caregiver-photo")
                onView(withId(R.id.c2_managed_plan_large_photo)).inRoot(isDialog()).check(matches(isDisplayed()))
                onView(withText(R.string.c2_manage_plan_close_photo)).inRoot(isDialog()).perform(ViewActions.click())
            }
            "caregiver-navigation" -> {
                val b = read(); ready()
                var activity = launch()
                assertTrue(activity is CaregiverHomeActivity)
                val originalScope = s.scope.value
                waitUntil { var matches = false
                    instrumentation.runOnMainSync { matches = activity.findViewById<TextView>(R.id.current_elder_value).text.toString() == b.getString("elderName") }
                    matches
                }
                nav(activity, R.id.nav_records)
                instrumentation.runOnMainSync {
                    assertEquals(activity.getString(R.string.caregiver_records_title), activity.findViewById<TextView>(R.id.page_title).text.toString())
                    assertTrue(descendants(activity.window.decorView).filterIsInstance<PlanEditorView>().none { it.isShown })
                }
                nav(activity, R.id.nav_settings)
                val wasChinese = androidx.core.os.ConfigurationCompat.getLocales(activity.resources.configuration)[0]?.language == "zh"
                // The redesign nests the language control in a settings detail page and its
                // dropdown, so the old one-tap toggle no longer exists.
                switchCaregiverLanguage(activity,
                    if (wasChinese) R.string.language_english else R.string.c1_settings_chinese_option)
                waitUntil {
                    activity = foreground(CaregiverHomeActivity::class.java)
                    var retained = false
                    instrumentation.runOnMainSync {
                        retained = activity.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottom_navigation).selectedItemId == R.id.nav_settings &&
                            activity.findViewById<Button>(R.id.language_button).text == activity.getString(if (wasChinese) R.string.language_english else R.string.language_chinese)
                    }; retained
                }
                assertEquals(originalScope, s.scope.value)
                switchCaregiverLanguage(activity,
                    if (wasChinese) R.string.c1_settings_chinese_option else R.string.language_english)
                waitUntil {
                    activity = foreground(CaregiverHomeActivity::class.java)
                    var restored = false
                    instrumentation.runOnMainSync { restored = activity.findViewById<Button>(R.id.language_button).text ==
                        activity.getString(if (wasChinese) R.string.language_chinese else R.string.language_english) }
                    restored
                }
                instrumentation.runOnMainSync { (activity as CaregiverHomeActivity).onBackPressedDispatcher.onBackPressed() }
                instrumentation.runOnMainSync {
                    assertEquals(R.id.nav_plans, activity.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottom_navigation).selectedItemId)
                    assertEquals(b.getString("elderName"), activity.findViewById<TextView>(R.id.current_elder_value).text.toString())
                }
            }
            "elder-sees-plan" -> {
                val b = read(); assertEquals(b.getString("elderId"), ready().user!!.id)
                val activity = launch()
                val plans = withTimeout(45_000) { s.plans.observePlans(b.getString("elderId")).first { it.access == AccessState.AUTHORIZED && it.value.isNotEmpty() } }
                assertEquals(b.getString("planId"), plans.value.single().id)
                val dose = b.optString("doseText", activity.getString(R.string.c2_editor_dosage_per_dose, "1"))
                waitUntil { var shown = false
                    instrumentation.runOnMainSync { shown = descendants(activity.window.decorView).filterIsInstance<TextView>()
                        .any { it.text.contains("Fictional medicine") && it.text.contains(dose) && it.text.contains("08:00") }
                        assertTrue(descendants(activity.window.decorView).filterIsInstance<Button>().none {
                            it.isShown && (it.text == activity.getString(R.string.chain_refresh) ||
                                it.text == activity.getString(R.string.chain_recover))
                        })
                        assertTrue(descendants(activity.window.decorView).filterIsInstance<TextView>().none {
                            it.isShown && it.text == activity.getString(R.string.chain_refreshed)
                        })
                    }
                    shown
                }
                screenshot(activity, "elder-plan")
            }
            "caregiver-lost-reply" -> {
                val b = read()
                val transport = object : ChainHttp(BuildConfig.SERVER_URL) {
                    override suspend fun call(method: String, path: String, token: String?, operationId: String?,
                        json: String?, photo: File?, photoType: String?): Reply {
                        val actual = super.call(method, path, token, operationId, json, photo, photoType)
                        // The real service has committed; only delivery to this client is lost.
                        if (path.endsWith("/reminder-plan-confirmations") && actual.status == 201)
                            throw IOException("Test response delivery failure")
                        return actual
                    }
                }
                val fault = ChainRepository(app, BuildConfig.SERVER_URL, http = transport)
                try {
                    withTimeout(10_000) { fault.observeSession().first { it.readiness == AuthReadiness.READY } }
                    success(fault.refresh()); success(fault.refresh(b.getString("elderId")))
                    val before = fault.observePlans(b.getString("elderId")).first().value.size
                    val command = success(fault.begin(OnlineCommandKind.CONFIRM_PLAN, b.getString("elderId")))
                    val draft = ConfirmReminderPlanRequest(b.getString("photoId"), MedicationText("Recovery fixture", "One test unit"),
                        ReminderPlanDraft(listOf("09:00"), java.time.LocalDate.now().toString(), "Asia/Shanghai"),
                        TimeZoneAcknowledgement("Asia/Shanghai", true, "Asia/Shanghai", null))
                    val result = fault.confirm(b.getString("elderId"), draft, command)
                    assertTrue(result is OnlineCommandResult.AwaitingConfirmation)
                    assertEquals(command.operationId, result.operationId)
                    assertEquals(OnlineCommandState.AWAITING_CONFIRMATION,
                        fault.observeCommands().first().single { it.operationId == command.operationId }.state)
                    write(b.put("unknownOperation", command.operationId).put("expectedPlans", before + 1)
                        .put("unknownPid", android.os.Process.myPid()))
                } finally { fault.close() }
            }
            "caregiver-recover" -> {
                val b = read(); ready()
                assertNotEquals(b.getInt("unknownPid"), android.os.Process.myPid())
                val original = b.getString("unknownOperation")
                val before = s.commands.observeCommands().first().single { it.operationId == original }
                assertEquals(OnlineCommandState.AWAITING_CONFIRMATION, before.state)
                val recovered = success(s.commands.resume(original))
                assertEquals(original, recovered.operationId)
                assertEquals(OnlineCommandState.CONFIRMED, recovered.state)
                assertEquals(CacheState.APPLIED, recovered.cacheState)
                val plans = s.plans.observePlans(b.getString("elderId")).first()
                assertEquals(b.getInt("expectedPlans"), plans.value.size)
                success(s.commands.resume(original))
                success(s.photos.refresh(b.getString("elderId")))
                assertEquals(b.getInt("expectedPlans"), s.plans.observePlans(b.getString("elderId")).first().value.size)
            }
            "caregiver-stale-401" -> {
                val held = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
                val once = AtomicBoolean()
                val transport = object : ChainHttp(BuildConfig.SERVER_URL) {
                    override suspend fun call(method: String, path: String, token: String?, operationId: String?,
                        json: String?, photo: File?, photoType: String?): Reply {
                        val actual = super.call(method, path, token, operationId, json, photo, photoType)
                        if (path == "/api/v1/pairing-requests" && once.compareAndSet(false, true)) {
                            held.complete(Unit); release.await()
                            val id = "debug-stale-response"
                            val body = ContractProtocol.json.encodeToString(com.group33.shared.model.ApiError.serializer(),
                                com.group33.shared.model.ApiError("UNAUTHORIZED", "Test stale reply", false, id))
                            return Reply(401, body.toByteArray(), "application/json", null, id)
                        }
                        return actual
                    }
                }
                val fault = ChainRepository(app, BuildConfig.SERVER_URL, http = transport)
                try {
                    withTimeout(10_000) { fault.observeSession().first { it.readiness == AuthReadiness.READY } }
                    val old = fault.services.trusted.value
                    val oldRead = async { fault.refresh() }
                    withTimeout(10_000) { held.await() }
                    success(fault.login(UserRole.CAREGIVER, "Demo Caregiver"))
                    val latest = fault.services.trusted.value
                    assertNotEquals(old, latest)
                    release.complete(Unit)
                    assertTrue(withTimeout(10_000) { oldRead.await() } is Outcome.Failure)
                    assertEquals(AuthReadiness.READY, fault.observeSession().first().readiness)
                    assertEquals(latest, fault.services.trusted.value)
                } finally { release.complete(Unit); fault.close() }
            }
            "caregiver-read-failure" -> {
                val b = read(); val fail = AtomicBoolean()
                val transport = object : ChainHttp(BuildConfig.SERVER_URL) {
                    override suspend fun call(method: String, path: String, token: String?, operationId: String?,
                        json: String?, photo: File?, photoType: String?): Reply {
                        val actual = super.call(method, path, token, operationId, json, photo, photoType)
                        if (path.endsWith("/reminder-plans") && fail.get()) {
                            val id = "debug-unavailable-response"
                            val body = ContractProtocol.json.encodeToString(com.group33.shared.model.ApiError.serializer(),
                                com.group33.shared.model.ApiError("SERVICE_UNAVAILABLE", "Test read failure", true, id))
                            return Reply(503, body.toByteArray(), "application/json", null, id)
                        }
                        return actual
                    }
                }
                val fault = ChainRepository(app, BuildConfig.SERVER_URL, http = transport)
                try {
                    withTimeout(10_000) { fault.observeSession().first { it.readiness == AuthReadiness.READY } }
                    success(fault.refresh()); success(fault.refresh(b.getString("elderId")))
                    val before = fault.observePlans(b.getString("elderId")).first()
                    assertFalse(before.isStale)
                    fail.set(true)
                    assertTrue(fault.refresh(b.getString("elderId")) is Outcome.Failure)
                    val after = fault.observePlans(b.getString("elderId")).first()
                    assertTrue(after.hasLocalData); assertTrue(after.isStale)
                    assertEquals(before.value, after.value)
                    assertEquals(before.lastSuccessfulSyncAtEpochMillis, after.lastSuccessfulSyncAtEpochMillis)
                    assertEquals(AuthReadiness.READY, fault.observeSession().first().readiness)
                } finally { fault.close() }
            }
            "caregiver-recurring-plans" -> {
                val data = read()
                ready()
                val zone = java.time.ZoneId.of("Asia/Shanghai")
                val start = java.time.LocalDate.now(zone).plusDays(8)
                val elderId = data.getString("elderId")
                val rules = listOf(
                    com.group33.shared.contract.PlanRecurrence(weekdays = listOf(start.plusDays(1).dayOfWeek.value)),
                    com.group33.shared.contract.PlanRecurrence(onDays = 2, offDays = 1),
                )
                val ids = rules.mapIndexed { index, rule ->
                    val request = ConfirmReminderPlanRequest(data.getString("photoId"),
                        MedicationText("Recurrence fixture ${index + 1}", "One demo unit"),
                        ReminderPlanDraft(listOf("08:00"), start.toString(), zone.id, start.plusDays(4).toString(), rule),
                        TimeZoneAcknowledgement(zone.id, true, zone.id, null))
                    val command = success(s.commands.begin(OnlineCommandKind.CONFIRM_PLAN, elderId))
                    val result = s.plans.confirm(elderId, request, command)
                    assertTrue("The recurring plan must return a confirmed receipt", result is OnlineCommandResult.Confirmed)
                    (result as OnlineCommandResult.Confirmed).value.plan.also { assertEquals(rule, it.recurrence) }.id
                }
                write(data.put("recurrenceStart", start.toString()).put("weeklyPlan", ids[0]).put("cyclePlan", ids[1]))
            }
            "elder-verify-recurring-plans" -> {
                val data = read()
                ready()
                val elderId = data.getString("elderId")
                val zone = java.time.ZoneId.of("Asia/Shanghai")
                val start = java.time.LocalDate.parse(data.getString("recurrenceStart"))
                val weekly = data.getString("weeklyPlan")
                val cycle = data.getString("cyclePlan")
                success(s.photos.refresh(elderId))
                val plans = s.plans.observePlans(elderId).first().value.associateBy { it.id }
                assertEquals(listOf(start.plusDays(1).dayOfWeek.value), plans.getValue(weekly).recurrence?.weekdays)
                assertEquals(2, plans.getValue(cycle).recurrence?.onDays)
                assertEquals(1, plans.getValue(cycle).recurrence?.offDays)
                val trusted = checkNotNull(s.trusted.value)
                val expected = listOf(setOf(cycle), setOf(weekly, cycle), emptySet(), setOf(cycle))
                expected.forEachIndexed { index, due ->
                    val day = start.plusDays(index.toLong())
                    val time = java.time.Clock.fixed(day.atStartOfDay(zone).toInstant(), zone)
                    val snapshot = success(repository.localElderDoses(trusted, time))
                    assertTrue(snapshot.hasPlanSnapshot)
                    assertEquals(due, snapshot.occurrences.filter {
                        it.key.localDate == day.toString() && it.key.planId in setOf(weekly, cycle)
                    }.map { it.key.planId }.toSet())
                }
            }
            "elder-verify-timed-doses" -> {
                val elderId = read().getString("elderId")
                ready()
                success(s.photos.refresh(elderId))
                val plans = s.plans.observePlans(elderId).first().value
                val plan = plans.single { it.dosageByTime != null }
                val doses = checkNotNull(plan.dosageByTime)
                assertEquals(setOf("08:00", "19:00"), doses.keys)
                assertTrue(doses.getValue("08:00") in setOf("Pills per dose: 1", "每次 1 粒"))
                assertTrue(doses.getValue("19:00") in setOf("Pills per dose: 2", "每次 2 粒"))
                val zone = java.time.ZoneId.of(plan.executionTimeZoneId)
                val day = java.time.LocalDate.now(zone).plusDays(1)
                val time = java.time.Clock.fixed(day.atStartOfDay(zone).toInstant(), zone)
                val snapshot = success(repository.localElderDoses(checkNotNull(s.trusted.value), time))
                assertTrue(snapshot.hasPlanSnapshot)
                assertEquals(doses, snapshot.occurrences.filter {
                    it.key.planId == plan.id && it.key.localDate == day.toString()
                }.associate { it.key.localTime to it.medication.dosageText })
            }
            "caregiver-live-dose-plan" -> {
                val b = read()
                ready()
                val zone = java.time.ZoneId.of("Asia/Shanghai")
                // Earlier chain phases create whole-hour plans (08:00/09:00/19:00). Keep the live
                // dose off the hour so it can never merge into, or queue behind, one of their
                // groups when the chain happens to run near that wall-clock time.
                var scheduled = java.time.ZonedDateTime.now(zone).plusSeconds(100).withSecond(0).withNano(0)
                while (scheduled.minute == 0 || scheduled.plusMinutes(6).minute == 0) {
                    scheduled = scheduled.plusMinutes(1)
                }
                val second = scheduled.plusMinutes(6)
                check(!realClock || second.toLocalDate() == scheduled.toLocalDate()) {
                    "Real-time acceptance must not cross midnight; rerun after 00:10 Asia/Shanghai"
                }
                // Both clock modes must create the same two same-day occurrences; the
                // synthetic-clock path previously created only the first one, so the
                // Snooze/Help phase waited for an occurrence the plan never contained.
                val times = listOf(scheduled.toLocalTime().toString(), second.toLocalTime().toString())
                val elderId = b.getString("elderId")
                val command = success(s.commands.begin(OnlineCommandKind.CONFIRM_PLAN, elderId))
                val request = ConfirmReminderPlanRequest(b.getString("photoId"), MedicationText("Live reminder fixture", "One demo unit"),
                    ReminderPlanDraft(times, scheduled.toLocalDate().toString(), zone.id),
                    TimeZoneAcknowledgement(zone.id, true, zone.id, null))
                val result = s.plans.confirm(elderId, request, command)
                assertTrue("Real plan must be confirmed", result is OnlineCommandResult.Confirmed)
                val plan = (result as OnlineCommandResult.Confirmed).value.plan
                val online = InstrumentationRegistry.getArguments().getString("doseUpload") == "true"
                write(b.put("liveDosePlan", plan.id).put("liveDoseAt", scheduled.toInstant().toEpochMilli())
                    .put("helpDoseAt", second.toInstant().toEpochMilli())
                    .put("verifyDoseUpload", online))
            }
            "elder-live-dose" -> {
                val b = read()
                ready()
                val activity = launch()
                val elderId = b.getString("elderId")
                val planId = b.getString("liveDosePlan")
                val plannedAt = b.getLong("liveDoseAt")
                success(s.photos.refresh(elderId))
                val trusted = checkNotNull(s.trusted.value)
                app.elderDoses.refresh()
                val frozen = success(repository.localElderDoses(trusted, java.time.Clock.systemUTC())).occurrences
                    .single { it.key.planId == planId && it.plannedAt == plannedAt }
                assertNull(frozen.takenAt)

                // Prove AlarmManager owns the exact occurrence PendingIntent, then fire that same
                // platform token under a controlled due instant. CI must not wait for a minute.
                val runtime = com.group33.medicationreminder.core.reminder.ReminderDatabase.open(app).reminders()
                val runtimeGroup = runtime.active().single { it.plannedAtEpochMillis == plannedAt }
                val registration = checkNotNull(runtime.registration(runtimeGroup.groupId))
                assertEquals(listOf(frozen.key.planId), registration.occurrences.map { it.planId })
                val alarmIntent = android.content.Intent(
                    app, com.group33.medicationreminder.core.reminder.ReminderAlarmReceiver::class.java)
                    .setAction(com.group33.medicationreminder.core.reminder.ReminderAlarmReceiver.ACTION_ALARM)
                    .setData(android.net.Uri.parse("group33://reminder/${android.net.Uri.encode(runtimeGroup.groupId)}/alarm/due"))
                    .putExtra(com.group33.medicationreminder.core.reminder.ReminderAlarmReceiver.EXTRA_GROUP_ID,
                        runtimeGroup.groupId)
                    .putExtra(com.group33.medicationreminder.core.reminder.ReminderAlarmReceiver.EXTRA_KIND,
                        com.group33.medicationreminder.core.reminder.ReminderAlarmKind.DUE.name)
                val pendingAlarm = android.app.PendingIntent.getBroadcast(
                    app, 0, alarmIntent,
                    android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE)
                assertNotNull("The due alarm must be registered with AlarmManager", pendingAlarm)
                if (realClock) {
                    val waitDeadline = System.currentTimeMillis() + 5 * 60_000
                    while (System.currentTimeMillis() < plannedAt) {
                        if (System.currentTimeMillis() >= waitDeadline) fail("Real reminder due time not reached")
                        delay(1000)
                    }
                    com.group33.medicationreminder.core.reminder.ReminderCoordinator(app)
                        .triggerDue(runtimeGroup.groupId, System.currentTimeMillis())
                } else {
                    val dueAt = plannedAt + 1
                    val dueClock = java.time.Clock.fixed(
                        java.time.Instant.ofEpochMilli(dueAt), java.time.ZoneOffset.UTC)
                    retireEarlierDoses(trusted, dueClock, plannedAt)
                    app.elderDoses.setClockForTest(dueClock)
                    checkNotNull(pendingAlarm).send()
                }
                withTimeout(45_000) {
                    app.elderDoses.state.first { state -> state.due?.keys?.any { it == frozen.key } == true }
                }
                val manager = app.getSystemService(android.app.NotificationManager::class.java)
                waitUntil { manager.activeNotifications.any {
                    it.notification.channelId == com.group33.medicationreminder.core.reminder.ReminderNotifications.CHANNEL_ID
                } }

                val offlineRecovery = InstrumentationRegistry.getArguments()
                    .getString("offlineActionRecovery") == "true"
                if (offlineRecovery) {
                    setNetworkOffline(true)
                    waitUntil {
                        app.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork == null
                    }
                }

                click(activity, R.string.elder_action_taken)
                waitUntil {
                    var saved = false
                    instrumentation.runOnMainSync {
                        saved = descendants(activity.window.decorView).filterIsInstance<TextView>()
                            .any { it.isShown && it.text == activity.getString(R.string.elder_action_saved_on_device) }
                    }
                    saved
                }
                val taken = success(repository.localElderDoses(trusted, java.time.Clock.systemUTC()))
                val recorded = taken.occurrences.single { it.key == frozen.key }
                assertNotNull(recorded.takenAt)
                assertNull(app.elderDoses.state.value.due)
                waitUntil { manager.activeNotifications.none {
                    it.notification.channelId == com.group33.medicationreminder.core.reminder.ReminderNotifications.CHANNEL_ID
                } }

                val next = taken.occurrences.filter {
                    it.key.planId == planId && it.plannedAt > plannedAt
                }.minByOrNull { it.plannedAt }
                checkNotNull(next) { "The live plan must expose the next occurrence" }
                var localActionId: String? = null
                var localDispatchAttempts: Int? = null
                if (offlineRecovery) {
                    val action = runtime.pendingActions().single()
                    assertEquals(com.group33.medicationreminder.core.reminder.ReminderDispatchState.PENDING.name,
                        action.dispatchState)
                    localActionId = action.actionId
                    localDispatchAttempts = action.dispatchAttempts
                } else if (b.optBoolean("verifyDoseUpload")) {
                    val scope = trusted.scope
                    val scopeId = ChainCache.digest(listOf(scope.environmentId, scope.installationId, scope.userId)
                        .joinToString("") { "${it.length}:$it" })
                    val cache = ChainCache.open(app)
                    try {
                        waitUntil {
                            assertTrue("The server must accept the queued action",
                                cache.documents().readKind(scopeId, "elder-dose-action-needs-attention", 1).isEmpty())
                            cache.documents().readKind(scopeId, "elder-dose-action-synced", 2).size == 1
                        }
                    } finally { cache.close() }
                } else {
                    // Local-only snooze check for the non-upload variant; the upload variant
                    // exercises snooze through the real Server path in the next phase.
                    val instant = java.time.Instant.ofEpochMilli(next.plannedAt + 1)
                    val clock = java.time.Clock.fixed(instant, java.time.ZoneOffset.UTC)
                    val futureGroup = checkNotNull(com.group33.medicationreminder.elder.dueElderDose(taken.occurrences, clock))
                    assertTrue(futureGroup.keys.contains(next.key))
                    val snooze = success(repository.localElderDoses(trusted, clock, futureGroup to DoseActionKind.REMIND_LATER))
                    assertTrue(snooze.actionRecorded)
                    val snoozed = snooze.occurrences.single { it.key == next.key }
                    assertEquals(next.plannedAt + 600_001L, snoozed.snoozedUntil)
                    assertEquals(next.plannedAt, snoozed.plannedAt)
                    assertFalse(success(repository.localElderDoses(trusted, clock,
                        futureGroup to DoseActionKind.REMIND_LATER)).actionRecorded)
                }
                write(b.put("localTakenAt", recorded.takenAt).put("localDosePid", android.os.Process.myPid())
                    .put("localDoseGroupId", runtimeGroup.groupId)
                    .put("liveDoseLocalDate", frozen.key.localDate)
                    .put("liveDoseLocalTime", frozen.key.localTime)
                    .put("localNextDoseAt", next.plannedAt)
                    .put("localNextDoseLocalDate", next.key.localDate)
                    .put("localNextDoseLocalTime", next.key.localTime)
                    .apply { if (localActionId != null) {
                        put("localDoseActionId", localActionId)
                        put("localDoseDispatchAttempts", localDispatchAttempts)
                    } })
            }
            "elder-live-dose-restart" -> {
                val b = read()
                ready()
                assertNotEquals(b.getInt("localDosePid"), android.os.Process.myPid())
                val trusted = checkNotNull(s.trusted.value)
                val occurrences = success(repository.localElderDoses(trusted, java.time.Clock.systemUTC())).occurrences
                assertEquals(b.getLong("localTakenAt"), occurrences.single {
                    it.key.planId == b.getString("liveDosePlan") && it.plannedAt == b.getLong("liveDoseAt")
                }.takenAt)
                if (InstrumentationRegistry.getArguments().getString("offlineActionRecovery") == "true") {
                    val actionId = b.getString("localDoseActionId")
                    val dao = com.group33.medicationreminder.core.reminder.ReminderDatabase.open(app).reminders()
                    val work = androidx.work.WorkManager.getInstance(app)
                    var lastRecoveryObservation = ""
                    // Exercise the real WorkManager network constraint and 15-second retry backoff;
                    // this is bounded below one minute and does not wait for a scheduled dose time.
                    val recoveryDeadline = android.os.SystemClock.elapsedRealtime() + 55_000
                    while (true) {
                        val action = dao.action(actionId)
                        val infos = work.getWorkInfosForUniqueWork("reminder-action-$actionId")
                            .get(10, java.util.concurrent.TimeUnit.SECONDS)
                        lastRecoveryObservation = listOf(
                            infos.singleOrNull()?.state,
                            infos.singleOrNull()?.runAttemptCount,
                            action?.dispatchState,
                            action?.dispatchAttempts,
                            s.auth.observeSession().first().readiness,
                            s.trusted.value != null,
                            app.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork != null,
                        ).joinToString(":")
                        if (action?.dispatchState ==
                            com.group33.medicationreminder.core.reminder.ReminderDispatchState.ACKNOWLEDGED.name) break
                        if (android.os.SystemClock.elapsedRealtime() >= recoveryDeadline) {
                            fail("Cold recovery stalled: $lastRecoveryObservation")
                        }
                        delay(100)
                    }
                    val acceptedAction = checkNotNull(dao.action(actionId))
                    assertTrue("Cold start must dispatch the durable offline action",
                        acceptedAction.dispatchAttempts > b.getInt("localDoseDispatchAttempts"))
                    assertEquals(b.getString("localDoseGroupId"), acceptedAction.groupId)
                    val registration = checkNotNull(dao.registration(acceptedAction.groupId))
                    val member = registration.occurrences.single()
                    assertEquals(b.getString("liveDosePlan"), member.planId)
                    assertEquals(b.getString("liveDoseLocalDate"), member.localDate)
                    assertEquals(b.getString("liveDoseLocalTime"), member.localTime)
                    val scope = trusted.scope
                    val scopeId = ChainCache.digest(listOf(scope.environmentId, scope.installationId, scope.userId)
                        .joinToString("") { "${it.length}:$it" })
                    val cache = ChainCache.open(app)
                    try {
                        assertTrue(cache.documents().readKind(scopeId, "elder-dose-action-needs-attention", 1).isEmpty())
                        assertEquals(actionId, cache.documents().readKind(scopeId, "elder-dose-action-synced", 2)
                            .single().let { ContractProtocol.json.decodeFromString(
                                com.group33.medicationreminder.elder.LocalElderAction.serializer(), it.body).id })
                    } finally { cache.close() }
                }
            }
            "elder-live-snooze-help" -> {
                val b = read()
                ready()
                val activity = launch()
                val planId = b.getString("liveDosePlan")
                val nextAt = b.optLong("helpDoseAt", b.getLong("localNextDoseAt"))
                println("REAL_SNOOZE nextAt=$nextAt now=${System.currentTimeMillis()} realClock=$realClock")
                val trusted = checkNotNull(s.trusted.value)
                val runtime = com.group33.medicationreminder.core.reminder.ReminderDatabase.open(app).reminders()
                val nextClock = java.time.Clock.fixed(
                    java.time.Instant.ofEpochMilli(nextAt + 1), java.time.ZoneOffset.UTC)
                if (realClock) {
                    waitReal(nextAt, "second occurrence")
                    app.elderDoses.refresh()
                } else {
                    retireEarlierDoses(trusted, nextClock, nextAt)
                    app.elderDoses.setClockForTest(nextClock)
                    app.elderDoses.refresh()
                }
                val nextDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
                while (app.elderDoses.state.value.due?.occurrences?.any { it.plannedAt == nextAt } != true) {
                    if (android.os.SystemClock.elapsedRealtime() >= nextDeadline) {
                        val snapshot = success(repository.localElderDoses(trusted, nextClock)).occurrences
                        fail("No due for nextAt=$nextAt state=${app.elderDoses.state.value} " +
                            "occurrences=${snapshot.map { it.plannedAt to it.snoozedUntil to it.takenAt }}")
                    }
                    delay(100)
                }
                val snoozeGroup = runtime.active().single { it.plannedAtEpochMillis == nextAt }
                if (checkNotNull(runtime.find(snoozeGroup.groupId)).state !=
                    com.group33.medicationreminder.core.reminder.ReminderState.RINGING.name) {
                    com.group33.medicationreminder.core.reminder.ReminderCoordinator(app)
                        .triggerDue(snoozeGroup.groupId,
                            if (realClock) System.currentTimeMillis() else nextAt + 1)
                }
                val ringDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
                while (runtime.find(snoozeGroup.groupId)?.state !=
                    com.group33.medicationreminder.core.reminder.ReminderState.RINGING.name) {
                    if (android.os.SystemClock.elapsedRealtime() >= ringDeadline) {
                        fail("Group did not ring: row=${runtime.find(snoozeGroup.groupId)} " +
                            "due=${app.elderDoses.state.value.due}")
                    }
                    delay(100)
                }
                val buttonDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
                while (true) {
                    var ready = false
                    var enabled = false
                    instrumentation.runOnMainSync {
                        val button = activity.findViewById<Button>(R.id.due_remind_later_button)
                        ready = button != null && button.isShown
                        enabled = button?.isEnabled == true
                    }
                    if (ready && enabled) break
                    if (android.os.SystemClock.elapsedRealtime() >= buttonDeadline) {
                        fail("Remind button not ready: shown=$ready enabled=$enabled " +
                            "due=${app.elderDoses.state.value.due}")
                    }
                    delay(100)
                }
                instrumentation.runOnMainSync {
                    activity.findViewById<Button>(R.id.due_remind_later_button).performClick()
                }
                var snoozeAction: com.group33.medicationreminder.core.reminder.ReminderActionRow? = null
                val actionDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
                while (snoozeAction == null) {
                    val actions = runtime.actionsForGroup(snoozeGroup.groupId)
                    // A resumed/retried phase can see more than one snooze action; use the latest.
                    snoozeAction = actions.filter {
                        it.kind == com.group33.medicationreminder.core.reminder.ReminderActionKind.SNOOZE.name
                    }.maxByOrNull { it.recordedAtEpochMillis }
                    if (snoozeAction == null && android.os.SystemClock.elapsedRealtime() >= actionDeadline) {
                        fail("Snooze was not recorded: actions=${actions.map { it.kind to it.dispatchState }} " +
                            "due=${app.elderDoses.state.value.due} session=${app.elderDoses.state.value.session}")
                    }
                    delay(100)
                }
                val snoozeRecord = checkNotNull(snoozeAction)
                val ackDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
                while (runtime.action(snoozeRecord.actionId)?.dispatchState !=
                    com.group33.medicationreminder.core.reminder.ReminderDispatchState.ACKNOWLEDGED.name) {
                    if (android.os.SystemClock.elapsedRealtime() >= ackDeadline) {
                        fail("Snooze was not acknowledged: ${runtime.action(snoozeRecord.actionId)}")
                    }
                    delay(100)
                }
                val snoozedUntil = snoozeRecord.recordedAtEpochMillis + 600_000L
                if (realClock) {
                    waitReal(snoozedUntil, "snoozed occurrence")
                    app.elderDoses.refresh()
                } else {
                    val helpAt = snoozedUntil + 1
                    app.elderDoses.setClockForTest(java.time.Clock.fixed(
                        java.time.Instant.ofEpochMilli(helpAt), java.time.ZoneOffset.UTC))
                    app.elderDoses.refresh()
                }
                val helpAt = if (realClock) System.currentTimeMillis() else snoozedUntil + 1
                val helpDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
                while (app.elderDoses.state.value.due?.occurrences?.any { it.plannedAt == nextAt } != true) {
                    if (android.os.SystemClock.elapsedRealtime() >= helpDeadline) {
                        fail("No snoozed due for nextAt=$nextAt helpAt=$helpAt state=${app.elderDoses.state.value} " +
                            "rows=${runtime.active().map { it.plannedAtEpochMillis to it.state to it.snoozedUntilEpochMillis }}")
                    }
                    delay(100)
                }
                val groupRow = runtime.active().single { it.plannedAtEpochMillis == nextAt }
                // With the real wall clock the scheduled alarm can claim and ring the group
                // before this explicit trigger. Accept either path, but require a ringing group.
                if (runtime.find(groupRow.groupId)?.state !=
                    com.group33.medicationreminder.core.reminder.ReminderState.RINGING.name) {
                    com.group33.medicationreminder.core.reminder.ReminderCoordinator(app)
                        .triggerDue(groupRow.groupId, helpAt)
                }
                val helpRingDeadline = android.os.SystemClock.elapsedRealtime() + 45_000
                while (runtime.find(groupRow.groupId)?.state !=
                    com.group33.medicationreminder.core.reminder.ReminderState.RINGING.name) {
                    if (android.os.SystemClock.elapsedRealtime() >= helpRingDeadline) {
                        fail("Snoozed group did not ring: ${runtime.find(groupRow.groupId)}")
                    }
                    delay(100)
                }
                val notification = com.group33.medicationreminder.core.reminder.ReminderNotifications.build(
                    app, checkNotNull(runtime.find(groupRow.groupId)))
                // The notification uses the durable app locale; Help is always the final action
                // after Taken and the optional Snooze, so do not depend on the test process locale.
                val helpAction = notification.actions.last()
                setNetworkOffline(true)
                val offlineDeadline = android.os.SystemClock.elapsedRealtime() + 60_000
                while (app.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork != null) {
                    if (android.os.SystemClock.elapsedRealtime() >= offlineDeadline) {
                        fail("Elder network did not become offline")
                    }
                    delay(200)
                }
                helpAction.actionIntent.send()
                var help: com.group33.medicationreminder.core.reminder.ReminderActionRow? = null
                val helpRecordDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
                while (help == null) {
                    val actions = runtime.actionsForGroup(groupRow.groupId)
                    help = actions.firstOrNull {
                        it.kind == com.group33.medicationreminder.core.reminder.ReminderActionKind.HELP.name
                    }
                    if (help == null && android.os.SystemClock.elapsedRealtime() >= helpRecordDeadline) {
                        fail("Help was not recorded: actions=${actions.map { it.kind to it.dispatchState }} " +
                            "row=${runtime.find(groupRow.groupId)} titles=${notification.actions.map { it.title }}")
                    }
                    delay(100)
                }
                val helpActionRow = checkNotNull(help)
                assertEquals(com.group33.medicationreminder.core.reminder.ReminderDispatchState.PENDING.name,
                    helpActionRow.dispatchState)
                assertEquals(groupRow.groupId, helpActionRow.groupId)
                assertEquals(planId, checkNotNull(runtime.registration(groupRow.groupId)).occurrences.single().planId)
                write(b.put("helpActionId", helpActionRow.actionId)
                    .put("helpGroupId", groupRow.groupId)
                    .put("helpDoseAt", nextAt)
                    .put("helpLocalDate", b.getString("localNextDoseLocalDate"))
                    .put("helpLocalTime", b.getString("localNextDoseLocalTime"))
                    .put("helpPid", android.os.Process.myPid())
                    .put("helpActionAt", helpActionRow.recordedAtEpochMillis)
                    .put("snoozedUntil", snoozedUntil))
            }
            "elder-live-help-restart" -> {
                val b = read()
                ready()
                assertNotEquals(b.getInt("helpPid"), android.os.Process.myPid())
                val actionId = b.getString("helpActionId")
                val runtime = com.group33.medicationreminder.core.reminder.ReminderDatabase.open(app).reminders()
                val deadline = android.os.SystemClock.elapsedRealtime() + 55_000
                while (true) {
                    if (runtime.action(actionId)?.dispatchState ==
                        com.group33.medicationreminder.core.reminder.ReminderDispatchState.ACKNOWLEDGED.name) break
                    if (android.os.SystemClock.elapsedRealtime() >= deadline) {
                        fail("Cold Help recovery stalled")
                    }
                    delay(100)
                }
                val action = checkNotNull(runtime.action(actionId))
                assertEquals(com.group33.medicationreminder.core.reminder.ReminderActionKind.HELP.name, action.kind)
                assertEquals(b.getString("helpGroupId"), action.groupId)
                val registration = checkNotNull(runtime.registration(action.groupId))
                assertEquals(b.getLong("helpDoseAt"), registration.group.plannedAtEpochMillis)
                assertEquals(b.getString("helpLocalDate"), registration.occurrences.single().localDate)
                assertEquals(b.getString("helpLocalTime"), registration.occurrences.single().localTime)
            }
            "caregiver-sees-taken" -> {
                val b = read()
                ready()
                val activity = launch()
                success(s.pairing.refresh())
                val elderId = b.getString("elderId")
                val date = java.time.Instant.ofEpochMilli(b.getLong("liveDoseAt"))
                    .atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate().toString()
                val helpDate = java.time.Instant.ofEpochMilli(b.getLong("helpDoseAt"))
                    .atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate().toString()
                val range = LocalDateRange(minOf(date, helpDate), maxOf(date, helpDate))
                val planId = b.getString("liveDosePlan")
                var accepted: DoseEventState? = null
                println("Checking accepted server dose")
                waitUntil {
                    success(repository.refresh(elderId, range))
                    accepted = repository.observeEvents(elderId, range).first().value.singleOrNull {
                        it.occurrence.planId == planId && it.lastAcceptedStatus == com.group33.shared.model.DoseStatus.TAKEN
                    }
                    accepted != null
                }
                val acceptedEvent = checkNotNull(accepted)
                assertEquals(b.getString("liveDoseLocalDate"), acceptedEvent.occurrence.localDate)
                assertEquals(b.getString("liveDoseLocalTime"), acceptedEvent.occurrence.localTime)
                assertEquals(b.getLong("localTakenAt"), acceptedEvent.serverAcceptedTakenAtEpochMillis)
                println("Checking accepted Snooze and pending Help follow-up")
                waitUntil {
                    success(repository.refresh(elderId, range))
                    val snoozed = repository.observeEvents(elderId, range).first().value.singleOrNull {
                        it.occurrence.localDate == b.getString("helpLocalDate") &&
                            it.occurrence.localTime == b.getString("helpLocalTime")
                    }
                    // The service's current status returns to DUE once the ten-minute snooze
                    // expires; the real-clock run reaches this check after that expiry.
                    snoozed != null && (snoozed.lastAcceptedStatus == com.group33.shared.model.DoseStatus.SNOOZED ||
                        System.currentTimeMillis() >= b.getLong("snoozedUntil"))
                }
                val helpActionId = b.getString("helpActionId")
                val overview = withTimeout(45_000) {
                    repository.observeOverview(elderId, range).first { cached ->
                        cached.value.followUps.any { it.actionId == helpActionId }
                    }
                }
                val followUp = overview.value.followUps.single { it.actionId == helpActionId }
                assertEquals(com.group33.shared.contract.CaregiverFollowUpState.NEEDS_CONTACT, followUp.state)
                assertEquals(b.getLong("helpActionAt"), followUp.occurredAtEpochMillis)
                fun hasAcceptedText(): Boolean {
                    var found = false
                    instrumentation.runOnMainSync {
                        val reportTime = activity.getString(R.string.c3_records_report_time,
                            activity.caregiverInstant(b.getLong("localTakenAt"), minutePrecision = true))
                        val sourcedTime = activity.getString(R.string.c3_records_server_state, reportTime)
                        val expected = listOf("Live reminder fixture", activity.getString(R.string.c3_records_taken),
                            sourcedTime).joinToString(". ")
                        found = descendants(activity.window.decorView).any { row ->
                            row.isShown && row.id == R.id.c3_record_row && row.contentDescription == expected &&
                                row.findViewById<TextView>(R.id.c3_record_medication).text.toString() == "Live reminder fixture" &&
                                row.findViewById<TextView>(R.id.c3_record_time).text.toString() == sourcedTime &&
                                row.findViewById<TextView>(R.id.c3_record_status).text.toString() == activity.getString(R.string.c3_records_taken)
                        }
                    }
                    return found
                }
                fun hasNeedsContactText(): Boolean {
                    var found = false
                    instrumentation.runOnMainSync {
                        found = descendants(activity.window.decorView).filterIsInstance<TextView>()
                            .any { it.isShown && it.text.contains(activity.getString(R.string.c3_records_contact)) }
                    }
                    return found
                }
                println("Checking accepted reports and Help follow-up on Records")
                nav(activity, R.id.nav_records)
                // The redesigned Records page refreshes when it is shown; the old
                // "Check medication records" button no longer exists in this screen.
                waitUntil { hasAcceptedText() && hasNeedsContactText() }
                nav(activity, R.id.nav_plans)
                waitUntil { !hasAcceptedText() && !hasNeedsContactText() }
                instrumentation.runOnMainSync {
                    val removed = listOf(R.string.chain_refresh, R.string.chain_recover,
                        R.string.dose_records_refresh, R.string.c3_records_refresh)
                        .map(activity::getString)
                    assertTrue(descendants(activity.window.decorView).filterIsInstance<Button>()
                        .none { it.isShown && it.text.toString() in removed })
                }
            }
            "elder-revoke" -> {
                val b = read(); ready()
                val activity = launch() as ElderHomeActivity
                success(s.pairing.refresh()); instrumentation.waitForIdleSync()
                // Revoke is ignored while the host is still busy with startup refreshes.
                val model = checkNotNull(featureModel(activity))
                withTimeout(30_000) { model.state.first { !it.busy } }
                openElderCare()
                elderCareAction(R.string.c1_account_relationships)
                elderCareAction(R.string.chain_revoke)
                // A remote confirm can return REFRESH_REQUIRED, so refresh while polling.
                withTimeout(45_000) {
                    while (true) {
                        success(s.pairing.refresh())
                        val rows = s.pairing.observeRelationships().first()
                        if (rows.access == AccessState.AUTHORIZED && rows.value.any {
                                it.id == b.getString("relationshipId") &&
                                    it.status == CareRelationshipStatus.REVOKED
                            }) break
                        delay(1_000)
                    }
                }
            }
            "caregiver-denied" -> {
                val b = read(); ready(); val activity = launch(); success(s.pairing.refresh())
                assertTrue(s.photos.loadContent(b.getString("photoId")) is Outcome.Failure)
                assertTrue(s.photos.refresh(b.getString("elderId")) is Outcome.Failure)
                if (b.optBoolean("verifyDoseUpload")) {
                    val date = java.time.Instant.ofEpochMilli(b.getLong("liveDoseAt"))
                        .atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate().toString()
                    assertTrue(repository.refresh(b.getString("elderId"), LocalDateRange(date, date)) is Outcome.Failure)
                }
                assertEquals(AuthReadiness.READY, s.auth.observeSession().first().readiness)
                val clearDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
                var clearObservation = ""
                while (true) {
                    var cleared = false
                    instrumentation.runOnMainSync {
                        val editorShown = descendants(activity.window.decorView)
                            .filterIsInstance<PlanEditorView>().any { it.isShown }
                        val oldTextPresent = descendants(activity.window.decorView).filterIsInstance<TextView>()
                            .any { it.text.contains("Fictional medicine") }
                        val elderText = activity.findViewById<TextView>(R.id.current_elder_value).text.toString()
                        val expected = activity.getString(R.string.caregiver_no_current_elder)
                        clearObservation = "$editorShown:$oldTextPresent:${elderText == expected}"
                        cleared = !editorShown && !oldTextPresent && elderText == expected
                    }
                    if (cleared) break
                    if (android.os.SystemClock.elapsedRealtime() >= clearDeadline) {
                        fail("Revoked context remained visible: $clearObservation")
                    }
                    delay(50)
                }
                nav(activity, R.id.nav_settings)
                click(activity, R.string.chain_logout)
                foreground(SharedLoginActivity::class.java)
                assertEquals(AuthReadiness.SIGNED_OUT, s.auth.observeSession().first().readiness)
                assertNull(s.trusted.value)
            }
            else -> error("Unknown integration phase")
        }
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).use { descriptor ->
            java.io.FileInputStream(descriptor.fileDescriptor).use { it.readBytes() }
        }
    }

    private fun setNetworkOffline(enabled: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            shell("cmd connectivity airplane-mode ${if (enabled) "enable" else "disable"}")
        } else {
            val state = if (enabled) "disable" else "enable"
            shell("svc wifi $state")
            shell("svc data $state")
        }
    }
}
