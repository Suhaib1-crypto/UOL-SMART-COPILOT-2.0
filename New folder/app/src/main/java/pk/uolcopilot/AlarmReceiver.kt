package pk.uolcopilot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        SyncWorker.notify(c, i.getStringExtra("text") ?: return, i.getStringExtra("url"))
    }
}
