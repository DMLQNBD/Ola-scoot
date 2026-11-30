package com.example.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved flat-shaded vertex buffer: [x, y, z, nx, ny, nz, r, g, b] (9 floats / vertex).
 * Built once at GL init so gameplay renders with zero per-frame allocations.
 */
class FlatMesh(
    val buffer: FloatBuffer,
    val vertexCount: Int
) {
    companion object {
        const val FLOATS_PER_VERTEX = 9
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
    }
}

class MeshBuilder(initialFloats: Int = 2048) {
    private var data = FloatArray(initialFloats)
    private var size = 0

    private fun ensure(extra: Int) {
        if (size + extra > data.size) {
            var next = data.size * 2
            while (next < size + extra) next *= 2
            data = data.copyOf(next)
        }
    }

    fun addTri(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float
    ) {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-6f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        ensure(27)
        val d = data
        var i = size
        d[i++] = x0; d[i++] = y0; d[i++] = z0; d[i++] = nx; d[i++] = ny; d[i++] = nz; d[i++] = r; d[i++] = g; d[i++] = b
        d[i++] = x1; d[i++] = y1; d[i++] = z1; d[i++] = nx; d[i++] = ny; d[i++] = nz; d[i++] = r; d[i++] = g; d[i++] = b
        d[i++] = x2; d[i++] = y2; d[i++] = z2; d[i++] = nx; d[i++] = ny; d[i++] = nz; d[i++] = r; d[i++] = g; d[i++] = b
        size = i
    }

    fun addQuad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float
    ) {
        addTri(x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b)
        addTri(x0, y0, z0, x2, y2, z2, x3, y3, z3, r, g, b)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        w: Float, h: Float, l: Float,
        r: Float, g: Float, b: Float
    ) {
        val x0 = cx - w * 0.5f; val x1 = cx + w * 0.5f
        val y0 = cy - h * 0.5f; val y1 = cy + h * 0.5f
        val z0 = cz - l * 0.5f; val z1 = cz + l * 0.5f
        // Top (+Y)
        addQuad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b)
        // Bottom (-Y)
        addQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r * 0.7f, g * 0.7f, b * 0.7f)
        // Front (-Z)
        addQuad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r * 0.95f, g * 0.95f, b * 0.95f)
        // Back (+Z)
        addQuad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r * 0.85f, g * 0.85f, b * 0.85f)
        // Right (+X)
        addQuad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r * 0.9f, g * 0.9f, b * 0.9f)
        // Left (-X)
        addQuad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r * 0.9f, g * 0.9f, b * 0.9f)
    }

    fun addPyramidCone(
        cx: Float, baseY: Float, cz: Float,
        radius: Float, height: Float, sides: Int,
        r: Float, g: Float, b: Float
    ) {
        val step = (Math.PI * 2.0 / sides).toFloat()
        val tipY = baseY + height
        for (i in 0 until sides) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val x0 = cx + cos(a0) * radius
            val z0 = cz + sin(a0) * radius
            val x1 = cx + cos(a1) * radius
            val z1 = cz + sin(a1) * radius
            addTri(x0, baseY, z0, x1, baseY, z1, cx, tipY, cz, r, g, b)
        }
    }

    fun build(): FlatMesh {
        val bb = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(data, 0, size)
        fb.position(0)
        return FlatMesh(fb, size / FlatMesh.FLOATS_PER_VERTEX)
    }
}

/**
 * Procedural low-poly 3D mesh library — zero external models, zero textures.
 */
object ProceduralMeshes {

    class MeshLibrary(
        val scooterThirdPerson: FlatMesh,
        val cockpitCowl: FlatMesh,
        val cockpitHandlebar: FlatMesh,
        val sedanCar: FlatMesh,
        val hatchCar: FlatMesh,
        val boxTruck: FlatMesh,
        val highwayChunk: FlatMesh,
        val treeProp: FlatMesh,
        val streetLampProp: FlatMesh,
        val skylineTowerProp: FlatMesh,
        val checkpointArch: FlatMesh,
        val checkpointArchActive: FlatMesh,
        val circuitTrack: FlatMesh
    )

    fun createAll(trackSpline: TrackSpline): MeshLibrary {
        return MeshLibrary(
            scooterThirdPerson = buildScooterThirdPerson(),
            cockpitCowl = buildCockpitCowl(),
            cockpitHandlebar = buildCockpitHandlebar(),
            sedanCar = buildSedan(),
            hatchCar = buildHatchback(),
            boxTruck = buildBoxTruck(),
            highwayChunk = buildHighwayChunk(),
            treeProp = buildTree(),
            streetLampProp = buildStreetLamp(),
            skylineTowerProp = buildSkylineTower(),
            checkpointArch = buildCheckpointArch(active = false),
            checkpointArchActive = buildCheckpointArch(active = true),
            circuitTrack = buildCircuitTrackMesh(trackSpline)
        )
    }

    /** Ola S1 Pro inspired sleek third-person EV scooter + low-poly rider. */
    private fun buildScooterThirdPerson(): FlatMesh {
        val mb = MeshBuilder()
        // Wheels (dark rubber + alloy hub)
        mb.addBox(0f, 0.28f, -0.78f, 0.16f, 0.52f, 0.52f, 0.10f, 0.11f, 0.14f)
        mb.addBox(0f, 0.28f, 0.72f, 0.18f, 0.52f, 0.52f, 0.10f, 0.11f, 0.14f)
        mb.addBox(0f, 0.28f, -0.78f, 0.18f, 0.24f, 0.24f, 0.58f, 0.64f, 0.72f)
        mb.addBox(0f, 0.28f, 0.72f, 0.20f, 0.24f, 0.24f, 0.58f, 0.64f, 0.72f)

        // Floorboard & battery pack undertray (matte obsidian)
        mb.addBox(0f, 0.32f, -0.05f, 0.56f, 0.14f, 1.05f, 0.14f, 0.17f, 0.22f)
        // Sleek sculpted rear body shell (electric pearl / cyan-tinted aero body)
        mb.addBox(0f, 0.64f, 0.42f, 0.62f, 0.44f, 0.96f, 0.10f, 0.72f, 0.85f)
        // Tapered tail cowl
        mb.addBox(0f, 0.68f, 0.94f, 0.46f, 0.28f, 0.26f, 0.08f, 0.60f, 0.74f)
        // Glowing signature crimson LED taillight bar
        mb.addBox(0f, 0.72f, 1.08f, 0.44f, 0.10f, 0.06f, 1.0f, 0.14f, 0.24f)
        // Seat cushion
        mb.addBox(0f, 0.90f, 0.38f, 0.48f, 0.12f, 0.82f, 0.12f, 0.14f, 0.18f)

        // Front aerodynamic apron
        mb.addBox(0f, 0.72f, -0.64f, 0.54f, 0.68f, 0.34f, 0.10f, 0.72f, 0.85f)
        // Iconic Ola twin-pod glowing headlamp bar
        mb.addBox(0f, 0.96f, -0.82f, 0.42f, 0.14f, 0.08f, 0.75f, 0.98f, 1.0f)
        // Handlebar stem & grips
        mb.addBox(0f, 1.12f, -0.60f, 0.82f, 0.08f, 0.10f, 0.18f, 0.21f, 0.26f)
        mb.addBox(-0.36f, 1.12f, -0.60f, 0.16f, 0.09f, 0.11f, 0.0f, 0.92f, 0.98f)
        mb.addBox(0.36f, 1.12f, -0.60f, 0.16f, 0.09f, 0.11f, 0.0f, 0.92f, 0.98f)

        // Stylized low-poly rider (jacket + helmet + arms reaching to bars)
        mb.addBox(0f, 1.24f, 0.14f, 0.44f, 0.56f, 0.30f, 0.18f, 0.22f, 0.30f)
        mb.addBox(0f, 1.24f, 0.30f, 0.30f, 0.42f, 0.06f, 0.0f, 0.88f, 0.94f) // aero spine stripe
        // Helmet + visor
        mb.addBox(0f, 1.66f, 0.08f, 0.32f, 0.32f, 0.36f, 0.92f, 0.95f, 0.98f)
        mb.addBox(0f, 1.66f, -0.10f, 0.28f, 0.12f, 0.06f, 0.05f, 0.12f, 0.20f)
        // Arms
        mb.addBox(-0.28f, 1.24f, -0.24f, 0.12f, 0.14f, 0.64f, 0.16f, 0.20f, 0.27f)
        mb.addBox(0.28f, 1.24f, -0.24f, 0.12f, 0.14f, 0.64f, 0.16f, 0.20f, 0.27f)
        return mb.build()
    }

    /** First-person fixed front apron lower fairing visible at bottom of cockpit view. */
    private fun buildCockpitCowl(): FlatMesh {
        val mb = MeshBuilder()
        // Sculpted lower aero cowl sloping forward
        mb.addBox(0f, -0.58f, -0.92f, 0.78f, 0.28f, 0.55f, 0.09f, 0.14f, 0.22f)
        mb.addBox(0f, -0.45f, -1.16f, 0.62f, 0.12f, 0.30f, 0.0f, 0.78f, 0.90f)
        return mb.build()
    }

    /** First-person rotating handlebar, MoveOS dash bezel, switchgear pods, levers & mirrors. */
    private fun buildCockpitHandlebar(): FlatMesh {
        val mb = MeshBuilder()
        // Central MoveOS dashboard binnacle & glass bezel
        mb.addBox(0f, -0.28f, -0.78f, 0.44f, 0.24f, 0.14f, 0.10f, 0.13f, 0.18f)
        mb.addBox(0f, -0.27f, -0.70f, 0.36f, 0.17f, 0.03f, 0.02f, 0.32f, 0.42f) // subtle screen glow
        mb.addBox(0f, -0.16f, -0.78f, 0.46f, 0.03f, 0.16f, 0.0f, 0.90f, 1.0f)   // cyan visor rim

        // Wide handlebars extending left & right
        mb.addBox(-0.46f, -0.34f, -0.68f, 0.54f, 0.07f, 0.08f, 0.16f, 0.19f, 0.24f)
        mb.addBox(0.46f, -0.34f, -0.68f, 0.54f, 0.07f, 0.08f, 0.16f, 0.19f, 0.24f)

        // Left switchgear pod (Indicators + Cruise/R button accented in cyan/emerald)
        mb.addBox(-0.34f, -0.33f, -0.66f, 0.12f, 0.11f, 0.11f, 0.20f, 0.24f, 0.32f)
        mb.addBox(-0.34f, -0.27f, -0.64f, 0.06f, 0.03f, 0.04f, 0.0f, 0.95f, 0.55f)
        // Right throttle grip & switchgear pod
        mb.addBox(0.34f, -0.33f, -0.66f, 0.12f, 0.11f, 0.11f, 0.20f, 0.24f, 0.32f)

        // Textured grips
        mb.addBox(-0.62f, -0.34f, -0.66f, 0.28f, 0.085f, 0.085f, 0.08f, 0.09f, 0.12f)
        mb.addBox(0.62f, -0.34f, -0.66f, 0.28f, 0.085f, 0.085f, 0.08f, 0.09f, 0.12f)
        // Bar-end accents
        mb.addBox(-0.77f, -0.34f, -0.66f, 0.04f, 0.085f, 0.085f, 0.0f, 0.92f, 1.0f)
        mb.addBox(0.77f, -0.34f, -0.66f, 0.04f, 0.085f, 0.085f, 0.0f, 0.92f, 1.0f)

        // Brake levers forward of grips
        mb.addBox(-0.56f, -0.34f, -0.78f, 0.26f, 0.03f, 0.04f, 0.72f, 0.76f, 0.82f)
        mb.addBox(0.56f, -0.34f, -0.78f, 0.26f, 0.03f, 0.04f, 0.72f, 0.76f, 0.82f)

        // Mirror stalks + sleek geometric mirror housings
        mb.addBox(-0.44f, -0.18f, -0.74f, 0.03f, 0.26f, 0.03f, 0.22f, 0.25f, 0.30f)
        mb.addBox(-0.54f, -0.05f, -0.74f, 0.22f, 0.11f, 0.06f, 0.14f, 0.17f, 0.23f)
        mb.addBox(0.44f, -0.18f, -0.74f, 0.03f, 0.26f, 0.03f, 0.22f, 0.25f, 0.30f)
        mb.addBox(0.54f, -0.05f, -0.74f, 0.22f, 0.11f, 0.06f, 0.14f, 0.17f, 0.23f)
        return mb.build()
    }

    private fun buildSedan(): FlatMesh {
        val mb = MeshBuilder()
        // Lower chassis (neutral light tint so shader uColorTint can recolor per pooled car!)
        mb.addBox(0f, 0.52f, 0f, 1.88f, 0.64f, 4.30f, 0.95f, 0.95f, 0.95f)
        // Upper cabin greenhouse
        mb.addBox(0f, 1.06f, 0.15f, 1.56f, 0.52f, 2.15f, 0.22f, 0.28f, 0.38f)
        mb.addBox(0f, 1.33f, 0.15f, 1.48f, 0.06f, 1.95f, 0.92f, 0.92f, 0.92f)
        // 4 wheels
        mb.addBox(-0.92f, 0.30f, -1.30f, 0.24f, 0.58f, 0.58f, 0.10f, 0.10f, 0.12f)
        mb.addBox(0.92f, 0.30f, -1.30f, 0.24f, 0.58f, 0.58f, 0.10f, 0.10f, 0.12f)
        mb.addBox(-0.92f, 0.30f, 1.30f, 0.24f, 0.58f, 0.58f, 0.10f, 0.10f, 0.12f)
        mb.addBox(0.92f, 0.30f, 1.30f, 0.24f, 0.58f, 0.58f, 0.10f, 0.10f, 0.12f)
        // Headlights (-Z) & Taillights (+Z)
        mb.addBox(-0.62f, 0.58f, -2.17f, 0.42f, 0.16f, 0.06f, 1.0f, 0.98f, 0.80f)
        mb.addBox(0.62f, 0.58f, -2.17f, 0.42f, 0.16f, 0.06f, 1.0f, 0.98f, 0.80f)
        mb.addBox(-0.62f, 0.58f, 2.17f, 0.44f, 0.16f, 0.06f, 1.0f, 0.16f, 0.22f)
        mb.addBox(0.62f, 0.58f, 2.17f, 0.44f, 0.16f, 0.06f, 1.0f, 0.16f, 0.22f)
        return mb.build()
    }

    private fun buildHatchback(): FlatMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, 0.50f, 0f, 1.76f, 0.62f, 3.55f, 0.95f, 0.95f, 0.95f)
        mb.addBox(0f, 1.08f, 0.30f, 1.52f, 0.58f, 2.25f, 0.20f, 0.26f, 0.35f)
        mb.addBox(0f, 1.38f, 0.30f, 1.44f, 0.06f, 2.10f, 0.92f, 0.92f, 0.92f)
        mb.addBox(-0.86f, 0.28f, -1.08f, 0.22f, 0.54f, 0.54f, 0.10f, 0.10f, 0.12f)
        mb.addBox(0.86f, 0.28f, -1.08f, 0.22f, 0.54f, 0.54f, 0.10f, 0.10f, 0.12f)
        mb.addBox(-0.86f, 0.28f, 1.08f, 0.22f, 0.54f, 0.54f, 0.10f, 0.10f, 0.12f)
        mb.addBox(0.86f, 0.28f, 1.08f, 0.22f, 0.54f, 0.54f, 0.10f, 0.10f, 0.12f)
        mb.addBox(-0.56f, 0.55f, -1.79f, 0.38f, 0.16f, 0.06f, 1.0f, 0.98f, 0.82f)
        mb.addBox(0.56f, 0.55f, -1.79f, 0.38f, 0.16f, 0.06f, 1.0f, 0.98f, 0.82f)
        mb.addBox(-0.56f, 0.58f, 1.79f, 0.38f, 0.18f, 0.06f, 1.0f, 0.15f, 0.20f)
        mb.addBox(0.56f, 0.58f, 1.79f, 0.38f, 0.18f, 0.06f, 1.0f, 0.15f, 0.20f)
        return mb.build()
    }

    private fun buildBoxTruck(): FlatMesh {
        val mb = MeshBuilder()
        // Front cab
        mb.addBox(0f, 1.05f, -2.05f, 2.10f, 1.45f, 1.70f, 0.92f, 0.92f, 0.94f)
        mb.addBox(0f, 1.32f, -2.86f, 1.88f, 0.58f, 0.12f, 0.18f, 0.24f, 0.34f) // windshield
        // Tall cargo box
        mb.addBox(0f, 1.62f, 0.72f, 2.24f, 2.28f, 3.95f, 0.90f, 0.92f, 0.95f)
        // Side accent stripe
        mb.addBox(-1.14f, 1.62f, 0.72f, 0.04f, 0.30f, 3.70f, 0.10f, 0.65f, 0.85f)
        mb.addBox(1.14f, 1.62f, 0.72f, 0.04f, 0.30f, 3.70f, 0.10f, 0.65f, 0.85f)
        // Wheels
        mb.addBox(-1.05f, 0.38f, -1.95f, 0.28f, 0.76f, 0.76f, 0.10f, 0.10f, 0.12f)
        mb.addBox(1.05f, 0.38f, -1.95f, 0.28f, 0.76f, 0.76f, 0.10f, 0.10f, 0.12f)
        mb.addBox(-1.05f, 0.38f, 1.55f, 0.28f, 0.76f, 0.76f, 0.10f, 0.10f, 0.12f)
        mb.addBox(1.05f, 0.38f, 1.55f, 0.28f, 0.76f, 0.76f, 0.10f, 0.10f, 0.12f)
        // Lights
        mb.addBox(-0.74f, 0.68f, -2.92f, 0.40f, 0.18f, 0.06f, 1.0f, 0.96f, 0.76f)
        mb.addBox(0.74f, 0.68f, -2.92f, 0.40f, 0.18f, 0.06f, 1.0f, 0.96f, 0.76f)
        mb.addBox(-0.82f, 0.72f, 2.71f, 0.38f, 0.18f, 0.06f, 1.0f, 0.14f, 0.20f)
        mb.addBox(0.82f, 0.72f, 2.71f, 0.38f, 0.18f, 0.06f, 1.0f, 0.14f, 0.20f)
        return mb.build()
    }

    /** 12m long 4-lane highway chunk (road width 14.0m: lanes at -5.25, -1.75, +1.75, +5.25). */
    private fun buildHighwayChunk(): FlatMesh {
        val mb = MeshBuilder()
        val halfLen = 6.0f
        val halfRoad = 7.2f
        // Ground flanking terrain strips
        mb.addQuad(-44f, -0.06f, halfLen, -halfRoad, -0.06f, halfLen, -halfRoad, -0.06f, -halfLen, -44f, -0.06f, -halfLen, 0.12f, 0.22f, 0.18f)
        mb.addQuad(halfRoad, -0.06f, halfLen, 44f, -0.06f, halfLen, 44f, -0.06f, -halfLen, halfRoad, -0.06f, -halfLen, 0.12f, 0.22f, 0.18f)

        // Asphalt deck
        mb.addQuad(-halfRoad, 0f, halfLen, halfRoad, 0f, halfLen, halfRoad, 0f, -halfLen, -halfRoad, 0f, -halfLen, 0.16f, 0.19f, 0.24f)

        // Double amber center divider separating oncoming (left 2 lanes) vs same-direction (right 2 lanes)
        mb.addQuad(-0.18f, 0.02f, halfLen, -0.06f, 0.02f, halfLen, -0.06f, 0.02f, -halfLen, -0.18f, 0.02f, -halfLen, 1.0f, 0.72f, 0.08f)
        mb.addQuad(0.06f, 0.02f, halfLen, 0.18f, 0.02f, halfLen, 0.18f, 0.02f, -halfLen, 0.06f, 0.02f, -halfLen, 1.0f, 0.72f, 0.08f)

        // Dashed lane stripes at x = -3.5 and x = +3.5
        mb.addQuad(-3.58f, 0.02f, 2.4f, -3.42f, 0.02f, 2.4f, -3.42f, 0.02f, -2.4f, -3.58f, 0.02f, -2.4f, 0.88f, 0.94f, 1.0f)
        mb.addQuad(3.42f, 0.02f, 2.4f, 3.58f, 0.02f, 2.4f, 3.58f, 0.02f, -2.4f, 3.42f, 0.02f, -2.4f, 0.88f, 0.94f, 1.0f)

        // Alternating high-contrast curbs & guardrails
        mb.addBox(-halfRoad - 0.35f, 0.12f, -3.0f, 0.70f, 0.24f, 6.0f, 0.95f, 0.22f, 0.30f)
        mb.addBox(-halfRoad - 0.35f, 0.12f, 3.0f, 0.70f, 0.24f, 6.0f, 0.92f, 0.95f, 0.98f)
        mb.addBox(halfRoad + 0.35f, 0.12f, -3.0f, 0.70f, 0.24f, 6.0f, 0.95f, 0.22f, 0.30f)
        mb.addBox(halfRoad + 0.35f, 0.12f, 3.0f, 0.70f, 0.24f, 6.0f, 0.92f, 0.95f, 0.98f)

        // Sleek low barrier rails with glowing cyan top strip
        mb.addBox(-halfRoad - 0.85f, 0.45f, 0f, 0.22f, 0.55f, 12.0f, 0.24f, 0.29f, 0.38f)
        mb.addBox(halfRoad + 0.85f, 0.45f, 0f, 0.22f, 0.55f, 12.0f, 0.24f, 0.29f, 0.38f)
        mb.addBox(-halfRoad - 0.85f, 0.76f, 0f, 0.14f, 0.08f, 12.0f, 0.0f, 0.86f, 0.98f)
        mb.addBox(halfRoad + 0.85f, 0.76f, 0f, 0.14f, 0.08f, 12.0f, 0.0f, 0.86f, 0.98f)
        return mb.build()
    }

    private fun buildTree(): FlatMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, 1.0f, 0f, 0.45f, 2.0f, 0.45f, 0.34f, 0.22f, 0.14f)
        mb.addPyramidCone(0f, 1.8f, 0f, 1.65f, 2.4f, 6, 0.08f, 0.56f, 0.36f)
        mb.addPyramidCone(0f, 3.2f, 0f, 1.25f, 2.1f, 6, 0.10f, 0.70f, 0.44f)
        mb.addPyramidCone(0f, 4.4f, 0f, 0.85f, 1.6f, 6, 0.14f, 0.82f, 0.50f)
        return mb.build()
    }

    private fun buildStreetLamp(): FlatMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, 3.2f, 0f, 0.20f, 6.4f, 0.20f, 0.32f, 0.38f, 0.48f)
        mb.addBox(1.1f, 6.35f, 0f, 2.4f, 0.16f, 0.18f, 0.36f, 0.42f, 0.52f)
        mb.addBox(2.0f, 6.22f, 0f, 0.70f, 0.12f, 0.30f, 0.65f, 0.98f, 1.0f)
        return mb.build()
    }

    private fun buildSkylineTower(): FlatMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, 7.5f, 0f, 6.5f, 15.0f, 6.5f, 0.16f, 0.21f, 0.30f)
        // Illuminated horizontal glass bands
        mb.addBox(0f, 4.5f, 0f, 6.62f, 0.35f, 6.62f, 0.0f, 0.76f, 0.90f)
        mb.addBox(0f, 8.5f, 0f, 6.62f, 0.35f, 6.62f, 0.0f, 0.76f, 0.90f)
        mb.addBox(0f, 12.5f, 0f, 6.62f, 0.35f, 6.62f, 0.0f, 0.88f, 0.62f)
        mb.addBox(0f, 15.3f, 0f, 5.2f, 0.6f, 5.2f, 0.12f, 0.16f, 0.24f)
        return mb.build()
    }

    private fun buildCheckpointArch(active: Boolean): FlatMesh {
        val mb = MeshBuilder()
        val r = if (active) 0.0f else 0.18f
        val g = if (active) 0.96f else 0.48f
        val b = if (active) 0.65f else 0.62f
        val halfSpan = 6.9f
        // Twin pylons
        mb.addBox(-halfSpan, 2.6f, 0f, 0.55f, 5.2f, 0.55f, 0.18f, 0.22f, 0.30f)
        mb.addBox(halfSpan, 2.6f, 0f, 0.55f, 5.2f, 0.55f, 0.18f, 0.22f, 0.30f)
        // Glowing pylon strips
        mb.addBox(-halfSpan + 0.30f, 2.6f, 0f, 0.12f, 4.8f, 0.22f, r, g, b)
        mb.addBox(halfSpan - 0.30f, 2.6f, 0f, 0.12f, 4.8f, 0.22f, r, g, b)
        // Overhead luminous timing gantry
        mb.addBox(0f, 5.25f, 0f, halfSpan * 2f + 0.7f, 0.68f, 0.50f, r, g, b)
        // Ground laser timing strip
        mb.addQuad(-halfSpan, 0.04f, 0.22f, halfSpan, 0.04f, 0.22f, halfSpan, 0.04f, -0.22f, -halfSpan, 0.04f, -0.22f, r, g, b)
        return mb.build()
    }

    /** Generates a single unified flat-shaded mesh for the closed Catmull-Rom urban spline track. */
    private fun buildCircuitTrackMesh(spline: TrackSpline): FlatMesh {
        val mb = MeshBuilder(initialFloats = 32768)
        val n = spline.sampleCount
        val halfW = TrackSpline.HALF_ROAD_WIDTH
        val curbW = 0.75f
        val wallOffset = halfW + curbW + 0.25f

        // Large ground plane beneath entire urban circuit
        mb.addQuad(-450f, -0.14f, 450f, 450f, -0.14f, 450f, 450f, -0.14f, -450f, -450f, -0.14f, -450f, 0.09f, 0.13f, 0.16f)

        for (i in 0 until n) {
            val j = (i + 1) % n
            val x0 = spline.posX[i]; val z0 = spline.posZ[i]
            val rx0 = spline.rightX[i]; val rz0 = spline.rightZ[i]
            val x1 = spline.posX[j]; val z1 = spline.posZ[j]
            val rx1 = spline.rightX[j]; val rz1 = spline.rightZ[j]

            // Main asphalt ribbon
            val lx0 = x0 - rx0 * halfW; val lz0 = z0 - rz0 * halfW
            val rxp0 = x0 + rx0 * halfW; val rzp0 = z0 + rz0 * halfW
            val lx1 = x1 - rx1 * halfW; val lz1 = z1 - rz1 * halfW
            val rxp1 = x1 + rx1 * halfW; val rzp1 = z1 + rz1 * halfW

            val asphaltShade = if (i % 2 == 0) 0.17f else 0.155f
            mb.addQuad(lx0, 0f, lz0, rxp0, 0f, rzp0, rxp1, 0f, rzp1, lx1, 0f, lz1, asphaltShade, asphaltShade + 0.02f, asphaltShade + 0.06f)

            // Center dashed racing line / cyan guide
            if (i % 2 == 0) {
                val cHalf = 0.12f
                mb.addQuad(
                    x0 - rx0 * cHalf, 0.025f, z0 - rz0 * cHalf,
                    x0 + rx0 * cHalf, 0.025f, z0 + rz0 * cHalf,
                    x1 + rx1 * cHalf, 0.025f, z1 + rz1 * cHalf,
                    x1 - rx1 * cHalf, 0.025f, z1 - rz1 * cHalf,
                    0.0f, 0.85f, 0.96f
                )
            }

            // Alternating red / white apex curbs on left and right
            val isRed = (i % 2 == 0)
            val cr = if (isRed) 0.95f else 0.94f
            val cg = if (isRed) 0.20f else 0.95f
            val cb = if (isRed) 0.28f else 0.98f

            val lOutX0 = x0 - rx0 * (halfW + curbW); val lOutZ0 = z0 - rz0 * (halfW + curbW)
            val lOutX1 = x1 - rx1 * (halfW + curbW); val lOutZ1 = z1 - rz1 * (halfW + curbW)
            mb.addQuad(lOutX0, 0.06f, lOutZ0, lx0, 0.06f, lz0, lx1, 0.06f, lz1, lOutX1, 0.06f, lOutZ1, cr, cg, cb)

            val rOutX0 = x0 + rx0 * (halfW + curbW); val rOutZ0 = z0 + rz0 * (halfW + curbW)
            val rOutX1 = x1 + rx1 * (halfW + curbW); val rOutZ1 = z1 + rz1 * (halfW + curbW)
            mb.addQuad(rxp0, 0.06f, rzp0, rOutX0, 0.06f, rOutZ0, rOutX1, 0.06f, rOutZ1, rxp1, 0.06f, rzp1, cr, cg, cb)

            // Low urban circuit retaining walls (left & right)
            val lwX0 = x0 - rx0 * wallOffset; val lwZ0 = z0 - rz0 * wallOffset
            val lwX1 = x1 - rx1 * wallOffset; val lwZ1 = z1 - rz1 * wallOffset
            mb.addQuad(lwX0, 0f, lwZ0, lwX1, 0f, lwZ1, lwX1, 0.95f, lwZ1, lwX0, 0.95f, lwZ0, 0.22f, 0.27f, 0.36f)

            val rwX0 = x0 + rx0 * wallOffset; val rwZ0 = z0 + rz0 * wallOffset
            val rwX1 = x1 + rx1 * wallOffset; val rwZ1 = z1 + rz1 * wallOffset
            mb.addQuad(rwX1, 0f, rwZ1, rwX0, 0f, rwZ0, rwX0, 0.95f, rwZ0, rwX1, 0.95f, rwZ1, 0.22f, 0.27f, 0.36f)
        }
        return mb.build()
    }
}
