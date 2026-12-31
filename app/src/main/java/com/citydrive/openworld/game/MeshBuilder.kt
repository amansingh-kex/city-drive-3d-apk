package com.citydrive.openworld.game

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interleaved vertex format:
 *   pos (3) + normal (3) + uv (2) + color (4) = 12 floats (48 bytes) per vertex
 */
class Mesh(
    val vao: Int,
    val vbo: Int,
    val vertexCount: Int
) {
    fun draw() {
        if (vertexCount <= 0) return
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
    }
}

class MeshBuilder(initialFloats: Int = 1024) {
    private var data = FloatArray(initialFloats)
    private var count = 0

    private fun ensureCapacity(addFloats: Int) {
        if (count + addFloats > data.size) {
            var newSize = data.size * 2
            while (newSize < count + addFloats) newSize *= 2
            data = data.copyOf(newSize)
        }
    }

    fun vertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float, a: Float = 1f
    ) {
        ensureCapacity(12)
        val i = count
        data[i] = x; data[i + 1] = y; data[i + 2] = z
        data[i + 3] = nx; data[i + 4] = ny; data[i + 5] = nz
        data[i + 6] = u; data[i + 7] = v
        data[i + 8] = r; data[i + 9] = g; data[i + 10] = b; data[i + 11] = a
        count += 12
    }

    fun quad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        nx: Float, ny: Float, nz: Float,
        u0: Float, v0: Float, u1: Float, v1: Float,
        r: Float, g: Float, b: Float, a: Float = 1f
    ) {
        vertex(x0, y0, z0, nx, ny, nz, u0, v1, r, g, b, a)
        vertex(x1, y1, z1, nx, ny, nz, u1, v1, r, g, b, a)
        vertex(x2, y2, z2, nx, ny, nz, u1, v0, r, g, b, a)

        vertex(x0, y0, z0, nx, ny, nz, u0, v1, r, g, b, a)
        vertex(x2, y2, z2, nx, ny, nz, u1, v0, r, g, b, a)
        vertex(x3, y3, z3, nx, ny, nz, u0, v0, r, g, b, a)
    }

    /** Horizontal flat quad facing +Y */
    fun flatQuad(
        cx: Float, y: Float, cz: Float,
        w: Float, d: Float,
        uScale: Float = 1f, vScale: Float = 1f,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f
    ) {
        val hw = w * 0.5f
        val hd = d * 0.5f
        quad(
            cx - hw, y, cz + hd,
            cx + hw, y, cz + hd,
            cx + hw, y, cz - hd,
            cx - hw, y, cz - hd,
            0f, 1f, 0f,
            0f, 0f, uScale, vScale,
            r, g, b, a
        )
    }

    /** Axis-aligned box with center (cx, cy, cz) and full size (sx, sy, sz). */
    fun box(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
        uTileX: Float = 1f, vTileY: Float = 1f, uTileZ: Float = 1f,
        bottomFace: Boolean = false,
        topR: Float = r, topG: Float = g, topB: Float = b
    ) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz

        // Front (+Z)
        quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0f, 0f, 1f, 0f, 0f, uTileX, vTileY, r, g, b, a)
        // Back (-Z)
        quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0f, 0f, -1f, 0f, 0f, uTileX, vTileY, r * 0.94f, g * 0.94f, b * 0.96f, a)
        // Right (+X)
        quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1f, 0f, 0f, 0f, 0f, uTileZ, vTileY, r * 0.97f, g * 0.97f, b * 0.97f, a)
        // Left (-X)
        quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1f, 0f, 0f, 0f, 0f, uTileZ, vTileY, r * 0.92f, g * 0.92f, b * 0.95f, a)
        // Top (+Y)
        quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0f, 1f, 0f, 0f, 0f, uTileX, uTileZ, topR, topG, topB, a)
        // Bottom (-Y)
        if (bottomFace) {
            quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0f, -1f, 0f, 0f, 0f, uTileX, uTileZ, r * 0.7f, g * 0.7f, b * 0.7f, a)
        }
    }

    /** Gabled pitched roof sitting on top of a box at yBase. */
    fun pitchedRoof(
        cx: Float, yBase: Float, cz: Float,
        sx: Float, height: Float, sz: Float,
        r: Float, g: Float, b: Float
    ) {
        val hx = sx * 0.5f + 0.35f
        val hz = sz * 0.5f + 0.35f
        val x0 = cx - hx; val x1 = cx + hx
        val z0 = cz - hz; val z1 = cz + hz
        val yt = yBase + height

        val len = kotlin.math.sqrt(hx * hx + height * height)
        val ny = hx / len
        val nx = height / len

        // Left slope
        quad(x0, yBase, z0, x0, yBase, z1, cx, yt, z1, cx, yt, z0, -nx, ny, 0f, 0f, 0f, sz / 4f, len / 3f, r, g, b)
        // Right slope
        quad(x1, yBase, z1, x1, yBase, z0, cx, yt, z0, cx, yt, z1, nx, ny, 0f, 0f, 0f, sz / 4f, len / 3f, r * 0.94f, g * 0.94f, b * 0.94f)
        // Front gable triangle
        vertex(x0, yBase, z1, 0f, 0f, 1f, 0f, 0f, r * 0.85f, g * 0.85f, b * 0.85f)
        vertex(x1, yBase, z1, 0f, 0f, 1f, 1f, 0f, r * 0.85f, g * 0.85f, b * 0.85f)
        vertex(cx, yt, z1, 0f, 0f, 1f, 0.5f, 1f, r * 0.85f, g * 0.85f, b * 0.85f)
        // Back gable triangle
        vertex(x1, yBase, z0, 0f, 0f, -1f, 0f, 0f, r * 0.8f, g * 0.8f, b * 0.8f)
        vertex(x0, yBase, z0, 0f, 0f, -1f, 1f, 0f, r * 0.8f, g * 0.8f, b * 0.8f)
        vertex(cx, yt, z0, 0f, 0f, -1f, 0.5f, 1f, r * 0.8f, g * 0.8f, b * 0.8f)
    }

    /** Tapered vertical cylinder / cone (for tree trunks, poles, pines). */
    fun cylinder(
        cx: Float, yBase: Float, cz: Float,
        rBottom: Float, rTop: Float, height: Float,
        segments: Int,
        r: Float, g: Float, b: Float,
        caps: Boolean = true,
        uRepeat: Float = 1f, vRepeat: Float = 1f
    ) {
        val yTop = yBase + height
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * (2.0 * PI).toFloat()
            val a1 = ((i + 1).toFloat() / segments) * (2.0 * PI).toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val slope = (rBottom - rTop) / height.coerceAtLeast(0.01f)
            val n0 = Vec3(c0, slope, s0).normalized()
            val n1 = Vec3(c1, slope, s1).normalized()
            val u0 = (i.toFloat() / segments) * uRepeat
            val u1 = ((i + 1).toFloat() / segments) * uRepeat

            val bx0 = cx + c0 * rBottom; val bz0 = cz + s0 * rBottom
            val bx1 = cx + c1 * rBottom; val bz1 = cz + s1 * rBottom
            val tx0 = cx + c0 * rTop; val tz0 = cz + s0 * rTop
            val tx1 = cx + c1 * rTop; val tz1 = cz + s1 * rTop

            // CCW outward winding for right-handed Y-up coordinates
            vertex(bx0, yBase, bz0, n0.x, n0.y, n0.z, u0, 0f, r, g, b)
            vertex(tx1, yTop, tz1, n1.x, n1.y, n1.z, u1, vRepeat, r, g, b)
            vertex(bx1, yBase, bz1, n1.x, n1.y, n1.z, u1, 0f, r, g, b)

            vertex(bx0, yBase, bz0, n0.x, n0.y, n0.z, u0, 0f, r, g, b)
            vertex(tx0, yTop, tz0, n0.x, n0.y, n0.z, u0, vRepeat, r, g, b)
            vertex(tx1, yTop, tz1, n1.x, n1.y, n1.z, u1, vRepeat, r, g, b)

            if (caps && rTop > 0.01f) {
                vertex(cx, yTop, cz, 0f, 1f, 0f, 0.5f, 0.5f, r, g, b)
                vertex(tx1, yTop, tz1, 0f, 1f, 0f, 0.5f + c1 * 0.5f, 0.5f + s1 * 0.5f, r, g, b)
                vertex(tx0, yTop, tz0, 0f, 1f, 0f, 0.5f + c0 * 0.5f, 0.5f + s0 * 0.5f, r, g, b)
            }
            if (caps && rBottom > 0.01f) {
                vertex(cx, yBase, cz, 0f, -1f, 0f, 0.5f, 0.5f, r * 0.75f, g * 0.75f, b * 0.75f)
                vertex(bx0, yBase, bz0, 0f, -1f, 0f, 0.5f + c0 * 0.5f, 0.5f + s0 * 0.5f, r * 0.75f, g * 0.75f, b * 0.75f)
                vertex(bx1, yBase, bz1, 0f, -1f, 0f, 0.5f + c1 * 0.5f, 0.5f + s1 * 0.5f, r * 0.75f, g * 0.75f, b * 0.75f)
            }
        }
    }

    /** Wheel cylinder aligned along X axis (axle) for cars! */
    fun wheelX(
        cx: Float, cy: Float, cz: Float,
        radius: Float, width: Float,
        segments: Int,
        tireR: Float, tireG: Float, tireB: Float,
        rimR: Float, rimG: Float, rimB: Float
    ) {
        val hw = width * 0.5f
        val xL = cx - hw
        val xR = cx + hw
        val rimRad = radius * 0.58f

        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * (2.0 * PI).toFloat()
            val a1 = ((i + 1).toFloat() / segments) * (2.0 * PI).toFloat()
            val y0 = cos(a0); val z0 = sin(a0)
            val y1 = cos(a1); val z1 = sin(a1)

            // Outer tread (CCW outward)
            vertex(xL, cy + y0 * radius, cz + z0 * radius, 0f, y0, z0, 0f, 0f, tireR, tireG, tireB)
            vertex(xR, cy + y1 * radius, cz + z1 * radius, 0f, y1, z1, 1f, 1f, tireR, tireG, tireB)
            vertex(xR, cy + y0 * radius, cz + z0 * radius, 0f, y0, z0, 1f, 0f, tireR, tireG, tireB)

            vertex(xL, cy + y0 * radius, cz + z0 * radius, 0f, y0, z0, 0f, 0f, tireR, tireG, tireB)
            vertex(xL, cy + y1 * radius, cz + z1 * radius, 0f, y1, z1, 0f, 1f, tireR, tireG, tireB)
            vertex(xR, cy + y1 * radius, cz + z1 * radius, 0f, y1, z1, 1f, 1f, tireR, tireG, tireB)

            // Sidewall + alloy rim (Right +X, CCW outward)
            val shadeR = if (i % 2 == 0) 1f else 0.72f
            vertex(xR, cy, cz, 1f, 0f, 0f, 0.5f, 0.5f, rimR * shadeR, rimG * shadeR, rimB * shadeR)
            vertex(xR, cy + y0 * rimRad, cz + z0 * rimRad, 1f, 0f, 0f, 0.5f, 0.5f, rimR * shadeR, rimG * shadeR, rimB * shadeR)
            vertex(xR, cy + y1 * rimRad, cz + z1 * rimRad, 1f, 0f, 0f, 0.5f, 0.5f, rimR * shadeR, rimG * shadeR, rimB * shadeR)

            vertex(xR, cy + y0 * rimRad, cz + z0 * rimRad, 1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xR, cy + y1 * radius, cz + z1 * radius, 1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xR, cy + y1 * rimRad, cz + z1 * rimRad, 1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xR, cy + y0 * rimRad, cz + z0 * rimRad, 1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xR, cy + y0 * radius, cz + z0 * radius, 1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xR, cy + y1 * radius, cz + z1 * radius, 1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)

            // Sidewall + alloy rim (Left -X, CCW outward)
            vertex(xL, cy, cz, -1f, 0f, 0f, 0.5f, 0.5f, rimR * shadeR, rimG * shadeR, rimB * shadeR)
            vertex(xL, cy + y1 * rimRad, cz + z1 * rimRad, -1f, 0f, 0f, 0.5f, 0.5f, rimR * shadeR, rimG * shadeR, rimB * shadeR)
            vertex(xL, cy + y0 * rimRad, cz + z0 * rimRad, -1f, 0f, 0f, 0.5f, 0.5f, rimR * shadeR, rimG * shadeR, rimB * shadeR)

            vertex(xL, cy + y0 * rimRad, cz + z0 * rimRad, -1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xL, cy + y1 * rimRad, cz + z1 * rimRad, -1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xL, cy + y1 * radius, cz + z1 * radius, -1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xL, cy + y0 * rimRad, cz + z0 * rimRad, -1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xL, cy + y1 * radius, cz + z1 * radius, -1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
            vertex(xL, cy + y0 * radius, cz + z0 * radius, -1f, 0f, 0f, 0f, 0f, tireR, tireG, tireB)
        }
    }

    /** UV sphere (for broadleaf tree canopies, heads, sky dome). */
    fun sphere(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        stacks: Int, slices: Int,
        r: Float, g: Float, b: Float,
        insideOut: Boolean = false
    ) {
        val sign = if (insideOut) -1f else 1f
        for (i in 0 until stacks) {
            val v0 = i.toFloat() / stacks
            val v1 = (i + 1).toFloat() / stacks
            val phi0 = (v0 - 0.5f) * PI.toFloat()
            val phi1 = (v1 - 0.5f) * PI.toFloat()
            val cp0 = cos(phi0); val sp0 = sin(phi0)
            val cp1 = cos(phi1); val sp1 = sin(phi1)

            for (j in 0 until slices) {
                val u0 = j.toFloat() / slices
                val u1 = (j + 1).toFloat() / slices
                val th0 = u0 * (2.0 * PI).toFloat()
                val th1 = u1 * (2.0 * PI).toFloat()
                val ct0 = cos(th0); val st0 = sin(th0)
                val ct1 = cos(th1); val st1 = sin(th1)

                val n00x = cp0 * ct0; val n00y = sp0; val n00z = cp0 * st0
                val n10x = cp0 * ct1; val n10y = sp0; val n10z = cp0 * st1
                val n11x = cp1 * ct1; val n11y = sp1; val n11z = cp1 * st1
                val n01x = cp1 * ct0; val n01y = sp1; val n01z = cp1 * st0

                val p00x = cx + n00x * rx; val p00y = cy + n00y * ry; val p00z = cz + n00z * rz
                val p10x = cx + n10x * rx; val p10y = cy + n10y * ry; val p10z = cz + n10z * rz
                val p11x = cx + n11x * rx; val p11y = cy + n11y * ry; val p11z = cz + n11z * rz
                val p01x = cx + n01x * rx; val p01y = cy + n01y * ry; val p01z = cz + n01z * rz

                // Gentle AO darkening near bottom of canopy spheres
                val ao0 = (0.76f + (sp0 * 0.5f + 0.5f) * 0.24f).coerceIn(0.65f, 1f)
                val ao1 = (0.76f + (sp1 * 0.5f + 0.5f) * 0.24f).coerceIn(0.65f, 1f)

                if (!insideOut) {
                    // CCW outward winding
                    vertex(p00x, p00y, p00z, n00x * sign, n00y * sign, n00z * sign, u0 * 2f, v0 * 2f, r * ao0, g * ao0, b * ao0)
                    vertex(p11x, p11y, p11z, n11x * sign, n11y * sign, n11z * sign, u1 * 2f, v1 * 2f, r * ao1, g * ao1, b * ao1)
                    vertex(p10x, p10y, p10z, n10x * sign, n10y * sign, n10z * sign, u1 * 2f, v0 * 2f, r * ao0, g * ao0, b * ao0)

                    vertex(p00x, p00y, p00z, n00x * sign, n00y * sign, n00z * sign, u0 * 2f, v0 * 2f, r * ao0, g * ao0, b * ao0)
                    vertex(p01x, p01y, p01z, n01x * sign, n01y * sign, n01z * sign, u0 * 2f, v1 * 2f, r * ao1, g * ao1, b * ao1)
                    vertex(p11x, p11y, p11z, n11x * sign, n11y * sign, n11z * sign, u1 * 2f, v1 * 2f, r * ao1, g * ao1, b * ao1)
                } else {
                    // CW from outside = CCW from inside (for sky dome!)
                    vertex(p00x, p00y, p00z, n00x * sign, n00y * sign, n00z * sign, u0, v0, r, g, b)
                    vertex(p10x, p10y, p10z, n10x * sign, n10y * sign, n10z * sign, u1, v0, r, g, b)
                    vertex(p11x, p11y, p11z, n11x * sign, n11y * sign, n11z * sign, u1, v1, r, g, b)

                    vertex(p00x, p00y, p00z, n00x * sign, n00y * sign, n00z * sign, u0, v0, r, g, b)
                    vertex(p11x, p11y, p11z, n11x * sign, n11y * sign, n11z * sign, u1, v1, r, g, b)
                    vertex(p01x, p01y, p01z, n01x * sign, n01y * sign, n01z * sign, u0, v1, r, g, b)
                }
            }
        }
    }

    fun build(): Mesh {
        val vertexCount = count / 12
        val vaos = IntArray(1)
        val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)

        val fb: FloatBuffer = ByteBuffer.allocateDirect(count * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        fb.put(data, 0, count)
        fb.position(0)

        GLES30.glBindVertexArray(vaos[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * 4, fb, GLES30.GL_STATIC_DRAW)

        val stride = 12 * 4
        // pos
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        // normal
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        // uv
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
        // color
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, stride, 8 * 4)

        GLES30.glBindVertexArray(0)
        return Mesh(vaos[0], vbos[0], vertexCount)
    }
}
