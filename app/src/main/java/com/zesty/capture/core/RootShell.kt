package com.zesty.capture.core

import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.InputStreamReader

/**
 * Superuser shell helper. All capture control goes through root.
 */
object RootShell {

    data class Result(val code: Int, val out: String, val err: String) {
        val ok get() = code == 0
    }

    fun available(): Boolean = try {
        val r = exec("id")
        r.ok && r.out.contains("uid=0")
    } catch (_: Exception) {
        false
    }

    fun exec(command: String, timeoutMs: Long = 15_000): Result {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
        val out = StringBuilder()
        val err = StringBuilder()
        val tOut = Thread {
            BufferedReader(InputStreamReader(process.inputStream)).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) out.appendLine(line)
            }
        }
        val tErr = Thread {
            BufferedReader(InputStreamReader(process.errorStream)).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) err.appendLine(line)
            }
        }
        tOut.start(); tErr.start()
        val finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            return Result(-1, out.toString(), "timeout")
        }
        tOut.join(1000); tErr.join(1000)
        return Result(process.exitValue(), out.toString().trimEnd(), err.toString().trimEnd())
    }

    fun execScript(lines: List<String>, timeoutMs: Long = 30_000): Result {
        val process = Runtime.getRuntime().exec("su")
        DataOutputStream(process.outputStream).use { os ->
            lines.forEach { os.writeBytes(it + "\n") }
            os.writeBytes("exit\n")
            os.flush()
        }
        val out = process.inputStream.bufferedReader().readText()
        val err = process.errorStream.bufferedReader().readText()
        val finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            return Result(-1, out, "timeout")
        }
        return Result(process.exitValue(), out.trimEnd(), err.trimEnd())
    }
}
