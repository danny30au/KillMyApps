package dedeadend.killmyapps.util

import dedeadend.killmyapps.App
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * Shared, allocation-light shell command builder and safe process runner
 * used by Root (su) and ShizukuUserService engines.
 */
object KillCommandHelper {

    const val CMD_SLEEP = "cmd input keyevent 223 2>/dev/null || input keyevent 223"
    private const val DRAIN_BUFFER_SIZE = 2048
    private const val PROCESS_TIMEOUT_SECONDS = 30L
    private const val MAX_PROCESS_TIMEOUT_SECONDS = 90L
    private const val GRACEFUL_TERM_TIMEOUT_SECONDS = 2L
    private const val FNV1A_64_OFFSET = -0x340d631b7bdddcdbL // 0xcbf29ce484222325UL
    private const val FNV1A_64_PRIME = 0x100000001b3L

    fun interface ScriptRunner {
        fun run(script: String): Int
    }

    class BatchScript internal constructor(
        @JvmField val script: String,
        @JvmField val killSelf: Boolean,
        @JvmField val targetCount: Int
    )

    /**
     * Fast, zero-allocation 64-bit FNV-1a hash for collision-resistant RecyclerView stable IDs.
     */
    @JvmStatic
    fun fnv1a64(value: String): Long {
        var hash = FNV1A_64_OFFSET
        for (element in value) {
            hash = hash xor element.code.toLong()
            hash *= FNV1A_64_PRIME
        }
        return hash
    }

    /**
     * Fast, regex-free package name validation to prevent malformed or unsafe shell arguments.
     */
    @JvmStatic
    fun isSafePackageName(pkg: String?): Boolean {
        if (pkg == null) return false
        val len = pkg.length
        if (len < 3 || len > 255) return false

        var hasDot = false
        var prevDot = true
        for (i in 0 until len) {
            val c = pkg[i]
            when {
                c == '.' -> {
                    if (prevDot) return false
                    hasDot = true
                    prevDot = true
                }
                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' -> {
                    prevDot = false
                }
                else -> return false
            }
        }
        return hasDot && !prevDot
    }

    @JvmStatic
    fun buildSingleKillScript(pkgName: String?, level: Int): String? {
        if (!isSafePackageName(pkgName) || pkgName == null) return null
        val sb = StringBuilder(if (level == 2) 380 else 160)
        sb.append("status=0\n")
        if (level == 2) {
            appendKillerModeTrap(sb)
        }
        appendKillCommands(sb, pkgName, level, false)
        sb.append("exit \$status\n")
        return sb.toString()
    }

    @JvmStatic
    fun buildSleepScript(): String = "$CMD_SLEEP\nexit \$?\n"

    @JvmStatic
    fun buildBatchScript(packages: List<String>?, level: Int, includeSleep: Boolean): BatchScript {
        if (packages.isNullOrEmpty()) {
            val script = if (includeSleep) buildSleepScript() else ""
            return BatchScript(script, false, 0)
        }

        val estimatedPerPkg = when (level) {
            2 -> 170
            0 -> 112
            else -> 60
        }
        val sb = StringBuilder(packages.size * estimatedPerPkg + if (level == 2) 320 else 96)
        sb.append("status=0\n")
        sb.append("any_ok=0\n")
        if (level == 2) {
            appendKillerModeTrap(sb)
        }
        var killSelf = false
        var count = 0

        for (pkg in packages) {
            if (App.PACKAGE_NAME == pkg) {
                killSelf = true
                continue
            }
            if (!isSafePackageName(pkg)) continue
            appendKillCommands(sb, pkg, level, true)
            count++
        }

        if (count == 0 && !includeSleep) {
            return BatchScript("", killSelf, 0)
        }
        if (count > 0) {
            sb.append("if [ \"\$any_ok\" != 1 ]; then status=1; fi\n")
        }
        if (includeSleep) {
            sb.append(CMD_SLEEP).append(" || status=1\n")
        }
        sb.append("exit \$status\n")
        return BatchScript(sb.toString(), killSelf, count)
    }

    private fun appendKillerModeTrap(sb: StringBuilder) {
        sb.append("suspended_pkg=\"\"\n")
        sb.append("cleanup_suspend() { if [ -n \"\$suspended_pkg\" ]; then cmd package unsuspend \"\$suspended_pkg\" 2>/dev/null || true; suspended_pkg=\"\"; fi; }\n")
        sb.append("trap 'cleanup_suspend' EXIT\n")
        sb.append("trap 'cleanup_suspend; exit 143' TERM INT HUP\n")
    }

    @JvmStatic
    fun runBatch(
        packages: List<String>?,
        level: Int,
        includeSleep: Boolean,
        runner: ScriptRunner?
    ): Int {
        if (packages == null || runner == null) return -1
        val batch = buildBatchScript(packages, level, includeSleep)
        if ((batch.targetCount == 0 && !includeSleep) || batch.script.isEmpty()) {
            return if (batch.killSelf) 1 else 0
        }
        val exitCode = runner.run(batch.script)
        if (exitCode != 0) return -1
        return if (batch.killSelf) 1 else 0
    }

    /**
     * Uses `cmd activity` directly to skip spawning `/system/bin/am` for every package.
     * In batch mode, succeed if at least one kill command succeeds so a single protected
     * or multi-user package does not fail the entire batch.
     */
    private fun appendKillCommands(
        sb: StringBuilder,
        pkgName: String,
        level: Int,
        batchMode: Boolean
    ) {
        val killSuffix = if (batchMode) " && any_ok=1\n" else " || status=1\n"
        when (level) {
            0 -> {
                sb.append("cmd activity kill ").append(pkgName).append(killSuffix)
                sb.append("cmd activity set-inactive ").append(pkgName).append(" true 2>/dev/null || true\n")
            }
            2 -> {
                sb.append("cmd activity force-stop ").append(pkgName).append(killSuffix)
                sb.append("suspended_pkg=").append(pkgName).append('\n')
                sb.append("if cmd package suspend ").append(pkgName)
                    .append(" 2>/dev/null; then cmd package unsuspend ").append(pkgName)
                    .append(" 2>/dev/null || cmd package unsuspend ").append(pkgName)
                    .append(" 2>/dev/null || true; fi\n")
                sb.append("suspended_pkg=\"\"\n")
            }
            else -> {
                sb.append("cmd activity force-stop ").append(pkgName).append(killSuffix)
            }
        }
    }

    /**
     * Writes the entire script in a single UTF-8 buffer, drains output streams to prevent
     * pipe buffer deadlocks or SIGPIPE, and waits for completion with a bounded timeout.
     */
    @JvmStatic
    @Throws(IOException::class, InterruptedException::class)
    fun executeProcess(process: Process, script: String, errorStreamRedirected: Boolean): Int {
        try {
            val outDrainer = Thread({ drainQuietly(process.inputStream) }, "kma-out-drain").apply {
                isDaemon = true
                start()
            }

            var errDrainer: Thread? = null
            if (!errorStreamRedirected) {
                errDrainer = Thread({ drainQuietly(process.errorStream) }, "kma-err-drain").apply {
                    isDaemon = true
                    start()
                }
            }

            process.outputStream.use { os ->
                if (!errorStreamRedirected) {
                    os.write("exec 2>&1\n".toByteArray(StandardCharsets.UTF_8))
                }
                os.write(script.toByteArray(StandardCharsets.UTF_8))
                os.flush()
            }

            val timeoutSeconds = (PROCESS_TIMEOUT_SECONDS + (script.length / 4096L) * 5L)
                .coerceAtMost(MAX_PROCESS_TIMEOUT_SECONDS)
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                // Send SIGTERM first so Killer-mode traps can unsuspend any in-flight package.
                process.destroy()
                if (!process.waitFor(GRACEFUL_TERM_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                }
                outDrainer.join(500L)
                errDrainer?.join(500L)
                return -1
            }

            outDrainer.join(2000L)
            errDrainer?.join(2000L)
            return process.exitValue()
        } finally {
            if (process.isAlive) {
                process.destroyForcibly()
            }
        }
    }

    private fun drainQuietly(stream: InputStream?) {
        if (stream == null) return
        val buffer = ByteArray(DRAIN_BUFFER_SIZE)
        try {
            while (stream.read(buffer) != -1) {
                // Discard output to prevent blocking the child shell process.
            }
        } catch (_: IOException) {
        } finally {
            try {
                stream.close()
            } catch (_: IOException) {
            }
        }
    }
}
