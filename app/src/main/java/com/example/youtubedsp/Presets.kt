package com.example.youtubedsp

import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt

object Presets {
    /** 31 แบนด์ 1/3 อ็อกเทฟ (ค่ากลางตามมาตรฐาน ISO) */
    val centers = floatArrayOf(
        20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 200f,
        250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f, 2000f,
        2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
    )
    val labels = listOf(
        "20", "25", "31", "40", "50", "63", "80", "100", "125", "160", "200",
        "250", "315", "400", "500", "630", "800", "1k", "1.2k", "1.6k", "2k",
        "2.5k", "3.1k", "4k", "5k", "6.3k", "8k", "10k", "12k", "16k", "20k"
    )

    // พรีเซ็ตต้นแบบ 10 จุด แล้วประมาณค่าให้ครบ 31 แบนด์
    private val baseCenters = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    private val base = linkedMapOf(
        "Flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Bass Boost" to floatArrayOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Treble Boost" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 2f, 4f, 5f, 6f),
        "Vocal" to floatArrayOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f),
        "Rock" to floatArrayOf(4f, 3f, 2f, -1f, -2f, -1f, 2f, 3f, 4f, 4f),
        "Pop" to floatArrayOf(-1f, 1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f),
        "Dance / EDM" to floatArrayOf(5f, 4f, 1f, 0f, -2f, 2f, 1f, 1f, 4f, 5f),
        "Classical" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, -2f, -2f, -2f, -4f),
    )

    private fun resample(g: FloatArray): FloatArray = FloatArray(centers.size) { i ->
        val f = centers[i]
        if (f <= baseCenters.first()) {
            g.first()
        } else if (f >= baseCenters.last()) {
            g.last()
        } else {
            var j = 0
            while (baseCenters[j + 1] < f) j++
            val t = (ln(f / baseCenters[j]) / ln(baseCenters[j + 1] / baseCenters[j]))
            val v = g[j] + (g[j + 1] - g[j]) * t
            (Math.round(v * 2f) / 2f)   // ปัดเป็นขั้นละ 0.5 dB
        }
    }

    val map: LinkedHashMap<String, FloatArray> = LinkedHashMap<String, FloatArray>().apply {
        for ((name, g) in base) put(name, resample(g))
    }

    /** จัดรูปความถี่สำหรับป้ายบนหน้าจอ เช่น 63, 1k, 1.6k */
    fun fmtHz(f: Float): String {
        if (f >= 1000f) {
            val t = String.format(Locale.US, "%.1f", f / 1000f)
            return (if (t.endsWith(".0")) t.dropLast(2) else t) + "k"
        }
        return f.roundToInt().toString()
    }
}
