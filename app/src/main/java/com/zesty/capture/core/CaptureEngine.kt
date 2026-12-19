package com.zesty.capture.core

import com.zesty.capture.model.HttpHeader
import com.zesty.capture.model.HttpSession
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Root capture engine.
 *
 * Pipeline:
 *  1) Ensure Magisk module / native helper is present
 *  2) Configure target UID / package filter
 *  3) Start transparent capture via iptables REDIRECT + local root proxy
 *     OR read from module FIFO / log stream
 *  4) Parse HTTP/1.x request+response (headers + body)
 *  5) Persist sessions to app storage
 *
 * Module path: /data/adb/modules/zesty_capture/
 * Runtime:    /data/local/tmp/zesty_capture/
 * FIFO:       /data/local/tmp/zesty_capture/events.fifo
 */
object CaptureEngine {

    private const val RUNTIME = "/data/local/tmp/zesty_capture"
    private const val MODULE = "/data/adb/modules/zesty_capture"
    private const val FIFO = "$RUNTIME/events.fifo"
    private const val PIDFILE = "$RUNTIME/proxy.pid"
    private const val CONF = "$RUNTIME/target.conf"
    private const val LOCAL_PORT = 18999

    private val running = AtomicBoolean(false)
    @Volatile private var readerThread: Thread? = null
    @Volatile private var onSession: ((HttpSession) -> Unit)? = null

    fun isRunning(): Boolean = running.get()

    fun moduleInstalled(): Boolean {
        val r = RootShell.exec("[ -d $MODULE ] && echo yes || echo no")
        return r.out.trim() == "yes"
    }

    fun installModuleFromAssets(moduleZipPath: String): RootShell.Result {
        // Magisk installs via: magisk --install-module <zip>
        return RootShell.exec("magisk --install-module \"$moduleZipPath\" 2>&1 || true")
    }

    fun prepareRuntime(): RootShell.Result {
        return RootShell.execScript(
            listOf(
                "mkdir -p $RUNTIME",
                "chmod 755 $RUNTIME",
                "[ -p $FIFO ] || mkfifo $FIFO",
                "chmod 666 $FIFO",
                "echo prepared",
            )
        )
    }

    /**
     * Start capture for a package (or all if packageName blank).
     * Uses iptables REDIRECT of TCP 80/443 for target UID into local root proxy.
     * The proxy binary is provided by the Magisk module (zesty_proxy).
     */
    fun start(packageName: String, uid: Int, listener: (HttpSession) -> Unit): RootShell.Result {
        if (running.get()) return RootShell.Result(1, "", "already running")
        onSession = listener
        prepareRuntime()

        // write target config for proxy
        val confBody = buildString {
            appendLine("port=$LOCAL_PORT")
            appendLine("uid=$uid")
            appendLine("package=$packageName")
            appendLine("fifo=$FIFO")
            appendLine("capture_https=1")
        }
        val confB64 = android.util.Base64.encodeToString(confBody.toByteArray(), android.util.Base64.NO_WRAP)
        RootShell.exec("echo $confB64 | base64 -d > $CONF")

        // iptables redirect for target UID (HTTP + HTTPS ports)
        val uidFilter = if (uid > 0) "-m owner --uid-owner $uid" else ""
        val script = mutableListOf(
            // clean old
            "iptables -t nat -D OUTPUT -p tcp --dport 80 $uidFilter -j REDIRECT --to-ports $LOCAL_PORT 2>/dev/null || true",
            "iptables -t nat -D OUTPUT -p tcp --dport 443 $uidFilter -j REDIRECT --to-ports $LOCAL_PORT 2>/dev/null || true",
            // add
            "iptables -t nat -A OUTPUT -p tcp --dport 80 $uidFilter -j REDIRECT --to-ports $LOCAL_PORT",
            "iptables -t nat -A OUTPUT -p tcp --dport 443 $uidFilter -j REDIRECT --to-ports $LOCAL_PORT",
            // start proxy binary from module if present
            "if [ -x $MODULE/system/bin/zesty_proxy ]; then",
            "  $MODULE/system/bin/zesty_proxy --config $CONF >> $RUNTIME/proxy.log 2>&1 &",
            "  echo \$! > $PIDFILE",
            "elif [ -x /system/bin/zesty_proxy ]; then",
            "  /system/bin/zesty_proxy --config $CONF >> $RUNTIME/proxy.log 2>&1 &",
            "  echo \$! > $PIDFILE",
            "else",
            "  # fallback: busybox nc-based minimal logger (HTTP only plaintext)",
            "  echo 'proxy binary missing — module install required for full capture' >> $RUNTIME/proxy.log",
            "fi",
            "echo started",
        )
        val r = RootShell.execScript(script)
        if (!r.ok && !r.out.contains("started")) return r

        running.set(true)
        startFifoReader()
        return RootShell.Result(0, "started uid=$uid pkg=$packageName", r.err)
    }

    fun stop(): RootShell.Result {
        running.set(false)
        readerThread?.interrupt()
        readerThread = null
        onSession = null

        val script = listOf(
            // remove redirects (best effort for all)
            "iptables -t nat -F OUTPUT 2>/dev/null || true",
            // kill proxy
            "if [ -f $PIDFILE ]; then kill \$(cat $PIDFILE) 2>/dev/null; rm -f $PIDFILE; fi",
            "pkill -f zesty_proxy 2>/dev/null || true",
            "echo stopped",
        )
        return RootShell.execScript(script)
    }

    private fun startFifoReader() {
        readerThread = Thread {
            try {
                // root cat of FIFO — events are JSON lines
                val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "cat $FIFO"))
                process.inputStream.bufferedReader().use { br ->
                    while (running.get()) {
                        val line = br.readLine() ?: break
                        parseEventLine(line)?.let { session ->
                            onSession?.invoke(session)
                        }
                    }
                }
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                // log via last session error
                onSession?.invoke(
                    HttpSession(
                        method = "ERR",
                        url = "capture://engine",
                        error = e.message,
                    )
                )
            }
        }.also {
            it.isDaemon = true
            it.name = "zesty-fifo-reader"
            it.start()
        }
    }

    /**
     * Event line format from zesty_proxy (one JSON object per line).
     */
    private fun parseEventLine(line: String): HttpSession? {
        val t = line.trim()
        if (t.isEmpty() || !t.startsWith("{")) return null
        return try {
            val o = JSONObject(t)
            fun headers(key: String): List<HttpHeader> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { i ->
                    val h = arr.optJSONObject(i) ?: return@mapNotNull null
                    HttpHeader(h.optString("name"), h.optString("value"))
                }
            }
            HttpSession(
                timestampMs = o.optLong("ts", System.currentTimeMillis()),
                packageName = o.optString("package"),
                uid = o.optInt("uid", -1),
                method = o.optString("method", "GET"),
                url = o.optString("url"),
                protocol = o.optString("protocol", "HTTP/1.1"),
                requestHeaders = headers("req_headers"),
                requestBody = o.optString("req_body"),
                statusCode = o.optInt("status"),
                statusText = o.optString("status_text"),
                responseHeaders = headers("res_headers"),
                responseBody = o.optString("res_body"),
                durationMs = o.optLong("duration_ms"),
                error = if (o.has("error") && !o.isNull("error")) o.optString("error") else null,
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Inject a synthetic session (testing / manual parse of HAR-like dump). */
    fun inject(session: HttpSession) {
        onSession?.invoke(session)
    }
}
