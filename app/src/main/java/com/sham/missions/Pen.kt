package com.sham.missions

import android.opengl.Matrix

const val CUBE = 0
const val BALL = 1
const val TUBE = 2
const val CONE = 3

const val PLAIN = 0
const val ASPHALT = 1
const val HOUSE = 2
const val ABLAQ = 3
const val SKIN = 4
const val CLOTH = 5
const val METAL = 6
const val GLASS = 7
const val POOL = 8
const val GLOW = 9
const val SOIL = 10
const val TILES = 11
const val LEAF = 12
const val SEA = 13

fun interface Sink { fun draw(mesh: Int, m: FloatArray, color: Int, mat: Int) }

/** مكدّس تحويلات لرسم المجسّمات المركّبة */
class Pen(var sink: Sink) {
    private val stack = Array(12) { FloatArray(16) }
    private val tmp = FloatArray(16)
    private var d = 0

    fun origin(x: Float, y: Float, z: Float, yawDeg: Float = 0f): Pen {
        d = 0
        Matrix.setIdentityM(stack[0], 0)
        Matrix.translateM(stack[0], 0, x, y, z)
        Matrix.rotateM(stack[0], 0, yawDeg, 0f, 1f, 0f)
        return this
    }

    fun at(x: Float, y: Float, z: Float, rx: Float = 0f, ry: Float = 0f, rz: Float = 0f, block: () -> Unit) {
        stack[d].copyInto(stack[d + 1])
        d++
        move(stack[d], x, y, z, rx, ry, rz)
        block()
        d--
    }

    private fun move(m: FloatArray, x: Float, y: Float, z: Float, rx: Float, ry: Float, rz: Float) {
        Matrix.translateM(m, 0, x, y, z)
        if (ry != 0f) Matrix.rotateM(m, 0, ry, 0f, 1f, 0f)
        if (rx != 0f) Matrix.rotateM(m, 0, rx, 1f, 0f, 0f)
        if (rz != 0f) Matrix.rotateM(m, 0, rz, 0f, 0f, 1f)
    }

    fun part(mesh: Int, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, color: Int,
             mat: Int = PLAIN, rx: Float = 0f, ry: Float = 0f, rz: Float = 0f) {
        stack[d].copyInto(tmp)
        move(tmp, x, y, z, rx, ry, rz)
        Matrix.scaleM(tmp, 0, sx, sy, sz)
        sink.draw(mesh, tmp, color, mat)
    }

    fun box(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, color: Int, mat: Int = PLAIN) =
        part(CUBE, x, y, z, sx, sy, sz, color, mat)
}
