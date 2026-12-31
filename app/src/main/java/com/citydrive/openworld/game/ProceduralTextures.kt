package com.citydrive.openworld.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.opengl.GLES30
import android.opengl.GLUtils
import java.util.Random

class TexturePack {
    var white = 0
    var grass = 0
    var asphalt = 0
    var sidewalk = 0
    var glassTower = 0
    var brickApartment = 0
    var commercialShop = 0
    var housePlaster = 0
    var bark = 0
    var foliage = 0
    var roofTile = 0
}

object ProceduralTextures {

    fun loadAll(): TexturePack {
        val p = TexturePack()
        p.white = uploadSolid(Color.WHITE)
        p.grass = upload(createGrassBitmap())
        p.asphalt = upload(createAsphaltBitmap())
        p.sidewalk = upload(createSidewalkBitmap())
        p.glassTower = upload(createGlassTowerBitmap())
        p.brickApartment = upload(createBrickApartmentBitmap())
        p.commercialShop = upload(createCommercialBitmap())
        p.housePlaster = upload(createHouseBitmap())
        p.bark = upload(createBarkBitmap())
        p.foliage = upload(createFoliageBitmap())
        p.roofTile = upload(createRoofTileBitmap())
        return p
    }

    private fun uploadSolid(color: Int): Int {
        val bmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        return upload(bmp, repeat = false)
    }

    private fun upload(bmp: Bitmap, repeat: Boolean = true): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        bmp.recycle()
        return id
    }

    private fun createGrassBitmap(): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val rnd = Random(101)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(66, 118, 52))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 2400) {
            val x = rnd.nextFloat() * s
            val y = rnd.nextFloat() * s
            val g = 92 + rnd.nextInt(55)
            val r = 46 + rnd.nextInt(38)
            val b = 32 + rnd.nextInt(26)
            paint.color = Color.argb(140, r, g, b)
            val h = 4f + rnd.nextFloat() * 10f
            c.drawLine(x, y, x + (rnd.nextFloat() - 0.5f) * 4f, y - h, paint)
        }
        // Subtle meadow patches
        for (i in 0 until 25) {
            paint.color = Color.argb(26, 98, 148, 58)
            c.drawCircle(rnd.nextFloat() * s, rnd.nextFloat() * s, 12f + rnd.nextFloat() * 24f, paint)
        }
        return bmp
    }

    private fun createAsphaltBitmap(): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val rnd = Random(202)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(54, 57, 62))
        val pixels = IntArray(s * s)
        bmp.getPixels(pixels, 0, s, 0, 0, s, s)
        for (i in pixels.indices) {
            val d = rnd.nextInt(24) - 12
            val v = (55 + d).coerceIn(28, 88)
            val v2 = (58 + d).coerceIn(30, 92)
            pixels[i] = Color.rgb(v, v, v2)
        }
        bmp.setPixels(pixels, 0, s, 0, 0, s, s)
        val paint = Paint()
        // Subtle tire wear sheen bands
        paint.color = Color.argb(18, 22, 22, 26)
        c.drawRect(36f, 0f, 80f, s.toFloat(), paint)
        c.drawRect(176f, 0f, 220f, s.toFloat(), paint)
        // Tiny aggregate stones
        for (i in 0 until 900) {
            val g = 75 + rnd.nextInt(45)
            paint.color = Color.argb(90, g, g, g)
            c.drawPoint(rnd.nextFloat() * s, rnd.nextFloat() * s, paint)
        }
        return bmp
    }

    private fun createSidewalkBitmap(): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(303)
        c.drawColor(Color.rgb(174, 172, 166))
        val paint = Paint()
        for (i in 0 until 1200) {
            val v = 152 + rnd.nextInt(38)
            paint.color = Color.argb(80, v, v - 2, v - 6)
            c.drawRect(rnd.nextFloat() * s, rnd.nextFloat() * s, rnd.nextFloat() * 4f + 1f + rnd.nextFloat() * s, rnd.nextFloat() * 4f + 1f + rnd.nextFloat() * s, paint)
        }
        // Clean paving tile seams
        paint.color = Color.rgb(118, 116, 110)
        paint.strokeWidth = 3f
        val step = 64f
        var p = 0f
        while (p <= s) {
            c.drawLine(p, 0f, p, s.toFloat(), paint)
            c.drawLine(0f, p, s.toFloat(), p, paint)
            p += step
        }
        // Highlight bevels
        paint.color = Color.argb(60, 230, 228, 222)
        paint.strokeWidth = 1.5f
        p = 3f
        while (p < s) {
            c.drawLine(p, 0f, p, s.toFloat(), paint)
            c.drawLine(0f, p, s.toFloat(), p, paint)
            p += step
        }
        return bmp
    }

    private fun createGlassTowerBitmap(): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(404)
        val bg = Paint()
        bg.shader = LinearGradient(
            0f, 0f, s.toFloat(), s.toFloat(),
            intArrayOf(Color.rgb(42, 74, 108), Color.rgb(28, 52, 82), Color.rgb(52, 92, 128)),
            null, Shader.TileMode.REPEAT
        )
        c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), bg)

        val paint = Paint()
        val cols = 4
        val rows = 8
        val cw = s.toFloat() / cols
        val rh = s.toFloat() / rows
        for (r in 0 until rows) {
            for (col in 0 until cols) {
                val x = col * cw + 4f
                val y = r * rh + 4f
                val w = cw - 8f
                val h = rh - 8f
                val brightness = rnd.nextFloat()
                if (brightness > 0.62f) {
                    // Sky reflection sheen
                    paint.color = Color.rgb(122, 168, 206)
                } else if (brightness > 0.3f) {
                    paint.color = Color.rgb(74, 118, 158)
                } else {
                    paint.color = Color.rgb(48, 82, 116)
                }
                c.drawRect(x, y, x + w, y + h, paint)
                // Diagonal window glint
                paint.color = Color.argb(55, 220, 240, 255)
                c.drawLine(x + 2f, y + h - 3f, x + w * 0.6f, y + 3f, paint)
                // Interior blinds hint
                if (rnd.nextFloat() > 0.55f) {
                    paint.color = Color.argb(90, 245, 214, 152)
                    c.drawRect(x + 2f, y + 2f, x + w - 2f, y + h * 0.38f, paint)
                }
            }
        }
        // Aluminum horizontal & vertical mullions
        paint.color = Color.rgb(34, 44, 58)
        paint.strokeWidth = 4f
        for (i in 0..cols) c.drawLine(i * cw, 0f, i * cw, s.toFloat(), paint)
        paint.strokeWidth = 5f
        for (j in 0..rows) c.drawLine(0f, j * rh, s.toFloat(), j * rh, paint)
        return bmp
    }

    private fun createBrickApartmentBitmap(): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(505)
        c.drawColor(Color.rgb(176, 118, 92))
        val paint = Paint()
        // Fine brick courses
        for (row in 0 until 32) {
            val y = row * 8f
            val shift = if (row % 2 == 0) 0f else 12f
            for (col in -1 until 12) {
                val shade = rnd.nextInt(26) - 13
                paint.color = Color.rgb(
                    (172 + shade).coerceIn(120, 210),
                    (112 + shade).coerceIn(80, 150),
                    (86 + shade).coerceIn(60, 120)
                )
                c.drawRect(col * 24f + shift + 1f, y + 1f, (col + 1) * 24f + shift - 1f, y + 7f, paint)
            }
        }
        // Concrete floor ledges & recessed lit windows
        val cols = 4
        val rows = 4
        val cw = s.toFloat() / cols
        val rh = s.toFloat() / rows
        for (r in 0 until rows) {
            paint.color = Color.rgb(198, 190, 178)
            c.drawRect(0f, r * rh, s.toFloat(), r * rh + 6f, paint)
            for (col in 0 until cols) {
                val wx = col * cw + 12f
                val wy = r * rh + 14f
                val ww = cw - 24f
                val wh = rh - 24f
                // Dark window frame
                paint.color = Color.rgb(62, 54, 48)
                c.drawRect(wx - 2f, wy - 2f, wx + ww + 2f, wy + wh + 2f, paint)
                // Glass pane (some warm lit interiors)
                paint.color = if (rnd.nextFloat() > 0.45f) {
                    Color.rgb(228, 200, 148)
                } else {
                    Color.rgb(72, 92, 112)
                }
                c.drawRect(wx, wy, wx + ww, wy + wh, paint)
                // Crossbar
                paint.color = Color.rgb(218, 212, 202)
                paint.strokeWidth = 2.5f
                c.drawLine(wx + ww * 0.5f, wy, wx + ww * 0.5f, wy + wh, paint)
                c.drawLine(wx, wy + wh * 0.52f, wx + ww, wy + wh * 0.52f, paint)
                // Balcony railing silhouette
                paint.color = Color.rgb(206, 200, 190)
                c.drawRect(wx - 4f, wy + wh - 1f, wx + ww + 4f, wy + wh + 5f, paint)
            }
        }
        return bmp
    }

    private fun createCommercialBitmap(): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(606)
        c.drawColor(Color.rgb(214, 204, 186))
        val paint = Paint()
        // Subtle stucco grain
        for (i in 0 until 800) {
            val v = 195 + rnd.nextInt(30)
            paint.color = Color.argb(65, v, v - 6, v - 16)
            c.drawPoint(rnd.nextFloat() * s, rnd.nextFloat() * s, paint)
        }
        val cols = 4
        val rows = 3
        val cw = s.toFloat() / cols
        val rh = s.toFloat() / rows
        for (r in 0 until rows) {
            for (col in 0 until cols) {
                val wx = col * cw + 9f
                val wy = r * rh + 14f
                val ww = cw - 18f
                val wh = rh - 24f
                paint.color = Color.rgb(58, 62, 68)
                c.drawRect(wx - 2f, wy - 2f, wx + ww + 2f, wy + wh + 2f, paint)
                paint.color = if (rnd.nextFloat() > 0.35f) Color.rgb(235, 208, 152) else Color.rgb(86, 118, 146)
                c.drawRect(wx, wy, wx + ww, wy + wh, paint)
            }
            paint.color = Color.rgb(162, 154, 138)
            c.drawRect(0f, r * rh, s.toFloat(), r * rh + 7f, paint)
        }
        return bmp
    }

    private fun createHouseBitmap(): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(707)
        c.drawColor(Color.rgb(228, 220, 204))
        val paint = Paint()
        for (i in 0 until 600) {
            val v = 210 + rnd.nextInt(26)
            paint.color = Color.argb(60, v, v - 5, v - 14)
            c.drawRect(rnd.nextFloat() * s, rnd.nextFloat() * s, rnd.nextFloat() * s + 3f, rnd.nextFloat() * s + 3f, paint)
        }
        // Horizontal wooden wainscot band at base
        paint.color = Color.rgb(154, 140, 122)
        c.drawRect(0f, 188f, s.toFloat(), s.toFloat(), paint)
        // Warm residential windows
        for (col in 0 until 2) {
            val wx = 34f + col * 116f
            val wy = 70f
            val ww = 72f
            val wh = 76f
            paint.color = Color.rgb(92, 68, 52)
            c.drawRect(wx - 4f, wy - 4f, wx + ww + 4f, wy + wh + 4f, paint)
            paint.color = Color.rgb(232, 206, 158)
            c.drawRect(wx, wy, wx + ww, wy + wh, paint)
            paint.color = Color.rgb(245, 240, 232)
            paint.strokeWidth = 4f
            c.drawLine(wx + ww * 0.5f, wy, wx + ww * 0.5f, wy + wh, paint)
            c.drawLine(wx, wy + wh * 0.5f, wx + ww, wy + wh * 0.5f, paint)
        }
        return bmp
    }

    private fun createBarkBitmap(): Bitmap {
        val s = 128
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(808)
        c.drawColor(Color.rgb(92, 68, 48))
        val paint = Paint()
        for (i in 0 until 220) {
            val x = rnd.nextFloat() * s
            val w = 2f + rnd.nextFloat() * 5f
            val d = rnd.nextInt(40) - 20
            paint.color = Color.rgb((86 + d).coerceIn(45, 125), (62 + d).coerceIn(32, 95), (42 + d).coerceIn(22, 70))
            c.drawRect(x, 0f, x + w, s.toFloat(), paint)
        }
        return bmp
    }

    private fun createFoliageBitmap(): Bitmap {
        val s = 128
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(909)
        c.drawColor(Color.rgb(54, 112, 42))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 420) {
            val g = 90 + rnd.nextInt(68)
            val r = 34 + rnd.nextInt(46)
            val b = 22 + rnd.nextInt(26)
            paint.color = Color.argb(180, r, g, b)
            c.drawCircle(rnd.nextFloat() * s, rnd.nextFloat() * s, 4f + rnd.nextFloat() * 9f, paint)
        }
        return bmp
    }

    private fun createRoofTileBitmap(): Bitmap {
        val s = 128
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(1111)
        c.drawColor(Color.rgb(142, 68, 48))
        val paint = Paint()
        for (r in 0 until 16) {
            val y = r * 8f
            for (col in 0 until 8) {
                val x = col * 16f + if (r % 2 == 0) 0f else 8f
                val d = rnd.nextInt(28) - 14
                paint.color = Color.rgb(
                    (148 + d).coerceIn(95, 185),
                    (70 + d / 2).coerceIn(42, 100),
                    (48 + d / 2).coerceIn(30, 75)
                )
                c.drawRect(x, y, x + 14f, y + 6.5f, paint)
            }
        }
        return bmp
    }
}
