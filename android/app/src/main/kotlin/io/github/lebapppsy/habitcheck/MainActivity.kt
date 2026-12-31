package io.github.lebapppsy.habitcheck

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Shows the web app's own page, bundled with this app. The page has no network
 * access here: the habits are stored and synced by [Store] and [Sync], which the
 * widget uses too.
 */
class MainActivity : Activity() {
    private lateinit var page: WebView
    private val main = Handler(Looper.getMainLooper())
    private val background = Executors.newSingleThreadExecutor()
    private val showChange: () -> Unit = { tell("phone-change") }
    private val syncNow = Runnable { sync(check = false) }
    private var toSave: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        toSave = saved?.getString(TO_SAVE)
        page = WebView(this)
        page.settings.javaScriptEnabled = true
        page.settings.allowFileAccess = false
        page.settings.allowContentAccess = false
        page.setBackgroundColor(getColor(R.color.background))
        page.webViewClient = Bundled()
        page.addJavascriptInterface(Bridge(), "HabitcheckPhone")
        val frame = FrameLayout(this)
        frame.setBackgroundColor(getColor(R.color.background))
        frame.addView(page)
        frame.setOnApplyWindowInsetsListener { view, insets -> keepClear(view, insets) }
        setContentView(frame)
        val link = if (saved == null) sharedLink(intent) else null
        page.loadUrl(PAGE + link.orEmpty())
        app.listeners += showChange
    }

    /** Keeps the page clear of the status bar, the navigation bar and the keyboard. */
    @Suppress("DEPRECATION")
    private fun keepClear(view: View, insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            view.setPadding(i.left, i.top, i.right, i.bottom)
            return WindowInsets.CONSUMED
        }
        view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        return insets.consumeSystemWindowInsets()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        sharedLink(intent)?.let { page.evaluateJavascript("location.hash = ${JSONObject.quote(it)}", null) }
    }

    /** The "Connect another device" link, when it was shared to this app. */
    private fun sharedLink(intent: Intent): String? {
        if (intent.action != Intent.ACTION_SEND) return null
        val link = Regex("#connect-[\\w-]+").find(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())?.value
        if (link == null) Toast.makeText(this, R.string.no_link, Toast.LENGTH_LONG).show()
        return link
    }

    @Deprecated("Still what Android calls for apps that do not opt in to the back animation")
    override fun onBackPressed() {
        if (page.canGoBack()) page.goBack() else super.onBackPressed()
    }

    override fun onStart() {
        super.onStart()
        page.onResume()
        page.resumeTimers()
        WidgetProvider.refresh(this)
        tell("phone-change") // It may be another day than when the page was last seen.
    }

    override fun onStop() {
        super.onStop()
        // The page checks for changes every minute, which must stop when nobody looks at it.
        page.onPause()
        page.pauseTimers()
        // Closing the app must not lose a save that has not been sent yet.
        if (app.store.account != null && app.store.unsaved) SyncService.soon(this)
    }

    override fun onDestroy() {
        app.listeners -= showChange
        main.removeCallbacks(syncNow)
        background.shutdown()
        page.destroy()
        super.onDestroy()
    }

    private fun sync(check: Boolean) {
        if (background.isShutdown) return
        background.execute {
            app.sync.run(check)
            app.changed()
        }
    }

    private fun tell(event: String, detail: JSONObject? = null) = main.post {
        if (!isDestroyed) page.evaluateJavascript("dispatchEvent(new CustomEvent('$event', { detail: ${detail ?: "null"} }))", null)
    }

    private fun saveFile(name: String, text: String) {
        toSave = text
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv").putExtra(Intent.EXTRA_TITLE, name)
            @Suppress("DEPRECATION") startActivityForResult(intent, SAVE)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.not_saved, Toast.LENGTH_LONG).show()
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(TO_SAVE, toSave)
    }

    @Deprecated("The replacement needs a library this app does not use")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val text = toSave
        toSave = null
        val place = data?.data
        if (request != SAVE || result != RESULT_OK || place == null || text == null) return
        val saved = runCatching { contentResolver.openOutputStream(place, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
        Toast.makeText(this, if (saved) R.string.saved else R.string.not_saved, Toast.LENGTH_LONG).show()
    }

    /** What the page can ask for. Android calls these on a background thread. */
    inner class Bridge {
        @JavascriptInterface
        fun read(): String = app.store.text

        /** Returns what is stored now, or nothing when it could not be saved. */
        @JavascriptInterface
        fun commit(seen: String, text: String): String {
            val stored = runCatching { app.store.commit(seen, text) }.getOrNull() ?: return ""
            WidgetProvider.refresh(this@MainActivity)
            tell("phone-change")
            main.removeCallbacks(syncNow)
            main.postDelayed(syncNow, 1500)
            return stored
        }

        @JavascriptInterface
        fun status(): String {
            val store = app.store
            return JSONObject()
                .put("account", store.account?.let { JSONObject().put("repo", it.repo) } ?: JSONObject.NULL)
                .put("problem", store.problem).put("offline", store.offline).put("sent", !store.unsaved).toString()
        }

        @JavascriptInterface
        fun sync(check: Boolean) = this@MainActivity.sync(check)

        /** For "Connect another device", which passes the connection on encrypted. */
        @JavascriptInterface
        fun account(): String = app.store.account!!.let { JSONObject().put("repo", it.repo).put("token", it.token).toString() }

        @JavascriptInterface
        fun connect(repo: String, token: String) = background.execute {
            val answer = JSONObject().put("message", "").put("offline", false)
            try {
                app.sync.connect(Account(repo, token))
            } catch (e: SyncProblem) {
                answer.put("message", e.message).put("offline", e.offline)
            } catch (_: Exception) {
                answer.put("message", "This phone could not remember the connection. Try again.")
            }
            tell("phone-change")
            tell("phone-connected", answer)
        }

        @JavascriptInterface
        fun disconnect() {
            app.store.disconnect()
            app.changed()
        }

        @JavascriptInterface
        fun saveFile(name: String, text: String) {
            main.post { this@MainActivity.saveFile(name, text) }
        }
    }

    /** Answers every request from the app's own files, so nothing can load from outside. */
    private inner class Bundled : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val url = request.url
            val path = url.path.orEmpty().removePrefix(FOLDER).ifEmpty { "index.html" }
            val type = TYPES[path.substringAfterLast('.')]
            if (url.host == HOST && type != null) try {
                return WebResourceResponse(type, if (type.startsWith("image") || type.startsWith("font")) null else "utf-8", assets.open("web/$path"))
            } catch (_: java.io.IOException) {
            }
            return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), "".byteInputStream())
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.url.toString().substringBefore('#') == PAGE) return false
            try {
                startActivity(Intent(Intent.ACTION_VIEW, request.url))
            } catch (_: ActivityNotFoundException) {
            }
            return true
        }

        /** Android may stop the page's process to free memory: then show the page again. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (detail.didCrash()) return false
            recreate()
            return true
        }
    }

    private companion object {
        // The web app's real address, so that links for other devices point there.
        const val HOST = "lebapppsy.github.io"
        const val FOLDER = "/Habitcheck/"
        const val PAGE = "https://$HOST$FOLDER"
        const val SAVE = 1
        const val TO_SAVE = "toSave"
        val TYPES = mapOf(
            "html" to "text/html", "woff2" to "font/woff2", "png" to "image/png", "webmanifest" to "application/manifest+json",
        )
    }
}
