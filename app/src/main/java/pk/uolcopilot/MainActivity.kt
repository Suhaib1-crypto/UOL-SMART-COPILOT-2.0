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
                    "slate" -> startActivityForResult(Intent(this@MainActivity, LoginActivity::class.java).putExtra("site", "slate"), 1)
                    "sapsync" -> runSap()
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
        if (req == 1) refresh()
    }

    private fun refresh() {
        if (busy) return
        busy = true; show("Updating…")
        thread {
            var msg = ""
            try {
                Slate.sync(this).forEach { SyncWorker.notify(this, it) }
                SyncWorker.schedule(this); SyncWorker.remind(this); SapWorker.schedule(this)
            } catch (e: Slate.BadLogin) { msg = e.message!! }
            catch (e: Exception) { msg = "Update failed: ${e.javaClass.simpleName} ${e.message}" }
            if (msg.isNotEmpty()) store(this).edit().putString("status", msg).apply()
            busy = false
            runOnUiThread {
                show()
                val p = store(this)
                if (p.getString("sap_cookie", null) != null && System.currentTimeMillis() - p.getLong("sap_last", 0) > 6 * 3600000L) runSap()
            }
        }
    }

    private fun runSap() {
        val p = store(this)
        if (p.getString("sap_cookie", null) == null) { Toast.makeText(this, "Open SAP and sign in once first", Toast.LENGTH_LONG).show(); return }
        SapSync.run(this) { m, fin -> runOnUiThread { if (fin) p.edit().putString("status", if (m.startsWith("SAP updated")) "" else m).apply(); show(m) } }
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

    private fun fxHtml(id: String): String {
        fun f(sym: String, cls: String, x: Int, y: Int, dur: Int, delay: Int, size: Int) =
            "<span class='f $cls' style='left:$x%;${if (cls == "sway") "bottom:${y}px" else "top:$y%"};font-size:${size}px;animation-duration:${dur}s;animation-delay:-${delay}s'>$sym</span>"
        fun many(syms: List<String>, cls: String, y: Int, dur: Int, size: Int) =
            syms.mapIndexed { i, s -> f(s, cls, 4 + i * (90 / syms.size), if (cls == "twinkle") (y + i * 37) % 80 else y, dur + i * 3, i * 5, size) }.joinToString("")
        return when (id) {
            "forest" -> f("🐦", "fly", 0, 12, 26, 4, 22) + f("🦜", "fly", 0, 24, 38, 20, 20) + f("🐦", "fly", 0, 34, 32, 10, 18) +
                f("🦋", "drift", 70, 40, 9, 2, 22) + f("🦋", "drift", 20, 62, 11, 5, 20) + many(listOf("🍃", "🍂", "🍃", "🍃"), "fall", 0, 14, 16) +
                f("🌲", "sway", 2, 72, 5, 0, 46) + f("🌳", "sway", 17, 72, 6, 1, 42) + f("🌸", "sway", 36, 72, 4, 2, 26) +
                f("🌷", "sway", 52, 72, 5, 0, 26) + f("🌻", "sway", 68, 72, 6, 3, 30) + f("🌳", "sway", 84, 72, 7, 1, 46)
            "aurora" -> many(List(14) { if (it % 2 == 0) "✦" else "•" }, "twinkle", 10, 4, 14) +
                f("🛰️", "fly", 0, 8, 60, 10, 22) + f("🚀", "fly", 0, 45, 80, 40, 20) + f("✦", "twinkle", 85, 70, 5, 1, 16) + f("✦", "twinkle", 12, 82, 6, 2, 12)
            "midnight" -> many(List(12) { if (it % 2 == 0) "⭐" else "✨" }, "twinkle", 15, 4, 14) + f("🌙", "pulse", 78, 5, 6, 0, 36) + f("🌠", "fly", 0, 18, 22, 6, 20)
            "berry" -> many(listOf("🌸", "💖", "🎀", "🌷", "🌸", "💖", "🎀", "🌷"), "rise", 0, 14, 18) + f("🦋", "drift", 15, 30, 9, 0, 22) +
                f("🦋", "drift", 75, 55, 11, 4, 20) + f("🦋", "drift", 45, 75, 10, 2, 18)
            "rose" -> many(List(8) { "🌸" }, "fall", 0, 13, 18) + f("🦋", "drift", 70, 35, 9, 1, 22) + f("🦋", "drift", 20, 65, 11, 3, 20) + f("🐦", "fly", 0, 15, 36, 8, 20)
            "sunset" -> f("☀️", "pulse", 74, 4, 6, 0, 40) + f("☁️", "fly", 0, 12, 70, 5, 34) + f("☁️", "fly", 0, 30, 90, 40, 30) +
                f("☁️", "fly", 0, 48, 80, 20, 26) + f("🐦", "fly", 0, 20, 30, 3, 20) + f("🐦", "fly", 0, 26, 36, 14, 18) + f("🦅", "fly", 0, 8, 44, 25, 22)
            "ocean" -> f("🐟", "fly", 0, 22, 30, 4, 22) + f("🐠", "fly", 0, 40, 38, 18, 22) + f("🐬", "fly", 0, 58, 44, 10, 28) +
                f("🐋", "fly", 0, 76, 70, 30, 34) + f("🐡", "fly", 0, 32, 34, 22, 20) + many(List(8) { "○" }, "rise", 0, 12, 14) +
                f("🪸", "sway", 10, 72, 6, 0, 30) + f("🪸", "sway", 70, 72, 7, 2, 30)
            else -> many(listOf("🍃", "🌿", "🍃", "🌿", "🍃", "🌿"), "fall", 0, 15, 17) + f("🐝", "drift", 25, 35, 6, 0, 20) +
                f("🐝", "drift", 75, 55, 7, 2, 18) + f("🦋", "drift", 50, 70, 10, 1, 20) + f("🌼", "sway", 5, 72, 5, 0, 26) +
                f("🌼", "sway", 30, 72, 6, 1, 24) + f("🌼", "sway", 60, 72, 5, 2, 26) + f("🌼", "sway", 88, 72, 6, 3, 24)
        }
    }

    private fun show(status: String = "") {
        val p = store(this)
        val st = status.ifEmpty { p.getString("status", "") ?: "" }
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

        val attention = if (!p.getBoolean("badLogin", false)) "" else
            "<a class=card style='border-left-color:#ef4444' href='app://slate'><b>Sign in to SLATE</b><small>Automatic sign-in did not work. Tap here to sign in once.</small></a>"
        val byCourse = open.filter { "/mod/assign/" in it.first || "/mod/quiz/" in it.first }.groupBy { it.second.getString("c") }
        val courseCards = if (byCourse.isEmpty()) "" else "<h2>Pending by course</h2>" + byCourse.entries.sortedByDescending { it.value.size }
            .joinToString("") { (c, l) -> "<div class=card><b>${htmlEncode(c)}</b><small>${l.size} pending</small></div>" }
        val body = when (tab) {
            "slate" -> attention + section("Not submitted", todo, "#ef4444") + section("Quizzes", all.filter { "/mod/quiz/" in it.first }, "#f59e0b") +
                folded("Announcements and discussions", "forum/discuss") + folded("Marks", "grade:") + folded("Lecture files", "/mod/resource/") +
                folded("Folders", "/mod/folder/") + folded("Links", "/mod/url/") + folded("Pages", "/mod/page/")
            "timetable" -> "<h2>Today</h2>" + (section("", today, "var(--a1)").ifEmpty { "<p>Nothing due in the next 24 hours.</p>" }) +
                "<h2>SAP timetable</h2>" + sap("timetable", "Weekly classes (saved from SAP)")
            "sap" -> "<a class=btn href='app://sapsync'>Update SAP now</a><a class=card href='app://sap'><b>Open SAP</b><small>Sign in here once. Updates then run on their own.</small></a>" +
                "<small>${p.getLong("sap_last", 0).let { if (it == 0L) "Not updated yet" else "SAP updated " + fmt.format(Date(it)) }}</small>" +
                (if (dev) "<pre>${htmlEncode(p.getString("sap_log", "") ?: "")}</pre>" else "") +
                sap("attendance", "Attendance") + sap("courses", "Registered courses") + sap("results", "Results") +
                sap("fee", "Fee") + sap("exam", "Exam card")
            "settings" -> "<h2>Theme</h2><div class=sws>" + Themes.all.joinToString("") {
                "<a class=sw style='${if (it.id == th.id) "border-color:var(--a1)" else ""}' href='app://theme/${it.id}'><i style='background:linear-gradient(135deg,${it.a1},${it.a2})'></i>${it.name}</a>" } + "</div>" +
                "<h2>Data</h2><small>${htmlEncode(p.getString("diag", "") ?: "")}</small><a class=card href='app://sync'><b>Refresh now</b><small>The app also refreshes when you open it and about every 15 minutes in the background.</small></a>" +
                "<a class=card href='app://dev'><b>Developer mode: ${if (dev) "On" else "Off"}</b><small>Shows the page inspector in SAP.</small></a>" +
                "<a class=card style='border-left-color:#ef4444' href='app://logout'><b>Sign out</b><small>Deletes everything saved on this phone.</small></a>"
            else -> attention + "<div class=grid>${kpi(late.size, "Overdue", "#ef4444")}${kpi(week, "This week", "#f59e0b")}${kpi(todo.size, "To submit", "var(--a1)")}</div>" +
                "<a class=btn href='app://upload'>Upload an assignment</a>" +
                (if (low) "<div class=card style='border-left-color:#ef4444'>Your attendance looks below 75%. Check the SAP tab.</div>" else "") +
                courseCards + section("Upcoming deadlines", next, "#f59e0b") + section("Overdue", late.reversed(), "#ef4444") +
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
footer{z-index:10;position:fixed;left:0;right:0;bottom:0;display:flex;gap:4px;padding:8px 10px 14px;background:var(--bg);border-top:1px solid var(--line)}
footer a{flex:1;text-align:center;font-size:12px;padding:10px 0;border-radius:12px;color:var(--muted)}footer a.on{background:var(--card);color:var(--a1);font-weight:bold}
.mark{width:42px;height:42px;border-radius:13px;background:var(--card);border:1px solid var(--line);display:grid;place-items:center;font-size:24px}
#fx{position:fixed;inset:0;overflow:hidden;pointer-events:none;z-index:5}
.f{position:absolute;opacity:.7;animation-iteration-count:infinite;animation-timing-function:linear;will-change:transform}
.fall{animation-name:fall}.rise{animation-name:rise}.fly{animation-name:fly}
.drift{animation-name:drift;animation-timing-function:ease-in-out}.pulse{animation-name:pulse;animation-timing-function:ease-in-out}
.twinkle{animation-name:twinkle;animation-timing-function:ease-in-out}.sway{animation-name:sway;animation-timing-function:ease-in-out;transform-origin:50% 100%}
@keyframes fall{from{transform:translateY(-12vh) rotate(0)}to{transform:translateY(112vh) rotate(360deg)}}
@keyframes rise{from{transform:translateY(112vh)}to{transform:translateY(-12vh) translateX(24px)}}
@keyframes fly{from{transform:translateX(-20vw)}50%{transform:translateX(50vw) translateY(-14px)}to{transform:translateX(120vw)}}
@keyframes drift{0%,100%{transform:translate(0,0)}25%{transform:translate(30px,-20px)}50%{transform:translate(-10px,-40px)}75%{transform:translate(-30px,-15px)}}
@keyframes pulse{0%,100%{transform:scale(1);opacity:.8}50%{transform:scale(1.12);opacity:1}}
@keyframes twinkle{0%,100%{opacity:.1}50%{opacity:.9}}
@keyframes sway{0%,100%{transform:rotate(-4deg)}50%{transform:rotate(4deg)}}
@media(prefers-reduced-motion:reduce){.f{animation:none}}
</style>
<div id=fx>${fxHtml(th.id)}</div>
<header><div class=mark>${Themes.marks[th.id] ?: "🎓"}</div>
<div><h1>UOL Copilot</h1><small>$last</small></div></header>
<p style="color:${th.a2}">${htmlEncode(st)}</p>
$body
<footer>${nav("home", "Home")}${nav("timetable", "Timetable")}${nav("slate", "SLATE")}${nav("sap", "SAP")}${nav("settings", "Settings")}</footer>"""
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }
}
