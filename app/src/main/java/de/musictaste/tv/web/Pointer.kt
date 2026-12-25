package de.musictaste.tv.web

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.WebView

/**
 * Mauszeiger für die Fernbedienung, für Apples Anmeldung. Kurz drücken = ein Stück, halten = gleiten und schneller
 * werden, gegen den Rand = scrollen, OK = klicken.
 *
 * Übertragen nach Kotlin aus AMTV, Cursor.java, © 2026 megarohas, MIT-Lizenz (licenses/AMTV-MIT.txt).
 */
class Pointer(context: Context, private val target: () -> WebView?) : View(context), Choreographer.FrameCallback {
    private val dp = resources.displayMetrics.density
    private val wheelPx = ViewConfiguration.get(context).scaledVerticalScrollFactor
    private val arrow = Path().apply {
        val s = 1.7f * dp
        moveTo(0f, 0f); lineTo(0f, 17 * s); lineTo(4.5f * s, 13 * s); lineTo(7.5f * s, 20 * s)
        lineTo(10.5f * s, 18.8f * s); lineTo(7.6f * s, 12 * s); lineTo(13 * s, 12 * s); close()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 1.5f * dp; strokeJoin = Paint.Join.ROUND }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 46, 147); style = Paint.Style.STROKE; strokeWidth = 3 * dp }

    private var px = -1f
    private var py = -1f
    private var holdX = 0
    private var holdY = 0
    private var heldSince = 0L
    private var lastFrame = 0L
    private var tappedAt = 0L
    private var hoveredAt = 0L
    private var framing = false
    private var okDown = false

    init { isFocusable = false }

    /** @return true, wenn die Taste zum Zeiger gehört */
    fun onKey(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        var dx = 0; var dy = 0
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> dx = -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> dx = 1
            KeyEvent.KEYCODE_DPAD_UP -> dy = -1
            KeyEvent.KEYCODE_DPAD_DOWN -> dy = 1
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                // Erst beim Loslassen klicken, und nur, wenn der Druck auch hier begann.
                if (down) okDown = true else if (okDown) { okDown = false; tap() }
                return true
            }
            else -> return false
        }
        if (down) {
            if (e.repeatCount == 0) {
                holdX = dx; holdY = dy
                heldSince = SystemClock.uptimeMillis()
                move(dx * 16 * dp, dy * 16 * dp, 6f)
                if (!framing) { framing = true; lastFrame = 0; Choreographer.getInstance().postFrameCallback(this) }
            }
        } else if (dx == holdX && dy == holdY) { holdX = 0; holdY = 0 }
        return true
    }

    override fun doFrame(frameNanos: Long) {
        if ((holdX == 0 && holdY == 0) || !isAttachedToWindow || visibility != VISIBLE) { framing = false; holdX = 0; holdY = 0; return }
        val now = frameNanos / 1_000_000
        val dt = if (lastFrame == 0L) 0f else minOf(50, now - lastFrame) / 1000f
        lastFrame = now
        val held = now - heldSince
        if (held > 180) {
            val speed = minOf(1300f, 250 + 1500 * (held - 180) / 1000f) * dp
            move(holdX * speed * dt, holdY * speed * dt, 1.5f)
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun move(dx: Float, dy: Float, wheelBoost: Float) {
        if (width == 0) return
        val nx = px + dx; val ny = py + dy
        px = nx.coerceIn(0f, width - 1f)
        py = ny.coerceIn(0f, height - 1f)
        val overX = nx - px; val overY = ny - py
        target()?.let { v ->
            // Über den Rand hinaus: scrollen. Ziel ist die Mitte, denn am Rand sitzen oft feste Leisten.
            if (overY != 0f) mouse(v, MotionEvent.ACTION_SCROLL, px, height / 2f, 0f, -overY * wheelBoost / wheelPx)
            if (overX != 0f) mouse(v, MotionEvent.ACTION_SCROLL, width / 2f, py, overX * wheelBoost / wheelPx, 0f)
            // Jede Bewegung lässt die Seite neu rechnen, deshalb höchstens zehnmal je Sekunde melden.
            val now = SystemClock.uptimeMillis()
            if (now - hoveredAt > 100) { hoveredAt = now; mouse(v, MotionEvent.ACTION_HOVER_MOVE, px, py, 0f, 0f) }
        }
        invalidate()
    }

    private fun tap() {
        val v = target() ?: return
        val t = SystemClock.uptimeMillis(); val x = px; val y = py
        mouse(v, MotionEvent.ACTION_HOVER_MOVE, x, y, 0f, 0f)
        v.requestFocus()
        // Als Fingertipp, weil Android nur dann die Bildschirmtastatur für Textfelder öffnet.
        finger(v, t, t, MotionEvent.ACTION_DOWN, x, y)
        postDelayed({ if (v.isAttachedToWindow) finger(v, t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y) }, 40)
        tappedAt = t
        invalidate()
    }

    private fun mouse(v: WebView, action: Int, x: Float, y: Float, hScroll: Float, vScroll: Float) {
        val t = SystemClock.uptimeMillis()
        val coords = MotionEvent.PointerCoords().apply {
            this.x = x; this.y = y
            setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll)
            setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
        }
        val e = event(t, t, action, MotionEvent.TOOL_TYPE_MOUSE, coords, InputDevice.SOURCE_MOUSE)
        v.dispatchGenericMotionEvent(e)
        e.recycle()
    }

    private fun finger(v: WebView, downTime: Long, time: Long, action: Int, x: Float, y: Float) {
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f }
        val e = event(downTime, time, action, MotionEvent.TOOL_TYPE_FINGER, coords, InputDevice.SOURCE_TOUCHSCREEN)
        v.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun event(downTime: Long, time: Long, action: Int, tool: Int, coords: MotionEvent.PointerCoords, source: Int): MotionEvent {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = tool }
        return MotionEvent.obtain(downTime, time, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, source, 0)
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        if (px < 0 && w > 0) { px = w / 2f; py = h / 2f }
        px = minOf(px, w - 1f); py = minOf(py, h - 1f)
    }

    override fun onDraw(canvas: Canvas) {
        val since = SystemClock.uptimeMillis() - tappedAt
        if (since < 250) {
            val f = since / 250f
            ring.alpha = (255 * (1 - f)).toInt()
            canvas.drawCircle(px, py, (8 + 22 * f) * dp, ring)
            postInvalidateOnAnimation()
        }
        canvas.save()
        canvas.translate(px, py)
        canvas.drawPath(arrow, fill)
        canvas.drawPath(arrow, edge)
        canvas.restore()
    }
}
