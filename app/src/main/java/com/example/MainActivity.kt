package com.example

import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.input.CanInputManager
import com.example.model.GamePhase
import com.example.ui.GameViewModel
import com.example.ui.screens.MainMenuOverlay
import com.example.ui.screens.RacingHudOverlay
import com.example.ui.screens.SettingsAndCalibrationModal
import com.example.ui.theme.OlaScootRacerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GameViewModel by viewModels()
    private var glSurfaceView: GLSurfaceView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersiveCockpitMode()

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val records by viewModel.records.collectAsStateWithLifecycle()
            val hud by viewModel.hud.collectAsStateWithLifecycle()
            val showSettings by viewModel.showSettings.collectAsStateWithLifecycle()
            val calibrationState by viewModel.calibrationState.collectAsStateWithLifecycle()

            // Handle Android system Back cleanly across sub-screens & paused/playing states
            BackHandler(enabled = showSettings || hud.phase != GamePhase.MENU) {
                when {
                    calibrationState.active -> viewModel.cancelCanCalibration()
                    showSettings -> viewModel.closeSettings()
                    hud.phase == GamePhase.PLAYING -> viewModel.pauseRace()
                    hud.phase == GamePhase.PAUSED -> viewModel.resumeRace()
                    hud.phase == GamePhase.FINISHED -> viewModel.returnToMainMenu()
                }
            }

            OlaScootRacerTheme(dashboardTheme = settings.theme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Full-bleed hardware-accelerated OpenGL ES 2.0 3D engine canvas
                    AndroidView(
                        factory = { ctx ->
                            GLSurfaceView(ctx).apply {
                                setEGLContextClientVersion(2)
                                setRenderer(viewModel.renderer)
                                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                                preserveEGLContextOnPause = true
                                glSurfaceView = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Compose Dashboard Layer
                    if (hud.phase == GamePhase.MENU) {
                        MainMenuOverlay(
                            hud = hud,
                            settings = settings,
                            records = records,
                            onStartMode = viewModel::startRace,
                            onOpenSettings = viewModel::openSettings
                        )
                    } else {
                        RacingHudOverlay(
                            hud = hud,
                            autoAccelerate = settings.autoAccelerate,
                            onTouchControlChanged = { flag, active ->
                                viewModel.inputManager.setTouchFlag(flag, active)
                            },
                            onToggleCamera = viewModel::toggleCameraMode,
                            onPause = viewModel::pauseRace,
                            onResume = viewModel::resumeRace,
                            onRestart = viewModel::restartCurrentRace,
                            onOpenSettings = viewModel::openSettings,
                            onReturnToMenu = viewModel::returnToMainMenu
                        )
                    }

                    if (showSettings) {
                        SettingsAndCalibrationModal(
                            settings = settings,
                            calibrationState = calibrationState,
                            activeProfile = viewModel.inputManager.getProfile(),
                            onSelectPhysics = viewModel::setPhysicsMode,
                            onSelectCamera = viewModel::setCameraMode,
                            onSelectTheme = viewModel::setDashboardTheme,
                            onToggleAutoAccel = viewModel::setAutoAccelerate,
                            onResetRecords = viewModel::resetSavedRecords,
                            onStartCalibration = viewModel::startCanCalibration,
                            onSkipCalibrationStep = viewModel::skipCalibrationStep,
                            onConfirmAnalogStep = viewModel::confirmAnalogCalibrationStep,
                            onSaveCalibration = viewModel::saveAndApplyCalibration,
                            onCancelCalibration = viewModel::cancelCanCalibration,
                            onClose = viewModel::closeSettings
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        glSurfaceView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        viewModel.inputManager.clearTouchFlags()
        glSurfaceView?.onPause()
    }

    // Hardware keyboard / desktop emulator fallback controls (Arrow keys, WASD, Space, C, Enter)
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> {
                viewModel.inputManager.setKeyFlag(CanInputManager.FLAG_LEFT, true)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                viewModel.inputManager.setKeyFlag(CanInputManager.FLAG_RIGHT, true)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> {
                viewModel.inputManager.setKeyFlag(CanInputManager.FLAG_BOOST, true)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_SPACE -> {
                viewModel.inputManager.setKeyFlag(CanInputManager.FLAG_BRAKE, true)
                true
            }
            KeyEvent.KEYCODE_C -> {
                if (event?.repeatCount == 0) viewModel.toggleCameraMode()
                true
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {
                if (event?.repeatCount == 0) viewModel.inputManager.triggerConfirm()
                true
            }
            KeyEvent.KEYCODE_P -> {
                if (event?.repeatCount == 0) {
                    if (viewModel.world.phase == GamePhase.PLAYING) viewModel.pauseRace()
                    else if (viewModel.world.phase == GamePhase.PAUSED) viewModel.resumeRace()
                }
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> {
                viewModel.inputManager.setKeyFlag(CanInputManager.FLAG_LEFT, false)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                viewModel.inputManager.setKeyFlag(CanInputManager.FLAG_RIGHT, false)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> {
                viewModel.inputManager.setKeyFlag(CanInputManager.FLAG_BOOST, false)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_SPACE -> {
                viewModel.inputManager.setKeyFlag(CanInputManager.FLAG_BRAKE, false)
                true
            }
            else -> super.onKeyUp(keyCode, event)
        }
    }

    private fun configureImmersiveCockpitMode() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
