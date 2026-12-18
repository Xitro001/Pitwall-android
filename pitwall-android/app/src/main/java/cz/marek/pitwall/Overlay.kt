package cz.marek.pitwall

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

/** Small draggable window that floats over the game. */
class Overlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val prefs = ctx.getSharedPreferences("pitwall", Context.MODE_PRIVATE)
    val view = TextView(ctx)
    val lp: WindowManager.LayoutParams
    private var shown = false
    private var big = true

    init {
        val dm = ctx.resources.displayMetrics
        view.setTextColor(Color.WHITE)
        view.textSize = if (dm.widthPixels > dm.heightPixels) 15f else 12f
        view.setPadding(dp(10), dp(6), dp(10), dp(6))
        view.background = GradientDrawable().apply {
            setColor(0xE6151520.toInt())
            cornerRadius = dp(10).toFloat()
            setStroke(dp(2), 0xFFE10600.toInt())
        }
        view.text = "Pit wall: čekám na hru…"
        lp = WindowManager.LayoutParams(
            (dm.widthPixels * (if (dm.widthPixels > dm.heightPixels) 0.30f else 0.62f)).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("ox", dp(8))
            y = prefs.getInt("oy", dp(30))
        }
        attachDrag()
    }

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag() {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx; val dy = e.rawY - sy
                    if (abs(dx) + abs(dy) > dp(6)) moved = true
                    lp.x = ox + dx.toInt(); lp.y = oy + dy.toInt()
                    if (shown) wm.updateViewLayout(view, lp); true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleSize()
                    prefs.edit().putInt("ox", lp.x).putInt("oy", lp.y).apply(); true
                }
                else -> false
            }
        }
    }

    /** Tap switches between full advice and one line. */
    private fun toggleSize() { big = !big; view.maxLines = if (big) 6 else 1 }

    /** After the screen turns, move the window back inside it. */
    fun keepOnScreen() {
        val dm = ctx.resources.displayMetrics
        lp.width = (dm.widthPixels * (if (dm.widthPixels > dm.heightPixels) 0.30f else 0.62f)).toInt()
        lp.x = lp.x.coerceIn(0, maxOf(0, dm.widthPixels - lp.width))
        lp.y = lp.y.coerceIn(0, maxOf(0, dm.heightPixels - dp(120)))
        if (shown) wm.updateViewLayout(view, lp)
    }

    fun show() { if (!shown) { wm.addView(view, lp); shown = true } }
    fun hide() { if (shown) { wm.removeView(view); shown = false } }

    fun setLines(lines: List<String>) { view.text = lines.joinToString("\n") }

    /** Where the window is, as fractions of the screen, so its own text is not read back. */
    fun rectNorm(sw: Int, sh: Int): RectF {
        val w = view.width.takeIf { it > 0 } ?: lp.width
        val h = view.height.takeIf { it > 0 } ?: dp(80)
        return RectF(lp.x.toFloat() / sw, lp.y.toFloat() / sh, (lp.x + w).toFloat() / sw, (lp.y + h + dp(30)).toFloat() / sh)
    }
}
