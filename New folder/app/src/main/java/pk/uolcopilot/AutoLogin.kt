package pk.uolcopilot

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.*
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Signs in to SLATE in a hidden browser using the credentials saved on this phone. Call from a background thread. */
object AutoLogin {
    fun run(ctx: Context): Boolean {
        val p = store(ctx)
        val user = p.getString("s_user", null) ?: return false
        val pass = p.getString("s_pass", "") ?: ""
        val latch = CountDownLatch(1)
        var ok = false
        Handler(Looper.getMainLooper()).post {
            val w = WebView(ctx.applicationContext)
            w.settings.javaScriptEnabled = true
            w.settings.domStorageEnabled = true
            var submitted = false
            var after = 0
            fun end(v: WebView) { latch.countDown(); v.destroy() }
            w.webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView, url: String) {
                    if (!url.startsWith(Slate.BASE)) return
                    v.evaluateJavascript("!!document.querySelector('a[href*=\"logout.php\"]')") { r ->
                        if (r == "true") {
                            p.edit().putString("cookie", CookieManager.getInstance().getCookie(Slate.BASE) ?: "")
                                .putString("agent", v.settings.userAgentString).putBoolean("slate", true).apply()
                            ok = true; end(v)
                        } else if (!submitted) {
                            submitted = true
                            v.evaluateJavascript("(function(){var u=document.querySelector('#username'),p=document.querySelector('#password'),b=document.querySelector('#loginbtn');if(!u||!p||!b)return;u.value=${JSONObject.quote(user)};p.value=${JSONObject.quote(pass)};b.click()})()", null)
                        } else if (++after >= 2) end(v)
                    }
                }
            }
            w.loadUrl(Slate.BASE + "/login/index.php")
        }
        latch.await(45, TimeUnit.SECONDS)
        return ok
    }
}
