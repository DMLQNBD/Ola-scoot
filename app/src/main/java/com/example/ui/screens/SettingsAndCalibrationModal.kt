package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CalibrationStep
import com.example.model.CalibrationWizardState
import com.example.model.CameraMode
import com.example.model.CanCalibrationProfile
import com.example.model.DashboardTheme
import com.example.model.GameSettings
import com.example.model.PhysicsMode
import com.example.ui.theme.LocalRacingAccents

@Composable
fun SettingsAndCalibrationModal(
    settings: GameSettings,
    calibrationState: CalibrationWizardState,
    activeProfile: CanCalibrationProfile,
    onSelectPhysics: (PhysicsMode) -> Unit,
    onSelectCamera: (CameraMode) -> Unit,
    onSelectTheme: (DashboardTheme) -> Unit,
    onToggleAutoAccel: (Boolean) -> Unit,
    onResetRecords: () -> Unit,
    onStartCalibration: () -> Unit,
    onSkipCalibrationStep: () -> Unit,
    onConfirmAnalogStep: () -> Unit,
    onSaveCalibration: () -> Unit,
    onCancelCalibration: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (calibrationState.active) {
            CanCalibrationWizardCard(
                state = calibrationState,
                onSkip = onSkipCalibrationStep,
                onCaptureAnalog = onConfirmAnalogStep,
                onSave = onSaveCalibration,
                onCancel = onCancelCalibration
            )
        } else {
            Surface(
                color = cs.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, cs.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.Tune, contentDescription = null, tint = cs.primary)
                            Text("DASHBOARD SETTINGS", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("settings_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = cs.onSurface
                            )
                        }
                    }

                    // Row 1: Physics Engine & Camera Mode side-by-side
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("EV PHYSICS ENGINE", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            SegmentedToggleRow(
                                leftLabel = "ARCADE",
                                rightLabel = "REALISTIC",
                                leftSelected = settings.physicsMode == PhysicsMode.ARCADE,
                                leftTag = "settings_physics_arcade",
                                rightTag = "settings_physics_realistic",
                                onLeftClick = { onSelectPhysics(PhysicsMode.ARCADE) },
                                onRightClick = { onSelectPhysics(PhysicsMode.REALISTIC) }
                            )
                            Text(
                                text = if (settings.physicsMode == PhysicsMode.ARCADE) {
                                    "Snappy steering, high tire grip, forgiving scrapes."
                                } else {
                                    "Speed-scaled radius, counter-steer lean, regen & rear slip."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant
                            )
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("CAMERA VIEW", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            SegmentedToggleRow(
                                leftLabel = "COCKPIT (1ST)",
                                rightLabel = "CHASE (3RD)",
                                leftSelected = settings.cameraMode == CameraMode.FIRST_PERSON,
                                leftTag = "settings_camera_first",
                                rightTag = "settings_camera_third",
                                onLeftClick = { onSelectCamera(CameraMode.FIRST_PERSON) },
                                onRightClick = { onSelectCamera(CameraMode.THIRD_PERSON) }
                            )
                            Text(
                                text = "Toggle live anytime via Cruise/R button, HUD, or C key.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }

                    // Row 2: Dashboard Theme & Auto-Accelerate Assist
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("DASHBOARD THEME", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            SegmentedToggleRow(
                                leftLabel = "AMOLED NIGHT",
                                rightLabel = "DAY CONTRAST",
                                leftSelected = settings.theme == DashboardTheme.AMOLED_NIGHT,
                                leftTag = "settings_theme_night",
                                rightTag = "settings_theme_day",
                                onLeftClick = { onSelectTheme(DashboardTheme.AMOLED_NIGHT) },
                                onRightClick = { onSelectTheme(DashboardTheme.DAY_HIGH_CONTRAST) }
                            )
                        }

                        Surface(
                            color = cs.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("AUTO-ACCELERATE", style = MaterialTheme.typography.labelMedium, color = cs.onSurface)
                                    Text(
                                        "Cruise when analog CAN throttle is uncalibrated",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.autoAccelerate,
                                    onCheckedChange = onToggleAutoAccel,
                                    modifier = Modifier.testTag("settings_auto_accel_switch")
                                )
                            }
                        }
                    }

                    // Row 3: CAN Bus Switchgear Calibration & Active Bindings
                    Surface(
                        color = cs.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.Sensors, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                                    Text("OLA S1 PRO VCAN0 BINDINGS (127.0.0.1:9876)", style = MaterialTheme.typography.labelMedium, color = cs.onSurface)
                                }
                                Text(
                                    text = "L: 0x${activeProfile.steerLeft.canId.toString(16).uppercase()}[B${activeProfile.steerLeft.byteIndex}]  " +
                                        "R: 0x${activeProfile.steerRight.canId.toString(16).uppercase()}[B${activeProfile.steerRight.byteIndex}]  " +
                                        "CAM/R: 0x${activeProfile.cameraConfirm.canId.toString(16).uppercase()}[B${activeProfile.cameraConfirm.byteIndex}]  " +
                                        "THR: ${if (activeProfile.analogThrottle.calibrated) "0x${activeProfile.analogThrottle.canId.toString(16).uppercase()}" else "AUTO"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Button(
                                onClick = onStartCalibration,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("settings_calibrate_can_button")
                            ) {
                                Text("CALIBRATE CONTROLS", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    // Footer row: Reset records & Done
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onResetRecords,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_reset_records_button")
                        ) {
                            Text("RESET RECORDS", style = MaterialTheme.typography.labelMedium)
                        }
                        Button(
                            onClick = onClose,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_done_button")
                        ) {
                            Text("DONE", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CanCalibrationWizardCard(
    state: CalibrationWizardState,
    onSkip: () -> Unit,
    onCaptureAnalog: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalRacingAccents.current

    Surface(
        color = cs.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.5.dp, cs.primary),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 580.dp)
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("CALIBRATE SCOOTER CONTROLS", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                StatusBadgePill(
                    text = if (state.vcanConnected) "VCAN0 CONNECTED" else "VCAN0 OFFLINE",
                    dotColor = if (state.vcanConnected) accents.regenGreen else accents.hazardAmber,
                    testTag = "wizard_vcan_status"
                )
            }

            // Live candump frame preview strip
            Surface(
                color = cs.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = "LIVE FRAME • MASKED NOISY BYTES (>8Hz): ${state.filteredNoisyBytes}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.primary
                    )
                    Text(
                        text = state.lastFramePreview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurface
                    )
                }
            }

            // Active step guidance
            Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface
            )

            if (state.step == CalibrationStep.BASELINE_SAMPLING) {
                LinearProgressIndicator(
                    progress = { state.baselineProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = cs.primary
                )
                Text(
                    text = "Do not touch scooter switches while baseline noise is recorded (1.5s)...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }

            // Draft bindings readout
            val d = state.draftProfile
            Text(
                text = "Left: 0x${d.steerLeft.canId.toString(16).uppercase()}[B${d.steerLeft.byteIndex}]  •  " +
                    "Right: 0x${d.steerRight.canId.toString(16).uppercase()}[B${d.steerRight.byteIndex}]  •  " +
                    "Cruise/R: 0x${d.cameraConfirm.canId.toString(16).uppercase()}[B${d.cameraConfirm.byteIndex}]",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("wizard_cancel_button")
                ) {
                    Text("CANCEL", style = MaterialTheme.typography.labelMedium)
                }

                Spacer(modifier = Modifier.weight(1f))

                when (state.step) {
                    CalibrationStep.STEER_LEFT,
                    CalibrationStep.STEER_RIGHT,
                    CalibrationStep.CAMERA_CONFIRM -> {
                        OutlinedButton(
                            onClick = onSkip,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("wizard_skip_button")
                        ) {
                            Text("KEEP DEFAULT / SKIP", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    CalibrationStep.ANALOG_THROTTLE,
                    CalibrationStep.ANALOG_BRAKE -> {
                        OutlinedButton(
                            onClick = onSkip,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("wizard_skip_optional_button")
                        ) {
                            Text("SKIP (OPTIONAL)", style = MaterialTheme.typography.labelMedium)
                        }
                        Button(
                            onClick = onCaptureAnalog,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("wizard_capture_analog_button")
                        ) {
                            Text("CAPTURE RANGE", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    CalibrationStep.COMPLETE -> {
                        Button(
                            onClick = onSave,
                            colors = ButtonDefaults.buttonColors(containerColor = accents.regenGreen),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("wizard_save_button")
                        ) {
                            Text("SAVE BINDINGS", style = MaterialTheme.typography.labelLarge, color = Color.Black)
                        }
                    }

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun SegmentedToggleRow(
    leftLabel: String,
    rightLabel: String,
    leftSelected: Boolean,
    leftTag: String,
    rightTag: String,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            onClick = onLeftClick,
            color = if (leftSelected) cs.primary else cs.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag(leftTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = leftLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (leftSelected) cs.onPrimary else cs.onSurface
                )
            }
        }
        Surface(
            onClick = onRightClick,
            color = if (!leftSelected) cs.primary else cs.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag(rightTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = rightLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (!leftSelected) cs.onPrimary else cs.onSurface
                )
            }
        }
    }
}
