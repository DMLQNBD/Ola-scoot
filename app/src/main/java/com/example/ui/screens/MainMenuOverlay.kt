package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.GameMode
import com.example.model.GameSettings
import com.example.model.HudTelemetry
import com.example.model.InputSource
import com.example.model.LocalRecords
import com.example.model.PhysicsMode
import com.example.ui.theme.LocalRacingAccents

@Composable
fun MainMenuOverlay(
    hud: HudTelemetry,
    settings: GameSettings,
    records: LocalRecords,
    onStartMode: (GameMode) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalRacingAccents.current
    val cs = MaterialTheme.colorScheme

    // Subtle horizontal scrim so right-side mode cards pop cleanly against the live 3D attract road
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        accents.hudScrim.copy(alpha = 0.72f),
                        Color.Transparent,
                        accents.hudScrim.copy(alpha = 0.84f)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Column: Brand identity, CAN/Physics telemetry badges & Local Records
            Column(
                modifier = Modifier
                    .weight(1.05f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Brand & live hardware connection status
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                            testTag = "menu_input_status_badge"
                        )
                        StatusBadgePill(
                            text = if (settings.physicsMode == PhysicsMode.ARCADE) {
                                stringResource(R.string.physics_arcade)
                            } else {
                                stringResource(R.string.physics_realistic)
                            },
                            dotColor = if (settings.physicsMode == PhysicsMode.REALISTIC) {
                                accents.hazardAmber
                            } else {
                                cs.primary
                            },
                            testTag = "menu_physics_badge"
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "OLA SCOOT RACER",
                                style = MaterialTheme.typography.headlineMedium,
                                color = cs.onBackground
                            )
                            Text(
                                text = "MOVEOS EV DASHBOARD • 60 FPS OPENGL ES",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }

                // Bottom-Left Saved Records & Control Hint
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = accents.hudScrim,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, cs.outline.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "HIGH SCORE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                                Text(
                                    text = if (records.endlessHighScore > 0) "${records.endlessHighScore}" else "—",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = cs.primary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(30.dp)
                                    .background(cs.outline)
                            )
                            Column {
                                Text(
                                    text = "BEST LAP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                                Text(
                                    text = if (records.bestLapMillis > 0L) formatLapTime(records.bestLapMillis) else "--:--.---",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = accents.regenGreen
                                )
                            }
                        }
                    }

                    Text(
                        text = if (hud.inputSource == InputSource.VCAN0_LIVE) {
                            "CAN 0x691/0x353/0x6AC ACTIVE • PRESS CRUISE (R) TO LAUNCH"
                        } else {
                            "TOUCH ZONES + WASD/ARROWS READY • VCAN0 AUTO-SCANNING :9876"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(24.dp))

            // Right Column: Mode Launch Cards + Settings Action
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.End
            ) {
                ModeLaunchCard(
                    title = stringResource(R.string.mode_endless_title),
                    subtitle = stringResource(R.string.mode_endless_subtitle),
                    icon = Icons.Filled.Speed,
                    accentColor = cs.primary,
                    tag = "mode_endless_card",
                    onClick = { onStartMode(GameMode.ENDLESS_TRAFFIC) }
                )

                Spacer(modifier = Modifier.height(12.dp))

                ModeLaunchCard(
                    title = stringResource(R.string.mode_time_attack_title),
                    subtitle = stringResource(R.string.mode_time_attack_subtitle),
                    icon = Icons.Filled.Timer,
                    accentColor = accents.regenGreen,
                    tag = "mode_time_attack_card",
                    onClick = { onStartMode(GameMode.TIME_ATTACK) }
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    onClick = onOpenSettings,
                    color = cs.surface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, cs.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("open_settings_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.cd_open_settings),
                                tint = cs.onSurface
                            )
                            Text(
                                text = "SETTINGS & CAN CALIBRATION",
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeLaunchCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    tag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = cs.surface.copy(alpha = 0.92f)
        ),
        border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.78f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.DirectionsBike,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun StatusBadgePill(
    text: String,
    dotColor: Color,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val accents = LocalRacingAccents.current
    val cs = MaterialTheme.colorScheme
    Surface(
        color = accents.hudScrim,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.65f)),
        modifier = modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onBackground
            )
        }
    }
}

fun formatLapTime(millis: Long): String {
    if (millis <= 0L) return "00:00.000"
    val mins = (millis / 60_000L)
    val secs = (millis % 60_000L) / 1000L
    val ms = millis % 1000L
    return String.format("%02d:%02d.%03d", mins, secs, ms)
}
