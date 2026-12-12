package com.example.youtubedsp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

/** RTA 31 แถบ 1/3 อ็อกเทฟ: มีป้ายความถี่ใต้ทุกแถบ และค่า dB บนทุกแท่ง */
class RtaView(context: Context) : View(context) {

    private val n = Presets.centers.size
    var showDb = true

    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8A949E.toInt(); textSize = 9f * d; textAlign = Paint.Align.RIGHT
    }
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB0BAC4.toInt(); textAlign = Paint.Align.LEFT
    }
    private val valp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }

    fun refresh() {
        postInvalidateOnAnimation()
    }

    /** วาดข้อความแนวตั้ง (อ่านจากล่างขึ้นบน) โดยจุดยึดคือ ปลายล่างของข้อความ */
    private fun vtext(c: Canvas, s: String, cx: Float, yBottom: Float, p: Paint) {
        c.save()
        c.translate(cx + p.textSize * 0.35f, yBottom)
        c.rotate(-90f)
        c.drawText(s, 0f, 0f, p)
        c.restore()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawColor(0xFF10161C.toInt())
        val left = 30f * d
        val right = w - 6f * d
        val top = 8f * d
        val bottom = h - 30f * d
        val ph = bottom - top
        val colW = (right - left) / n
        val ts = min(8f * d, colW * 0.85f)
        lab.textSize = ts
        valp.textSize = ts

        fill.style = Paint.Style.FILL
        fill.strokeWidth = 1f
        for (db in intArrayOf(0, -12, -24, -36, -48, -60)) {
            val y = bottom - ph * ((db - Rta.FLOOR) / -Rta.FLOOR)
            fill.color = 0xFF263038.toInt()
            c.drawLine(left, y, right, y, fill)
            c.drawText("$db", left - 4f * d, y + 3f * d, axis)
        }

        for (i in 0 until n) {
            val x0 = left + i * colW
            val cx = x0 + colW / 2f
            val lvl = Rta.shownLevel(i, -1)
            val f = ((lvl - Rta.FLOOR) / -Rta.FLOOR).coerceIn(0f, 1f)
            val yTop = bottom - ph * f
            fill.color = Color.HSVToColor(floatArrayOf(120f * (1f - f), 0.85f, 0.95f))
            c.drawRect(x0 + 1f, yTop, x0 + colW - 1f, bottom, fill)

            val pf = ((Rta.shownPeak(i, -1) - Rta.FLOOR) / -Rta.FLOOR).coerceIn(0f, 1f)
            val py = bottom - ph * pf
            fill.color = Color.WHITE
            c.drawRect(x0 + 1f, py - 2f, x0 + colW - 1f, py + 1f, fill)

            // ค่า dB ของแต่ละแท่ง
            if (showDb && lvl > Rta.FLOOR + 1f) {
                val s = lvl.roundToInt().toString()
                val tw = valp.measureText(s)
                if (yTop - tw - 3f * d > top) {
                    valp.color = Color.WHITE
                    vtext(c, s, cx, yTop - 3f * d, valp)
                } else if (yTop + tw + 6f * d < bottom) {
                    valp.color = 0xFF10161C.toInt()
                    vtext(c, s, cx, yTop + tw + 3f * d, valp)
                }
            }

            // ป้ายความถี่ของทุกแถบ
            val fl = Presets.labels[i]
            vtext(c, fl, cx, bottom + 4f * d + lab.measureText(fl), lab)
        }
    }

}
