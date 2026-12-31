package com.citydrive.openworld.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class CarStyle { COUPE, SEDAN, SUV }

class CarEntity(
    val name: String,
    val style: CarStyle,
    val pos: Vec3,
    var yaw: Float,
    val paintR: Float,
    val paintG: Float,
    val paintB: Float,
    val mapColor: Int
) {
    var speed = 0f            // m/s forward (+ forward, - reverse)
    var steerAngle = 0f       // current front wheel angle (rad)
    var wheelSpin = 0f        // rolling wheel rotation (rad)
    var bodyPitch = 0f        // squat/dive rad
    var bodyRoll = 0f         // cornering tilt rad
    var headlightsOn = true
    var isBraking = false
    val collisionRadius = 1.65f
    val maxSpeed = when (style) {
        CarStyle.COUPE -> 34f
        CarStyle.SEDAN -> 29f
        CarStyle.SUV -> 25f
    }
    val accel = when (style) {
        CarStyle.COUPE -> 18.5f
        CarStyle.SEDAN -> 14.5f
        CarStyle.SUV -> 12.5f
    }

    lateinit var bodyMesh: Mesh
    lateinit var glassMesh: Mesh
    lateinit var wheelMesh: Mesh
    lateinit var headlightMesh: Mesh
    lateinit var taillightMesh: Mesh

    val wheelOffsets: List<Vec3> = when (style) {
        CarStyle.SUV -> listOf(
            Vec3(-0.92f, 0.42f, -1.42f), // Front Left
            Vec3(0.92f, 0.42f, -1.42f),  // Front Right
            Vec3(-0.92f, 0.42f, 1.38f),  // Rear Left
            Vec3(0.92f, 0.42f, 1.38f)    // Rear Right
        )
        else -> listOf(
            Vec3(-0.88f, 0.36f, -1.36f),
            Vec3(0.88f, 0.36f, -1.36f),
            Vec3(-0.88f, 0.36f, 1.34f),
            Vec3(0.88f, 0.36f, 1.34f)
        )
    }

    fun buildMeshes() {
        val body = MeshBuilder(1024)
        val glass = MeshBuilder(512)
        val wheel = MeshBuilder(1024)
        val head = MeshBuilder(256)
        val tail = MeshBuilder(256)

        val isSuv = style == CarStyle.SUV
        val isCoupe = style == CarStyle.COUPE
        val wheelR = if (isSuv) 0.42f else 0.36f
        val bodyY = if (isSuv) 0.88f else 0.72f
        val bodyH = if (isSuv) 0.76f else 0.62f
        val bodyW = if (isSuv) 1.98f else 1.88f
        val bodyL = if (isSuv) 4.48f else 4.38f

        // Dark under-chassis & bumpers
        body.box(0f, wheelR + 0.08f, 0f, bodyW - 0.14f, 0.24f, bodyL - 0.18f, 0.12f, 0.13f, 0.15f)
        body.box(0f, bodyY - 0.18f, -bodyL * 0.5f - 0.04f, bodyW + 0.02f, 0.24f, 0.18f, 0.16f, 0.17f, 0.20f)
        body.box(0f, bodyY - 0.14f, bodyL * 0.5f + 0.04f, bodyW + 0.02f, 0.26f, 0.18f, 0.16f, 0.17f, 0.20f)

        // Main painted body
        body.box(0f, bodyY, 0f, bodyW, bodyH, bodyL, paintR, paintG, paintB)
        // Sculpted hood front slope accent
        body.box(0f, bodyY + bodyH * 0.46f, -bodyL * 0.29f, bodyW * 0.90f, 0.10f, bodyL * 0.32f,
            paintR * 1.04f, paintG * 1.04f, paintB * 1.04f)
        // Painted roof / cabin
        val cabY = bodyY + bodyH * 0.5f + (if (isSuv) 0.36f else 0.27f)
        val cabH = if (isSuv) 0.70f else 0.52f
        val cabL = if (isSuv) 2.75f else 2.02f
        val cabZ = if (isSuv) 0.35f else 0.22f
        body.box(0f, cabY, cabZ, bodyW * 0.84f, cabH, cabL, paintR * 0.98f, paintG * 0.98f, paintB * 0.98f)
        // Side mirrors
        body.box(-bodyW * 0.5f - 0.12f, bodyY + bodyH * 0.52f, -0.58f, 0.22f, 0.12f, 0.18f, paintR, paintG, paintB)
        body.box(bodyW * 0.5f + 0.12f, bodyY + bodyH * 0.52f, -0.58f, 0.22f, 0.12f, 0.18f, paintR, paintG, paintB)
        // Front grille
        body.box(0f, bodyY - 0.04f, -bodyL * 0.5f - 0.01f, bodyW * 0.48f, 0.26f, 0.06f, 0.10f, 0.11f, 0.13f)
        // Exhaust tips
        body.cylinder(-0.52f, wheelR + 0.02f, bodyL * 0.5f + 0.06f, 0.06f, 0.06f, 0.16f, 6, 0.72f, 0.74f, 0.78f)
        body.cylinder(0.52f, wheelR + 0.02f, bodyL * 0.5f + 0.06f, 0.06f, 0.06f, 0.16f, 6, 0.72f, 0.74f, 0.78f)

        // Sporty rear wing on Coupe!
        if (isCoupe) {
            body.box(0f, bodyY + bodyH * 0.5f + 0.34f, bodyL * 0.43f, bodyW * 0.88f, 0.07f, 0.28f, paintR * 0.85f, paintG * 0.85f, paintB * 0.85f)
            body.box(-0.58f, bodyY + bodyH * 0.5f + 0.17f, bodyL * 0.43f, 0.07f, 0.34f, 0.18f, 0.15f, 0.16f, 0.18f)
            body.box(0.58f, bodyY + bodyH * 0.5f + 0.17f, bodyL * 0.43f, 0.07f, 0.34f, 0.18f, 0.15f, 0.16f, 0.18f)
        }
        // Roof rack rails on SUV
        if (isSuv) {
            body.box(-0.62f, cabY + cabH * 0.5f + 0.05f, cabZ + 0.1f, 0.07f, 0.07f, 2.1f, 0.72f, 0.74f, 0.78f)
            body.box(0.62f, cabY + cabH * 0.5f + 0.05f, cabZ + 0.1f, 0.07f, 0.07f, 2.1f, 0.72f, 0.74f, 0.78f)
        }

        // Tinted glossy windshield, rear window & side windows
        val winW = bodyW * 0.78f
        glass.box(0f, cabY + 0.02f, cabZ - cabL * 0.5f - 0.01f, winW, cabH * 0.76f, 0.05f, 0.10f, 0.18f, 0.26f)
        glass.box(0f, cabY + 0.02f, cabZ + cabL * 0.5f + 0.01f, winW, cabH * 0.76f, 0.05f, 0.10f, 0.18f, 0.26f)
        glass.box(-bodyW * 0.42f - 0.01f, cabY + 0.02f, cabZ, 0.05f, cabH * 0.70f, cabL * 0.84f, 0.08f, 0.14f, 0.22f)
        glass.box(bodyW * 0.42f + 0.01f, cabY + 0.02f, cabZ, 0.05f, cabH * 0.70f, cabL * 0.84f, 0.08f, 0.14f, 0.22f)

        // Bright front LED headlights
        head.box(-bodyW * 0.34f, bodyY + 0.06f, -bodyL * 0.5f - 0.02f, 0.38f, 0.16f, 0.06f, 1.0f, 0.96f, 0.82f)
        head.box(bodyW * 0.34f, bodyY + 0.06f, -bodyL * 0.5f - 0.02f, 0.38f, 0.16f, 0.06f, 1.0f, 0.96f, 0.82f)
        // Red taillights
        tail.box(-bodyW * 0.34f, bodyY + 0.08f, bodyL * 0.5f + 0.02f, 0.42f, 0.16f, 0.06f, 0.95f, 0.12f, 0.10f)
        tail.box(bodyW * 0.34f, bodyY + 0.08f, bodyL * 0.5f + 0.02f, 0.42f, 0.16f, 0.06f, 0.95f, 0.12f, 0.10f)

        // Single reusable detailed wheel (tire + 5-spoke metallic alloy sheen)
        wheel.wheelX(0f, 0f, 0f, wheelR, 0.28f, 12, 0.10f, 0.11f, 0.12f, 0.78f, 0.80f, 0.85f)

        bodyMesh = body.build()
        glassMesh = glass.build()
        wheelMesh = wheel.build()
        headlightMesh = head.build()
        taillightMesh = tail.build()
    }

    fun update(
        dt: Float,
        throttle: Float,   // -1..1
        steerInput: Float, // -1 left .. +1 right
        handbrake: Boolean,
        world: WorldData,
        otherCars: List<CarEntity>
    ): Float {
        isBraking = (throttle < -0.1f && speed > 0.5f) || handbrake
        var targetPitch = 0f

        if (throttle > 0.05f) {
            if (speed < 0f) {
                speed += 28f * dt * throttle
                targetPitch = 0.04f
            } else {
                speed += accel * throttle * dt
                targetPitch = -0.028f * throttle
            }
        } else if (throttle < -0.05f) {
            if (speed > 0.5f) {
                speed -= 28f * dt * (-throttle)
                targetPitch = 0.048f
            } else {
                speed += 11f * throttle * dt // reverse
                targetPitch = 0.018f
            }
        } else {
            // Natural rolling friction & air drag
            val drag = if (abs(speed) > 12f) 6.5f else 4.2f
            if (abs(speed) < drag * dt) speed = 0f else speed -= kotlin.math.sign(speed) * drag * dt
        }

        if (handbrake) {
            val hb = 24f * dt
            if (abs(speed) < hb) speed = 0f else speed -= kotlin.math.sign(speed) * hb
            targetPitch = 0.055f
        }

        speed = Math3D.clamp(speed, -11f, maxSpeed)

        // Smooth front wheel steering
        val targetSteer = steerInput * 0.52f
        steerAngle = Math3D.lerp(steerAngle, targetSteer, Math3D.clamp(dt * 8.5f, 0f, 1f))

        // Steering response scales realistically with speed (and flips when reversing!)
        val speedFactor = Math3D.clamp(abs(speed) / 6.5f, 0f, 1f) *
            (1f - Math3D.clamp((abs(speed) - 14f) / 36f, 0f, 0.35f))
        val driftBoost = if (handbrake && abs(speed) > 5f) 1.55f else 1.0f
        val dirSign = if (speed >= 0f) 1f else -1f
        val yawRate = steerAngle * 2.55f * speedFactor * driftBoost * dirSign
        yaw += yawRate * dt

        // Move forward along car heading
        val fwdX = sin(yaw)
        val fwdZ = -cos(yaw)
        pos.x += fwdX * speed * dt
        pos.z += fwdZ * speed * dt

        // Spin wheels accurately based on traveled distance
        val wheelR = if (style == CarStyle.SUV) 0.42f else 0.36f
        wheelSpin -= (speed / wheelR) * dt

        // Dynamic body pitch & roll for lively suspension feel
        val targetRoll = Math3D.clamp(-steerInput * (speed / maxSpeed) * 0.085f, -0.09f, 0.09f)
        bodyPitch = Math3D.lerp(bodyPitch, targetPitch, Math3D.clamp(dt * 7f, 0f, 1f))
        bodyRoll = Math3D.lerp(bodyRoll, targetRoll, Math3D.clamp(dt * 7f, 0f, 1f))

        // World boundary keep-in
        val b = world.worldHalfBound
        if (pos.x < -b) { pos.x = -b; speed *= 0.4f }
        if (pos.x > b) { pos.x = b; speed *= 0.4f }
        if (pos.z < -b) { pos.z = -b; speed *= 0.4f }
        if (pos.z > b) { pos.z = b; speed *= 0.4f }

        // Keep car out of pond water
        if (world.isInPond(pos.x, pos.z, 1.3f)) {
            pos.x -= fwdX * speed * dt * 1.4f
            pos.z -= fwdZ * speed * dt * 1.4f
            speed *= -0.25f
        }

        // Collide with buildings, trees, poles, and other cars
        var impact = 0f
        for (box in world.boxColliders) {
            if (Math3D.resolveCircleBox(pos, collisionRadius, box)) {
                impact = maxOf(impact, abs(speed))
                speed *= 0.35f
            }
        }
        for (c in world.circleColliders) {
            if (Math3D.resolveCircleCircle(pos, collisionRadius, c.x, c.z, c.radius)) {
                impact = maxOf(impact, abs(speed))
                speed *= 0.42f
            }
        }
        for (other in otherCars) {
            if (other === this) continue
            if (Math3D.resolveCircleCircle(pos, collisionRadius, other.pos.x, other.pos.z, other.collisionRadius)) {
                impact = maxOf(impact, abs(speed))
                speed *= 0.3f
            }
        }

        pos.y = world.getGroundHeight(pos.x, pos.z)
        return impact
    }

    fun getDoorExitPosition(): Vec3 {
        val right = Math3D.rightFromYaw(yaw)
        return Vec3(pos.x - right.x * 2.15f, pos.y, pos.z - right.z * 2.15f)
    }

    fun getHeadlightWorldPos(): Vec3 {
        val fwd = Math3D.forwardFromYaw(yaw)
        return Vec3(pos.x + fwd.x * 2.15f, pos.y + 0.85f, pos.z + fwd.z * 2.15f)
    }

    fun getForwardDir(): Vec3 = Math3D.forwardFromYaw(yaw)
}
