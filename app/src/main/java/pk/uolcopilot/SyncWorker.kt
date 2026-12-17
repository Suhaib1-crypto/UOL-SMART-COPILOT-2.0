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

        fun remind(c: Context) {
            val p = store(c)
            val items = org.json.JSONObject(p.getString("items", "{}")!!)
            val done = p.getStringSet("reminded", emptySet())!!.toMutableSet()
            val now = System.currentTimeMillis()
            for (url in items.keys()) {
                val o = items.getJSONObject(url)
                val d = o.getLong("d")
                if (d > now && d < now + 86400000L && !o.optBoolean("s") && done.add("$url $d"))
                    notify(c, "24 ghante se kam: ${o.getString("t")}", url)
            }
            p.edit().putStringSet("reminded", done).apply()
        }

        fun notify(c: Context, text: String, url: String? = null) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("new", "UOL updates", NotificationManager.IMPORTANCE_HIGH))
            val items = org.json.JSONObject(store(c).getString("items", "{}")!!)
            val link = url ?: items.keys().asSequence().firstOrNull { text.endsWith(items.getJSONObject(it).getString("t")) }
            val i = if (link?.startsWith("https") == true) Intent(c, LoginActivity::class.java).putExtra("url", link)
                else Intent(c, MainActivity::class.java)
            val open = PendingIntent.getActivity(c, text.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(text.hashCode(), Notification.Builder(c, "new").setSmallIcon(R.drawable.icon)
                .setContentTitle("UOL Copilot").setContentText(text).setContentIntent(open).setAutoCancel(true).build())
        }
    }
}
