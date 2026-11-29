package com.group33.server.plan

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.group33.server.pairing.PairingHttpFixture
import com.group33.server.photo.storage.PhotoObjectException
import com.group33.server.photo.storage.PhotoObjectFailure
import com.group33.server.photo.storage.PhotoObjectKey
import com.group33.server.photo.storage.PhotoObjectStore
import com.group33.shared.contract.*
import com.group33.shared.model.UserRole
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.bean.override.convention.TestBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch

@SpringBootTest(properties = ["app.plan.enabled=true", "app.plan.recurrence-enabled=true", "app.photo.enabled=true",
    "app.occurrence.enabled=true", "app.persistence.mode=memory"])
@AutoConfigureMockMvc
internal class PlanRecurrenceHttpTest(@Autowired private val mvc: MockMvc) {
    @TestBean(methodName = "fixturePhotoStore")
    lateinit var photoObjectStore: PhotoObjectStore
    private val http = PairingHttpFixture(mvc)
    private val mapper = jacksonObjectMapper()
    private val zone = ZoneId.of("Asia/Shanghai")
    private val ack = TimeZoneAcknowledgement(zone.id, false, zone.id, zone.id)
    private fun key() = UUID.randomUUID().toString()

    @Test fun `saved recurrence is read from both roles and off-day occurrences are rejected`() {
        val elder = http.login(UserRole.ELDER)
        val caregiver = http.login(UserRole.CAREGIVER)
        val pending = http.request(http.call(caregiver, "POST", PairingHttpFixture.REQUESTS,
            http.json.encodeToString(RequestPairingRequest.serializer(), RequestPairingRequest(http.issue(elder).code))), 201)
        http.relationship(http.call(elder, "POST", "${PairingHttpFixture.REQUESTS}/${pending.id}/accept"))
        val bytes = ByteArrayOutputStream().use { out ->
            assertTrue(ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", out))
            out.toByteArray()
        }
        val upload = mvc.perform(multipart("/api/v1/elders/${elder.id}/medication-photos")
            .file(MockMultipartFile("file", "fictional.png", "image/png", bytes))
            .header("Authorization", "Bearer ${elder.token}").header(ContractProtocol.IDEMPOTENCY_HEADER, key()))
            .andReturn().response
        assertEquals(201, upload.status)
        val photo = http.json.decodeFromString<MedicationPhotoView>(upload.contentAsString)
        val confirmPath = "/api/v1/elders/${elder.id}/reminder-plan-confirmations"
        val plansPath = "/api/v1/elders/${elder.id}/reminder-plans"
        val draft = ReminderPlanDraft(listOf("08:00"), "2026-11-29", zone.id, "2026-12-06")
        val input = ConfirmReminderPlanRequest(photo.id, MedicationText("Fictional medicine", "Fixture dose"), draft, ack)
        fun confirm(plan: ReminderPlanDraft, operation: String = key()) = http.call(
            caregiver, "POST", confirmPath, http.json.encodeToString(ConfirmReminderPlanRequest.serializer(),
                input.copy(plan = plan)), operation,
        )
        fun accepted(plan: ReminderPlanDraft, operation: String = key()): ConfirmReminderPlanResponse {
            val result = confirm(plan, operation)
            assertEquals(201, result.status, result.contentAsString)
            return http.json.decodeFromString(result.contentAsString)
        }
        val daily = confirm(draft)
        assertEquals(201, daily.status)
        assertFalse(mapper.readTree(daily.contentAsString).path("plan").has("recurrence"))
        val weekly = draft.copy(recurrence = PlanRecurrence(weekdays = listOf(7, 1)))
        val operation = key()
        val saved = accepted(weekly, operation)
        assertEquals(listOf(1, 7), saved.plan.recurrence?.weekdays)
        assertEquals(saved, accepted(weekly.copy(recurrence = PlanRecurrence(weekdays = listOf(1, 7))), operation))
        val cycle = PlanRecurrence(onDays = 2, offDays = 1)
        val repeating = accepted(draft.copy(recurrence = cycle))
        for (actor in listOf(caregiver, elder)) {
            val response = http.call(actor, "GET", plansPath, null)
            assertEquals(200, response.status)
            val plans = http.json.decodeFromString<ReminderPlanCollection>(response.contentAsString)
            assertEquals(saved.plan, plans.items.single { it.id == saved.plan.id })
            assertEquals(cycle, plans.planRevisions.single { it.id == repeating.plan.id }.recurrence)
        }

        fun register(plan: ReminderPlanView, date: String) = http.call(
            elder, "POST", "/api/v1/elders/${elder.id}/occurrence-registrations",
            http.json.encodeToString(OccurrenceRegistrationRequest.serializer(),
                OccurrenceRegistrationRequest(listOf(evidence(plan, date)))), key(),
        )
        for (plan in listOf(saved.plan, repeating.plan)) {
            val skipped = register(plan, "2026-12-01")
            assertEquals(422, skipped.status)
            assertTrue(skipped.contentAsString.contains("NOT_IN_CONFIRMED_SCHEDULE"))
        }
        assertEquals(200, register(saved.plan, "2026-11-30").status)
        assertEquals(200, register(repeating.plan, "2026-12-02").status)

        val changed = UpdateReminderPlanRequest(1, draft.copy(recurrence = cycle), ack)
        fun update(aware: Boolean) = mvc.perform(patch("/api/v1/reminder-plans/${saved.plan.id}")
            .contentType(MediaType.APPLICATION_JSON)
            .content(http.json.encodeToString(UpdateReminderPlanRequest.serializer(), changed))
            .header("Authorization", "Bearer ${caregiver.token}").header(ContractProtocol.IDEMPOTENCY_HEADER, key())
            .apply { if (aware) header(ContractProtocol.PLAN_RECURRENCE_HEADER, "1") }).andReturn().response
        assertEquals(422, update(false).status)
        val edited = update(true)
        assertEquals(200, edited.status, edited.contentAsString)
        val current = http.json.decodeFromString<UpdateReminderPlanResponse>(edited.contentAsString).plan
        assertEquals(cycle, current.recurrence)
        val collection = http.json.decodeFromString<ReminderPlanCollection>(http.call(elder, "GET", plansPath, null).contentAsString)
        assertEquals(saved.plan.recurrence, collection.planRevisions.single { it.id == saved.plan.id && it.revision == 1L }.recurrence)
        assertEquals(cycle, collection.planRevisions.single { it.id == saved.plan.id && it.revision == 2L }.recurrence)
    }

    private fun evidence(plan: ReminderPlanView, date: String): OccurrenceGenerationEvidence {
        val local = LocalDate.parse(date).atTime(8, 0).atZone(zone)
        return OccurrenceGenerationEvidence(key(), OccurrenceKey(plan.id, date, "08:00"), plan.revision,
            plan.confirmedAtEpochMillis, zone.id, local.toInstant().toEpochMilli(), local.offset.totalSeconds,
            TimeResolutionPolicy.P0_TIME_V1, "recurrence fixture", plan.confirmedAtEpochMillis)
    }

    companion object {
        @JvmStatic
        fun fixturePhotoStore(): PhotoObjectStore = object : PhotoObjectStore {
            private val photos = ConcurrentHashMap<PhotoObjectKey, ByteArray>()
            override fun putIfAbsent(key: PhotoObjectKey, source: InputStream): PhotoObjectKey {
                photos.computeIfAbsent(key) { source.readBytes() }
                return key
            }
            override fun read(key: PhotoObjectKey): ByteArray = photos[key]?.copyOf()
                ?: throw PhotoObjectException(PhotoObjectFailure.MISSING)
        }
    }
}
