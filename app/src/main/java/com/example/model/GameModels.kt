package com.example.model

enum class GameMode {
    ENDLESS_TRAFFIC,
    TIME_ATTACK
}

enum class PhysicsMode {
    ARCADE,
    REALISTIC
}

enum class CameraMode {
    FIRST_PERSON,
    THIRD_PERSON
}

enum class DashboardTheme {
    AMOLED_NIGHT,
    DAY_HIGH_CONTRAST
}

enum class GamePhase {
    MENU,
    PLAYING,
    PAUSED,
    FINISHED
}

enum class InputSource {
    VCAN0_LIVE,
    TOUCH_MODE
}

data class GameSettings(
    val physicsMode: PhysicsMode = PhysicsMode.ARCADE,
    val cameraMode: CameraMode = CameraMode.FIRST_PERSON,
    val theme: DashboardTheme = DashboardTheme.AMOLED_NIGHT,
    val autoAccelerate: Boolean = true
)

data class LocalRecords(
    val endlessHighScore: Int = 0,
    val bestLapMillis: Long = 0L,
    val bestSector1Millis: Long = 0L,
    val bestSector2Millis: Long = 0L,
    val bestSector3Millis: Long = 0L
)

data class CanDiscreteBinding(
    val canId: Int,
    val byteIndex: Int,
    val bitMask: Int,
    val activeValue: Int,
    val calibrated: Boolean = false
)

data class CanAnalogBinding(
    val canId: Int,
    val byteIndex: Int,
    val minVal: Int,
    val maxVal: Int,
    val calibrated: Boolean = false
)

data class CanCalibrationProfile(
    // Pre-seeded defaults listening on confirmed Ola S1 Pro switchgear CAN IDs 0x691, 0x353, 0x6AC
    val steerLeft: CanDiscreteBinding = CanDiscreteBinding(0x691, 0, 0x01, 0x01, false),
    val steerRight: CanDiscreteBinding = CanDiscreteBinding(0x691, 0, 0x02, 0x02, false),
    val cameraConfirm: CanDiscreteBinding = CanDiscreteBinding(0x353, 1, 0x04, 0x04, false),
    val analogThrottle: CanAnalogBinding = CanAnalogBinding(0x6AC, 2, 0, 255, false),
    val analogBrake: CanAnalogBinding = CanAnalogBinding(0x6AC, 3, 0, 255, false)
)

enum class CalibrationStep {
    IDLE,
    BASELINE_SAMPLING,
    STEER_LEFT,
    STEER_RIGHT,
    CAMERA_CONFIRM,
    ANALOG_THROTTLE,
    ANALOG_BRAKE,
    COMPLETE
}

data class CalibrationWizardState(
    val active: Boolean = false,
    val step: CalibrationStep = CalibrationStep.IDLE,
    val baselineProgress: Float = 0f,
    val filteredNoisyBytes: Int = 0,
    val vcanConnected: Boolean = false,
    val lastFramePreview: String = "Waiting for 127.0.0.1:9876...",
    val statusMessage: String = "",
    val draftProfile: CanCalibrationProfile = CanCalibrationProfile()
)

data class HudTelemetry(
    val phase: GamePhase = GamePhase.MENU,
    val mode: GameMode = GameMode.ENDLESS_TRAFFIC,
    val speedKmh: Int = 0,
    val evPowerRatio: Float = 0f, // -1.0 (full regen) .. +1.0 (full motor power)
    val leanDegrees: Float = 0f,
    val rearTractionSlip: Boolean = false,
    val inputSource: InputSource = InputSource.TOUCH_MODE,
    val physicsMode: PhysicsMode = PhysicsMode.ARCADE,
    val cameraMode: CameraMode = CameraMode.FIRST_PERSON,
    val analogThrottleCalibrated: Boolean = false,
    // Endless Traffic telemetry
    val score: Int = 0,
    val comboMultiplier: Int = 1,
    val nearMissCount: Int = 0,
    val nearMissBannerTimer: Float = 0f,
    val distanceMeters: Int = 0,
    val isNewRecord: Boolean = false,
    // Time Attack telemetry
    val currentLap: Int = 1,
    val totalLaps: Int = 3,
    val currentLapMillis: Long = 0L,
    val lastLapMillis: Long = 0L,
    val bestLapMillis: Long = 0L,
    val currentSector: Int = 1,
    val sector1Millis: Long = 0L,
    val sector2Millis: Long = 0L,
    val sector3Millis: Long = 0L,
    val lastSectorDeltaMillis: Long? = null,
    val sectorBannerTimer: Float = 0f,
    val totalRaceMillis: Long = 0L
)
