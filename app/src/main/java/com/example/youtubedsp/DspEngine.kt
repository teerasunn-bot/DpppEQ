package com.example.youtubedsp

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Visualizer
import android.util.Log
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * แกนกลาง DSP:
 *  - EQ 31 แบนด์ (1/3 อ็อกเทฟ) แยกช่องซ้าย/ขวา ด้วย DynamicsProcessing (Pre-EQ) + Limiter
 *  - ระดับเสียง (L VOL / R VOL) แยกช่อง
 *  - ติดตั้งทั้งที่ global mix (session 0) และที่ session ของแต่ละแอปที่ประกาศเสียง
 *  - RTA ด้วย Visualizer (FFT) บน global mix
 */
object DspEngine {
    private const val TAG = "DspEngine"

    val bandCount = Presets.centers.size

    /** bands[0] = ซ้าย, bands[1] = ขวา (หน่วย dB) */
    val bands = arrayOf(FloatArray(bandCount), FloatArray(bandCount))
    val vol = FloatArray(2)
    @Volatile var linkLR = true
    @Volatile var preampDb = 0f
    @Volatile var eqOn = true
    @Volatile var autoHeadroom = true

    @Volatile var running = false
    private var globalOk = false
    private var lastError = ""
    private var rtaStatus = "ยังไม่เริ่ม"

    private val effects = HashMap<Int, DynamicsProcessing>()
    private var visualizer: Visualizer? = null

    /** callback ส่ง (ขนาด FFT ต่อบิน, ความถี่ต่อบิน Hz) ไปยัง UI */
    @Volatile var onFft: ((FloatArray, Float) -> Unit)? = null

    // ขอบบนของแต่ละแบนด์ = ค่ากลางเรขาคณิตระหว่างแบนด์ที่อยู่ติดกัน
    private val edges = FloatArray(bandCount) { i ->
        if (i < bandCount - 1) sqrt(Presets.centers[i] * Presets.centers[i + 1]) else 20000f
    }

    fun start(hasMic: Boolean) {
        if (running) return
        running = true
        globalOk = attach(0)
        if (hasMic) startRta()
    }

    fun stop() {
        stopRta()
        for (s in effects.keys.toList()) release(s)
        effects.clear()
        globalOk = false
        running = false
    }

    fun attach(session: Int): Boolean {
        release(session)
        return try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,                  // channels
                true, bandCount,    // pre-EQ: in use, 31 bands
                false, 0,           // MBC
                false, 0,           // post-EQ
                true                // limiter
            ).build()
            val dp = DynamicsProcessing(0, session, cfg)
            effects[session] = dp
            applyTo(dp)
            true
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
            Log.w(TAG, "attach($session) failed", t)
            false
        }
    }

    fun release(session: Int) {
        val dp = effects.remove(session) ?: return
        try {
            dp.setEnabled(false)
            dp.release()
        } catch (t: Throwable) {
            Log.w(TAG, "release($session) failed", t)
        }
    }

    /** เขียนค่าทั้งหมดลงเอฟเฟกต์ทุกตัว */
    fun applyAll() {
        for (dp in effects.values) {
            try {
                applyTo(dp)
            } catch (t: Throwable) {
                Log.w(TAG, "apply failed", t)
            }
        }
    }

    /** อัปเดตเฉพาะแบนด์เดียวของช่องเดียว (เบากว่า applyAll ตอนลากนิ้ว) */
    fun applyBand(ch: Int, i: Int) {
        for (dp in effects.values) {
            try {
                dp.setPreEqBandByChannelIndex(
                    ch, i, DynamicsProcessing.EqBand(true, edges[i], if (eqOn) bands[ch][i] else 0f)
                )
            } catch (t: Throwable) {
                Log.w(TAG, "applyBand failed", t)
            }
        }
    }

    /** อัปเดตเกนอินพุตของทั้งสองช่อง (preamp + headroom + L/R VOL) */
    fun applyGains() {
        for (dp in effects.values) {
            try {
                dp.setInputGainbyChannel(0, channelGain(0))
                dp.setInputGainbyChannel(1, channelGain(1))
            } catch (t: Throwable) {
                Log.w(TAG, "applyGains failed", t)
            }
        }
    }

    private fun channelGain(ch: Int): Float {
        var base = 0f
        if (eqOn) {
            val mx = max(bands[0].maxOrNull() ?: 0f, bands[1].maxOrNull() ?: 0f)
            base = preampDb + if (autoHeadroom) -max(0f, mx) else 0f
        }
        return base + vol[ch]
    }

    private fun applyTo(dp: DynamicsProcessing) {
        for (ch in 0..1) {
            for (i in 0 until bandCount) {
                val g = if (eqOn) bands[ch][i] else 0f
                dp.setPreEqBandByChannelIndex(ch, i, DynamicsProcessing.EqBand(true, edges[i], g))
            }
        }
        dp.setInputGainbyChannel(0, channelGain(0))
        dp.setInputGainbyChannel(1, channelGain(1))
        dp.setLimiterAllChannelsTo(
            DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f)
        )
        dp.setEnabled(true)
    }

    // ---------------- RTA ----------------
    fun startRta() {
        stopRta()
        try {
            val v = Visualizer(0)
            v.setEnabled(false)
            v.setCaptureSize(Visualizer.getCaptureSizeRange()[1])
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}

                override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft == null || fft.size < 4) return
                    // รูปแบบ: [Re0, ReN/2, Re1, Im1, Re2, Im2, ...]
                    val n = fft.size / 2
                    val mags = FloatArray(n)
                    mags[0] = Math.abs(fft[0].toInt()).toFloat()
                    for (k in 1 until n) {
                        mags[k] = hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
                    }
                    val binHz = (samplingRate / 1000f) / fft.size
                    onFft?.invoke(mags, binHz)
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true)
            v.setEnabled(true)
            visualizer = v
            rtaStatus = "ทำงาน"
        } catch (t: Throwable) {
            rtaStatus = "ใช้ไม่ได้ (${t.message ?: t.javaClass.simpleName})"
            Log.w(TAG, "RTA failed", t)
        }
    }

    fun stopRta() {
        try {
            visualizer?.setEnabled(false)
            visualizer?.release()
        } catch (_: Throwable) {
        }
        visualizer = null
        rtaStatus = if (running) "ปิดอยู่" else "ยังไม่เริ่ม"
    }

    fun statusText(): String = buildString {
        if (!running) {
            append("DSP หยุดอยู่ — กด \"DSP ON\" แล้วเปิดเพลง/วิดีโอใน YouTube")
            return@buildString
        }
        append(if (globalOk) "OK: EQ ทั่วระบบทำงาน" else "EQ ทั่วระบบ: ใช้ไม่ได้บนเครื่องนี้ ($lastError)")
        append("\nเซสชันเสียงจากแอป: ").append(effects.keys.count { it != 0 })
        append("\nRTA: ").append(rtaStatus)
    }

    fun statusLine(): String = statusText().replace("\n", "  ·  ")
}
