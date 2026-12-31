package com.citydrive.openworld.game

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin

class CharacterEntity(val pos: Vec3, var yaw: Float = 0f) {
    var velY = 0f
    var isGrounded = true
    var walkPhase = 0f
    var moveSpeed = 0f
    var isSprinting = false
    val radius = 0.42f

    lateinit var headMesh: Mesh
    lateinit var torsoMesh: Mesh
    lateinit var armMesh: Mesh
    lateinit var legMesh: Mesh

    fun buildMeshes() {
        val head = MeshBuilder(512)
        val torso = MeshBuilder(512)
        val arm = MeshBuilder(256)
        val leg = MeshBuilder(256)

        // Skin tone head + styled dark hair cap + crisp eyes hint
        head.sphere(0f, 0.16f, 0f, 0.18f, 0.21f, 0.18f, 8, 10, 0.90f, 0.72f, 0.56f)
        head.sphere(0f, 0.22f, 0.03f, 0.19f, 0.16f, 0.19f, 6, 10, 0.14f, 0.11f, 0.09f)
        // Visor/cap front brim
        head.box(0f, 0.24f, -0.18f, 0.26f, 0.04f, 0.16f, 0.85f, 0.18f, 0.18f)
        // Eyes facing -Z (forward)
        head.box(-0.065f, 0.16f, -0.168f, 0.04f, 0.035f, 0.02f, 0.10f, 0.10f, 0.12f)
        head.box(0.065f, 0.16f, -0.168f, 0.04f, 0.035f, 0.02f, 0.10f, 0.10f, 0.12f)

        // Sporty jacket torso + collar + backpack
        torso.box(0f, 0.28f, 0f, 0.46f, 0.56f, 0.26f, 0.16f, 0.46f, 0.78f)
        torso.box(0f, 0.55f, 0f, 0.20f, 0.08f, 0.20f, 0.90f, 0.72f, 0.56f) // neck
        torso.box(0f, 0.30f, 0.17f, 0.32f, 0.36f, 0.14f, 0.20f, 0.22f, 0.25f) // backpack
        torso.box(0f, 0.02f, 0f, 0.44f, 0.08f, 0.25f, 0.14f, 0.14f, 0.16f) // belt

        // Arm pivoted at shoulder (0,0,0), extends downward
        arm.box(0f, -0.22f, 0f, 0.15f, 0.44f, 0.15f, 0.16f, 0.46f, 0.78f)
        arm.box(0f, -0.49f, 0f, 0.12f, 0.14f, 0.12f, 0.90f, 0.72f, 0.56f) // hand

        // Leg pivoted at hip (0,0,0), extends downward
        leg.box(0f, -0.28f, 0f, 0.18f, 0.56f, 0.19f, 0.18f, 0.24f, 0.36f) // jeans
        leg.box(0f, -0.60f, -0.04f, 0.18f, 0.12f, 0.28f, 0.88f, 0.88f, 0.90f) // sneaker

        headMesh = head.build()
        torsoMesh = torso.build()
        armMesh = arm.build()
        legMesh = leg.build()
    }

    /** Update player on foot using camera-relative virtual joystick input. Returns true on footstep tick. */
    fun update(
        dt: Float,
        joyX: Float,       // -1 left .. +1 right
        joyY: Float,       // -1 forward (up on joystick) .. +1 backward
        cameraYaw: Float,
        sprint: Boolean,
        jumpPressed: Boolean,
        world: WorldData,
        cars: List<CarEntity>
    ): Boolean {
        val mag = hypot(joyX, joyY).coerceIn(0f, 1f)
        isSprinting = sprint && mag > 0.25f
        val maxSpd = if (isSprinting) 9.8f else 5.2f

        // Forward vector from camera yaw (camera looks toward +sin(yaw), -cos(yaw))
        val camFwdX = sin(cameraYaw)
        val camFwdZ = -kotlin.math.cos(cameraYaw)
        val camRightX = kotlin.math.cos(cameraYaw)
        val camRightZ = sin(cameraYaw)

        val moveX = camRightX * joyX + camFwdX * (-joyY)
        val moveZ = camRightZ * joyX + camFwdZ * (-joyY)
        val moveLen = hypot(moveX, moveZ)

        if (moveLen > 0.08f) {
            val nx = moveX / moveLen
            val nz = moveZ / moveLen
            val targetSpd = maxSpd * mag
            moveSpeed = Math3D.lerp(moveSpeed, targetSpd, Math3D.clamp(dt * 12f, 0f, 1f))
            pos.x += nx * moveSpeed * dt
            pos.z += nz * moveSpeed * dt

            // Smoothly orient character toward travel direction
            val targetYaw = atan2(nx, -nz)
            yaw = Math3D.lerpAngleRad(yaw, targetYaw, Math3D.clamp(dt * 12f, 0f, 1f))
        } else {
            moveSpeed = Math3D.lerp(moveSpeed, 0f, Math3D.clamp(dt * 12f, 0f, 1f))
        }

        // Jump & gravity
        if (jumpPressed && isGrounded) {
            velY = 7.4f
            isGrounded = false
        }
        velY -= 20f * dt
        pos.y += velY * dt

        val groundY = world.getGroundHeight(pos.x, pos.z)
        if (pos.y <= groundY) {
            pos.y = groundY
            velY = 0f
            isGrounded = true
        }

        // Keep out of steep outer edge and deep pond
        val b = world.worldHalfBound
        pos.x = Math3D.clamp(pos.x, -b, b)
        pos.z = Math3D.clamp(pos.z, -b, b)
        if (world.isInPond(pos.x, pos.z, -0.4f)) {
            // Keep standing gently at water's edge
            pos.y = maxOf(pos.y, -0.05f)
        }

        // Collision resolution against buildings, trees, poles & cars
        for (box in world.boxColliders) {
            Math3D.resolveCircleBox(pos, radius, box)
        }
        for (c in world.circleColliders) {
            Math3D.resolveCircleCircle(pos, radius, c.x, c.z, c.radius)
        }
        for (car in cars) {
            Math3D.resolveCircleCircle(pos, radius, car.pos.x, car.pos.z, car.collisionRadius)
        }

        // Walk/run swing cycle + footstep sound trigger
        var stepTick = false
        if (moveSpeed > 0.35f && isGrounded) {
            val prevSin = sin(walkPhase)
            val freq = if (isSprinting) 11.5f else 7.6f
            walkPhase += dt * freq * (moveSpeed / maxSpd).coerceIn(0.4f, 1.2f)
            val curSin = sin(walkPhase)
            if ((prevSin < 0f && curSin >= 0f) || (prevSin > 0f && curSin <= 0f)) {
                stepTick = true
            }
        } else {
            walkPhase = Math3D.lerp(walkPhase, 0f, Math3D.clamp(dt * 8f, 0f, 1f))
        }
        return stepTick
    }
}
