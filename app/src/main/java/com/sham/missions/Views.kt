package com.sham.missions

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** عصا التحكم، تدوير الكاميرا، التكبير، والخريطة المصغرة */
class Hud(context: Context, private val game: Game, private val tick: () -> Unit) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private var joyId = -1
    private var lookId = -1
    private var ox = 0f
    private var oy = 0f
    private var lx = 0f
    private var ly = 0f
    private var pinch = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        val id = e.getPointerId(i)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.getX(i) < width * 0.4f && joyId < 0 && game.mode == Mode.PLAY) { joyId = id; ox = e.getX(i); oy = e.getY(i) }
                else if (lookId < 0) { lookId = id; lx = e.getX(i); ly = e.getY(i) }
                else pinch = 0f
            }
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) {
                val pid = e.getPointerId(k)
                if (pid == joyId) {
                    game.joyX = ((e.getX(k) - ox) / (55 * d)).coerceIn(-1f, 1f)
                    game.joyY = ((e.getY(k) - oy) / (55 * d)).coerceIn(-1f, 1f)
                } else if (pid == lookId) {
                    val other = (0 until e.pointerCount).firstOrNull { val o = e.getPointerId(it); o != joyId && o != lookId }
                    if (other != null) {
                        val dist = hypot(e.getX(k) - e.getX(other), e.getY(k) - e.getY(other))
                        if (pinch > 0f && dist > 0f) game.zoom = (game.zoom * pinch / dist).coerceIn(0.6f, 2.5f)
                        pinch = dist
                    } else {
                        game.camYaw -= (e.getX(k) - lx) / d * 0.007f
                        game.camPitch = (game.camPitch + (e.getY(k) - ly) / d * 0.005f).coerceIn(-0.5f, 1.2f)
                        game.lookIdle = 0f
                    }
                    lx = e.getX(k); ly = e.getY(k)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> reset()
            MotionEvent.ACTION_POINTER_UP -> {
                if (id == joyId) { joyId = -1; game.joyX = 0f; game.joyY = 0f }
                if (id == lookId) lookId = -1
                pinch = 0f
            }
        }
        return true
    }

    fun reset() { joyId = -1; lookId = -1; pinch = 0f; game.joyX = 0f; game.joyY = 0f }

    override fun onDraw(c: Canvas) {
        tick()
        if (game.mode == Mode.PLAY) {
            val bx = if (joyId >= 0) ox else 100 * d
            val by = if (joyId >= 0) oy else height - 90 * d
            p.style = Paint.Style.FILL
            p.color = 0x44FFFFFF
            c.drawCircle(bx, by, 55 * d, p)
            p.color = 0xCCE9C46A.toInt()
            c.drawCircle(bx + game.joyX * 40 * d, by + game.joyY * 40 * d, 24 * d, p)
            minimap(c)
        }
        postInvalidateDelayed(33)
    }

    private fun minimap(c: Canvas) {
        val r = 48 * d
        val cx = width - r - 12 * d
        val cy = r + 12 * d
        val k = r / 32f
        p.color = 0xAA10201A.toInt()
        c.drawCircle(cx, cy, r, p)
        fun dot(x: Float, z: Float, color: Int, size: Float) {
            var dx = x * k
            var dy = z * k
            val len = hypot(dx, dy)
            if (len > r - 4 * d) { dx *= (r - 4 * d) / len; dy *= (r - 4 * d) / len }
            p.color = color
            c.drawCircle(cx + dx, cy + dy, size * d, p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 4 * d
        p.color = 0x66FFFFFF
        c.drawRect(cx - 22 * k, cy - 22 * k, cx + 22 * k, cy + 22 * k, p)
        p.style = Paint.Style.FILL
        game.people.forEach { dot(it.x, it.z, Color.LTGRAY, 1.5f) }
        dot(game.car.x, game.car.z, Color.RED, 3.5f)
        game.goal()?.let { dot(it[0], it[1], Color.YELLOW, 5f) }
        dot(game.player.x, game.player.z, Color.CYAN, 4f)
        val a = game.player.yaw
        p.color = Color.CYAN
        p.strokeWidth = 2 * d
        c.drawLine(cx + game.player.x * k, cy + game.player.z * k,
            cx + game.player.x * k + sin(a) * 10 * d, cy + game.player.z * k + cos(a) * 10 * d, p)
    }
}

/** خريطة سوريا التقريبية: كل محافظة منطقة حول مركزها */
class SyriaMap(context: Context, private val save: Save, private val pick: (Int) -> Unit) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private val cells: List<List<FloatArray>> = GOVS.indices.map { i ->
        var poly = (SYRIA.indices step 2).map { floatArrayOf(SYRIA[it], SYRIA[it + 1]) }
        val a = GOVS[i]
        for (j in GOVS.indices) if (j != i) {
            val b = GOVS[j]
            // قصّ المضلع بمنتصف المسافة بين المركزين
            fun side(q: FloatArray) = (q[0] - (a.lon + b.lon) / 2) * (b.lon - a.lon) + (q[1] - (a.lat + b.lat) / 2) * (b.lat - a.lat)
            val out = ArrayList<FloatArray>()
            for (k in poly.indices) {
                val s = poly[k]
                val e = poly[(k + 1) % poly.size]
                val fs = side(s)
                val fe = side(e)
                if (fs <= 0) out.add(s)
                if ((fs < 0 && fe > 0) || (fs > 0 && fe < 0)) {
                    val t = fs / (fs - fe)
                    out.add(floatArrayOf(s[0] + (e[0] - s[0]) * t, s[1] + (e[1] - s[1]) * t))
                }
            }
            poly = out
        }
        poly
    }

    private fun scale() = min(width / 7.0f, height / 6.2f)
    private fun sx(lon: Float) = width / 2f + (lon - 39f) * scale()
    private fun sy(lat: Float) = height / 2f - (lat - 34.7f) * scale() * 1.2f

    override fun onDraw(c: Canvas) {
        c.drawColor(0xF00B1A14.toInt())
        cells.forEachIndexed { i, cell ->
            if (cell.isEmpty()) return@forEachIndexed
            val path = Path()
            cell.forEachIndexed { k, q -> if (k == 0) path.moveTo(sx(q[0]), sy(q[1])) else path.lineTo(sx(q[0]), sy(q[1])) }
            path.close()
            p.style = Paint.Style.FILL
            p.color = when {
                i > save.unlocked -> 0xFF3A4440.toInt()
                save.done(i) >= 3 -> 0xFF2D6A4F.toInt()
                else -> 0xFFB8860B.toInt()
            }
            c.drawPath(path, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.5f * d
            p.color = if (i == save.current) Color.WHITE else 0xFFBFAF85.toInt()
            c.drawPath(path, p)
        }
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.textSize = 11 * d
        GOVS.forEachIndexed { i, g ->
            val x = sx(g.lon)
            val y = sy(g.lat)
            p.color = Color.WHITE
            c.drawText((if (i > save.unlocked) "🔒 " else if (i == save.current) "📍 " else "") + g.name, x, y + 4 * d, p)
        }
        p.textSize = 14 * d
        c.drawText("اضغط على محافظة مفتوحة لتركب الباص", width / 2f, height - 12 * d, p)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) {
            val best = GOVS.indices.minBy { hypot(e.x - sx(GOVS[it].lon), e.y - sy(GOVS[it].lat)) }
            if (hypot(e.x - sx(GOVS[best].lon), e.y - sy(GOVS[best].lat)) < 45 * d) pick(best)
        }
        return true
    }
}
