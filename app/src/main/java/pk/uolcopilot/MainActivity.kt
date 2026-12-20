package pk.uolcopilot

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.TextUtils.htmlEncode
import android.webkit.*
import android.widget.FrameLayout
import android.widget.Toast
import androidx.work.WorkManager
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var tab = "home"
    private var busy = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (!store(this).contains("terms")) { startActivity(Intent(this, SignInActivity::class.java)); finish(); return }
        web = WebView(this)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "app") when (u.host) {
                    "tab" -> { tab = u.lastPathSegment!!; show() }
                    "theme" -> { store(this@MainActivity).edit().putString("theme", u.lastPathSegment).apply(); show() }
                    "sync" -> refresh()
                    "sap" -> startActivityForResult(Intent(this@MainActivity, LoginActivity::class.java).putExtra("site", "sap"), 1)
                    "upload" -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 3)
                    "dev" -> store(this@MainActivity).let { it.edit().putBoolean("dev", !it.getBoolean("dev", false)).apply(); show() }
                    "logout" -> logout()
                } else if (u.scheme == "https") startActivity(Intent(this@MainActivity, LoginActivity::class.java).putExtra("url", u.toString()))
                return true
            }
        }
        setContentView(FrameLayout(this).apply { fitsSystemWindows = true; addView(web) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
    }

    override fun onResume() {
        super.onResume()
        if (!::web.isInitialized) return
        show()
        if (System.currentTimeMillis() - store(this).getLong("last", 0) > 120000) refresh()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (res != RESULT_OK) return
        if (req == 3) data?.data?.let { match(it) }
    }

    private fun refresh() {
        if (busy) return
        busy = true; show("Updating…")
        thread {
            var msg = ""
            try {
                Slate.sync(this).forEach { SyncWorker.notify(this, it) }
                SyncWorker.schedule(this); SyncWorker.remind(this)
            } catch (e: Slate.BadLogin) { msg = e.message!! }
            catch (e: Exception) { msg = "Update failed: ${e.javaClass.simpleName} ${e.message}" }
            busy = false
            runOnUiThread { show(msg) }
        }
    }

    private fun logout() {
        val theme = store(this).getString("theme", "aurora")
        WorkManager.getInstance(this).cancelUniqueWork("sync")
        store(this).edit().clear().putString("theme", theme).apply()
        CookieManager.getInstance().removeAllCookies(null)
        startActivity(Intent(this, SignInActivity::class.java)); finish()
    }

    /** Suggests which assignment a chosen file belongs to, from the file name. */
    private fun match(uri: Uri) {
        val name = contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null } ?: "file"
        fun tok(s: String) = s.substringBeforeLast('.').lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 1 }.toSet()
        val f = tok(name)
        val items = JSONObject(store(this).getString("items", "{}")!!)
        val c = items.keys().asSequence().filter { "/mod/assign/" in it && !items.getJSONObject(it).optBoolean("s") }
            .map { it to items.getJSONObject(it) }
            .sortedByDescending { pr -> f.intersect(tok(pr.second.getString("t") + " " + pr.second.getString("c"))).fold(0) { acc, w -> acc + (if (w.first().isDigit()) 3 else 1) } }
            .take(5).toList()
        if (c.isEmpty()) { Toast.makeText(this, "No open assignments found. Update first.", Toast.LENGTH_LONG).show(); return }
        val labels = c.mapIndexed { i, pr -> (if (i == 0) "Best match: " else "") + pr.second.getString("t") + " (" + pr.second.getString("c") + ")" }
        AlertDialog.Builder(this).setTitle("Which assignment is this file for?").setItems(labels.toTypedArray()) { _, i ->
            startActivity(Intent(this, LoginActivity::class.java)
                .putExtra("url", c[i].first.substringBefore("&") + "&action=editsubmission")
                .setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.show()
    }

    private fun show(status: String = "") {
        val p = store(this)
        val th = Themes.current(this)
        val json = JSONObject(p.getString("items", "{}")!!)
        val every = json.keys().asSequence().map { it to json.getJSONObject(it) }.sortedBy { it.second.getLong("d") }.toList()
        val all = every.filter { it.second.getLong("d") > 0 || "/mod/assign/" in it.first || "/mod/quiz/" in it.first }
        val now = System.currentTimeMillis()
        val fmt = SimpleDateFormat("EEE d MMM, h:mm a", Locale.ENGLISH)
        val open = all.filter { !it.second.optBoolean("s") }
        val late = open.filter { it.second.getLong("d") in 1 until now }
        val next = open.filter { it.second.getLong("d") >= now }
        val todo = open.filter { "/mod/assign/" in it.first }
        val week = next.count { it.second.getLong("d") < now + 7 * 86400000L }
        val today = next.filter { it.second.getLong("d") < now + 86400000L }
        val low = Regex("(\\d{1,3}(?:\\.\\d+)?)\\s*%").findAll(p.getString("sap_attendance", "")!!).any { it.groupValues[1].toDouble() < 75 }
        val dev = p.getBoolean("dev", false)

        fun section(title: String, list: List<Pair<String, JSONObject>>, color: String) =
            if (list.isEmpty()) "" else (if (title.isEmpty()) "" else "<h2>$title</h2>") + list.joinToString("") { (url, o) ->
                val d = o.getLong("d")
                "<a class=card style='border-left-color:$color' href=\"${htmlEncode(url)}\"><b>${htmlEncode(o.getString("t"))}</b>" +
                    "<small>${htmlEncode(o.getString("c"))}</small>" +
                    (if (d > 0) "<small style='color:$color'>${fmt.format(Date(d))}</small>" else "") + "</a>"
            }
        fun folded(title: String, part: String) = every.filter { part in it.first }.let {
            if (it.isEmpty()) "" else "<details><summary>$title (${it.size})</summary>${section("", it, "var(--a1)")}</details>" }
        fun kpi(n: Int, label: String, color: String) = "<div class=kpi><strong style='color:$color'>$n</strong>$label</div>"
        fun sap(key: String, title: String) = "<details class=card><summary>$title</summary><pre>" +
            htmlEncode(p.getString("sap_$key", null) ?: "Open this page once in SAP to load it.") + "</pre></details>"

        val body = when (tab) {
            "slate" -> section("Not submitted", todo, "#ef4444") + section("Quizzes", all.filter { "/mod/quiz/" in it.first }, "#f59e0b") +
                folded("Announcements and discussions", "forum/discuss") + folded("Marks", "grade:") + folded("Lecture files", "/mod/resource/") +
                folded("Folders", "/mod/folder/") + folded("Links", "/mod/url/") + folded("Pages", "/mod/page/")
            "timetable" -> "<h2>Today</h2>" + (section("", today, "var(--a1)").ifEmpty { "<p>Nothing due in the next 24 hours.</p>" }) +
                "<h2>SAP timetable</h2>" + sap("timetable", "Weekly classes (saved from SAP)")
            "sap" -> "<a class=btn href='app://sap'>Open SAP and update</a><small>Pages you open in SAP are saved here automatically.</small>" +
                sap("attendance", "Attendance") + sap("courses", "Registered courses") + sap("results", "Results") +
                sap("fee", "Fee") + sap("exam", "Exam card")
            "settings" -> "<h2>Theme</h2><div class=sws>" + Themes.all.joinToString("") {
                "<a class=sw style='${if (it.id == th.id) "border-color:var(--a1)" else ""}' href='app://theme/${it.id}'><i style='background:linear-gradient(135deg,${it.a1},${it.a2})'></i>${it.name}</a>" } + "</div>" +
                "<h2>Data</h2><a class=card href='app://sync'><b>Refresh now</b><small>The app also refreshes when you open it and about every 15 minutes in the background.</small></a>" +
                "<a class=card href='app://dev'><b>Developer mode: ${if (dev) "On" else "Off"}</b><small>Shows the page inspector in SAP.</small></a>" +
                "<a class=card style='border-left-color:#ef4444' href='app://logout'><b>Sign out</b><small>Deletes everything saved on this phone.</small></a>"
            else -> "<div class=grid>${kpi(late.size, "Overdue", "#ef4444")}${kpi(week, "This week", "#f59e0b")}${kpi(todo.size, "To submit", "var(--a1)")}</div>" +
                "<a class=btn href='app://upload'>Upload an assignment</a>" +
                (if (low) "<div class=card style='border-left-color:#ef4444'>Your attendance looks below 75%. Check the SAP tab.</div>" else "") +
                section("Upcoming deadlines", next, "#f59e0b") + section("Overdue", late.reversed(), "#ef4444") +
                (if (next.isEmpty() && late.isEmpty()) "<p>No pending deadlines.</p>" else "")
        }
        fun nav(id: String, label: String) = "<a href='app://tab/$id' class='${if (tab == id) "on" else ""}'>$label</a>"
        val last = p.getLong("last", 0).let { if (it == 0L) "Not updated yet" else "Updated " + fmt.format(Date(it)) }
        val html = """<meta name=viewport content="width=device-width,initial-scale=1"><style>
:root{--bg:${th.bg};--card:${th.card};--text:${th.text};--muted:${th.muted};--line:${th.line};--a1:${th.a1};--a2:${th.a2};--on:${if (th.dark) th.bg else "#fff"}}
body{margin:0;padding:18px 16px 96px;font-family:sans-serif;color:var(--text);background:var(--bg)}
header{display:flex;gap:12px;align-items:center}h1{font-size:20px;margin:0}h2{font-size:15px;margin:22px 0 8px}
small{display:block;color:var(--muted);margin-top:4px}a{text-decoration:none;color:inherit}
.grid{display:flex;gap:8px;margin:16px 0}.kpi{flex:1;text-align:center;background:var(--card);border:1px solid var(--line);border-radius:16px;padding:12px 4px;font-size:12px;color:var(--muted)}
.kpi strong{display:block;font-size:26px}
.card{display:block;background:var(--card);border:1px solid var(--line);border-left:4px solid var(--a1);border-radius:16px;padding:13px;margin-bottom:8px}
.btn{display:block;text-align:center;font-weight:bold;padding:13px;border-radius:16px;margin:12px 0;color:var(--on);background:linear-gradient(135deg,var(--a1),var(--a2))}
summary{padding:12px 0;font-weight:bold}pre{white-space:pre-wrap;color:var(--muted);font-size:12px}
.sws{display:flex;flex-wrap:wrap;gap:8px}.sw{width:calc(50% - 4px);box-sizing:border-box;display:flex;gap:10px;align-items:center;background:var(--card);border:2px solid var(--line);border-radius:14px;padding:10px}
.sw i{width:26px;height:26px;border-radius:50%}
footer{position:fixed;left:0;right:0;bottom:0;display:flex;gap:4px;padding:8px 10px 14px;background:var(--bg);border-top:1px solid var(--line)}
footer a{flex:1;text-align:center;font-size:12px;padding:10px 0;border-radius:12px;color:var(--muted)}footer a.on{background:var(--card);color:var(--a1);font-weight:bold}
</style>
<header><svg width=42 height=42 viewBox="0 0 48 48"><rect width=48 height=48 rx=13 fill="${th.card}"/><path fill="${th.a1}" d="M24 11L44 20L24 29L4 20z"/><path fill="${th.a2}" d="M13 27l11 5l11-5v8q-11 7-22 0z"/></svg>
<div><h1>UOL Copilot</h1><small>$last</small></div></header>
<p style="color:${th.a2}">${htmlEncode(status)}</p>
$body
<footer>${nav("home", "Home")}${nav("timetable", "Timetable")}${nav("slate", "SLATE")}${nav("sap", "SAP")}${nav("settings", "Settings")}</footer>"""
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }
}
