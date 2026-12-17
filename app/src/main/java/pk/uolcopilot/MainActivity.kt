package pk.uolcopilot

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.*
import android.text.TextUtils.htmlEncode
import android.webkit.*
import android.widget.FrameLayout
import androidx.work.WorkManager
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var tab = "home"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        web = WebView(this)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "app") when (u.host) {
                    "slate", "sap" -> startActivityForResult(Intent(this@MainActivity, LoginActivity::class.java).putExtra("site", u.host), 1)
                    "tab" -> { tab = u.lastPathSegment!!; show() }
                    "sync" -> { show("Sync ho rahi hai…"); refresh() }
                    "logout" -> logout()
                } else if (u.scheme == "https") startActivity(Intent(this@MainActivity, LoginActivity::class.java).putExtra("url", u.toString()))
                return true
            }
        }
        setContentView(FrameLayout(this).apply { fitsSystemWindows = true; addView(web) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        show(); refresh()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (res == RESULT_OK) { show("Sync ho rahi hai…"); refresh() }
    }

    private fun refresh() = thread {
        try {
            Slate.sync(this).forEach { SyncWorker.notify(this, it) }
            SyncWorker.schedule(this)
            SyncWorker.remind(this)
            runOnUiThread { show() }
        } catch (e: Slate.BadLogin) { runOnUiThread { show(e.message!!) } }
        catch (e: Exception) { runOnUiThread { show("Sync nahi ho saki: ${e.javaClass.simpleName} ${e.message}") } }
    }

    private fun logout() {
        WorkManager.getInstance(this).cancelUniqueWork("sync")
        store(this).edit().clear().apply()
        CookieManager.getInstance().removeAllCookies(null)
        show()
    }

    private fun show(status: String = "") {
        val p = store(this)
        val json = JSONObject(p.getString("items", "{}")!!)
        val every = json.keys().asSequence().map { it to json.getJSONObject(it) }.sortedBy { it.second.getLong("d") }.toList()
        val all = every.filter { it.second.getLong("d") > 0 || "/mod/assign/" in it.first || "/mod/quiz/" in it.first }
        val now = System.currentTimeMillis()
        val date = SimpleDateFormat("EEE, d MMM h:mm a", Locale.US)
        val open = all.filter { !it.second.optBoolean("s") }
        val late = open.filter { it.second.getLong("d") in 1 until now }
        val next = open.filter { it.second.getLong("d") >= now }
        val todo = open.filter { "/mod/assign/" in it.first }
        val week = next.count { it.second.getLong("d") < now + 7 * 86400000L }
        val pct = Regex("(\\d{1,3}(?:\\.\\d+)?)\\s*%")
        val low = pct.findAll(p.getString("sap_attendance", "")!!).any { it.groupValues[1].toDouble() < 75 }

        fun section(title: String, list: List<Pair<String, JSONObject>>, color: String) =
            if (list.isEmpty()) "" else "<h2>$title</h2>" + list.joinToString("") { (url, o) ->
                val d = o.getLong("d")
                "<a class=card style='border-left-color:$color' href=\"${htmlEncode(url)}\"><b>${htmlEncode(o.getString("t"))}</b>" +
                    "<small>${htmlEncode(o.getString("c"))}</small>" +
                    (if (d > 0) "<small style='color:$color'>${date.format(Date(d))}</small>" else "") + "</a>"
            }
        fun kpi(n: Int, label: String, color: String) = "<div class=kpi><strong style='color:$color'>$n</strong>$label</div>"

        fun folded(title: String, part: String) = every.filter { part in it.first }.let {
            if (it.isEmpty()) "" else "<details><summary>$title (${it.size})</summary>${section("", it, "#38bdf8")}</details>"
        }

        val last = p.getLong("last", 0).let { if (it == 0L) "Abhi sync nahi hui" else "Sync: " + date.format(Date(it)) }
        fun sap(key: String, title: String) = "<details class=card style='border-left-color:#a855f7'><summary>$title</summary><pre>" +
            htmlEncode(p.getString("sap_$key", null) ?: "SAP login karke ye page ek dafa kholein.") + "</pre></details>"
        val body = when (tab) {
            "slate" -> section("Upload nahi ki", todo, "#f87171") +
                section("Quizzes", all.filter { "/mod/quiz/" in it.first }, "#fbbf24") +
                folded("Announcements aur discussions", "forum/discuss") + folded("Marks", "grade:") +
                folded("Lecture files", "/mod/resource/") + folded("Folders", "/mod/folder/") +
                folded("Links", "/mod/url/") + folded("Pages", "/mod/page/")
            "sap" -> "<p class=nav><a href='app://sap'>SAP kholein aur update karein</a></p>" +
                sap("attendance", "Attendance") + sap("timetable", "Timetable") + sap("courses", "Courses") +
                sap("results", "Results") + sap("fee", "Fee") + sap("exam", "Exam card")
            else -> "<div class=grid>${kpi(late.size, "Overdue", "#f87171")}${kpi(week, "Is hafte", "#fbbf24")}${kpi(todo.size, "Upload baqi", "#38bdf8")}</div>" +
                (if (low) "<div class=card style='border-left-color:#f87171'>Attendance 75% se kam lag rahi hai. SAP tab check karein.</div>" else "") +
                section("Aane wali deadlines", next, "#fbbf24") + section("Overdue", late.reversed(), "#f87171") +
                (if (next.isEmpty() && late.isEmpty()) "<p>Koi pending deadline nazar nahi aayi.</p>" else "")
        }
        fun item(id: String, label: String) = "<a href='app://tab/$id' style='${if (tab == id) "background:#38bdf8;color:#050811" else ""}'>$label</a>"
        val html = """<meta name=viewport content="width=device-width,initial-scale=1"><style>
body{margin:0;padding:16px;font-family:sans-serif;color:#f8fafc;background:#050811 radial-gradient(circle at 10% 0,#0e2a44,transparent 45%)}
header{display:flex;gap:12px;align-items:center}h1{font-size:19px;margin:0}h2{font-size:15px;margin:22px 0 8px}
.logo{width:40px;height:40px;line-height:40px;text-align:center;border-radius:13px;font-weight:bold;background:linear-gradient(135deg,#38bdf8,#a855f7)}
small{display:block;color:#94a3b8;margin-top:4px}a{text-decoration:none;color:inherit}
.grid,.nav{display:flex;gap:8px;margin-top:16px}.kpi,.nav a{flex:1;text-align:center;background:#0f172a;border:1px solid #263247;border-radius:14px;padding:12px 4px;font-size:12px}
.kpi strong{display:block;font-size:26px}.nav a{color:#38bdf8;font-weight:bold}
.card{display:block;background:#0f172a;border:1px solid #263247;border-left:4px solid;border-radius:14px;padding:12px;margin-bottom:8px}
summary{padding:14px 0;font-weight:bold}pre{white-space:pre-wrap;color:#94a3b8}footer{position:fixed;left:0;right:0;bottom:0;padding:0 12px 12px;background:#050811}body{padding-bottom:90px}</style>
<header><div class=logo>UC</div><div><h1>UOL Copilot</h1><small>$last</small></div></header>
<p style="color:#fbbf24">${htmlEncode(status)}</p>
<div class=nav><a href="app://slate">SLATE login</a><a href="app://sap">SAP login</a><a href="app://sync">↻ Sync</a></div>
$body
<p><a href="app://logout" style="color:#94a3b8">Logout</a></p>
<footer><div class=nav>${item("home", "Home")}${item("slate", "SLATE")}${item("sap", "SAP")}</div></footer>"""
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }
}
