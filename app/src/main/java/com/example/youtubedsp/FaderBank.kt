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
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * แถวเฟเดอร์แนวตั้งของ EQ หนึ่งช่อง (0 = ซ้าย, 1 = ขวา)
 * mode = จำนวนเฟเดอร์ที่แสดง (5/10/15/31) เฟเดอร์หนึ่งตัวควบคุมกลุ่มแบนด์ 1/3 อ็อกเทฟที่ติดกัน
 * แตะหรือลากนิ้วตามแนวนอนเพื่อ "วาด" เส้นโค้ง
 */
class FaderBank(context: Context, private val ch: Int) : View(context) {

    var onChanged: ((ch: Int, first: Int, last: Int) -> Unit)? = null
    var mode = 31
        set(v) {
            field = v
            invalidate()
        }

    var showRta = true
    /** true = เพดานของแท่ง RTA คือตำแหน่งลูกเฟเดอร์ (เสียงเต็มสเกลวิ่งขึ้นไปถึงลูกพอดี) */
    var rtaKnob = false

    private val d = resources.displayMetrics.density
    private val accent = if (ch == 0) 0xFF2EC4B6.toInt() else 0xFFF59E0B.toInt()
    private val total = Presets.centers.size
    private var lastGroup = -1
    private var pressed = -1
    private var lastGain = 0f

    private val bg = GradientDrawable().apply {
        setColor(0xFF0D1318.toInt())
        cornerRadius = 6f * d
        setStroke((1f * d).roundToInt().coerceAtLeast(1), 0xFF2A333B.toInt())
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
    }

    private fun gStart(g: Int, n: Int) = g * total / n
    private fun gEnd(g: Int, n: Int) = (g + 1) * total / n   // ไม่รวมตัวท้าย

    private fun groupValue(g: Int): Float {
        val a = gStart(g, mode)
        val b = gEnd(g, mode)
        var sum = 0f
        for (k in a until b) sum += DspEngine.bands[ch][k]
        return ((sum / (b - a)) * 2f).roundToInt() / 2f
    }

    private fun groupLabel(g: Int): String {
        if (mode == total) return Presets.labels[g]
        val a = gStart(g, mode)
        val b = gEnd(g, mode)
        var s = 0f
        for (k in a until b) s += ln(Presets.centers[k])
        return Presets.fmtHz(exp(s / (b - a)))
    }

    private fun fmtV(v: Float): String = when {
        v == 0f -> "0"
        v == v.roundToInt().toFloat() -> String.format(Locale.US, "%+d", v.roundToInt())
        else -> String.format(Locale.US, "%+.1f", v)
    }

    // ---------- วาด ----------
    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        bg.setBounds(0, 0, width, height)
        bg.draw(c)

        val infoW = 40f * d
        val left = infoW
        val right = w - 6f * d
        val top = 16f * d
        val bottom = h - 16f * d
        val n = mode
        val colW = (right - left) / n

        // ข้อมูลช่อง
        txt.color = accent
        txt.textSize = 22f * d
        txt.isFakeBoldText = true
        c.drawText(if (ch == 0) "L" else "R", infoW / 2f, h * 0.45f, txt)
        txt.isFakeBoldText = false
        txt.color = 0xFF8A949E.toInt()
        txt.textSize = 7f * d
        c.drawText("$n BAND", infoW / 2f, h * 0.45f + 12f * d, txt)
        c.drawText("dB", infoW / 2f, h * 0.45f + 22f * d, txt)

        // ปรับขนาดตัวอักษรให้พอดีคอลัมน์
        var ts = 8f * d
        txt.textSize = ts
        var maxW = 0f
        for (g in 0 until n) maxW = maxOf(maxW, txt.measureText(groupLabel(g)))
        if (maxW > colW - 1f) ts = (ts * (colW - 1f) / maxW).coerceAtLeast(4.5f * d)
        txt.textSize = ts

        val range = bottom - top
        val y0 = top + range / 2f

        // RTA เป็นพื้นหลังโปร่งแสงของแต่ละเฟเดอร์
        if (showRta) {
            p.style = Paint.Style.FILL
            for (g in 0 until n) {
                var lv = Rta.FLOOR
                var pk = Rta.FLOOR
                for (k in gStart(g, n) until gEnd(g, n)) {
                    val sl = Rta.shownLevel(k, ch)
                    if (sl > lv) lv = sl
                    val sp = Rta.shownPeak(k, ch)
                    if (sp > pk) pk = sp
                }
                val fr = ((lv - Rta.FLOOR) / -Rta.FLOOR).coerceIn(0f, 1f)
                val pf = ((pk - Rta.FLOOR) / -Rta.FLOOR).coerceIn(0f, 1f)
                val x0 = left + g * colW

                // ความสูงเพดาน: เต็มราง หรือ (โหมด KNOB) แค่ตำแหน่งลูกเฟเดอร์
                var hMax = range
                if (rtaKnob) {
                    hMax = (EQ_MAX + groupValue(g)) / (2f * EQ_MAX) * range
                    p.color = (accent and 0x00FFFFFF) or 0x30000000
                    c.drawRect(x0 + 1f, bottom - hMax, x0 + colW - 1f, bottom, p)
                }
                p.color = Color.HSVToColor(if (rtaKnob) 175 else 115, floatArrayOf(120f * (1f - fr), 0.85f, 0.95f))
                c.drawRect(x0 + 1f, bottom - hMax * fr, x0 + colW - 1f, bottom, p)
                p.color = 0x99FFFFFF.toInt()
                c.drawRect(x0 + 1f, bottom - hMax * pf - 1.5f, x0 + colW - 1f, bottom - hMax * pf, p)
            }
        }

        for (g in 0 until n) {
            val cx = left + (g + 0.5f) * colW
            val v = groupValue(g)

            if (g == pressed) {
                p.style = Paint.Style.FILL
                p.color = (accent and 0x00FFFFFF) or 0x33000000
                c.drawRect(left + g * colW, top - 12f * d, left + (g + 1) * colW, bottom + 12f * d, p)
            }

            // ร่อง + ขีดสเกล
            p.style = Paint.Style.FILL
            p.color = 0xFF04070A.toInt()
            c.drawRoundRect(cx - 1.6f * d, top, cx + 1.6f * d, bottom, 2f * d, 2f * d, p)
            p.color = 0xFF3A444D.toInt()
            p.strokeWidth = 1f
            val tick = colW * 0.38f
            c.drawLine(cx - tick, y0, cx + tick, y0, p)
            c.drawLine(cx - tick * 0.5f, top, cx + tick * 0.5f, top, p)
            c.drawLine(cx - tick * 0.5f, bottom, cx + tick * 0.5f, bottom, p)

            // ลูกเฟเดอร์
            val y = top + (EQ_MAX - v) / (2f * EQ_MAX) * range
            val kw = min(colW * 0.86f, 18f * d)
            val kh = 10f * d
            p.color = 0xFFC3CBD3.toInt()
            c.drawRoundRect(cx - kw / 2f, y - kh / 2f, cx + kw / 2f, y + kh / 2f, 2f * d, 2f * d, p)
            p.color = if (v == 0f) 0xFF4A5864.toInt() else accent
            c.drawRect(cx - kw / 2f + 1f, y - 1f, cx + kw / 2f - 1f, y + 1f, p)

            // ตัวเลขบน/ล่าง
            txt.color = if (v == 0f) 0xFF8A949E.toInt() else accent
            txt.isFakeBoldText = (g == pressed)
            c.drawText(fmtV(v), cx, top - 4f * d, txt)
            txt.isFakeBoldText = false
            txt.color = 0xFFB8C2CC.toInt()
            c.drawText(groupLabel(g), cx, h - 4f * d, txt)
        }
    }

    // ---------- สัมผัส ----------
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastGroup = -1
                pressed = -1
                handle(e)
            }
            MotionEvent.ACTION_MOVE -> handle(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lastGroup = -1
                pressed = -1
                invalidate()
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    private fun handle(e: MotionEvent) {
        val left = 40f * d
        val right = width - 6f * d
        val top = 16f * d
        val bottom = height - 16f * d
        val n = mode
        val colW = (right - left) / n
        val g = ((e.x - left) / colW).toInt().coerceIn(0, n - 1)
        val frac = ((e.y - top) / (bottom - top)).coerceIn(0f, 1f)
        val gain = EQ_MAX - frac * 2f * EQ_MAX

        if (lastGroup >= 0 && lastGroup != g) {
            val step = if (g > lastGroup) 1 else -1
            var k = lastGroup + step
            while (true) {
                val t = (k - lastGroup).toFloat() / (g - lastGroup)
                setGroup(k, lastGain + (gain - lastGain) * t)
                if (k == g) break
                k += step
            }
        } else {
            setGroup(g, gain)
        }
        lastGroup = g
        lastGain = gain
        pressed = g
        invalidate()
    }

    private fun setGroup(g: Int, value: Float) {
        val v = ((value * 2f).roundToInt() / 2f).coerceIn(-EQ_MAX, EQ_MAX)
        val a = gStart(g, mode)
        val b = gEnd(g, mode)
        for (k in a until b) DspEngine.bands[ch][k] = v
        onChanged?.invoke(ch, a, b - 1)
    }

    companion object {
        const val EQ_MAX = 12f
    }
}
