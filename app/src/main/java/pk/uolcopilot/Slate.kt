package pk.uolcopilot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.*
import java.text.SimpleDateFormat
import java.util.Locale

object Slate {
    const val BASE = "https://slate.uol.edu.pk"

    class BadLogin : Exception("SLATE sign-in failed. Tap 'Sign in to SLATE' to sign in once.")

    private var cookie = ""
    private var agent = ""
    private var lastHtml = ""

    private fun http(url: String, body: String? = null, type: String = "application/x-www-form-urlencoded"): Pair<String, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000; c.readTimeout = 30000
        c.setRequestProperty("Cookie", cookie)
        if (agent.isNotEmpty()) c.setRequestProperty("User-Agent", agent)
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", type)
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val text = c.inputStream.bufferedReader().use { it.readText() }
        return text to c.url.toString()
    }

    private fun find(re: String, s: String) = Regex(re).find(s)?.groupValues?.get(1)
    private fun clean(x: String) = x.replace(Regex("<span class=\"accesshide[\\s\\S]*?</span>|<[^>]+>"), " ")
        .replace("&amp;", "&").replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()

    private fun dashboard(): String? {
        val (html, url) = http("$BASE/my/")
        if ("/login/" in url) return null
        lastHtml = html
        return find("\"sesskey\":\"([^\"]+)\"", html)
    }

    private fun ajax(key: String, method: String, args: JSONObject): JSONObject? = runCatching {
        val req = JSONArray().put(JSONObject().put("index", 0).put("methodname", method).put("args", args))
        JSONArray(http("$BASE/lib/ajax/service.php?sesskey=$key", req.toString(), "application/json").first).optJSONObject(0)?.optJSONObject("data")
    }.getOrNull()

    /** Syncs and returns messages for things that are new or changed. */
    @Synchronized
    fun sync(ctx: Context): List<String> {
        val p = store(ctx)
        if (!p.contains("s_user") && !p.getBoolean("slate", false)) return emptyList()
        if (p.getBoolean("badLogin", false)) return emptyList()
        cookie = p.getString("cookie", "")!!
        agent = p.getString("agent", "")!!
        val key = dashboard()
            ?: (if (AutoLogin.run(ctx)) { cookie = p.getString("cookie", "")!!; agent = p.getString("agent", "")!!; dashboard() } else null)
            ?: run { p.edit().putBoolean("badLogin", true).apply(); throw BadLogin() }
        find("class=\"usertext[^\"]*\"[^>]*>([^<]+)<", lastHtml)?.trim()?.let { p.edit().putString("name", it).apply() }

        // Courses of the current semester
        val found = mutableListOf<Pair<Int, String>>()
        ajax(key, "core_course_get_enrolled_courses_by_timeline_classification", JSONObject().put("classification", "all").put("limit", 0))
            ?.optJSONArray("courses")?.let { arr ->
                val nowS = System.currentTimeMillis() / 1000
                val all = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { !it.optBoolean("hidden") }
                all.filter { it.optLong("startdate") == 0L || it.optLong("startdate") > nowS - 215L * 86400 }.ifEmpty { all }
                    .forEach { found.add(it.getInt("id") to it.getString("fullname")) }
            }
        if (found.isEmpty()) runCatching {
            val html = http("$BASE/my/courses.php").first + lastHtml + http("$BASE/user/profile.php").first
            Regex("<a[^>]+href=\"[^\"]*(?:course/view\\.php\\?id=|course=)(\\d+)\"[^>]*>([\\s\\S]*?)</a>").findAll(html).forEach { m ->
                val n = clean(m.groupValues[2])
                if (n.length > 3) found.add(m.groupValues[1].toInt() to n)
            }
        }
        val courses = found.distinctBy { it.first }
        p.edit().putString("courses", JSONArray(courses.map { JSONObject().put("id", it.first).put("name", it.second) }).toString()).apply()

        val old = JSONObject(p.getString("items", "{}")!!)
        val now = JSONObject(old.toString())
        fun put(k: String, t: String, c: String, ci: Int) {
            val prev = now.optJSONObject(k)
            now.put(k, JSONObject().put("t", t).put("c", c).put("ci", ci).put("d", prev?.optLong("d") ?: 0L).put("s", prev?.optBoolean("s") ?: false))
        }
        fun links(html: String, path: String) =
            Regex("<a[^>]+href=\"($BASE/mod/$path\\d+)\"[^>]*>([\\s\\S]*?)</a>").findAll(html)
                .map { it.groupValues[1] to clean(it.groupValues[2]) }.filter { it.second.isNotEmpty() }

        var fetched = 0
        for ((id, name) in courses) runCatching {
            val page = http("$BASE/course/view.php?id=$id").first
            for ((url, t) in links(page, "(?:assign|quiz|resource|folder|url|page|forum)/view\\.php\\?id=")) {
                put(url, t, name, id)
                if ("/mod/forum/" in url) runCatching {
                    for ((u, title) in links(http(url).first, "forum/discuss\\.php\\?d=")) if (!now.has(u)) put(u, title, name, id)
                }
                if (("/mod/assign/" in url || "/mod/quiz/" in url) && fetched < 60) runCatching {
                    val o = now.getJSONObject(url)
                    val prev = old.optJSONObject(url)
                    if (prev?.optBoolean("s") == true) { o.put("s", true); o.put("d", prev.optLong("d")); return@runCatching }
                    fetched++
                    val html = http(url).first
                    val txt = clean(html)
                    val quiz = "/mod/quiz/" in url
                    o.put("s", if (quiz) Regex("\\bFinished\\b").containsMatchIn(txt) else ("submissionstatussubmitted" in html || "Submitted for grading" in txt))
                    Regex((if (quiz) "Close[sd]?:?" else "Due:?") + "\\s*((?:Mon|Tues|Wednes|Thurs|Fri|Satur|Sun)day,? \\d{1,2} \\w+ \\d{4},? \\d{1,2}:\\d{2}\\s*[AP]M)").find(txt)?.let { m ->
                        runCatching {
                            val s = m.groupValues[1].replace(",", "").replace(Regex("(\\d)([AP]M)"), "\$1 \$2")
                            o.put("d", SimpleDateFormat("EEEE d MMMM yyyy h:mm a", Locale.ENGLISH).parse(s)!!.time)
                        }
                    }
                }
            }
            runCatching {
                val grades = http("$BASE/grade/report/user/index.php?id=$id").first
                for (row in Regex("<tr[\\s\\S]*?</tr>").findAll(grades)) {
                    fun cell(col: String) = Regex("<t[hd][^>]*column-$col\\b[^>]*>([\\s\\S]*?)</t[hd]>").find(row.value)?.let { clean(it.groupValues[1]) } ?: ""
                    val item = cell("itemname")
                    val grade = cell("grade")
                    if (item.isNotEmpty() && grade.any { it.isDigit() }) put("grade:$id:$item", "$item: $grade", name, id)
                }
            }
        }

        // Upcoming due dates from the calendar
        ajax(key, "core_calendar_get_action_events_by_timesort", JSONObject().put("limitnum", 50).put("timesortfrom", System.currentTimeMillis() / 1000 - 86400))
            ?.optJSONArray("events")?.let { events ->
                for (i in 0 until events.length()) {
                    val e = events.getJSONObject(i)
                    val url = e.optString("url").substringBefore("&action").ifEmpty { "event:${e.getInt("id")}" }
                    val co = e.optJSONObject("course")
                    val prev = now.optJSONObject(url)
                    now.put(url, JSONObject().put("s", false).put("t", e.getString("name")).put("c", co?.optString("fullname") ?: prev?.optString("c") ?: "")
                        .put("ci", co?.optInt("id") ?: prev?.optInt("ci") ?: 0).put("d", e.getLong("timesort") * 1000))
                }
            }

        val news = mutableListOf<String>()
        if (p.getBoolean("synced2", false)) for (k in now.keys()) {
            val n = now.getJSONObject(k)
            val o = old.optJSONObject(k)
            val est = Util.estimate(k).let { if (it.isEmpty()) "" else " (usually takes $it)" }
            if (o == null) news += "New: ${n.getString("t")}$est"
            else if (k.startsWith("grade:") && o.getString("t") != n.getString("t")) news += "Marks: ${n.getString("t")}"
            else if (o.getLong("d") != 0L && o.getLong("d") != n.getLong("d")) news += "Date changed: ${n.getString("t")}"
        }
        p.edit().putString("items", now.toString()).putBoolean("synced2", true)
            .putLong("last", System.currentTimeMillis()).putString("status", "")
            .putString("diag", "${courses.size} current courses, ${now.length()} items").apply()

        // Calendar link: created once, kept for when the login fails
        if (p.getString("ics", null) == null) runCatching {
            val html = http("$BASE/calendar/export.php", "sesskey=$key&_qf__core_calendar_export_form=1" +
                "&events%5Bexportevents%5D=all&period%5Btimeperiod%5D=recentupcoming&generateurl=Get+calendar+URL").first
            find("($BASE/calendar/export_execute\\.php\\?[^\"'\\s<]+)", html)
                ?.let { p.edit().putString("ics", it.replace("&amp;", "&")).apply() }
        }
        return news
    }

    /** No-login fallback: calendar entries whose title we have not seen. */
    fun fromCalendar(ctx: Context): List<String> {
        val p = store(ctx)
        val ics = http(p.getString("ics", null) ?: return emptyList()).first
        val known = p.getString("items", "{}")!!
        val seen = p.getStringSet("seen", emptySet())!!
        val fresh = Regex("SUMMARY:(.*)").findAll(ics).map { it.groupValues[1].trim() }
            .filter { it !in seen && it.removeSuffix(" is due") !in known }.toList()
        p.edit().putStringSet("seen", seen + fresh).apply()
        return fresh.map { "Calendar: $it" }
    }
}
