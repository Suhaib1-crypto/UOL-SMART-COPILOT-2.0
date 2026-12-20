package pk.uolcopilot

import java.text.SimpleDateFormat
import java.util.Locale

object Util {
    fun kind(url: String): String = when {
        "/mod/assign/" in url -> "Assignment"
        "/mod/quiz/" in url -> "Quiz"
        "forum/discuss" in url -> "Discussion"
        "/mod/forum/" in url -> "Forum"
        "/mod/resource/" in url -> "File"
        "/mod/folder/" in url -> "Folder"
        "/mod/url/" in url -> "Link"
        "/mod/page/" in url -> "Page"
        url.startsWith("grade:") -> "Marks"
        else -> "Event"
    }

    fun estimate(url: String): String = when {
        "/mod/assign/" in url -> "about 2-3 hours"
        "/mod/quiz/" in url -> "about 45 minutes"
        else -> ""
    }

    private fun span(m: Long): String = when {
        m < 60 -> "${m}m"
        m < 1440 -> "${m / 60}h ${m % 60}m"
        else -> "${m / 1440}d ${(m % 1440) / 60}h"
    }

    fun remain(d: Long): String {
        val m = (d - System.currentTimeMillis()) / 60000
        return if (m < 0) "overdue by ${span(-m)}" else "in ${span(m)}"
    }

    fun dateFmt() = SimpleDateFormat("EEE d MMM, h:mm a", Locale.ENGLISH)
    fun timeFmt() = SimpleDateFormat("h:mm a", Locale.ENGLISH)
}
