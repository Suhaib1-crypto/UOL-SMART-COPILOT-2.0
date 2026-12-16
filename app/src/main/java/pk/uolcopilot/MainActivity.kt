package pk.uolcopilot

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.*
import android.text.InputType
import android.widget.*
import androidx.work.WorkManager
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var box: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        show(); refresh()
    }

    private fun text(s: String, size: Float = 16f) = TextView(this).apply { text = s; textSize = size; setPadding(0, 16, 0, 16); box.addView(this) }
    private fun button(s: String, f: () -> Unit) = Button(this).apply { text = s; setOnClickListener { f() }; box.addView(this) }
    private fun open(site: String) = startActivityForResult(Intent(this, LoginActivity::class.java).putExtra("site", site), 1)

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (res == RESULT_OK) { show("Sync ho rahi hai…"); refresh() }
    }

    private fun refresh() = thread {
        try {
            Slate.sync(this).forEach { SyncWorker.notify(this, it) }
            SyncWorker.schedule(this)
            runOnUiThread { show() }
        } catch (e: Slate.BadLogin) { runOnUiThread { show(e.message!!) } }
        catch (e: Exception) { runOnUiThread { show("Sync nahi ho saki: ${e.javaClass.simpleName} ${e.message}") } }
    }

    private fun show(error: String = "") {
        box.removeAllViews()
        val p = store(this)
        text("Assignments aur quizzes", 24f)
        if (error.isNotEmpty()) text(error)
        val last = p.getLong("last", 0)
        if (last > 0) text("Aakhri sync: " + DateFormat.getDateTimeInstance().format(Date(last)), 13f)
        button("SLATE login") { open("slate") }
        button("SAP login") { open("sap") }
        if (p.getBoolean("slate", false)) button("Abhi sync karein") { refresh() }
        p.getString("sap", null)?.let { text("SAP (saved page)", 20f); text(it.take(3000), 13f) }
        val items = JSONObject(p.getString("items", "{}")!!)
        for ((url, o) in items.keys().asSequence().map { it to items.getJSONObject(it) }.sortedByDescending { it.second.getLong("d") }) {
            val due = o.getLong("d").let { if (it == 0L) "" else "\nDue: " + DateFormat.getDateTimeInstance().format(Date(it)) }
            text(o.getString("t") + "\n" + o.getString("c") + due).setOnClickListener {
                if (url.startsWith("http")) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
        button("Logout") {
            WorkManager.getInstance(this).cancelUniqueWork("sync")
            p.edit().clear().apply(); android.webkit.CookieManager.getInstance().removeAllCookies(null); show()
        }
    }
}
