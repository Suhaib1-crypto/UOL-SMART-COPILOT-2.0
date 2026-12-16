package pk.uolcopilot

import android.app.Activity
import android.os.Bundle
import android.webkit.*
import android.widget.*

/** Shows the official login page. The password goes only to that site. */
class LoginActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val sap = intent.getStringExtra("site") == "sap"
        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.useWideViewPort = true
        web.settings.loadWithOverviewMode = true
        web.settings.builtInZoomControls = true
        web.settings.displayZoomControls = false
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        if (sap) box.addView(Button(this).apply {
            text = "Is page ko save karein"
            setOnClickListener {
                web.evaluateJavascript("document.body.innerText") { r ->
                    val page = org.json.JSONTokener(r).nextValue() as? String ?: ""
                    store(this@LoginActivity).edit().putString("sap", page).apply()
                    setResult(RESULT_OK); finish()
                }
            }
        })
        box.addView(web, LinearLayout.LayoutParams(-1, -1))
        setContentView(box)
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) {
                if (sap || !url.startsWith(Slate.BASE)) return
                v.evaluateJavascript("!!document.querySelector('a[href*=\"logout.php\"]')") { ok ->
                    if (ok == "true" && !isFinishing) {
                        store(this@LoginActivity).edit()
                            .putString("cookie", CookieManager.getInstance().getCookie(Slate.BASE) ?: "")
                            .putString("agent", v.settings.userAgentString)
                            .putBoolean("slate", true).putBoolean("badLogin", false).apply()
                        setResult(RESULT_OK); finish()
                    }
                }
            }
        }
        web.loadUrl(if (sap) "https://hub.uol.edu.pk" else Slate.BASE + "/login/index.php")
    }
}
