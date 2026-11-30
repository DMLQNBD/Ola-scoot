package com.example.engine

import com.example.input.CanInputManager
import com.example.model.PhysicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Direct-drive electric scooter physics engine (no gears, continuous EV torque curve,
 * regenerative braking) with toggleable Arcade and Realistic handling models.
 * Zero heap allocations in update().
 */
class EvPhysicsEngine {

    companion object {
        const val MAX_SPEED_NORMAL_MPS = 34.8f   // ~125 km/h
        const val MAX_SPEED_BOOST_MPS = 40.3f    // ~145 km/h
        const val AUTO_CRUISE_MAX_MPS = 28.5f    // ~103 km/h without boost
    }

    // Core vehicle kinematics (world meters / radians)
    var x: Float = 0f
    var z: Float = 0f
    var headingRad: Float = 0f        // 0 = facing -Z; positive = turned left
    var speedMps: Float = 0f
    var lateralVelocity: Float = 0f   // Used for realistic rear traction drift/slip

    // Visual & dynamic attitude feedback
    var leanAngleDeg: Float = 0f      // Roll angle (negative = leaning left, positive = leaning right)
    var pitchAngleDeg: Float = 0f     // Longitudinal weight transfer (+nose up on accel, -nose dive on brake)
    var handlebarSteerDeg: Float = 0f // Counter-steer / handlebar twist angle
    var evPowerRatio: Float = 0f      // -1.0 (max regen) .. +1.0 (max motor output)
    var rearTractionSlip: Boolean = false
    var frontGripLoad: Float = 0.5f   // Longitudinal load transfer 0.25..0.80

    private var smoothedSteer: Float = 0f
    private var slipOscillationPhase: Float = 0f

    fun reset(startX: Float, startZ: Float, startHeadingRad: Float, initialSpeedMps: Float = 0f) {
        x = startX
        z = startZ
        headingRad = startHeadingRad
        speedMps = initialSpeedMps
        lateralVelocity = 0f
        leanAngleDeg = 0f
        pitchAngleDeg = 0f
        handlebarSteerDeg = 0f
        evPowerRatio = 0f
        rearTractionSlip = false
        frontGripLoad = 0.5f
        smoothedSteer = 0f
        slipOscillationPhase = 0f
    }

    /**
     * Advances direct-drive EV physics for either straight Endless Highway (constrainHeading=true)
     * or free-heading Time Attack spline circuit (constrainHeading=false).
     */
    fun step(
        dt: Float,
        input: CanInputManager.FrameInput,
        physicsMode: PhysicsMode,
        endlessHighwayMode: Boolean,
        speedMultiplier: Float
    ) {
        val topSpeed = when {
            input.boost -> MAX_SPEED_BOOST_MPS * speedMultiplier
            !input.usingAnalogThrottle && input.throttle in 0.65f..0.78f -> AUTO_CRUISE_MAX_MPS * speedMultiplier
            else -> MAX_SPEED_NORMAL_MPS * speedMultiplier
        }

        // --- Direct-Drive EV Powertrain (no gears, high instant low-end torque tapering with speed) ---
        val speedRatio = (speedMps / topSpeed).coerceIn(0f, 1.25f)
        val torqueCurve = (1.18f - 0.72f * speedRatio * speedRatio).coerceIn(0.18f, 1.18f)
        val maxDriveAccel = if (input.boost) 18.5f else 14.5f

        var netAccel = 0f
        if (input.brake > 0.05f) {
            // Progressive regenerative + mechanical braking
            val regenComponent = (speedMps / 18f).coerceIn(0.2f, 1.0f)
            val brakeDecel = if (physicsMode == PhysicsMode.ARCADE) 24.0f else 21.5f
            netAccel = -brakeDecel * input.brake
            evPowerRatio = (-input.brake * regenComponent).coerceIn(-1f, 0f)
        } else if (input.throttle > 0.02f) {
            val drive = maxDriveAccel * input.throttle * torqueCurve
            val aeroDrag = 0.0082f * speedMps * speedMps
            val rollResist = 0.45f
            netAccel = drive - aeroDrag - rollResist
            evPowerRatio = (input.throttle * torqueCurve * 0.92f).coerceIn(0f, 1f)
        } else {
            // Light EV coasting regenerative drag
            val regenCoast = if (speedMps > 2f) -2.8f else -1.5f
            val aeroDrag = 0.0085f * speedMps * speedMps
            netAccel = regenCoast - aeroDrag
            evPowerRatio = if (speedMps > 2f) -0.22f else 0f
        }

        speedMps = (speedMps + netAccel * dt).coerceIn(0f, topSpeed)

        // Longitudinal weight transfer (pitch & front/rear load distribution)
        val targetPitch = (netAccel * 0.24f).coerceIn(-4.8f, 4.2f)
        pitchAngleDeg += (targetPitch - pitchAngleDeg) * (dt * 9.0f).coerceAtMost(1f)
        frontGripLoad = (0.5f - netAccel * 0.014f).coerceIn(0.28f, 0.78f)

        // --- Steering, Lean & Grip Physics ---
        if (physicsMode == PhysicsMode.ARCADE) {
            stepArcadeHandling(dt, input, endlessHighwayMode)
        } else {
            stepRealisticHandling(dt, input, endlessHighwayMode)
        }

        // Integrate world position
        if (endlessHighwayMode) {
            // Endless highway runs along -Z with crisp lateral weaving on X
            z -= speedMps * dt
            x += lateralVelocity * dt
        } else {
            // Free 2D XZ spline steering
            val fwdX = -sin(headingRad)
            val fwdZ = -cos(headingRad)
            val rightX = cos(headingRad)
            val rightZ = -sin(headingRad)
            x += (fwdX * speedMps + rightX * lateralVelocity) * dt
            z += (fwdZ * speedMps + rightZ * lateralVelocity) * dt
        }
    }

    private fun stepArcadeHandling(
        dt: Float,
        input: CanInputManager.FrameInput,
        endlessHighwayMode: Boolean
    ) {
        rearTractionSlip = false
        val steerRate = 11.5f
        smoothedSteer += (input.steer - smoothedSteer) * (dt * steerRate).coerceAtMost(1f)

        if (endlessHighwayMode) {
            val speedFactor = (speedMps / 10f).coerceIn(0.35f, 1.25f)
            val targetLat = smoothedSteer * 11.8f * speedFactor
            lateralVelocity += (targetLat - lateralVelocity) * (dt * 12.0f).coerceAtMost(1f)
            headingRad = -smoothedSteer * 0.14f
        } else {
            val speedFactor = (speedMps / 8f).coerceIn(0f, 1f)
            val turnRate = (1.95f - (speedMps / MAX_SPEED_BOOST_MPS) * 0.55f).coerceIn(1.15f, 1.95f)
            headingRad -= smoothedSteer * turnRate * speedFactor * dt
            lateralVelocity *= (1f - dt * 10f).coerceAtLeast(0f)
        }

        val targetLean = smoothedSteer * 24f * (speedMps / 14f).coerceIn(0.2f, 1f)
        leanAngleDeg += (targetLean - leanAngleDeg) * (dt * 10f).coerceAtMost(1f)
        handlebarSteerDeg += (smoothedSteer * 18f - handlebarSteerDeg) * (dt * 12f).coerceAtMost(1f)
    }

    private fun stepRealisticHandling(
        dt: Float,
        input: CanInputManager.FrameInput,
        endlessHighwayMode: Boolean
    ) {
        // Progressive lean buildup (slower than arcade, speed-sensitive)
        val steerFilter = 6.2f
        smoothedSteer += (input.steer - smoothedSteer) * (dt * steerFilter).coerceAtMost(1f)

        val speedNorm = (speedMps / MAX_SPEED_NORMAL_MPS).coerceIn(0f, 1.2f)
        val maxLean = 35f * (speedMps / 9f).coerceIn(0.18f, 1f)
        val targetLean = smoothedSteer * maxLean
        leanAngleDeg += (targetLean - leanAngleDeg) * (dt * 5.8f).coerceAtMost(1f)

        // Counter-steer feel above 25 km/h: initiating lean briefly twists bars opposite
        val leanDelta = targetLean - leanAngleDeg
        val counterSteer = if (speedMps > 7f) -leanDelta * 0.35f else smoothedSteer * 16f
        val targetBar = (counterSteer + smoothedSteer * 8f).coerceIn(-22f, 22f)
        handlebarSteerDeg += (targetBar - handlebarSteerDeg) * (dt * 10f).coerceAtMost(1f)

        // Traction circle: heavy braking while leaned over unloads rear tire -> rear traction slip!
        val leanRatio = abs(leanAngleDeg) / 35f
        val rearLoad = (1f - frontGripLoad).coerceIn(0.22f, 0.72f)
        val combinedDemand = leanRatio * 0.85f + input.brake * 0.75f
        val gripLimit = 0.88f * (rearLoad / 0.5f).coerceIn(0.62f, 1.15f)
        val isSlipping = speedMps > 11f && combinedDemand > gripLimit && input.brake > 0.35f && leanRatio > 0.35f
        rearTractionSlip = isSlipping

        if (endlessHighwayMode) {
            // Speed-dependent turn authority & inertia
            val turnAuthority = (9.6f / (1f + speedNorm * 0.28f)) * (speedMps / 8f).coerceIn(0.2f, 1.1f)
            var desiredLat = (leanAngleDeg / 35f) * turnAuthority
            if (isSlipping) {
                slipOscillationPhase += dt * 16f
                desiredLat += sin(slipOscillationPhase) * 2.8f + (if (leanAngleDeg >= 0f) 2.2f else -2.2f)
            }
            val gripBlend = if (isSlipping) 2.6f else 6.8f
            lateralVelocity += (desiredLat - lateralVelocity) * (dt * gripBlend).coerceAtMost(1f)
            headingRad = (-leanAngleDeg * 0.0055f) + (if (isSlipping) sin(slipOscillationPhase) * 0.08f else 0f)
        } else {
            // Speed-dependent turn radius (wider radius at high speed)
            val speedEnable = (speedMps / 6f).coerceIn(0f, 1f)
            val turnRadiusFactor = 1f / (1f + speedNorm * 0.72f)
            val yawRate = (leanAngleDeg / 35f) * 2.35f * turnRadiusFactor * speedEnable
            headingRad -= yawRate * dt

            // Lateral drift slip when pushing grip limits or braking in a corner
            val slipTarget = if (isSlipping) {
                slipOscillationPhase += dt * 14f
                -(leanAngleDeg / 35f) * 5.8f + sin(slipOscillationPhase) * 1.4f
            } else {
                0f
            }
            val lateralDecay = if (isSlipping) 2.8f else 7.5f
            lateralVelocity += (slipTarget - lateralVelocity) * (dt * lateralDecay).coerceAtMost(1f)
        }
    }
}
