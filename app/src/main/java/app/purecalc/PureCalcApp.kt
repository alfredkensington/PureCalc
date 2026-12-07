package app.purecalc

import android.app.Application
import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Records uncaught exceptions so the next launch can offer recovery (try again, or reset
 * everything) instead of crashing in a loop on damaged data.
 */
class PureCalcApp : Application() {
    private val startedAt = System.currentTimeMillis()

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Only crashes during start-up get the recovery screen; later ones are ordinary crashes.
            if (System.currentTimeMillis() - startedAt > STARTUP_WINDOW_MS) {
                previous?.uncaughtException(thread, error)
                return@setDefaultUncaughtExceptionHandler
            }
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            crashPrefs(this).edit()
                .putString(KEY_TRACE, trace.take(8000))
                .putLong(KEY_TIME, System.currentTimeMillis())
                .commit()
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        private const val KEY_TRACE = "trace"
        private const val KEY_TIME = "time"
        private const val STARTUP_WINDOW_MS = 10_000L

        private fun crashPrefs(c: Context) = c.getSharedPreferences("crash", Context.MODE_PRIVATE)

        /** The stack trace of a crash the user hasn't seen yet, if any. */
        fun pendingCrash(c: Context): String? = crashPrefs(c).getString(KEY_TRACE, null)

        fun acknowledgeCrash(c: Context) = crashPrefs(c).edit().clear().commit()
    }
}
