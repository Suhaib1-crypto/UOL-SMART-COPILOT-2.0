package pk.uolcopilot

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import org.json.JSONObject
import java.util.Calendar

/** Hidden SAP refresh: opens each SAP app in an invisible browser and saves its text. Call on the main thread. */
object SapSync {
    private const val HOME = "https://hub.uol.edu.pk"
    private val h = Handler(Looper.getMainLooper())

    private const val TEXT = "(function(){var t=document.body.innerText;document.querySelectorAll('iframe').forEach(function(f){try{t+=' '+f.contentDocument.body.innerText}catch(e){}});return t})()"
    private const val CLICK = "(function(t){if(document.querySelector('input[type=password]'))return 'login';var els=document.querySelectorAll('.sapMGT,.sapUshellTile,[class*=GenericTile],li');for(var i=0;i<els.length;i++){var s=(els[i].innerText||'').trim();if(s===t||s.indexOf(t)===0){els[i].click();return 'ok'}}return 'none'})(TITLE)"
    private const val PICK = "function pick(id,t){var c=sap.ui.getCore().byId(id);if(!c||!c.getItems)return id+':noctl';var it=c.getItems().filter(function(i){return i.getText().indexOf(t)>=0})[0];if(!it)return id+':noitem['+c.getItems().map(function(i){return i.getText()}).join('|')+']';c.setSelectedItem(it);c.fireSelectionChange({selectedItem:it});return id+':ok'}"
    private const val LOAD = "var b=[].filter.call(document.querySelectorAll('button'),function(x){return x.innerText.trim()==='Load'})[0];if(b){b.click();r+=' load'}"

    class Step(val key: String, val titles: List<String>, val actions: List<String>, val dataAt: Int = -1)

    private fun steps(): List<Step> {
        val c = Calendar.getInstance(); val m = c.get(Calendar.MONTH); val y = c.get(Calendar.YEAR)
        val session = if (m >= 7 || m == 0) "Fall" else "Spring"
        val year = if (m == 0) y - 1 else y
        return listOf(
            Step("courses", listOf("Registered Courses"), emptyList()),
            Step("timetable", listOf("My Timetable"), listOf("(function(){try{var all=(sap.ui.core.Element&&sap.ui.core.Element.registry)?sap.ui.core.Element.registry.all():sap.ui.getCore().mElements;var out=[];Object.keys(all).forEach(function(k){var c=all[k];if(c&&c.isA&&c.isA('sap.m.PlanningCalendar')){c.getRows().forEach(function(r){r.getAppointments().forEach(function(a){out.push([a.getStartDate().getTime(),a.getEndDate().getTime(),a.getTitle(),a.getText()].join('|'))})})}});return out.join('\\n')}catch(e){return 'err '+e}})()"), 0),
            Step("results", listOf("My Results"), listOf("(function(){$PICK var r=pick('course--year','$year')+' '+pick('course--perid','$session');$LOAD;return r})()")),
            Step("transcript", listOf("Interim Transcript", "Transcript"), listOf("(function(){var c=sap.ui.getCore().byId('idApp1--degree');var r='deg';if(c&&c.getItems().length){c.setSelectedItem(c.getItems()[0]);c.fireSelectionChange({selectedItem:c.getItems()[0]})}var b=document.getElementById('idApp1--btnshow');if(b){b.click();r+=' load'}return r})()")),
            Step("fee", listOf("Student Voucher", "Fee"), emptyList()),
            Step("attendance", listOf("Attendance Report"), listOf(
                "(function(y,s){var f=document.querySelector('iframe');if(!f)return 'noframe';var d;try{d=f.contentDocument}catch(e){return 'blocked'}if(!d)return 'nodoc';var ins=[].slice.call(d.querySelectorAll('input.lsField__input'));var info=ins.map(function(e){return e.id+'='+e.value});" +
                    "function setv(e,v){e.focus();Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(e,v);['input','change'].forEach(function(n){e.dispatchEvent(new Event(n,{bubbles:true}))});['keydown','keyup'].forEach(function(n){e.dispatchEvent(new KeyboardEvent(n,{key:'Enter',keyCode:13,which:13,bubbles:true}))});e.blur()}" +
                    "ins.forEach(function(e){if(/semester/i.test(e.value))setv(e,s+' Semester');else if(/^20\\d\\d$/.test(e.value))setv(e,y)});return info.join(',')})('$year','$session')",
                "(function(){var f=document.querySelector('iframe');if(!f)return 'noframe';var d=f.contentDocument;var a=d.getElementById('WD6E');if(!a)return 'noapply';['mousedown','mouseup','click'].forEach(function(n){a.dispatchEvent(new MouseEvent(n,{bubbles:true,view:d.defaultView}))});return 'applied'})()",
                "(function(){var f=document.querySelector('iframe');if(!f)return '';var d=f.contentDocument;var out=[];d.querySelectorAll('tr').forEach(function(tr){var c=[].map.call(tr.querySelectorAll('td,th'),function(x){return x.innerText.replace(/\\s+/g,' ').trim()}).filter(function(z){return z.length});if(c.length>=3)out.push(c.join('|'))});return out.join('\\n')})()"), 2)
        )
    }

    /** progress(message, finished) */
    fun run(ctx: Context, progress: (String, Boolean) -> Unit) = Runner(ctx, progress).start()

    private class Runner(val ctx: Context, val progress: (String, Boolean) -> Unit) {
        val p = store(ctx)
        val w = WebView(ctx.applicationContext)
        val list = steps()
        var i = 0
        var tries = 0
        val log = StringBuilder()

        fun start() {
            w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true
            p.getString("sap_cookie", "")!!.split(";").filter { it.contains("=") }.forEach { CookieManager.getInstance().setCookie(HOME, it.trim()) }
            next()
        }

        fun done(msg: String) {
            w.destroy()
            p.edit().putString("sap_log", log.toString()).putLong("sap_last", System.currentTimeMillis()).apply()
            if (msg.startsWith("SAP updated")) runCatching { Alerts.afterSap(ctx) }
            progress(msg, true)
        }

        fun next() {
            if (i >= list.size) { done("SAP updated"); return }
            progress("Updating SAP… ${i + 1}/${list.size}", false)
            tries = 0
            w.loadUrl(HOME)
            h.postDelayed({ click(0) }, 10000)
        }

        fun click(t: Int) {
            val s = list[i]
            val title = s.titles.getOrNull(t)
            if (title == null) {
                if (tries++ < 1) { h.postDelayed({ click(0) }, 6000); return }
                log.append("${s.key}: tile not found\n"); i++; next(); return
            }
            w.evaluateJavascript(CLICK.replace("TITLE", JSONObject.quote(title))) { r ->
                when {
                    r.contains("login") -> done("SAP session expired. Open SAP and sign in again.")
                    r.contains("ok") -> h.postDelayed({ act(0) }, 8000)
                    else -> click(t + 1)
                }
            }
        }

        fun act(a: Int) {
            val s = list[i]
            if (a >= s.actions.size) { save(); return }
            w.evaluateJavascript(s.actions[a]) { r -> log.append("${s.key}#$a ${r.take(200)}\n")
                if (a == s.dataAt) {
                    val t = org.json.JSONTokener(r).nextValue() as? String ?: ""
                    if (t.isNotBlank() && !t.startsWith("err")) p.edit().putString("sap_${s.key}_data", t.take(20000)).apply()
                }
                h.postDelayed({ act(a + 1) }, 5000) }
        }

        fun save() {
            val s = list[i]
            w.evaluateJavascript(TEXT) { r ->
                val t = org.json.JSONTokener(r).nextValue() as? String ?: ""
                val empty = s.key == "attendance" && t.contains("does not contain any data")
                if (t.length > 40 && !empty) p.edit().putString("sap_${s.key}", t.take(4000)).apply()
                log.append("${s.key}: ${t.length} chars${if (empty) " (no attendance rows yet)" else ""}\n")
                i++; next()
            }
        }
    }
}
