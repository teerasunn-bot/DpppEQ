package com.example.youtubedsp

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.log10
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private val ui = Handler(Looper.getMainLooper())

    private lateinit var rta: RtaView
    private lateinit var bankL: FaderBank
    private lateinit var bankR: FaderBank
    private lateinit var volL: VolFaderView
    private lateinit var volR: VolFaderView
    private lateinit var marquee: TextView
    private lateinit var dspBtn: TextView
    private lateinit var eqBtn: TextView
    private lateinit var linkBtn: TextView
    private lateinit var rtaChip: TextView
    private var rtaMode = 3   // 0 = ปิด, 1 = ค่าดิบ, 2 = บวกเกน EQ, 3 = เพดานที่ลูกเฟเดอร์
    private lateinit var presetLabel: TextView
    private lateinit var setupStatus: TextView
    private lateinit var preampVal: TextView
    private lateinit var preampBar: SeekBar

    private val tabs = ArrayList<TextView>()
    private val panels = ArrayList<View>()
    private val modeChips = ArrayList<TextView>()
    private val modes = intArrayOf(5, 10, 15, 31)
    private var mode = 31

    private val BG = 0xFF06090C.toInt()
    private val PANEL = 0xFF0D1318.toInt()
    private val EDGE = 0xFF3A444D.toInt()
    private val TEAL = 0xFF2EC4B6.toInt()
    private val RED = 0xFFE5484D.toInt()
    private val GREEN = 0xFF22C55E.toInt()
    private val GRAY = 0xFFB8C2CC.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        loadPrefs()
        buildUi()
        requestNeededPermissions()
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        DspEngine.onFft = { mags, binHz ->
            Rta.update(mags, binHz)
            rta.refresh()
            bankL.postInvalidateOnAnimation()
            bankR.postInvalidateOnAnimation()
            var mx = 0f
            for (k in 1 until mags.size) if (mags[k] > mx) mx = mags[k]
            val db = if (mx > 0.5f) (20f * log10(mx / 128f)).coerceIn(-60f, 0f) else -60f
            volL.setLevel(db)
            volR.setLevel(db)
        }
        refreshStatus()
    }

    override fun onPause() {
        DspEngine.onFft = null
        savePrefs()
        super.onPause()
    }

    // ---------------- helpers ----------------
    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun lp(w: Int, h: Int, wt: Float = 0f, left: Int = 0) =
        LinearLayout.LayoutParams(w, h, wt).apply { leftMargin = px(left) }

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun panelBg(stroke: Int, fill: Int = PANEL, r: Float = 6f) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = r * resources.displayMetrics.density
        setStroke(px(1), stroke)
    }

    private fun styleChip(t: TextView, active: Boolean, accent: Int = RED) {
        t.background = panelBg(if (active) accent else EDGE, if (active) 0xFF1B2027.toInt() else 0xFF141A20.toInt(), 5f)
        t.setTextColor(if (active) accent else GRAY)
    }

    private fun chip(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(px(12), px(5), px(12), px(5))
        styleChip(this, false)
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    // ---------------- UI ----------------
    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(8), px(6), px(8), px(6))
            setBackgroundColor(BG)
        }
        setContentView(root)

        // ---- ส่วนหัว: ชื่อ / สถานะวิ่ง / DSP ON / EQ ON ----
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(10), px(3), px(10), px(3))
            background = panelBg(TEAL)
            addView(label("DIGITAL SOUND CONSOLE", 7f, 0xFF8A949E.toInt()))
            addView(label("YouTube DSP", 17f, TEAL, true))
        }
        val statusBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(10), px(3), px(10), px(3))
            background = panelBg(EDGE)
            addView(label("DSP STATUS", 7f, 0xFF8A949E.toInt()))
        }
        marquee = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(0xFFFF5A4D.toInt())
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSelected = true
        }
        statusBox.addView(marquee, lp(MATCH, WRAP))

        dspBtn = chip("DSP OFF").apply {
            setOnClickListener {
                if (DspEngine.running) stopService(Intent(this@MainActivity, DspService::class.java))
                else startForegroundService(Intent(this@MainActivity, DspService::class.java))
                ui.postDelayed({ refreshStatus() }, 800)
            }
        }
        eqBtn = chip("EQ ON").apply {
            setOnClickListener {
                DspEngine.eqOn = !DspEngine.eqOn
                DspEngine.applyAll()
                refreshStatus()
            }
        }
        header.addView(titleBox, lp(0, WRAP, 1.1f))
        header.addView(statusBox, lp(0, WRAP, 2f, 6))
        header.addView(dspBtn, lp(WRAP, WRAP, 0f, 6))
        header.addView(eqBtn, lp(WRAP, WRAP, 0f, 6))
        root.addView(header, lp(MATCH, WRAP))

        // ---- แถบแท็บ ----
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listOf("EQ", "RTA", "PRESET", "SETUP").forEachIndexed { i, n ->
            val t = chip(n)
            t.setOnClickListener { selectTab(i) }
            tabs.add(t)
            tabRow.addView(t, lp(WRAP, WRAP, 0f, if (i == 0) 0 else 6))
        }
        tabRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val yt = chip("▶ YOUTUBE").apply {
            styleChip(this, true, RED)
            setOnClickListener { openYouTube() }
        }
        tabRow.addView(yt)
        root.addView(tabRow, lp(MATCH, WRAP).apply {
            topMargin = px(6)
            bottomMargin = px(6)
        })

        // ---- เนื้อหา ----
        val content = FrameLayout(this)
        root.addView(content, lp(MATCH, 0, 1f))
        panels.add(buildEqPanel())
        panels.add(buildRtaPanel())
        panels.add(buildPresetPanel())
        panels.add(buildSetupPanel())
        for (p in panels) content.addView(p, FrameLayout.LayoutParams(MATCH, MATCH))
        selectTab(0)
    }

    private fun buildEqPanel(): View {
        volL = VolFaderView(this, 0)
        volR = VolFaderView(this, 1)
        bankL = FaderBank(this, 0)
        bankR = FaderBank(this, 1)
        bankL.mode = mode
        bankR.mode = mode
        bankL.onChanged = { ch, a, b -> onBank(ch, a, b) }
        bankR.onChanged = { ch, a, b -> onBank(ch, a, b) }
        volL.onChanged = { ch -> onVol(ch) }
        volR.onChanged = { ch -> onVol(ch) }

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (m in modes) {
            val c = chip("EQ $m")
            c.setOnClickListener { setMode(m) }
            modeChips.add(c)
            modeRow.addView(c, lp(WRAP, WRAP, 0f, if (m == modes[0]) 0 else 6))
        }
        modeRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        linkBtn = chip("LINK L/R").apply {
            setOnClickListener {
                DspEngine.linkLR = !DspEngine.linkLR
                if (DspEngine.linkLR) {
                    DspEngine.bands[0].copyInto(DspEngine.bands[1])
                    DspEngine.vol[1] = DspEngine.vol[0]
                    DspEngine.applyAll()
                    invalidateAll()
                }
                refreshStatus()
            }
        }
        val reset = chip("RESET").apply {
            setOnClickListener {
                for (ch in 0..1) {
                    DspEngine.bands[ch].fill(0f)
                    DspEngine.vol[ch] = 0f
                }
                DspEngine.applyAll()
                invalidateAll()
            }
        }
        rtaChip = chip("RTA").apply {
            setOnClickListener {
                rtaMode = (rtaMode + 1) % 4
                applyRtaOverlay()
            }
        }
        modeRow.addView(rtaChip, lp(WRAP, WRAP, 0f, 6))
        modeRow.addView(linkBtn, lp(WRAP, WRAP, 0f, 6))
        modeRow.addView(reset, lp(WRAP, WRAP, 0f, 6))
        setMode(mode)
        applyRtaOverlay()

        val centre = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        centre.addView(modeRow, lp(MATCH, WRAP))
        centre.addView(bankL, lp(MATCH, 0, 1f).apply { topMargin = px(4) })
        centre.addView(bankR, lp(MATCH, 0, 1f).apply { topMargin = px(4) })

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(volL, lp(px(86), MATCH))
            addView(centre, lp(0, MATCH, 1f, 6))
            addView(volR, lp(px(86), MATCH, 0f, 6))
        }
    }

    private fun buildRtaPanel(): View {
        rta = RtaView(this)
        val cb = CheckBox(this).apply {
            text = "แสดงค่า dB บนทุกแท่ง"
            isChecked = true
            setOnCheckedChangeListener { _, on -> rta.showDb = on }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(rta, lp(MATCH, 0, 1f))
            addView(cb, lp(WRAP, WRAP))
        }
    }

    private fun buildPresetPanel(): View {
        presetLabel = label("", 13f, TEAL, true)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(4), px(4), px(4), px(4))
        }
        col.addView(presetLabel, lp(WRAP, WRAP).apply { bottomMargin = px(8) })
        val names = ArrayList(Presets.map.keys)
        var row: LinearLayout? = null
        names.forEachIndexed { i, name ->
            if (i % 4 == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                col.addView(row, lp(MATCH, WRAP).apply { bottomMargin = px(8) })
            }
            val c = chip(name).apply {
                textSize = 13f
                setOnClickListener { applyPreset(name) }
            }
            row!!.addView(c, lp(0, WRAP, 1f, if (i % 4 == 0) 0 else 8))
        }
        return ScrollView(this).apply { addView(col) }
    }

    private fun buildSetupPanel(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(6), px(6), px(6), px(6))
        }
        val pr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pr.addView(label("Preamp", 13f, GRAY), lp(px(80), WRAP))
        preampBar = SeekBar(this).apply {
            max = 36
            progress = ((DspEngine.preampDb + 12f) * 2f).roundToInt()
        }
        preampVal = label(String.format(Locale.US, "%+.1f dB", DspEngine.preampDb), 13f, GRAY)
        preampBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                DspEngine.preampDb = p / 2f - 12f
                preampVal.text = String.format(Locale.US, "%+.1f dB", DspEngine.preampDb)
                DspEngine.applyGains()
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        pr.addView(preampBar, lp(0, WRAP, 1f))
        pr.addView(preampVal, lp(px(80), WRAP))
        col.addView(pr, lp(MATCH, WRAP))

        col.addView(CheckBox(this).apply {
            text = "ลดเกนอัตโนมัติกันเสียงแตก"
            isChecked = DspEngine.autoHeadroom
            setOnCheckedChangeListener { _, on ->
                DspEngine.autoHeadroom = on
                DspEngine.applyGains()
            }
        }, lp(WRAP, WRAP))

        setupStatus = label("", 12f, GRAY)
        col.addView(setupStatus, lp(MATCH, WRAP).apply { topMargin = px(10) })
        col.addView(
            label(
                "หมายเหตุ: มิเตอร์ VU ข้างเฟเดอร์ L/R แสดงระดับรวมของเสียง (โมโน) จากตัววิเคราะห์ RTA " +
                    "ส่วน RTA ย่านต่ำกว่า ~200 Hz เป็นค่าประมาณ",
                11f, 0xFF8A949E.toInt()
            ),
            lp(MATCH, WRAP).apply { topMargin = px(10) }
        )
        return ScrollView(this).apply { addView(col) }
    }

    // ---------------- พฤติกรรม ----------------
    private fun selectTab(i: Int) {
        panels.forEachIndexed { j, p -> p.visibility = if (i == j) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { j, t -> styleChip(t, i == j) }
        if (i == 2) updatePresetLabel()
        if (i == 3) setupStatus.text = DspEngine.statusText()
    }

    private fun setMode(m: Int) {
        mode = m
        bankL.mode = m
        bankR.mode = m
        modeChips.forEachIndexed { i, c -> styleChip(c, modes[i] == m) }
    }

    private fun applyRtaOverlay() {
        bankL.showRta = rtaMode > 0
        bankR.showRta = rtaMode > 0
        bankL.rtaKnob = rtaMode == 3
        bankR.rtaKnob = rtaMode == 3
        Rta.followEq = rtaMode == 2
        rtaChip.text = when (rtaMode) {
            3 -> "● RTA KNOB"
            2 -> "● RTA +EQ"
            1 -> "● RTA RAW"
            else -> "○ RTA OFF"
        }
        styleChip(rtaChip, rtaMode > 0, GREEN)
        bankL.invalidate()
        bankR.invalidate()
    }

    private fun invalidateAll() {
        bankL.invalidate()
        bankR.invalidate()
        volL.invalidate()
        volR.invalidate()
    }

    private fun onBank(ch: Int, first: Int, last: Int) {
        if (DspEngine.linkLR) {
            val o = 1 - ch
            for (k in first..last) DspEngine.bands[o][k] = DspEngine.bands[ch][k]
            for (k in first..last) {
                DspEngine.applyBand(0, k)
                DspEngine.applyBand(1, k)
            }
            bankL.invalidate()
            bankR.invalidate()
        } else {
            for (k in first..last) DspEngine.applyBand(ch, k)
        }
        DspEngine.applyGains()
    }

    private fun onVol(ch: Int) {
        if (DspEngine.linkLR) {
            DspEngine.vol[1 - ch] = DspEngine.vol[ch]
            volL.invalidate()
            volR.invalidate()
        }
        DspEngine.applyGains()
    }

    private fun matchPreset(): String {
        for ((name, g) in Presets.map) {
            if (g.contentEquals(DspEngine.bands[0]) && g.contentEquals(DspEngine.bands[1])) return name
        }
        return "กำหนดเอง"
    }

    private fun updatePresetLabel() {
        presetLabel.text = "พรีเซ็ตปัจจุบัน: " + matchPreset()
    }

    private fun applyPreset(name: String) {
        val g = Presets.map[name] ?: return
        for (ch in 0..1) g.copyInto(DspEngine.bands[ch])
        DspEngine.applyAll()
        invalidateAll()
        updatePresetLabel()
    }

    private fun refreshStatus() {
        marquee.text = DspEngine.statusLine()
        marquee.isSelected = true
        dspBtn.text = if (DspEngine.running) "● DSP ON" else "○ DSP OFF"
        styleChip(dspBtn, DspEngine.running, GREEN)
        eqBtn.text = if (DspEngine.eqOn) "● EQ ON" else "○ EQ OFF"
        styleChip(eqBtn, DspEngine.eqOn, GREEN)
        styleChip(linkBtn, DspEngine.linkLR, GREEN)
        setupStatus.text = DspEngine.statusText()
    }

    private fun openYouTube() {
        if (!DspEngine.running) startForegroundService(Intent(this, DspService::class.java))
        val i = packageManager.getLaunchIntentForPackage("com.google.android.youtube")
        if (i != null) startActivity(i)
        else Toast.makeText(this, "ไม่พบแอป YouTube ในเครื่อง", Toast.LENGTH_LONG).show()
        ui.postDelayed({ refreshStatus() }, 800)
    }

    // ---------------- สิทธิ์ / การจำค่า ----------------
    private fun requestNeededPermissions() {
        val need = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (DspEngine.running &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) DspEngine.startRta()
        refreshStatus()
    }

    private fun loadPrefs() {
        val p = getSharedPreferences("dsp", MODE_PRIVATE)
        for (ch in 0..1) {
            p.getString("bands31_$ch", null)?.split(",")?.forEachIndexed { i, s ->
                if (i < DspEngine.bandCount) s.toFloatOrNull()?.let { DspEngine.bands[ch][i] = it }
            }
            DspEngine.vol[ch] = p.getFloat("vol_$ch", 0f)
        }
        DspEngine.linkLR = p.getBoolean("link", true)
        DspEngine.preampDb = p.getFloat("pre", 0f)
        DspEngine.eqOn = p.getBoolean("on", true)
        DspEngine.autoHeadroom = p.getBoolean("auto", true)
        rtaMode = p.getInt("rtaMode2", 3).coerceIn(0, 3)
        mode = p.getInt("mode", 31)
        if (mode !in modes) mode = 31
    }

    private fun savePrefs() {
        getSharedPreferences("dsp", MODE_PRIVATE).edit()
            .putString("bands31_0", DspEngine.bands[0].joinToString(","))
            .putString("bands31_1", DspEngine.bands[1].joinToString(","))
            .putFloat("vol_0", DspEngine.vol[0])
            .putFloat("vol_1", DspEngine.vol[1])
            .putBoolean("link", DspEngine.linkLR)
            .putFloat("pre", DspEngine.preampDb)
            .putBoolean("on", DspEngine.eqOn)
            .putBoolean("auto", DspEngine.autoHeadroom)
            .putInt("mode", mode)
            .putInt("rtaMode2", rtaMode)
            .apply()
    }
}
