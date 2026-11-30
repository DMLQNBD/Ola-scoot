package com.example.engine

import com.example.input.CanInputManager
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.GameSettings
import com.example.model.HudTelemetry
import com.example.model.LocalRecords
import com.example.model.PhysicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Pre-allocated object pools & gameplay state machine for Attract Menu,
 * Endless Traffic Racer, and 3-Lap Time Attack Circuit.
 * Zero per-frame heap allocations during simulation.
 */
class GameWorldState(
    val trackSpline: TrackSpline,
    val physics: EvPhysicsEngine
) {
    companion object {
        const val HIGHWAY_CHUNK_LENGTH = 12f
        const val HIGHWAY_POOL_SIZE = 44
        const val TRAFFIC_POOL_SIZE = 18
        const val PROP_POOL_SIZE = 64
        const val TOTAL_TIME_ATTACK_LAPS = 3

        // 4 highway lanes: 0 & 1 are oncoming (+Z), 2 & 3 are same-direction (-Z)
        val LANE_CENTERS = floatArrayOf(-5.25f, -1.75f, 1.75f, 5.25f)

        // Vivid flat-shaded traffic palette (RGB triples)
        val CAR_COLORS = arrayOf(
            floatArrayOf(0.95f, 0.24f, 0.32f), // signal red
            floatArrayOf(0.18f, 0.56f, 0.96f), // cobalt blue
            floatArrayOf(0.98f, 0.72f, 0.14f), // taxi amber
            floatArrayOf(0.90f, 0.94f, 0.98f), // alpine white
            floatArrayOf(0.14f, 0.80f, 0.54f), // emerald teal
            floatArrayOf(0.76f, 0.34f, 0.95f)  // neon violet
        )
    }

    class TrafficCar {
        var active: Boolean = false
        var x: Float = 0f
        var z: Float = 0f
        var speedMps: Float = 15f
        var oncoming: Boolean = false
        var laneIndex: Int = 2
        var variant: Int = 0 // 0=sedan, 1=hatchback, 2=box truck
        var colorIndex: Int = 0
        var nearMissAwarded: Boolean = false
        var halfWidth: Float = 0.95f
        var halfLength: Float = 2.15f
    }

    class SceneryProp {
        var x: Float = 0f
        var z: Float = 0f
        var yawDeg: Float = 0f
        var scale: Float = 1f
        var kind: Int = 0 // 0=tree, 1=streetlamp, 2=skyline tower
    }

    val trafficPool = Array(TRAFFIC_POOL_SIZE) { TrafficCar() }
    val highwayChunkZ = FloatArray(HIGHWAY_POOL_SIZE)
    val highwayProps = Array(PROP_POOL_SIZE) { SceneryProp() }
    val circuitProps = Array(PROP_POOL_SIZE) { SceneryProp() }

    @Volatile var phase: GamePhase = GamePhase.MENU
    @Volatile var mode: GameMode = GameMode.ENDLESS_TRAFFIC

    // Endless Traffic state
    var scoreFloat: Float = 0f
    var comboMultiplier: Int = 1
    var comboDecayTimer: Float = 0f
    var nearMissCount: Int = 0
    var nearMissBannerTimer: Float = 0f
    var distanceMeters: Float = 0f
    var crashFlashTimer: Float = 0f
    var scrapeCooldownTimer: Float = 0f
    var isNewRecord: Boolean = false

    // Time Attack state
    var currentLap: Int = 1
    var nextCheckpointIdx: Int = 1
    var lapStartTimeSec: Double = 0.0
    var raceElapsedSec: Double = 0.0
    var lastLapMillis: Long = 0L
    var sessionBestLapMillis: Long = 0L
    var sectorStartSec: Double = 0.0
    var currentSector: Int = 1
    val currentSectorMillis = LongArray(3)
    var lastSectorDeltaMillis: Long? = null
    var sectorBannerTimer: Float = 0f
    var lastSplineHint: Int = 0
    val splineProj = TrackSpline.ProjectionResult()

    // Attract backdrop timer
    var attractTimeSec: Float = 0f

    // Simple fast deterministic PRNG (zero allocation)
    private var rngState: Int = 0x5EED1234

    // Callback fired when a run ends or a new best lap/sector is achieved
    var onRecordsUpdated: ((LocalRecords) -> Unit)? = null
    var savedRecords: LocalRecords = LocalRecords()

    init {
        initCircuitScenery()
        resetHighwayPools(0f)
    }

    fun startNewRace(selectedMode: GameMode, records: LocalRecords) {
        savedRecords = records
        mode = selectedMode
        phase = GamePhase.PLAYING
        isNewRecord = false
        crashFlashTimer = 0f
        scrapeCooldownTimer = 0f

        if (selectedMode == GameMode.ENDLESS_TRAFFIC) {
            physics.reset(startX = LANE_CENTERS[2], startZ = 0f, startHeadingRad = 0f, initialSpeedMps = 14f)
            scoreFloat = 0f
            comboMultiplier = 1
            comboDecayTimer = 0f
            nearMissCount = 0
            nearMissBannerTimer = 0f
            distanceMeters = 0f
            resetHighwayPools(0f)
            spawnInitialTraffic()
        } else {
            val sx = trackSpline.posX[0]
            val sz = trackSpline.posZ[0]
            val syaw = trackSpline.yawRad[0]
            physics.reset(startX = sx, startZ = sz, startHeadingRad = syaw, initialSpeedMps = 8f)
            lastSplineHint = 0
            currentLap = 1
            nextCheckpointIdx = 1
            raceElapsedSec = 0.0
            lapStartTimeSec = 0.0
            sectorStartSec = 0.0
            currentSector = 1
            currentSectorMillis[0] = 0L
            currentSectorMillis[1] = 0L
            currentSectorMillis[2] = 0L
            lastLapMillis = 0L
            sessionBestLapMillis = records.bestLapMillis
            lastSectorDeltaMillis = null
            sectorBannerTimer = 0f
        }
    }

    fun returnToMenu() {
        phase = GamePhase.MENU
        mode = GameMode.ENDLESS_TRAFFIC
        physics.reset(startX = LANE_CENTERS[2], startZ = 0f, startHeadingRad = 0f, initialSpeedMps = 18f)
        resetHighwayPools(0f)
    }

    fun update(dt: Float, input: CanInputManager.FrameInput, settings: GameSettings) {
        if (crashFlashTimer > 0f) crashFlashTimer = max(0f, crashFlashTimer - dt)
        if (scrapeCooldownTimer > 0f) scrapeCooldownTimer = max(0f, scrapeCooldownTimer - dt)
        if (nearMissBannerTimer > 0f) nearMissBannerTimer = max(0f, nearMissBannerTimer - dt)
        if (sectorBannerTimer > 0f) sectorBannerTimer = max(0f, sectorBannerTimer - dt)

        when (phase) {
            GamePhase.MENU -> {
                attractTimeSec += dt
                physics.speedMps = 22f
                physics.z -= physics.speedMps * dt
                physics.x = LANE_CENTERS[2] + sin(attractTimeSec * 0.6f) * 1.4f
                physics.leanAngleDeg = cos(attractTimeSec * 0.6f) * 10f
                recycleHighwayPools(physics.z)
            }

            GamePhase.PLAYING -> {
                if (mode == GameMode.ENDLESS_TRAFFIC) {
                    updateEndlessTraffic(dt, input, settings)
                } else {
                    updateTimeAttack(dt, input, settings)
                }
            }

            GamePhase.PAUSED, GamePhase.FINISHED -> Unit
        }
    }

    private fun updateEndlessTraffic(
        dt: Float,
        input: CanInputManager.FrameInput,
        settings: GameSettings
    ) {
        // Escalating speed/difficulty as distance grows
        val difficultyFactor = (1f + (distanceMeters / 3000f)).coerceAtMost(1.28f)
        physics.step(
            dt = dt,
            input = input,
            physicsMode = settings.physicsMode,
            endlessHighwayMode = true,
            speedMultiplier = difficultyFactor
        )

        // Clamp within highway barriers
        val maxRoadX = 6.75f
        if (physics.x < -maxRoadX) {
            physics.x = -maxRoadX
            physics.lateralVelocity = max(0f, physics.lateralVelocity)
        } else if (physics.x > maxRoadX) {
            physics.x = maxRoadX
            physics.lateralVelocity = -max(0f, -physics.lateralVelocity)
        }

        val moved = physics.speedMps * dt
        distanceMeters += moved
        // Oncoming lane bonus rewards daring overtakes
        val wrongWayBonus = if (physics.x < -0.2f && physics.speedMps > 16f) 1.5f else 1.0f
        scoreFloat += moved * comboMultiplier * wrongWayBonus * 0.85f

        if (comboDecayTimer > 0f) {
            comboDecayTimer -= dt
            if (comboDecayTimer <= 0f) {
                comboMultiplier = 1
            }
        }

        recycleHighwayPools(physics.z)
        updateTrafficPool(dt, difficultyFactor, settings.physicsMode)
    }

    private fun updateTrafficPool(dt: Float, difficulty: Float, physicsMode: PhysicsMode) {
        val playerX = physics.x
        val playerZ = physics.z
        val scooterHalfW = 0.42f
        val scooterHalfL = 0.98f

        for (i in 0 until TRAFFIC_POOL_SIZE) {
            val car = trafficPool[i]
            if (!car.active) continue

            // Move car along highway (-Z is forward for player)
            if (car.oncoming) {
                car.z += car.speedMps * dt
            } else {
                car.z -= car.speedMps * dt
            }

            // Recycle cars well behind player
            if (car.z > playerZ + 28f) {
                respawnTrafficCar(car, playerZ - 140f - nextFloat() * 190f, difficulty)
                continue
            }

            // Collision & Near-Miss detection
            val dx = abs(playerX - car.x)
            val dz = abs(playerZ - car.z)
            val hitX = scooterHalfW + car.halfWidth
            val hitZ = scooterHalfL + car.halfLength

            if (dx < hitX && dz < hitZ) {
                // In Arcade mode, light side scrapes bounce forgivingly instead of instant game over
                val isSideScrape = physicsMode == PhysicsMode.ARCADE && dx > hitX * 0.68f && scrapeCooldownTimer <= 0f
                if (isSideScrape) {
                    val pushDir = if (playerX >= car.x) 1f else -1f
                    physics.x += pushDir * 0.75f
                    physics.lateralVelocity = pushDir * 6f
                    physics.speedMps *= 0.72f
                    comboMultiplier = 1
                    crashFlashTimer = 0.35f
                    scrapeCooldownTimer = 0.8f
                } else {
                    // Direct collision -> End run and save high score
                    physics.speedMps = 0f
                    crashFlashTimer = 0.65f
                    phase = GamePhase.FINISHED
                    val finalScore = scoreFloat.toInt()
                    if (finalScore > savedRecords.endlessHighScore) {
                        isNewRecord = true
                        savedRecords = savedRecords.copy(endlessHighScore = finalScore)
                        onRecordsUpdated?.invoke(savedRecords)
                    }
                    return
                }
            } else if (!car.nearMissAwarded && dz < hitZ + 1.6f && dx < hitX + 1.35f && physics.speedMps > 14f) {
                // Near-miss combo boost!
                car.nearMissAwarded = true
                nearMissCount++
                comboMultiplier = (comboMultiplier + 1).coerceAtMost(8)
                comboDecayTimer = 4.5f
                nearMissBannerTimer = 1.4f
                scoreFloat += 150f * comboMultiplier
            }
        }
    }

    private fun updateTimeAttack(
        dt: Float,
        input: CanInputManager.FrameInput,
        settings: GameSettings
    ) {
        raceElapsedSec += dt
        physics.step(
            dt = dt,
            input = input,
            physicsMode = settings.physicsMode,
            endlessHighwayMode = false,
            speedMultiplier = 1.04f
        )

        // Project onto spline & enforce urban retaining walls
        trackSpline.project(physics.x, physics.z, lastSplineHint, splineProj)
        lastSplineHint = splineProj.nearestIndex

        val maxLat = TrackSpline.HALF_ROAD_WIDTH + 0.35f
        if (abs(splineProj.lateralOffset) > maxLat) {
            val sign = if (splineProj.lateralOffset >= 0f) 1f else -1f
            physics.x = splineProj.centerX + splineProj.trackRightX * sign * maxLat
            physics.z = splineProj.centerZ + splineProj.trackRightZ * sign * maxLat
            physics.speedMps *= 0.84f
            physics.lateralVelocity = 0f
            crashFlashTimer = 0.2f
        }

        // Check proximity to active glowing checkpoint arch
        val cpSample = trackSpline.checkpointSampleIndices[nextCheckpointIdx]
        val cpX = trackSpline.posX[cpSample]
        val cpZ = trackSpline.posZ[cpSample]
        val dx = physics.x - cpX
        val dz = physics.z - cpZ
        if (dx * dx + dz * dz < 88f) { // ~9.4m gate trigger radius across 13m track
            val checkpointsPerSector = TrackSpline.CHECKPOINT_COUNT / TrackSpline.SECTORS_COUNT
            if (nextCheckpointIdx == 0) {
                // Completed a full lap (and Sector 3)
                val nowSec = raceElapsedSec
                val s3Ms = ((nowSec - sectorStartSec) * 1000.0).toLong()
                currentSectorMillis[2] = s3Ms
                updateSectorRecord(2, s3Ms)

                val lapMs = ((nowSec - lapStartTimeSec) * 1000.0).toLong()
                lastLapMillis = lapMs
                if (savedRecords.bestLapMillis == 0L || lapMs < savedRecords.bestLapMillis) {
                    isNewRecord = true
                    sessionBestLapMillis = lapMs
                    savedRecords = savedRecords.copy(bestLapMillis = lapMs)
                    onRecordsUpdated?.invoke(savedRecords)
                }

                if (currentLap >= TOTAL_TIME_ATTACK_LAPS) {
                    phase = GamePhase.FINISHED
                    return
                } else {
                    currentLap++
                    lapStartTimeSec = nowSec
                    sectorStartSec = nowSec
                    currentSector = 1
                }
            } else if (nextCheckpointIdx % checkpointsPerSector == 0) {
                // Sector 1 or Sector 2 split boundary
                val completedSectorIdx = (nextCheckpointIdx / checkpointsPerSector) - 1
                val nowSec = raceElapsedSec
                val splitMs = ((nowSec - sectorStartSec) * 1000.0).toLong()
                if (completedSectorIdx in 0..2) {
                    currentSectorMillis[completedSectorIdx] = splitMs
                    updateSectorRecord(completedSectorIdx, splitMs)
                }
                sectorStartSec = nowSec
                currentSector = (completedSectorIdx + 2).coerceAtMost(3)
            }

            nextCheckpointIdx = (nextCheckpointIdx + 1) % TrackSpline.CHECKPOINT_COUNT
        }
    }

    private fun updateSectorRecord(sectorIdx: Int, splitMs: Long) {
        val prevBest = when (sectorIdx) {
            0 -> savedRecords.bestSector1Millis
            1 -> savedRecords.bestSector2Millis
            else -> savedRecords.bestSector3Millis
        }
        lastSectorDeltaMillis = if (prevBest > 0L) splitMs - prevBest else 0L
        sectorBannerTimer = 2.0f

        if (prevBest == 0L || splitMs < prevBest) {
            savedRecords = when (sectorIdx) {
                0 -> savedRecords.copy(bestSector1Millis = splitMs)
                1 -> savedRecords.copy(bestSector2Millis = splitMs)
                else -> savedRecords.copy(bestSector3Millis = splitMs)
            }
            onRecordsUpdated?.invoke(savedRecords)
        }
    }

    private fun resetHighwayPools(originZ: Float) {
        for (i in 0 until HIGHWAY_POOL_SIZE) {
            highwayChunkZ[i] = originZ + 24f - i * HIGHWAY_CHUNK_LENGTH
        }
        for (i in 0 until PROP_POOL_SIZE) {
            val side = if (i % 2 == 0) -1f else 1f
            val prop = highwayProps[i]
            val zPos = originZ + 20f - (i / 2) * 16f
            configureHighwayProp(prop, side, zPos, i)
        }
    }

    private fun recycleHighwayPools(playerZ: Float) {
        var minZ = Float.MAX_VALUE
        for (i in 0 until HIGHWAY_POOL_SIZE) {
            if (highwayChunkZ[i] < minZ) minZ = highwayChunkZ[i]
        }
        for (i in 0 until HIGHWAY_POOL_SIZE) {
            if (highwayChunkZ[i] > playerZ + 30f) {
                minZ -= HIGHWAY_CHUNK_LENGTH
                highwayChunkZ[i] = minZ
            }
        }

        var minPropZ = Float.MAX_VALUE
        for (i in 0 until PROP_POOL_SIZE) {
            if (highwayProps[i].z < minPropZ) minPropZ = highwayProps[i].z
        }
        for (i in 0 until PROP_POOL_SIZE) {
            val prop = highwayProps[i]
            if (prop.z > playerZ + 28f) {
                minPropZ -= 8f
                val side = if (i % 2 == 0) -1f else 1f
                configureHighwayProp(prop, side, minPropZ, i)
            }
        }
    }

    private fun configureHighwayProp(prop: SceneryProp, side: Float, zPos: Float, index: Int) {
        prop.z = zPos
        when (index % 4) {
            0 -> { // Streetlamp close to guardrail
                prop.kind = 1
                prop.x = side * 9.0f
                prop.yawDeg = if (side < 0f) 0f else 180f
                prop.scale = 1f
            }
            1, 2 -> { // Low-poly roadside tree
                prop.kind = 0
                prop.x = side * (11.5f + (index % 3) * 2.4f)
                prop.yawDeg = (index * 37f) % 360f
                prop.scale = 0.85f + (index % 3) * 0.22f
            }
            else -> { // Urban skyline tower
                prop.kind = 2
                prop.x = side * (22.0f + (index % 4) * 3.5f)
                prop.yawDeg = 0f
                prop.scale = 0.9f + (index % 5) * 0.35f
            }
        }
    }

    private fun spawnInitialTraffic() {
        for (i in 0 until TRAFFIC_POOL_SIZE) {
            val zSpawn = -45f - i * 19f - nextFloat() * 8f
            respawnTrafficCar(trafficPool[i], zSpawn, 1.0f)
        }
    }

    private fun respawnTrafficCar(car: TrafficCar, targetZ: Float, difficulty: Float) {
        car.active = true
        car.nearMissAwarded = false
        val lane = nextInt(4)
        car.laneIndex = lane
        car.x = LANE_CENTERS[lane]
        car.z = targetZ
        car.oncoming = lane <= 1

        // Avoid overlapping an existing car in the same lane
        for (i in 0 until TRAFFIC_POOL_SIZE) {
            val other = trafficPool[i]
            if (other !== car && other.active && other.laneIndex == lane && abs(other.z - car.z) < 16f) {
                car.z -= 22f
            }
        }

        val r = nextInt(10)
        car.variant = when {
            r < 5 -> 0 // sedan
            r < 8 -> 1 // hatchback
            else -> 2  // box truck
        }
        car.colorIndex = nextInt(CAR_COLORS.size)
        when (car.variant) {
            0 -> { car.halfWidth = 0.94f; car.halfLength = 2.15f }
            1 -> { car.halfWidth = 0.88f; car.halfLength = 1.78f }
            else -> { car.halfWidth = 1.12f; car.halfLength = 2.85f }
        }
        val baseSpeed = if (car.oncoming) 14f + nextFloat() * 7f else 11f + nextFloat() * 7f
        car.speedMps = baseSpeed * (0.95f + difficulty * 0.12f)
    }

    private fun initCircuitScenery() {
        val n = trackSpline.sampleCount
        for (i in 0 until PROP_POOL_SIZE) {
            val sampleIdx = (i * n) / PROP_POOL_SIZE
            val side = if (i % 2 == 0) -1f else 1f
            val prop = circuitProps[i]
            val offset = when (i % 3) {
                0 -> 9.6f
                1 -> 13.0f
                else -> 20.5f
            }
            prop.x = trackSpline.posX[sampleIdx] + trackSpline.rightX[sampleIdx] * side * offset
            prop.z = trackSpline.posZ[sampleIdx] + trackSpline.rightZ[sampleIdx] * side * offset
            prop.kind = when (i % 3) {
                0 -> 1 // streetlamp
                1 -> 0 // tree
                else -> 2 // skyline block
            }
            prop.yawDeg = (Math.toDegrees(trackSpline.yawRad[sampleIdx].toDouble()).toFloat()) +
                if (side < 0f) 0f else 180f
            prop.scale = if (prop.kind == 2) 0.85f + (i % 4) * 0.35f else 1.0f
        }
    }

    fun buildHudSnapshot(
        inputManager: CanInputManager,
        settings: GameSettings
    ): HudTelemetry {
        val curLapMs = if (mode == GameMode.TIME_ATTACK && phase == GamePhase.PLAYING) {
            ((raceElapsedSec - lapStartTimeSec) * 1000.0).toLong().coerceAtLeast(0L)
        } else 0L

        return HudTelemetry(
            phase = phase,
            mode = mode,
            speedKmh = (physics.speedMps * 3.6f).toInt().coerceAtLeast(0),
            evPowerRatio = physics.evPowerRatio,
            leanDegrees = physics.leanAngleDeg,
            rearTractionSlip = physics.rearTractionSlip,
            inputSource = inputManager.getInputSource(),
            physicsMode = settings.physicsMode,
            cameraMode = settings.cameraMode,
            analogThrottleCalibrated = inputManager.getProfile().analogThrottle.calibrated,
            score = scoreFloat.toInt(),
            comboMultiplier = comboMultiplier,
            nearMissCount = nearMissCount,
            nearMissBannerTimer = nearMissBannerTimer,
            distanceMeters = distanceMeters.toInt(),
            isNewRecord = isNewRecord,
            currentLap = currentLap,
            totalLaps = TOTAL_TIME_ATTACK_LAPS,
            currentLapMillis = curLapMs,
            lastLapMillis = lastLapMillis,
            bestLapMillis = max(sessionBestLapMillis, savedRecords.bestLapMillis),
            currentSector = currentSector,
            sector1Millis = currentSectorMillis[0],
            sector2Millis = currentSectorMillis[1],
            sector3Millis = currentSectorMillis[2],
            lastSectorDeltaMillis = lastSectorDeltaMillis,
            sectorBannerTimer = sectorBannerTimer,
            totalRaceMillis = (raceElapsedSec * 1000.0).toLong()
        )
    }

    private fun nextInt(bound: Int): Int {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return (x and 0x7FFFFFFF) % bound
    }

    private fun nextFloat(): Float = nextInt(10000) / 10000f
}
