package pk.uolcopilot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.*

object Slate {
    const val BASE = "https://slate.uol.edu.pk"

    class BadLogin : Exception("SLATE sign-in failed. Please check your password.")

    private var cookie = ""
    private var agent = ""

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

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun find(re: String, s: String) = Regex(re).find(s)?.groupValues?.get(1)

    private fun dashboard(): String? {
        val (html, url) = http("$BASE/my/")
        return if ("/login/" in url) null else find("\"sesskey\":\"([^\"]+)\"", html)
    }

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

        val old = JSONObject(p.getString("items", "{}")!!)
        val now = JSONObject(old.toString())

        // Activities on each course page (includes ones without a due date)
        val req = JSONArray()
            .put(JSONObject().put("index", 0).put("methodname", "core_course_get_enrolled_courses_by_timeline_classification")
                .put("args", JSONObject().put("classification", "inprogress").put("limit", 15)))
            .put(JSONObject().put("index", 1).put("methodname", "core_calendar_get_action_events_by_timesort")
                .put("args", JSONObject().put("limitnum", 50).put("timesortfrom", System.currentTimeMillis() / 1000 - 86400)))
        val res = JSONArray(http("$BASE/lib/ajax/service.php?sesskey=$key", req.toString(), "application/json").first)
        val courses = res.getJSONObject(0).getJSONObject("data").getJSONArray("courses")
        fun clean(x: String) = x.replace(Regex("<span class=\"accesshide[\\s\\S]*?</span>|<[^>]+>"), " ")
            .replace("&amp;", "&").replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()
        fun links(html: String, path: String) =
            Regex("<a[^>]+href=\"($BASE/mod/$path\\d+)\"[^>]*>([\\s\\S]*?)</a>").findAll(html)
                .map { it.groupValues[1] to clean(it.groupValues[2]) }.filter { it.second.isNotEmpty() }
        fun put(key: String, t: String, c: String) = now.put(key, JSONObject().put("t", t).put("c", c).put("d", now.optJSONObject(key)?.optLong("d") ?: 0L))

        for (i in 0 until courses.length()) runCatching {
            val c = courses.getJSONObject(i)
            val id = c.getInt("id")
            val name = c.getString("fullname")
            val page = http("$BASE/course/view.php?id=$id").first
            for ((url, t) in links(page, "(?:assign|quiz|resource|folder|url|page|forum)/view\\.php\\?id=")) {
                put(url, t, name)
                if ("/mod/assign/" in url) runCatching { now.getJSONObject(url).put("s", "submissionstatussubmitted" in http(url).first) }
                if ("/mod/forum/" in url) runCatching {
                    for ((u, title) in links(http(url).first, "forum/discuss\\.php\\?d=")) if (!now.has(u)) put(u, title, name)
                }
            }
            runCatching {
                val grades = http("$BASE/grade/report/user/index.php?id=$id").first
                for (row in Regex("<tr[\\s\\S]*?</tr>").findAll(grades)) {
                    fun cell(col: String) = Regex("<t[hd][^>]*column-$col\\b[^>]*>([\\s\\S]*?)</t[hd]>")
                        .find(row.value)?.let { clean(it.groupValues[1]) } ?: ""
                    val item = cell("itemname")
                    val grade = cell("grade")
                    if (item.isNotEmpty() && grade.any { it.isDigit() }) put("grade:$id:$item", "$item: $grade", name)
                }
            }
        }
        // Due dates
        val events = res.getJSONObject(1).getJSONObject("data").getJSONArray("events")
        for (i in 0 until events.length()) {
            val e = events.getJSONObject(i)
            val url = e.optString("url").substringBefore("&action").ifEmpty { "event:${e.getInt("id")}" }
            now.put(url, JSONObject().put("t", e.getString("name")).put("c", e.optJSONObject("course")?.optString("fullname") ?: "")
                .put("d", e.getLong("timesort") * 1000))
        }

        val news = mutableListOf<String>()
        if (p.getBoolean("synced2", false)) for (k in now.keys()) {
            val n = now.getJSONObject(k)
            val o = old.optJSONObject(k)
            if (o == null) news += "New: ${n.getString("t")}"
            else if (k.startsWith("grade:") && o.getString("t") != n.getString("t")) news += "Marks: ${n.getString("t")}"
            else if (o.getLong("d") != 0L && o.getLong("d") != n.getLong("d")) news += "Date changed: ${n.getString("t")}"
        }
        p.edit().putString("items", now.toString()).putBoolean("synced2", true)
            .putLong("last", System.currentTimeMillis()).apply()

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
