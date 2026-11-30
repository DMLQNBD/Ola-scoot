package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LocalStorageRepository
import com.example.engine.EvPhysicsEngine
import com.example.engine.GameWorldState
import com.example.engine.RacingGlRenderer
import com.example.engine.TrackSpline
import com.example.input.CanInputManager
import com.example.model.CalibrationWizardState
import com.example.model.CameraMode
import com.example.model.DashboardTheme
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.GameSettings
import com.example.model.HudTelemetry
import com.example.model.LocalRecords
import com.example.model.PhysicsMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = LocalStorageRepository(application.applicationContext)
    private val initialBundle = storage.load()

    val inputManager = CanInputManager(initialBundle.calibration)
    private val trackSpline = TrackSpline()
    private val physics = EvPhysicsEngine()
    val world = GameWorldState(trackSpline, physics)

    private val _settings = MutableStateFlow(initialBundle.settings)
    val settings: StateFlow<GameSettings> = _settings.asStateFlow()

    private val _records = MutableStateFlow(initialBundle.records)
    val records: StateFlow<LocalRecords> = _records.asStateFlow()

    private val _hud = MutableStateFlow(
        HudTelemetry(
            physicsMode = initialBundle.settings.physicsMode,
            cameraMode = initialBundle.settings.cameraMode,
            bestLapMillis = initialBundle.records.bestLapMillis
        )
    )
    val hud: StateFlow<HudTelemetry> = _hud.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    val calibrationState: StateFlow<CalibrationWizardState> = inputManager.wizardState

    val renderer: RacingGlRenderer

    init {
        world.savedRecords = initialBundle.records
        world.onRecordsUpdated = { updatedRecords ->
            _records.value = updatedRecords
            persistAll()
        }

        renderer = RacingGlRenderer(
            inputManager = inputManager,
            world = world,
            settingsProvider = { _settings.value },
            onCameraToggledFromHardware = { toggleCameraMode() },
            onHardwareConfirm = { handleHardwareConfirm() },
            onTelemetryUpdate = { snapshot -> _hud.value = snapshot }
        )

        inputManager.start()

        // Lightweight ticker for calibration baseline progress & live CAN frame preview
        viewModelScope.launch {
            while (isActive) {
                if (inputManager.wizardState.value.active) {
                    inputManager.tickCalibrationClock()
                }
                delay(60L)
            }
        }
    }

    fun startRace(mode: GameMode) {
        _showSettings.value = false
        inputManager.clearTouchFlags()
        world.startNewRace(mode, _records.value)
        _hud.value = world.buildHudSnapshot(inputManager, _settings.value)
    }

    fun restartCurrentRace() {
        startRace(world.mode)
    }

    fun pauseRace() {
        if (world.phase == GamePhase.PLAYING) {
            world.phase = GamePhase.PAUSED
            inputManager.clearTouchFlags()
            _hud.value = world.buildHudSnapshot(inputManager, _settings.value)
        }
    }

    fun resumeRace() {
        if (world.phase == GamePhase.PAUSED) {
            world.phase = GamePhase.PLAYING
            _hud.value = world.buildHudSnapshot(inputManager, _settings.value)
        }
    }

    fun returnToMainMenu() {
        _showSettings.value = false
        inputManager.clearTouchFlags()
        world.returnToMenu()
        _hud.value = world.buildHudSnapshot(inputManager, _settings.value)
    }

    fun openSettings() {
        if (world.phase == GamePhase.PLAYING) {
            pauseRace()
        }
        _showSettings.value = true
    }

    fun closeSettings() {
        inputManager.cancelCalibrationWizard()
        _showSettings.value = false
    }

    fun setPhysicsMode(mode: PhysicsMode) {
        _settings.value = _settings.value.copy(physicsMode = mode)
        persistAll()
    }

    fun setCameraMode(mode: CameraMode) {
        _settings.value = _settings.value.copy(cameraMode = mode)
        persistAll()
    }

    fun toggleCameraMode() {
        val next = if (_settings.value.cameraMode == CameraMode.FIRST_PERSON) {
            CameraMode.THIRD_PERSON
        } else {
            CameraMode.FIRST_PERSON
        }
        setCameraMode(next)
    }

    fun setDashboardTheme(theme: DashboardTheme) {
        _settings.value = _settings.value.copy(theme = theme)
        persistAll()
    }

    fun setAutoAccelerate(enabled: Boolean) {
        _settings.value = _settings.value.copy(autoAccelerate = enabled)
        persistAll()
    }

    fun resetSavedRecords() {
        val empty = LocalRecords()
        _records.value = empty
        world.savedRecords = empty
        persistAll()
    }

    // --- CAN Calibration Wizard Actions ---

    fun startCanCalibration() {
        inputManager.startCalibrationWizard()
    }

    fun skipCalibrationStep() {
        inputManager.skipCurrentCalibrationStep()
    }

    fun confirmAnalogCalibrationStep() {
        inputManager.confirmAnalogStepCapture()
    }

    fun saveAndApplyCalibration() {
        inputManager.finishCalibrationAndApply()
        persistAll()
    }

    fun cancelCanCalibration() {
        inputManager.cancelCalibrationWizard()
    }

    private fun handleHardwareConfirm() {
        when (world.phase) {
            GamePhase.MENU -> if (!_showSettings.value) startRace(GameMode.ENDLESS_TRAFFIC)
            GamePhase.PAUSED -> if (!_showSettings.value) resumeRace()
            GamePhase.FINISHED -> restartCurrentRace()
            else -> Unit
        }
    }

    private fun persistAll() {
        storage.save(
            LocalStorageRepository.PersistedBundle(
                settings = _settings.value,
                records = _records.value,
                calibration = inputManager.getProfile()
            )
        )
    }

    override fun onCleared() {
        super.onCleared()
        inputManager.stop()
    }
}
