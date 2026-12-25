package com.sham.missions

import kotlin.math.*
import kotlin.random.Random

class Look(var skin: Int = 0xC68E6A, var shirt: Int = 0x2A6F97, var pants: Int = 0x1D3557, var shoes: Int = 0x1A1A1A,
           var hair: Int = 0x17100C, var outfit: Int = 0, var hat: Int = 0, val female: Boolean = false, val beard: Boolean = false)

class Person(var x: Float, var z: Float, var yaw: Float, val look: Look, val name: String) {
    var phase = 0f
    var walk = 0f
    val path = ArrayList<FloatArray>()
    var next = 0
}

class Car(var x: Float, var z: Float, var yaw: Float, val color: Int) {
    var speed = 0f
    var spin = 0f
}

interface GameUi {
    fun dialog(name: String, text: String, done: () -> Unit)
    fun toast(text: String)
}

enum class Mode { LOBBY, PLAY, BUS }

class Game(val save: Save) {
    lateinit var ui: GameUi
    @Volatile var mode = Mode.LOBBY
    @Volatile var paused = false
    @Volatile var joyX = 0f
    @Volatile var joyY = 0f
    @Volatile var running = false
    @Volatile var view = 0 // 0 خلفي، 1 أول شخص، 2 أمامي، 3 علوي
    var camYaw = PI.toFloat()
    var camPitch = 0.28f
    var zoom = 1f
    var lookIdle = 9f
    var time = 0f

    @Volatile var world = World(save.current)
    val player = Person(0f, 9f, PI.toFloat(), Look(), "سامر")
    @Volatile var people = listOf<Person>()
    @Volatile var traffic = listOf<Car>()
    var car = Car(-6f, 20.5f, PI.toFloat() / 2, 0xC1121F)
    @Volatile var driving = false

    /** 0 = روح لصاحب المهمة، 1 = الهدف، 2 = ارجع لصاحب المهمة */
    @Volatile var step = 0
    @Volatile var giver: Person? = null
    @Volatile var target: Person? = null

    var busTime = 0f
    private var busLine = -1
    @Volatile var busText = ""
    var onArrive: () -> Unit = {}

    init { dress(); load(save.current) }

    fun dress() {
        val w = WARDROBE.associate { it.key to save.wear(it) }
        player.look.apply {
            outfit = w.getValue("outfit"); hat = w.getValue("hat"); shirt = w.getValue("shirt")
            pants = w.getValue("pants"); shoes = w.getValue("shoes"); hair = w.getValue("hair"); skin = w.getValue("skin")
        }
    }

    fun load(g: Int) {
        save.current = g
        world = World(g)
        val r = Random(g + 5)
        val skins = intArrayOf(0xC68E6A, 0xE0AC87, 0xA97455)
        val cloth = intArrayOf(0x264653, 0x6D597A, 0x8D6A4F, 0x3A5A40, 0xB56576, 0x444444, 0xD9D9D9)
        fun look(i: Int) = Look(skins[r.nextInt(3)], cloth[r.nextInt(7)], cloth[r.nextInt(7)], 0x222222,
            if (r.nextBoolean()) 0x17100C else 0x3D2314, female = i % 3 == 1, beard = i % 3 == 2, hat = if (i % 7 == 3) 2 else 0)
        people = (0 until 14).map { i ->
            val s = 5.5f + (i % 3) * 2f
            val pts = listOf(floatArrayOf(-s, -s), floatArrayOf(s, -s), floatArrayOf(s, s), floatArrayOf(-s, s))
            val start = pts[i % 4]
            val nx = pts[(i + 1) % 4]
            val f = r.nextFloat()
            Person(start[0] + (nx[0] - start[0]) * f, start[1] + (nx[1] - start[1]) * f, 0f, look(i),
                if (i % 3 == 1) "صبية من ${GOVS[g].name}" else "زلمة من ${GOVS[g].name}").apply { path.addAll(pts); next = (i + 1) % 4 }
        }
        traffic = listOf(Car(0f, -23.5f, 0f, 0xF2C14E), Car(10f, 23.5f, 0f, 0xEEEEEE), Car(-23.5f, 0f, 0f, 0x1D3557))
        car = Car(-6f, 20.5f, PI.toFloat() / 2, 0xC1121F)
        driving = false
        player.x = 0f; player.z = 9f; player.yaw = PI.toFloat(); camYaw = PI.toFloat()
        setupMission()
    }

    fun mission(): Mission? = GOVS[save.current].missions.getOrNull(save.done(save.current))

    private fun setupMission() {
        step = 0
        target = null
        val m = mission()
        if (m == null) { giver = null; return }
        val spot = arrayOf(floatArrayOf(-7f, 8f), floatArrayOf(10f, 11f), floatArrayOf(7f, -12f))[m.kind]
        giver = Person(spot[0], spot[1], 0f, Look(shirt = 0x6A4C93, pants = 0x2B2B2B, beard = m.kind == 2, female = isFemale(m.giver)), m.giver)
    }

    private fun targetSpot(kind: Int) = when (kind) {
        0 -> floatArrayOf(13f, 2f)
        1 -> floatArrayOf(-13f, -12f)
        else -> floatArrayOf(22f, -15f)
    }

    /** إحداثيات الهدف الحالي للأسهم والخريطة */
    fun goal(): FloatArray? {
        val m = mission() ?: return null
        val g = giver ?: return null
        return if (step == 1) targetSpot(m.kind) else floatArrayOf(g.x, g.z)
    }

    fun objective(): String {
        val m = mission() ?: return "خلصت مهمات ${GOVS[save.current].name} ✅ افتح الخريطة واركب الباص"
        return when {
            step == 0 -> "روح احكي مع ${m.giver}"
            step == 2 -> "ارجع لعند ${m.giver}"
            m.kind == 0 -> "دوّر على ${m.target}"
            m.kind == 1 -> "جيب: ${m.target}"
            else -> "سوق السيارة الحمرا إلى: ${m.target}"
        }
    }

    private fun near(x: Float, z: Float, d: Float) = hypot(player.x - x, player.z - z) < d

    fun carNear() = !driving && near(car.x, car.z, 3.5f)

    fun toggleCar() {
        if (driving) {
            if (abs(car.speed) > 3f) { ui.toast("خفّف السرعة أول"); return }
            for (side in intArrayOf(1, -1)) {
                val x = car.x + cos(car.yaw) * 2f * side
                val z = car.z - sin(car.yaw) * 2f * side
                if (free(x, z, 0.35f)) { player.x = x; player.z = z; driving = false; car.speed = 0f; return }
            }
            ui.toast("ما في مجال تنزل هون")
        } else if (carNear()) driving = true
    }

    /** وقفة اللوبي وسط الساحة */
    fun rest() {
        driving = false; car.speed = 0f
        player.x = 0f; player.z = 9f; player.yaw = PI.toFloat(); camYaw = PI.toFloat(); camPitch = 0.28f
    }

    fun interact() {
        if (paused) return
        val m = mission()
        val g = giver
        if (m != null && g != null) {
            if (step != 1 && near(g.x, g.z, 3f) && !driving) {
                if (step == 0) ui.dialog(g.name, m.ask) {
                    step = 1
                    if (m.kind == 0) {
                        val p = targetSpot(0)
                        target = Person(p[0], p[1], -PI.toFloat() / 2, Look(shirt = 0x2D6A4F, pants = 0x6D597A, beard = true, female = isFemale(m.target)), m.target)
                    }
                } else finish(g.name)
                return
            }
            val p = targetSpot(m.kind)
            if (step == 1 && near(p[0], p[1], if (m.kind == 2) 5f else 3f)) {
                when (m.kind) {
                    0 -> ui.dialog(m.target, "أهلين! وصلني الخبر. ارجع قول لـ${m.giver} إني ناطرهم.") { step = 2 }
                    1 -> { step = 2; ui.toast("أخدت: ${m.target}") }
                    else -> if (driving) ui.dialog(m.target, "يسلمو إيديك، وصلت الأمانة.") { step = 2 }
                            else ui.toast("لازم توصل بالسيارة")
                }
                return
            }
        }
        val p = people.minByOrNull { hypot(player.x - it.x, player.z - it.z) }
        if (p != null && near(p.x, p.z, 3f)) ui.dialog(p.name, CHAT.random()) {} else ui.toast("ما في حدا قريب")
    }

    private fun finish(name: String) {
        val g = save.current
        val n = save.done(g)
        val reward = 100 + g * 25 + n * 50
        val last = n == 2
        val text = if (last) "عفاك! هي قطعة الخريطة رقم ${g + 1}، ومعها $reward ليرة." else "عفاك يا بطل! خود $reward ليرة."
        ui.dialog(name, text) {
            save.money += reward
            save.setDone(g, n + 1)
            if (last && g < GOVS.lastIndex && save.unlocked == g) {
                save.unlocked = g + 1
                ui.toast("انفتحت محافظة ${GOVS[g + 1].name}! افتح الخريطة")
            } else if (last && g == GOVS.lastIndex) ui.toast("خلصت القصة! جمعت خريطة جدّك كاملة 🎉")
            setupMission()
        }
    }

    fun startBus(dest: Int) {
        load(dest)
        busTime = 0f; busLine = -1; busText = ""; camYaw = 0f; camPitch = 0.15f; view = 0
        mode = Mode.BUS
    }

    private fun free(x: Float, z: Float, pad: Float) = abs(x) < 45f && abs(z) < 45f && world.blocks.none { it.hit(x, z, pad) }

    private fun turn(from: Float, to: Float, k: Float): Float {
        var d = to - from
        while (d > PI) d -= 2 * PI.toFloat()
        while (d < -PI) d += 2 * PI.toFloat()
        return from + d * k.coerceAtMost(1f)
    }

    fun update(dt: Float) {
        time += dt
        lookIdle += dt
        if (mode == Mode.BUS) {
            busTime += dt
            val lines = listOf("السائق: يلا يا جماعة، عالبركة!", "الراكب: أول مرة بتروح على ${GOVS[save.current].name}؟",
                "الختيارة: خود سندويشة زعتر يا ابني.", "السائق: قرّبنا، جهّزوا حالكم.")
            val i = (busTime / 5).toInt()
            if (i != busLine && i < lines.size) { busLine = i; busText = lines[i] }
            if (busTime > 21f) { mode = Mode.PLAY; camYaw = PI.toFloat(); camPitch = 0.28f; onArrive() }
            return
        }
        if (mode != Mode.PLAY || paused) { player.walk = 0f; return }
        if (driving) drive(dt) else walk(dt)
        for (p in people) {
            val t = p.path[p.next]
            val dx = t[0] - p.x
            val dz = t[1] - p.z
            val d = hypot(dx, dz)
            if (d < 0.3f) { p.next = (p.next + 1) % p.path.size; continue }
            if (near(p.x, p.z, 1.1f)) { p.walk = 0f; continue }
            p.yaw = turn(p.yaw, atan2(dx, dz), dt * 6)
            p.x += dx / d * 1.1f * dt; p.z += dz / d * 1.1f * dt
            p.walk = 0.8f; p.phase += dt * 5.5f
        }
        for (c in traffic) traffic(c, dt)
    }

    private fun traffic(c: Car, dt: Float) {
        // حلقة سير على الشارع المربع
        val l = 23.2f
        val onTop = c.z <= -l + 0.6f && c.x < l - 0.3f
        val onRight = c.x >= l - 0.6f && c.z < l - 0.3f
        val onBottom = c.z >= l - 0.6f && c.x > -l + 0.3f
        val tx: Float
        val tz: Float
        when {
            onTop -> { tx = l; tz = -l }
            onRight -> { tx = l; tz = l }
            onBottom -> { tx = -l; tz = l }
            else -> { tx = -l; tz = -l }
        }
        val dx = tx - c.x
        val dz = tz - c.z
        val d = hypot(dx, dz).coerceAtLeast(0.01f)
        val blocked = hypot(player.x - (c.x + dx / d * 3), player.z - (c.z + dz / d * 3)) < 2.5f
        c.speed = if (blocked) 0f else 6f
        val s = min(c.speed * dt, d)
        c.x += dx / d * s; c.z += dz / d * s
        c.yaw = turn(c.yaw, atan2(dx, dz), dt * 8)
        c.spin += s * 140f
    }

    private fun walk(dt: Float) {
        val mag = hypot(joyX, joyY).coerceAtMost(1f)
        if (mag < 0.1f) { player.walk = 0f; return }
        val viewYaw = if (view == 2) camYaw + PI.toFloat() else camYaw
        val dx = sin(viewYaw) * -joyY - cos(viewYaw) * joyX
        val dz = cos(viewYaw) * -joyY + sin(viewYaw) * joyX
        val speed = if (running) 6f else 2.6f
        val heading = atan2(dx, dz)
        player.yaw = turn(player.yaw, heading, dt * 10)
        val nx = player.x + sin(heading) * speed * mag * dt
        val nz = player.z + cos(heading) * speed * mag * dt
        if (free(nx, player.z, 0.3f)) player.x = nx
        if (free(player.x, nz, 0.3f)) player.z = nz
        player.walk = if (running) 1.3f else mag
        player.phase += dt * if (running) 11f else 7f * mag
    }

    private fun drive(dt: Float) {
        car.speed += -joyY * 9f * dt
        car.speed *= 1f - dt * if (abs(joyY) < 0.1f) 1.4f else 0.25f
        car.speed = car.speed.coerceIn(-5f, if (running) 18f else 11f)
        car.yaw -= joyX * dt * 1.9f * (car.speed / 7f).coerceIn(-1f, 1f)
        val nx = car.x + sin(car.yaw) * car.speed * dt
        val nz = car.z + cos(car.yaw) * car.speed * dt
        val hitCar = traffic.any { hypot(it.x - nx, it.z - nz) < 2.6f && hypot(it.x - nx, it.z - nz) < hypot(it.x - car.x, it.z - car.z) }
        if (free(nx, nz, 1.2f) && !hitCar) { car.x = nx; car.z = nz } else car.speed *= -0.25f
        car.spin += car.speed * dt * 140f
        player.x = car.x; player.z = car.z; player.yaw = car.yaw
        if (lookIdle > 1.5f && view != 2) camYaw = turn(camYaw, car.yaw, dt * 3)
    }

    /** يعيد: موقع العين ثم النقطة المنظور إليها */
    fun camera(): FloatArray {
        if (mode == Mode.LOBBY) {
            val a = player.yaw + sin(time * 0.3f) * 0.35f + camYaw - PI.toFloat()
            val x = player.x + sin(a) * 3.2f
            val z = player.z + cos(a) * 3.2f
            // الشخصية على يمين الشاشة
            val ox = -cos(a) * 0.9f
            val oz = sin(a) * 0.9f
            return floatArrayOf(x + ox, 1.5f, z + oz, player.x + ox, 1.05f, player.z + oz)
        }
        if (mode == Mode.BUS) {
            val d = 2.6f
            return floatArrayOf(0.25f, 2.25f, -d, 0.25f + sin(camYaw) * 3, 1.5f - camPitch, -d + cos(camYaw) * 3)
        }
        val h = if (driving) 1.3f else 1.5f
        if (view == 1) {
            val ey = if (driving) 1.55f else 1.68f + sin(player.phase * 2) * 0.025f * player.walk
            val x = player.x + sin(camYaw) * 0.12f
            val z = player.z + cos(camYaw) * 0.12f
            val c = cos(camPitch)
            return floatArrayOf(x, ey, z, x + sin(camYaw) * c, ey - sin(camPitch), z + cos(camYaw) * c)
        }
        val pitch = if (view == 3) 1.25f else camPitch.coerceAtLeast(-0.05f)
        val dist = zoom * when { view == 2 -> 2.3f; view == 3 -> 18f; driving -> 7.5f; else -> 4.2f }
        val dir = if (view == 2) 1f else -1f
        var k = 0.15f
        // لا تخترق الكاميرا الجدران
        while (k < 1f && view != 3) {
            val x = player.x + sin(camYaw) * dir * dist * (k + 0.1f)
            val z = player.z + cos(camYaw) * dir * dist * (k + 0.1f)
            if (world.blocks.any { it.x1 - it.x0 > 1.5f && it.hit(x, z, 0.2f) }) break
            k += 0.1f
        }
        val d = dist * k.coerceAtMost(1f) * cos(pitch)
        return floatArrayOf(player.x + sin(camYaw) * dir * d, h + sin(pitch) * dist * k.coerceAtMost(1f) + 0.15f,
            player.z + cos(camYaw) * dir * d, player.x, h, player.z)
    }

    fun draw(pen: Pen) {
        if (mode == Mode.BUS) { bus(pen); return }
        for (p in people) human(pen, p)
        giver?.let { human(pen, it); if (step != 1) marker(pen, it.x, it.z, 2.4f) }
        target?.let { human(pen, it) }
        mission()?.let {
            if (step == 1) {
                val s = targetSpot(it.kind)
                if (it.kind == 1) pen.origin(s[0], 0f, s[1], time * 60).box(0f, 0.3f, 0f, 0.45f, 0.45f, 0.45f, 0xE9C46A, METAL)
                marker(pen, s[0], s[1], if (it.kind == 0) 2.4f else 1.6f)
            }
        }
        for (c in traffic) car(pen, c)
        car(pen, car)
        if (driving) return
        if (view == 1 && mode == Mode.PLAY) hands(pen) else human(pen, player)
    }

    private fun marker(pen: Pen, x: Float, z: Float, y: Float) {
        pen.origin(x, y + sin(time * 3) * 0.15f, z, time * 90).part(CONE, 0f, 0f, 0f, 0.4f, -0.6f, 0.4f, 0xFFD000, GLOW)
    }

    private fun hands(pen: Pen) {
        val l = player.look
        val bob = sin(player.phase) * 0.04f * player.walk
        val c = camera()
        pen.origin(c[0], c[1], c[2], Math.toDegrees(camYaw.toDouble()).toFloat()).at(0f, 0f, 0f, rx = Math.toDegrees(camPitch.toDouble()).toFloat()) {
            for (s in intArrayOf(-1, 1)) {
                pen.at(s * 0.24f, -0.29f + bob * s, 0.36f, rx = -12f, ry = -s * 9f) {
                    pen.part(TUBE, 0f, 0f, 0f, 0.085f, 0.3f, 0.085f, if (l.outfit == 1) 0x1B1B2F else l.shirt, CLOTH, rx = 90f)
                    pen.part(BALL, 0f, 0f, 0.18f, 0.08f, 0.05f, 0.11f, l.skin, SKIN)
                    for (f in -1..2) pen.part(BALL, f * 0.018f, -0.005f, 0.245f, 0.017f, 0.018f, 0.07f, l.skin, SKIN)
                }
            }
        }
    }

    private fun human(pen: Pen, p: Person, sit: Boolean = false, y: Float = 0f) {
        val l = p.look
        val top = if (l.outfit == 1) 0x1B1B2F else l.shirt
        val bottom = if (l.outfit == 1) 0x1B1B2F else l.pants
        val wide = if (l.outfit == 2) 1.5f else 1f
        val a = p.walk.coerceAtMost(1.3f)
        val bob = if (sit) -0.4f else abs(cos(p.phase)) * 0.04f * a
        val breath = sin(time * 2 + p.x) * 0.006f
        // تفاصيل الوجه للقريبين فقط (للأداء)
        val detail = mode != Mode.PLAY || hypot(p.x - player.x, p.z - player.z) < 10f
        pen.origin(p.x, y + bob, p.z, Math.toDegrees(p.yaw.toDouble()).toFloat()).at(0f, 0f, 0f) {
            for (s in intArrayOf(-1, 1)) {
                val swing = sin(p.phase) * s
                // الرِّجل: فخذ وركبة وساق وقدم
                pen.at(s * 0.1f, 0.94f, 0f, rx = if (sit) -88f else swing * 34f * a) {
                    pen.part(TUBE, 0f, -0.21f, 0f, 0.15f * wide, 0.44f, 0.16f * wide, bottom, CLOTH)
                    pen.at(0f, -0.44f, 0f, rx = if (sit) 88f else max(0f, cos(p.phase) * s) * 55f * a) {
                        pen.part(BALL, 0f, 0f, 0f, 0.13f, 0.13f, 0.13f, bottom, CLOTH)
                        pen.part(TUBE, 0f, -0.21f, 0f, 0.115f, 0.42f, 0.12f, bottom, CLOTH)
                        pen.part(BALL, 0f, -0.45f, 0.06f, 0.13f, 0.1f, 0.27f, l.shoes, METAL)
                    }
                }
                // الذراع
                pen.at(s * 0.235f, 1.43f, 0f, rx = if (sit) -25f else -swing * 30f * a, rz = s * 6f) {
                    pen.part(BALL, 0f, 0f, 0f, 0.13f, 0.13f, 0.13f, top, CLOTH)
                    pen.part(TUBE, 0f, -0.14f, 0f, 0.095f, 0.3f, 0.1f, top, CLOTH)
                    pen.at(0f, -0.29f, 0f, rx = if (sit) -55f else -12f - max(0f, -swing) * 35f * a) {
                        pen.part(BALL, 0f, 0f, 0f, 0.09f, 0.09f, 0.09f, top, CLOTH)
                        pen.part(TUBE, 0f, -0.13f, 0f, 0.075f, 0.26f, 0.075f, l.skin, SKIN)
                        pen.part(BALL, 0f, -0.3f, 0f, 0.065f, 0.11f, 0.085f, l.skin, SKIN)
                    }
                }
            }
            pen.part(BALL, 0f, 0.98f, 0f, 0.34f * wide, 0.22f, 0.23f * wide, bottom, CLOTH)
            pen.part(TUBE, 0f, 1.14f, 0f, 0.31f, 0.32f, 0.2f, top, CLOTH)
            pen.part(BALL, 0f, 1.33f + breath, 0f, 0.44f, 0.34f, 0.25f, top, CLOTH)
            if (l.outfit == 1) {
                pen.box(0f, 1.3f, 0.122f, 0.1f, 0.24f, 0.012f, 0xFFFFFF, CLOTH)
                pen.box(0f, 1.27f, 0.132f, 0.035f, 0.2f, 0.008f, 0x9B2226, CLOTH)
            }
            if (l.outfit == 2) pen.part(TUBE, 0f, 1.03f, 0f, 0.35f, 0.09f, 0.24f, 0x9B2226, CLOTH)
            pen.part(TUBE, 0f, 1.52f, 0f, 0.095f, 0.11f, 0.095f, l.skin, SKIN)
            // الرأس والوجه
            pen.at(0f, 1.68f, 0f, ry = sin(time * 0.6f + p.z) * 7f * (1f - a).coerceAtLeast(0f)) {
                pen.part(BALL, 0f, 0f, 0f, 0.225f, 0.27f, 0.235f, l.skin, SKIN)
                pen.part(BALL, 0f, -0.075f, 0.022f, 0.17f, 0.12f, 0.18f, l.skin, SKIN)
                val blink = if ((time + p.x * 3) % 4f < 0.12f) 0.15f else 1f
                if (detail) for (s in intArrayOf(-1, 1)) {
                    pen.part(BALL, s * 0.045f, 0.015f, 0.106f, 0.038f, 0.022f * blink, 0.022f, 0xF4F1EA)
                    pen.part(BALL, s * 0.045f, 0.015f, 0.117f, 0.018f, 0.018f * blink, 0.008f, 0x2E1B0F, METAL)
                    pen.box(s * 0.047f, 0.048f, 0.11f, 0.05f, 0.01f, 0.012f, l.hair)
                    pen.part(BALL, s * 0.113f, 0f, 0f, 0.03f, 0.065f, 0.045f, l.skin, SKIN)
                }
                pen.part(CONE, 0f, -0.01f, 0.12f, 0.035f, 0.07f, 0.045f, l.skin, SKIN, rx = -12f)
                pen.part(BALL, 0f, -0.066f, 0.108f, 0.064f, 0.016f, 0.02f, 0x9C4A45, SKIN)
                if (l.female) { // حجاب
                    pen.part(BALL, 0f, 0.035f, -0.03f, 0.275f, 0.29f, 0.26f, l.pants, CLOTH)
                    pen.part(BALL, 0f, -0.14f, -0.035f, 0.27f, 0.22f, 0.2f, l.pants, CLOTH)
                } else {
                    pen.part(BALL, 0f, 0.058f, -0.022f, 0.245f, 0.2f, 0.245f, l.hair, CLOTH)
                    if (l.beard) pen.part(BALL, 0f, -0.1f, 0.045f, 0.165f, 0.09f, 0.14f, l.hair, CLOTH)
                }
                if (l.hat == 1) pen.part(TUBE, 0f, 0.18f, -0.01f, 0.17f, 0.13f, 0.17f, 0xA4161A, CLOTH)
                if (l.hat == 2) {
                    pen.part(BALL, 0f, 0.085f, -0.02f, 0.27f, 0.18f, 0.265f, 0xEDEDE9, CLOTH)
                    pen.part(TUBE, 0f, 0.11f, -0.02f, 0.255f, 0.03f, 0.25f, 0x111111, CLOTH)
                }
            }
        }
    }

    private fun car(pen: Pen, c: Car) {
        pen.origin(c.x, 0f, c.z, Math.toDegrees(c.yaw.toDouble()).toFloat()).at(0f, 0f, 0f) {
            val fp = driving && view == 1 && c === car
            pen.box(0f, 0.62f, 0f, 1.8f, 0.5f, 3.9f, c.color, METAL)
            if (!fp) {
                pen.box(0f, 1.1f, -0.25f, 1.62f, 0.55f, 2f, 0x16222E, GLASS)
                pen.box(0f, 1.42f, -0.3f, 1.66f, 0.1f, 1.8f, c.color, METAL)
            } else pen.part(TUBE, 0.35f, 1.15f, 0.55f, 0.4f, 0.04f, 0.4f, 0x111111, PLAIN, rx = 70f)
            for (s in intArrayOf(-1, 1)) {
                for (f in intArrayOf(-1, 1)) pen.at(s * 0.9f, 0.38f, f * 1.3f, rx = c.spin % 360f) {
                    pen.part(TUBE, 0f, 0f, 0f, 0.74f, 0.28f, 0.74f, 0x151515, PLAIN, rz = 90f)
                    pen.box(s * 0.15f, 0f, 0f, 0.02f, 0.4f, 0.09f, 0xC8C8C8, METAL)
                }
                pen.part(BALL, s * 0.6f, 0.68f, 1.95f, 0.32f, 0.2f, 0.08f, 0xFFF3C4, GLOW)
                pen.box(s * 0.62f, 0.68f, -1.96f, 0.3f, 0.14f, 0.04f, 0xD00000, GLOW)
            }
        }
    }

    private fun bus(pen: Pen) {
        val shake = sin(time * 17) * 0.006f
        pen.origin(0f, shake, 0f).at(0f, 0f, 0f) {
            pen.box(0f, 0.55f, 0f, 3.2f, 0.1f, 11f, 0x3A3A3A, ASPHALT)
            pen.box(0f, 3.25f, 0f, 3.2f, 0.1f, 11f, 0xE8E4D8)
            for (s in intArrayOf(-1, 1)) {
                pen.box(s * 1.6f, 1.1f, 0f, 0.08f, 1.1f, 11f, 0x1F6F8B, METAL)
                for (i in -3..3) pen.box(s * 1.6f, 2.4f, i * 1.7f, 0.1f, 1.6f, 0.14f, 0x1F6F8B, METAL)
                pen.box(s * 0.7f, 3.18f, 0f, 0.12f, 0.04f, 10f, 0xFFF1CC, GLOW)
            }
            pen.box(0f, 1.25f, 5.45f, 3.2f, 1.3f, 0.1f, 0x1F6F8B, METAL)
        }
        for (row in -1..3) for (x in floatArrayOf(-1.1f, -0.55f, 0.55f, 1.1f)) {
            val z = row * 1.2f - 0.5f
            pen.origin(x, shake, z).box(0f, 1.15f, -0.25f, 0.5f, 0.9f, 0.12f, 0x6D2E46, CLOTH)
            pen.box(0f, 0.95f, 0.05f, 0.5f, 0.12f, 0.5f, 0x6D2E46, CLOTH)
        }
        val me = Person(0.55f, -0.55f, 0f, player.look, "")
        human(pen, me, true, 0.6f + shake)
        people.take(8).forEachIndexed { i, p ->
            val q = Person(if (i % 2 == 0) -1.1f else -0.55f, (i / 2) * 1.2f - 0.55f, 0f, p.look, "")
            human(pen, q, true, 0.6f + shake)
        }
        human(pen, Person(0.8f, 4.3f, 0f, Look(beard = true, shirt = 0x444444), ""), true, 0.6f + shake)
        // المناظر المتحركة بالخارج
        pen.origin(0f, 0f, 0f).box(0f, -0.3f, 0f, 200f, 0.2f, 200f, 0xB29A74, SOIL)
        pen.box(0f, -0.18f, 0f, 8f, 0.05f, 200f, 0x333338, ASPHALT)
        for (i in 0 until 24) {
            val z = ((i * 7f - busTime * 14f) % 168f + 168f) % 168f - 60f
            val side = if (i % 2 == 0) -1f else 1f
            pen.part(CONE, side * (7f + i % 5), 2f, z, 1.4f, 4.4f, 1.4f, 0x2F5D3A, LEAF)
            if (i % 3 == 0) pen.part(BALL, side * 30f, 0f, z, 22f, 9f + i % 7, 26f, 0x9C8466, SOIL)
        }
    }
}
