package pk.uolcopilot

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar

/** Attendance and timetable data read from SAP, and the alerts built from them. */
object Alerts {
    class Att(val name: String, val pct: Double?, val cells: List<String>)
    class Cls(val start: Long, val end: Long, val title: String, val text: String)

    fun attendance(p: SharedPreferences): List<Att> {
        val raw = p.getString("sap_attendance_data", "") ?: ""
        val pctRe = Regex("(\\d{1,3}(?:\\.\\d+)?)\\s*%")
        val out = mutableListOf<Att>()
        for (line in raw.lines()) {
            val cells = line.split("|")
            if (cells.size < 3 || cells.any { it.equals("Course Code", true) || it.equals("Course Name", true) }) continue
            val name = cells.filter { c -> c.any { it.isLetter() } && c.length > 3 }.maxByOrNull { it.length } ?: continue
            val pct = cells.reversed().firstOrNull { it.contains("%") }?.let { pctRe.find(it)?.groupValues?.get(1)?.toDoubleOrNull() }
            out.add(Att(name, pct, cells))
        }
        return out
    }

    fun classes(p: SharedPreferences): List<Cls> {
        val raw = p.getString("sap_timetable_data", "") ?: ""
        val out = mutableListOf<Cls>()
        for (line in raw.lines()) {
            val a = line.split("|", limit = 4)
            if (a.size < 4) continue
            val s = a[0].toLongOrNull() ?: continue
            val e = a[1].toLongOrNull() ?: continue
            out.add(Cls(s, e, a[2], a[3]))
        }
        return out.sortedBy { it.start }
    }

    private val stop = setOf("and", "the", "for", "section", "lab", "semester", "bs", "rai", "th")
    private fun tok(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 2 && it !in stop }.toSet()

    fun match(c: Cls, atts: List<Att>): Att? {
        val ct = tok(c.title + " " + c.text)
        return atts.filter { it.pct != null }.maxByOrNull { tok(it.name).intersect(ct).size }
            ?.takeIf { tok(it.name).intersect(ct).isNotEmpty() }
    }

    /** After a SAP update: warn about tomorrow's classes where attendance is already low. */
    fun afterSap(ctx: Context) {
        val p = store(ctx)
        val atts = attendance(p)
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
        val from = cal.timeInMillis
        for (c in classes(p).filter { it.start >= from && it.start < from + 86400000L }) {
            val pc = match(c, atts)?.pct ?: continue
            if (pc < 80) SyncWorker.notify(ctx, "Attendance alert: tomorrow's ${c.title} matters. Your attendance is ${pc.toInt()}%, and missing it can drop you below 75%.")
        }
    }
}
