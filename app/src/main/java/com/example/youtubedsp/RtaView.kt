package com.example.youtubedsp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** RTA แบบ 1/3 อ็อกเทฟ 31 แถบ (20 Hz – 20 kHz) พร้อม peak hold */
class RtaView(context: Context) : View(context) {

    private val n = 31
    private val level = FloatArray(n) { FLOOR }
    private val peak = FloatArray(n) { FLOOR }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8A949E.toInt()
        textSize = 11f * density
        textAlign = Paint.Align.CENTER
    }

    /** เรียกจากเธรดของ Visualizer */
    fun update(mags: FloatArray, binHz: Float) {
        if (binHz <= 0f || mags.size < 3) return
        val half = 2.0.pow(1.0 / 6.0)
        for (i in 0 until n) {
            val fc = 20.0 * 2.0.pow(i / 3.0)
            val k0 = max(1, ceil(fc / half / binHz).toInt())
            val k1 = minOf(mags.size - 1, floor(fc * half / binHz).toInt())
            var m = 0f
            if (k1 >= k0) {
                for (k in k0..k1) if (mags[k] > m) m = mags[k]
            } else {
                m = mags[(fc / binHz).roundToInt().coerceIn(1, mags.size - 1)]
            }
            val db = if (m > 0.5f) (20f * log10(m / 128f)).coerceIn(FLOOR, 0f) else FLOOR
            level[i] = max(db, level[i] - 2.0f)   // attack เร็ว / release ช้า
            peak[i] = max(level[i], peak[i] - 0.4f)
        }
        postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawColor(0xFF10161C.toInt())
        val top = 6f * density
        val bottom = h - 18f * density
        val ph = bottom - top

        paint.style = Paint.Style.FILL
        paint.strokeWidth = 1f
        paint.color = 0xFF263038.toInt()
        for (db in intArrayOf(0, -12, -24, -36, -48)) {
            val y = bottom - ph * ((db - FLOOR) / -FLOOR)
            c.drawLine(0f, y, w, y, paint)
        }

        val bw = w / n
        for (i in 0 until n) {
            val f = ((level[i] - FLOOR) / -FLOOR).coerceIn(0f, 1f)
            paint.color = Color.HSVToColor(floatArrayOf(120f * (1f - f), 0.85f, 0.95f))
            c.drawRect(i * bw + 1f, bottom - ph * f, (i + 1) * bw - 1f, bottom, paint)
            val pf = ((peak[i] - FLOOR) / -FLOOR).coerceIn(0f, 1f)
            paint.color = Color.WHITE
            val py = bottom - ph * pf
            c.drawRect(i * bw + 1f, py - 2f, (i + 1) * bw - 1f, py + 1f, paint)
        }

        // ป้ายความถี่: ตำแหน่งแถบ = 3·log2(f/20)
        val ty = h - 4f * density
        for ((label, f) in listOf("100" to 100.0, "1k" to 1000.0, "10k" to 10000.0)) {
            val idx = 3.0 * (kotlin.math.ln(f / 20.0) / kotlin.math.ln(2.0))
            c.drawText(label, ((idx + 0.5) * bw).toFloat(), ty, text)
        }
    }

    companion object {
        const val FLOOR = -60f
    }
}
