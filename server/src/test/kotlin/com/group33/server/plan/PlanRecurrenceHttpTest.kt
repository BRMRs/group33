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
import java.time.LocalTime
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
    "app.plan.timed-doses-enabled=true", "app.occurrence.enabled=true", "app.persistence.mode=memory"])
@AutoConfigureMockMvc
internal class PlanRecurrenceHttpTest(@Autowired private val mvc: MockMvc) {
    @TestBean(methodName = "fixturePhotoStore")
    lateinit var photoObjectStore: PhotoObjectStore
    private val http = PairingHttpFixture(mvc)
    private val mapper = jacksonObjectMapper()
    private val zone = ZoneId.of("Asia/Shanghai")
    private val ack = TimeZoneAcknowledgement(zone.id, false, zone.id, zone.id)
    private fun key() = UUID.randomUUID().toString()

    private fun readyPhoto(elder: PairingHttpFixture.Session, caregiver: PairingHttpFixture.Session): MedicationPhotoView {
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
        return http.json.decodeFromString(upload.contentAsString)
    }

    @Test fun `caregiver upload is scoped to the current relationship and can be used to save a plan`() {
        val elder = http.login(UserRole.ELDER)
        val caregiver = http.login(UserRole.CAREGIVER)
        val operation = key()
        val elderPath = "/api/v1/elders/${elder.id}"
        val png = ByteArrayOutputStream().use { out ->
            assertTrue(ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", out))
            out.toByteArray()
        }
        fun upload(key: String = operation) = mvc.perform(multipart("$elderPath/medication-photos")
            .file(MockMultipartFile("file", "fictional.png", "image/png", png))
            .header("Authorization", "Bearer ${caregiver.token}").header(ContractProtocol.IDEMPOTENCY_HEADER, key))
            .andReturn().response

        http.failure(upload(), 404, "RESOURCE_NOT_ACCESSIBLE")
        val pending = http.pending(elder, caregiver)
        http.failure(upload(), 404, "RESOURCE_NOT_ACCESSIBLE")
        val relationship = http.relationship(http.call(elder, "POST", "${PairingHttpFixture.REQUESTS}/${pending.id}/accept"))
        val response = upload()
        assertEquals(201, response.status, response.contentAsString)
        val photo = http.json.decodeFromString<MedicationPhotoView>(response.contentAsString)
        assertEquals(elder.id, photo.elderId)
        assertEquals(response.contentAsString, upload().contentAsString)
        val content = http.call(elder, "GET", "/api/v1/medication-photos/${photo.id}/content", null)
        assertArrayEquals(png, content.contentAsByteArray)

        val plansPath = "$elderPath/reminder-plans"
        val beforeSave = http.json.decodeFromString<ReminderPlanCollection>(http.call(elder, "GET", plansPath, null).contentAsString)
        assertTrue(beforeSave.items.isEmpty())
        val input = ConfirmReminderPlanRequest(photo.id, MedicationText("Fictional medicine", "Fixture dose"),
            ReminderPlanDraft(listOf("08:00"), "2026-11-29", zone.id), ack)
        val save = http.call(caregiver, "POST", "$elderPath/reminder-plan-confirmations",
            http.json.encodeToString(ConfirmReminderPlanRequest.serializer(), input), key())
        assertEquals(201, save.status, save.contentAsString)
        val confirmation = http.json.decodeFromString<ConfirmReminderPlanResponse>(save.contentAsString)
        val plans = http.json.decodeFromString<ReminderPlanCollection>(http.call(elder, "GET", plansPath, null).contentAsString)
        assertEquals(listOf(confirmation.plan), plans.items)

        http.relationship(http.call(elder, "POST", "/api/v1/care-relationships/${relationship.id}/revoke"))
        http.failure(upload(), 404, "RESOURCE_NOT_ACCESSIBLE")
        http.failure(upload(key()), 404, "RESOURCE_NOT_ACCESSIBLE")
        val replacement = http.pending(elder, caregiver)
        http.relationship(http.call(elder, "POST", "${PairingHttpFixture.REQUESTS}/${replacement.id}/accept"))
        http.failure(upload(), 409, "IDEMPOTENCY_KEY_REUSED")
    }

    @Test fun `saved recurrence is read from both roles and off-day occurrences are rejected`() {
        val elder = http.login(UserRole.ELDER)
        val caregiver = http.login(UserRole.CAREGIVER)
        val photo = readyPhoto(elder, caregiver)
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
        assertFalse(mapper.readTree(daily.contentAsString).path("plan").has("dosageByTime"))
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

    @Test fun `timed doses round trip and registration uses the dosage from its retained revision`() {
        val elder = http.login(UserRole.ELDER)
        val caregiver = http.login(UserRole.CAREGIVER)
        val photo = readyPhoto(elder, caregiver)
        val dosage = linkedMapOf("19:00" to "2 mL", "08:00" to "0.5 mL")
        val draft = ReminderPlanDraft(dosage.keys.toList(), "2026-11-29", zone.id, dosageByTime = dosage)
        val input = ConfirmReminderPlanRequest(photo.id, MedicationText("Fictional medicine", "Timed doses"), draft, ack)
        fun confirm(plan: ReminderPlanDraft, operation: String) = http.call(caregiver, "POST",
            "/api/v1/elders/${elder.id}/reminder-plan-confirmations",
            http.json.encodeToString(ConfirmReminderPlanRequest.serializer(), input.copy(plan = plan)), operation)
        for (invalid in listOf(mapOf("08:00" to "1"), dosage + ("00:00" to "1"), dosage + ("08:00" to " "))) {
            val response = confirm(draft.copy(dosageByTime = invalid), key())
            assertEquals(422, response.status)
            assertTrue(response.contentAsString.contains("INVALID_TIMED_DOSES"))
        }
        val operation = key()
        val response = confirm(draft, operation)
        assertEquals(201, response.status, response.contentAsString)
        val original = http.json.decodeFromString<ConfirmReminderPlanResponse>(response.contentAsString).plan
        assertEquals(dosage, original.dosageByTime)
        assertEquals(response.contentAsString, confirm(draft.copy(localTimes = draft.localTimes.sorted(),
            dosageByTime = dosage.toSortedMap()), operation).contentAsString)
        assertEquals(409, confirm(draft.copy(dosageByTime = dosage + ("19:00" to "3 mL")), operation).status)

        val updated = UpdateReminderPlanRequest(1, draft.copy(dosageByTime = dosage + ("19:00" to "3 mL")), ack)
        fun update(request: UpdateReminderPlanRequest, aware: Boolean) =
            mvc.perform(patch("/api/v1/reminder-plans/${original.id}").contentType(MediaType.APPLICATION_JSON)
                .content(http.json.encodeToString(UpdateReminderPlanRequest.serializer(), request))
                .header("Authorization", "Bearer ${caregiver.token}")
                .header(ContractProtocol.IDEMPOTENCY_HEADER, key())
                .apply { if (aware) header(ContractProtocol.PLAN_TIMED_DOSES_HEADER, "1") }).andReturn().response
        assertEquals(422, update(updated, aware = false).status)
        assertEquals(422, update(updated.copy(plan = draft.copy(dosageByTime = null)), aware = true).status)
        val edited = update(updated, aware = true)
        assertEquals(200, edited.status, edited.contentAsString)
        val current = http.json.decodeFromString<UpdateReminderPlanResponse>(edited.contentAsString).plan
        for (actor in listOf(elder, caregiver)) {
            val listed = http.call(actor, "GET", "/api/v1/elders/${elder.id}/reminder-plans", null)
            val plans = http.json.decodeFromString<ReminderPlanCollection>(listed.contentAsString)
            assertEquals(updated.plan.dosageByTime, plans.items.single().dosageByTime)
            assertEquals(dosage, plans.planRevisions.single { it.revision == 1L }.dosageByTime)
        }
        val events = listOf(evidence(original, "2026-12-02", "08:00"), evidence(original, "2026-12-02", "19:00"),
            evidence(current, "2026-12-03", "19:00"))
        val registered = http.call(elder, "POST", "/api/v1/elders/${elder.id}/occurrence-registrations",
            http.json.encodeToString(OccurrenceRegistrationRequest.serializer(), OccurrenceRegistrationRequest(events)), key())
        assertEquals(200, registered.status, registered.contentAsString)
        val receipt = http.json.decodeFromString<OccurrenceRegistrationResponse>(registered.contentAsString)
        assertEquals(listOf("0.5 mL", "2 mL", "3 mL"), receipt.items.map { it.event.medicationSnapshot.dosageText })
    }

    private fun evidence(plan: ReminderPlanView, date: String, time: String = "08:00"): OccurrenceGenerationEvidence {
        val local = LocalDate.parse(date).atTime(LocalTime.parse(time)).atZone(zone)
        return OccurrenceGenerationEvidence(key(), OccurrenceKey(plan.id, date, time), plan.revision,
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
