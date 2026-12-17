package pk.uolcopilot

import android.app.Activity
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.*
import android.webkit.*

/** In-app browser for SLATE and SAP: login, direct pages, uploads, SAP capture. */
class LoginActivity : Activity() {
    private lateinit var web: WebView
    private var files: ValueCallback<Array<Uri>>? = null
    private val timer = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val direct = intent.getStringExtra("url")
        val sap = intent.getStringExtra("site") == "sap"
        web = WebView(this)
        web.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; useWideViewPort = true
            loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false }
        setContentView(android.widget.FrameLayout(this).apply { fitsSystemWindows = true; addView(web) })
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                files?.onReceiveValue(null); files = cb
                startActivityForResult(params.createIntent(), 2)
                return true
            }
        }
        web.setDownloadListener { url, agent, disposition, mime, _ ->
            val r = DownloadManager.Request(Uri.parse(url))
                .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                .addRequestHeader("User-Agent", agent)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= 29) r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(url, disposition, mime))
            getSystemService(DownloadManager::class.java).enqueue(r)
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) {
                if (!url.startsWith(Slate.BASE)) return
                v.evaluateJavascript("!!document.querySelector('a[href*=\"logout.php\"]')") { ok ->
                    if (ok == "true" && !isFinishing) {
                        store(this@LoginActivity).edit()
                            .putString("cookie", CookieManager.getInstance().getCookie(Slate.BASE) ?: "")
                            .putString("agent", v.settings.userAgentString)
                            .putBoolean("slate", true).putBoolean("badLogin", false).apply()
                        if (direct == null && !sap) { setResult(RESULT_OK); finish() }
                    }
                }
            }
        }
        web.loadUrl(direct ?: if (sap) "https://hub.uol.edu.pk" else Slate.BASE + "/login/index.php")
        if (sap) capture()
    }

    // Saves each SAP page the student opens, sorted by what is on it
    private fun capture() {
        timer.postDelayed({
            if (web.url?.startsWith("https://hub.uol.edu.pk") == true)
                web.evaluateJavascript("document.body.innerText") { r ->
                    val t = org.json.JSONTokener(r).nextValue() as? String ?: ""
                    val key = when {
                        "Attendance Summary" in t -> "attendance"
                        "Fee Summary" in t -> "fee"
                        "Examination Card" in t -> "exam"
                        "Filtered By: Registered" in t -> "courses"
                        "CGPA" in t || "SGPA" in t -> "results"
                        Regex("Week\\s+Day\\s").containsMatchIn(t) -> "timetable"
                        else -> null
                    }
                    if (key != null) store(this).edit().putString("sap_$key", t.take(4000)).apply()
                }
            capture()
        }, 3000)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        files?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data)); files = null
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else { setResult(RESULT_OK); finish() }
    }

    override fun onDestroy() { timer.removeCallbacksAndMessages(null); super.onDestroy() }
}
