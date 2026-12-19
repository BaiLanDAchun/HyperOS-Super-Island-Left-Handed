package com.bailan.islandright.util

import java.util.concurrent.TimeUnit

/**
 * Optional convenience: restart SystemUI so geometry changes take effect at once.
 * The module itself does not require the app to have root.
 */
object RootActions {
    private const val RESTART_SCRIPT =
        "killall com.android.systemui 2>/dev/null || " +
            "{ pid=\$(pidof com.android.systemui); [ -n \"\$pid\" ] && kill \$pid; }"

    fun restartSystemUi(): Boolean {
        return try {
            val process = ProcessBuilder("su", "-c", RESTART_SCRIPT)
                .redirectErrorStream(true)
                .start()
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroy()
                false
            } else {
                process.exitValue() == 0
            }
        } catch (_: Throwable) {
            false
        }
    }
}
