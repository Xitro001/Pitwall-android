package cz.marek.pitwall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.min

/** Records the screen, reads its text every 1.5 s and shows advice in the floating window. */
class CaptureService : Service() {
    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "cz.marek.pitwall.STOP"
        private const val CHANNEL = "pitwall"
        private const val INTERVAL = 1500L
        var running = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var overlay: Overlay? = null
    private var recognizer: TextRecognizer? = null
    private var engine: Engine? = null
    private var busy = false
    private var sw = 0; private var sh = 0; private var cw = 0; private var ch = 0
    private var lastShown = 0L
    private var cropL = 0; private var cropR = 0

    private var dpi = 0
    private var endReason = "služba ukončena systémem"
    private var ticks = 0

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Inventory.note(this, "trim", "úroveň $level")
    }

    /** When the game turns the tablet to portrait (or back), resize the capture so it keeps working. */
    private fun checkRotation() {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(dm)
        if (dm.widthPixels == sw && dm.heightPixels == sh) return
        sw = dm.widthPixels; sh = dm.heightPixels
        cw = min(sw, 900); ch = (sh.toLong() * cw / sw).toInt()
        dpi = dm.densityDpi * cw / sw
        val old = reader
        val r = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
        reader = r
        display?.setSurface(r.surface)
        display?.resize(cw, ch, dpi)
        old?.close()
        cropL = 0; cropR = cw
        overlay?.keepOnScreen()
    }

    /** Finds the columns where the game is drawn (not the black side bars). */
    private fun findGameArea(b: Bitmap) {
        val w = b.width; val h = b.height
        if (cropR == 0 || cropR > w) { cropL = 0; cropR = w }
        val row = IntArray(w)
        var l = w; var r = -1
        for (fy in floatArrayOf(0.3f, 0.5f, 0.7f)) {
            b.getPixels(row, 0, w, 0, (h * fy).toInt(), w, 1)
            for (x in 0 until w) { val c = row[x]; if (((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255) > 45) { if (x < l) l = x; break } }
            for (x in w - 1 downTo 0) { val c = row[x]; if (((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255) > 45) { if (x > r) r = x; break } }
        }
        val gw = r - l + 1
        if (r > l && gw > w * 0.3f) { cropL = l; cropR = r + 1 }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { endReason = "zastaveno ručně"; stopSelf(); return START_NOT_STICKY }
        if (running) return START_NOT_STICKY
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> Inventory.saveError(this, e); prev?.uncaughtException(t, e) }
        goForeground()
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val mp = mpm.getMediaProjection(code, data) ?: run { stopSelf(); return START_NOT_STICKY }
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { endReason = "systém ukončil nahrávání obrazovky"; Inventory.saveError(this@CaptureService, null, "Systém ukončil nahrávání obrazovky."); stopSelf() }
        }, handler)

        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(dm)
        sw = dm.widthPixels; sh = dm.heightPixels
        cw = min(sw, 900); ch = (sh.toLong() * cw / sw).toInt()
        val r = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
        reader = r
        display = mp.createVirtualDisplay("pitwall", cw, ch, dm.densityDpi * cw / sw,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler)

        engine = Engine(Inventory.load(this)).also { Strategy.pitLoss = Inventory.pitLoss(this) }
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        overlay = Overlay(this).also { it.show() }
        running = true
        handler.postDelayed(tick, INTERVAL)
        return START_NOT_STICKY
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            try {
                if (ticks++ % 2 == 0) Inventory.note(this@CaptureService, "alive", "běžel")
                checkRotation()
                if (!busy) capture()
            } catch (e: Throwable) {
                busy = false
                Inventory.saveError(this@CaptureService, e)
            }
            handler.postDelayed(this, INTERVAL)
        }
    }

    private fun capture() {
        val img = try { reader?.acquireLatestImage() } catch (e: Exception) { null } ?: return
        val bmp: Bitmap
        try {
            val plane = img.planes[0]
            val iw = img.width; val ih = img.height
            val rowPx = plane.rowStride / plane.pixelStride
            val full = Bitmap.createBitmap(rowPx, ih, Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(plane.buffer)
            bmp = if (rowPx == iw) full else Bitmap.createBitmap(full, 0, 0, iw, ih).also { full.recycle() }
        } catch (e: Exception) { img.close(); return }
        img.close()
        // Tablets show the portrait game between black bars: read only the game area.
        findGameArea(bmp)
        val bw = bmp.width; val bh = bmp.height
        val gx = cropL.coerceIn(0, bw - 1); val gw = (cropR - cropL).coerceIn(1, bw - gx)
        val game = if (gx == 0 && gw == bw) bmp else Bitmap.createBitmap(bmp, gx, 0, gw, bh)
        if (game !== bmp) bmp.recycle()
        busy = true
        val ov = overlay
        val box = ov?.rectNorm(sw, sh)?.let { r ->
            val sx = bw.toFloat() / sw
            android.graphics.RectF((r.left * sw * sx - gx) / gw, r.top, (r.right * sw * sx - gx) / gw, r.bottom)
        }
        recognizer?.process(InputImage.fromBitmap(game, 0))
            ?.addOnSuccessListener { text ->
                val els = ArrayList<El>()
                for (b in text.textBlocks) for (l in b.lines) {
                    val r = l.boundingBox ?: continue
                    val cx = r.exactCenterX() / gw; val cy = r.exactCenterY() / bh
                    if (box != null && box.contains(cx, cy)) continue
                    els += El(l.text, cx, cy)
                }
                val res = try { engine?.analyze(els) } catch (e: Exception) { listOf("Chyba: ${e.message}") }
                val now = System.currentTimeMillis()
                if (res != null) { ov?.setLines(res); lastShown = now }
                else if (now - lastShown > 20000) ov?.setLines(listOf("Pit wall: čekám na start, závod nebo garáž"))
            }
            ?.addOnCompleteListener { busy = false; game.recycle() }
            ?: run { busy = false; game.recycle() }
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Pit wall", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Pit wall sleduje obrazovku")
            .setContentText("Klepni na Zastavit, až dohraješ.")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .addAction(Notification.Action.Builder(null, "Zastavit", stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)
    }

    override fun onDestroy() {
        Inventory.note(this, "end", endReason)
        running = false
        handler.removeCallbacksAndMessages(null)
        try { overlay?.hide() } catch (_: Exception) {}
        display?.release(); reader?.close(); projection?.stop(); recognizer?.close()
        super.onDestroy()
    }
}

/** Boost counts and pit-stop loss, kept on the phone. */
object Inventory {
    private fun p(c: Context) = c.getSharedPreferences("pitwall", Context.MODE_PRIVATE)

    fun load(c: Context): Map<String, Int> {
        val m = Data.ALL_BOOSTS.associate { it.name to it.defaultCount }.toMutableMap()
        p(c).getString("inv", null)?.let { parse(it, m) }
        return m
    }

    fun text(c: Context): String {
        val m = load(c)
        return Data.ALL_BOOSTS.filter { (m[it.name] ?: 0) > 0 || !it.gp }.joinToString("\n") { "${it.name}=${m[it.name]}" }
    }

    fun save(c: Context, s: String) { p(c).edit().putString("inv", s).apply() }

    fun parse(s: String, into: MutableMap<String, Int>) {
        for (line in s.split("\n", ";")) {
            val kv = line.split("=")
            if (kv.size != 2) continue
            val name = Data.ALL_BOOSTS.firstOrNull { it.name.equals(kv[0].trim(), true) }?.name ?: continue
            kv[1].trim().toIntOrNull()?.let { into[name] = it }
        }
    }

    fun saveError(c: Context, e: Throwable?, msg: String? = null) {
        val text = msg ?: (e?.let { it.javaClass.simpleName + ": " + it.message + "\n" + it.stackTrace.take(4).joinToString("\n") } ?: "")
        p(c).edit().putString("err", java.text.SimpleDateFormat("d.M. HH:mm:ss").format(java.util.Date()) + " " + text).commit()
    }
    fun note(c: Context, key: String, text: String) {
        p(c).edit().putString(key, java.text.SimpleDateFormat("d.M. HH:mm:ss").format(java.util.Date()) + " " + text).apply()
    }
    fun noteText(c: Context, key: String) = p(c).getString(key, null)
    fun lastError(c: Context) = p(c).getString("err", null)
    fun clearError(c: Context) { p(c).edit().remove("err").apply() }

    fun pitLoss(c: Context) = p(c).getFloat("pit", 18f).toDouble()
    fun savePitLoss(c: Context, v: Float) { p(c).edit().putFloat("pit", v).apply() }
}
