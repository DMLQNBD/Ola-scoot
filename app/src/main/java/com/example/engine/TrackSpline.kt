package com.example.engine

import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Closed-circuit technical urban street circuit sampled along a Catmull-Rom spline
 * into flat primitive arrays for zero-allocation 60 FPS projection & checkpoint tracking.
 */
class TrackSpline {

    companion object {
        const val SAMPLES_PER_SPAN = 20
        const val HALF_ROAD_WIDTH = 6.5f
        const val CHECKPOINT_COUNT = 12
        const val SECTORS_COUNT = 3
    }

    // Curated technical urban street circuit:
    // Start/finish straight -> sweeping fast right -> tight S-chicane -> hairpin -> back straight -> double apex -> final corner
    private val controlPoints = arrayOf(
        floatArrayOf(0f, 0f),
        floatArrayOf(0f, -95f),
        floatArrayOf(28f, -175f),
        floatArrayOf(105f, -205f),
        floatArrayOf(155f, -155f),
        floatArrayOf(128f, -95f),   // chicane apex 1
        floatArrayOf(182f, -45f),   // chicane apex 2
        floatArrayOf(195f, 40f),
        floatArrayOf(135f, 105f),   // technical hairpin entry
        floatArrayOf(55f, 82f),     // hairpin exit
        floatArrayOf(-28f, 105f),
        floatArrayOf(-42f, 52f)
    )

    val sampleCount: Int = controlPoints.size * SAMPLES_PER_SPAN
    val posX = FloatArray(sampleCount)
    val posZ = FloatArray(sampleCount)
    val tanX = FloatArray(sampleCount)
    val tanZ = FloatArray(sampleCount)
    val rightX = FloatArray(sampleCount)
    val rightZ = FloatArray(sampleCount)
    val yawRad = FloatArray(sampleCount)
    val cumulativeDist = FloatArray(sampleCount)
    val totalLength: Float

    val checkpointSampleIndices = IntArray(CHECKPOINT_COUNT)

    data class ProjectionResult(
        var nearestIndex: Int = 0,
        var lateralOffset: Float = 0f,
        var progressDistance: Float = 0f,
        var centerX: Float = 0f,
        var centerZ: Float = 0f,
        var trackRightX: Float = 1f,
        var trackRightZ: Float = 0f,
        var trackYawRad: Float = 0f
    )

    init {
        val nCtrl = controlPoints.size
        var idx = 0
        for (seg in 0 until nCtrl) {
            val p0 = controlPoints[(seg - 1 + nCtrl) % nCtrl]
            val p1 = controlPoints[seg]
            val p2 = controlPoints[(seg + 1) % nCtrl]
            val p3 = controlPoints[(seg + 2) % nCtrl]
            for (s in 0 until SAMPLES_PER_SPAN) {
                val t = s.toFloat() / SAMPLES_PER_SPAN.toFloat()
                posX[idx] = catmullRom(p0[0], p1[0], p2[0], p3[0], t)
                posZ[idx] = catmullRom(p0[1], p1[1], p2[1], p3[1], t)
                idx++
            }
        }

        var distAcc = 0f
        for (i in 0 until sampleCount) {
            val next = (i + 1) % sampleCount
            val prev = (i - 1 + sampleCount) % sampleCount
            val dx = posX[next] - posX[prev]
            val dz = posZ[next] - posZ[prev]
            val len = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-5f)
            val tx = dx / len
            val tz = dz / len
            tanX[i] = tx
            tanZ[i] = tz
            // Right vector in XZ plane (when facing -Z, right is +X): right = (-tz, tx)
            rightX[i] = -tz
            rightZ[i] = tx
            // Forward yaw relative to -Z forward axis
            yawRad[i] = atan2(-tx, -tz)
            cumulativeDist[i] = distAcc

            val stepDx = posX[next] - posX[i]
            val stepDz = posZ[next] - posZ[i]
            distAcc += sqrt(stepDx * stepDx + stepDz * stepDz)
        }
        totalLength = distAcc

        for (c in 0 until CHECKPOINT_COUNT) {
            checkpointSampleIndices[c] = (c * sampleCount) / CHECKPOINT_COUNT
        }
    }

    /** Zero-allocation nearest spline projection around a hint index (or global fallback). */
    fun project(worldX: Float, worldZ: Float, hintIndex: Int, out: ProjectionResult) {
        var bestIdx = hintIndex.coerceIn(0, sampleCount - 1)
        var bestDistSq = Float.MAX_VALUE
        val searchRadius = 24
        for (offset in -searchRadius..searchRadius) {
            val i = ((hintIndex + offset) % sampleCount + sampleCount) % sampleCount
            val dx = worldX - posX[i]
            val dz = worldZ - posZ[i]
            val d2 = dx * dx + dz * dz
            if (d2 < bestDistSq) {
                bestDistSq = d2
                bestIdx = i
            }
        }
        if (bestDistSq > 900f) {
            for (i in 0 until sampleCount) {
                val dx = worldX - posX[i]
                val dz = worldZ - posZ[i]
                val d2 = dx * dx + dz * dz
                if (d2 < bestDistSq) {
                    bestDistSq = d2
                    bestIdx = i
                }
            }
        }
        val dx = worldX - posX[bestIdx]
        val dz = worldZ - posZ[bestIdx]
        out.nearestIndex = bestIdx
        out.lateralOffset = dx * rightX[bestIdx] + dz * rightZ[bestIdx]
        out.progressDistance = cumulativeDist[bestIdx]
        out.centerX = posX[bestIdx]
        out.centerZ = posZ[bestIdx]
        out.trackRightX = rightX[bestIdx]
        out.trackRightZ = rightZ[bestIdx]
        out.trackYawRad = yawRad[bestIdx]
    }

    private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (
            (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            )
    }
}
