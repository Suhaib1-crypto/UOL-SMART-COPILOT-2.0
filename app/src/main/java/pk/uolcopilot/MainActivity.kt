package pk.uolcopilot

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.TextUtils.htmlEncode
import android.webkit.*
import android.widget.FrameLayout
import android.widget.Toast
import androidx.work.WorkManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.*
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var tab = "home"
    private var sub = ""
    private var busy = false
    private var sapBusy = false
    private var sapMsg = ""
    private var now = 0L

    private class It(val url: String, val t: String, val c: String, val ci: Int, val d: Long, val s: Boolean)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = store(this)
        if (!p.getBoolean("terms", false) || !(p.getBoolean("slate_done", false) || p.getBoolean("slate", false))) {
            startActivity(Intent(this, SignInActivity::class.java)); finish(); return
        }
        web = WebView(this)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "app") route(u) else if (u.scheme == "https")
                    startActivity(Intent(this@MainActivity, LoginActivity::class.java).putExtra("url", u.toString()))
                return true
            }
        }
        setContentView(FrameLayout(this).apply { fitsSystemWindows = true; addView(web) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
    }

    private fun route(u: Uri) {
        val p = store(this)
        when (u.host) {
            "tab" -> { tab = u.lastPathSegment!!; sub = ""; show() }
            "go" -> { sub = u.lastPathSegment!!; show() }
            "theme" -> { p.edit().putString("theme", u.lastPathSegment).apply(); show() }
            "sync" -> { refresh(true) }
            "slatesync" -> refresh(false)
            "sapsync" -> runSap()
            "slate" -> startActivityForResult(Intent(this, LoginActivity::class.java).putExtra("site", "slate"), 1)
            "openslate" -> startActivity(Intent(this, LoginActivity::class.java).putExtra("url", Slate.BASE))
            "opensap" -> startActivityForResult(Intent(this, LoginActivity::class.java).putExtra("site", "sap"), 1)
            "upload" -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 3)
            "dev" -> { p.edit().putBoolean("dev", !p.getBoolean("dev", false)).apply(); show() }
            "logout" -> logout()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::web.isInitialized) return
        show()
        if (System.currentTimeMillis() - store(this).getLong("last", 0) > 120000) refresh(false)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (sub.isNotEmpty()) { sub = ""; show() } else super.onBackPressed() }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (res != RESULT_OK) return
        if (req == 3) data?.data?.let { match(it) }
        if (req == 1) refresh(true)
    }

    private fun refresh(andSap: Boolean) {
        if (busy) return
        busy = true; show()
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
                if (p.getString("sap_cookie", null) != null && (andSap || System.currentTimeMillis() - p.getLong("sap_last", 0) > 6 * 3600000L)) runSap()
            }
        }
    }

    private fun runSap() {
        val p = store(this)
        if (sapBusy) return
        if (p.getString("sap_cookie", null) == null) { Toast.makeText(this, "Sign in to SAP first (Settings)", Toast.LENGTH_LONG).show(); return }
        sapBusy = true; sapMsg = "Reading SAP…"; show()
        SapSync.run(this) { m, fin ->
            runOnUiThread {
                sapMsg = m
                if (fin) { sapBusy = false; p.edit().putString("sap_status", if (m.startsWith("SAP updated")) "" else m).apply() }
                show()
            }
        }
    }

    private fun logout() {
        val theme = store(this).getString("theme", "blue")
        WorkManager.getInstance(this).cancelUniqueWork("sync")
        WorkManager.getInstance(this).cancelUniqueWork("sap6")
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
        val c = load(store(this)).filter { "/mod/assign/" in it.url && !it.s }
            .sortedByDescending { x -> f.intersect(tok(x.t + " " + x.c)).fold(0) { acc, w -> acc + (if (w.first().isDigit()) 3 else 1) } }.take(5)
        if (c.isEmpty()) { Toast.makeText(this, "No open assignments found. Update first.", Toast.LENGTH_LONG).show(); return }
        val labels = c.mapIndexed { i, x -> (if (i == 0) "Best match: " else "") + x.t + " (" + x.c + ")" }
        AlertDialog.Builder(this).setTitle("Which assignment is this file for?").setItems(labels.toTypedArray()) { _, i ->
            startActivity(Intent(this, LoginActivity::class.java)
                .putExtra("url", c[i].url.substringBefore("&") + "&action=editsubmission")
                .setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.show()
    }

    private fun load(p: SharedPreferences): List<It> {
        val j = JSONObject(p.getString("items", "{}")!!)
        return j.keys().asSequence().map { k ->
            val o = j.getJSONObject(k)
            It(k, o.getString("t"), o.getString("c"), o.optInt("ci"), o.getLong("d"), o.optBoolean("s"))
        }.toList()
    }

    private fun esc(s: String): String = htmlEncode(s)
    private fun isTask(x: It) = "/mod/assign/" in x.url || "/mod/quiz/" in x.url

    private fun taskCard(x: It): String {
        val d = x.d
        val color = when {
            d in 1 until now -> "#ef4444"
            d > 0 && d - now < 6 * 3600000L -> "#ef4444"
            d > 0 && d - now < 86400000L -> "#f59e0b"
            else -> "var(--a1)"
        }
        val est = Util.estimate(x.url)
        return "<a class=card style='border-left-color:$color' href=\"${esc(x.url)}\"><b>${esc(x.t)}</b>" +
            "<small>${Util.kind(x.url)} · ${esc(x.c)}</small>" +
            (if (d > 0) "<small style='color:$color'>${Util.dateFmt().format(Date(d))} · ${Util.remain(d)}</small>" else "") +
            (if (est.isNotEmpty() && !x.s) "<small>Usually takes $est</small>" else "") + "</a>"
    }

    private fun plainCard(x: It, status: String = ""): String =
        "<a class=card href=\"${esc(x.url)}\"><b>${esc(x.t)}</b><small>${Util.kind(x.url)}${if (status.isNotEmpty()) " · $status" else ""}</small></a>"

    private fun classCard(c: Alerts.Cls, atts: List<Alerts.Att>): String {
        val pc = Alerts.match(c, atts)?.pct
        val flag = when {
            pc == null -> ""
            pc < 80 -> "<small style='color:#ef4444'>Important: attendance ${pc.toInt()}%. Do not miss this class.</small>"
            else -> "<small>Attendance ${pc.toInt()}%</small>"
        }
        val tf = Util.timeFmt()
        return "<div class=card><b>${esc(c.title)}</b><small>${tf.format(Date(c.start))} – ${tf.format(Date(c.end))}</small>" +
            (if (c.text.isNotBlank()) "<small>${esc(c.text)}</small>" else "") + flag + "</div>"
    }

    private fun attBlock(atts: List<Alerts.Att>): String {
        val withPct = atts.filter { it.pct != null }.sortedBy { it.pct }
        if (withPct.isEmpty()) return atts.joinToString("") { "<div class=card><small>${esc(it.cells.joinToString(" · "))}</small></div>" }
        return withPct.joinToString("") { a ->
            val pc = a.pct!!
            val col = if (pc < 75) "#ef4444" else if (pc < 80) "#f59e0b" else "#22c55e"
            "<div class=card style='border-left-color:$col'><b>${esc(a.name)}</b><small style='color:$col'>${pc.toInt()}%" +
                (if (pc < 75) " · below 75%, attendance short" else "") + "</small><div class=bar><i style='width:${pc.toInt().coerceAtMost(100)}%;background:$col'></i></div></div>"
        }
    }

    private fun sameDay(a: Long, b: Long): Boolean {
        val x = Calendar.getInstance().apply { timeInMillis = a }
        val y = Calendar.getInstance().apply { timeInMillis = b }
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
    }

    private fun show() {
        val p = store(this)
        val th = Themes.current(this)
        now = System.currentTimeMillis()
        val all = load(p)
        val tasks = all.filter { isTask(it) }
        val pending = tasks.filter { !it.s }.sortedBy { if (it.d == 0L) Long.MAX_VALUE else it.d }
        val overdue = pending.filter { it.d in 1 until now }
        val todo = pending.filter { "/mod/assign/" in it.url }
        val upcoming = pending.filter { it.d >= now }
        val week = upcoming.count { it.d < now + 7 * 86400000L }
        val soonQuiz = pending.filter { "/mod/quiz/" in it.url && it.d >= now && it.d < now + 2 * 3600000L }
        val atts = Alerts.attendance(p)
        val cls = Alerts.classes(p)
        val dev = p.getBoolean("dev", false)
        val st = (p.getString("status", "") ?: "").ifEmpty { p.getString("sap_status", "") ?: "" }
        val first = p.getString("name", null)?.trim()?.split(" ")?.firstOrNull()?.lowercase()?.replaceFirstChar { it.uppercase() }
        val fmt = Util.dateFmt()

        fun kpi(href: String, n: Int, label: String, color: String) = "<a class=kpi href='$href'><strong style='color:$color'>$n</strong>$label</a>"
        fun header(title: String, subtitle: String) = "<h1>$title</h1><small>$subtitle</small>"
        val attention = if (!p.getBoolean("badLogin", false)) "" else
            "<a class=card style='border-left-color:#ef4444' href='app://slate'><b>Sign in to SLATE</b><small>Automatic sign-in did not work. Tap here to sign in once.</small></a>"
        val loader = if (!busy && !sapBusy) "" else
            "<div class=card><div class=spin></div><b>${if (sapBusy) esc(sapMsg) else "Reading SLATE…"}</b><small>Please wait. The first read can take a few minutes.</small></div>"
        val urgent = pending.filter { it.d > 0 && it.d < now + 2 * 86400000L }.take(5)

        val body: String = if (p.getLong("last", 0) == 0L && loader.isNotEmpty()) header("Getting ready", "Reading your data") + loader
        else if (sub == "overdue") header("Overdue", "${overdue.size} tasks") + overdue.joinToString("") { taskCard(it) }.ifEmpty { "<p>Nothing overdue.</p>" }
        else if (sub == "todo") header("To submit", "${todo.size} assignments") + todo.joinToString("") { taskCard(it) }.ifEmpty { "<p>All assignments are submitted.</p>" }
        else if (sub == "courses") {
            val arr = runCatching { JSONArray(p.getString("courses", "[]")) }.getOrDefault(JSONArray())
            header("My courses", "Current semester") + (0 until arr.length()).joinToString("") { i ->
                val c = arr.getJSONObject(i)
                val n = pending.count { it.ci == c.getInt("id") }
                "<a class=card href='app://go/course-${c.getInt("id")}'><b>${esc(c.getString("name"))}</b><small>${if (n == 0) "Nothing pending" else "$n pending"}</small></a>"
            }.ifEmpty { "<p>No courses yet. Pull an update from Settings.</p>" }
        } else if (sub.startsWith("course-")) {
            val id = sub.removePrefix("course-").toIntOrNull() ?: 0
            val mine = all.filter { it.ci == id }
            val name = mine.firstOrNull()?.c ?: "Course"
            header(esc(name), "Everything in this course") +
                "<a class=btn href='${Slate.BASE}/course/view.php?id=$id'>Open course in SLATE</a>" +
                (mine.filter { isTask(it) && !it.s }.sortedBy { if (it.d == 0L) Long.MAX_VALUE else it.d }.let { l -> if (l.isEmpty()) "" else "<h2>Still to do</h2>" + l.joinToString("") { taskCard(it) } }) +
                (mine.filter { isTask(it) && it.s }.let { l -> if (l.isEmpty()) "" else "<h2>Done</h2>" + l.joinToString("") { plainCard(it, "✓ Done") } }) +
                (mine.filter { "forum/discuss" in it.url }.let { l -> if (l.isEmpty()) "" else "<h2>Discussions</h2>" + l.joinToString("") { plainCard(it) } }) +
                (mine.filter { it.url.startsWith("grade:") }.let { l -> if (l.isEmpty()) "" else "<h2>Marks</h2>" + l.joinToString("") { "<div class=card><b>${esc(it.t)}</b></div>" } }) +
                (mine.filter { !isTask(it) && "forum/discuss" !in it.url && !it.url.startsWith("grade:") && it.url.startsWith("http") }
                    .let { l -> if (l.isEmpty()) "" else "<h2>Materials</h2>" + l.joinToString("") { plainCard(it) } })
        } else when (tab) {
            "timetable" -> {
                val today = cls.filter { sameDay(it.start, now) }
                val tomorrow = cls.filter { sameDay(it.start, now + 86400000L) }
                header("Timetable", "Today and attendance") +
                    "<h2>Today</h2>" + today.joinToString("") { classCard(it, atts) }.ifEmpty { "<p>${if (cls.isEmpty()) "No timetable read yet. Update SAP from Settings." else "No classes today."}</p>" } +
                    (if (tomorrow.isEmpty()) "" else "<h2>Tomorrow</h2>" + tomorrow.joinToString("") { classCard(it, atts) }) +
                    "<h2>Attendance</h2>" + attBlock(atts).ifEmpty { "<p>No attendance read yet. Update SAP from Settings.</p>" } +
                    (if (dev) "<pre>${esc(p.getString("sap_attendance_data", "") ?: "")}\n\n${esc(p.getString("sap_timetable_data", "") ?: "")}</pre>" else "")
            }
            "slate" -> header("SLATE", p.getString("diag", "") ?: "") + attention +
                "<div class=grid>${kpi("app://go/overdue", overdue.size, "Overdue", "#ef4444")}${kpi("app://go/todo", todo.size, "To submit", "var(--a1)")}</div>" +
                "<a class=btn href='app://go/courses'>My courses</a><a class=btn href='app://upload'>Upload an assignment</a>" +
                (if (urgent.isEmpty()) "" else "<h2>Most urgent</h2>" + urgent.joinToString("") { taskCard(it) }) +
                (upcoming.filter { it !in urgent }.take(8).let { l -> if (l.isEmpty()) "" else "<h2>Coming up</h2>" + l.joinToString("") { taskCard(it) } })
            "settings" -> header("Settings", "") +
                "<h2>Simple themes</h2><div class=sws>" + Themes.simple.joinToString("") { swatch(it, th) } + "</div>" +
                "<h2>Animated themes</h2><div class=sws>" + Themes.animated.joinToString("") { swatch(it, th) } + "</div>" +
                "<h2>Accounts</h2><a class=card href='app://openslate'><b>Open SLATE</b><small>Official SLATE site, signed in for you.</small></a>" +
                "<a class=card href='app://opensap'><b>Open SAP</b><small>Official SAP portal, signed in for you.</small></a>" +
                "<h2>Update</h2><a class=card href='app://slatesync'><b>Update SLATE now</b><small>${p.getLong("last", 0).let { if (it == 0L) "Not updated yet" else "Last: " + fmt.format(Date(it)) }}. Also runs by itself about every 15 minutes.</small></a>" +
                "<a class=card href='app://sapsync'><b>Update SAP now</b><small>${p.getLong("sap_last", 0).let { if (it == 0L) "Not updated yet" else "Last: " + fmt.format(Date(it)) }}. Also runs every evening around 6 PM.</small></a>" +
                "<h2>Other</h2><a class=card href='app://dev'><b>Developer mode: ${if (dev) "On" else "Off"}</b><small>Shows raw data and the SAP page inspector.</small></a>" +
                "<a class=card style='border-left-color:#ef4444' href='app://logout'><b>Sign out</b><small>Deletes everything saved on this phone.</small></a>" +
                (if (dev) "<pre>${esc(p.getString("sap_log", "") ?: "")}</pre>" else "")
            else -> {
                val today = cls.filter { sameDay(it.start, now) }
                val low = atts.filter { (it.pct ?: 100.0) < 75 }
                header("Hello, ${esc(first ?: "there")}", Util.dateFmt().format(Date(now))) + attention + loader +
                    soonQuiz.joinToString("") { "<a class=card style='border-left-color:#ef4444' href=\"${esc(it.url)}\"><b>Quiz ${Util.remain(it.d)}</b><small>${esc(it.t)} · ${esc(it.c)}</small></a>" } +
                    "<div class=grid>${kpi("app://go/overdue", overdue.size, "Overdue", "#ef4444")}${kpi("app://go/todo", todo.size, "To submit", "var(--a1)")}${kpi("app://tab/slate", week, "This week", "#f59e0b")}</div>" +
                    (if (low.isEmpty()) "" else "<a class=card style='border-left-color:#ef4444' href='app://tab/timetable'><b>Attendance short in ${low.size} subject${if (low.size > 1) "s" else ""}</b><small>${esc(low.take(3).joinToString(", ") { it.name })}</small></a>") +
                    (if (today.isEmpty()) "" else "<h2>Today's classes</h2>" + today.take(3).joinToString("") { classCard(it, atts) }) +
                    (if (urgent.isEmpty()) "" else "<h2>Needs attention</h2>" + urgent.take(3).joinToString("") { taskCard(it) }) +
                    "<div class=grid><a class=kpi href='app://go/courses'>My courses</a><a class=kpi href='app://upload'>Upload</a><a class=kpi href='app://tab/timetable'>Attendance</a></div>"
            }
        }

        fun nav(id: String, label: String) = "<a href='app://tab/$id' class='${if (tab == id && sub.isEmpty()) "on" else ""}'>$label</a>"
        val scene = if (th.scene.isEmpty()) "" else Fx.scene(th.scene, th.a1, th.a2, th.text)
        val cardBg = if (th.scene.isEmpty()) th.card else th.card + "CC"
        val html = """<meta name=viewport content="width=device-width,initial-scale=1"><style>
:root{--bg:${th.bg};--card:$cardBg;--text:${th.text};--muted:${th.muted};--line:${th.line};--a1:${th.a1};--a2:${th.a2};--on:${if (th.dark && th.a1 != "#FFFFFF") th.bg else if (th.a1 == "#FFFFFF") "#000" else "#fff"}}
body{margin:0;padding:18px 16px 96px;font-family:sans-serif;color:var(--text);background:var(--bg)}
main{position:relative;z-index:1}#fx{position:fixed;inset:0;overflow:hidden;pointer-events:none;z-index:0}
h1{font-size:24px;margin:6px 0 0}h2{font-size:15px;margin:22px 0 8px}small{display:block;color:var(--muted);margin-top:4px}a{text-decoration:none;color:inherit}
.grid{display:flex;gap:8px;margin:16px 0}
.kpi{flex:1;text-align:center;background:var(--card);border:1px solid var(--line);border-radius:16px;padding:12px 4px;font-size:12px;color:var(--muted);font-weight:bold}
.kpi strong{display:block;font-size:26px}
.card{display:block;background:var(--card);border:1px solid var(--line);border-left:4px solid var(--a1);border-radius:16px;padding:13px;margin-bottom:8px}
.btn{display:block;text-align:center;font-weight:bold;padding:14px;border-radius:16px;margin:10px 0;color:var(--on);background:linear-gradient(110deg,var(--a1),var(--a2),var(--a1));background-size:200% 100%;animation:shine 5s linear infinite}
.card,.kpi,.btn,.sw{transition:transform .15s;animation-fill-mode:both}.card:active,.kpi:active,.btn:active,.sw:active{transform:scale(.96)}
main>.card,main>.kpi,main>a.card{animation:pop .45s both}.grid .kpi{animation:pop .45s both}
@keyframes pop{from{opacity:0;transform:translateY(14px)}to{opacity:1;transform:none}}
@keyframes shine{to{background-position:-200% 0}}
.bar{height:6px;border-radius:3px;background:var(--line);margin-top:8px;overflow:hidden}.bar i{display:block;height:100%;border-radius:3px}
summary{padding:12px 0;font-weight:bold}pre{white-space:pre-wrap;color:var(--muted);font-size:11px}
.sws{display:flex;flex-wrap:wrap;gap:8px}.sw{width:calc(50% - 4px);box-sizing:border-box;display:flex;gap:10px;align-items:center;background:var(--card);border:2px solid var(--line);border-radius:14px;padding:10px;font-size:13px}
.sw i{width:26px;height:26px;border-radius:50%;flex:none}
.spin{width:22px;height:22px;border-radius:50%;border:3px solid var(--line);border-top-color:var(--a1);animation:spin 1s linear infinite;margin-bottom:8px}@keyframes spin{to{transform:rotate(360deg)}}
footer{z-index:10;position:fixed;left:0;right:0;bottom:0;display:flex;gap:4px;padding:8px 10px 14px;background:var(--bg);border-top:1px solid var(--line)}
footer a{flex:1;text-align:center;font-size:12px;padding:10px 0;border-radius:12px;color:var(--muted);transition:background .2s}footer a.on{background:var(--card);color:var(--a1);font-weight:bold}
${Fx.CSS}
@media(prefers-reduced-motion:reduce){.f{animation:none}}
</style>
<div id=fx>$scene</div>
<main>${if (st.isNotEmpty()) "<div class=card style='border-left-color:#ef4444'><small style='color:var(--text)'>${esc(st)}</small></div>" else ""}$body</main>
<footer>${nav("home", "Home")}${nav("timetable", "Timetable")}${nav("slate", "SLATE")}${nav("settings", "Settings")}</footer>"""
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    private fun swatch(t: Th, cur: Th) =
        "<a class=sw style='${if (t.id == cur.id) "border-color:var(--a1)" else ""}' href='app://theme/${t.id}'><i style='background:linear-gradient(135deg,${t.a1},${t.a2});border:1px solid ${t.line}'></i>${t.name}</a>"
}
