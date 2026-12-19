package com.zesty.capture.core

import android.content.Context
import com.zesty.capture.model.HttpSession
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * In-memory + on-disk capture store.
 * Saves under app filesDir/captures/ and optional public export.
 */
class SessionStore(private val context: Context) {

    private val sessions = CopyOnWriteArrayList<HttpSession>()
    private val dir: File = File(context.filesDir, "captures").also { it.mkdirs() }

    fun all(): List<HttpSession> = sessions.toList()

    fun add(session: HttpSession) {
        sessions.add(0, session) // newest first
        // auto-append to rolling log
        try {
            File(dir, "live.jsonl").appendText(session.toJson().toString() + "\n")
        } catch (_: Exception) {
        }
    }

    fun clear() {
        sessions.clear()
        try {
            File(dir, "live.jsonl").writeText("")
        } catch (_: Exception) {
        }
    }

    fun get(id: String): HttpSession? = sessions.find { it.id == id }

    fun size(): Int = sessions.size

    /** Export all as pretty JSON array. */
    fun exportJson(): String {
        val arr = JSONArray()
        sessions.forEach { arr.put(it.toJson()) }
        return JSONObject()
            .put("tool", "zesty_capture")
            .put("version", "1.0.0")
            .put("exported_at", System.currentTimeMillis())
            .put("count", sessions.size)
            .put("sessions", arr)
            .toString(2)
    }

    /** Export as HAR 1.2-ish for browser tools. */
    fun exportHar(): String {
        val entries = JSONArray()
        sessions.forEach { s ->
            val reqHeaders = JSONArray()
            s.requestHeaders.forEach {
                reqHeaders.put(JSONObject().put("name", it.name).put("value", it.value))
            }
            val resHeaders = JSONArray()
            s.responseHeaders.forEach {
                resHeaders.put(JSONObject().put("name", it.name).put("value", it.value))
            }
            entries.put(
                JSONObject()
                    .put("startedDateTime", iso(s.timestampMs))
                    .put("time", s.durationMs)
                    .put(
                        "request",
                        JSONObject()
                            .put("method", s.method)
                            .put("url", s.url)
                            .put("httpVersion", s.protocol)
                            .put("headers", reqHeaders)
                            .put("queryString", JSONArray())
                            .put("cookies", JSONArray())
                            .put("headersSize", -1)
                            .put("bodySize", s.requestBody.length)
                            .put(
                                "postData",
                                JSONObject()
                                    .put("mimeType", contentType(s.requestHeaders))
                                    .put("text", s.requestBody)
                            )
                    )
                    .put(
                        "response",
                        JSONObject()
                            .put("status", s.statusCode)
                            .put("statusText", s.statusText)
                            .put("httpVersion", s.protocol)
                            .put("headers", resHeaders)
                            .put("cookies", JSONArray())
                            .put("content", JSONObject()
                                .put("size", s.responseBody.length)
                                .put("mimeType", contentType(s.responseHeaders))
                                .put("text", s.responseBody))
                            .put("redirectURL", "")
                            .put("headersSize", -1)
                            .put("bodySize", s.responseBody.length)
                    )
                    .put("cache", JSONObject())
                    .put("timings", JSONObject().put("send", 0).put("wait", s.durationMs).put("receive", 0))
            )
        }
        return JSONObject()
            .put("log", JSONObject()
                .put("version", "1.2")
                .put("creator", JSONObject().put("name", "Zesty Capture").put("version", "1.0.0"))
                .put("entries", entries))
            .toString(2)
    }

    fun saveSnapshot(format: String = "json"): File {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = when (format) {
            "har" -> File(dir, "capture_$ts.har")
            else -> File(dir, "capture_$ts.json")
        }
        file.writeText(if (format == "har") exportHar() else exportJson())
        return file
    }

    private fun contentType(headers: List<com.zesty.capture.model.HttpHeader>): String =
        headers.firstOrNull { it.name.equals("content-type", true) }?.value ?: "application/octet-stream"

    private fun iso(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date(ms))
}
