package com.citydrive.openworld.game

import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class MapRect(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val color: Int
)

data class TreeInfo(val x: Float, val z: Float, val radius: Float, val isPine: Boolean)

class WorldData {
    val worldHalfBound = 138f // playable soft boundary before steep hills

    val boxColliders = mutableListOf<BoxCollider>()
    val circleColliders = mutableListOf<CircleCollider>()

    // Single source of truth for Minimap & Full Open-World Map
    val buildingRects = mutableListOf<MapRect>()
    val roadRects = mutableListOf<MapRect>()
    val treePoints = mutableListOf<TreeInfo>()
    val pondRect = MapRect(18f, 38f, -38f, -18f, 0xFF2882A8.toInt())
    val parkRect = MapRect(7f, 50f, -50f, -7f, 0xFF42843E.toInt())

    // Meshes grouped by texture/shader for fast batched rendering
    lateinit var terrainMesh: Mesh
    lateinit var asphaltMesh: Mesh
    lateinit var roadPaintMesh: Mesh
    lateinit var sidewalkMesh: Mesh
    lateinit var glassBuildingMesh: Mesh
    lateinit var brickBuildingMesh: Mesh
    lateinit var shopBuildingMesh: Mesh
    lateinit var houseBuildingMesh: Mesh
    lateinit var roofMesh: Mesh
    lateinit var trimMesh: Mesh          // metallic poles, canopies, benches, curbs
    lateinit var emissiveLampMesh: Mesh  // streetlamp bulbs, beacon lights, gas sign
    lateinit var barkMesh: Mesh
    lateinit var foliageMesh: Mesh
    lateinit var waterMesh: Mesh
    lateinit var shadowQuadMesh: Mesh
    lateinit var treeShadowPositions: List<Vec3>

    /** Smooth continuous height function: flat in city core, rolling green hills outside. */
    fun getGroundHeight(x: Float, z: Float): Float {
        val ax = abs(x)
        val az = abs(z)
        val edge = max(ax, az)
        if (edge < 82f) return 0f
        val t = Math3D.clamp((edge - 82f) / 140f, 0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        val hills = Math3D.fbm2D(x * 0.018f + 10f, z * 0.018f + 10f, 42)
        val ridges = Math3D.fbm2D(x * 0.008f - 4f, z * 0.008f + 7f, 99)
        // Extra outer mountain ring so horizon looks natural and enclosed
        val rim = Math3D.clamp((edge - 125f) / 95f, 0f, 1f)
        return smooth * (hills * 24f + ridges * 18f) + rim * rim * 32f
    }

    /** Check if position is inside the decorative park pond. */
    fun isInPond(x: Float, z: Float, margin: Float = 0f): Boolean {
        return x > pondRect.minX - margin && x < pondRect.maxX + margin &&
            z > pondRect.minZ - margin && z < pondRect.maxZ + margin
    }

    fun buildAll() {
        val terrainB = MeshBuilder(16384)
        val asphaltB = MeshBuilder(8192)
        val paintB = MeshBuilder(8192)
        val sidewalkB = MeshBuilder(8192)
        val glassB = MeshBuilder(8192)
        val brickB = MeshBuilder(8192)
        val shopB = MeshBuilder(4096)
        val houseB = MeshBuilder(4096)
        val roofB = MeshBuilder(4096)
        val trimB = MeshBuilder(8192)
        val lampB = MeshBuilder(4096)
        val barkB = MeshBuilder(16384)
        val foliageB = MeshBuilder(32768)
        val waterB = MeshBuilder(2048)

        val shadows = mutableListOf<Vec3>()
        val rnd = Random(2026)

        buildTerrain(terrainB)
        buildRoadsAndSidewalks(asphaltB, paintB, sidewalkB, trimB, lampB)
        buildCentralPark(sidewalkB, trimB, waterB, barkB, foliageB, lampB, shadows, rnd)
        buildDowntownBlock(glassB, trimB, lampB, sidewalkB)
        buildApartmentsAndGasStation(brickB, shopB, trimB, lampB, roofB, sidewalkB)
        buildResidentialBlock(houseB, roofB, trimB, barkB, foliageB, shadows, rnd)
        buildOuterNeighborhoodAndForest(glassB, brickB, houseB, roofB, trimB, barkB, foliageB, shadows, rnd)
        buildStreetTrees(barkB, foliageB, shadows)

        // Build unit horizontal shadow decal quad
        val shB = MeshBuilder(128)
        shB.flatQuad(0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f)

        terrainMesh = terrainB.build()
        asphaltMesh = asphaltB.build()
        roadPaintMesh = paintB.build()
        sidewalkMesh = sidewalkB.build()
        glassBuildingMesh = glassB.build()
        brickBuildingMesh = brickB.build()
        shopBuildingMesh = shopB.build()
        houseBuildingMesh = houseB.build()
        roofMesh = roofB.build()
        trimMesh = trimB.build()
        emissiveLampMesh = lampB.build()
        barkMesh = barkB.build()
        foliageMesh = foliageB.build()
        waterMesh = waterB.build()
        shadowQuadMesh = shB.build()
        treeShadowPositions = shadows
    }

    private fun buildTerrain(mb: MeshBuilder) {
        val half = 240f
        val step = 10f
        val cells = ((half * 2f) / step).toInt()
        for (iz in 0 until cells) {
            for (ix in 0 until cells) {
                val x0 = -half + ix * step
                val x1 = x0 + step
                val z0 = -half + iz * step
                val z1 = z0 + step

                val y00 = terrainYWithPondCarve(x0, z0)
                val y10 = terrainYWithPondCarve(x1, z0)
                val y11 = terrainYWithPondCarve(x1, z1)
                val y01 = terrainYWithPondCarve(x0, z1)

                val n00 = terrainNormal(x0, z0)
                val n10 = terrainNormal(x1, z0)
                val n11 = terrainNormal(x1, z1)
                val n01 = terrainNormal(x0, z1)

                val c00 = terrainColor(x0, z0, y00)
                val c10 = terrainColor(x1, z0, y10)
                val c11 = terrainColor(x1, z1, y11)
                val c01 = terrainColor(x0, z1, y01)

                val u0 = x0 * 0.08f; val u1 = x1 * 0.08f
                val v0 = z0 * 0.08f; val v1 = z1 * 0.08f

                mb.vertex(x0, y01, z1, n01.x, n01.y, n01.z, u0, v1, c01.x, c01.y, c01.z)
                mb.vertex(x1, y11, z1, n11.x, n11.y, n11.z, u1, v1, c11.x, c11.y, c11.z)
                mb.vertex(x1, y10, z0, n10.x, n10.y, n10.z, u1, v0, c10.x, c10.y, c10.z)

                mb.vertex(x0, y01, z1, n01.x, n01.y, n01.z, u0, v1, c01.x, c01.y, c01.z)
                mb.vertex(x1, y10, z0, n10.x, n10.y, n10.z, u1, v0, c10.x, c10.y, c10.z)
                mb.vertex(x0, y00, z0, n00.x, n00.y, n00.z, u0, v0, c00.x, c00.y, c00.z)
            }
        }
    }

    private fun terrainYWithPondCarve(x: Float, z: Float): Float {
        if (x > pondRect.minX - 2f && x < pondRect.maxX + 2f && z > pondRect.minZ - 2f && z < pondRect.maxZ + 2f) {
            val dx = min(x - (pondRect.minX - 2f), (pondRect.maxX + 2f) - x)
            val dz = min(z - (pondRect.minZ - 2f), (pondRect.maxZ + 2f) - z)
            val depth = Math3D.clamp(min(dx, dz) / 4.0f, 0f, 1f)
            return -depth * 1.45f
        }
        return getGroundHeight(x, z)
    }

    private fun terrainNormal(x: Float, z: Float): Vec3 {
        val e = 2.0f
        val hl = terrainYWithPondCarve(x - e, z)
        val hr = terrainYWithPondCarve(x + e, z)
        val hd = terrainYWithPondCarve(x, z - e)
        val hu = terrainYWithPondCarve(x, z + e)
        return Vec3(hl - hr, 2f * e, hd - hu).normalized()
    }

    private fun terrainColor(x: Float, z: Float, y: Float): Vec3 {
        // Sandy pond bank
        if (x > pondRect.minX - 4f && x < pondRect.maxX + 4f && z > pondRect.minZ - 4f && z < pondRect.maxZ + 4f) {
            return Vec3(0.68f, 0.62f, 0.45f)
        }
        // Rich park lawn
        if (x in parkRect.minX..parkRect.maxX && z in parkRect.minZ..parkRect.maxZ) {
            return Vec3(0.45f, 0.72f, 0.36f)
        }
        val n = Math3D.valueNoise2D(x * 0.05f, z * 0.05f, 77)
        return if (y > 26f) {
            // Rocky highland slopes
            val mix = Math3D.clamp((y - 26f) / 28f, 0f, 1f)
            Vec3(
                Math3D.lerp(0.42f, 0.50f, mix),
                Math3D.lerp(0.58f, 0.48f, mix),
                Math3D.lerp(0.32f, 0.42f, mix)
            )
        } else {
            Vec3(0.44f + n * 0.14f, 0.64f + n * 0.16f, 0.34f + n * 0.08f)
        }
    }

    private fun buildRoadsAndSidewalks(
        asphalt: MeshBuilder,
        paint: MeshBuilder,
        sidewalk: MeshBuilder,
        trim: MeshBuilder,
        lamps: MeshBuilder
    ) {
        val roadHalfMain = 6.5f
        val roadHalfSide = 5.5f
        val roadLen = 160f

        // 3 East-West roads & 3 North-South roads
        val ewRoads = listOf(-56f to roadHalfSide, 0f to roadHalfMain, 56f to roadHalfSide)
        val nsRoads = listOf(-56f to roadHalfSide, 0f to roadHalfMain, 56f to roadHalfSide)

        for ((rz, hw) in ewRoads) {
            asphalt.flatQuad(0f, 0.03f, rz, roadLen, hw * 2f, roadLen / 8f, hw / 4f, 1f, 1f, 1f)
            roadRects.add(MapRect(-roadLen * 0.5f, roadLen * 0.5f, rz - hw, rz + hw, 0xFF34383F.toInt()))
            // Yellow dashed center lines (skipping intersections)
            var x = -roadLen * 0.5f + 4f
            while (x < roadLen * 0.5f - 4f) {
                val inInter = nsRoads.any { (ix, ihw) -> abs(x - ix) < ihw + 2.5f }
                if (!inInter) {
                    paint.flatQuad(x, 0.045f, rz, 3.0f, 0.24f, 1f, 1f, 0.96f, 0.78f, 0.22f)
                }
                x += 6.5f
            }
            // White edge shoulder lines
            for (side in listOf(-1f, 1f)) {
                var sx = -roadLen * 0.5f + 2f
                while (sx < roadLen * 0.5f - 2f) {
                    val inInter = nsRoads.any { (ix, ihw) -> abs(sx - ix) < ihw + 1f }
                    if (!inInter) {
                        paint.flatQuad(sx, 0.044f, rz + side * (hw - 0.35f), 5.0f, 0.16f, 1f, 1f, 0.92f, 0.92f, 0.90f)
                    }
                    sx += 5.5f
                }
            }
        }

        for ((rx, hw) in nsRoads) {
            asphalt.flatQuad(rx, 0.034f, 0f, hw * 2f, roadLen, hw / 4f, roadLen / 8f, 1f, 1f, 1f)
            roadRects.add(MapRect(rx - hw, rx + hw, -roadLen * 0.5f, roadLen * 0.5f, 0xFF34383F.toInt()))
            var z = -roadLen * 0.5f + 4f
            while (z < roadLen * 0.5f - 4f) {
                val inInter = ewRoads.any { (iz, ihw) -> abs(z - iz) < ihw + 2.5f }
                if (!inInter) {
                    paint.flatQuad(rx, 0.047f, z, 0.24f, 3.0f, 1f, 1f, 0.96f, 0.78f, 0.22f)
                }
                z += 6.5f
            }
            for (side in listOf(-1f, 1f)) {
                var sz = -roadLen * 0.5f + 2f
                while (sz < roadLen * 0.5f - 2f) {
                    val inInter = ewRoads.any { (iz, ihw) -> abs(sz - iz) < ihw + 1f }
                    if (!inInter) {
                        paint.flatQuad(rx + side * (hw - 0.35f), 0.046f, sz, 0.16f, 5.0f, 1f, 1f, 0.92f, 0.92f, 0.90f)
                    }
                    sz += 5.5f
                }
            }
        }

        // Crosswalk zebra stripes around every intersection
        for ((ix, ihx) in nsRoads) {
            for ((iz, ihz) in ewRoads) {
                for (s in -2..2) {
                    val off = s * 1.45f
                    paint.flatQuad(ix + off, 0.048f, iz + ihz + 1.5f, 0.72f, 2.2f, 1f, 1f, 0.94f, 0.94f, 0.92f)
                    paint.flatQuad(ix + off, 0.048f, iz - ihz - 1.5f, 0.72f, 2.2f, 1f, 1f, 0.94f, 0.94f, 0.92f)
                    paint.flatQuad(ix + ihx + 1.5f, 0.048f, iz + off, 2.2f, 0.72f, 1f, 1f, 0.94f, 0.94f, 0.92f)
                    paint.flatQuad(ix - ihx - 1.5f, 0.048f, iz + off, 2.2f, 0.72f, 1f, 1f, 0.94f, 0.94f, 0.92f)
                }
            }
        }

        // Raised concrete sidewalks inside the 4 inner city blocks
        val blocks = listOf(
            listOf(-50.5f, -6.5f, -50.5f, -6.5f),
            listOf(6.5f, 50.5f, -50.5f, -6.5f),
            listOf(-50.5f, -6.5f, 6.5f, 50.5f),
            listOf(6.5f, 50.5f, 6.5f, 50.5f)
        )
        for ((idx, b) in blocks.withIndex()) {
            val minX = b[0]; val maxX = b[1]; val minZ = b[2]; val maxZ = b[3]
            val cx = (minX + maxX) * 0.5f
            val cz = (minZ + maxZ) * 0.5f
            val w = maxX - minX
            val d = maxZ - minZ
            if (idx == 1) {
                // Park block: border sidewalk frame around grass lawn
                val sw = 2.6f
                sidewalk.box(cx, 0.06f, minZ + sw * 0.5f, w, 0.12f, sw, 0.95f, 0.95f, 0.93f, uTileX = w / 3f, uTileZ = 1f)
                sidewalk.box(cx, 0.06f, maxZ - sw * 0.5f, w, 0.12f, sw, 0.95f, 0.95f, 0.93f, uTileX = w / 3f, uTileZ = 1f)
                sidewalk.box(minX + sw * 0.5f, 0.06f, cz, sw, 0.12f, d, 0.95f, 0.95f, 0.93f, uTileX = 1f, uTileZ = d / 3f)
                sidewalk.box(maxX - sw * 0.5f, 0.06f, cz, sw, 0.12f, d, 0.95f, 0.95f, 0.93f, uTileX = 1f, uTileZ = d / 3f)
            } else {
                // Paved urban block pad
                sidewalk.box(cx, 0.06f, cz, w, 0.12f, d, 0.92f, 0.91f, 0.89f, uTileX = w / 3.5f, uTileZ = d / 3.5f)
            }

            // Streetlights around each block corners & midpoints
            val lampSpots = listOf(
                Vec3(minX + 0.9f, 0.12f, minZ + 0.9f) to 1f,
                Vec3(maxX - 0.9f, 0.12f, minZ + 0.9f) to -1f,
                Vec3(minX + 0.9f, 0.12f, maxZ - 0.9f) to 1f,
                Vec3(maxX - 0.9f, 0.12f, maxZ - 0.9f) to -1f,
                Vec3(cx, 0.12f, minZ + 0.9f) to 0f,
                Vec3(cx, 0.12f, maxZ - 0.9f) to 0f,
                Vec3(minX + 0.9f, 0.12f, cz) to 1f,
                Vec3(maxX - 0.9f, 0.12f, cz) to -1f
            )
            for ((pos, armDir) in lampSpots) {
                addStreetLamp(pos.x, pos.y, pos.z, armDir, trim, lamps)
            }
        }
    }

    private fun addStreetLamp(x: Float, y: Float, z: Float, armDir: Float, trim: MeshBuilder, lamps: MeshBuilder) {
        trim.cylinder(x, y, z, 0.14f, 0.10f, 6.2f, 6, 0.24f, 0.26f, 0.30f)
        val ax = x + (if (armDir == 0f) 0f else armDir * 0.9f)
        trim.box(x + armDir * 0.45f, y + 6.15f, z, 1.15f, 0.12f, 0.14f, 0.26f, 0.28f, 0.32f)
        // Glowing warm sodium/LED street lamp head
        lamps.box(ax, y + 6.02f, z, 0.55f, 0.18f, 0.32f, 1.0f, 0.93f, 0.72f)
        circleColliders.add(CircleCollider(x, z, 0.24f))
    }

    private fun buildCentralPark(
        sidewalk: MeshBuilder,
        trim: MeshBuilder,
        water: MeshBuilder,
        bark: MeshBuilder,
        foliage: MeshBuilder,
        lamps: MeshBuilder,
        shadows: MutableList<Vec3>,
        rnd: Random
    ) {
        // Cross walking paths inside park
        sidewalk.box(28f, 0.05f, -28f, 3.4f, 0.09f, 40f, 0.96f, 0.90f, 0.80f, uTileX = 1f, uTileZ = 10f)
        sidewalk.box(28f, 0.05f, -28f, 40f, 0.09f, 3.4f, 0.96f, 0.90f, 0.80f, uTileX = 10f, uTileZ = 1f)

        // Shimmering pond water surface
        val px = (pondRect.minX + pondRect.maxX) * 0.5f
        val pz = (pondRect.minZ + pondRect.maxZ) * 0.5f
        val pw = pondRect.maxX - pondRect.minX + 1.5f
        val pd = pondRect.maxZ - pondRect.minZ + 1.5f
        val sub = 6
        val cw = pw / sub; val cd = pd / sub
        for (iz in 0 until sub) {
            for (ix in 0 until sub) {
                val qx = px - pw * 0.5f + (ix + 0.5f) * cw
                val qz = pz - pd * 0.5f + (iz + 0.5f) * cd
                water.flatQuad(qx, -0.18f, qz, cw, cd, 1f, 1f, 1f, 1f, 1f, 1f)
            }
        }
        // Wooden viewing deck overhanging south edge of pond
        trim.box(28f, 0.16f, -17.2f, 6.2f, 0.18f, 3.6f, 0.56f, 0.38f, 0.22f)
        // Park benches
        val benches = listOf(Vec3(14.5f, 0.1f, -22f), Vec3(41.5f, 0.1f, -34f), Vec3(22f, 0.1f, -13f), Vec3(34f, 0.1f, -43f))
        for (b in benches) {
            trim.box(b.x, b.y + 0.42f, b.z, 2.0f, 0.14f, 0.58f, 0.52f, 0.34f, 0.19f)
            trim.box(b.x, b.y + 0.72f, b.z - 0.24f, 2.0f, 0.42f, 0.10f, 0.50f, 0.32f, 0.18f)
            trim.box(b.x - 0.85f, b.y + 0.21f, b.z, 0.12f, 0.42f, 0.48f, 0.20f, 0.22f, 0.24f)
            trim.box(b.x + 0.85f, b.y + 0.21f, b.z, 0.12f, 0.42f, 0.48f, 0.20f, 0.22f, 0.24f)
        }
        // Warm globe lamp posts inside park
        val parkLamps = listOf(Vec3(15f, 0f, -15f), Vec3(41f, 0f, -15f), Vec3(15f, 0f, -41f), Vec3(41f, 0f, -41f))
        for (pl in parkLamps) {
            trim.cylinder(pl.x, 0f, pl.z, 0.10f, 0.08f, 3.8f, 6, 0.18f, 0.24f, 0.20f)
            lamps.sphere(pl.x, 4.05f, pl.z, 0.28f, 0.28f, 0.28f, 6, 8, 1.0f, 0.92f, 0.70f)
        }

        // Lush park trees framing the pond
        val parkTreeCoords = listOf(
            Vec3(12f, 0f, -13f) to false,
            Vec3(12f, 0f, -28f) to true,
            Vec3(13f, 0f, -43f) to false,
            Vec3(22f, 0f, -45f) to true,
            Vec3(35f, 0f, -45f) to false,
            Vec3(45f, 0f, -42f) to false,
            Vec3(44f, 0f, -28f) to true,
            Vec3(44f, 0f, -13f) to false,
            Vec3(35f, 0f, -11f) to true,
            Vec3(21f, 0f, -11f) to false
        )
        for ((pos, isPine) in parkTreeCoords) {
            addTree(pos.x, 0f, pos.z, 0.95f + rnd.nextFloat() * 0.45f, isPine, bark, foliage, shadows, rnd)
        }
    }

    private fun buildDowntownBlock(
        glass: MeshBuilder,
        trim: MeshBuilder,
        lamps: MeshBuilder,
        sidewalk: MeshBuilder
    ) {
        // Tall flagship glass skyscraper with stepped setback & rooftop spire
        addGlassSkyscraper(-36f, -35f, 16f, 15f, 44f, glass, trim, lamps, hasSpire = true)
        addGlassSkyscraper(-17f, -36f, 14f, 13f, 34f, glass, trim, lamps, hasSpire = false)
        addGlassSkyscraper(-37f, -17f, 13f, 13f, 26f, glass, trim, lamps, hasSpire = false)
        addGlassSkyscraper(-18f, -16f, 12f, 11f, 18f, glass, trim, lamps, hasSpire = false)
        // Central concrete fountain plaza accent
        sidewalk.cylinder(-27f, 0.12f, -26f, 3.0f, 3.0f, 0.55f, 14, 0.85f, 0.85f, 0.88f)
        trim.cylinder(-27f, 0.6f, -26f, 0.6f, 0.35f, 1.8f, 10, 0.72f, 0.75f, 0.80f)
    }

    private fun addGlassSkyscraper(
        cx: Float, cz: Float,
        w: Float, d: Float, h: Float,
        glass: MeshBuilder,
        trim: MeshBuilder,
        lamps: MeshBuilder,
        hasSpire: Boolean
    ) {
        val baseH = h * 0.72f
        val topH = h * 0.28f
        glass.box(cx, baseH * 0.5f + 0.12f, cz, w, baseH, d, 0.96f, 0.98f, 1.0f,
            uTileX = w / 5.5f, vTileY = baseH / 10f, uTileZ = d / 5.5f, topR = 0.26f, topG = 0.30f, topB = 0.36f)
        // Stepped upper crown
        val tw = w * 0.74f; val td = d * 0.74f
        glass.box(cx, baseH + topH * 0.5f + 0.12f, cz, tw, topH, td, 1.0f, 1.0f, 1.0f,
            uTileX = tw / 5f, vTileY = topH / 9f, uTileZ = td / 5f, topR = 0.24f, topG = 0.28f, topB = 0.34f)
        // Corner structural pilasters
        val px = w * 0.5f; val pz = d * 0.5f
        for (sx in listOf(-1f, 1f)) {
            for (sz in listOf(-1f, 1f)) {
                trim.box(cx + sx * px, baseH * 0.5f + 0.12f, cz + sz * pz, 0.6f, baseH + 0.4f, 0.6f, 0.30f, 0.36f, 0.44f)
            }
        }
        // Lobby entrance canopy
        trim.box(cx, 3.6f, cz + d * 0.5f + 1.1f, w * 0.5f, 0.35f, 2.2f, 0.20f, 0.26f, 0.34f)
        // Rooftop AC unit & glowing red aviation beacon
        trim.box(cx + 1.2f, h + 0.85f, cz - 1.0f, 2.8f, 1.5f, 2.2f, 0.58f, 0.60f, 0.64f)
        if (hasSpire) {
            trim.cylinder(cx, h + 0.1f, cz, 0.25f, 0.08f, 9.0f, 6, 0.78f, 0.80f, 0.84f)
            lamps.sphere(cx, h + 9.2f, cz, 0.35f, 0.35f, 0.35f, 6, 8, 1.0f, 0.16f, 0.12f)
        } else {
            lamps.sphere(cx, h + 1.8f, cz, 0.26f, 0.26f, 0.26f, 6, 8, 1.0f, 0.22f, 0.14f)
        }

        val r = BoxCollider(cx - w * 0.5f, cx + w * 0.5f, cz - d * 0.5f, cz + d * 0.5f, h, "Tower")
        boxColliders.add(r)
        buildingRects.add(MapRect(r.minX, r.maxX, r.minZ, r.maxZ, 0xFF4C7FA8.toInt()))
    }

    private fun buildApartmentsAndGasStation(
        brick: MeshBuilder,
        shop: MeshBuilder,
        trim: MeshBuilder,
        lamps: MeshBuilder,
        roof: MeshBuilder,
        sidewalk: MeshBuilder
    ) {
        // Two warm brick apartment blocks
        addBrickApartment(-37f, 36f, 15f, 13f, 21f, brick, trim)
        addBrickApartment(-36f, 17f, 14f, 11f, 16f, brick, trim)
        // Corner café / retail shop with striped red awning
        val sx = -17f; val sz = 37f
        shop.box(sx, 4.6f, sz, 13f, 9.0f, 11f, 1f, 0.96f, 0.90f, uTileX = 2.5f, vTileY = 1.5f, uTileZ = 2f, topR = 0.42f, topG = 0.40f, topB = 0.38f)
        roof.box(sx, 9.3f, sz, 13.4f, 0.55f, 11.4f, 0.85f, 0.45f, 0.34f)
        // Vibrant awning facing the main boulevard
        trim.box(sx + 7.1f, 3.3f, sz, 1.8f, 0.32f, 8.6f, 0.82f, 0.18f, 0.18f)
        boxColliders.add(BoxCollider(sx - 6.5f, sx + 6.5f, sz - 5.5f, sz + 5.5f, 9.5f, "Cafe"))
        buildingRects.add(MapRect(sx - 6.5f, sx + 6.5f, sz - 5.5f, sz + 5.5f, 0xFFB87F54.toInt()))

        // Iconic Petrol Pump / Gas Station right by main road!
        val gx = -17f; val gz = 17f
        // Canopy roof supported by 4 steel pillars
        trim.box(gx, 5.2f, gz, 13.5f, 0.9f, 9.5f, 0.94f, 0.95f, 0.96f)
        // Bright glowing red/orange brand stripe around canopy
        lamps.box(gx, 5.2f, gz + 4.82f, 13.6f, 0.36f, 0.14f, 0.96f, 0.32f, 0.18f)
        lamps.box(gx, 5.2f, gz - 4.82f, 13.6f, 0.36f, 0.14f, 0.96f, 0.32f, 0.18f)
        lamps.box(gx + 6.82f, 5.2f, gz, 0.14f, 0.36f, 9.6f, 0.96f, 0.32f, 0.18f)
        lamps.box(gx - 6.82f, 5.2f, gz, 0.14f, 0.36f, 9.6f, 0.96f, 0.32f, 0.18f)
        // Fuel pump islands (drive-through clear lanes!)
        val pillarX = listOf(-4.8f, 4.8f)
        for (pxOff in pillarX) {
            for (pzOff in listOf(-3.2f, 3.2f)) {
                trim.cylinder(gx + pxOff, 0.12f, gz + pzOff, 0.24f, 0.22f, 4.9f, 8, 0.78f, 0.80f, 0.84f)
            }
            // Small fuel dispenser box
            trim.box(gx + pxOff * 0.45f, 0.95f, gz, 0.85f, 1.65f, 1.35f, 0.86f, 0.24f, 0.20f)
            circleColliders.add(CircleCollider(gx + pxOff * 0.45f, gz, 0.95f))
        }
        buildingRects.add(MapRect(gx - 6.7f, gx + 6.7f, gz - 4.7f, gz + 4.7f, 0xFFCC4438.toInt()))
        sidewalk.flatQuad(gx, 0.13f, gz, 14f, 10f, 3f, 2f, 0.84f, 0.84f, 0.82f)
    }

    private fun addBrickApartment(
        cx: Float, cz: Float,
        w: Float, d: Float, h: Float,
        brick: MeshBuilder,
        trim: MeshBuilder
    ) {
        brick.box(cx, h * 0.5f + 0.12f, cz, w, h, d, 1f, 0.96f, 0.94f,
            uTileX = w / 6.5f, vTileY = h / 7.5f, uTileZ = d / 6.5f, topR = 0.42f, topG = 0.39f, topB = 0.36f)
        // Concrete parapet rim around roof
        trim.box(cx, h + 0.42f, cz, w + 0.5f, 0.65f, d + 0.5f, 0.78f, 0.75f, 0.70f)
        boxColliders.add(BoxCollider(cx - w * 0.5f, cx + w * 0.5f, cz - d * 0.5f, cz + d * 0.5f, h, "Apartment"))
        buildingRects.add(MapRect(cx - w * 0.5f, cx + w * 0.5f, cz - d * 0.5f, cz + d * 0.5f, 0xFFAD6D52.toInt()))
    }

    private fun buildResidentialBlock(
        house: MeshBuilder,
        roof: MeshBuilder,
        trim: MeshBuilder,
        bark: MeshBuilder,
        foliage: MeshBuilder,
        shadows: MutableList<Vec3>,
        rnd: Random
    ) {
        val houses = listOf(
            Triple(18f, 19f, Vec3(1.0f, 0.95f, 0.88f)),
            Triple(37f, 19f, Vec3(0.94f, 0.90f, 0.82f)),
            Triple(18f, 38f, Vec3(0.90f, 0.94f, 0.96f)),
            Triple(37f, 38f, Vec3(0.98f, 0.92f, 0.84f))
        )
        for ((hx, hz, col) in houses) {
            val w = 10.5f; val d = 8.8f; val h = 5.4f
            house.box(hx, h * 0.5f + 0.12f, hz, w, h, d, col.x, col.y, col.z,
                uTileX = 1.6f, vTileY = 1.0f, uTileZ = 1.4f, topR = 0.6f, topG = 0.6f, topB = 0.6f)
            roof.pitchedRoof(hx, h + 0.12f, hz, w, 3.2f, d, 0.96f, 0.90f, 0.88f)
            // Front door & cozy porch step
            trim.box(hx, 1.35f, hz + d * 0.5f + 0.08f, 1.4f, 2.5f, 0.16f, 0.42f, 0.25f, 0.15f)
            trim.box(hx, 0.22f, hz + d * 0.5f + 0.7f, 2.6f, 0.22f, 1.3f, 0.78f, 0.76f, 0.72f)
            // Small chimney
            trim.box(hx + 2.8f, h + 2.4f, hz - 1.4f, 0.95f, 2.4f, 0.95f, 0.62f, 0.42f, 0.36f)
            boxColliders.add(BoxCollider(hx - w * 0.5f, hx + w * 0.5f, hz - d * 0.5f, hz + d * 0.5f, h + 2f, "House"))
            buildingRects.add(MapRect(hx - w * 0.5f, hx + w * 0.5f, hz - d * 0.5f, hz + d * 0.5f, 0xFFB0684D.toInt()))
            // Garden tree beside each house
            addTree(hx + 6.6f, 0.12f, hz + 3.2f, 0.82f + rnd.nextFloat() * 0.25f, false, bark, foliage, shadows, rnd)
        }
    }

    private fun buildOuterNeighborhoodAndForest(
        glass: MeshBuilder,
        brick: MeshBuilder,
        house: MeshBuilder,
        roof: MeshBuilder,
        trim: MeshBuilder,
        bark: MeshBuilder,
        foliage: MeshBuilder,
        shadows: MutableList<Vec3>,
        rnd: Random
    ) {
        // Perimeter skyline buildings outside outer ring road so city feels huge!
        addGlassSkyscraper(-76f, -32f, 16f, 16f, 38f, glass, trim, MeshBuilder(64), hasSpire = false)
        addBrickApartment(-76f, 18f, 15f, 18f, 22f, brick, trim)
        addBrickApartment(76f, -24f, 14f, 16f, 18f, brick, trim)
        addGlassSkyscraper(22f, -76f, 18f, 14f, 32f, glass, trim, MeshBuilder(64), hasSpire = false)
        addBrickApartment(-24f, -76f, 16f, 14f, 24f, brick, trim)
        addBrickApartment(-28f, 76f, 18f, 13f, 19f, brick, trim)
        addGlassSkyscraper(30f, 78f, 15f, 14f, 28f, glass, trim, MeshBuilder(64), hasSpire = false)

        // Cozy hillside cottages on the east side
        val villas = listOf(Vec3(76f, 0f, 18f), Vec3(76f, 0f, 38f))
        for (v in villas) {
            house.box(v.x, 2.7f, v.z, 10f, 5.4f, 8.5f, 0.96f, 0.94f, 0.88f, uTileX = 1.5f, vTileY = 1f, uTileZ = 1.3f)
            roof.pitchedRoof(v.x, 5.4f, v.z, 10f, 3.0f, 8.5f, 0.92f, 0.86f, 0.84f)
            boxColliders.add(BoxCollider(v.x - 5f, v.x + 5f, v.z - 4.25f, v.z + 4.25f, 7f, "Villa"))
            buildingRects.add(MapRect(v.x - 5f, v.x + 5f, v.z - 4.25f, v.z + 4.25f, 0xFFB0684D.toInt()))
        }

        // Lush forest ring across the rolling hills surrounding the city!
        var placed = 0
        var attempts = 0
        while (placed < 85 && attempts < 400) {
            attempts++
            val angle = rnd.nextFloat() * (Math.PI * 2.0).toFloat()
            val dist = 69f + rnd.nextFloat() * 78f
            val tx = kotlin.math.cos(angle) * dist
            val tz = kotlin.math.sin(angle) * dist
            // Keep roads clear
            if (abs(tx) < 10f || abs(tz) < 10f) continue
            if (abs(tx - 56f) < 9f || abs(tx + 56f) < 9f) continue
            if (abs(tz - 56f) < 9f || abs(tz + 56f) < 9f) continue
            // Keep perimeter buildings clear
            if (boxColliders.any { tx in (it.minX - 4f)..(it.maxX + 4f) && tz in (it.minZ - 4f)..(it.maxZ + 4f) }) continue
            val ty = getGroundHeight(tx, tz)
            val isPine = rnd.nextFloat() > 0.35f
            addTree(tx, ty, tz, 0.9f + rnd.nextFloat() * 0.7f, isPine, bark, foliage, shadows, rnd)
            placed++
        }
    }

    private fun buildStreetTrees(
        bark: MeshBuilder,
        foliage: MeshBuilder,
        shadows: MutableList<Vec3>
    ) {
        val rnd = Random(31415)
        val spots = listOf(
            // Lining main boulevard sidewalks
            Vec3(-8.2f, 0.12f, -26f),
            Vec3(-8.2f, 0.12f, -44f),
            Vec3(-8.2f, 0.12f, 26f),
            Vec3(-8.2f, 0.12f, 44f),
            Vec3(8.2f, 0.12f, 26f),
            Vec3(8.2f, 0.12f, 44f),
            // Lining E-W avenue
            Vec3(-27f, 0.12f, -8.2f),
            Vec3(-44f, 0.12f, -8.2f),
            Vec3(-27f, 0.12f, 8.2f),
            Vec3(27f, 0.12f, 8.2f),
            Vec3(44f, 0.12f, 8.2f)
        )
        for (p in spots) {
            addTree(p.x, p.y, p.z, 0.85f + rnd.nextFloat() * 0.25f, false, bark, foliage, shadows, rnd)
        }
    }

    private fun addTree(
        x: Float, y: Float, z: Float,
        scale: Float,
        isPine: Boolean,
        bark: MeshBuilder,
        foliage: MeshBuilder,
        shadows: MutableList<Vec3>,
        rnd: Random
    ) {
        val trunkH = (if (isPine) 3.4f else 3.2f) * scale
        val rBot = 0.34f * scale
        val rTop = 0.20f * scale
        bark.cylinder(x, y, z, rBot, rTop, trunkH, 7, 0.92f, 0.84f, 0.78f, caps = false, uRepeat = 1f, vRepeat = 2f)

        if (isPine) {
            // Layered evergreen conifer tiers with subtle color shift
            val tiers = 4
            for (t in 0 until tiers) {
                val base = y + trunkH * 0.55f + t * 1.45f * scale
                val rad = (2.55f - t * 0.52f) * scale
                val h = (2.6f - t * 0.25f) * scale
                val shade = 0.82f + t * 0.08f
                foliage.cylinder(x, base, z, rad, 0.06f, h, 8, shade * 0.72f, shade * 0.98f, shade * 0.74f, caps = true)
            }
        } else {
            // Natural clustered broadleaf oak canopy
            val cy = y + trunkH + 1.55f * scale
            val cr = 2.35f * scale
            foliage.sphere(x, cy, z, cr, cr * 0.82f, cr, 6, 8, 0.92f, 1.0f, 0.86f)
            foliage.sphere(x + 1.05f * scale, cy - 0.35f * scale, z + 0.5f * scale, cr * 0.68f, cr * 0.58f, cr * 0.68f, 5, 7, 0.82f, 0.96f, 0.78f)
            foliage.sphere(x - 0.95f * scale, cy - 0.25f * scale, z - 0.6f * scale, cr * 0.72f, cr * 0.62f, cr * 0.72f, 5, 7, 0.88f, 1.02f, 0.80f)
            foliage.sphere(x + (rnd.nextFloat() - 0.5f) * 0.6f, cy + 0.95f * scale, z, cr * 0.62f, cr * 0.56f, cr * 0.62f, 5, 7, 1.0f, 1.06f, 0.88f)
        }

        val trunkColRad = (0.48f * scale).coerceAtLeast(0.35f)
        circleColliders.add(CircleCollider(x, z, trunkColRad))
        treePoints.add(TreeInfo(x, z, 2.2f * scale, isPine))
        shadows.add(Vec3(x, y + 0.06f, z))
    }
}
