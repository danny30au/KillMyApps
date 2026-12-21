package dedeadend.killmyapps.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

import dedeadend.killmyapps.App;

/**
 * Shared, allocation-light shell command builder and safe process runner
 * used by Root (su), Shizuku shell, and ShizukuUserService engines.
 */
public final class KillCommandHelper {

    public static final String CMD_SLEEP = "cmd input keyevent 223 2>/dev/null || input keyevent 223";
    private static final int DRAIN_BUFFER_SIZE = 2048;
    private static final long EXECUTE_TIMEOUT_SECONDS = 30L;
    private static final long FNV1A_64_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV1A_64_PRIME = 0x100000001b3L;

    private KillCommandHelper() {
    }

    @FunctionalInterface
    public interface ScriptRunner {
        int run(String script);
    }

    public static final class BatchScript {
        public final String script;
        public final boolean killSelf;
        public final int targetCount;

        BatchScript(String script, boolean killSelf, int targetCount) {
            this.script = script;
            this.killSelf = killSelf;
            this.targetCount = targetCount;
        }
    }

    /**
     * Fast, zero-allocation 64-bit FNV-1a hash for collision-resistant RecyclerView stable IDs.
     */
    public static long fnv1a64(String value) {
        long hash = FNV1A_64_OFFSET;
        for (int i = 0, len = value.length(); i < len; i++) {
            hash ^= value.charAt(i);
            hash *= FNV1A_64_PRIME;
        }
        return hash;
    }

    /**
     * Fast, regex-free package name validation to prevent malformed or unsafe shell arguments.
     */
    public static boolean isSafePackageName(String pkg) {
        if (pkg == null) return false;
        int len = pkg.length();
        if (len < 3 || len > 255) return false;

        boolean hasDot = false;
        boolean prevDot = true;
        for (int i = 0; i < len; i++) {
            char c = pkg.charAt(i);
            if (c == '.') {
                if (prevDot) return false;
                hasDot = true;
                prevDot = true;
            } else if ((c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_') {
                prevDot = false;
            } else {
                return false;
            }
        }
        return hasDot && !prevDot;
    }

    public static String buildSingleKillScript(String pkgName, int level) {
        if (!isSafePackageName(pkgName)) return null;
        StringBuilder sb = new StringBuilder(140);
        sb.append("status=0\n");
        appendKillCommands(sb, pkgName, level);
        sb.append("exit $status\n");
        return sb.toString();
    }

    public static String buildSleepScript() {
        return CMD_SLEEP + "\nexit $?\n";
    }

    public static BatchScript buildBatchScript(List<String> packages, int level, boolean includeSleep) {
        if (packages == null || packages.isEmpty()) {
            String script = includeSleep ? buildSleepScript() : "";
            return new BatchScript(script, false, 0);
        }

        int estimatedPerPkg = (level == 2) ? 200 : (level == 0 ? 84 : 52);
        StringBuilder sb = new StringBuilder(packages.size() * estimatedPerPkg + 48);
        sb.append("status=0\n");
        boolean killSelf = false;
        int count = 0;

        for (int i = 0, size = packages.size(); i < size; i++) {
            String pkg = packages.get(i);
            if (App.PACKAGE_NAME.equals(pkg)) {
                killSelf = true;
                continue;
            }
            if (!isSafePackageName(pkg)) continue;
            appendKillCommands(sb, pkg, level);
            count++;
        }

        if (includeSleep) {
            sb.append(CMD_SLEEP).append(" || status=1\n");
        }
        if (count == 0 && !includeSleep) {
            return new BatchScript("", killSelf, 0);
        }
        sb.append("exit $status\n");
        return new BatchScript(sb.toString(), killSelf, count);
    }

    public static int runBatch(List<String> packages, int level, boolean includeSleep, ScriptRunner runner) {
        if (packages == null || runner == null) return -1;
        BatchScript batch = buildBatchScript(packages, level, includeSleep);
        if ((batch.targetCount == 0 && !includeSleep) || batch.script.isEmpty()) {
            if (batch.killSelf) {
                return 1;
            }
            return packages.isEmpty() ? 0 : -1;
        }
        int exitCode = runner.run(batch.script);
        if (exitCode != 0) return -1;
        return batch.killSelf ? 1 : 0;
    }

    /**
     * Uses `cmd activity` directly to skip spawning `/system/bin/am` for every package,
     * and propagates actual kill failures via `status` while keeping Level 2 suspend best-effort.
     */
    private static void appendKillCommands(StringBuilder sb, String pkgName, int level) {
        switch (level) {
            case 0:
                sb.append("cmd activity kill ").append(pkgName).append(" || status=1\n");
                sb.append("cmd activity set-inactive ").append(pkgName).append(" true || status=1\n");
                break;

            case 2:
                sb.append("cmd activity force-stop ").append(pkgName).append(" || status=1\n");
                sb.append("(s=0; trap '[ \"$s\" = 1 ] && cmd package unsuspend ").append(pkgName)
                        .append(" 2>/dev/null || true' EXIT TERM INT HUP; ")
                        .append("if cmd package suspend ").append(pkgName)
                        .append(" 2>/dev/null; then s=1; cmd package unsuspend ").append(pkgName)
                        .append(" 2>/dev/null && s=0; fi) || true\n");
                break;

            case 1:
            default:
                sb.append("cmd activity force-stop ").append(pkgName).append(" || status=1\n");
                break;
        }
    }

    /**
     * Drains stdout/stderr concurrently while writing the script to stdin to prevent
     * AB-BA pipe deadlocks, enforces an execution timeout, and closes all streams.
     */
    public static int executeProcess(Process process, String script, boolean errorStreamRedirected)
            throws IOException, InterruptedException {
        final InputStream stdout = process.getInputStream();
        final InputStream stderr = errorStreamRedirected ? null : process.getErrorStream();
        Thread outDrainer = new Thread(() -> drainQuietly(stdout), "kma-out-drain");
        outDrainer.setDaemon(true);
        outDrainer.start();

        Thread errDrainer = null;
        if (stderr != null) {
            errDrainer = new Thread(() -> drainQuietly(stderr), "kma-err-drain");
            errDrainer.setDaemon(true);
            errDrainer.start();
        }

        try {
            try (OutputStream os = process.getOutputStream()) {
                if (!errorStreamRedirected) {
                    os.write("exec 2>&1\n".getBytes(StandardCharsets.UTF_8));
                }
                os.write(script.getBytes(StandardCharsets.UTF_8));
                os.flush();
            } catch (IOException e) {
                // Child shell may have exited early (e.g., su denied); wait for real exit code below.
                LogHelper.create(LogHelper.TAG_SU, e.getMessage());
            }

            boolean finished = process.waitFor(EXECUTE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return -1;
            }
            outDrainer.join(2000L);
            if (errDrainer != null) {
                errDrainer.join(2000L);
            }
            return process.exitValue();
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
            closeQuietly(stdout);
            closeQuietly(stderr);
            outDrainer.interrupt();
            if (errDrainer != null) {
                errDrainer.interrupt();
            }
        }
    }

    private static void closeQuietly(InputStream is) {
        if (is == null) return;
        try {
            is.close();
        } catch (IOException ignored) {
        }
    }

    private static void drainQuietly(InputStream is) {
        if (is == null) return;
        byte[] buffer = new byte[DRAIN_BUFFER_SIZE];
        try {
            //noinspection StatementWithEmptyBody
            while (is.read(buffer) != -1) {
                // Discard output to prevent blocking the child shell process.
            }
        } catch (IOException ignored) {
        } finally {
            closeQuietly(is);
        }
    }
}
