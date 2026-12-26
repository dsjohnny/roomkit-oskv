package io.github.dsjohnny.oskv

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Private editor. No contact database permission, saved form state or exported entry point. */
class ContactsActivity : Activity() {
    private val contacts by lazy { VoiceContacts(this) }
    private val worker = Executors.newSingleThreadExecutor()
    private val mint = Color.parseColor("#70E5D2")
    private val navy = Color.parseColor("#142434")
    private val white = Color.parseColor("#F6FBFF")
    private val muted = Color.parseColor("#BED1DF")
    private lateinit var scroll: ScrollView
    private lateinit var editor: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var title: TextView
    private lateinit var alias: EditText
    private lateinit var phone: EditText
    private lateinit var direct: CheckBox
    private lateinit var remove: Button
    private lateinit var cancel: Button
    private lateinit var status: TextView
    private var shown = emptyList<VoiceContact>()
    private var original: VoiceContact? = null
    private var pending: VoiceContact? = null
    private var busy = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        HandsFreeService.active?.stopListening()
        scroll = ScrollView(this).apply {
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= 30) {
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            }
            setOnApplyWindowInsetsListener { view, padding ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val safe = padding.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                    )
                    view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                }
                padding
            }
        }
        val center = LinearLayout(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
        scroll.addView(center, MATCH_PARENT, WRAP_CONTENT)
        val page = column().apply { setPadding(dp(18), dp(18), dp(18), dp(32)) }
        center.addView(page, if (resources.configuration.screenWidthDp >= 560) dp(540) else MATCH_PARENT, WRAP_CONTENT)
        page.add(label(R.string.contacts_title, 24f, white))
        page.add(label(R.string.contacts_intro), 8)
        page.add(button(R.string.contacts_back) { finish() }, 12)
        editor = column().apply {
            background = shape(navy)
            setPadding(dp(18), dp(16), dp(18), dp(18))
            visibility = View.GONE
        }
        title = label(R.string.contacts_add, 20f, white)
        editor.add(title)
        editor.add(label(R.string.contacts_name), 14)
        alias = field(R.string.contacts_name_hint, false)
        editor.add(alias)
        editor.add(label(R.string.contacts_number), 8)
        phone = field(R.string.contacts_number_hint, true)
        editor.add(phone)
        editor.add(button(R.string.contacts_picker, action = ::pick), 6)
        direct = CheckBox(this).apply {
            setText(R.string.contacts_direct)
            textSize = 16f
            setTextColor(white)
            isSaveEnabled = false
            filterTouchesWhenObscured = true
            minHeight = dp(48)
        }
        editor.add(direct, 12)
        editor.add(label(R.string.contacts_policy, 14f), 4)
        editor.add(button(R.string.contacts_save, true, ::save), 16)
        remove = button(R.string.contacts_delete, action = ::delete)
        cancel = button(android.R.string.cancel) { edit(null) }
        editor.add(remove, 8)
        editor.add(cancel, 8)
        page.add(editor, 18)
        status = label(R.string.contacts_loading, 18f, mint).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        page.add(status, 20)
        list = column()
        page.add(list)
        setContentView(scroll)
        reload()
    }

    override fun onDestroy() {
        pending = null
        worker.shutdown()
        super.onDestroy()
    }

    private fun reload() {
        busy = true
        worker.execute {
            val entries = contacts.all()
            runOnUiThread { if (!isDestroyed && !isFinishing) render(entries) }
        }
    }

    private fun render(entries: List<VoiceContact>?) {
        list.removeAllViews()
        busy = false
        shown = entries.orEmpty()
        if (entries == null) {
            editor.visibility = View.GONE
            status.setText(R.string.contacts_unavailable)
            return
        }
        editor.visibility = View.VISIBLE
        edit(null)
        status.setText(if (entries.isEmpty()) R.string.contacts_empty else R.string.contacts_saved_list)
        for (entry in entries.sortedBy { normalizeVoice(it.alias) }) {
            val row = column()
            val mode = if (entry.directCall && canCall()) R.string.contacts_enabled else R.string.contacts_dial
            row.add(label(mode, 14f))
            row.add(button(R.string.contacts_edit) { edit(entry) }.apply {
                text = getString(R.string.contacts_row, entry.alias, entry.number.takeLast(4))
            }, 4)
            list.add(row, 16)
        }
    }

    private fun edit(entry: VoiceContact?) {
        original = entry
        title.setText(if (entry == null) R.string.contacts_add else R.string.contacts_edit)
        alias.setText(entry?.alias.orEmpty())
        phone.setText(entry?.number.orEmpty())
        direct.isChecked = entry?.directCall == true && canCall()
        remove.visibility = if (entry == null) View.GONE else View.VISIBLE
        cancel.visibility = remove.visibility
        scroll.post { scroll.scrollTo(0, 0) }
    }

    private fun canCall() = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    private fun save() {
        val name = ContactBook.alias(alias.text.toString()) ?: return note(R.string.contacts_bad_name)
        val number = ContactBook.number(phone.text.toString()) ?: return note(R.string.contacts_bad_number)
        val entry = VoiceContact(name, number)
        // Keep the draft and avoid requesting call permission for a conflicting entry.
        if (ContactBook.replace(shown, original, entry) == null) return note(R.string.contacts_conflict)
        if (!direct.isChecked) return persist(entry)
        if (!PhoneActions.eligibleForDirect(number)) {
            direct.isChecked = false
            return note(R.string.contacts_dial_only)
        }
        confirm(R.string.contacts_direct_title, R.string.contacts_consent, R.string.contacts_accept, entry) {
            if (canCall()) persist(entry.copy(directCall = true))
            else {
                pending = entry
                requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 12)
            }
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code != 12) return
        val entry = pending ?: return
        pending = null
        if (isFinishing || isDestroyed) return
        val granted = permissions.singleOrNull() == Manifest.permission.CALL_PHONE &&
            results.singleOrNull() == PackageManager.PERMISSION_GRANTED && canCall()
        if (!granted) note(R.string.contacts_denied)
        persist(entry.copy(directCall = granted))
    }

    private fun delete() {
        val entry = original ?: return
        confirm(R.string.contacts_delete, R.string.contacts_delete_prompt, R.string.contacts_delete, entry) {
            persist(null)
        }
    }

    private fun confirm(heading: Int, body: Int, accept: Int, entry: VoiceContact, action: () -> Unit) {
        val dialog = AlertDialog.Builder(this)
            .setTitle(heading)
            .setMessage(getString(body, entry.alias, entry.number))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(accept) { _, _ -> if (!busy && !isFinishing && !isDestroyed) action() }
            .create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
    }

    private fun persist(entry: VoiceContact?) {
        busy = true
        val expected = original
        editor.visibility = View.GONE
        list.removeAllViews()
        status.setText(R.string.contacts_loading)
        worker.execute {
            val result = runCatching { contacts.replace(expected, entry) }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (result.isSuccess && result.getOrNull() == null) {
                    note(R.string.contacts_conflict)
                    reload()
                } else {
                    render(result.getOrNull())
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun pick() {
        try {
            startActivityForResult(Intent(Intent.ACTION_PICK).setType(Phone.CONTENT_TYPE), 11)
        } catch (_: RuntimeException) {
            note(R.string.contacts_pick_failed)
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (code != 11 || result != RESULT_OK || busy) return
        val uri = data?.data ?: return note(R.string.contacts_pick_failed)
        direct.isChecked = false
        phone.text.clear()
        busy = true
        worker.execute {
            val number = runCatching { selectedNumber(uri) }.getOrNull()
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                busy = false
                if (number == null) note(R.string.contacts_pick_failed) else phone.setText(number)
            }
        }
    }

    private fun selectedNumber(uri: Uri): String? {
        // Accept one exact data row. Never issue a collection query, even if a picker returns one.
        if (uri.scheme != "content" || uri.authority != ContactsContract.AUTHORITY ||
            uri.query != null || uri.fragment != null ||
            !Regex("""/data/(?:phones/)?[0-9]+""").matches(uri.encodedPath.orEmpty()) ||
            contentResolver.getType(uri) != Phone.CONTENT_ITEM_TYPE
        ) return null
        return contentResolver.query(uri, arrayOf(Phone.NUMBER), null, null, null)?.use { cursor ->
            if (cursor.count != 1 || !cursor.moveToFirst()) return@use null
            val raw = cursor.getString(cursor.getColumnIndexOrThrow(Phone.NUMBER)) ?: return@use null
            ContactBook.number(raw)
        }
    }

    private fun note(id: Int) = Toast.makeText(this, id, Toast.LENGTH_LONG).show()
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun shape(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(16).toFloat()
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun LinearLayout.add(child: View, top: Int = 0) {
        addView(child, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) })
    }

    private fun label(id: Int, size: Float = 16f, color: Int = muted) = TextView(this).apply {
        setText(id)
        textSize = size
        setTextColor(color)
        if (color == white) {
            typeface = Typeface.DEFAULT_BOLD
            isAccessibilityHeading = true
        }
    }

    private fun field(hint: Int, number: Boolean) = EditText(this).apply {
        setHint(hint)
        setTextColor(white)
        setHintTextColor(muted)
        setSingleLine()
        // Request a dial pad without a DialerKeyListener that could silently filter pasted data.
        setRawInputType(if (number) InputType.TYPE_CLASS_PHONE else
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_DONE
        filterTouchesWhenObscured = true
        isSaveEnabled = false
    }

    private fun button(id: Int, primary: Boolean = false, action: () -> Unit) = Button(this).apply {
        setText(id)
        isAllCaps = false
        textSize = 16f
        minHeight = dp(50)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setTextColor(if (primary) navy else white)
        background = shape(if (primary) mint else Color.parseColor("#273B4E"))
        filterTouchesWhenObscured = true
        setOnClickListener { if (!busy && pending == null && hasWindowFocus()) action() }
    }
}
