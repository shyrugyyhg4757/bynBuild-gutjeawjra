package com.sham.missions

import kotlin.math.*
import kotlin.random.Random

class Obj(val mesh: Int, val m: FloatArray, val color: Int, val mat: Int, val r: Float)
class Block(val x0: Float, val z0: Float, val x1: Float, val z1: Float) {
    fun hit(x: Float, z: Float, pad: Float) = x > x0 - pad && x < x1 + pad && z > z0 - pad && z < z1 + pad
}

/** يبني مدينة المحافظة إجرائيًا: ساحة وبحرة وطرق وبيوت ومَعلَم */
class World(val gov: Int) {
    val objs = ArrayList<Obj>()
    val blocks = ArrayList<Block>()
    private val rnd = Random(gov * 977 + 13)
    private val pen = Pen { mesh, m, color, mat ->
        val sx = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
        val sy = sqrt(m[4] * m[4] + m[5] * m[5] + m[6] * m[6])
        val sz = sqrt(m[8] * m[8] + m[9] * m[9] + m[10] * m[10])
        objs.add(Obj(mesh, m.copyOf(), color, mat, maxOf(sx, sy, sz)))
    }

    private fun solid(x: Float, z: Float, w: Float, d: Float) = blocks.add(Block(x - w / 2, z - d / 2, x + w / 2, z + d / 2))
    private fun box(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, c: Int, mat: Int = PLAIN) =
        pen.box(x, y, z, w, h, d, c, mat)

    init {
        pen.origin(0f, 0f, 0f)
        val ground = when (gov) { 12 -> 0xC9A84E; 9, 2 -> 0x7A8450; 4 -> 0x6B5F52; else -> 0xB29A74 }
        box(0f, -0.55f, 0f, 260f, 1f, 260f, ground, SOIL)
        box(0f, -0.02f, 0f, 37f, 0.08f, 37f, 0xC9B99A, TILES)
        for (s in intArrayOf(-1, 1)) {
            box(0f, 0f, 22f * s, 51f, 0.06f, 7f, 0x3A3A3E, ASPHALT)
            box(22f * s, 0f, 0f, 7f, 0.07f, 37f, 0x3A3A3E, ASPHALT)
            var t = -20f
            while (t <= 20f) {
                box(t, 0.05f, 22f * s, 2f, 0.02f, 0.18f, 0xE8E4D0)
                box(22f * s, 0.05f, t, 0.18f, 0.02f, 2f, 0xE8E4D0)
                t += 5f
            }
        }
        fountain()
        houses()
        for (i in 0 until 16) {
            val a = i * PI.toFloat() / 8 + 0.2f
            tree(cos(a) * 16f, sin(a) * 16f, i % 4 == 0)
        }
        for (x in intArrayOf(-18, -6, 6, 18)) for (z in intArrayOf(-18, 18)) lamp(x.toFloat(), z.toFloat())
        stall(-12f, -6f, 0x9B2226); stall(12f, -6f, 0x2D6A4F); stall(-12f, 6f, 0xE9C46A)
        landmark()
    }

    private fun fountain() {
        for (s in intArrayOf(-1, 1)) {
            box(0f, 0.3f, 3.2f * s, 6.8f, 0.6f, 0.4f, 0xE7DCC3, ABLAQ)
            box(3.2f * s, 0.3f, 0f, 0.4f, 0.6f, 6f, 0xE7DCC3, ABLAQ)
        }
        box(0f, 0.3f, 0f, 6f, 0.1f, 6f, 0x2A9DBF, POOL)
        pen.part(TUBE, 0f, 0.8f, 0f, 0.5f, 1.3f, 0.5f, 0xE7DCC3)
        pen.part(TUBE, 0f, 1.45f, 0f, 1.6f, 0.2f, 1.6f, 0xE7DCC3)
        solid(0f, 0f, 6.8f, 6.8f)
    }

    private fun houses() {
        val colors = if (gov == 4) intArrayOf(0x3F3D3C, 0x4A4744) else intArrayOf(0xD8C3A0, 0xC9AD86, 0xE6D8BD, 0xBFA58A)
        var t = -33f
        while (t <= 33f) {
            for (side in 0..3) {
                if (side == 0 && abs(t) < 20f) continue // مكان المعلم شمالًا
                if (side == 1 && gov in 7..8) continue // البحر جنوبًا
                val w = 5f + rnd.nextFloat()
                val h = 4f + rnd.nextInt(4) * 1.7f
                val x = if (side < 2) t else if (side == 2) -31f else 31f
                val z = if (side == 0) -31f else if (side == 1) 31f else t
                if (side >= 2 && abs(t) > 27f) continue
                val c = colors[rnd.nextInt(colors.size)]
                box(x, h / 2, z, w, h, w, c, HOUSE)
                box(x, h + 0.15f, z, w + 0.3f, 0.3f, w + 0.3f, 0x8C6E54)
                pen.part(TUBE, x + 1f, h + 0.7f, z, 1f, 0.9f, 1f, 0xB83227, METAL)
                solid(x, z, w, w)
            }
            t += 7f
        }
    }

    private fun tree(x: Float, z: Float, cypress: Boolean) {
        pen.part(TUBE, x, 1f, z, 0.3f, 2f, 0.3f, 0x6B4A2B)
        if (cypress) pen.part(CONE, x, 3.4f, z, 1.3f, 4f, 1.3f, 0x24543A, LEAF)
        else for (i in 0..3) pen.part(BALL, x + rnd.nextFloat() - 0.5f, 2.4f + rnd.nextFloat() * 0.8f, z + rnd.nextFloat() - 0.5f,
            1.6f, 1.4f, 1.6f, if (gov == 9) 0x6A7F4F else 0x3E7D3A, LEAF)
        solid(x, z, 0.4f, 0.4f)
    }

    private fun lamp(x: Float, z: Float) {
        pen.part(TUBE, x, 1.7f, z, 0.14f, 3.4f, 0.14f, 0x222222, METAL)
        pen.part(BALL, x, 3.5f, z, 0.45f, 0.45f, 0.45f, 0xFFD58A, GLOW)
        solid(x, z, 0.2f, 0.2f)
    }

    private fun stall(x: Float, z: Float, c: Int) {
        box(x, 0.5f, z, 2.6f, 1f, 1.2f, 0x8B5E34)
        for (i in -1..1 step 2) box(x + i * 1.2f, 1.5f, z - 0.5f, 0.1f, 2f, 0.1f, 0x5A3A22)
        pen.part(CUBE, x, 2.55f, z, 3f, 0.08f, 1.9f, c, CLOTH, rx = 14f)
        for (i in 0..9) pen.part(BALL, x - 1.1f + i * 0.24f, 1.1f, z + rnd.nextFloat() * 0.6f - 0.3f, 0.22f, 0.22f, 0.22f,
            if (i % 2 == 0) 0xF4A017 else 0xC0392B)
        solid(x, z, 2.6f, 1.2f)
    }

    private fun dome(x: Float, y: Float, z: Float, s: Float, c: Int) {
        pen.part(BALL, x, y, z, s, s * 0.8f, s, c, METAL)
        pen.part(CONE, x, y + s * 0.55f, z, s * 0.08f, s * 0.35f, s * 0.08f, 0xE9C46A, METAL)
    }

    private fun minaret(x: Float, z: Float, h: Float) {
        box(x, h / 2, z, 2f, h, 2f, 0xD9CBA8, ABLAQ)
        pen.part(TUBE, x, h + 0.2f, z, 3f, 0.4f, 3f, 0xBFA98A)
        pen.part(TUBE, x, h + 1.4f, z, 1.4f, 2.2f, 1.4f, 0xD9CBA8)
        pen.part(CONE, x, h + 3.8f, z, 1.6f, 2.8f, 1.6f, 0x3F6F63, METAL)
        pen.part(BALL, x, h + 1.4f, z + 0.72f, 0.4f, 0.8f, 0.1f, 0x7CFFB2, GLOW)
        solid(x, z, 2f, 2f)
    }

    private fun wheel(x: Float, z: Float) {
        for (i in 0 until 24) {
            val a = i * 15f
            pen.at(x, 5f, z, rz = a) {
                pen.box(0f, 4.6f, 0f, 1.25f, 0.3f, 1f, 0x6B4A2B)
                pen.box(0f, 2.3f, 0f, 0.14f, 4.6f, 0.2f, 0x8B5E34)
            }
        }
        box(x, 2.5f, z - 1f, 2.5f, 5f, 1f, 0xB8A080, ABLAQ)
        solid(x, z, 10f, 2f)
    }

    private fun landmark() {
        val z = -38f
        when (gov) {
            0 -> { // الجامع الأموي وقاسيون
                box(0f, 4f, z, 26f, 8f, 9f, 0xE3D3AE, ABLAQ); solid(0f, z, 26f, 9f)
                box(0f, 9f, z, 9f, 3f, 9.6f, 0xD9C59A, HOUSE)
                dome(0f, 11.5f, z, 7f, 0x8A9A9E)
                minaret(-15f, z + 3, 13f); minaret(15f, z + 3, 13f); minaret(9f, z - 6, 17f)
                for (i in -5..5) pen.part(BALL, i * 2.3f, 1.6f, z + 4.55f, 1.4f, 2.8f, 0.15f, 0x4A3423)
                for (i in 0..5) pen.part(CONE, -90f + i * 36f, 14f, -115f - (i % 2) * 8, 70f, 30f + (i % 3) * 5, 40f, 0x8B765C, SOIL)
                for (i in 0..50) pen.part(BALL, rnd.nextFloat() * 160 - 80, 2f + rnd.nextFloat() * 9, -93f, 0.5f, 0.5f, 0.5f, 0xFFC76B, GLOW)
            }
            10 -> { // قلعة حلب
                pen.part(CONE, 0f, 5f, z - 14, 44f, 20f, 30f, 0x9C8466, SOIL)
                box(0f, 10f, z - 14, 18f, 6f, 10f, 0xC9AD86, HOUSE)
                for (i in -1..1) box(i * 10f, 11f, z - 10, 4f, 9f, 4f, 0xBFA27A, ABLAQ)
                box(0f, 3f, z + 2, 6f, 6f, 4f, 0xC9AD86, ABLAQ); solid(0f, z - 10, 40f, 22f)
            }
            5 -> { // ساعة حمص وأعمدة تدمر
                box(0f, 6f, z, 3f, 12f, 3f, 0x2F2C2A, ABLAQ); solid(0f, z, 3f, 3f)
                pen.part(TUBE, 0f, 10f, z + 1.55f, 2f, 0.1f, 2f, 0xFFF4D6, GLOW, rx = 90f)
                for (i in -6..6) if (abs(i) > 1) {
                    pen.part(TUBE, i * 3f, 3f, z - 2, 0.9f, 6f, 0.9f, 0xD6B98C)
                    box(i * 3f, 6.2f, z - 2, 1.5f, 0.5f, 1.5f, 0xC7A675)
                    solid(i * 3f, z - 2, 1f, 1f)
                }
            }
            6 -> { wheel(-7f, z); wheel(8f, z); box(0f, 0.04f, z + 3, 40f, 0.05f, 6f, 0x2A7F8F, SEA) }
            3 -> { for (row in 0..6) for (i in -10..10) { // مدرج بصرى
                val a = i * 0.14f
                pen.part(CUBE, sin(a) * (10f + row * 1.4f), 0.4f + row * 0.7f, -30f - cos(a) * (2f + row * 1.4f),
                    1.7f + row * 0.2f, 0.8f, 1.4f, 0x55504B, ABLAQ, ry = -i * 8f)
            }
                solid(0f, -40f, 34f, 16f)
            }
            13 -> { // الجسر المعلق
                box(0f, 0.04f, z - 4, 80f, 0.05f, 12f, 0x2A6F7F, SEA)
                box(0f, 2.5f, z - 4, 36f, 0.4f, 3f, 0x8D99AE, METAL)
                for (s in intArrayOf(-1, 1)) {
                    box(s * 10f, 6f, z - 4, 1f, 12f, 1f, 0xB0B7C3, METAL)
                    for (i in -8..8) box(s * 10f + i, 3f + abs(i) * 1.05f, z - 4, 1.1f, 0.15f, 0.15f, 0x555555, METAL)
                }
                solid(0f, z - 4, 40f, 12f)
            }
            11 -> {
                for (s in intArrayOf(-1, 1)) { box(s * 7f, 4f, z, 8f, 8f, 3f, 0xC99A6B, HOUSE); solid(s * 7f, z, 8f, 3f) }
                box(0f, 7f, z, 6f, 2f, 3f, 0xC99A6B, ABLAQ)
                box(0f, 0.04f, z - 10, 90f, 0.05f, 9f, 0x2A7F8F, SEA)
            }
            else -> {
                if (gov == 1) for (i in -4..4) {
                    val h = 9f + rnd.nextFloat() * 7
                    pen.part(TUBE, i * 7f, h / 2, z - 10, 10f, h, 8f, 0xC4A27E, SOIL)
                    box(i * 7f, 3f + (i and 1) * 3, z - 5, 3f, 3f, 2f, 0x9CC4E4, HOUSE)
                } else for (i in -3..3) pen.part(BALL, i * 16f, -1f, z - 28 - (i and 1) * 8, 28f, 14f, 18f, ground(), SOIL)
                box(0f, 3f, z, 14f, 6f, 7f, if (gov == 4) 0x3A3735 else 0xD9C7A3, HOUSE); solid(0f, z, 14f, 7f)
                dome(0f, 6f, z, 5f, 0xEDE6D6); minaret(11f, z, 9f)
                if (gov == 12) for (x in -20..20) pen.part(CONE, x * 1.3f, 0.6f, -29f - (x and 1), 0.5f, 1.2f, 0.5f, 0xE0B83E, LEAF)
                if (gov == 9) for (i in -5..5) tree(i * 4f, -29f, false)
            }
        }
        if (gov in 7..8) {
            box(0f, -0.02f, 80f, 260f, 0.12f, 100f, 0x1B6E8C, SEA)
            blocks.add(Block(-130f, 29f, 130f, 130f))
        }
    }

    private fun ground() = if (gov == 2 || gov == 9) 0x6F7D45 else 0x9C8466
}
