package pk.uolcopilot

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.work.*
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Refreshes SAP once a day, around 6 PM. */
class SapWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val ctx = applicationContext
        if (store(ctx).getString("sap_cookie", null) == null) return Result.success()
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { SapSync.run(ctx) { m, fin -> if (fin) { if (!m.startsWith("SAP updated")) store(ctx).edit().putString("status", m).apply(); latch.countDown() } } }
        latch.await(8, TimeUnit.MINUTES)
        return Result.success()
    }

    companion object {
        fun schedule(c: Context) {
            val t = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 18); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
            if (t.timeInMillis < System.currentTimeMillis()) t.add(Calendar.DAY_OF_YEAR, 1)
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("sap6", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SapWorker>(24, TimeUnit.HOURS).setInitialDelay(t.timeInMillis - System.currentTimeMillis(), TimeUnit.MILLISECONDS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        }
    }
}
