package com.group33.medicationreminder.integration

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.group33.medicationreminder.BuildConfig
import com.group33.medicationreminder.caregiver.plan.PlanBrowserState
import com.group33.medicationreminder.caregiver.plan.PlanSaveStatus
import com.group33.medicationreminder.caregiver.plan.PlanSaveViewModel
import com.group33.medicationreminder.caregiver.plan.medicationPlanGroups
import com.group33.medicationreminder.caregiver.plan.storedPlanForm
import com.group33.medicationreminder.core.data.contract.AccessState
import com.group33.medicationreminder.core.data.contract.CacheState
import com.group33.medicationreminder.core.data.contract.OnlineCommandKind
import com.group33.medicationreminder.core.data.contract.OnlineCommandResult
import com.group33.medicationreminder.core.data.contract.Outcome
import com.group33.medicationreminder.core.data.contract.PhotoSource
import com.group33.medicationreminder.core.data.contract.RepositoryError
import com.group33.shared.contract.ConfirmReminderPlanRequest
import com.group33.shared.contract.MedicationText
import com.group33.shared.contract.PlanRecurrence
import com.group33.shared.contract.ReminderPlanDraft
import com.group33.shared.contract.TimeZoneAcknowledgement
import com.group33.shared.model.UserRole
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class CaregiverPlanManagementOnlineTest {
    @Test fun updatesAndDeletesTheSelectedPlanOnTheServer() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val url = BuildConfig.DEBUG_SERVER_URL
        assumeTrue("Use an isolated local test server", url.startsWith("http://127.0.0.1:") &&
            InstrumentationRegistry.getArguments().getString("c2PlanLifecycle") == "true")
        val context = instrumentation.targetContext
        val elder = DebugChainRepository(context, url, namespace = "plan-test-elder-${UUID.randomUUID()}")
        val caregiver = DebugChainRepository(context, url, namespace = "plan-test-caregiver-${UUID.randomUUID()}")
        try {
            val elderId = success(elder.login(UserRole.ELDER, "Plan fixture elder")).id
            success(caregiver.login(UserRole.CAREGIVER, "Plan fixture caregiver"))
            val code = confirmed(elder.issueCode(success(elder.begin(OnlineCommandKind.ISSUE_PAIRING_CODE, null)))).code
            val request = confirmed(caregiver.requestPairing(code,
                success(caregiver.begin(OnlineCommandKind.REQUEST_PAIRING, null))))
            success(elder.refresh())
            confirmed(elder.respond(request.id, true, success(elder.begin(OnlineCommandKind.RESPOND_PAIRING, request.id))))
            success(caregiver.refresh())
            val bytes = ByteArrayOutputStream().use { stream ->
                val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.CYAN)
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                bitmap.recycle()
                stream.toByteArray()
            }
            val photo = confirmed(elder.submit(object : PhotoSource {
                override val contentType = "image/png"
                override val byteCount = bytes.size.toLong()
                override val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                override fun openStream() = bytes.inputStream()
            }, success(elder.begin(OnlineCommandKind.SUBMIT_PHOTO, null))))
            success(caregiver.refresh(elderId))

            val zone = ZoneId.of("Asia/Shanghai")
            val start = LocalDate.now(zone).plusDays(8)
            val ack = TimeZoneAcknowledgement(zone.id, false, zone.id, zone.id)
            val doseText = mapOf("08:00" to "每次 1 粒", "19:00" to "每次 2 粒")
            val cycle = PlanRecurrence(onDays = 2, offDays = 1)
            suspend fun create(text: MedicationText, draft: ReminderPlanDraft) = confirmed(caregiver.confirm(
                elderId, ConfirmReminderPlanRequest(photo.id, text, draft, ack),
                success(caregiver.begin(OnlineCommandKind.CONFIRM_PLAN, elderId)),
            ))
            val first = create(MedicationText("Fixture medicine", "按时段剂量", "原备注"),
                ReminderPlanDraft(doseText.keys.toList(), start.toString(), zone.id,
                    start.plusDays(8).toString(), cycle, doseText))
            val second = create(MedicationText("Fixture medicine", "custom dosage text"),
                ReminderPlanDraft(listOf("12:00"), start.toString(), zone.id))
            suspend fun overview() = PlanBrowserState(
                plans = caregiver.observePlans(elderId).first(), medications = caregiver.observeMedications(elderId).first(),
                access = AccessState.AUTHORIZED,
            ).medicationPlanGroups()
            assertEquals(setOf(first.plan.id, second.plan.id), overview().single().entries.map { it.plan.id }.toSet())
            val original = storedPlanForm(context, first.plan, first.medication)
            assertEquals(listOf("1", "2"), original.dose?.perTimeAmounts)
            assertNull(storedPlanForm(context, second.plan, second.medication).dose)
            val scope = checkNotNull(caregiver.services.scope.value)
            fun edit() = PlanSaveViewModel(elderId, scope, caregiver, caregiver, first.plan)
            val revisedDosage = doseText + ("19:00" to "每次 3 粒")
            val updated = original.copy(instructions = "更新后的备注", dosageByTime = revisedDosage,
                dose = original.dose?.copy(perTimeAmounts = listOf("1", "3")))
            val edit = edit()
            edit.save(updated, null, ack)
            assertEquals(edit.state.value.error.toString(), PlanSaveStatus.CONFIRMED, edit.state.value.status)
            assertEquals(CacheState.APPLIED, edit.state.value.cacheState)
            val stale = edit()
            stale.save(updated.copy(instructions = "过期更改"), null, ack)
            assertEquals(PlanSaveStatus.REJECTED, stale.state.value.status)
            assertEquals("PLAN_VERSION_CONFLICT", (stale.state.value.error as RepositoryError.Remote).error.code)
            success(elder.refresh(elderId))
            val changed = elder.observePlans(elderId).first().value.single { it.id == first.plan.id }
            assertEquals(first.plan.revision + 1, changed.revision)
            assertEquals(cycle, changed.recurrence)
            assertEquals(revisedDosage, changed.dosageByTime)
            assertEquals("更新后的备注", elder.observeMedications(elderId).first().value.single { it.id == changed.medicationId }.instructions)

            val removal = PlanSaveViewModel(elderId, scope, caregiver, caregiver, changed, removing = true)
            removal.deactivate()
            assertEquals(removal.state.value.error.toString(), PlanSaveStatus.CONFIRMED, removal.state.value.status)
            assertEquals(CacheState.APPLIED, removal.state.value.cacheState)
            assertEquals(second.plan.id, overview().single().entries.single().plan.id)
            success(elder.refresh(elderId))
            val after = elder.observePlans(elderId).first().value.associateBy { it.id }
            assertFalse(after.getValue(first.plan.id).active)
            assertTrue(after.getValue(second.plan.id).active)
        } finally {
            caregiver.close()
            elder.close()
        }
    }

    private fun <T> success(result: Outcome<T>): T = (result as? Outcome.Success)?.value
        ?: throw AssertionError("Fixture repository call failed")

    private fun <T> confirmed(result: OnlineCommandResult<T>): T {
        assertTrue("Expected a confirmed operation, received ${result.status}", result is OnlineCommandResult.Confirmed)
        result as OnlineCommandResult.Confirmed
        assertEquals(CacheState.APPLIED, result.cacheState)
        return result.value
    }
}
