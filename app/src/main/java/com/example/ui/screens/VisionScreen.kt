package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.system.ImageUtils
import com.example.ui.theme.HudHairline
import com.example.ui.theme.NeuralCoral
import com.example.ui.theme.NeuralCyan
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.NeuralViolet
import com.example.viewmodel.VisionUiState

@Composable
fun VisionScreen(
    imageUri: Uri?,
    visionUiState: VisionUiState,
    onSelectImage: (Uri?) -> Unit,
    onAnalyze: (String) -> Unit,
    onSpeakResult: (String) -> Unit,
    onSaveToMemory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var promptText by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onSelectImage(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && pendingCameraUri != null) {
            onSelectImage(pendingCameraUri)
        }
    }

    val infinite = rememberInfiniteTransition(label = "scanline_motion")
    val scanProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_line"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 104.dp)
    ) {
        Text(
            text = stringResource(R.string.vision_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = stringResource(R.string.vision_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Optical Scanner Viewport
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(
                width = 1.dp,
                color = if (visionUiState is VisionUiState.Scanning || visionUiState is VisionUiState.Streaming) {
                    NeuralCyan
                } else {
                    HudHairline
                }
            ),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                if (imageUri != null) {
                    AsyncImage(
                        model = imageUri,
                        contentDescription = stringResource(R.string.vision_title),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CenterFocusStrong,
                            contentDescription = null,
                            tint = NeuralCyan.copy(alpha = 0.7f),
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.vision_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.vision_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // HUD Corner Reticles + Animated Scanline
                val isScanning = visionUiState is VisionUiState.Scanning || visionUiState is VisionUiState.Streaming
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bracketLen = 36f
                    val strokeW = 4f
                    val inset = 22f
                    val cornerColor = if (isScanning) NeuralCyan else NeuralViolet.copy(alpha = 0.55f)

                    // Top-left
                    drawLine(cornerColor, Offset(inset, inset), Offset(inset + bracketLen, inset), strokeW)
                    drawLine(cornerColor, Offset(inset, inset), Offset(inset, inset + bracketLen), strokeW)
                    // Top-right
                    drawLine(cornerColor, Offset(size.width - inset, inset), Offset(size.width - inset - bracketLen, inset), strokeW)
                    drawLine(cornerColor, Offset(size.width - inset, inset), Offset(size.width - inset, inset + bracketLen), strokeW)
                    // Bottom-left
                    drawLine(cornerColor, Offset(inset, size.height - inset), Offset(inset + bracketLen, size.height - inset), strokeW)
                    drawLine(cornerColor, Offset(inset, size.height - inset), Offset(inset, size.height - inset - bracketLen), strokeW)
                    // Bottom-right
                    drawLine(cornerColor, Offset(size.width - inset, size.height - inset), Offset(size.width - inset - bracketLen, size.height - inset), strokeW)
                    drawLine(cornerColor, Offset(size.width - inset, size.height - inset), Offset(size.width - inset, size.height - inset - bracketLen), strokeW)

                    if (isScanning) {
                        val y = inset + scanProgress * (size.height - inset * 2f)
                        drawLine(
                            brush = Brush.horizontalGradient(
                                listOf(Color.Transparent, NeuralCyan, NeuralViolet, NeuralCyan, Color.Transparent)
                            ),
                            start = Offset(inset, y),
                            end = Offset(size.width - inset, y),
                            strokeWidth = 5f
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Gallery + Camera capture buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HudHairline),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("vision_gallery_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.PhotoLibrary,
                    contentDescription = null,
                    tint = NeuralCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.pick_gallery), color = MaterialTheme.colorScheme.onSurface)
            }
            OutlinedButton(
                onClick = {
                    val uri = ImageUtils.createCameraCaptureUri(context)
                    pendingCameraUri = uri
                    cameraLauncher.launch(uri)
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HudHairline),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("vision_camera_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = NeuralViolet,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.capture_camera), color = MaterialTheme.colorScheme.onSurface)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Preset Scanner Chips
        val presets = listOf(
            "Explain Scene" to "Describe what is in this image clearly and highlight key objects.",
            "Read Text (OCR)" to "Extract and read all visible text in this image accurately.",
            "Solve Problem" to "Solve any question, math equation, or code shown in this image step by step.",
            "Hinglish Summary" to "Is image ko aasan Hinglish mein samjhao."
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            presets.forEach { (label, prompt) ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, HudHairline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            promptText = prompt
                            if (imageUri != null) onAnalyze(prompt)
                        }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = promptText,
            onValueChange = { promptText = it },
            placeholder = {
                Text(
                    text = stringResource(R.string.vision_prompt_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NeuralCyan,
                unfocusedBorderColor = HudHairline,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vision_prompt_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = { onAnalyze(promptText) },
            enabled = imageUri != null && visionUiState !is VisionUiState.Scanning,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = NeuralCyan,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("vision_analyze_button")
        ) {
            Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.analyze_image), style = MaterialTheme.typography.labelLarge)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Vision Result Panel
        when (visionUiState) {
            VisionUiState.Empty -> Unit
            VisionUiState.Scanning -> {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, NeuralCyan.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        CircularProgressIndicator(
                            color = NeuralCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Scanning optical frame via Maya Vision…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            is VisionUiState.Streaming, is VisionUiState.Success -> {
                val resultText = when (visionUiState) {
                    is VisionUiState.Streaming -> visionUiState.text
                    is VisionUiState.Success -> visionUiState.text
                    else -> ""
                }
                val isDone = visionUiState is VisionUiState.Success
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, if (isDone) NeuralEmerald.copy(alpha = 0.5f) else NeuralViolet.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isDone) "SCAN COMPLETE" else "STREAMING ANALYSIS",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDone) NeuralEmerald else NeuralViolet,
                                modifier = Modifier.weight(1f)
                            )
                            if (isDone) {
                                IconButton(onClick = { onSpeakResult(resultText) }) {
                                    Icon(
                                        imageVector = Icons.Filled.VolumeUp,
                                        contentDescription = stringResource(R.string.cd_speak_message),
                                        tint = NeuralCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(onClick = { onSaveToMemory(resultText) }) {
                                    Icon(
                                        imageVector = Icons.Filled.BookmarkAdd,
                                        contentDescription = stringResource(R.string.add_memory),
                                        tint = NeuralEmerald,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = resultText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            is VisionUiState.Error -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, NeuralCoral.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = visionUiState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}
