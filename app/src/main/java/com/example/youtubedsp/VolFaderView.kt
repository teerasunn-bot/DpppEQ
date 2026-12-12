package com.example.youtubedsp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** เฟเดอร์ระดับเสียงแนวตั้งของช่องซ้าย/ขวา พร้อมมิเตอร์ระดับ (VU) */
class VolFaderView(context: Context, private val ch: Int) : View(context) {

    var onChanged: ((Int) -> Unit)? = null
    @Volatile private var vu = -60f
    private var vuShown = -60f

    private val d = resources.displayMetrics.density
    private val accent = if (ch == 0) 0xFF2EC4B6.toInt() else 0xFFF59E0B.toInt()
    private val bg = GradientDrawable().apply {
        setColor(0xFF0D1318.toInt())
        cornerRadius = 8f * d
        setStroke((1f * d).roundToInt().coerceAtLeast(1), accent)
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
    }

    /** ระดับรวมจาก RTA (dB, -60..0) เรียกจากเธรดอื่นได้ */
    fun setLevel(db: Float) {
        vu = db
        postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        bg.setBounds(0, 0, width, height)
        bg.draw(c)

        txt.color = accent
        txt.isFakeBoldText = true
        txt.textSize = 12f * d
        c.drawText(if (ch == 0) "L VOL" else "R VOL", w / 2f, 18f * d, txt)
        txt.isFakeBoldText = false
        txt.color = 0xFF8A949E.toInt()
        txt.textSize = 8f * d
        c.drawText(if (ch == 0) "LEFT" else "RIGHT", w / 2f, 30f * d, txt)

        val top = 42f * d
        val bottom = h - 30f * d
        val range = bottom - top

        // VU
        vuShown = max(vu, vuShown - 3f)
        val segs = 24
        val vx0 = w * 0.14f
        val vx1 = vx0 + 9f * d
        val segH = range / segs
        for (s in 0 until segs) {
            val db = -60f + 60f * (s + 1) / segs
            val lit = vuShown >= db - 2.5f
            val frac = s / (segs - 1f)
            p.color = if (lit) Color.HSVToColor(floatArrayOf(120f * (1f - frac), 0.85f, 0.95f)) else 0xFF161D23.toInt()
            val yb = bottom - s * segH
            c.drawRect(vx0, yb - segH + 1.5f, vx1, yb - 0.5f, p)
        }

        // ร่อง + ขีดสเกล
        val tx = w * 0.66f
        p.color = 0xFF04070A.toInt()
        c.drawRoundRect(tx - 2.5f * d, top, tx + 2.5f * d, bottom, 3f * d, 3f * d, p)
        p.color = 0xFF3A444D.toInt()
        p.strokeWidth = 1f
        for (db in intArrayOf(6, 0, -6, -12, -18, -24)) {
            val y = yOf(db.toFloat(), top, bottom)
            val half = if (db == 0) 11f * d else 6f * d
            c.drawLine(tx - half, y, tx + half, y, p)
        }
        txt.color = 0xFF6B7782.toInt()
        txt.textSize = 7f * d
        c.drawText("0", tx + 17f * d, yOf(0f, top, bottom) + 3f * d, txt)

        // ลูกเฟเดอร์
        val y = yOf(DspEngine.vol[ch], top, bottom)
        val kw = 30f * d
        val kh = 16f * d
        p.color = 0xFFC3CBD3.toInt()
        c.drawRoundRect(tx - kw / 2f, y - kh / 2f, tx + kw / 2f, y + kh / 2f, 3f * d, 3f * d, p)
        p.color = accent
        c.drawRect(tx - kw / 2f + 2f, y - 1.2f, tx + kw / 2f - 2f, y + 1.2f, p)

        txt.color = 0xFFFFFFFF.toInt()
        txt.textSize = 12f * d
        c.drawText(String.format(Locale.US, "%+.1f dB", DspEngine.vol[ch]), w / 2f, h - 9f * d, txt)
    }

    private fun yOf(db: Float, top: Float, bottom: Float) =
        top + (MAX_DB - db) / (MAX_DB - MIN_DB) * (bottom - top)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                setFromY(e.y)
            }
            MotionEvent.ACTION_MOVE -> setFromY(e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }

    private fun setFromY(y: Float) {
        val top = 42f * d
        val bottom = height - 30f * d
        val frac = ((y - top) / (bottom - top)).coerceIn(0f, 1f)
        val db = MAX_DB - frac * (MAX_DB - MIN_DB)
        DspEngine.vol[ch] = ((db * 2f).roundToInt() / 2f).coerceIn(MIN_DB, MAX_DB)
        onChanged?.invoke(ch)
        invalidate()
    }

    companion object {
        const val MAX_DB = 6f
        const val MIN_DB = -24f
    }
}
