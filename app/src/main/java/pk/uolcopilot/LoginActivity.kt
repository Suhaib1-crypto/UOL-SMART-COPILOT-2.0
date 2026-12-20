package pk.uolcopilot

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.*
import android.net.Uri
import android.os.*
import android.webkit.*
import android.widget.*
import org.json.JSONObject

/** In-app browser for SLATE and SAP: sign-in with the saved password, direct pages, uploads, SAP capture. */
class LoginActivity : Activity() {
    private lateinit var web: WebView
    private var files: ValueCallback<Array<Uri>>? = null
    private var preset: Uri? = null
    private var ok = false
    private var triedSlate = false
    private var triedSap = false
    private val timer = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val direct = intent.getStringExtra("url")
        val sap = intent.getStringExtra("site") == "sap"
        val p = store(this)
        preset = intent.data
        web = WebView(this)
        web.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; useWideViewPort = true
            loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        if (sap && p.getBoolean("dev", false))
            root.addView(Button(this).apply { text = "Inspect page"; setOnClickListener { inspect() } })
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        if (preset != null) Toast.makeText(this, "Your file is ready. Tap Add, then Choose file.", Toast.LENGTH_LONG).show()
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                preset?.let { cb.onReceiveValue(arrayOf(it)); preset = null; return true }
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
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(url, disposition, mime))
            getSystemService(DownloadManager::class.java).enqueue(r)
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) {
                if (url.startsWith(Slate.BASE)) {
                    if ("/login/" in url && !triedSlate && p.getString("s_user", null) != null) {
                        triedSlate = true
                        v.evaluateJavascript("(function(){var u=document.querySelector('#username'),w=document.querySelector('#password'),b=document.querySelector('#loginbtn');if(!u||!w)return;u.value=${JSONObject.quote(p.getString("s_user", "")!!)};w.value=${JSONObject.quote(p.getString("s_pass", "")!!)};if(b)b.click()})()", null)
                    }
                    v.evaluateJavascript("!!document.querySelector('a[href*=\"logout.php\"]')") { r ->
                        if (r == "true" && !isFinishing) {
                            p.edit().putString("cookie", CookieManager.getInstance().getCookie(Slate.BASE) ?: "")
                                .putString("agent", v.settings.userAgentString).putBoolean("slate", true).putBoolean("badLogin", false).putBoolean("slate_done", true).apply()
                            ok = true
                            if (direct == null && !sap) { setResult(RESULT_OK); finish() }
                        }
                    }
                }
                if (url.startsWith("https://hub.uol.edu.pk")) {
                    p.edit().putString("sap_cookie", CookieManager.getInstance().getCookie("https://hub.uol.edu.pk") ?: "").apply()
                    CookieManager.getInstance().flush()
                    val pw = p.getString("p_pass", null); val pu = p.getString("p_user", null)
                    if (sap && !triedSap && pw != null && pu != null) v.evaluateJavascript(
                        "(function(){var u,w;document.querySelectorAll('input').forEach(function(e){if(e.type=='password')w=e;else if(!u&&(e.type=='text'||e.type=='email'))u=e});" +
                        "if(!u||!w)return 'none';var s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;" +
                        "[[u,${JSONObject.quote(pu)}],[w,${JSONObject.quote(pw)}]].forEach(function(a){s.call(a[0],a[1]);a[0].dispatchEvent(new Event('input',{bubbles:true}))});" +
                        "var b=document.querySelector('#LOGIN_LINK,#LOGON_BUTTON,button[type=submit],input[type=submit]');" +
                        "if(b)setTimeout(function(){b.click()},400);else w.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',keyCode:13,which:13,bubbles:true}));return 'filled'})()") { r -> if (r.contains("filled")) triedSap = true }
                }
            }
        }
        web.loadUrl(direct ?: if (sap) "https://hub.uol.edu.pk" else Slate.BASE + "/login/index.php")
        if (sap) capture(intent.getBooleanExtra("first", false))
    }

    private val PAGE_TEXT = "(function(){var t=document.body.innerText;document.querySelectorAll('iframe').forEach(function(f){try{t+=' '+f.contentDocument.body.innerText}catch(e){}});return t})()"

    // Saves each SAP page the student opens, and notices when the SAP home page is reached (= signed in)
    private fun capture(first: Boolean) {
        timer.postDelayed({
            if (web.url?.startsWith("https://hub.uol.edu.pk") == true) web.evaluateJavascript(PAGE_TEXT) { r ->
                val t = org.json.JSONTokener(r).nextValue() as? String ?: ""
                val p = store(this)
                if (("Registered Courses" in t || "My Timetable" in t) && !ok) {
                    ok = true
                    p.edit().putBoolean("sap_done", true).apply()
                    Regex("Name:\\s*([A-Za-z ]{3,40})").find(t)?.let { m -> if (p.getString("name", null) == null) p.edit().putString("name", m.groupValues[1].trim()).apply() }
                    if (first) { setResult(RESULT_OK); finish(); return@evaluateJavascript }
                }
                val key = when {
                    "Attendance Summary" in t -> "attendance"
                    "Fee Summary" in t -> "fee"
                    "Examination Card" in t -> "exam"
                    "Filtered By: Registered" in t -> "courses"
                    "CGPA" in t || "SGPA" in t -> "results"
                    else -> null
                }
                if (key != null) p.edit().putString("sap_$key", t.take(4000)).apply()
            }
            capture(first)
        }, 3000)
    }

    // Developer mode: lists the buttons and dropdowns of the current SAP page (labels only, no values or passwords)
    private fun inspect() {
        val js = "(function(){var out=[];function scan(d,pre){var els=d.querySelectorAll('select,input:not([type=password]),button,a[role=button],[role=combobox],[role=button],[role=tab]');" +
            "for(var i=0;i<els.length&&out.length<150;i++){var e=els[i];var t=(e.innerText||e.getAttribute('aria-label')||e.title||e.placeholder||'').trim().slice(0,40);" +
            "out.push(pre+e.tagName.toLowerCase()+' id='+e.id+' class='+String(e.className).slice(0,50)+' text='+t)}}" +
            "scan(document,'');document.querySelectorAll('iframe').forEach(function(f,i){try{scan(f.contentDocument,'[frame'+i+'] ')}catch(x){out.push('[frame'+i+' blocked]')}});return out.join('\\n')})()"
        web.evaluateJavascript(js) { r ->
            val t = org.json.JSONTokener(r).nextValue() as? String ?: ""
            AlertDialog.Builder(this).setTitle("Page inspector").setMessage(t.take(6000))
                .setPositiveButton("Copy") { _, _ ->
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("inspector", t))
                    Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show() }
                .setNegativeButton("Close", null).show()
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        files?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data)); files = null
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else { setResult(if (ok) RESULT_OK else RESULT_CANCELED); finish() }
    }

    override fun onDestroy() { timer.removeCallbacksAndMessages(null); super.onDestroy() }
}
