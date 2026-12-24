package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.AIRequestState
import com.example.model.CameraState
import com.example.model.RobotState
import com.example.model.VisionCapture
import com.example.ui.components.RobocoreTopBar
import com.example.ui.components.SkeuomorphicChassisCard
import com.example.ui.theme.StatusWarning

@Composable
fun VisionScreen(
    robotState: RobotState,
    capturedBitmap: Bitmap?,
    captureInfo: VisionCapture?,
    useFrontCamera: Boolean,
    hasCameraHardware: Boolean,
    onRequestCameraPermission: () -> Unit,
    onBindCamera: (LifecycleOwner, PreviewView) -> Unit,
    onToggleLens: (LifecycleOwner, PreviewView) -> Unit,
    onCapture: () -> Unit,
    onRetake: () -> Unit,
    onAnalyzePhoto: (String) -> Unit,
    onVerifyTvScreen: () -> Unit = {},
    onReleaseCamera: () -> Unit,
    onBackHome: () -> Unit
) {
    BackHandler {
        onReleaseCamera()
        onBackHome()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var visionPrompt by remember { mutableStateOf("Describe what is in front of ROBOCORE and highlight any objects or hazards.") }

    DisposableEffect(Unit) {
        onDispose {
            onReleaseCamera()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        RobocoreTopBar(
            title = "Vision Camera",
            subtitle = "Camera Status: ${robotState.cameraState.label} • ${if (useFrontCamera) "Front" else "Rear"} Lens",
            onBackHome = {
                onReleaseCamera()
                onBackHome()
            },
            isCameraActive = robotState.cameraState == CameraState.ACTIVE_PREVIEW
        )

        if (!hasCameraHardware) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No camera hardware detected on this device.", style = MaterialTheme.typography.titleMedium)
            }
            return@Column
        }

        if (!robotState.permissions.cameraGranted) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Camera permission", tint = MaterialTheme.colorScheme.primary)
                        Text("Camera Permission Required", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "ROBOCORE only opens the camera when you explicitly enter Vision mode. No background capture or automatic upload occurs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onRequestCameraPermission,
                            modifier = Modifier.height(48.dp).testTag("grant_camera_permission_button")
                        ) {
                            Text("Enable Camera Access")
                        }
                    }
                }
            }
            return@Column
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left: Live CameraX Preview OR Captured Photo Preview
            SkeuomorphicChassisCard(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight(),
                shape = MaterialTheme.shapes.large
            ) {
                if (capturedBitmap != null) {
                    Image(
                        bitmap = capturedBitmap.asImageBitmap(),
                        contentDescription = "Captured photograph preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                previewViewRef = this
                                onBindCamera(lifecycleOwner, this)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Right: Controls + Explicit AI Vision Analysis
            SkeuomorphicChassisCard(
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (capturedBitmap == null) {
                        Button(
                            onClick = onCapture,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("capture_photo_button")
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Capture photograph")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Capture Photograph")
                        }
                        FilledTonalButton(
                            onClick = { previewViewRef?.let { onToggleLens(lifecycleOwner, it) } },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Cameraswitch, contentDescription = "Switch lens")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (useFrontCamera) "Switch to Rear Camera" else "Switch to Front Camera")
                        }
                    } else {
                        Text(
                            text = "Captured: ${captureInfo?.width}x${captureInfo?.height} (${captureInfo?.lensFacingLabel})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        OutlinedTextField(
                            value = visionPrompt,
                            onValueChange = { visionPrompt = it },
                            label = { Text("Question about this photo") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = { onAnalyzePhoto(visionPrompt) },
                            enabled = robotState.aiRequestState !is AIRequestState.Loading,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("analyze_photo_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "Analyze with Gemini Vision")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Describe Image (Gemini)")
                        }

                        FilledTonalButton(
                            onClick = onVerifyTvScreen,
                            enabled = robotState.aiRequestState !is AIRequestState.Loading,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("verify_tv_vision_button")
                        ) {
                            Icon(Icons.Default.Tv, contentDescription = "Verify TV screen visually")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Verify TV Screen (Visual Estimate)")
                        }

                        if (!robotState.networkState.isConnected) {
                            Text(
                                text = "Offline: photo is displayed locally, but online image description requires Wi-Fi.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusWarning
                            )
                        }

                        OutlinedButton(
                            onClick = onRetake,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Retake")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Retake Photograph")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onReleaseCamera()
                            onBackHome()
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close camera")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Close & Release Camera")
                    }

                    if (robotState.aiRequestState is AIRequestState.Loading) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(strokeWidth = 2.dp)
                            Text("Analyzing image via Gemini...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    captureInfo?.analysisText?.let { analysis ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = analysis,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
