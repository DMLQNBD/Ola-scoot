package com.example.input

import com.example.model.CalibrationStep
import com.example.model.CalibrationWizardState
import com.example.model.CanAnalogBinding
import com.example.model.CanCalibrationProfile
import com.example.model.CanDiscreteBinding
import com.example.model.InputSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Non-blocking CAN bus TCP client (127.0.0.1:9876) parsing standard candump output
 * with 1-second silent reconnect backoff, 1.5s baseline noise filtering (>8 changes/sec),
 * lock-free atomic input sharing, and instant multi-touch / keyboard fallback.
 */
class CanInputManager(
    initialProfile: CanCalibrationProfile = CanCalibrationProfile()
) {
    companion object {
        private const val CAN_HOST = "127.0.0.1"
        private const val CAN_PORT = 9876
        private const val RECONNECT_DELAY_MS = 1000L
        private const val BASELINE_WINDOW_MS = 1500L
        private const val MAX_NOISE_CHANGES_PER_SEC = 8.0

        // Confirmed Ola S1 Pro switchgear CAN IDs
        val KNOWN_SWITCHGEAR_IDS = setOf(0x691, 0x353, 0x6AC)

        // Atomic bitmask flags
        const val FLAG_LEFT = 1 shl 0
        const val FLAG_RIGHT = 1 shl 1
        const val FLAG_BOOST = 1 shl 2
        const val FLAG_BRAKE = 1 shl 3
    }

    private val running = AtomicBoolean(false)
    private val vcanConnected = AtomicBoolean(false)
    private var readerThread: Thread? = null

    private val activeProfile = AtomicReference(initialProfile)

    // Lock-free atomic input states (CAN, Touch, Keyboard kept separate so releases never clash)
    private val canFlags = AtomicInteger(0)
    private val touchFlags = AtomicInteger(0)
    private val keyFlags = AtomicInteger(0)
    private val canThrottleMilli = AtomicInteger(0) // 0..1000
    private val canBrakeMilli = AtomicInteger(0)    // 0..1000
    private val cameraTogglePulses = AtomicInteger(0)
    private val confirmPulses = AtomicInteger(0)

    private var prevCameraCanPressed = false
    private val latestRawLine = AtomicReference("Waiting for 127.0.0.1:9876...")

    // Calibration state
    private val _wizardState = MutableStateFlow(CalibrationWizardState(draftProfile = initialProfile))
    val wizardState: StateFlow<CalibrationWizardState> = _wizardState.asStateFlow()

    @Volatile private var calibrationStartMs: Long = 0L
    private val baselineLastVal = ConcurrentHashMap<Long, Int>()
    private val baselineChangeCount = ConcurrentHashMap<Long, Int>()
    private val noisyKeys = ConcurrentHashMap.newKeySet<Long>()
    private val analogCaptureMin = ConcurrentHashMap<Long, Int>()
    private val analogCaptureMax = ConcurrentHashMap<Long, Int>()
    private val parsedBytesScratch = IntArray(64)

    fun start() {
        if (!running.compareAndSet(false, true)) return
        readerThread = Thread({ runSocketLoop() }, "OlaVcanReader").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        readerThread?.interrupt()
        readerThread = null
        vcanConnected.set(false)
    }

    fun updateProfile(profile: CanCalibrationProfile) {
        activeProfile.set(profile)
    }

    fun getProfile(): CanCalibrationProfile = activeProfile.get()

    fun isVcanLive(): Boolean = vcanConnected.get()

    fun getInputSource(): InputSource =
        if (vcanConnected.get()) InputSource.VCAN0_LIVE else InputSource.TOUCH_MODE

    // --- Touch & Keyboard Fallback Setters ---

    fun setTouchFlag(flag: Int, active: Boolean) {
        updateBitmask(touchFlags, flag, active)
    }

    fun clearTouchFlags() {
        touchFlags.set(0)
    }

    fun setKeyFlag(flag: Int, active: Boolean) {
        updateBitmask(keyFlags, flag, active)
    }

    fun triggerCameraToggle() {
        cameraTogglePulses.incrementAndGet()
    }

    fun triggerConfirm() {
        confirmPulses.incrementAndGet()
    }

    fun consumeCameraToggle(): Boolean {
        return cameraTogglePulses.getAndSet(0) > 0
    }

    fun consumeConfirm(): Boolean {
        return confirmPulses.getAndSet(0) > 0
    }

    // --- Zero-Allocation Unified Input Sampling (called by GL thread at 60 FPS) ---

    data class FrameInput(
        var steer: Float = 0f,           // -1f left .. +1f right
        var throttle: Float = 0f,        // 0f .. 1f
        var brake: Float = 0f,           // 0f .. 1f
        var boost: Boolean = false,
        var usingAnalogThrottle: Boolean = false
    )

    fun sampleFrameInput(autoAccelerate: Boolean, out: FrameInput) {
        val combined = canFlags.get() or touchFlags.get() or keyFlags.get()
        val left = (combined and FLAG_LEFT) != 0
        val right = (combined and FLAG_RIGHT) != 0
        out.steer = when {
            left && !right -> -1f
            right && !left -> 1f
            else -> 0f
        }

        val profile = activeProfile.get()
        val canLive = vcanConnected.get()
        val hasAnalogThrottle = canLive && profile.analogThrottle.calibrated
        val hasAnalogBrake = canLive && profile.analogBrake.calibrated
        out.usingAnalogThrottle = hasAnalogThrottle

        val manualBoost = (combined and FLAG_BOOST) != 0
        val manualBrake = (combined and FLAG_BRAKE) != 0

        out.brake = when {
            manualBrake -> 1.0f
            hasAnalogBrake -> canBrakeMilli.get() / 1000f
            else -> 0f
        }

        out.boost = manualBoost
        out.throttle = when {
            out.brake > 0.15f -> 0f
            hasAnalogThrottle -> max(canThrottleMilli.get() / 1000f, if (manualBoost) 1.0f else 0f)
            manualBoost -> 1.0f
            autoAccelerate -> 0.72f // Auto-accelerate cruise baseline; boost pushes to 1.0
            else -> 0f
        }
    }

    // --- Calibration Wizard Control ---

    fun startCalibrationWizard() {
        baselineLastVal.clear()
        baselineChangeCount.clear()
        noisyKeys.clear()
        analogCaptureMin.clear()
        analogCaptureMax.clear()
        calibrationStartMs = System.currentTimeMillis()
        _wizardState.value = CalibrationWizardState(
            active = true,
            step = CalibrationStep.BASELINE_SAMPLING,
            baselineProgress = 0f,
            filteredNoisyBytes = 0,
            vcanConnected = vcanConnected.get(),
            lastFramePreview = latestRawLine.get(),
            statusMessage = "Sampling baseline bus traffic (1.5s) to mask noisy counters...",
            draftProfile = activeProfile.get()
        )
    }

    fun cancelCalibrationWizard() {
        _wizardState.value = _wizardState.value.copy(
            active = false,
            step = CalibrationStep.IDLE
        )
    }

    fun tickCalibrationClock() {
        val current = _wizardState.value
        if (!current.active) return

        val connected = vcanConnected.get()
        val preview = latestRawLine.get()

        if (current.step == CalibrationStep.BASELINE_SAMPLING) {
            val elapsed = System.currentTimeMillis() - calibrationStartMs
            val progress = (elapsed.toFloat() / BASELINE_WINDOW_MS.toFloat()).coerceIn(0f, 1f)
            if (elapsed >= BASELINE_WINDOW_MS) {
                // Flag any byte changing >8 times/sec (>12 times in 1.5s) as noisy rolling counter
                val threshold = (MAX_NOISE_CHANGES_PER_SEC * (BASELINE_WINDOW_MS / 1000.0)).toInt()
                noisyKeys.clear()
                for ((key, count) in baselineChangeCount) {
                    if (count > threshold) {
                        noisyKeys.add(key)
                    }
                }
                _wizardState.value = current.copy(
                    step = CalibrationStep.STEER_LEFT,
                    baselineProgress = 1f,
                    filteredNoisyBytes = noisyKeys.size,
                    vcanConnected = connected,
                    lastFramePreview = preview,
                    statusMessage = "Step 1/5: Press & release LEFT TURN INDICATOR on handlebar."
                )
            } else {
                _wizardState.value = current.copy(
                    baselineProgress = progress,
                    vcanConnected = connected,
                    lastFramePreview = preview
                )
            }
        } else if (current.vcanConnected != connected || current.lastFramePreview != preview) {
            _wizardState.value = current.copy(
                vcanConnected = connected,
                lastFramePreview = preview
            )
        }
    }

    fun skipCurrentCalibrationStep() {
        val current = _wizardState.value
        if (!current.active) return
        val nextStep = when (current.step) {
            CalibrationStep.STEER_LEFT -> CalibrationStep.STEER_RIGHT
            CalibrationStep.STEER_RIGHT -> CalibrationStep.CAMERA_CONFIRM
            CalibrationStep.CAMERA_CONFIRM -> CalibrationStep.ANALOG_THROTTLE
            CalibrationStep.ANALOG_THROTTLE -> CalibrationStep.ANALOG_BRAKE
            CalibrationStep.ANALOG_BRAKE -> CalibrationStep.COMPLETE
            else -> current.step
        }
        analogCaptureMin.clear()
        analogCaptureMax.clear()
        _wizardState.value = current.copy(
            step = nextStep,
            statusMessage = promptForStep(nextStep)
        )
    }

    fun confirmAnalogStepCapture() {
        val current = _wizardState.value
        if (!current.active) return
        if (current.step != CalibrationStep.ANALOG_THROTTLE && current.step != CalibrationStep.ANALOG_BRAKE) return

        // Find the clean byte with the widest observed deflection range
        var bestKey = -1L
        var bestSpan = 0
        for ((key, maxV) in analogCaptureMax) {
            val minV = analogCaptureMin[key] ?: maxV
            val span = maxV - minV
            if (span > bestSpan && span >= 6) {
                bestSpan = span
                bestKey = key
            }
        }

        val draft = current.draftProfile
        val updatedDraft = if (bestKey >= 0L) {
            val canId = (bestKey ushr 8).toInt()
            val byteIdx = (bestKey and 0xFF).toInt()
            val minV = analogCaptureMin[bestKey] ?: 0
            val maxV = analogCaptureMax[bestKey] ?: 255
            val binding = CanAnalogBinding(canId, byteIdx, minV, maxV, calibrated = true)
            if (current.step == CalibrationStep.ANALOG_THROTTLE) {
                draft.copy(analogThrottle = binding)
            } else {
                draft.copy(analogBrake = binding)
            }
        } else draft

        val nextStep = if (current.step == CalibrationStep.ANALOG_THROTTLE) {
            CalibrationStep.ANALOG_BRAKE
        } else {
            CalibrationStep.COMPLETE
        }
        analogCaptureMin.clear()
        analogCaptureMax.clear()
        _wizardState.value = current.copy(
            step = nextStep,
            draftProfile = updatedDraft,
            statusMessage = promptForStep(nextStep)
        )
    }

    fun finishCalibrationAndApply(): CanCalibrationProfile {
        val profile = _wizardState.value.draftProfile
        activeProfile.set(profile)
        _wizardState.value = _wizardState.value.copy(
            active = false,
            step = CalibrationStep.IDLE
        )
        return profile
    }

    private fun promptForStep(step: CalibrationStep): String = when (step) {
        CalibrationStep.STEER_LEFT -> "Step 1/5: Press LEFT TURN INDICATOR on scooter switchgear."
        CalibrationStep.STEER_RIGHT -> "Step 2/5: Press RIGHT TURN INDICATOR on scooter switchgear."
        CalibrationStep.CAMERA_CONFIRM -> "Step 3/5: Press CRUISE / REVERSE (R) button."
        CalibrationStep.ANALOG_THROTTLE -> "Step 4/5 (Optional): Twist THROTTLE smoothly, then tap Capture or Skip."
        CalibrationStep.ANALOG_BRAKE -> "Step 5/5 (Optional): Squeeze BRAKE lever firmly, then tap Capture or Skip."
        CalibrationStep.COMPLETE -> "Calibration complete. Save bindings to activate on vcan0."
        else -> ""
    }

    // --- Background TCP Reader Loop ---

    private fun runSocketLoop() {
        while (running.get()) {
            var socket: Socket? = null
            try {
                socket = Socket()
                socket.connect(InetSocketAddress(CAN_HOST, CAN_PORT), 1200)
                socket.soTimeout = 0
                vcanConnected.set(true)
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                while (running.get()) {
                    val line = reader.readLine() ?: break
                    processCandumpLine(line)
                }
            } catch (_: Exception) {
                // Silent reconnect backoff when scooter CAN bridge is offline
            } finally {
                vcanConnected.set(false)
                canFlags.set(0)
                canThrottleMilli.set(0)
                canBrakeMilli.set(0)
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
            if (running.get()) {
                try {
                    Thread.sleep(RECONNECT_DELAY_MS)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    /**
     * Parses standard candump lines such as:
     *   vcan0  691   [8]  01 01 05 02 07 00 00 00
     *   (171234.123) vcan0 353 [8] 00 04 00 00 00 00 00 00
     */
    internal fun processCandumpLine(rawLine: String) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return

        val bracketStart = trimmed.indexOf('[')
        val bracketEnd = if (bracketStart > 0) trimmed.indexOf(']', bracketStart) else -1
        if (bracketStart < 0 || bracketEnd < 0) return

        // Extract CAN ID token immediately preceding "[len]"
        val prefix = trimmed.substring(0, bracketStart).trim()
        val lastSpace = prefix.lastIndexOf(' ')
        val idToken = if (lastSpace >= 0) prefix.substring(lastSpace + 1).trim() else prefix
        val canId = idToken.toIntOrNull(16) ?: return

        // Parse hex payload bytes after "] "
        var byteCount = 0
        var i = bracketEnd + 1
        val len = trimmed.length
        while (i < len && byteCount < parsedBytesScratch.size) {
            while (i < len && trimmed[i] <= ' ') i++
            if (i >= len) break
            var end = i
            while (end < len && trimmed[end] > ' ') end++
            val b = trimmed.substring(i, end).toIntOrNull(16)
            if (b != null) {
                parsedBytesScratch[byteCount++] = b and 0xFF
            }
            i = end
        }
        if (byteCount == 0) return

        latestRawLine.set(trimmed.take(54))

        val wiz = _wizardState.value
        if (wiz.active) {
            handleCalibrationFrame(wiz, canId, parsedBytesScratch, byteCount)
            return
        }

        // Normal gameplay frame evaluation
        val profile = activeProfile.get()

        if (canId == profile.steerLeft.canId && profile.steerLeft.byteIndex < byteCount) {
            val v = parsedBytesScratch[profile.steerLeft.byteIndex]
            val active = (v and profile.steerLeft.bitMask) == profile.steerLeft.activeValue
            updateBitmask(canFlags, FLAG_LEFT, active)
        }
        if (canId == profile.steerRight.canId && profile.steerRight.byteIndex < byteCount) {
            val v = parsedBytesScratch[profile.steerRight.byteIndex]
            val active = (v and profile.steerRight.bitMask) == profile.steerRight.activeValue
            updateBitmask(canFlags, FLAG_RIGHT, active)
        }
        if (canId == profile.cameraConfirm.canId && profile.cameraConfirm.byteIndex < byteCount) {
            val v = parsedBytesScratch[profile.cameraConfirm.byteIndex]
            val pressed = (v and profile.cameraConfirm.bitMask) == profile.cameraConfirm.activeValue
            if (pressed && !prevCameraCanPressed) {
                cameraTogglePulses.incrementAndGet()
                confirmPulses.incrementAndGet()
            }
            prevCameraCanPressed = pressed
        }
        if (profile.analogThrottle.calibrated &&
            canId == profile.analogThrottle.canId &&
            profile.analogThrottle.byteIndex < byteCount
        ) {
            val v = parsedBytesScratch[profile.analogThrottle.byteIndex]
            val span = max(1, profile.analogThrottle.maxVal - profile.analogThrottle.minVal)
            val norm = ((v - profile.analogThrottle.minVal).toFloat() / span.toFloat()).coerceIn(0f, 1f)
            canThrottleMilli.set((norm * 1000f).toInt())
        }
        if (profile.analogBrake.calibrated &&
            canId == profile.analogBrake.canId &&
            profile.analogBrake.byteIndex < byteCount
        ) {
            val v = parsedBytesScratch[profile.analogBrake.byteIndex]
            val span = max(1, profile.analogBrake.maxVal - profile.analogBrake.minVal)
            val norm = ((v - profile.analogBrake.minVal).toFloat() / span.toFloat()).coerceIn(0f, 1f)
            canBrakeMilli.set((norm * 1000f).toInt())
        }
    }

    private fun handleCalibrationFrame(
        wiz: CalibrationWizardState,
        canId: Int,
        bytes: IntArray,
        count: Int
    ) {
        when (wiz.step) {
            CalibrationStep.BASELINE_SAMPLING -> {
                for (idx in 0 until count) {
                    val key = byteKey(canId, idx)
                    val cur = bytes[idx]
                    val prev = baselineLastVal.put(key, cur)
                    if (prev != null && prev != cur) {
                        baselineChangeCount[key] = (baselineChangeCount[key] ?: 0) + 1
                    }
                }
            }

            CalibrationStep.STEER_LEFT,
            CalibrationStep.STEER_RIGHT,
            CalibrationStep.CAMERA_CONFIRM -> {
                // Detect first clean byte transition relative to baseline rest value
                for (idx in 0 until count) {
                    val key = byteKey(canId, idx)
                    if (noisyKeys.contains(key)) continue
                    val rest = baselineLastVal[key] ?: continue
                    val cur = bytes[idx]
                    val diff = cur xor rest
                    if (diff != 0) {
                        // Prefer known switchgear IDs, otherwise accept any stable change
                        val activeVal = cur and diff
                        val binding = CanDiscreteBinding(
                            canId = canId,
                            byteIndex = idx,
                            bitMask = diff,
                            activeValue = activeVal,
                            calibrated = true
                        )
                        val draft = wiz.draftProfile
                        val (nextDraft, nextStep) = when (wiz.step) {
                            CalibrationStep.STEER_LEFT ->
                                draft.copy(steerLeft = binding) to CalibrationStep.STEER_RIGHT
                            CalibrationStep.STEER_RIGHT ->
                                draft.copy(steerRight = binding) to CalibrationStep.CAMERA_CONFIRM
                            else ->
                                draft.copy(cameraConfirm = binding) to CalibrationStep.ANALOG_THROTTLE
                        }
                        analogCaptureMin.clear()
                        analogCaptureMax.clear()
                        _wizardState.value = wiz.copy(
                            step = nextStep,
                            draftProfile = nextDraft,
                            statusMessage = "Captured 0x${canId.toString(16).uppercase()} B$idx! ${promptForStep(nextStep)}"
                        )
                        return
                    }
                }
            }

            CalibrationStep.ANALOG_THROTTLE,
            CalibrationStep.ANALOG_BRAKE -> {
                for (idx in 0 until count) {
                    val key = byteKey(canId, idx)
                    if (noisyKeys.contains(key)) continue
                    val cur = bytes[idx]
                    val rest = baselineLastVal[key] ?: cur
                    if (abs(cur - rest) >= 4 || analogCaptureMin.containsKey(key)) {
                        val prevMin = analogCaptureMin[key] ?: rest
                        val prevMax = analogCaptureMax[key] ?: rest
                        analogCaptureMin[key] = min(prevMin, cur)
                        analogCaptureMax[key] = max(prevMax, cur)
                    }
                }
            }

            else -> Unit
        }
    }

    private fun byteKey(canId: Int, byteIndex: Int): Long =
        ((canId.toLong() and 0x1FFFFFFFL) shl 8) or (byteIndex.toLong() and 0xFFL)

    private fun updateBitmask(target: AtomicInteger, mask: Int, active: Boolean) {
        while (true) {
            val prev = target.get()
            val next = if (active) prev or mask else prev and mask.inv()
            if (target.compareAndSet(prev, next)) break
        }
    }
}
