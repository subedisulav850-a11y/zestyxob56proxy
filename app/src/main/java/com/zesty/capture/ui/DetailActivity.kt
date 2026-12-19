package com.zesty.capture.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.zesty.capture.databinding.ActivityDetailBinding
import com.zesty.capture.model.HttpSession
import org.json.JSONObject

class DetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_JSON = "session_json"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val raw = intent.getStringExtra(EXTRA_JSON) ?: "{}"
        val session = try {
            HttpSession.fromJson(JSONObject(raw))
        } catch (_: Exception) {
            null
        }

        binding.detailTitle.text = session?.let { "${it.method} ${it.statusCode}" } ?: "Session"
        binding.detailBody.text = buildDetailText(session, raw)

        binding.btnCopyDetail.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("session", binding.detailBody.text.toString()))
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildDetailText(s: HttpSession?, raw: String): String {
        if (s == null) return raw
        return buildString {
            appendLine("══ REQUEST ══")
            appendLine("${s.method} ${s.url}")
            appendLine(s.protocol)
            appendLine()
            appendLine("— Headers —")
            s.requestHeaders.forEach { appendLine("${it.name}: ${it.value}") }
            if (s.requestBody.isNotEmpty()) {
                appendLine()
                appendLine("— Body —")
                appendLine(s.requestBody)
            }
            appendLine()
            appendLine("══ RESPONSE ══")
            appendLine("${s.statusCode} ${s.statusText}")
            appendLine("— Headers —")
            s.responseHeaders.forEach { appendLine("${it.name}: ${it.value}") }
            if (s.responseBody.isNotEmpty()) {
                appendLine()
                appendLine("— Body —")
                appendLine(s.responseBody.take(200_000))
            }
            if (s.error != null) {
                appendLine()
                appendLine("ERROR: ${s.error}")
            }
            appendLine()
            appendLine("══ META ══")
            appendLine("package: ${s.packageName}")
            appendLine("uid: ${s.uid}")
            appendLine("duration_ms: ${s.durationMs}")
            appendLine("id: ${s.id}")
        }
    }
}
