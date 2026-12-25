package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ai.DeviceTelemetry
import com.example.ui.components.MayaNeuralOrb
import com.example.ui.components.MayaTab
import com.example.ui.theme.HudHairline
import com.example.ui.theme.NeuralAmber
import com.example.ui.theme.NeuralCyan
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.NeuralViolet
import com.example.viewmodel.MayaCoreState

@Composable
fun CoreScreen(
    coreState: MayaCoreState,
    isListening: Boolean,
    isSpeaking: Boolean,
    isLiveTalkActive: Boolean,
    liveTalkTurns: Int,
    wakeWordEnabled: Boolean,
    hasMicPermission: Boolean,
    rmsLevel: Float,
    partialTranscript: String,
    latestTranscript: String,
    latestReply: String,
    streamingReply: String,
    memoryCount: Int,
    pendingTaskCount: Int,
    telemetry: DeviceTelemetry,
    onOrbClick: () -> Unit,
    onToggleLiveTalk: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSpeakLatest: () -> Unit,
    onQuickCommand: (String) -> Unit,
    onNavigateTab: (MayaTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val bannerPreview = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_maya_hud_banner_1798206645741)
    } else {
        null
    }

    val scrollState = rememberScrollState()
    val shownReply = streamingReply.ifBlank { latestReply }
    val shownPrompt = when {
        isListening && partialTranscript.isNotBlank() -> partialTranscript
        isListening -> "Listening… speak naturally in Hinglish, Hindi, or English"
        latestTranscript.isNotBlank() -> "\"$latestTranscript\""
        else -> null
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle ambient HUD banner backdrop behind the neural orb
        AsyncImage(
            model = R.drawable.img_maya_hud_banner_1798206645741,
            contentDescription = stringResource(R.string.cd_hud_banner),
            placeholder = bannerPreview,
            error = bannerPreview,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .alpha(0.28f)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(bottom = 104.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Subtitle & compact device telemetry line
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (telemetry.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                    contentDescription = null,
                    tint = NeuralEmerald,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "${telemetry.batteryPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(12.dp))
                Icon(
                    imageVector = Icons.Filled.Wifi,
                    contentDescription = null,
                    tint = NeuralCyan,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = telemetry.networkStatus.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Centerpiece Animated Neural Orb
            MayaNeuralOrb(
                state = coreState,
                rmsLevel = rmsLevel,
                orbSize = 236.dp,
                onClick = onOrbClick
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = when {
                    isLiveTalkActive && isListening -> "LIVE TALK · Listening to you…"
                    isLiveTalkActive && isSpeaking -> "LIVE TALK · Maya is speaking…"
                    isLiveTalkActive && coreState == MayaCoreState.THINKING -> "LIVE TALK · Thinking…"
                    coreState == MayaCoreState.LISTENING -> stringResource(R.string.tap_to_stop)
                    coreState == MayaCoreState.THINKING -> "Processing neural stream…"
                    coreState == MayaCoreState.SPEAKING -> "Maya is speaking…"
                    coreState == MayaCoreState.EXECUTING -> "Executing Android action…"
                    else -> stringResource(R.string.tap_to_speak)
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (isLiveTalkActive) NeuralEmerald else MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Primary Live Talk + Wake Word Control Strip
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onToggleLiveTalk,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLiveTalkActive) NeuralAmber else NeuralEmerald,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("live_talk_button")
                ) {
                    Icon(
                        imageVector = if (isLiveTalkActive) Icons.Filled.CallEnd else Icons.Filled.RecordVoiceOver,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = if (isLiveTalkActive) "End Live ($liveTalkTurns)" else "Live Talk",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Hands-Free "Say Maya" Wake Word Card
            Surface(
                color = if (wakeWordEnabled) NeuralCyan.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, if (wakeWordEnabled) NeuralCyan.copy(alpha = 0.6f) else HudHairline),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Hearing,
                        contentDescription = null,
                        tint = if (wakeWordEnabled) NeuralCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (wakeWordEnabled) "Wake Word Active · \"Maya\"" else "Hands-Free Wake Word",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Say \"Maya\" on home screen or screen off",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = NeuralCyan
                        ),
                        modifier = Modifier.testTag("wake_word_switch")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Primary Voice Action Row
            if (!hasMicPermission) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, NeuralAmber.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = null,
                            tint = NeuralAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.mic_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRequestMicPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeuralAmber,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("grant_mic_button")
                        ) {
                            Text(
                                text = stringResource(R.string.grant_permission),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Live Transcript / Maya Reply Console Card
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, HudHairline),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isSpeaking) NeuralEmerald else NeuralCyan)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isListening) "LIVE TRANSCRIPT" else "MAYA RESPONSE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSpeaking) {
                            IconButton(
                                onClick = onStopSpeaking,
                                modifier = Modifier.testTag("stop_speaking_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = stringResource(R.string.cd_stop_speaking),
                                    tint = NeuralAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onSpeakLatest,
                                modifier = Modifier.testTag("speak_latest_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VolumeUp,
                                    contentDescription = stringResource(R.string.cd_speak_message),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    if (shownPrompt != null) {
                        Text(
                            text = shownPrompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    Text(
                        text = shownReply,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onOrbClick,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isListening) NeuralAmber else MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("core_mic_action_button")
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = stringResource(R.string.cd_mic_button),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isListening) "Stop" else "Speak",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        OutlinedButton(
                            onClick = { onNavigateTab(MayaTab.CHAT) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, HudHairline),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("open_chat_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Chat",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Quick Command Chips
            Text(
                text = "QUICK COMMANDS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )

            val quickCommands = listOf(
                "Aaj ka productive plan banao" to "Daily Plan",
                "Open YouTube" to "Open YouTube",
                "Check my battery status" to "Battery Check",
                "Set alarm for 7:00 AM wake up" to "Alarm 7 AM",
                "Flashlight on karo" to "Torch ON",
                "Add task complete my project" to "Add Task"
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                quickCommands.forEach { (command, chipLabel) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, HudHairline),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onQuickCommand(command) }
                            .testTag("quick_cmd_${chipLabel.lowercase().replace(" ", "_")}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Text(
                                text = chipLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // MAYA OS v7 Subsystem Architecture Grid (2x2)
            Text(
                text = "MAYA OS SUBSYSTEMS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SubsystemTile(
                    icon = Icons.Filled.Psychology,
                    title = "Neural Engine",
                    value = "Hydrogen + Lite",
                    accent = NeuralCyan,
                    onClick = { onNavigateTab(MayaTab.CHAT) },
                    modifier = Modifier.weight(1f)
                )
                SubsystemTile(
                    icon = Icons.Filled.GraphicEq,
                    title = "Voice Engine",
                    value = if (isListening) "Active Mic" else "Ready",
                    accent = NeuralEmerald,
                    onClick = onOrbClick,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SubsystemTile(
                    icon = Icons.Filled.CenterFocusStrong,
                    title = "Vision System",
                    value = "Optical Scan",
                    accent = NeuralViolet,
                    onClick = { onNavigateTab(MayaTab.VISION) },
                    modifier = Modifier.weight(1f)
                )
                SubsystemTile(
                    icon = Icons.Filled.Memory,
                    title = "Memory Core",
                    value = "$memoryCount facts · $pendingTaskCount tasks",
                    accent = NeuralAmber,
                    onClick = { onNavigateTab(MayaTab.MEMORY) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SubsystemTile(
    icon: ImageVector,
    title: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, HudHairline),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start
            )
        }
    }
}
