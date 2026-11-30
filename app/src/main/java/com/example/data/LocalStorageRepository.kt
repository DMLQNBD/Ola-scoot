package com.example.data

import android.content.Context
import com.example.model.CameraMode
import com.example.model.CanAnalogBinding
import com.example.model.CanCalibrationProfile
import com.example.model.CanDiscreteBinding
import com.example.model.DashboardTheme
import com.example.model.GameSettings
import com.example.model.LocalRecords
import com.example.model.PhysicsMode
import org.json.JSONObject
import java.io.File

/**
 * Lightweight local JSON persistence in private app storage (zero external dependencies)
 * for embedded MoveOS scooter dashboards.
 */
class LocalStorageRepository(context: Context) {

    private val configFile = File(context.filesDir, "ola_scoot_racer_state.json")

    data class PersistedBundle(
        val settings: GameSettings = GameSettings(),
        val records: LocalRecords = LocalRecords(),
        val calibration: CanCalibrationProfile = CanCalibrationProfile()
    )

    @Synchronized
    fun load(): PersistedBundle {
        if (!configFile.exists()) return PersistedBundle()
        return try {
            val root = JSONObject(configFile.readText())
            val settingsObj = root.optJSONObject("settings")
            val recordsObj = root.optJSONObject("records")
            val canObj = root.optJSONObject("canCalibration")

            val settings = if (settingsObj != null) {
                GameSettings(
                    physicsMode = parseEnum(settingsObj.optString("physicsMode"), PhysicsMode.ARCADE),
                    cameraMode = parseEnum(settingsObj.optString("cameraMode"), CameraMode.FIRST_PERSON),
                    theme = parseEnum(settingsObj.optString("theme"), DashboardTheme.AMOLED_NIGHT),
                    autoAccelerate = settingsObj.optBoolean("autoAccelerate", true)
                )
            } else GameSettings()

            val records = if (recordsObj != null) {
                LocalRecords(
                    endlessHighScore = recordsObj.optInt("endlessHighScore", 0),
                    bestLapMillis = recordsObj.optLong("bestLapMillis", 0L),
                    bestSector1Millis = recordsObj.optLong("bestSector1Millis", 0L),
                    bestSector2Millis = recordsObj.optLong("bestSector2Millis", 0L),
                    bestSector3Millis = recordsObj.optLong("bestSector3Millis", 0L)
                )
            } else LocalRecords()

            val defaultCan = CanCalibrationProfile()
            val calibration = if (canObj != null) {
                CanCalibrationProfile(
                    steerLeft = parseDiscrete(canObj.optJSONObject("steerLeft"), defaultCan.steerLeft),
                    steerRight = parseDiscrete(canObj.optJSONObject("steerRight"), defaultCan.steerRight),
                    cameraConfirm = parseDiscrete(canObj.optJSONObject("cameraConfirm"), defaultCan.cameraConfirm),
                    analogThrottle = parseAnalog(canObj.optJSONObject("analogThrottle"), defaultCan.analogThrottle),
                    analogBrake = parseAnalog(canObj.optJSONObject("analogBrake"), defaultCan.analogBrake)
                )
            } else defaultCan

            PersistedBundle(settings, records, calibration)
        } catch (_: Exception) {
            PersistedBundle()
        }
    }

    @Synchronized
    fun save(bundle: PersistedBundle) {
        try {
            val root = JSONObject().apply {
                put("settings", JSONObject().apply {
                    put("physicsMode", bundle.settings.physicsMode.name)
                    put("cameraMode", bundle.settings.cameraMode.name)
                    put("theme", bundle.settings.theme.name)
                    put("autoAccelerate", bundle.settings.autoAccelerate)
                })
                put("records", JSONObject().apply {
                    put("endlessHighScore", bundle.records.endlessHighScore)
                    put("bestLapMillis", bundle.records.bestLapMillis)
                    put("bestSector1Millis", bundle.records.bestSector1Millis)
                    put("bestSector2Millis", bundle.records.bestSector2Millis)
                    put("bestSector3Millis", bundle.records.bestSector3Millis)
                })
                put("canCalibration", JSONObject().apply {
                    put("steerLeft", writeDiscrete(bundle.calibration.steerLeft))
                    put("steerRight", writeDiscrete(bundle.calibration.steerRight))
                    put("cameraConfirm", writeDiscrete(bundle.calibration.cameraConfirm))
                    put("analogThrottle", writeAnalog(bundle.calibration.analogThrottle))
                    put("analogBrake", writeAnalog(bundle.calibration.analogBrake))
                })
            }
            configFile.writeText(root.toString(2))
        } catch (_: Exception) {
            // Non-fatal on constrained storage
        }
    }

    private fun writeDiscrete(b: CanDiscreteBinding): JSONObject = JSONObject().apply {
        put("canId", b.canId)
        put("byteIndex", b.byteIndex)
        put("bitMask", b.bitMask)
        put("activeValue", b.activeValue)
        put("calibrated", b.calibrated)
    }

    private fun parseDiscrete(obj: JSONObject?, fallback: CanDiscreteBinding): CanDiscreteBinding {
        if (obj == null) return fallback
        return CanDiscreteBinding(
            canId = obj.optInt("canId", fallback.canId),
            byteIndex = obj.optInt("byteIndex", fallback.byteIndex),
            bitMask = obj.optInt("bitMask", fallback.bitMask),
            activeValue = obj.optInt("activeValue", fallback.activeValue),
            calibrated = obj.optBoolean("calibrated", fallback.calibrated)
        )
    }

    private fun writeAnalog(b: CanAnalogBinding): JSONObject = JSONObject().apply {
        put("canId", b.canId)
        put("byteIndex", b.byteIndex)
        put("minVal", b.minVal)
        put("maxVal", b.maxVal)
        put("calibrated", b.calibrated)
    }

    private fun parseAnalog(obj: JSONObject?, fallback: CanAnalogBinding): CanAnalogBinding {
        if (obj == null) return fallback
        return CanAnalogBinding(
            canId = obj.optInt("canId", fallback.canId),
            byteIndex = obj.optInt("byteIndex", fallback.byteIndex),
            minVal = obj.optInt("minVal", fallback.minVal),
            maxVal = obj.optInt("maxVal", fallback.maxVal),
            calibrated = obj.optBoolean("calibrated", fallback.calibrated)
        )
    }

    private inline fun <reified T : Enum<T>> parseEnum(name: String, fallback: T): T {
        return try {
            enumValueOf<T>(name)
        } catch (_: Exception) {
            fallback
        }
    }
}
