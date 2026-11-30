package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.input.CanInputManager
import com.example.model.CameraMode
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.HudTelemetry
import com.example.model.InputSource
import com.example.model.PhysicsMode
import com.example.ui.theme.LocalRacingAccents
import kotlin.math.abs

@Composable
fun RacingHudOverlay(
    hud: HudTelemetry,
    autoAccelerate: Boolean,
    onTouchControlChanged: (Int, Boolean) -> Unit,
    onToggleCamera: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onOpenSettings: () -> Unit,
    onReturnToMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalRacingAccents.current
    val cs = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // --- TOP BAR: Status Badges (Left) | Mode Telemetry (Center) | Camera & Pause (Right) ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            // Top-Left: VCAN0 LIVE / TOUCH MODE + ARCADE / REALISTIC
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusBadgePill(
                    text = if (hud.inputSource == InputSource.VCAN0_LIVE) {
                        stringResource(R.string.badge_vcan_live)
                    } else {
                        stringResource(R.string.badge_touch_mode)
                    },
                    dotColor = if (hud.inputSource == InputSource.VCAN0_LIVE) {
                        accents.regenGreen
                    } else {
                        cs.primary
                    },
                    testTag = "hud_input_badge"
                )
                StatusBadgePill(
                    text = if (hud.physicsMode == PhysicsMode.ARCADE) {
                        stringResource(R.string.physics_arcade)
                    } else {
                        stringResource(R.string.physics_realistic)
                    },
                    dotColor = if (hud.physicsMode == PhysicsMode.REALISTIC) {
                        accents.hazardAmber
                    } else {
                        cs.primary
                    },
                    testTag = "hud_physics_badge"
                )
            }

            // Top-Center: Mode-Specific Telemetry Cluster
            if (hud.mode == GameMode.ENDLESS_TRAFFIC) {
                EndlessTelemetryStrip(hud = hud)
            } else {
                TimeAttackTelemetryStrip(hud = hud)
            }

            // Top-Right: Camera Toggle + Pause (48dp+ touch targets)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onToggleCamera,
                    color = accents.hudScrim,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, cs.outline),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("hud_camera_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Videocam,
                            contentDescription = stringResource(R.string.cd_toggle_camera),
                            tint = cs.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (hud.cameraMode == CameraMode.FIRST_PERSON) {
                                stringResource(R.string.camera_cockpit)
                            } else {
                                stringResource(R.string.camera_chase)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onBackground
                        )
                    }
                }

                Surface(
                    onClick = onPause,
                    color = accents.hudScrim,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, cs.outline),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hud_pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Pause,
                            contentDescription = stringResource(R.string.cd_pause_game),
                            tint = cs.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // --- CENTER-TOP CALLOUTS: Near-Miss / Sector Delta / Rear Traction Slip ---
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 68.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AnimatedVisibility(
                visible = hud.mode == GameMode.ENDLESS_TRAFFIC && hud.nearMissBannerTimer > 0f,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = accents.hazardAmber.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "NEAR MISS! ${hud.comboMultiplier}x COMBO",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = hud.mode == GameMode.TIME_ATTACK && hud.sectorBannerTimer > 0f && hud.lastSectorDeltaMillis != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val delta = hud.lastSectorDeltaMillis ?: 0L
                val isFaster = delta <= 0L
                val sign = if (delta > 0L) "+" else "-"
                val deltaText = String.format("%s%.2fs", sign, abs(delta) / 1000.0)
                Surface(
                    color = if (isFaster) accents.regenGreen else accents.brakeRed,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "SECTOR SPLIT $deltaText",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = hud.rearTractionSlip && hud.phase == GamePhase.PLAYING,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = accents.brakeRed.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "REAR SLIP — COUNTER-STEER",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // --- BOTTOM ROW: Left Steer Zones | Center Digital Speedometer + EV Power/Regen Bar | Right Brake/Boost ---
        if (hud.phase == GamePhase.PLAYING) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                // Bottom-Left: Responsive Steer Left / Right Multi-Touch Pads
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HoldTouchPad(
                        label = "LEFT",
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        accentColor = cs.primary,
                        contentDesc = stringResource(R.string.cd_steer_left),
                        testTag = "touch_steer_left",
                        onHoldChanged = { held -> onTouchControlChanged(CanInputManager.FLAG_LEFT, held) }
                    )
                    HoldTouchPad(
                        label = "RIGHT",
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        accentColor = cs.primary,
                        contentDesc = stringResource(R.string.cd_steer_right),
                        testTag = "touch_steer_right",
                        onHoldChanged = { held -> onTouchControlChanged(CanInputManager.FLAG_RIGHT, held) }
                    )
                }

                // Bottom-Center: Glanceable Digital Speedometer & Live Bipolar EV Power/Regen Bar
                SpeedometerCluster(hud = hud)

                // Bottom-Right: Brake (Regen) + Boost / Throttle Multi-Touch Pads
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HoldTouchPad(
                        label = "BRAKE",
                        icon = null,
                        accentColor = accents.brakeRed,
                        contentDesc = stringResource(R.string.cd_brake),
                        testTag = "touch_brake",
                        onHoldChanged = { held -> onTouchControlChanged(CanInputManager.FLAG_BRAKE, held) }
                    )
                    HoldTouchPad(
                        label = if (autoAccelerate && !hud.analogThrottleCalibrated) "BOOST" else "DRIVE",
                        icon = Icons.Filled.Bolt,
                        accentColor = accents.regenGreen,
                        contentDesc = stringResource(R.string.cd_boost),
                        testTag = "touch_boost",
                        onHoldChanged = { held -> onTouchControlChanged(CanInputManager.FLAG_BOOST, held) }
                    )
                }
            }
        }

        // --- PAUSE MODAL ---
        if (hud.phase == GamePhase.PAUSED) {
            ModalBackdrop {
                Surface(
                    color = cs.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, cs.primary.copy(alpha = 0.7f)),
                    modifier = Modifier.widthIn(min = 320.dp, max = 420.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "RACE PAUSED",
                            style = MaterialTheme.typography.headlineMedium,
                            color = cs.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onResume,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pause_resume_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("RESUME", style = MaterialTheme.typography.labelLarge)
                            }
                            OutlinedButton(
                                onClick = onRestart,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pause_restart_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("RESTART", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pause_settings_button")
                            ) {
                                Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("SETTINGS", style = MaterialTheme.typography.labelLarge)
                            }
                            OutlinedButton(
                                onClick = onReturnToMenu,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pause_menu_button")
                            ) {
                                Text("MAIN MENU", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // --- FINISHED / SUMMARY MODAL ---
        if (hud.phase == GamePhase.FINISHED) {
            ModalBackdrop {
                Surface(
                    color = cs.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        1.5.dp,
                        if (hud.isNewRecord) accents.regenGreen else cs.primary
                    ),
                    modifier = Modifier.widthIn(min = 360.dp, max = 480.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (hud.mode == GameMode.ENDLESS_TRAFFIC) "RUN COMPLETE" else "FINISH — 3 LAPS",
                            style = MaterialTheme.typography.headlineMedium,
                            color = cs.onSurface
                        )
                        if (hud.isNewRecord) {
                            Surface(
                                color = accents.regenGreen,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = if (hud.mode == GameMode.ENDLESS_TRAFFIC) "NEW HIGH SCORE!" else "NEW BEST LAP!",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.Black,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (hud.mode == GameMode.ENDLESS_TRAFFIC) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                StatReadout("SCORE", "${hud.score}", cs.primary)
                                StatReadout("NEAR MISSES", "${hud.nearMissCount}", accents.hazardAmber)
                                StatReadout("DISTANCE", "${hud.distanceMeters} m", cs.onSurface)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                StatReadout("TOTAL TIME", formatLapTime(hud.totalRaceMillis), cs.primary)
                                StatReadout("BEST LAP", formatLapTime(hud.bestLapMillis), accents.regenGreen)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onRestart,
                                colors = ButtonDefaults.buttonColors(containerColor = cs.primary),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("summary_race_again_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("RACE AGAIN", style = MaterialTheme.typography.labelLarge)
                            }
                            OutlinedButton(
                                onClick = onReturnToMenu,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("summary_menu_button")
                            ) {
                                Text("MAIN MENU", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EndlessTelemetryStrip(hud: HudTelemetry) {
    val accents = LocalRacingAccents.current
    val cs = MaterialTheme.colorScheme
    Surface(
        color = accents.hudScrim,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, cs.outline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SCORE", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text("${hud.score}", style = MaterialTheme.typography.titleLarge, color = cs.onBackground)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("COMBO", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text(
                    text = "${hud.comboMultiplier}x",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (hud.comboMultiplier > 1) accents.hazardAmber else cs.primary
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("DIST", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text("${hud.distanceMeters}m", style = MaterialTheme.typography.titleMedium, color = cs.onBackground)
            }
        }
    }
}

@Composable
private fun TimeAttackTelemetryStrip(hud: HudTelemetry) {
    val accents = LocalRacingAccents.current
    val cs = MaterialTheme.colorScheme
    Surface(
        color = accents.hudScrim,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, cs.outline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("LAP", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text(
                    "${hud.currentLap}/${hud.totalLaps}",
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.primary
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("CURRENT", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text(
                    formatLapTime(hud.currentLapMillis),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onBackground
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("BEST", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text(
                    if (hud.bestLapMillis > 0L) formatLapTime(hud.bestLapMillis) else "--:--.---",
                    style = MaterialTheme.typography.titleMedium,
                    color = accents.regenGreen
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SECTOR", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text("S${hud.currentSector}/3", style = MaterialTheme.typography.labelLarge, color = accents.hazardAmber)
            }
        }
    }
}

@Composable
private fun SpeedometerCluster(hud: HudTelemetry) {
    val accents = LocalRacingAccents.current
    val cs = MaterialTheme.colorScheme
    val power = hud.evPowerRatio.coerceIn(-1f, 1f)

    Surface(
        color = accents.hudScrim,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, cs.outline.copy(alpha = 0.85f)),
        modifier = Modifier.width(230.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "${hud.speedKmh}",
                    style = MaterialTheme.typography.displayLarge,
                    color = cs.onBackground
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "KM/H",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.primary,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            // Bipolar EV Power (right, cyan) / Regen (left, emerald) bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("REGEN", style = MaterialTheme.typography.labelSmall, color = accents.regenGreen)
                Text("EV PWR", style = MaterialTheme.typography.labelSmall, color = cs.primary)
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(cs.surfaceVariant.copy(alpha = 0.55f))
            ) {
                // Left half: Regen fill growing outward from center to left
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    val regenFrac = if (power < 0f) (-power).coerceIn(0f, 1f) else 0f
                    if (regenFrac > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(regenFrac)
                                .fillMaxHeight()
                                .background(accents.regenGreen)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(cs.onBackground.copy(alpha = 0.8f))
                )
                // Right half: Power fill growing outward from center to right
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val driveFrac = if (power > 0f) power.coerceIn(0f, 1f) else 0f
                    if (driveFrac > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(driveFrac)
                                .fillMaxHeight()
                                .background(cs.primary)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldTouchPad(
    label: String,
    icon: ImageVector?,
    accentColor: Color,
    contentDesc: String,
    testTag: String,
    onHoldChanged: (Boolean) -> Unit
) {
    val accents = LocalRacingAccents.current
    val cs = MaterialTheme.colorScheme
    var pressed by remember { mutableStateOf(false) }

    val bg = if (pressed) accentColor.copy(alpha = 0.38f) else accents.hudScrim.copy(alpha = 0.65f)
    val border = if (pressed) accentColor else accentColor.copy(alpha = 0.55f)

    Box(
        modifier = Modifier
            .size(width = 86.dp, height = 74.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .semantics { contentDescription = contentDesc }
            .testTag(testTag)
            .pointerInput(testTag) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onHoldChanged(true)
                    waitForUpOrCancellation()
                    pressed = false
                    onHoldChanged(false)
                }
            }
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color.Transparent,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.5.dp, border),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (pressed) cs.onBackground else accentColor,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onBackground
                )
            }
        }
    }
}

@Composable
private fun StatReadout(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, color = valueColor)
    }
}

@Composable
private fun ModalBackdrop(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f)),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
