package com.group33.medicationreminder.integration

import com.group33.medicationreminder.BuildConfig
import com.group33.shared.contract.ContractProtocol

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Debug transport only. Credentials never enter a ViewModel, URL, redirect or diagnostic. */
internal open class ChainHttp(base: String, private val retryTransient: Boolean = BuildConfig.RETRY_TRANSIENT) {
    val baseUrl = base.trimEnd('/').also {
        val uri = URI(it)
        require(uri.scheme in setOf("http", "https") && uri.host != null && uri.userInfo == null &&
            uri.rawQuery == null && uri.rawFragment == null && uri.path.orEmpty().isEmpty())
    }

    class Reply(val status: Int, val bytes: ByteArray, val contentType: String?, val retryAfter: String?,
                val requestId: String?) {
        fun text() = bytes.toString(Charsets.UTF_8)
    }

    open suspend fun call(method: String, path: String, token: String? = null, operationId: String? = null,
                     json: String? = null, photo: File? = null, photoType: String? = null): Reply = withContext(Dispatchers.IO) {
        var attempt = 0
        while (true) {
            try {
                val reply = perform(method, path, token, operationId, json, photo, photoType)
                if (retryTransient && reply.status in setOf(503, 429) && attempt < 2) {
                    delay(500L * (attempt + 1)); attempt++; continue
                }
                return@withContext reply
            } catch (failure: IOException) {
                if (retryTransient && attempt < 2) {
                    delay(500L * (attempt + 1)); attempt++; continue
                }
                throw failure
            }
        }
        @Suppress("UNREACHABLE_CODE") error("unreachable")
    }

    private fun perform(method: String, path: String, token: String?, operationId: String?,
                        json: String?, photo: File?, photoType: String?): Reply {
        require(path.startsWith("/api/v1/") && !path.contains('#') &&
            (!path.contains('?') || DOSE_EVENTS_PATH.matches(path)))
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            // Debug/acceptance keeps fast feedback; a formal release tolerates the
            // 50-90 second cold start of the free Render service.
            connection.connectTimeout = if (BuildConfig.DEBUG) 5_000 else 30_000
            connection.readTimeout = if (BuildConfig.DEBUG) 10_000 else 30_000
            connection.useCaches = false
            connection.requestMethod = method
            if (method == "PATCH" && path.startsWith("/api/v1/reminder-plans/")) {
                connection.setRequestProperty(ContractProtocol.PLAN_RECURRENCE_HEADER, "1")
                connection.setRequestProperty(ContractProtocol.PLAN_TIMED_DOSES_HEADER, "1")
            }
            token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            operationId?.let { connection.setRequestProperty("Idempotency-Key", it) }
            if (photo != null) {
                require(photoType in setOf("image/png", "image/jpeg"))
                val boundary = "Group33$operationId"
                val head = ("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"medicine\"\r\n" +
                    "Content-Type: $photoType\r\n\r\n").toByteArray()
                val tail = "\r\n--$boundary--\r\n".toByteArray()
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                connection.setFixedLengthStreamingMode((head.size + photo.length() + tail.size).toInt())
                connection.outputStream.use { out ->
                    out.write(head); photo.inputStream().use { it.copyTo(out) }; out.write(tail)
                }
            } else if (json != null) {
                val body = json.toByteArray()
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val limit = if (path.endsWith("/content") && status == 200) 5_242_880 else 2_097_152
            val bytes = stream?.use { bounded(it, limit) } ?: byteArrayOf()
            return Reply(status, bytes, connection.contentType?.substringBefore(';'),
                connection.getHeaderField("Retry-After"), connection.getHeaderField("X-Request-ID"))
        } finally { connection.disconnect() }
    }

    private companion object {
        val DOSE_EVENTS_PATH = Regex("/api/v1/elders/[A-Za-z0-9_-]+/dose-events[?]fromDate=[0-9-]{10}&throughDate=[0-9-]{10}")
    }

    private fun bounded(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return output.toByteArray()
            check(output.size() + n <= limit)
            output.write(buffer, 0, n)
        }
    }
}
