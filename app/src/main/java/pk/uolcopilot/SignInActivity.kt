package pk.uolcopilot

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*

class SignInActivity : Activity() {
    private lateinit var slateNote: TextView
    private lateinit var sapNote: TextView
    private lateinit var cont: Button

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val th = Themes.current(this)
        val fg = Color.parseColor(th.text); val dim = Color.parseColor(th.muted); val hl = Color.parseColor(th.a1)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val p = store(this)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }
        fun tv(parent: LinearLayout, s: String, size: Float, color: Int) = TextView(this).apply {
            this.text = s; textSize = size; setTextColor(color); setPadding(0, 10, 0, 6); parent.addView(this) }
        fun edit(parent: LinearLayout, h: String, autofill: String, pw: Boolean, digits: Boolean = false) = EditText(this).apply {
            this.hint = h; setTextColor(fg); setHintTextColor(dim); setAutofillHints(autofill)
            inputType = if (pw) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                else if (digits) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
            parent.addView(this) }

        // Step 1: ID, password and why we save it
        val s1 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val s2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        box.addView(s1); box.addView(s2)
        tv(s1, "UOL Copilot", 30f, fg)
        tv(s1, "Enter your student ID. Your university email is completed for you.", 15f, dim)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; s1.addView(this) }
        val id = EditText(this).apply { hint = "Student ID, e.g. 70177890"; setTextColor(fg); setHintTextColor(dim); setAutofillHints(View.AUTOFILL_HINT_USERNAME)
            inputType = InputType.TYPE_CLASS_NUMBER; row.addView(this, LinearLayout.LayoutParams(0, -2, 1f)) }
        TextView(this).apply { text = "@student.uol.edu.pk"; setTextColor(hl); textSize = 13f; row.addView(this) }
        val pass = edit(s1, "Password", View.AUTOFILL_HINT_PASSWORD, true)
        val same = CheckBox(this).apply { text = "SAP uses the same ID and password"; setTextColor(fg); isChecked = true; s1.addView(this) }
        val sapBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; s1.addView(this) }
        val pu = edit(sapBox, "SAP ID", View.AUTOFILL_HINT_USERNAME, false)
        val pp = edit(sapBox, "SAP password", View.AUTOFILL_HINT_PASSWORD, true)
        same.setOnCheckedChangeListener { _, on -> sapBox.visibility = if (on) View.GONE else View.VISIBLE }
        tv(s1, "Why we save your password", 15f, fg)
        s1.addView(ScrollView(this).apply {
            addView(TextView(this@SignInActivity).apply {
                text = "UOL Copilot signs in to SLATE and SAP for you, so your deadlines, quizzes, marks and attendance stay current without you opening those sites.\n\n" +
                    "• Your ID and password are saved only on this phone, in Android's encrypted storage.\n" +
                    "• They are sent only to SLATE and SAP. This app has no server and nobody else receives your data.\n" +
                    "• Saving them is required: without it, the app cannot sync in the background.\n" +
                    "• Signing out deletes everything saved."
                setTextColor(dim); textSize = 13f })
        }, LinearLayout.LayoutParams(-1, (150 * resources.displayMetrics.density).toInt()))
        val agree = CheckBox(this).apply { text = "I agree and allow the app to save my password"; setTextColor(fg); s1.addView(this) }
        val go = Button(this).apply { text = "Allow and continue"; isEnabled = false; s1.addView(this) }
        agree.setOnCheckedChangeListener { _, on -> go.isEnabled = on }

        // Step 2: sign in once
        tv(s2, "Sign in just once", 28f, fg)
        tv(s2, "Tap each button. Your saved password is filled in for you, and the app reads your data when you are signed in.", 14f, dim)
        val bSlate = Button(this).apply { text = "SLATE"; s2.addView(this) }
        slateNote = tv(s2, "", 13f, hl)
        val bSap = Button(this).apply { text = "SAP"; s2.addView(this) }
        sapNote = tv(s2, "", 13f, hl)
        cont = Button(this).apply { text = "Continue"; s2.addView(this) }

        go.setOnClickListener {
            if (id.text.isBlank() || pass.text.isEmpty()) { Toast.makeText(this, "Enter your ID and password", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            val i = id.text.toString().trim()
            p.edit().putString("s_user", i).putString("s_pass", pass.text.toString())
                .putString("p_user", if (same.isChecked) i else pu.text.toString().trim())
                .putString("p_pass", if (same.isChecked) pass.text.toString() else pp.text.toString())
                .putBoolean("terms", true).putBoolean("badLogin", false).apply()
            s1.visibility = View.GONE; s2.visibility = View.VISIBLE; refreshNotes()
        }
        bSlate.setOnClickListener { startActivityForResult(Intent(this, LoginActivity::class.java).putExtra("site", "slate"), 11) }
        bSap.setOnClickListener { startActivityForResult(Intent(this, LoginActivity::class.java).putExtra("site", "sap").putExtra("first", true), 12) }
        cont.setOnClickListener { startActivity(Intent(this, MainActivity::class.java)); finish() }
        if (p.getBoolean("terms", false)) { s1.visibility = View.GONE; s2.visibility = View.VISIBLE; refreshNotes() }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor(th.bg)); addView(box) })
    }

    private fun refreshNotes() {
        val p = store(this)
        slateNote.text = if (p.getBoolean("slate_done", false)) "✓ SLATE signed in" else "Not signed in yet"
        sapNote.text = if (p.getBoolean("sap_done", false)) "✓ SAP signed in" else "Optional now, you can do it later"
        cont.isEnabled = p.getBoolean("slate_done", false)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) { refreshNotes() }
}
