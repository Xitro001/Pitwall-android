package cz.marek.pitwall

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val reqCapture = 7
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        fun text(s: String, size: Float = 15f, bold: Boolean = false) = TextView(this).apply {
            text = s; textSize = size; setTextColor(Color.WHITE); if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, pad / 2, 0, pad / 2)
        }
        fun button(s: String, onClick: () -> Unit) = Button(this).apply { text = s; setOnClickListener { onClick() } }

        col.addView(text("Pit wall", 28f, true))
        status = text("")
        col.addView(status)
        col.addView(text("1. Povol okno nad ostatními aplikacemi (jen poprvé)."))
        col.addView(button("Povolit okno nad hrou") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        col.addView(text("2. Spusť sledování a potvrď nahrávání obrazovky. Pak otevři F1 Clash."))
        col.addView(button("Spustit Pit wall") { start() })
        col.addView(button("Smazat záznam chyby") { Inventory.clearError(this); onResume() })
        col.addView(button("Zastavit") { startService(Intent(this, CaptureService::class.java).setAction(CaptureService.ACTION_STOP)) })
        col.addView(text("Okénko přetáhneš prstem. Klepnutím ho zmenšíš na jeden řádek a zase zvětšíš.", 13f))

        col.addView(text("Moje boosty (název=kusy)", 18f, true))
        val inv = EditText(this).apply {
            setText(Inventory.text(this@MainActivity)); setTextColor(Color.WHITE); textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 6
        }
        col.addView(inv)
        col.addView(text("Eventový boost přidáš novým řádkem, třeba Tsar=5.", 13f))
        col.addView(text("Ztráta času za zastávku (s)", 15f, true))
        val pit = EditText(this).apply {
            setText(Inventory.pitLoss(this@MainActivity).toInt().toString()); setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        col.addView(pit)
        col.addView(button("Uložit") {
            Inventory.save(this, inv.text.toString())
            pit.text.toString().toFloatOrNull()?.let { Inventory.savePitLoss(this, it) }
            Toast.makeText(this, "Uloženo. Projeví se po dalším spuštění.", Toast.LENGTH_SHORT).show()
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF15151E.toInt())
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 3)
    }

    override fun onResume() {
        super.onResume()
        status.text = diagnostics() + when {
            !Settings.canDrawOverlays(this) -> "Okno nad hrou zatím není povolené."
            CaptureService.running -> "Běží. Otevři F1 Clash."
            else -> "Připraveno ke spuštění."
        }
    }

    /** What happened last time: version, errors and why Android ended the app. */
    private fun diagnostics(): String {
        val sb = StringBuilder()
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" }
        sb.append("Verze $ver\n")
        Inventory.lastError(this)?.let { sb.append("Poslední chyba: $it\n") }
        Inventory.noteText(this, "end")?.let { sb.append("Konec služby: $it\n") }
        Inventory.noteText(this, "alive")?.let { sb.append("Naposledy běžel: $it\n") }
        Inventory.noteText(this, "trim")?.let { sb.append("Systém hlásil málo paměti: $it\n") }
        if (Build.VERSION.SDK_INT >= 30) try {
            val am = getSystemService(android.app.ActivityManager::class.java)
            val ex = am.getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull()
            if (ex != null) {
                val why = when (ex.reason) {
                    android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "málo paměti"
                    android.app.ApplicationExitInfo.REASON_CRASH -> "pád aplikace"
                    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "pád v nativním kódu"
                    android.app.ApplicationExitInfo.REASON_ANR -> "aplikace neodpovídala"
                    android.app.ApplicationExitInfo.REASON_SIGNALED -> "systém proces zabil"
                    android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "moc velká spotřeba"
                    android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "ukončeno uživatelem"
                    android.app.ApplicationExitInfo.REASON_USER_STOPPED -> "vynuceně zastaveno"
                    android.app.ApplicationExitInfo.REASON_EXIT_SELF -> "aplikace skončila sama"
                    else -> "jiný důvod"
                }
                val t = java.text.SimpleDateFormat("d.M. HH:mm:ss").format(java.util.Date(ex.timestamp))
                sb.append("Android: $t $why (kód ${ex.reason}) ${ex.description ?: ""}\n")
            }
        } catch (_: Exception) {}
        return sb.append("\n").toString()
    }

    private fun start() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Nejdřív povol okno nad hrou (krok 1).", Toast.LENGTH_LONG).show(); return
        }
        if (CaptureService.running) { Toast.makeText(this, "Už běží.", Toast.LENGTH_SHORT).show(); return }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), reqCapture)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != reqCapture) return
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, "Bez povolení nahrávání obrazovky to nepůjde.", Toast.LENGTH_LONG).show(); return
        }
        val i = Intent(this, CaptureService::class.java)
            .putExtra(CaptureService.EXTRA_CODE, resultCode)
            .putExtra(CaptureService.EXTRA_DATA, data)
        startForegroundService(i)
        status.text = "Běží. Otevři F1 Clash."
        moveTaskToBack(true)
    }
}
