package pk.uolcopilot

import android.app.*
import android.content.*
import androidx.work.*
import java.util.concurrent.TimeUnit

class SyncWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val ctx = applicationContext
        try {
            Slate.sync(ctx).forEach { notify(ctx, it) }
            if (store(ctx).getBoolean("badLogin", false)) Slate.fromCalendar(ctx).forEach { notify(ctx, it) }
            remind(ctx)
        } catch (e: Slate.BadLogin) { notify(ctx, e.message!!) }
        catch (e: Exception) { return Result.retry() }
        return Result.success()
    }

    companion object {
        fun schedule(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork(
            "sync", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        )

        /** 24h deadline reminders, plus alarms 1 hour and 15 minutes before every quiz. */
        fun remind(c: Context) {
            val p = store(c)
            val items = org.json.JSONObject(p.getString("items", "{}")!!)
            val done = p.getStringSet("reminded", emptySet())!!.toMutableSet()
            val am = c.getSystemService(AlarmManager::class.java)
            val now = System.currentTimeMillis()
            for (url in items.keys()) {
                val o = items.getJSONObject(url)
                val d = o.getLong("d")
                val t = o.getString("t")
                if (o.optBoolean("s")) continue
                if (d > now && d < now + 86400000L && ("/mod/assign/" in url || "/mod/quiz/" in url) && done.add("$url $d"))
                    notify(c, "Due within 24 hours: $t", url)
                if ("/mod/quiz/" in url) for (lead in listOf(900000L, 3600000L)) if (d - lead > now) {
                    val i = Intent(c, AlarmReceiver::class.java)
                        .putExtra("text", "Quiz alert: $t is due in ${if (lead == 900000L) "15 minutes" else "1 hour"}").putExtra("url", url)
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, d - lead,
                        PendingIntent.getBroadcast(c, url.hashCode() + lead.toInt(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                }
            }
            p.edit().putStringSet("reminded", done).apply()
        }

        fun notify(c: Context, text: String, url: String? = null) {
            val items = org.json.JSONObject(store(c).getString("items", "{}")!!)
            val link = url ?: items.keys().asSequence().filter { text.contains(items.getJSONObject(it).getString("t")) }
                .maxByOrNull { items.getJSONObject(it).getString("t").length }
            val kind = when {
                text.startsWith("Attendance") -> "attendance"
                link != null && "/mod/quiz/" in link -> "quiz"
                text.startsWith("Marks") -> "marks"
                text.startsWith("Due") || text.startsWith("Date") -> "deadline"
                else -> "news"
            }
            val names = mapOf("quiz" to "Quizzes", "deadline" to "Deadlines", "marks" to "Marks", "attendance" to "Attendance", "news" to "Announcements and new items")
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(kind, names.getValue(kind),
                if (kind == "quiz" || kind == "deadline" || kind == "attendance") NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT))
            val i = if (link?.startsWith("https") == true) Intent(c, LoginActivity::class.java).putExtra("url", link)
                else Intent(c, MainActivity::class.java)
            val open = PendingIntent.getActivity(c, text.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(text.hashCode(), Notification.Builder(c, kind).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(names.getValue(kind)).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build())
        }
    }
}
