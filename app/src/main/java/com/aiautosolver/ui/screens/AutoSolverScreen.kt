package com.aiautosolver.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aiautosolver.camera.CameraController
import com.aiautosolver.domain.model.DetectionPhase
import com.aiautosolver.domain.model.SolverUiState
import com.aiautosolver.ui.components.PrivacyDialog
import com.aiautosolver.ui.components.ReferencesDialog
import com.aiautosolver.ui.components.SettingsDialog
import com.aiautosolver.ui.components.SolvedBatchCard
import com.aiautosolver.ui.theme.SolverColors
import com.aiautosolver.ui.viewmodel.SolverViewModel

@Composable
fun AutoSolverScreen(
    uiState: SolverUiState,
    viewModel: SolverViewModel,
    onRequestCameraPermission: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val listState = rememberLazyListState()
    var pendingReferenceSubject by remember { mutableStateOf("General") }
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.addReferenceFile(uri, pendingReferenceSubject)
        }
    }
    var manualCameraOverride by remember { mutableStateOf<Boolean?>(null) }

    // Reset manual override whenever a new scan starts or a new answer batch arrives
    LaunchedEffect(uiState.batches.size, uiState.isAnalyzing) {
        manualCameraOverride = null
    }

    // Automatically expand camera while scanning/capturing, shrink when reading answers
    val shouldAutoExpandCamera = uiState.batches.isEmpty() ||
        uiState.isAnalyzing ||
        uiState.detectionPhase == DetectionPhase.SEARCHING ||
        uiState.detectionPhase == DetectionPhase.DOCUMENT_DETECTED ||
        uiState.detectionPhase == DetectionPhase.STABILIZING ||
        uiState.detectionPhase == DetectionPhase.CAPTURING

    val isCameraExpanded = manualCameraOverride ?: shouldAutoExpandCamera
    val cameraWeight by animateFloatAsState(
        targetValue = if (isCameraExpanded) 0.80f else 0.24f,
        label = "cameraWeight"
    )
    val answersWeight = (1f - cameraWeight).coerceAtLeast(0.18f)

    // Automatically scroll to newly solved answer batches
    LaunchedEffect(uiState.batches.size) {
        if (uiState.batches.isNotEmpty()) {
            listState.animateScrollToItem(uiState.batches.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SolverColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopHeaderBar(
            uiState = uiState,
            onToggleAuto = viewModel::toggleAutoMode,
            onRescan = viewModel::rescanCurrentSheet,
            onClear = viewModel::clearHistory,
            onReferences = viewModel::openReferencesDialog,
            onPrivacy = viewModel::openPrivacyDialog,
            onSettings = viewModel::openSettingsDialog
        )

        if (!uiState.hasCameraPermission) {
            CameraPermissionCard(
                onRequestPermission = onRequestCameraPermission,
                onOpenAppSettings = onOpenAppSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(20.dp)
            )
        } else {
            // Top section: Live CameraX preview with auto-detection overlay
            CameraPreviewCard(
                uiState = uiState,
                viewModel = viewModel,
                isExpanded = isCameraExpanded,
                onToggleExpand = { manualCameraOverride = !isCameraExpanded },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(cameraWeight)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )

            // API setup reminder banner (non-blocking)
            AnimatedVisibility(visible = !uiState.settings.isConfigured) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    color = SolverColors.WarningDim,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SolverColors.Warning.copy(alpha = 0.5f)),
                    onClick = viewModel::openSettingsDialog
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = SolverColors.Warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Tap here to add your Gemini API key (or proxy URL) to activate auto-solving.",
                            fontSize = 12.5.sp,
                            color = SolverColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Error banner
            AnimatedVisibility(visible = uiState.latestError != null) {
                uiState.latestError?.let { error ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        color = SolverColors.ErrorDim,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SolverColors.Error.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = error.message,
                                fontSize = 12.sp,
                                color = Color(0xFFFECACA),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = viewModel::dismissError) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = Color(0xFFFECACA),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom section: Chat-style answers list
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(answersWeight)
            ) {
                if (uiState.batches.isEmpty()) {
                    EmptyAnswersPlaceholder(
                        isAnalyzing = uiState.isAnalyzing,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(items = uiState.batches, key = { it.id }) { batch ->
                            SolvedBatchCard(batch = batch)
                        }
                        if (uiState.isAnalyzing) {
                            item {
                                AnalyzingBubble()
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.showSettingsDialog) {
        SettingsDialog(
            initialSettings = uiState.settings,
            onDismiss = viewModel::closeSettingsDialog,
            onSave = viewModel::saveSettings
        )
    }

    if (uiState.showPrivacyDialog) {
        PrivacyDialog(onDismiss = viewModel::closePrivacyDialog)
    }

    if (uiState.showReferencesDialog) {
        ReferencesDialog(
            references = uiState.references,
            onPickFile = { subject ->
                pendingReferenceSubject = subject
                filePickerLauncher.launch(
                    arrayOf("application/pdf", "text/*", "image/*")
                )
            },
            onToggleReference = viewModel::toggleReference,
            onDeleteReference = viewModel::deleteReference,
            onDismiss = viewModel::closeReferencesDialog
        )
    }
}

@Composable
private fun TopHeaderBar(
    uiState: SolverUiState,
    onToggleAuto: () -> Unit,
    onRescan: () -> Unit,
    onClear: () -> Unit,
    onReferences: () -> Unit,
    onPrivacy: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SolverColors.PrimaryDim),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = SolverColors.Primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Auto Solver",
                style = MaterialTheme.typography.titleMedium,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${uiState.usage.requestsToday}/${uiState.usage.dailyLimit} • ${if (uiState.isAutoModeEnabled) "AUTO" else "PAUSED"}",
                fontSize = 10.5.sp,
                color = if (uiState.isAutoModeEnabled) SolverColors.Success else SolverColors.Warning,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        val iconBtnModifier = Modifier.size(34.dp)
        val iconModifier = Modifier.size(20.dp)

        IconButton(onClick = onRescan, modifier = iconBtnModifier) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Rescan current sheet",
                tint = SolverColors.TextSecondary,
                modifier = iconModifier
            )
        }
        IconButton(onClick = onToggleAuto, modifier = iconBtnModifier) {
            Icon(
                imageVector = if (uiState.isAutoModeEnabled) Icons.Rounded.PauseCircle else Icons.Rounded.PlayCircle,
                contentDescription = if (uiState.isAutoModeEnabled) "Pause auto scan" else "Resume auto scan",
                tint = if (uiState.isAutoModeEnabled) SolverColors.Primary else SolverColors.Warning,
                modifier = iconModifier
            )
        }
        if (uiState.batches.isNotEmpty()) {
            IconButton(onClick = onClear, modifier = iconBtnModifier) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear answers",
                    tint = SolverColors.TextSecondary,
                    modifier = iconModifier
                )
            }
        }
        val activeRefsCount = uiState.references.count { it.enabled }
        IconButton(onClick = onReferences, modifier = iconBtnModifier) {
            Icon(
                imageVector = Icons.Rounded.MenuBook,
                contentDescription = "Subject references",
                tint = if (activeRefsCount > 0) SolverColors.Success else SolverColors.TextSecondary,
                modifier = iconModifier
            )
        }
        IconButton(onClick = onPrivacy, modifier = iconBtnModifier) {
            Icon(
                imageVector = Icons.Rounded.PrivacyTip,
                contentDescription = "Privacy info",
                tint = SolverColors.TextSecondary,
                modifier = iconModifier
            )
        }
        IconButton(onClick = onSettings, modifier = iconBtnModifier) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Settings",
                tint = SolverColors.TextPrimary,
                modifier = iconModifier
            )
        }
    }
}

@Composable
private fun CameraPreviewCard(
    uiState: SolverUiState,
    viewModel: SolverViewModel,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var zoomRatio by remember { mutableStateOf(1.0f) }
    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    val controller = remember(context) {
        CameraController(
            context = context,
            detector = viewModel.detector,
            isAutoModeEnabled = { viewModel.uiState.value.isAutoModeEnabled },
            canCaptureNow = { viewModel.canCaptureNow() },
            onAnalysisUpdate = { result -> viewModel.onFrameAnalysis(result) },
            onFrameCaptured = { bytes, hash -> viewModel.onFrameCaptured(bytes, hash) },
            onCameraError = { err -> viewModel.onCameraError(err) }
        )
    }

    DisposableEffect(lifecycleOwner, previewView) {
        controller.startCamera(lifecycleOwner, previewView)
        onDispose {
            controller.release()
        }
    }

    val frameBorderColor by animateColorAsState(
        targetValue = when (uiState.detectionPhase) {
            DetectionPhase.PAUSED -> SolverColors.Warning.copy(alpha = 0.6f)
            DetectionPhase.SEARCHING -> SolverColors.Border
            DetectionPhase.DOCUMENT_DETECTED -> SolverColors.Warning
            DetectionPhase.STABILIZING -> SolverColors.Primary
            DetectionPhase.CAPTURING -> SolverColors.Success
            DetectionPhase.WAITING_FOR_NEW_SHEET,
            DetectionPhase.DUPLICATE_SKIPPED -> SolverColors.Success.copy(alpha = 0.85f)
        },
        label = "frameBorder"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(2.dp, frameBorderColor, RoundedCornerShape(18.dp))
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        controller.focusAt(previewView, offset.x, offset.y)
                    }
                }
        )

        // Subtle framing corners overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .border(
                    width = 1.dp,
                    color = frameBorderColor.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp)
                )
        )

        // Quick silent zoom pills (1x / 1.5x / 2x) for sharper reading on weak cameras
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0x990A0E14))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(1.0f to "1×", 1.5f to "1.5×", 2.0f to "2×").forEach { (ratio, label) ->
                val selected = zoomRatio == ratio
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) SolverColors.Primary else Color.White.copy(alpha = 0.8f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) SolverColors.Primary.copy(alpha = 0.22f) else Color.Transparent)
                        .clickable {
                            zoomRatio = ratio
                            controller.setZoomRatio(ratio)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Expand / Collapse camera size button
        IconButton(
            onClick = onToggleExpand,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0x990A0E14))
        ) {
            Icon(
                imageVector = if (isExpanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                contentDescription = if (isExpanded) "Shrink camera view" else "Expand camera view",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        // Analyzing badge at top center
        if (uiState.isAnalyzing) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp),
                color = Color(0xCC0A0E14),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, SolverColors.Primary)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = SolverColors.Primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Analyzing with Gemini...",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SolverColors.TextPrimary
                    )
                }
            }
        }

        // Bottom live status bar + stability progress
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xC20A0E14))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(frameBorderColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = uiState.statusText,
                        fontSize = 12.sp,
                        color = SolverColors.TextPrimary,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${(uiState.documentScore * 100).toInt()}%",
                    fontSize = 11.sp,
                    color = SolverColors.TextSecondary,
                    fontWeight = FontWeight.Medium
                )
            }
            if (uiState.detectionPhase == DetectionPhase.STABILIZING || uiState.isAnalyzing) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (uiState.isAnalyzing) 1f else uiState.stabilityProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50)),
                    color = frameBorderColor,
                    trackColor = SolverColors.SurfaceElevated
                )
            }
        }
    }
}

@Composable
private fun EmptyAnswersPlaceholder(
    isAnalyzing: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isAnalyzing) {
            CircularProgressIndicator(color = SolverColors.Primary)
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Reading & solving all questions...",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Arabic & English supported automatically",
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            Surface(
                color = SolverColors.Surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SolverColors.Border)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = SolverColors.Primary,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "Zero-Touch Auto Solving",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "No capture or send buttons needed.\nPoint your camera at any paper with Arabic or English questions and hold steady for ~1 second.\nChange the sheet anytime to solve the next set automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalyzingBubble() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = SolverColors.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, SolverColors.Primary.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = SolverColors.Primary
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Solving new sheet automatically...",
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

@Composable
private fun CameraPermissionCard(
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            color = SolverColors.Surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, SolverColors.Border)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(SolverColors.PrimaryDim),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = SolverColors.Primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Text(
                    text = "Camera Access Needed",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "AI Auto Solver uses the live camera feed to detect and solve questions automatically. Frames are processed only while active and never saved permanently.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(containerColor = SolverColors.Primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Allow Camera", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenAppSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open App Settings")
                }
            }
        }
    }
}
