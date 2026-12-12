package com.example.youtubedsp

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** ข้อมูล RTA 31 แบนด์ ใช้ร่วมกันระหว่างหน้า RTA และพื้นหลังของหน้า EQ */
object Rta {
    const val FLOOR = -60f

    private val n = Presets.centers.size
    val level = FloatArray(n) { FLOOR }
    val peak = FloatArray(n) { FLOOR }
    private val sixth = 2.0.pow(1.0 / 6.0).toFloat()

    /** true = บวกเกน EQ ของแต่ละแบนด์เข้าไปในค่าที่แสดง ให้แท่ง RTA ขึ้น/ลงตามก้าน EQ ทันที */
    @Volatile var followEq = true

    private fun shift(i: Int, ch: Int): Float {
        if (!followEq || !DspEngine.eqOn) return 0f
        return if (ch < 0) (DspEngine.bands[0][i] + DspEngine.bands[1][i]) / 2f else DspEngine.bands[ch][i]
    }

    /** ระดับที่แสดงของแบนด์ i (ch = 0 ซ้าย, 1 ขวา, -1 เฉลี่ยสองช่อง) */
    fun shownLevel(i: Int, ch: Int): Float {
        if (level[i] <= FLOOR + 0.5f) return FLOOR
        return (level[i] + shift(i, ch)).coerceIn(FLOOR, 0f)
    }

    fun shownPeak(i: Int, ch: Int): Float {
        if (peak[i] <= FLOOR + 0.5f) return FLOOR
        return (peak[i] + shift(i, ch)).coerceIn(FLOOR, 0f)
    }

    /** เรียกจากเธรดของ Visualizer */
    fun update(mags: FloatArray, binHz: Float) {
        if (binHz <= 0f || mags.size < 4) return
        for (i in 0 until n) {
            val c = Presets.centers[i]
            val lo = if (i == 0) c / sixth else sqrt(Presets.centers[i - 1] * c)
            val hi = if (i == n - 1) c * sixth else sqrt(c * Presets.centers[i + 1])
            val k0 = max(1, ceil(lo / binHz).toInt())
            val k1 = min(mags.size - 1, floor(hi / binHz).toInt())
            var m = 0f
            if (k1 >= k0) {
                for (k in k0..k1) if (mags[k] > m) m = mags[k]
            } else {
                // ย่านต่ำมี FFT bin ไม่พอ -> ประมาณค่าระหว่าง bin ที่อยู่ติดกัน
                val x = (c / binHz).coerceIn(1f, (mags.size - 2).toFloat())
                val k = x.toInt()
                val fr = x - k
                m = mags[k] * (1f - fr) + mags[k + 1] * fr
            }
            val db = if (m > 0.5f) (20f * log10(m / 128f)).coerceIn(FLOOR, 0f) else FLOOR
            level[i] = max(db, level[i] - 2.0f)   // attack เร็ว / release ช้า
            peak[i] = max(level[i], peak[i] - 0.4f)
        }
    }
}
