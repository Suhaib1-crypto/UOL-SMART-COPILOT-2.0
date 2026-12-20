package pk.uolcopilot

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*

class SignInActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val th = Themes.current(this)
        val fg = Color.parseColor(th.text); val dim = Color.parseColor(th.muted); val hl = Color.parseColor(th.a1)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }
        fun label(s: String, size: Float, color: Int) = TextView(this).apply { this.text = s; textSize = size; setTextColor(color); setPadding(0, 10, 0, 6); box.addView(this) }
        fun field(h: String, autofill: String, pw: Boolean) = EditText(this).apply {
            this.hint = h; setTextColor(fg); setHintTextColor(dim); setAutofillHints(autofill)
            inputType = InputType.TYPE_CLASS_TEXT or (if (pw) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0)
            box.addView(this)
        }
        label("UOL Copilot", 30f, fg)
        label("Sign in once. Your deadlines, quizzes, marks and attendance stay up to date automatically.", 15f, dim)
        label("SLATE", 14f, hl)
        val su = field("SLATE ID", View.AUTOFILL_HINT_USERNAME, false)
        val sp = field("SLATE password", View.AUTOFILL_HINT_PASSWORD, true)
        val same = CheckBox(this).apply { this.text = "Use the same ID and password for SAP"; setTextColor(fg); isChecked = true; box.addView(this) }
        val sapBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; box.addView(this) }
        TextView(this).apply { this.text = "SAP"; textSize = 14f; setTextColor(hl); sapBox.addView(this) }
        val pu = EditText(this).apply { hint = "SAP ID"; setTextColor(fg); setHintTextColor(dim); sapBox.addView(this) }
        val pp = EditText(this).apply { hint = "SAP password"; setTextColor(fg); setHintTextColor(dim)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; sapBox.addView(this) }
        same.setOnCheckedChangeListener { _, on -> sapBox.visibility = if (on) View.GONE else View.VISIBLE }
        label("Why we save your password", 15f, fg)
        box.addView(ScrollView(this).apply {
            addView(TextView(this@SignInActivity).apply {
                this.text = "UOL Copilot signs in to SLATE and SAP for you, so your information stays current without you opening those sites.\n\n" +
                    "• Your ID and password are saved only on this phone, in Android's encrypted storage.\n" +
                    "• They are sent only to SLATE and SAP. This app has no server and nobody else receives your data.\n" +
                    "• Saving them is required: without it, the app cannot sync in the background.\n" +
                    "• Signing out deletes everything saved."
                setTextColor(dim); textSize = 13f })
        }, LinearLayout.LayoutParams(-1, (150 * resources.displayMetrics.density).toInt()))
        val agree = CheckBox(this).apply { this.text = "I agree and allow the app to save my password"; setTextColor(fg); box.addView(this) }
        box.addView(Button(this).apply {
            this.text = "Sign in"
            setOnClickListener {
                if (su.text.isBlank() || sp.text.isEmpty()) { Toast.makeText(context, "Enter your SLATE ID and password", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                if (!agree.isChecked) { Toast.makeText(context, "Please agree to continue", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                store(this@SignInActivity).edit()
                    .putString("s_user", su.text.toString().trim()).putString("s_pass", sp.text.toString())
                    .putString("p_user", if (same.isChecked) su.text.toString().trim() else pu.text.toString().trim())
                    .putString("p_pass", if (same.isChecked) sp.text.toString() else pp.text.toString())
                    .putBoolean("terms", true).putBoolean("badLogin", false).apply()
                startActivity(Intent(this@SignInActivity, MainActivity::class.java)); finish()
            }
        })
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor(th.bg)); addView(box) })
    }
}
