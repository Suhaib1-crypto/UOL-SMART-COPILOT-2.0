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

        fun notify(c: Context, text: String) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("new", "SLATE updates", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            nm.notify(text.hashCode(), Notification.Builder(c, "new").setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("UOL Copilot").setContentText(text).setContentIntent(open).setAutoCancel(true).build())
        }
    }
}
