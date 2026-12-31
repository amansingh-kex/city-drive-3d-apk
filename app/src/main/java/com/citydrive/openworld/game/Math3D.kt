package com.citydrive.openworld.game

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }
    fun cross(o: Vec3) = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
}

data class BoxCollider(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val height: Float = 10f,
    val label: String = ""
)

data class CircleCollider(
    val x: Float,
    val z: Float,
    val radius: Float
)

object Math3D {
    const val DEG2RAD = (Math.PI / 180.0).toFloat()

    fun clamp(v: Float, lo: Float, hi: Float): Float =
        if (v < lo) lo else if (v > hi) hi else v

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun lerpAngleRad(a: Float, b: Float, t: Float): Float {
        var diff = (b - a) % (Math.PI * 2.0).toFloat()
        if (diff > Math.PI) diff -= (Math.PI * 2.0).toFloat()
        if (diff < -Math.PI) diff += (Math.PI * 2.0).toFloat()
        return a + diff * t
    }

    /** Push circle (cx, cz, r) out of an AABB if overlapping. Returns true if collided. */
    fun resolveCircleBox(pos: Vec3, r: Float, box: BoxCollider): Boolean {
        val closestX = clamp(pos.x, box.minX, box.maxX)
        val closestZ = clamp(pos.z, box.minZ, box.maxZ)
        val dx = pos.x - closestX
        val dz = pos.z - closestZ
        val distSq = dx * dx + dz * dz
        if (distSq >= r * r) return false

        val dist = sqrt(distSq)
        if (dist > 1e-5f) {
            val push = r - dist
            pos.x += (dx / dist) * push
            pos.z += (dz / dist) * push
        } else {
            // Inside box: push along shallowest axis
            val dLeft = pos.x - box.minX
            val dRight = box.maxX - pos.x
            val dTop = pos.z - box.minZ
            val dBottom = box.maxZ - pos.z
            val m = minOf(dLeft, dRight, dTop, dBottom)
            when (m) {
                dLeft -> pos.x = box.minX - r
                dRight -> pos.x = box.maxX + r
                dTop -> pos.z = box.minZ - r
                else -> pos.z = box.maxZ + r
            }
        }
        return true
    }

    /** Push circle out of another static circle. Returns true if collided. */
    fun resolveCircleCircle(pos: Vec3, r: Float, ox: Float, oz: Float, or: Float): Boolean {
        val dx = pos.x - ox
        val dz = pos.z - oz
        val minDist = r + or
        val distSq = dx * dx + dz * dz
        if (distSq >= minDist * minDist) return false
        val dist = sqrt(distSq)
        if (dist > 1e-5f) {
            val push = minDist - dist
            pos.x += (dx / dist) * push
            pos.z += (dz / dist) * push
        } else {
            pos.x += minDist
        }
        return true
    }

    /** Deterministic pseudo-random in [0, 1]. */
    fun hash2D(ix: Int, iz: Int, seed: Int = 1337): Float {
        var n = ix * 374761393 + iz * 668265263 + seed * 1442695041
        n = (n xor (n shr 13)) * 1274126177
        n = n xor (n shr 16)
        return (n and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
    }

    fun valueNoise2D(x: Float, z: Float, seed: Int = 1337): Float {
        val ix = kotlin.math.floor(x).toInt()
        val iz = kotlin.math.floor(z).toInt()
        val fx = x - ix
        val fz = z - iz
        val ux = fx * fx * (3f - 2f * fx)
        val uz = fz * fz * (3f - 2f * fz)
        val a = hash2D(ix, iz, seed)
        val b = hash2D(ix + 1, iz, seed)
        val c = hash2D(ix, iz + 1, seed)
        val d = hash2D(ix + 1, iz + 1, seed)
        return lerp(lerp(a, b, ux), lerp(c, d, ux), uz)
    }

    fun fbm2D(x: Float, z: Float, seed: Int = 1337): Float {
        var v = 0f
        var amp = 0.5f
        var freq = 1f
        for (i in 0 until 4) {
            v += valueNoise2D(x * freq, z * freq, seed + i * 97) * amp
            freq *= 2.02f
            amp *= 0.5f
        }
        return v
    }

    fun forwardFromYaw(yaw: Float): Vec3 = Vec3(sin(yaw), 0f, -cos(yaw))
    fun rightFromYaw(yaw: Float): Vec3 = Vec3(cos(yaw), 0f, sin(yaw))
}
