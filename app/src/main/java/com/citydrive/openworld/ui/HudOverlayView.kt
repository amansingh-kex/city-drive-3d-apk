package com.citydrive.openworld.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.citydrive.openworld.game.EngineSound
import com.citydrive.openworld.game.GameWorldRenderer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class HudOverlayView(
    context: Context,
    private val renderer: GameWorldRenderer,
    private val sound: EngineSound
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    // Reusable paints
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val clipPath = Path()
    private val arrowPath = Path()

    // Touch regions computed on layout
    private var miniMapCx = 0f
    private var miniMapCy = 0f
    private var miniMapR = 0f

    private var joyBaseCx = 0f
    private var joyBaseCy = 0f
    private var joyBaseR = 0f
    private var joyKnobX = 0f
    private var joyKnobY = 0f

    private val steerLeftRect = RectF()
    private val steerRightRect = RectF()
    private val gasRect = RectF()
    private val brakeRect = RectF()
    private val driftRect = RectF()

    private val jumpRect = RectF()
    private val sprintRect = RectF()
    private val carActionRect = RectF() // DRIVE / EXIT
    private val hornRect = RectF()
    private val lightsRect = RectF()

    private val btnTimeRect = RectF()
    private val btnCamRect = RectF()
    private val btnMuteRect = RectF()
    private val btnResetRect = RectF()

    // Multi-touch pointer tracking
    private var joyPointerId = -1
    private var camPointerId = -1
    private var lastCamX = 0f
    private var lastCamY = 0f
    private val activeRectPointers = mutableMapOf<Int, String>()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val fw = w.toFloat()
        val fh = h.toFloat()
        val pad = dp(18f)

        // Minimap top-left
        miniMapR = min(dp(64f), fh * 0.165f)
        miniMapCx = pad + miniMapR
        miniMapCy = pad + miniMapR

        // Top-right compact pill toolbar
        val pillH = dp(34f)
        val gap = dp(8f)
        var rx = fw - pad
        btnResetRect.set(rx - dp(54f), pad, rx, pad + pillH); rx -= dp(54f) + gap
        btnMuteRect.set(rx - dp(52f), pad, rx, pad + pillH); rx -= dp(52f) + gap
        btnCamRect.set(rx - dp(68f), pad, rx, pad + pillH); rx -= dp(68f) + gap
        btnTimeRect.set(rx - dp(76f), pad, rx, pad + pillH)

        // On-foot virtual joystick bottom-left
        joyBaseR = min(dp(62f), fh * 0.17f)
        joyBaseCx = pad + joyBaseR + dp(12f)
        joyBaseCy = fh - pad - joyBaseR - dp(6f)
        joyKnobX = joyBaseCx
        joyKnobY = joyBaseCy

        // Driving steering buttons bottom-left
        val steerW = dp(76f)
        val steerH = dp(70f)
        steerLeftRect.set(pad + dp(6f), fh - pad - steerH - dp(8f), pad + dp(6f) + steerW, fh - pad - dp(8f))
        steerRightRect.set(steerLeftRect.right + dp(14f), steerLeftRect.top, steerLeftRect.right + dp(14f) + steerW, steerLeftRect.bottom)

        // Driving pedals bottom-right
        val gasW = dp(76f)
        val gasH = dp(110f)
        gasRect.set(fw - pad - gasW, fh - pad - gasH, fw - pad, fh - pad)
        val brakeW = dp(68f)
        val brakeH = dp(86f)
        brakeRect.set(gasRect.left - dp(14f) - brakeW, fh - pad - brakeH, gasRect.left - dp(14f), fh - pad)
        driftRect.set(brakeRect.left - dp(12f) - dp(62f), fh - pad - dp(54f), brakeRect.left - dp(12f), fh - pad)

        // On-foot action buttons bottom-right
        jumpRect.set(fw - pad - dp(72f), fh - pad - dp(72f), fw - pad, fh - pad)
        sprintRect.set(jumpRect.left - dp(12f) - dp(66f), fh - pad - dp(60f), jumpRect.left - dp(12f), fh - pad)

        // Context button (DRIVE / EXIT) + Horn + Lights
        carActionRect.set(fw - pad - dp(118f), gasRect.top - dp(54f), fw - pad, gasRect.top - dp(10f))
        hornRect.set(carActionRect.left - dp(10f) - dp(58f), carActionRect.top, carActionRect.left - dp(10f), carActionRect.bottom)
        lightsRect.set(hornRect.left - dp(10f) - dp(62f), carActionRect.top, hornRect.left - dp(10f), carActionRect.bottom)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        // Top-right toolbar
        drawToolbarPill(canvas, btnTimeRect, renderer.timeOfDay.label, 0xBB16202E.toInt(), 0xFFFFCA28.toInt())
        drawToolbarPill(canvas, btnCamRect, renderer.cameraMode.label, 0xBB16202E.toInt(), 0xFF64B5F6.toInt())
        drawToolbarPill(canvas, btnMuteRect, if (sound.muted) "MUTE" else "SFX", 0xBB16202E.toInt(), if (sound.muted) 0xFFEF5350.toInt() else 0xFF81C784.toInt())
        drawToolbarPill(canvas, btnResetRect, "RST", 0xBB16202E.toInt(), 0xFFCFD8DC.toInt())

        // Subtle FPS + hint badge
        textP.textSize = dp(11f)
        textP.textAlign = Paint.Align.RIGHT
        textP.color = 0xCCFFFFFF.toInt()
        canvas.drawText("${renderer.currentFps} FPS  •  Drag to look", btnResetRect.right, btnResetRect.bottom + dp(16f), textP)

        // Minimap GPS radar (always visible!)
        drawMiniMap(canvas)

        val driven = renderer.activeCar
        if (driven != null) {
            drawDrivingHud(canvas, driven)
        } else {
            drawOnFootHud(canvas)
        }

        // Full expanded open world map overlay if tapped!
        if (renderer.mapExpanded) {
            drawExpandedMap(canvas, w, h)
        }
    }

    private fun drawToolbarPill(canvas: Canvas, r: RectF, label: String, bg: Int, accent: Int) {
        fillP.color = bg
        canvas.drawRoundRect(r, dp(10f), dp(10f), fillP)
        strokeP.color = 0x55FFFFFF
        strokeP.strokeWidth = dp(1f)
        canvas.drawRoundRect(r, dp(10f), dp(10f), strokeP)
        fillP.color = accent
        canvas.drawCircle(r.left + dp(10f), r.centerY(), dp(3.2f), fillP)
        textP.color = Color.WHITE
        textP.textSize = dp(10.5f)
        textP.textAlign = Paint.Align.CENTER
        canvas.drawText(label, r.centerX() + dp(5f), r.centerY() + dp(4f), textP)
    }

    private fun drawMiniMap(canvas: Canvas) {
        val cx = miniMapCx
        val cy = miniMapCy
        val r = miniMapR
        val scale = r / 68f // world meters shown in radar radius
        val pPos = renderer.getPlayerWorldPos()
        val pYaw = renderer.getPlayerWorldYaw()

        // Outer subtle shadow ring
        fillP.color = 0xAA0C131C.toInt()
        canvas.drawCircle(cx, cy, r + dp(4f), fillP)

        canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Background grass green
        fillP.color = 0xFF335933.toInt()
        canvas.drawCircle(cx, cy, r, fillP)

        fun mx(wx: Float) = cx + (wx - pPos.x) * scale
        fun mz(wz: Float) = cy + (wz - pPos.z) * scale

        // Park zone
        val pr = renderer.world.parkRect
        fillP.color = 0xFF437D3E.toInt()
        canvas.drawRect(mx(pr.minX), mz(pr.minZ), mx(pr.maxX), mz(pr.maxZ), fillP)

        // Roads
        for (rd in renderer.world.roadRects) {
            fillP.color = rd.color
            canvas.drawRect(mx(rd.minX), mz(rd.minZ), mx(rd.maxX), mz(rd.maxZ), fillP)
        }

        // Pond water
        val pond = renderer.world.pondRect
        fillP.color = pond.color
        canvas.drawRect(mx(pond.minX), mz(pond.minZ), mx(pond.maxX), mz(pond.maxZ), fillP)

        // Buildings
        for (b in renderer.world.buildingRects) {
            fillP.color = b.color
            canvas.drawRect(mx(b.minX), mz(b.minZ), mx(b.maxX), mz(b.maxZ), fillP)
        }

        // Trees
        fillP.color = 0xCC224F20.toInt()
        for (t in renderer.world.treePoints) {
            val tx = mx(t.x); val tz = mz(t.z)
            if (hypot(tx - cx, tz - cy) < r + 4f) {
                canvas.drawCircle(tx, tz, (t.radius * scale * 0.7f).coerceAtLeast(1.8f), fillP)
            }
        }

        // Cars as bright colored dots
        for (c in renderer.cars) {
            val vx = mx(c.pos.x); val vz = mz(c.pos.z)
            fillP.color = Color.WHITE
            canvas.drawCircle(vx, vz, dp(4.2f), fillP)
            fillP.color = c.mapColor
            canvas.drawCircle(vx, vz, dp(3.0f), fillP)
        }

        // Player directional chevron at center
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate((pYaw * 57.29578f))
        arrowPath.reset()
        arrowPath.moveTo(0f, -dp(7.5f))
        arrowPath.lineTo(dp(5.5f), dp(6f))
        arrowPath.lineTo(0f, dp(3f))
        arrowPath.lineTo(-dp(5.5f), dp(6f))
        arrowPath.close()
        fillP.color = Color.WHITE
        canvas.drawPath(arrowPath, fillP)
        strokeP.color = 0xFF0D47A1.toInt()
        strokeP.strokeWidth = dp(1.2f)
        canvas.drawPath(arrowPath, strokeP)
        canvas.restore()

        canvas.restore()

        // Crisp bezel ring + North marker + TAP badge
        strokeP.color = 0xCC90CAF9.toInt()
        strokeP.strokeWidth = dp(2.2f)
        canvas.drawCircle(cx, cy, r, strokeP)

        fillP.color = 0xEE101926.toInt()
        canvas.drawCircle(cx, cy - r, dp(9f), fillP)
        textP.color = 0xFFFF5252.toInt()
        textP.textSize = dp(9.5f)
        textP.textAlign = Paint.Align.CENTER
        canvas.drawText("N", cx, cy - r + dp(3.5f), textP)

        textP.color = 0xCCFFFFFF.toInt()
        textP.textSize = dp(8.5f)
        canvas.drawText("MAP", cx, cy + r + dp(13f), textP)
    }

    private fun drawExpandedMap(canvas: Canvas, w: Float, h: Float) {
        fillP.color = 0xCC090F17.toInt()
        canvas.drawRect(0f, 0f, w, h, fillP)

        val size = min(w, h) * 0.78f
        val left = (w - size) * 0.5f
        val top = (h - size) * 0.5f
        val card = RectF(left - dp(12f), top - dp(32f), left + size + dp(12f), top + size + dp(20f))

        fillP.color = 0xFF121A24.toInt()
        canvas.drawRoundRect(card, dp(16f), dp(16f), fillP)
        strokeP.color = 0x8890CAF9.toInt()
        strokeP.strokeWidth = dp(2f)
        canvas.drawRoundRect(card, dp(16f), dp(16f), strokeP)

        textP.color = Color.WHITE
        textP.textSize = dp(14f)
        textP.textAlign = Paint.Align.CENTER
        canvas.drawText("OPEN WORLD MAP  (Tap to close)", w * 0.5f, top - dp(10f), textP)

        val worldSpan = 200f // [-100..+100]
        val scale = size / worldSpan
        val mapCx = left + size * 0.5f
        val mapCy = top + size * 0.5f
        fun mx(wx: Float) = mapCx + wx * scale
        fun mz(wz: Float) = mapCy + wz * scale

        canvas.save()
        canvas.clipRect(left, top, left + size, top + size)
        fillP.color = 0xFF315631.toInt()
        canvas.drawRect(left, top, left + size, top + size, fillP)

        val pr = renderer.world.parkRect
        fillP.color = 0xFF42803C.toInt()
        canvas.drawRect(mx(pr.minX), mz(pr.minZ), mx(pr.maxX), mz(pr.maxZ), fillP)

        for (rd in renderer.world.roadRects) {
            fillP.color = rd.color
            canvas.drawRect(mx(rd.minX), mz(rd.minZ), mx(rd.maxX), mz(rd.maxZ), fillP)
        }
        val pond = renderer.world.pondRect
        fillP.color = pond.color
        canvas.drawRect(mx(pond.minX), mz(pond.minZ), mx(pond.maxX), mz(pond.maxZ), fillP)

        for (b in renderer.world.buildingRects) {
            fillP.color = b.color
            canvas.drawRect(mx(b.minX), mz(b.minZ), mx(b.maxX), mz(b.maxZ), fillP)
        }

        fillP.color = 0xAA1F4E1E.toInt()
        for (t in renderer.world.treePoints) {
            canvas.drawCircle(mx(t.x), mz(t.z), (t.radius * scale).coerceAtLeast(2.2f), fillP)
        }

        // District labels
        textP.textSize = dp(9.5f)
        textP.color = 0xDDFFFFFF.toInt()
        canvas.drawText("DOWNTOWN", mx(-27f), mz(-27f), textP)
        canvas.drawText("CENTRAL PARK", mx(28f), mz(-42f), textP)
        canvas.drawText("LAKE", mx(28f), mz(-28f), textP)
        canvas.drawText("GAS STATION", mx(-17f), mz(17f), textP)
        canvas.drawText("APARTMENTS", mx(-36f), mz(30f), textP)
        canvas.drawText("RESIDENTIAL", mx(27f), mz(29f), textP)

        // Cars
        for (c in renderer.cars) {
            val vx = mx(c.pos.x); val vz = mz(c.pos.z)
            fillP.color = Color.WHITE
            canvas.drawCircle(vx, vz, dp(5.5f), fillP)
            fillP.color = c.mapColor
            canvas.drawCircle(vx, vz, dp(3.8f), fillP)
        }

        // Player arrow
        val pPos = renderer.getPlayerWorldPos()
        val pYaw = renderer.getPlayerWorldYaw()
        canvas.save()
        canvas.translate(mx(pPos.x), mz(pPos.z))
        canvas.rotate(pYaw * 57.29578f)
        arrowPath.reset()
        arrowPath.moveTo(0f, -dp(9f))
        arrowPath.lineTo(dp(6f), dp(7f))
        arrowPath.lineTo(0f, dp(3.5f))
        arrowPath.lineTo(-dp(6f), dp(7f))
        arrowPath.close()
        fillP.color = 0xFFFFFFFF.toInt()
        canvas.drawPath(arrowPath, fillP)
        canvas.restore()

        canvas.restore()
    }

    private fun drawOnFootHud(canvas: Canvas) {
        // Left virtual thumbstick
        fillP.color = 0x44FFFFFF
        canvas.drawCircle(joyBaseCx, joyBaseCy, joyBaseR, fillP)
        strokeP.color = 0x88FFFFFF.toInt()
        strokeP.strokeWidth = dp(2f)
        canvas.drawCircle(joyBaseCx, joyBaseCy, joyBaseR, strokeP)
        fillP.color = 0xBBFFFFFF.toInt()
        canvas.drawCircle(joyKnobX, joyKnobY, joyBaseR * 0.42f, fillP)

        // Jump button
        drawActionCircle(canvas, jumpRect, "JUMP", 0xAA1E88E5.toInt(), active = false)
        // Sprint button
        drawActionCircle(canvas, sprintRect, if (renderer.input.sprint) "RUN\nON" else "RUN", if (renderer.input.sprint) 0xDDFF9800.toInt() else 0xAA263238.toInt(), active = renderer.input.sprint)

        // Dynamic DRIVE button when near any car
        val near = renderer.nearestCar
        if (near != null) {
            val r = carActionRect
            fillP.color = 0xDD2E7D32.toInt()
            canvas.drawRoundRect(r, dp(12f), dp(12f), fillP)
            strokeP.color = 0xFFA5D6A7.toInt()
            strokeP.strokeWidth = dp(2f)
            canvas.drawRoundRect(r, dp(12f), dp(12f), strokeP)
            textP.color = Color.WHITE
            textP.textSize = dp(11.5f)
            textP.textAlign = Paint.Align.CENTER
            canvas.drawText("DRIVE ${near.name.substringBefore(' ')}", r.centerX(), r.centerY() + dp(4f), textP)
        }
    }

    private fun drawDrivingHud(canvas: Canvas, car: com.citydrive.openworld.game.CarEntity) {
        // Left / Right steer pads
        drawPedalRect(canvas, steerLeftRect, "◀", 0x991C2634.toInt(), renderer.input.steerLeft, 0xFF64B5F6.toInt())
        drawPedalRect(canvas, steerRightRect, "▶", 0x991C2634.toInt(), renderer.input.steerRight, 0xFF64B5F6.toInt())

        // Gas / Brake / Drift pedals
        drawPedalRect(canvas, gasRect, "GAS", 0xAA1B5E20.toInt(), renderer.input.gas, 0xFF66BB6A.toInt())
        drawPedalRect(canvas, brakeRect, "BRK\nREV", 0xAA7F1D1D.toInt(), renderer.input.brake, 0xFFEF5350.toInt())
        drawPedalRect(canvas, driftRect, "DRIFT", 0xAA5D4037.toInt(), renderer.input.handbrake, 0xFFFFB300.toInt())

        // Exit, Horn, Headlights buttons
        drawToolbarPill(canvas, carActionRect, "EXIT CAR", 0xCCC62828.toInt(), 0xFFFFCDD2.toInt())
        drawToolbarPill(canvas, hornRect, "HORN", 0xBB16202E.toInt(), 0xFFFFD54F.toInt())
        drawToolbarPill(canvas, lightsRect, if (car.headlightsOn) "LGT ON" else "LGT", 0xBB16202E.toInt(), if (car.headlightsOn) 0xFFFFF59D.toInt() else 0xFF78909C.toInt())

        // Sleek digital speedometer bottom-center
        val kmh = abs(car.speed * 3.6f).toInt()
        val gear = when {
            car.speed < -0.5f -> "R"
            kmh == 0 -> "N"
            else -> "D${(kmh / 24 + 1).coerceIn(1, 5)}"
        }
        val spW = dp(126f)
        val spH = dp(58f)
        val spR = RectF(width * 0.5f - spW * 0.5f, height - dp(16f) - spH, width * 0.5f + spW * 0.5f, height - dp(16f))
        fillP.color = 0xBB0F1722.toInt()
        canvas.drawRoundRect(spR, dp(14f), dp(14f), fillP)
        strokeP.color = 0x6690CAF9.toInt()
        strokeP.strokeWidth = dp(1.5f)
        canvas.drawRoundRect(spR, dp(14f), dp(14f), strokeP)

        textP.textAlign = Paint.Align.CENTER
        textP.color = Color.WHITE
        textP.textSize = dp(24f)
        canvas.drawText("$kmh", spR.centerX() - dp(10f), spR.centerY() + dp(6f), textP)
        textP.textSize = dp(10f)
        textP.color = 0xFF90CAF9.toInt()
        canvas.drawText("KM/H", spR.centerX() + dp(30f), spR.centerY() + dp(6f), textP)
        textP.textSize = dp(9.5f)
        textP.color = 0xFFFFCA28.toInt()
        canvas.drawText("${car.name}  •  $gear", spR.centerX(), spR.bottom - dp(8f), textP)
    }

    private fun drawActionCircle(canvas: Canvas, r: RectF, label: String, color: Int, active: Boolean) {
        fillP.color = color
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.5f, fillP)
        strokeP.color = if (active) Color.WHITE else 0x88FFFFFF.toInt()
        strokeP.strokeWidth = dp(2f)
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.5f, strokeP)
        textP.color = Color.WHITE
        textP.textSize = dp(11.5f)
        textP.textAlign = Paint.Align.CENTER
        val lines = label.split("\n")
        if (lines.size == 1) {
            canvas.drawText(lines[0], r.centerX(), r.centerY() + dp(4f), textP)
        } else {
            canvas.drawText(lines[0], r.centerX(), r.centerY() - dp(2f), textP)
            canvas.drawText(lines[1], r.centerX(), r.centerY() + dp(11f), textP)
        }
    }

    private fun drawPedalRect(canvas: Canvas, r: RectF, label: String, bg: Int, pressed: Boolean, accent: Int) {
        fillP.color = if (pressed) accent else bg
        canvas.drawRoundRect(r, dp(14f), dp(14f), fillP)
        strokeP.color = if (pressed) Color.WHITE else accent
        strokeP.strokeWidth = dp(2f)
        canvas.drawRoundRect(r, dp(14f), dp(14f), strokeP)
        textP.color = Color.WHITE
        textP.textSize = if (label.length == 1) dp(24f) else dp(12.5f)
        textP.textAlign = Paint.Align.CENTER
        val lines = label.split("\n")
        if (lines.size == 1) {
            canvas.drawText(lines[0], r.centerX(), r.centerY() + if (label.length == 1) dp(8f) else dp(5f), textP)
        } else {
            canvas.drawText(lines[0], r.centerX(), r.centerY() - dp(2f), textP)
            canvas.drawText(lines[1], r.centerX(), r.centerY() + dp(12f), textP)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val idx = event.actionIndex
        val pid = event.getPointerId(idx)
        val x = event.getX(idx)
        val y = event.getY(idx)

        // Tap anywhere closes expanded full-screen map
        if (renderer.mapExpanded) {
            if (action == MotionEvent.ACTION_DOWN) {
                renderer.mapExpanded = false
                invalidate()
            }
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // Tap minimap to open full map
                if (hypot(x - miniMapCx, y - miniMapCy) <= miniMapR + dp(6f)) {
                    renderer.mapExpanded = true
                    return true
                }
                // Top toolbar taps
                if (btnTimeRect.contains(x, y)) { renderer.cycleTimeOfDay(); return true }
                if (btnCamRect.contains(x, y)) { renderer.cycleCameraMode(); return true }
                if (btnMuteRect.contains(x, y)) { sound.muted = !sound.muted; return true }
                if (btnResetRect.contains(x, y)) { renderer.resetToSpawn(); return true }

                if (renderer.activeCar != null) {
                    when {
                        steerLeftRect.contains(x, y) -> { activeRectPointers[pid] = "L"; updateControlFlags(); return true }
                        steerRightRect.contains(x, y) -> { activeRectPointers[pid] = "R"; updateControlFlags(); return true }
                        gasRect.contains(x, y) -> { activeRectPointers[pid] = "GAS"; updateControlFlags(); return true }
                        brakeRect.contains(x, y) -> { activeRectPointers[pid] = "BRK"; updateControlFlags(); return true }
                        driftRect.contains(x, y) -> { activeRectPointers[pid] = "DRIFT"; updateControlFlags(); return true }
                        carActionRect.contains(x, y) -> { renderer.toggleEnterExitCar(); clearAllHeld(); return true }
                        hornRect.contains(x, y) -> { sound.playHorn(); return true }
                        lightsRect.contains(x, y) -> { renderer.toggleHeadlights(); return true }
                    }
                } else {
                    if (renderer.nearestCar != null && carActionRect.contains(x, y)) {
                        renderer.toggleEnterExitCar()
                        clearAllHeld()
                        return true
                    }
                    if (jumpRect.contains(x, y)) {
                        renderer.input.jumpQueued = true
                        return true
                    }
                    if (sprintRect.contains(x, y)) {
                        renderer.input.sprint = !renderer.input.sprint
                        return true
                    }
                    if (joyPointerId == -1 && hypot(x - joyBaseCx, y - joyBaseCy) <= joyBaseR * 1.65f) {
                        joyPointerId = pid
                        updateJoystick(x, y)
                        return true
                    }
                }

                // Fallback: drag to orbit 3D camera!
                if (camPointerId == -1) {
                    camPointerId = pid
                    lastCamX = x
                    lastCamY = y
                    return true
                }
            }

            MotionEvent.ACTION_MOVE -> {
                for (p in 0 until event.pointerCount) {
                    val curPid = event.getPointerId(p)
                    val px = event.getX(p)
                    val py = event.getY(p)
                    if (curPid == joyPointerId) {
                        updateJoystick(px, py)
                    } else if (curPid == camPointerId) {
                        val dx = px - lastCamX
                        val dy = py - lastCamY
                        lastCamX = px
                        lastCamY = py
                        renderer.input.cameraDragDeltaX += dx
                        renderer.input.cameraDragDeltaY += dy
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (pid == joyPointerId || action == MotionEvent.ACTION_CANCEL) {
                    joyPointerId = -1
                    joyKnobX = joyBaseCx
                    joyKnobY = joyBaseCy
                    renderer.input.joyX = 0f
                    renderer.input.joyY = 0f
                }
                if (pid == camPointerId || action == MotionEvent.ACTION_CANCEL) {
                    camPointerId = -1
                }
                if (action == MotionEvent.ACTION_CANCEL) {
                    activeRectPointers.clear()
                } else {
                    activeRectPointers.remove(pid)
                }
                updateControlFlags()
                return true
            }
        }
        return true
    }

    private fun updateJoystick(px: Float, py: Float) {
        val dx = px - joyBaseCx
        val dy = py - joyBaseCy
        val dist = hypot(dx, dy)
        val maxR = joyBaseR * 0.85f
        val clampedDist = min(dist, maxR)
        val nx = if (dist > 0.001f) dx / dist else 0f
        val ny = if (dist > 0.001f) dy / dist else 0f
        joyKnobX = joyBaseCx + nx * clampedDist
        joyKnobY = joyBaseCy + ny * clampedDist
        renderer.input.joyX = nx * (clampedDist / maxR)
        renderer.input.joyY = ny * (clampedDist / maxR)
    }

    private fun updateControlFlags() {
        val vals = activeRectPointers.values
        renderer.input.steerLeft = "L" in vals
        renderer.input.steerRight = "R" in vals
        renderer.input.gas = "GAS" in vals
        renderer.input.brake = "BRK" in vals
        renderer.input.handbrake = "DRIFT" in vals
    }

    private fun clearAllHeld() {
        activeRectPointers.clear()
        joyPointerId = -1
        camPointerId = -1
        joyKnobX = joyBaseCx
        joyKnobY = joyBaseCy
        renderer.input.joyX = 0f
        renderer.input.joyY = 0f
        renderer.input.sprint = false
        updateControlFlags()
    }
}
