package com.aiautosolver.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aiautosolver.camera.DocumentStabilityDetector
import com.aiautosolver.data.network.GeminiApiException
import com.aiautosolver.data.repository.ReferenceStore
import com.aiautosolver.data.repository.SolverRepository
import com.aiautosolver.data.security.SecureSettingsStore
import com.aiautosolver.domain.model.AppSettings
import com.aiautosolver.domain.model.DetectionPhase
import com.aiautosolver.domain.model.ErrorBanner
import com.aiautosolver.domain.model.FrameAnalysisResult
import com.aiautosolver.domain.model.SolvedBatch
import com.aiautosolver.domain.model.SolverUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class SolverViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SecureSettingsStore(application.applicationContext)
    private val referenceStore = ReferenceStore(application.applicationContext)
    private val repository = SolverRepository(settingsStore)

    val detector = DocumentStabilityDetector(
        stabilityDurationMs = 550L,
        motionThreshold = 0.045f,
        duplicateMaxDistance = 8,
        newSheetMinDistance = 14
    )

    private val _uiState = MutableStateFlow(createInitialState())
    val uiState: StateFlow<SolverUiState> = _uiState.asStateFlow()

    private var sheetCounter = 0

    private fun createInitialState(): SolverUiState {
        val settings = repository.loadSettings()
        val usage = repository.loadDailyUsage(settings.dailyLimit)
        val references = referenceStore.loadReferences()
        return SolverUiState(
            settings = settings,
            usage = usage,
            references = references,
            statusText = if (settings.isConfigured) {
                "Point camera at a question sheet"
            } else {
                "Add Gemini API key or proxy URL in Settings"
            }
        )
    }

    fun onCameraPermissionChanged(granted: Boolean) {
        _uiState.update { it.copy(hasCameraPermission = granted) }
    }

    fun canCaptureNow(): Boolean {
        val state = _uiState.value
        if (!state.isAutoModeEnabled) return false
        if (state.isAnalyzing) return false
        if (!state.settings.isConfigured) return false
        return repository.canAcceptRequest(state.settings)
    }

    fun onFrameAnalysis(result: FrameAnalysisResult) {
        val state = _uiState.value
        if (!state.isAutoModeEnabled) return

        val cooldownRemaining = repository.remainingCooldownMs(state.settings)
        val statusMessage = when {
            state.isAnalyzing -> "Solving questions with Gemini..."
            !state.settings.isConfigured -> "Configure API key or proxy in Settings to start solving"
            cooldownRemaining > 0L && result.phase == DetectionPhase.STABILIZING ->
                "Ready — cooldown ${(cooldownRemaining / 1000L) + 1}s"
            else -> result.statusHint
        }

        _uiState.update { current ->
            current.copy(
                detectionPhase = if (current.isAnalyzing) DetectionPhase.CAPTURING else result.phase,
                documentScore = result.documentScore,
                sharpnessScore = result.sharpnessScore,
                stabilityProgress = result.stabilityProgress,
                statusText = statusMessage,
                cooldownRemainingMs = cooldownRemaining
            )
        }
    }

    fun onFrameCaptured(jpegBytes: ByteArray, dHash: Long) {
        val current = _uiState.value
        if (current.isAnalyzing || !current.isAutoModeEnabled) return

        if (!current.settings.isConfigured) {
            detector.markFailed(dHash)
            _uiState.update {
                it.copy(
                    latestError = ErrorBanner(
                        message = "No Gemini API key or proxy URL configured. Open Settings to add one.",
                        isRetryable = false
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAnalyzing = true,
                    detectionPhase = DetectionPhase.CAPTURING,
                    statusText = "Sending stable frame to Gemini...",
                    latestError = null
                )
            }

            val activeRefs = current.references.filter { it.enabled }
            val result = repository.solveQuestionSheet(
                jpegBytes = jpegBytes,
                settings = current.settings,
                activeReferences = activeRefs
            )

            result.fold(
                onSuccess = { solveResult ->
                    detector.markSolved(dHash)
                    val response = solveResult.response

                    if (response.questions.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                isAnalyzing = false,
                                usage = solveResult.updatedUsage,
                                statusText = "No questions detected on this sheet. Point at another sheet.",
                                latestError = ErrorBanner(
                                    message = "Gemini didn't find any readable questions in this frame.",
                                    isRetryable = true
                                )
                            )
                        }
                        return@fold
                    }

                    sheetCounter += 1
                    val batch = SolvedBatch(
                        id = UUID.randomUUID().toString(),
                        timestampMs = System.currentTimeMillis(),
                        sheetNumber = sheetCounter,
                        language = response.language,
                        questions = response.questions,
                        modelUsed = current.settings.modelName,
                        latencyMs = solveResult.latencyMs,
                        frameHash = dHash
                    )

                    _uiState.update { state ->
                        state.copy(
                            isAnalyzing = false,
                            detectionPhase = DetectionPhase.WAITING_FOR_NEW_SHEET,
                            usage = solveResult.updatedUsage,
                            batches = state.batches + batch,
                            statusText = "Solved ${response.questions.size} questions! Swap sheet to continue.",
                            latestError = null
                        )
                    }
                },
                onFailure = { error ->
                    detector.markFailed(dHash)
                    val isRetryable = (error as? GeminiApiException)?.isRetryable ?: false
                    _uiState.update { state ->
                        state.copy(
                            isAnalyzing = false,
                            detectionPhase = DetectionPhase.SEARCHING,
                            statusText = "Error — will retry automatically when ready",
                            latestError = ErrorBanner(
                                message = error.localizedMessage ?: "Failed to solve questions.",
                                isRetryable = isRetryable
                            )
                        )
                    }
                }
            )
        }
    }

    fun onCameraError(message: String) {
        _uiState.update {
            it.copy(
                latestError = ErrorBanner(message = message, isRetryable = false),
                statusText = "Camera unavailable"
            )
        }
    }

    fun toggleAutoMode() {
        _uiState.update { current ->
            val nextEnabled = !current.isAutoModeEnabled
            if (nextEnabled) {
                detector.allowRescanCurrent()
            }
            current.copy(
                isAutoModeEnabled = nextEnabled,
                detectionPhase = if (nextEnabled) DetectionPhase.SEARCHING else DetectionPhase.PAUSED,
                statusText = if (nextEnabled) {
                    "Auto-scan resumed — point at a question sheet"
                } else {
                    "Auto-scan paused"
                }
            )
        }
    }

    fun rescanCurrentSheet() {
        detector.allowRescanCurrent()
        _uiState.update {
            it.copy(
                isAutoModeEnabled = true,
                detectionPhase = DetectionPhase.SEARCHING,
                statusText = "Re-scanning current sheet...",
                latestError = null
            )
        }
    }

    fun clearHistory() {
        sheetCounter = 0
        detector.reset()
        _uiState.update {
            it.copy(
                batches = emptyList(),
                latestError = null,
                statusText = "History cleared — point at a question sheet"
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(latestError = null) }
    }

    fun openSettingsDialog() {
        _uiState.update { it.copy(showSettingsDialog = true) }
    }

    fun closeSettingsDialog() {
        _uiState.update { it.copy(showSettingsDialog = false) }
    }

    fun openPrivacyDialog() {
        _uiState.update { it.copy(showPrivacyDialog = true) }
    }

    fun closePrivacyDialog() {
        _uiState.update { it.copy(showPrivacyDialog = false) }
    }

    fun openReferencesDialog() {
        _uiState.update { it.copy(showReferencesDialog = true) }
    }

    fun closeReferencesDialog() {
        _uiState.update { it.copy(showReferencesDialog = false) }
    }

    fun addReferenceFile(uri: Uri, subject: String) {
        val res = referenceStore.addFromUri(uri, subject)
        res.fold(
            onSuccess = {
                _uiState.update { state ->
                    state.copy(
                        references = referenceStore.loadReferences(),
                        latestError = null
                    )
                }
            },
            onFailure = { error ->
                _uiState.update { state ->
                    state.copy(
                        latestError = ErrorBanner(
                            message = error.localizedMessage ?: "Failed to add reference file.",
                            isRetryable = false
                        )
                    )
                }
            }
        )
    }

    fun toggleReference(id: String) {
        val updated = referenceStore.toggleEnabled(id)
        _uiState.update { it.copy(references = updated) }
    }

    fun deleteReference(id: String) {
        val remaining = referenceStore.deleteReference(id)
        _uiState.update { it.copy(references = remaining) }
    }

    fun saveSettings(updated: AppSettings) {
        repository.saveSettings(updated)
        val usage = repository.loadDailyUsage(updated.dailyLimit)
        detector.allowRescanCurrent()
        _uiState.update {
            it.copy(
                settings = updated,
                usage = usage,
                showSettingsDialog = false,
                latestError = null,
                statusText = if (updated.isConfigured) {
                    "Settings saved — point at a question sheet"
                } else {
                    "Add Gemini API key or proxy URL in Settings"
                }
            )
        }
    }
}
