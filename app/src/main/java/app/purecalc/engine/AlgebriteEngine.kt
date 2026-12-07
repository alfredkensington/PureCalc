package app.purecalc.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import app.purecalc.core.engine.CasEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class CalculationCancelledException : RuntimeException("cancelled")

/**
 * Runs the patched Algebrite bundle (assets/algebrite.js) in an off-screen WebView.
 *
 * [run] blocks, so call it from a worker thread: the command is posted to the main thread,
 * executed with evaluateJavascript() and the caller waits for the result. JavaScript can't be
 * interrupted, so [cancel] throws the WebView away and loads a fresh one.
 */
class AlgebriteEngine(context: Context) : CasEngine {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private var webView: WebView? = null
    @Volatile private var ready = CountDownLatch(1)
    private val pending = AtomicReference<Pending?>(null)

    private class Pending {
        val latch = CountDownLatch(1)
        @Volatile var result: String? = null
        @Volatile var cancelled = false
    }

    init {
        runOnMain { createWebView() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() {
        val latch = CountDownLatch(1)
        ready = latch
        webView = WebView(appContext).apply {
            settings.javaScriptEnabled = true
            settings.blockNetworkLoads = true
            settings.allowContentAccess = false
            settings.allowFileAccess = false // assets stay readable through file:///android_asset
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) = latch.countDown()
            }
            loadUrl("file:///android_asset/engine.html")
        }
    }

    override fun run(command: String): String {
        check(Looper.myLooper() != Looper.getMainLooper()) { "AlgebriteEngine.run() blocks; call it off the main thread" }
        // A device without a working WebView must not hang the calculator forever.
        if (!ready.await(20, TimeUnit.SECONDS)) return "Stop: engine unavailable"
        val p = Pending()
        pending.set(p)
        val js = "pcRun(" + JSONObject.quote(command) + ")"
        main.post {
            val view = webView
            if (view == null || p.cancelled) {
                p.latch.countDown()
            } else {
                view.evaluateJavascript(js) { value ->
                    // evaluateJavascript hands back the JSON encoding of the return value.
                    p.result = try { JSONArray("[$value]").getString(0) } catch (_: Exception) { value }
                    p.latch.countDown()
                }
            }
        }
        p.latch.await()
        pending.compareAndSet(p, null)
        if (p.cancelled) throw CalculationCancelledException()
        return p.result ?: "Stop: no result"
    }

    /** Abandons the running calculation, if any. Safe to call from any thread. */
    fun cancel() {
        val p = pending.getAndSet(null) ?: return
        p.cancelled = true
        p.latch.countDown()
        runOnMain {
            webView?.destroy()
            createWebView()
        }
    }

    fun destroy() {
        pending.getAndSet(null)?.let { it.cancelled = true; it.latch.countDown() }
        runOnMain { webView?.destroy(); webView = null }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }
}
