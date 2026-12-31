package com.citydrive.openworld.game

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class TimeOfDay(val label: String) {
    DAY("DAY"),
    SUNSET("SUNSET"),
    NIGHT("NIGHT")
}

enum class CameraMode(val label: String) {
    CHASE("CHASE"),
    FAR("FAR"),
    HOOD("HOOD")
}

class GameInput {
    @Volatile var joyX = 0f
    @Volatile var joyY = 0f
    @Volatile var sprint = false
    @Volatile var jumpQueued = false
    @Volatile var gas = false
    @Volatile var brake = false
    @Volatile var steerLeft = false
    @Volatile var steerRight = false
    @Volatile var handbrake = false
    @Volatile var cameraDragDeltaX = 0f
    @Volatile var cameraDragDeltaY = 0f
}

class GameWorldRenderer(
    private val sound: EngineSound,
    private val onHudUpdated: () -> Unit
) : GLSurfaceView.Renderer {

    val input = GameInput()
    val world = WorldData()
    val player = CharacterEntity(Vec3(-1.8f, 0f, 12.5f), 0f)
    val cars = mutableListOf<CarEntity>()

    @Volatile var activeCar: CarEntity? = null
    @Volatile var nearestCar: CarEntity? = null
    @Volatile var timeOfDay = TimeOfDay.DAY
    @Volatile var cameraMode = CameraMode.CHASE
    @Volatile var currentFps = 60
    @Volatile var mapExpanded = false

    // Camera state
    var camYaw = 0f
    var camPitch = 0.24f
    private val camPos = Vec3(0f, 5f, 20f)
    private val camTarget = Vec3(0f, 1.5f, 12f)
    private var lastUserDragTime = 0f

    // Timing
    private var lastNano = 0L
    private var totalTime = 0f
    private var fpsTimer = 0f
    private var fpsCount = 0

    // Shaders & textures
    private var worldProg = 0
    private var skyProg = 0
    private var waterProg = 0
    private var shadowProg = 0
    private lateinit var textures: TexturePack
    private lateinit var skyDomeMesh: Mesh

    // Matrices (preallocated)
    private val projMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val vpMat = FloatArray(16)
    private val modelMat = FloatArray(16)
    private val mvpMat = FloatArray(16)
    private val normalMat = FloatArray(9)
    private val skyVpMat = FloatArray(16)
    private var viewportW = 1280
    private var viewportH = 720

    // Cached world shader uniform locations
    private var uWorldMVP = 0
    private var uWorldModel = 0
    private var uWorldNormalMat = 0
    private var uWorldTex = 0
    private var uWorldUseTex = 0
    private var uWorldCamPos = 0
    private var uWorldSunDir = 0
    private var uWorldSunColor = 0
    private var uWorldSkyAmb = 0
    private var uWorldGndAmb = 0
    private var uWorldFogColor = 0
    private var uWorldFogDensity = 0
    private var uWorldSpecStr = 0
    private var uWorldShininess = 0
    private var uWorldEmissive = 0
    private var uWorldNightFactor = 0
    private var uWorldIsBuildingTex = 0
    private var uWorldHeadOn = 0
    private var uWorldHeadPos = 0
    private var uWorldHeadDir = 0
    private var uWorldHeadColor = 0

    // Sky uniforms
    private var uSkyVP = 0
    private var uSkySunDir = 0
    private var uSkyZenith = 0
    private var uSkyHorizon = 0
    private var uSkySunCol = 0
    private var uSkyTime = 0
    private var uSkyNight = 0

    // Water uniforms
    private var uWaterMVP = 0
    private var uWaterTime = 0
    private var uWaterCamPos = 0
    private var uWaterSunDir = 0
    private var uWaterSunCol = 0
    private var uWaterSkyCol = 0
    private var uWaterFogCol = 0
    private var uWaterFogDensity = 0

    // Shadow uniforms
    private var uShadowMVP = 0
    private var uShadowAlpha = 0

    init {
        cars.add(CarEntity("Crimson GT", CarStyle.COUPE, Vec3(3.2f, 0f, 11.5f), 0f, 0.86f, 0.14f, 0.15f, 0xFFE53935.toInt()))
        cars.add(CarEntity("Azure Sedan", CarStyle.SEDAN, Vec3(-3.3f, 0f, -18f), PI.toFloat(), 0.16f, 0.44f, 0.86f, 0xFF1E88E5.toInt()))
        cars.add(CarEntity("Pearl SUV", CarStyle.SUV, Vec3(24f, 0f, 3.2f), (-PI / 2.0).toFloat(), 0.94f, 0.94f, 0.96f, 0xFFECEFF1.toInt()))
        cars.add(CarEntity("Solar Coupe", CarStyle.COUPE, Vec3(-28f, 0f, -3.2f), (PI / 2.0).toFloat(), 0.96f, 0.72f, 0.10f, 0xFFFFB300.toInt()))
    }

    fun getPlayerWorldPos(): Vec3 = activeCar?.pos ?: player.pos
    fun getPlayerWorldYaw(): Float = activeCar?.yaw ?: player.yaw

    fun cycleTimeOfDay() {
        val all = TimeOfDay.values()
        timeOfDay = all[(timeOfDay.ordinal + 1) % all.size]
    }

    fun cycleCameraMode() {
        val all = CameraMode.values()
        cameraMode = all[(cameraMode.ordinal + 1) % all.size]
    }

    fun toggleHeadlights() {
        activeCar?.let { it.headlightsOn = !it.headlightsOn }
    }

    fun toggleEnterExitCar(): Boolean {
        val cur = activeCar
        if (cur != null) {
            // Exit car
            val exitPos = cur.getDoorExitPosition()
            player.pos.x = exitPos.x
            player.pos.z = exitPos.z
            player.pos.y = world.getGroundHeight(exitPos.x, exitPos.z)
            player.yaw = cur.yaw
            player.moveSpeed = 0f
            activeCar = null
            sound.inCar = false
            sound.carSpeedRatio = 0f
            sound.playDoor()
            if (cameraMode == CameraMode.HOOD) cameraMode = CameraMode.CHASE
            return false
        } else {
            val near = findNearestCar(4.8f) ?: return false
            activeCar = near
            camYaw = near.yaw
            sound.inCar = true
            sound.playDoor()
            return true
        }
    }

    fun resetToSpawn() {
        activeCar?.speed = 0f
        activeCar = null
        sound.inCar = false
        player.pos.x = -1.8f; player.pos.y = 0f; player.pos.z = 12.5f
        player.yaw = 0f
        camYaw = 0f
        cars[0].pos.x = 3.2f; cars[0].pos.y = 0f; cars[0].pos.z = 11.5f; cars[0].yaw = 0f; cars[0].speed = 0f
    }

    private fun findNearestCar(maxDist: Float): CarEntity? {
        var best: CarEntity? = null
        var bestD = maxDist
        for (c in cars) {
            val d = (c.pos - player.pos).length()
            if (d < bestD) {
                bestD = d
                best = c
            }
        }
        return best
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glClearColor(0.45f, 0.68f, 0.92f, 1f)

        worldProg = Shaders.compileProgram(Shaders.WORLD_VERT, Shaders.WORLD_FRAG)
        skyProg = Shaders.compileProgram(Shaders.SKY_VERT, Shaders.SKY_FRAG)
        waterProg = Shaders.compileProgram(Shaders.WATER_VERT, Shaders.WATER_FRAG)
        shadowProg = Shaders.compileProgram(Shaders.SHADOW_VERT, Shaders.SHADOW_FRAG)

        cacheUniforms()
        textures = ProceduralTextures.loadAll()

        val skyB = MeshBuilder(2048)
        skyB.sphere(0f, 0f, 0f, 1f, 1f, 1f, 14, 24, 1f, 1f, 1f, insideOut = true)
        skyDomeMesh = skyB.build()

        world.buildAll()
        player.buildMeshes()
        for (c in cars) c.buildMeshes()

        lastNano = System.nanoTime()
    }

    private fun cacheUniforms() {
        uWorldMVP = GLES30.glGetUniformLocation(worldProg, "uMVP")
        uWorldModel = GLES30.glGetUniformLocation(worldProg, "uModel")
        uWorldNormalMat = GLES30.glGetUniformLocation(worldProg, "uNormalMat")
        uWorldTex = GLES30.glGetUniformLocation(worldProg, "uTex")
        uWorldUseTex = GLES30.glGetUniformLocation(worldProg, "uUseTex")
        uWorldCamPos = GLES30.glGetUniformLocation(worldProg, "uCamPos")
        uWorldSunDir = GLES30.glGetUniformLocation(worldProg, "uSunDir")
        uWorldSunColor = GLES30.glGetUniformLocation(worldProg, "uSunColor")
        uWorldSkyAmb = GLES30.glGetUniformLocation(worldProg, "uSkyAmbient")
        uWorldGndAmb = GLES30.glGetUniformLocation(worldProg, "uGroundAmbient")
        uWorldFogColor = GLES30.glGetUniformLocation(worldProg, "uFogColor")
        uWorldFogDensity = GLES30.glGetUniformLocation(worldProg, "uFogDensity")
        uWorldSpecStr = GLES30.glGetUniformLocation(worldProg, "uSpecStrength")
        uWorldShininess = GLES30.glGetUniformLocation(worldProg, "uShininess")
        uWorldEmissive = GLES30.glGetUniformLocation(worldProg, "uEmissive")
        uWorldNightFactor = GLES30.glGetUniformLocation(worldProg, "uNightFactor")
        uWorldIsBuildingTex = GLES30.glGetUniformLocation(worldProg, "uIsBuildingTex")
        uWorldHeadOn = GLES30.glGetUniformLocation(worldProg, "uHeadlightOn")
        uWorldHeadPos = GLES30.glGetUniformLocation(worldProg, "uHeadPos")
        uWorldHeadDir = GLES30.glGetUniformLocation(worldProg, "uHeadDir")
        uWorldHeadColor = GLES30.glGetUniformLocation(worldProg, "uHeadColor")

        uSkyVP = GLES30.glGetUniformLocation(skyProg, "uVP")
        uSkySunDir = GLES30.glGetUniformLocation(skyProg, "uSunDir")
        uSkyZenith = GLES30.glGetUniformLocation(skyProg, "uZenithColor")
        uSkyHorizon = GLES30.glGetUniformLocation(skyProg, "uHorizonColor")
        uSkySunCol = GLES30.glGetUniformLocation(skyProg, "uSunColor")
        uSkyTime = GLES30.glGetUniformLocation(skyProg, "uTime")
        uSkyNight = GLES30.glGetUniformLocation(skyProg, "uNightFactor")

        uWaterMVP = GLES30.glGetUniformLocation(waterProg, "uMVP")
        uWaterTime = GLES30.glGetUniformLocation(waterProg, "uTime")
        uWaterCamPos = GLES30.glGetUniformLocation(waterProg, "uCamPos")
        uWaterSunDir = GLES30.glGetUniformLocation(waterProg, "uSunDir")
        uWaterSunCol = GLES30.glGetUniformLocation(waterProg, "uSunColor")
        uWaterSkyCol = GLES30.glGetUniformLocation(waterProg, "uSkyColor")
        uWaterFogCol = GLES30.glGetUniformLocation(waterProg, "uFogColor")
        uWaterFogDensity = GLES30.glGetUniformLocation(waterProg, "uFogDensity")

        uShadowMVP = GLES30.glGetUniformLocation(shadowProg, "uMVP")
        uShadowAlpha = GLES30.glGetUniformLocation(shadowProg, "uAlpha")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastNano) * 1e-9f).coerceIn(0.001f, 0.05f)
        lastNano = now
        totalTime += dt

        fpsCount++
        fpsTimer += dt
        if (fpsTimer >= 0.5f) {
            currentFps = (fpsCount / fpsTimer).toInt().coerceAtLeast(1)
            fpsCount = 0
            fpsTimer = 0f
        }

        updateSimulation(dt)
        renderScene()
        onHudUpdated()
    }

    private fun updateSimulation(dt: Float) {
        // Consume camera drag deltas from touch surface
        val dx = input.cameraDragDeltaX
        val dy = input.cameraDragDeltaY
        input.cameraDragDeltaX = 0f
        input.cameraDragDeltaY = 0f
        if (abs(dx) > 0.01f || abs(dy) > 0.01f) {
            camYaw += dx * 0.0055f
            camPitch = Math3D.clamp(camPitch + dy * 0.0045f, 0.06f, 0.72f)
            lastUserDragTime = totalTime
        }

        val driven = activeCar
        if (driven != null) {
            val throttle = (if (input.gas) 1f else 0f) - (if (input.brake) 1f else 0f)
            val steer = (if (input.steerRight) 1f else 0f) - (if (input.steerLeft) 1f else 0f)
            val impact = driven.update(dt, throttle, steer, input.handbrake, world, cars)
            if (impact > 2.5f) sound.playBump(impact)
            sound.carSpeedRatio = (abs(driven.speed) / driven.maxSpeed).coerceIn(0f, 1f)
            nearestCar = null

            // Auto-align chase cam gently behind car when user isn't orbiting
            if (totalTime - lastUserDragTime > 1.8f && abs(driven.speed) > 1.0f) {
                val followTargetYaw = if (driven.speed >= -0.5f) driven.yaw else driven.yaw + PI.toFloat()
                camYaw = Math3D.lerpAngleRad(camYaw, followTargetYaw, Math3D.clamp(dt * 4.2f, 0f, 1f))
            }
        } else {
            val jumped = input.jumpQueued
            input.jumpQueued = false
            val stepped = player.update(dt, input.joyX, input.joyY, camYaw, input.sprint, jumped, world, cars)
            if (stepped) sound.playStep()
            nearestCar = findNearestCar(4.8f)
        }

        // Update dynamic camera position & FOV
        val aspect = viewportW.toFloat() / viewportH.toFloat()
        val speedRatio = driven?.let { (abs(it.speed) / it.maxSpeed).coerceIn(0f, 1f) } ?: 0f
        val fov = if (driven != null) 58f + speedRatio * 14f else 56f
        Matrix.perspectiveM(projMat, 0, fov, aspect, 0.25f, 460f)

        if (driven != null && cameraMode == CameraMode.HOOD) {
            val fwd = driven.getForwardDir()
            camPos.x = driven.pos.x + fwd.x * 0.45f
            camPos.y = driven.pos.y + 1.52f
            camPos.z = driven.pos.z + fwd.z * 0.45f
            camTarget.x = camPos.x + fwd.x * 20f
            camTarget.y = camPos.y - 0.8f
            camTarget.z = camPos.z + fwd.z * 20f
        } else {
            val focus = driven?.pos ?: player.pos
            val dist = when {
                driven != null && cameraMode == CameraMode.FAR -> 11.5f + speedRatio * 2.4f
                driven != null -> 7.6f + speedRatio * 1.9f
                cameraMode == CameraMode.FAR -> 8.2f
                else -> 5.4f
            }
            val targetHeight = if (driven != null) 1.55f else 1.65f
            val targetX = focus.x
            val targetY = focus.y + targetHeight
            val targetZ = focus.z

            val horiz = cos(camPitch) * dist
            val desiredX = targetX - sin(camYaw) * horiz
            val desiredZ = targetZ + cos(camYaw) * horiz
            val terrainBelow = world.getGroundHeight(desiredX, desiredZ)
            val desiredY = maxOf(targetY + sin(camPitch) * dist, terrainBelow + 1.2f)

            val smooth = Math3D.clamp(dt * 11f, 0f, 1f)
            camPos.x = Math3D.lerp(camPos.x, desiredX, smooth)
            camPos.y = Math3D.lerp(camPos.y, desiredY, smooth)
            camPos.z = Math3D.lerp(camPos.z, desiredZ, smooth)
            camTarget.x = Math3D.lerp(camTarget.x, targetX, Math3D.clamp(dt * 14f, 0f, 1f))
            camTarget.y = Math3D.lerp(camTarget.y, targetY, Math3D.clamp(dt * 14f, 0f, 1f))
            camTarget.z = Math3D.lerp(camTarget.z, targetZ, Math3D.clamp(dt * 14f, 0f, 1f))
        }

        Matrix.setLookAtM(viewMat, 0, camPos.x, camPos.y, camPos.z, camTarget.x, camTarget.y, camTarget.z, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMat, 0, projMat, 0, viewMat, 0)
    }

    private fun renderScene() {
        // Atmosphere parameters per time of day
        val sunDir: FloatArray
        val sunColor: FloatArray
        val skyAmb: FloatArray
        val gndAmb: FloatArray
        val zenith: FloatArray
        val horizon: FloatArray
        val fogDensity: Float
        val nightFactor: Float

        when (timeOfDay) {
            TimeOfDay.DAY -> {
                sunDir = floatArrayOf(0.45f, 0.72f, 0.38f)
                sunColor = floatArrayOf(1.18f, 1.12f, 0.98f)
                skyAmb = floatArrayOf(0.50f, 0.62f, 0.80f)
                gndAmb = floatArrayOf(0.28f, 0.27f, 0.22f)
                zenith = floatArrayOf(0.18f, 0.44f, 0.82f)
                horizon = floatArrayOf(0.72f, 0.84f, 0.94f)
                fogDensity = 0.0036f
                nightFactor = 0.0f
            }
            TimeOfDay.SUNSET -> {
                sunDir = floatArrayOf(0.68f, 0.16f, -0.58f)
                sunColor = floatArrayOf(1.38f, 0.68f, 0.36f)
                skyAmb = floatArrayOf(0.44f, 0.32f, 0.48f)
                gndAmb = floatArrayOf(0.22f, 0.15f, 0.12f)
                zenith = floatArrayOf(0.16f, 0.18f, 0.42f)
                horizon = floatArrayOf(0.92f, 0.50f, 0.30f)
                fogDensity = 0.0044f
                nightFactor = 0.42f
            }
            TimeOfDay.NIGHT -> {
                sunDir = floatArrayOf(-0.32f, 0.58f, -0.60f)
                sunColor = floatArrayOf(0.26f, 0.34f, 0.52f)
                skyAmb = floatArrayOf(0.13f, 0.18f, 0.30f)
                gndAmb = floatArrayOf(0.08f, 0.08f, 0.11f)
                zenith = floatArrayOf(0.03f, 0.05f, 0.13f)
                horizon = floatArrayOf(0.11f, 0.14f, 0.24f)
                fogDensity = 0.0052f
                nightFactor = 1.0f
            }
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 1. World lit pass
        GLES30.glUseProgram(worldProg)
        GLES30.glUniform3f(uWorldCamPos, camPos.x, camPos.y, camPos.z)
        GLES30.glUniform3f(uWorldSunDir, sunDir[0], sunDir[1], sunDir[2])
        GLES30.glUniform3f(uWorldSunColor, sunColor[0], sunColor[1], sunColor[2])
        GLES30.glUniform3f(uWorldSkyAmb, skyAmb[0], skyAmb[1], skyAmb[2])
        GLES30.glUniform3f(uWorldGndAmb, gndAmb[0], gndAmb[1], gndAmb[2])
        GLES30.glUniform3f(uWorldFogColor, horizon[0], horizon[1], horizon[2])
        GLES30.glUniform1f(uWorldFogDensity, fogDensity)
        GLES30.glUniform1f(uWorldNightFactor, nightFactor)
        GLES30.glUniform1i(uWorldTex, 0)

        // Active car headlight spotlight shining ahead
        val hCar = activeCar ?: cars[0]
        val hActive = hCar.headlightsOn && (timeOfDay != TimeOfDay.DAY)
        GLES30.glUniform1f(uWorldHeadOn, if (hActive) 1f else 0f)
        if (hActive) {
            val hp = hCar.getHeadlightWorldPos()
            val hd = hCar.getForwardDir()
            GLES30.glUniform3f(uWorldHeadPos, hp.x, hp.y, hp.z)
            GLES30.glUniform3f(uWorldHeadDir, hd.x, -0.14f, hd.z)
            GLES30.glUniform3f(uWorldHeadColor, 1.0f, 0.96f, 0.84f)
        }

        // Identity transform for static world batches
        Matrix.setIdentityM(modelMat, 0)
        setIdentityNormalMat()
        uploadTransform()

        // Ground terrain & grass
        drawWorldMesh(world.terrainMesh, textures.grass, useTex = 1f, spec = 0.05f, shininess = 12f)
        // Asphalt roads (with polygon offset to prevent Z-fighting)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(-1f, -1f)
        drawWorldMesh(world.asphaltMesh, textures.asphalt, useTex = 1f, spec = 0.16f, shininess = 24f)
        GLES30.glPolygonOffset(-2f, -2f)
        drawWorldMesh(world.roadPaintMesh, textures.white, useTex = 0f, spec = 0.10f, shininess = 16f)
        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)

        // Sidewalks
        drawWorldMesh(world.sidewalkMesh, textures.sidewalk, useTex = 1f, spec = 0.08f, shininess = 16f)

        // Buildings (window emissive mask glows warmly at dusk/night!)
        drawWorldMesh(world.glassBuildingMesh, textures.glassTower, useTex = 1f, spec = 0.65f, shininess = 64f, isBuilding = 1f)
        drawWorldMesh(world.brickBuildingMesh, textures.brickApartment, useTex = 1f, spec = 0.12f, shininess = 18f, isBuilding = 1f)
        drawWorldMesh(world.shopBuildingMesh, textures.commercialShop, useTex = 1f, spec = 0.15f, shininess = 20f, isBuilding = 1f)
        drawWorldMesh(world.houseBuildingMesh, textures.housePlaster, useTex = 1f, spec = 0.08f, shininess = 16f, isBuilding = 1f)
        drawWorldMesh(world.roofMesh, textures.roofTile, useTex = 1f, spec = 0.12f, shininess = 18f)
        drawWorldMesh(world.trimMesh, textures.white, useTex = 0f, spec = 0.28f, shininess = 32f)

        // Glowing lamps, beacons & gas canopy sign
        val lampGlow = if (timeOfDay == TimeOfDay.DAY) 0.25f else if (timeOfDay == TimeOfDay.SUNSET) 0.85f else 1.55f
        drawWorldMesh(world.emissiveLampMesh, textures.white, useTex = 0f, spec = 0.1f, shininess = 10f, emissive = lampGlow)

        // Trees
        drawWorldMesh(world.barkMesh, textures.bark, useTex = 1f, spec = 0.05f, shininess = 8f)
        drawWorldMesh(world.foliageMesh, textures.foliage, useTex = 1f, spec = 0.08f, shininess = 10f)

        // 2. Driveable cars
        for (car in cars) {
            renderCar(car, nightFactor)
        }

        // 3. Articulated player character (hidden when inside a car)
        if (activeCar == null) {
            renderCharacter(player)
        }

        // 4. Shimmering animated lake water
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(waterProg)
        GLES30.glUniformMatrix4fv(uWaterMVP, 1, false, vpMat, 0)
        GLES30.glUniform1f(uWaterTime, totalTime)
        GLES30.glUniform3f(uWaterCamPos, camPos.x, camPos.y, camPos.z)
        GLES30.glUniform3f(uWaterSunDir, sunDir[0], sunDir[1], sunDir[2])
        GLES30.glUniform3f(uWaterSunCol, sunColor[0], sunColor[1], sunColor[2])
        GLES30.glUniform3f(uWaterSkyCol, zenith[0], zenith[1], zenith[2])
        GLES30.glUniform3f(uWaterFogCol, horizon[0], horizon[1], horizon[2])
        GLES30.glUniform1f(uWaterFogDensity, fogDensity)
        world.waterMesh.draw()

        // 5. Soft contact shadow decals under trees, cars, and character
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(shadowProg)
        val shadowBaseAlpha = when (timeOfDay) {
            TimeOfDay.DAY -> 0.42f
            TimeOfDay.SUNSET -> 0.34f
            TimeOfDay.NIGHT -> 0.24f
        }
        // Tree shadows
        GLES30.glUniform1f(uShadowAlpha, shadowBaseAlpha * 0.8f)
        for (tp in world.treeShadowPositions) {
            if ((tp.x - camPos.x) * (tp.x - camPos.x) + (tp.z - camPos.z) * (tp.z - camPos.z) > 95f * 95f) continue
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, tp.x, tp.y + 0.04f, tp.z)
            Matrix.scaleM(modelMat, 0, 5.4f, 1f, 5.4f)
            Matrix.multiplyMM(mvpMat, 0, vpMat, 0, modelMat, 0)
            GLES30.glUniformMatrix4fv(uShadowMVP, 1, false, mvpMat, 0)
            world.shadowQuadMesh.draw()
        }
        // Car shadows
        GLES30.glUniform1f(uShadowAlpha, shadowBaseAlpha * 1.25f)
        for (c in cars) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, c.pos.x, c.pos.y + 0.055f, c.pos.z)
            Matrix.rotateM(modelMat, 0, -c.yaw * 57.29578f, 0f, 1f, 0f)
            Matrix.scaleM(modelMat, 0, 2.75f, 1f, 5.2f)
            Matrix.multiplyMM(mvpMat, 0, vpMat, 0, modelMat, 0)
            GLES30.glUniformMatrix4fv(uShadowMVP, 1, false, mvpMat, 0)
            world.shadowQuadMesh.draw()
        }
        // Player shadow
        if (activeCar == null) {
            val gY = world.getGroundHeight(player.pos.x, player.pos.z)
            val heightOff = (player.pos.y - gY).coerceIn(0f, 3f)
            val shScale = (1.15f - heightOff * 0.22f).coerceAtLeast(0.5f)
            GLES30.glUniform1f(uShadowAlpha, shadowBaseAlpha * 1.05f * (1f - heightOff * 0.25f))
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, player.pos.x, gY + 0.055f, player.pos.z)
            Matrix.scaleM(modelMat, 0, shScale, 1f, shScale)
            Matrix.multiplyMM(mvpMat, 0, vpMat, 0, modelMat, 0)
            GLES30.glUniformMatrix4fv(uShadowMVP, 1, false, mvpMat, 0)
            world.shadowQuadMesh.draw()
        }
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)

        // 6. Atmospheric sky dome drawn last at depth = 1.0 (only fills background pixels)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glUseProgram(skyProg)
        // Copy view matrix with zero translation
        val rotView = viewMat.copyOf()
        rotView[12] = 0f; rotView[13] = 0f; rotView[14] = 0f
        Matrix.multiplyMM(skyVpMat, 0, projMat, 0, rotView, 0)
        GLES30.glUniformMatrix4fv(uSkyVP, 1, false, skyVpMat, 0)
        GLES30.glUniform3f(uSkySunDir, sunDir[0], sunDir[1], sunDir[2])
        GLES30.glUniform3f(uSkyZenith, zenith[0], zenith[1], zenith[2])
        GLES30.glUniform3f(uSkyHorizon, horizon[0], horizon[1], horizon[2])
        GLES30.glUniform3f(uSkySunCol, sunColor[0], sunColor[1], sunColor[2])
        GLES30.glUniform1f(uSkyTime, totalTime)
        GLES30.glUniform1f(uSkyNight, nightFactor)
        skyDomeMesh.draw()
        GLES30.glDepthFunc(GLES30.GL_LESS)
    }

    private fun renderCar(car: CarEntity, nightFactor: Float) {
        GLES30.glUseProgram(worldProg)
        // Body transform with suspension pitch & roll
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, car.pos.x, car.pos.y, car.pos.z)
        Matrix.rotateM(modelMat, 0, -car.yaw * 57.29578f, 0f, 1f, 0f)
        val bodyBase = modelMat.copyOf()
        Matrix.rotateM(modelMat, 0, car.bodyPitch * 57.29578f, 1f, 0f, 0f)
        Matrix.rotateM(modelMat, 0, car.bodyRoll * 57.29578f, 0f, 0f, 1f)
        computeNormalMatFromModel()
        uploadTransform()

        // Glossy metallic painted car body
        drawWorldMesh(car.bodyMesh, textures.white, useTex = 0f, spec = 0.78f, shininess = 56f)
        // Reflective dark glass cabin
        drawWorldMesh(car.glassMesh, textures.white, useTex = 0f, spec = 0.95f, shininess = 96f)
        // Headlights
        val headEmissive = if (car.headlightsOn && nightFactor > 0.1f) 1.8f else if (car.headlightsOn) 0.45f else 0.0f
        drawWorldMesh(car.headlightMesh, textures.white, useTex = 0f, spec = 0.5f, shininess = 32f, emissive = headEmissive)
        // Taillights / bright brake glow
        val tailEmissive = if (car.isBraking) 1.85f else if (nightFactor > 0.1f) 0.85f else 0.25f
        drawWorldMesh(car.taillightMesh, textures.white, useTex = 0f, spec = 0.3f, shininess = 20f, emissive = tailEmissive)

        // 4 spinning wheels (front 2 also pivot for steering!)
        for ((idx, wOff) in car.wheelOffsets.withIndex()) {
            System.arraycopy(bodyBase, 0, modelMat, 0, 16)
            Matrix.translateM(modelMat, 0, wOff.x, wOff.y, wOff.z)
            if (idx < 2) {
                Matrix.rotateM(modelMat, 0, -car.steerAngle * 57.29578f, 0f, 1f, 0f)
            }
            Matrix.rotateM(modelMat, 0, car.wheelSpin * 57.29578f, 1f, 0f, 0f)
            computeNormalMatFromModel()
            uploadTransform()
            drawWorldMesh(car.wheelMesh, textures.white, useTex = 0f, spec = 0.35f, shininess = 28f)
        }
    }

    private fun renderCharacter(ch: CharacterEntity) {
        GLES30.glUseProgram(worldProg)
        val swingAmp = if (ch.isSprinting) 42f else 28f
        val swing = sin(ch.walkPhase) * swingAmp * (ch.moveSpeed / 5.2f).coerceIn(0f, 1.15f)
        val bob = abs(sin(ch.walkPhase)) * 0.045f * (ch.moveSpeed / 5.2f).coerceIn(0f, 1f)

        val root = FloatArray(16)
        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, ch.pos.x, ch.pos.y + bob, ch.pos.z)
        Matrix.rotateM(root, 0, -ch.yaw * 57.29578f, 0f, 1f, 0f)

        // Torso
        System.arraycopy(root, 0, modelMat, 0, 16)
        Matrix.translateM(modelMat, 0, 0f, 0.72f, 0f)
        computeNormalMatFromModel(); uploadTransform()
        drawWorldMesh(ch.torsoMesh, textures.white, useTex = 0f, spec = 0.14f, shininess = 18f)

        // Head
        System.arraycopy(root, 0, modelMat, 0, 16)
        Matrix.translateM(modelMat, 0, 0f, 1.32f, 0f)
        computeNormalMatFromModel(); uploadTransform()
        drawWorldMesh(ch.headMesh, textures.white, useTex = 0f, spec = 0.10f, shininess = 12f)

        // Left & Right Arms (swing opposite to legs)
        for (side in listOf(-1f, 1f)) {
            System.arraycopy(root, 0, modelMat, 0, 16)
            Matrix.translateM(modelMat, 0, side * 0.30f, 1.24f, 0f)
            Matrix.rotateM(modelMat, 0, side * swing, 1f, 0f, 0f)
            computeNormalMatFromModel(); uploadTransform()
            drawWorldMesh(ch.armMesh, textures.white, useTex = 0f, spec = 0.12f, shininess = 16f)
        }

        // Left & Right Legs
        for (side in listOf(-1f, 1f)) {
            System.arraycopy(root, 0, modelMat, 0, 16)
            Matrix.translateM(modelMat, 0, side * 0.12f, 0.68f, 0f)
            Matrix.rotateM(modelMat, 0, -side * swing, 1f, 0f, 0f)
            computeNormalMatFromModel(); uploadTransform()
            drawWorldMesh(ch.legMesh, textures.white, useTex = 0f, spec = 0.10f, shininess = 14f)
        }
    }

    private fun drawWorldMesh(
        mesh: Mesh,
        texId: Int,
        useTex: Float,
        spec: Float,
        shininess: Float,
        emissive: Float = 0f,
        isBuilding: Float = 0f
    ) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glUniform1f(uWorldUseTex, useTex)
        GLES30.glUniform1f(uWorldSpecStr, spec)
        GLES30.glUniform1f(uWorldShininess, shininess)
        GLES30.glUniform1f(uWorldEmissive, emissive)
        GLES30.glUniform1f(uWorldIsBuildingTex, isBuilding)
        mesh.draw()
    }

    private fun uploadTransform() {
        Matrix.multiplyMM(mvpMat, 0, vpMat, 0, modelMat, 0)
        GLES30.glUniformMatrix4fv(uWorldMVP, 1, false, mvpMat, 0)
        GLES30.glUniformMatrix4fv(uWorldModel, 1, false, modelMat, 0)
        GLES30.glUniformMatrix3fv(uWorldNormalMat, 1, false, normalMat, 0)
    }

    private fun setIdentityNormalMat() {
        normalMat[0] = 1f; normalMat[1] = 0f; normalMat[2] = 0f
        normalMat[3] = 0f; normalMat[4] = 1f; normalMat[5] = 0f
        normalMat[6] = 0f; normalMat[7] = 0f; normalMat[8] = 1f
    }

    /** Extract upper-left 3x3 rotation (unit-scale model matrices). */
    private fun computeNormalMatFromModel() {
        normalMat[0] = modelMat[0]; normalMat[1] = modelMat[1]; normalMat[2] = modelMat[2]
        normalMat[3] = modelMat[4]; normalMat[4] = modelMat[5]; normalMat[5] = modelMat[6]
        normalMat[6] = modelMat[8]; normalMat[7] = modelMat[9]; normalMat[8] = modelMat[10]
    }
}
