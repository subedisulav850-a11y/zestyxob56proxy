package com.zesty.capture.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class HttpHeader(val name: String, val value: String)

data class HttpSession(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val packageName: String = "",
    val uid: Int = -1,
    // request
    val method: String = "GET",
    val url: String = "",
    val requestHeaders: List<HttpHeader> = emptyList(),
    val requestBody: String = "",
    val requestBodyBytes: ByteArray? = null,
    // response
    val statusCode: Int = 0,
    val statusText: String = "",
    val responseHeaders: List<HttpHeader> = emptyList(),
    val responseBody: String = "",
    val responseBodyBytes: ByteArray? = null,
    // meta
    val durationMs: Long = 0,
    val protocol: String = "HTTP/1.1",
    val error: String? = null,
) {
    fun host(): String = try {
        java.net.URI(url).host ?: ""
    } catch (_: Exception) {
        url.substringAfter("://").substringBefore("/").substringBefore("?")
    }

    fun path(): String = try {
        val u = java.net.URI(url)
        (u.path ?: "/") + if (!u.query.isNullOrEmpty()) "?${u.query}" else ""
    } catch (_: Exception) {
        "/"
    }

    fun toJson(): JSONObject {
        fun headersJson(list: List<HttpHeader>) = JSONArray().also { arr ->
            list.forEach { arr.put(JSONObject().put("name", it.name).put("value", it.value)) }
        }
        return JSONObject()
            .put("id", id)
            .put("timestamp_ms", timestampMs)
            .put("package", packageName)
            .put("uid", uid)
            .put("method", method)
            .put("url", url)
            .put("protocol", protocol)
            .put("request_headers", headersJson(requestHeaders))
            .put("request_body", requestBody)
            .put("status_code", statusCode)
            .put("status_text", statusText)
            .put("response_headers", headersJson(responseHeaders))
            .put("response_body", responseBody)
            .put("duration_ms", durationMs)
            .put("error", error ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(o: JSONObject): HttpSession {
            fun parseHeaders(arr: JSONArray?): List<HttpHeader> {
                if (arr == null) return emptyList()
                return (0 until arr.length()).mapNotNull { i ->
                    val h = arr.optJSONObject(i) ?: return@mapNotNull null
                    HttpHeader(h.optString("name"), h.optString("value"))
                }
            }
            return HttpSession(
                id = o.optString("id", UUID.randomUUID().toString()),
                timestampMs = o.optLong("timestamp_ms", System.currentTimeMillis()),
                packageName = o.optString("package"),
                uid = o.optInt("uid", -1),
                method = o.optString("method", "GET"),
                url = o.optString("url"),
                protocol = o.optString("protocol", "HTTP/1.1"),
                requestHeaders = parseHeaders(o.optJSONArray("request_headers")),
                requestBody = o.optString("request_body"),
                statusCode = o.optInt("status_code"),
                statusText = o.optString("status_text"),
                responseHeaders = parseHeaders(o.optJSONArray("response_headers")),
                responseBody = o.optString("response_body"),
                durationMs = o.optLong("duration_ms"),
                error = if (o.isNull("error")) null else o.optString("error"),
            )
        }
    }
}
