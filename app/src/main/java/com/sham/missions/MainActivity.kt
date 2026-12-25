package com.sham.missions

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity(), GameUi {
    private lateinit var save: Save
    private lateinit var game: Game
    private lateinit var gl: GLSurfaceView
    private lateinit var root: FrameLayout
    private lateinit var layer: FrameLayout
    private var hud: Hud? = null
    private var tts: TextToSpeech? = null
    private var voiceReady = false
    private var ready = false
    private var back: () -> Unit = {}
    private val d by lazy { resources.displayMetrics.density }
    private fun px(v: Int) = (v * d).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        save = Save(getSharedPreferences("save", MODE_PRIVATE))
        game = Game(save)
        game.ui = this
        game.onArrive = { runOnUiThread { play(); toast("وصلت على ${GOVS[save.current].name} 🚌") } }
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) voiceReady = (tts?.setLanguage(Locale("ar")) ?: -2) >= 0
        }

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        val info = label("جاري تحميل الموارد…", 16)
        val loading = column().apply {
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF0B1A14.toInt())
            addView(label("مهمات الشام", 40, 0xFFE9C46A.toInt()))
            addView(info)
            addView(bar, LinearLayout.LayoutParams(px(300), px(20)))
        }

        gl = GLSurfaceView(this)
        gl.setEGLContextClientVersion(3)
        gl.setRenderer(Gfx(game) { percent, error ->
            runOnUiThread {
                bar.progress = percent
                if (error != null) { info.text = error; loading.visibility = View.VISIBLE }
                else if (percent >= 100) {
                    loading.visibility = View.GONE
                    if (!ready) { ready = true; lobby() }
                }
            }
        })
        layer = FrameLayout(this)
        root = FrameLayout(this)
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.addView(gl); root.addView(layer); root.addView(loading)
        setContentView(root)
    }

    // ---------- أدوات الواجهة ----------
    private fun label(t: String, size: Int = 15, color: Int = Color.WHITE) = TextView(this).apply {
        text = t; textSize = size.toFloat(); setTextColor(color); gravity = Gravity.CENTER
        setShadowLayer(6f, 0f, 2f, Color.BLACK)
        setPadding(px(8), px(4), px(8), px(4))
    }

    private fun shape(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 14 * d }

    private fun button(t: String, color: Int = 0xDD14342B.toInt(), click: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 15f; setTextColor(Color.WHITE)
        background = shape(color); stateListAnimator = null
        setPadding(px(14), px(6), px(14), px(6))
        setOnClickListener { click() }
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.add(v: View, w: Int = -2) = addView(v, LinearLayout.LayoutParams(w, -2).apply { setMargins(px(4), px(4), px(4), px(4)) })
    private fun put(v: View, gravity: Int, w: Int = -2, h: Int = -2) =
        layer.addView(v, FrameLayout.LayoutParams(w, h, gravity).apply { setMargins(px(10), px(10), px(10), px(10)) })

    private fun clear(onBack: () -> Unit) {
        hud?.reset(); hud = null
        layer.removeAllViews()
        game.paused = false
        back = onBack
    }

    // ---------- اللوبي ----------
    private fun lobby() {
        clear { finish() }
        game.mode = Mode.LOBBY
        gl.queueEvent { game.rest() }
        drag()
        val menu = column()
        menu.add(label("مهمات الشام", 30, 0xFFE9C46A.toInt()))
        menu.add(label("💵 ${save.money} ل.س  •  📍 ${GOVS[save.current].name}"))
        menu.add(button("▶  العب", 0xEEB8860B.toInt()) { play() }, px(230))
        menu.add(button("🗺  المحافظات") { map { lobby() } }, px(230))
        menu.add(button("👕  السكنات") { wardrobe() }, px(230))
        menu.add(button("💰  المحفظة") { wallet() }, px(230))
        menu.add(button("⚙  الإعدادات") { settings() }, px(230))
        put(ScrollView(this).apply { addView(menu) }, Gravity.LEFT or Gravity.CENTER_VERTICAL)
    }

    private fun drag() {
        hud = Hud(this, game) {}
        put(hud!!, Gravity.FILL, -1, -1)
    }

    private fun wallet() {
        AlertDialog.Builder(this).setTitle("محفظتك: ${save.money} ليرة سورية جديدة")
            .setMessage(notes(save.money)).setPositiveButton("تمام", null).show()
    }

    private fun settings() {
        val q = arrayOf("خفيفة", "عالية", "كاملة (دقة الشاشة)")
        val items = arrayOf("الجودة: ${q[save.quality]}", "الوقت: ${if (save.night) "ليل" else "نهار"}",
            "صوت الكلام: ${if (save.voice) "شغال" else "مطفي"}")
        AlertDialog.Builder(this).setTitle("الإعدادات").setItems(items) { _, i ->
            when (i) {
                0 -> save.quality = (save.quality + 1) % 3
                1 -> save.night = !save.night
                else -> {
                    save.voice = !save.voice
                    if (!save.voice) tts?.stop() else if (!voiceReady) toast("صوت عربي غير مثبّت على جهازك، ثبّته من إعدادات تحويل النص لكلام")
                }
            }
            settings()
        }.setPositiveButton("تم", null).show()
    }

    private fun wardrobe() {
        clear { lobby() }
        drag()
        val list = column()
        val money = label("💵 ${save.money} ل.س", 17, 0xFFE9C46A.toInt())
        list.add(button("‹ رجوع") { lobby() })
        list.add(money)
        for (item in WARDROBE) {
            list.add(label(item.label))
            val line = row()
            for ((i, v) in item.options.withIndex()) {
                val names = item.names
                val price = item.prices?.get(i) ?: 0
                fun title() = names!![i] + if (save.owns(item, v)) "" else "\n$price ل.س"
                lateinit var b: Button
                b = button(if (names != null) title() else "", if (names != null) 0xDD14342B.toInt() else v or (0xFF shl 24)) {
                    if (!save.owns(item, v)) {
                        if (save.money < price) { toast("مصاريك ما بتكفي، خلّص مهمات"); return@button }
                        save.money -= price; save.buy(item, v)
                        money.text = "💵 ${save.money} ل.س"; b.text = title()
                    }
                    save.setWear(item, v); game.dress()
                }
                if (names == null) line.addView(b, LinearLayout.LayoutParams(px(40), px(40)).apply { setMargins(px(3), 0, px(3), 0) })
                else line.add(b)
            }
            list.add(line)
            if (item.key == "shirt" || item.key == "pants") {
                val seek = SeekBar(this)
                seek.max = 360
                seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, value: Int, user: Boolean) {
                        if (user) { save.setWear(item, Color.HSVToColor(floatArrayOf(value.toFloat(), 0.7f, 0.65f)) and 0xFFFFFF); game.dress() }
                    }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
                list.add(label("لون خاص فيك", 12))
                list.add(seek, px(280))
            }
        }
        put(ScrollView(this).apply { addView(list); background = shape(0x99000000.toInt()) }, Gravity.LEFT, px(350), -1)
    }

    private fun map(onBack: () -> Unit) {
        clear(onBack)
        game.paused = true
        put(SyriaMap(this, save) { i ->
            when {
                i > save.unlocked -> toast("🔒 خلّص مهمات ${GOVS[save.unlocked].name} أول")
                i == save.current -> play()
                else -> AlertDialog.Builder(this).setTitle("تسافر على ${GOVS[i].name}؟")
                    .setMessage("المَعلَم: ${GOVS[i].landmark}\nالمهمات المنجزة: ${save.done(i)}/3")
                    .setPositiveButton("🚌 اركب الباص") { _, _ -> travel(i) }
                    .setNegativeButton("إلغاء", null).show()
            }
        }, Gravity.FILL, -1, -1)
        put(button("‹ رجوع") { onBack() }, Gravity.TOP or Gravity.LEFT)
    }

    private fun travel(dest: Int) {
        clear { }
        val line = label("", 18)
        hud = Hud(this, game) { line.text = game.busText }
        put(hud!!, Gravity.FILL, -1, -1)
        put(line, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        put(label("🚌 الطريق إلى ${GOVS[dest].name}", 20, 0xFFE9C46A.toInt()), Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        put(button("تخطي ⏭") { gl.queueEvent { game.busTime = 99f } }, Gravity.TOP or Gravity.LEFT)
        gl.queueEvent { game.startBus(dest) }
    }

    // ---------- اللعب ----------
    private fun play() {
        clear { lobby() }
        game.mode = Mode.PLAY
        val money = label("", 18, 0xFFE9C46A.toInt())
        val goal = label("", 14)
        val views = arrayOf("خلف الظهر", "أول شخص", "وجه الشخصية", "من فوق")
        lateinit var act: Button
        lateinit var car: Button
        hud = Hud(this, game) {
            money.text = "💵 ${save.money} ل.س"
            val target = game.goal()
            val dist = if (target != null) "  (${Math.hypot((target[0] - game.player.x).toDouble(), (target[1] - game.player.z).toDouble()).toInt()} م)" else ""
            goal.text = "${GOVS[save.current].name} • ${save.done(save.current)}/3\n${game.objective()}$dist"
            car.visibility = if (game.driving || game.carNear()) View.VISIBLE else View.GONE
            car.text = if (game.driving) "انزل 🚶" else "اركب 🚗"
        }
        put(hud!!, Gravity.FILL, -1, -1)

        val info = column().apply { background = shape(0x88000000.toInt()); add(money, -1); add(goal, -1) }
        put(info, Gravity.TOP or Gravity.CENTER_HORIZONTAL, px(270))

        val top = row()
        top.add(button("☰") { lobby() })
        top.add(button("🗺") { map { play() } })
        lateinit var cam: Button
        cam = button("🎥 ${views[game.view]}") {
            game.view = (game.view + 1) % 4
            game.camPitch = if (game.view == 1) 0.15f else 0.25f
            cam.text = "🎥 ${views[game.view]}"
        }
        top.add(cam)
        put(top, Gravity.TOP or Gravity.LEFT)

        val actions = column()
        car = button("اركب 🚗") { gl.queueEvent { game.toggleCar() } }
        act = button("✋ تفاعل", 0xEEB8860B.toInt()) { gl.queueEvent { game.interact() } }
        val run = button(if (game.running) "🏃 ركض ✓" else "🏃 ركض") {}
        run.setOnClickListener { game.running = !game.running; run.text = if (game.running) "🏃 ركض ✓" else "🏃 ركض" }
        actions.add(car, px(130)); actions.add(run, px(130)); actions.add(act, px(130))
        put(actions, Gravity.BOTTOM or Gravity.RIGHT)
    }

    override fun dialog(name: String, text: String, done: () -> Unit) {
        game.paused = true
        runOnUiThread {
            if (game.mode != Mode.PLAY) return@runOnUiThread
            hud?.reset()
            if (save.voice && voiceReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "line")
            val box = column().apply { background = shape(0xEE0B1A14.toInt()); setPadding(px(16), px(10), px(16), px(10)) }
            box.isClickable = true
            box.add(label(name, 17, 0xFFE9C46A.toInt()))
            box.add(label(text, 16), -1)
            box.add(button("تمام ‹", 0xEEB8860B.toInt()) {
                layer.removeView(box)
                tts?.stop()
                gl.queueEvent { done(); game.paused = false }
            })
            put(box, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, px(460))
        }
    }

    override fun toast(text: String) = runOnUiThread { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }

    @Deprecated("Deprecated in Java")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() = back()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    override fun onResume() { super.onResume(); gl.onResume() }
    override fun onPause() { hud?.reset(); tts?.stop(); gl.onPause(); super.onPause() }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
}
