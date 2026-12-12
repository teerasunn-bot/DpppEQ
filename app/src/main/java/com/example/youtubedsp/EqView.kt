package com.example.youtubedsp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * กราฟิก EQ 31 แบนด์: แตะหรือลากนิ้วตามแนวนอนเพื่อ "วาด" เส้นโค้ง EQ
 * ช่วง ±12 dB ขั้น 0.5 dB และคอลัมน์ตรงกับ RtaView ด้านบนพอดี
 */
class EqView(context: Context) : View(context) {

    var onBandChanged: ((Int) -> Unit)? = null

    private val n = Presets.centers.size
    private val d = resources.displayMetrics.density
    private var touched = -1
    private var lastIdx = -1
    private var lastGain = 0f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8A949E.toInt(); textSize = 9f * d; textAlign = Paint.Align.RIGHT
    }
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB0BAC4.toInt(); textAlign = Paint.Align.LEFT
    }
    private val info = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textSize = 13f * d; textAlign = Paint.Align.LEFT
    }

    private fun geometry(): FloatArray {
        val left = 30f * d
        val right = width - 6f * d
        val top = 22f * d
        val bottom = height - 30f * d
        return floatArrayOf(left, right, top, bottom)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastIdx = -1
                handle(e)
            }
            MotionEvent.ACTION_MOVE -> handle(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lastIdx = -1
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    private fun handle(e: MotionEvent) {
        val g = geometry()
        val colW = (g[1] - g[0]) / n
        val idx = ((e.x - g[0]) / colW).toInt().coerceIn(0, n - 1)
        val frac = ((e.y - g[2]) / (g[3] - g[2])).coerceIn(0f, 1f)
        val gain = MAX_DB - frac * 2f * MAX_DB

        if (lastIdx >= 0 && lastIdx != idx) {
            // เติมแบนด์ที่ถูกข้ามเมื่อลากนิ้วเร็ว
            val step = if (idx > lastIdx) 1 else -1
            var k = lastIdx + step
            while (true) {
                val t = (k - lastIdx).toFloat() / (idx - lastIdx)
                setBand(k, lastGain + (gain - lastGain) * t)
                if (k == idx) break
                k += step
            }
        } else {
            setBand(idx, gain)
        }
        lastIdx = idx
        lastGain = gain
        touched = idx
        invalidate()
    }

    private fun setBand(i: Int, g: Float) {
        DspEngine.bands[i] = ((g * 2f).roundToInt() / 2f).coerceIn(-MAX_DB, MAX_DB)
        onBandChanged?.invoke(i)
    }

    private fun vtext(c: Canvas, s: String, cx: Float, yBottom: Float, paint: Paint) {
        c.save()
        c.translate(cx + paint.textSize * 0.35f, yBottom)
        c.rotate(-90f)
        c.drawText(s, 0f, 0f, paint)
        c.restore()
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF10161C.toInt())
        val g = geometry()
        val left = g[0]
        val right = g[1]
        val top = g[2]
        val bottom = g[3]
        val ph = bottom - top
        val colW = (right - left) / n
        val ts = min(8f * d, colW * 0.85f)
        lab.textSize = ts

        fun yOf(db: Float) = top + ph * (MAX_DB - db) / (2f * MAX_DB)

        p.style = Paint.Style.FILL
        p.strokeWidth = 1f
        for (db in intArrayOf(12, 6, 0, -6, -12)) {
            val y = yOf(db.toFloat())
            p.color = if (db == 0) 0xFF4A5864.toInt() else 0xFF263038.toInt()
            c.drawLine(left, y, right, y, p)
            c.drawText(if (db > 0) "+$db" else "$db", left - 4f * d, y + 3f * d, axis)
        }

        val y0 = yOf(0f)
        for (i in 0 until n) {
            val x0 = left + i * colW
            val cx = x0 + colW / 2f
            val gain = DspEngine.bands[i]
            val y = yOf(gain)
            p.color = if (gain >= 0f) 0xFF2E9C7A.toInt() else 0xFFD28A2E.toInt()
            if (i == touched) p.alpha = 255 else p.alpha = 190
            c.drawRect(x0 + 1f, min(y, y0), x0 + colW - 1f, maxOf(y, y0) + 1f, p)
            p.alpha = 255
            p.color = Color.WHITE
            c.drawCircle(cx, y, colW * 0.42f, p)

            val fl = Presets.labels[i]
            vtext(c, fl, cx, bottom + 4f * d + lab.measureText(fl), lab)
        }

        val txt = if (touched >= 0) {
            String.format(Locale.US, "%s Hz  %+.1f dB", Presets.labels[touched], DspEngine.bands[touched])
        } else {
            "แตะหรือลากนิ้วบนกราฟเพื่อปรับ EQ"
        }
        c.drawText(txt, left, 16f * d, info)
    }

    companion object {
        const val MAX_DB = 12f
    }
}
