package com.aiautosolver.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class SolvedQuestion(
    val number: Int,
    val answer: String,
    val explanation: String = "",
    val readable: Boolean = true
)

@Serializable
data class SolveResponse(
    val language: String = "mixed",
    val questions: List<SolvedQuestion> = emptyList()
)

enum class DetectionPhase {
    PAUSED,
    SEARCHING,
    DOCUMENT_DETECTED,
    STABILIZING,
    CAPTURING,
    DUPLICATE_SKIPPED,
    WAITING_FOR_NEW_SHEET
}

data class DocumentMetrics(
    val brightRatio: Float,
    val edgeDensity: Float,
    val contrastStdDev: Float,
    val sharpnessScore: Float,
    val textLineScore: Float,
    val documentScore: Float,
    val isReadableDocument: Boolean
)

data class FrameAnalysisResult(
    val phase: DetectionPhase,
    val documentScore: Float,
    val sharpnessScore: Float,
    val motionDelta: Float,
    val stabilityProgress: Float,
    val dHash: Long,
    val shouldCapture: Boolean,
    val statusHint: String
)

enum class PreferredLanguage(val code: String, val displayName: String) {
    AUTO("auto", "Auto (AR / EN)"),
    ARABIC("ar", "العربية (Arabic)"),
    ENGLISH("en", "English")
}

data class AppSettings(
    val apiKey: String = "",
    val backupApiKey: String = "",
    val backupModelName: String = "gemini-3.5-flash-lite",
    val proxyUrl: String = "",
    val modelName: String = "gemini-3.8-flash",
    val cooldownSeconds: Int = 4,
    val dailyLimit: Int = 50,
    val includeExplanations: Boolean = true,
    val preferredLanguage: PreferredLanguage = PreferredLanguage.AUTO
) {
    val isConfigured: Boolean
        get() = proxyUrl.isNotBlank() || apiKey.isNotBlank() || backupApiKey.isNotBlank()

    val isUsingProxy: Boolean
        get() = proxyUrl.isNotBlank()
}

data class SolvedBatch(
    val id: String,
    val timestampMs: Long,
    val sheetNumber: Int,
    val language: String,
    val questions: List<SolvedQuestion>,
    val modelUsed: String,
    val latencyMs: Long,
    val frameHash: Long
)

data class ErrorBanner(
    val message: String,
    val isRetryable: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class DailyUsage(
    val dateKey: String,
    val requestsToday: Int,
    val dailyLimit: Int
)

data class ReferenceDocument(
    val id: String,
    val name: String,
    val subject: String,
    val mimeType: String,
    val localPath: String,
    val sizeBytes: Long,
    val enabled: Boolean = true
)

data class SolverUiState(
    val isAutoModeEnabled: Boolean = true,
    val isAnalyzing: Boolean = false,
    val detectionPhase: DetectionPhase = DetectionPhase.SEARCHING,
    val documentScore: Float = 0f,
    val sharpnessScore: Float = 0f,
    val stabilityProgress: Float = 0f,
    val statusText: String = "Point camera at a question sheet",
    val batches: List<SolvedBatch> = emptyList(),
    val latestError: ErrorBanner? = null,
    val settings: AppSettings = AppSettings(),
    val usage: DailyUsage = DailyUsage("", 0, 50),
    val references: List<ReferenceDocument> = emptyList(),
    val showSettingsDialog: Boolean = false,
    val showPrivacyDialog: Boolean = false,
    val showReferencesDialog: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val cooldownRemainingMs: Long = 0L
)
