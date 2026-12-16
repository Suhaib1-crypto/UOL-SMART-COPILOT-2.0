package pk.uolcopilot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.*

object Slate {
    private const val BASE = "https://slate.uol.edu.pk"
    private val jar = java.net.CookieManager(null, CookiePolicy.ACCEPT_ALL)

    class BadLogin : Exception("SLATE login nahi hua. ID password check karein.")

    private fun http(url: String, body: String? = null, type: String = "application/x-www-form-urlencoded"): Pair<String, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000; c.readTimeout = 30000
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

    private fun session(user: String, pass: String): String {
        CookieHandler.setDefault(jar)
        dashboard()?.let { return it }
        jar.cookieStore.removeAll()
        val form = http("$BASE/login/index.php").first
        val token = find("name=\"logintoken\" value=\"([^\"]+)\"", form) ?: ""
        http("$BASE/login/index.php", "username=${enc(user)}&password=${enc(pass)}&logintoken=${enc(token)}")
        return dashboard() ?: throw BadLogin()
    }

    /** Syncs and returns messages for things that are new or changed. */
    @Synchronized
    fun sync(ctx: Context): List<String> {
        val p = store(ctx)
        val user = p.getString("user", null) ?: return emptyList()
        if (p.getBoolean("badLogin", false)) return emptyList()   // never retry a wrong password: account lock risk
        val key = try { session(user, p.getString("pass", "")!!) }
        catch (e: BadLogin) { p.edit().putBoolean("badLogin", true).apply(); throw e }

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
        val link = Regex("<a[^>]+href=\"($BASE/mod/(?:assign|quiz)/view\\.php\\?id=\\d+)\"[^>]*>([\\s\\S]*?)</a>")
        for (i in 0 until courses.length()) {
            val c = courses.getJSONObject(i)
            for (m in link.findAll(http("$BASE/course/view.php?id=${c.getInt("id")}").first)) {
                val url = m.groupValues[1]
                val title = m.groupValues[2].replace(Regex("<span class=\"accesshide[\\s\\S]*?</span>|<[^>]+>"), " ")
                    .replace("&amp;", "&").replace(Regex("\\s+"), " ").trim()
                if (title.isNotEmpty() && !now.has(url))
                    now.put(url, JSONObject().put("t", title).put("c", c.getString("fullname")).put("d", 0L))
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
        if (p.getBoolean("synced", false)) for (k in now.keys()) {
            val n = now.getJSONObject(k)
            val o = old.optJSONObject(k)
            if (o == null) news += "Naya: ${n.getString("t")}"
            else if (o.getLong("d") != 0L && o.getLong("d") != n.getLong("d")) news += "Date badli: ${n.getString("t")}"
        }
        p.edit().putString("items", now.toString()).putBoolean("synced", true)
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
