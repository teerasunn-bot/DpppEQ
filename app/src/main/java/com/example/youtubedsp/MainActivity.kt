package com.example.youtubedsp

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var rta: RtaView
    private lateinit var statusView: TextView
    private lateinit var toggleBtn: Button
    private lateinit var presetSpinner: Spinner
    private lateinit var preampBar: SeekBar
    private lateinit var preampVal: TextView
    private val bandBars = ArrayList<SeekBar>()
    private val bandVals = ArrayList<TextView>()
    private var spinnerTouched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadPrefs()
        buildUi()
        requestNeededPermissions()
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        DspEngine.onFft = { mags, binHz -> rta.update(mags, binHz) }
        refreshStatus()
    }

    override fun onPause() {
        DspEngine.onFft = null
        savePrefs()
        super.onPause()
    }

    // ---------------- UI ----------------
    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fmt(v: Float) = String.format(Locale.US, "%+.1f dB", v)

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14), px(14), px(14), px(24))
            setBackgroundColor(0xFF0B0F14.toInt())
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })

        root.addView(TextView(this).apply {
            text = "YouTube DSP"
            textSize = 24f
            setTextColor(0xFFFFFFFF.toInt())
        })

        statusView = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFB0BAC4.toInt())
            setPadding(0, px(4), 0, px(8))
        }
        root.addView(statusView)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        toggleBtn = Button(this).apply {
            setOnClickListener {
                if (DspEngine.running) stopService(Intent(this@MainActivity, DspService::class.java))
                else startForegroundService(Intent(this@MainActivity, DspService::class.java))
                ui.postDelayed({ refreshStatus() }, 800)
            }
        }
        val ytBtn = Button(this).apply {
            text = "เปิด YouTube"
            setOnClickListener { openYouTube() }
        }
        row.addView(toggleBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(ytBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row)

        rta = RtaView(this)
        root.addView(rta, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(220)).apply {
            topMargin = px(10)
            bottomMargin = px(10)
        })

        // พรีเซ็ต + สวิตช์
        val names = ArrayList<String>(Presets.map.keys).apply { add("กำหนดเอง") }
        presetSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, names)
            setSelection(matchPreset())
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN) spinnerTouched = true
                false
            }
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (!spinnerTouched) return
                    spinnerTouched = false
                    if (pos < Presets.map.size) applyPreset(names[pos])
                }

                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        root.addView(presetSpinner)

        root.addView(Switch(this).apply {
            text = "เปิดใช้ EQ"
            isChecked = DspEngine.eqOn
            setOnCheckedChangeListener { _, on ->
                DspEngine.eqOn = on
                DspEngine.applyAll()
            }
        })
        root.addView(CheckBox(this).apply {
            text = "ลดเกนอัตโนมัติกันเสียงแตก"
            isChecked = DspEngine.autoHeadroom
            setOnCheckedChangeListener { _, on ->
                DspEngine.autoHeadroom = on
                DspEngine.applyAll()
            }
        })

        // Preamp
        val pr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pr.addView(TextView(this).apply { text = "Preamp" }, LinearLayout.LayoutParams(px(64), ViewGroup.LayoutParams.WRAP_CONTENT))
        preampBar = SeekBar(this).apply {
            max = 36
            progress = ((DspEngine.preampDb + 12f) * 2f).roundToInt()
        }
        preampVal = TextView(this).apply {
            text = fmt(DspEngine.preampDb)
            gravity = Gravity.END
        }
        preampBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                DspEngine.preampDb = p / 2f - 12f
                preampVal.text = fmt(DspEngine.preampDb)
                DspEngine.applyAll()
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        pr.addView(preampBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pr.addView(preampVal, LinearLayout.LayoutParams(px(76), ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(pr)

        // 10 แบนด์
        for (i in 0 until 10) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val vtxt = TextView(this).apply {
                text = fmt(DspEngine.bands[i])
                gravity = Gravity.END
            }
            val sb = SeekBar(this).apply {
                max = 48
                progress = ((DspEngine.bands[i] + 12f) * 2f).roundToInt()
            }
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    DspEngine.bands[i] = p / 2f - 12f
                    vtxt.text = fmt(DspEngine.bands[i])
                    presetSpinner.setSelection(Presets.map.size)
                    DspEngine.applyAll()
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            r.addView(TextView(this).apply { text = "${Presets.labels[i]} Hz" },
                LinearLayout.LayoutParams(px(64), ViewGroup.LayoutParams.WRAP_CONTENT))
            r.addView(sb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(vtxt, LinearLayout.LayoutParams(px(76), ViewGroup.LayoutParams.WRAP_CONTENT))
            root.addView(r)
            bandBars.add(sb)
            bandVals.add(vtxt)
        }

        root.addView(Button(this).apply {
            text = "รีเซ็ต EQ"
            setOnClickListener {
                applyPreset("Flat")
                DspEngine.preampDb = 0f
                preampBar.progress = 24
                preampVal.text = fmt(0f)
                presetSpinner.setSelection(0)
            }
        })
    }

    private fun matchPreset(): Int {
        var idx = 0
        for ((_, g) in Presets.map) {
            if (g.contentEquals(DspEngine.bands)) return idx
            idx++
        }
        return Presets.map.size
    }

    private fun applyPreset(name: String) {
        val g = Presets.map[name] ?: return
        for (i in 0 until 10) {
            DspEngine.bands[i] = g[i]
            bandBars[i].progress = ((g[i] + 12f) * 2f).roundToInt()
            bandVals[i].text = fmt(g[i])
        }
        DspEngine.applyAll()
    }

    private fun refreshStatus() {
        statusView.text = DspEngine.statusText()
        toggleBtn.text = if (DspEngine.running) "■ หยุด DSP" else "▶ เริ่ม DSP"
    }

    private fun openYouTube() {
        if (!DspEngine.running) startForegroundService(Intent(this, DspService::class.java))
        val i = packageManager.getLaunchIntentForPackage("com.google.android.youtube")
        if (i != null) startActivity(i)
        else Toast.makeText(this, "ไม่พบแอป YouTube ในเครื่อง", Toast.LENGTH_LONG).show()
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
        p.getString("bands", null)?.split(",")?.forEachIndexed { i, s ->
            if (i < 10) s.toFloatOrNull()?.let { DspEngine.bands[i] = it }
        }
        DspEngine.preampDb = p.getFloat("pre", 0f)
        DspEngine.eqOn = p.getBoolean("on", true)
        DspEngine.autoHeadroom = p.getBoolean("auto", true)
    }

    private fun savePrefs() {
        getSharedPreferences("dsp", MODE_PRIVATE).edit()
            .putString("bands", DspEngine.bands.joinToString(","))
            .putFloat("pre", DspEngine.preampDb)
            .putBoolean("on", DspEngine.eqOn)
            .putBoolean("auto", DspEngine.autoHeadroom)
            .apply()
    }
}
