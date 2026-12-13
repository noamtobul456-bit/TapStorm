package com.tapstorm.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.random.Random

class ClickerService : AccessibilityService() {

    companion object {
        @Volatile var instance: ClickerService? = null
        val connected = MutableStateFlow(false)
        val showing = MutableStateFlow(false)
        val running = MutableStateFlow(false)
        val count = MutableStateFlow(0L)
        private const val ACCENT = 0xFFFF5A36.toInt()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var wm: WindowManager? = null
    private var bar: LinearLayout? = null
    private var barLp: WindowManager.LayoutParams? = null
    private var target: TargetView? = null
    private var targetLp: WindowManager.LayoutParams? = null
    private var playBtn: TextView? = null
    private var counter: TextView? = null
    private var lastUi = 0L

    override fun onServiceConnected() {
        instance = this
        connected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { stopClicking() }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        hideOverlay()
        instance = null
        connected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun lp(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun drag(p: WindowManager.LayoutParams, moving: View): View.OnTouchListener {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        return View.OnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = p.x; oy = p.y }
                MotionEvent.ACTION_MOVE -> {
                    p.x = ox + (e.rawX - sx).toInt()
                    p.y = oy + (e.rawY - sy).toInt()
                    wm?.updateViewLayout(moving, p)
                }
            }
            true
        }
    }

    fun showOverlay() {
        if (bar != null) return
        val w = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = w
        val dm = resources.displayMetrics

        // Target crosshair
        val size = dp(64)
        val tLp = lp(size, size).apply { x = (dm.widthPixels - size) / 2; y = (dm.heightPixels - size) / 2 }
        val t = TargetView(this)
        t.setOnTouchListener(drag(tLp, t))
        w.addView(t, tLp)
        target = t; targetLp = tLp

        // Control bar
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(32).toFloat()
                setColor(0xEE16161D.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
        }
        val bLp = lp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
            .apply { x = dm.widthPixels / 2 - dp(100); y = dp(56) }

        fun label(txt: String, sp: Float, col: Int) = TextView(this).apply {
            text = txt; textSize = sp; setTextColor(col); gravity = Gravity.CENTER
        }
        val handle = label("⠿", 22f, 0x88FFFFFF.toInt()).apply { setPadding(dp(8), dp(6), dp(8), dp(6)) }
        handle.setOnTouchListener(drag(bLp, b))

        val play = label("▶\uFE0E", 18f, Color.WHITE).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ACCENT) }
            setOnClickListener { toggle() }
        }
        val cnt = label("0", 15f, Color.WHITE).apply {
            typeface = Typeface.MONOSPACE
            minWidth = dp(56)
            setPadding(dp(8), 0, dp(8), 0)
        }
        val close = label("✕", 16f, 0xAAFFFFFF.toInt()).apply {
            setPadding(dp(8), dp(6), dp(4), dp(6))
            setOnClickListener { hideOverlay() }
        }
        b.addView(handle)
        b.addView(play, LinearLayout.LayoutParams(dp(44), dp(44)))
        b.addView(cnt)
        b.addView(close)
        w.addView(b, bLp)
        bar = b; barLp = bLp; playBtn = play; counter = cnt
        count.value = 0
        showing.value = true
    }

    fun hideOverlay() {
        stopClicking()
        try { bar?.let { wm?.removeView(it) } } catch (_: Exception) {}
        try { target?.let { wm?.removeView(it) } } catch (_: Exception) {}
        bar = null; target = null
        showing.value = false
    }

    private fun setTouchable(touchable: Boolean) {
        val lp = targetLp ?: return
        val t = target ?: return
        lp.flags = if (touchable) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        t.alpha = if (touchable) 1f else 0.35f
        try { wm?.updateViewLayout(t, lp) } catch (_: Exception) {}
    }

    fun toggle() { if (running.value) stopClicking() else startClicking() }

    private fun startClicking() {
        if (running.value || target == null) return
        val prefs = Prefs(this)
        running.value = true
        count.value = 0
        counter?.text = "0"
        playBtn?.text = "❚❚"
        setTouchable(false)
        job = scope.launch {
            if (prefs.startDelay > 0) delay((prefs.startDelay * 1000).toLong())
            var next = System.nanoTime()
            while (isActive) {
                val max = prefs.maxClicks
                if (max > 0 && count.value >= max) break
                val loc = IntArray(2)
                val t = target ?: break
                t.getLocationOnScreen(loc)
                tap(loc[0] + t.width / 2f, loc[1] + t.height / 2f)
                count.value += 1
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastUi > 80) { counter?.text = count.value.toString(); lastUi = nowMs }

                val j = prefs.jitter / 100.0
                val iv = (prefs.interval * (1 + (Random.nextDouble() * 2 - 1) * j)).coerceAtLeast(0.01)
                next += (iv * 1e9).toLong()
                val now = System.nanoTime()
                if (next < now) next = now      // never burst to "catch up"
                val waitMs = (next - now) / 1_000_000
                if (waitMs > 0) delay(waitMs)
            }
            stopClicking()
        }
    }

    private fun stopClicking() {
        job?.cancel(); job = null
        if (running.value) {
            running.value = false
            counter?.text = count.value.toString()
            playBtn?.text = "▶\uFE0E"
            setTouchable(true)
        }
    }

    private suspend fun tap(x: Float, y: Float): Boolean = suspendCancellableCoroutine { c ->
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 1))
            .build()
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { if (c.isActive) c.resume(true) }
            override fun onCancelled(d: GestureDescription?) { if (c.isActive) c.resume(false) }
        }, null)
        if (!ok && c.isActive) c.resume(false)
    }

    private class TargetView(c: Context) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = ACCENT }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FF5A36 }
        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val cx = width / 2f; val cy = height / 2f; val r = width / 2f - 4 * d
            p.strokeWidth = 2.5f * d
            canvas.drawCircle(cx, cy, r, glow)
            canvas.drawCircle(cx, cy, r, p)
            canvas.drawCircle(cx, cy, 3 * d, fill)
            canvas.drawLine(cx, cy - r - 2 * d, cx, cy - r * 0.45f, p)
            canvas.drawLine(cx, cy + r * 0.45f, cx, cy + r + 2 * d, p)
            canvas.drawLine(cx - r - 2 * d, cy, cx - r * 0.45f, cy, p)
            canvas.drawLine(cx + r * 0.45f, cy, cx + r + 2 * d, cy, p)
        }
    }
}
