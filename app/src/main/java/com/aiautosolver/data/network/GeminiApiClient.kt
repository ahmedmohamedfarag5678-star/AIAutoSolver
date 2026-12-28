package com.aiautosolver.data.network

import android.util.Base64
import com.aiautosolver.domain.model.AppSettings
import com.aiautosolver.domain.model.PreferredLanguage
import com.aiautosolver.domain.model.ReferenceDocument
import com.aiautosolver.domain.model.SolveResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class GeminiApiException(
    override val message: String,
    val statusCode: Int? = null,
    val isRetryable: Boolean = false
) : IOException(message)

/**
 * Official Gemini Developer API REST client using OkHttp.
 *
 * Security notes:
 * - Sends API keys via the `x-goog-api-key` HTTP header instead of URL query strings.
 * - Supports HTTPS backend proxy mode so production APKs never ship an API key.
 * - Uses structured JSON outputs via `responseMimeType` + `responseSchema`.
 */
class GeminiApiClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val baseUrlOverride: String? = null
) {

    suspend fun solveImage(
        jpegBytes: ByteArray,
        settings: AppSettings,
        activeReferences: List<ReferenceDocument> = emptyList()
    ): SolveResponse = withContext(Dispatchers.IO) {
        if (!settings.isConfigured) {
            throw GeminiApiException(
                message = "No Gemini API key or proxy URL configured. Tap Settings to add one.",
                isRetryable = false
            )
        }

        val endpoint = if (settings.isUsingProxy) {
            val proxy = settings.proxyUrl.trim()
            if (!proxy.startsWith("https://") && !proxy.startsWith("http://127.0.0.1") && !proxy.startsWith("http://10.0.2.2")) {
                throw GeminiApiException(
                    message = "Proxy URL must use HTTPS for secure transmission.",
                    isRetryable = false
                )
            }
            proxy
        } else {
            val root = baseUrlOverride ?: GEMINI_API_BASE_URL
            "$root/models/${settings.modelName.trim()}:generateContent"
        }

        val base64Image = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val requestJson = buildRequestPayload(
            base64Image = base64Image,
            settings = settings,
            activeReferences = activeReferences
        )

        var lastError: GeminiApiException? = null
        val maxAttempts = 2 // fail faster and let backup key/model take over promptly

        for (attempt in 1..maxAttempts) {
            val requestBuilder = Request.Builder()
                .url(endpoint)
                .post(requestJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "application/json")

            if (!settings.isUsingProxy) {
                requestBuilder.header("x-goog-api-key", settings.apiKey.trim())
            }

            try {
                httpClient.newCall(requestBuilder.build()).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        return@withContext try {
                            GeminiJsonParser.parseEnvelope(body)
                        } catch (e: Exception) {
                            throw GeminiApiException(
                                message = "Could not parse AI response: ${e.message}",
                                statusCode = response.code,
                                isRetryable = false
                            )
                        }
                    }

                    val error = mapHttpError(response.code, body)
                    lastError = error
                    if (!error.isRetryable || attempt == maxAttempts) {
                        throw error
                    }

                    val retryAfterSec = response.header("Retry-After")?.toLongOrNull()
                    val waitMs = if (retryAfterSec != null && retryAfterSec in 1..15) {
                        retryAfterSec * 1000L
                    } else {
                        (1200L * attempt * attempt) // 1.2s, 4.8s
                    }
                    delay(waitMs)
                }
            } catch (e: GeminiApiException) {
                throw e
            } catch (e: IOException) {
                val networkError = GeminiApiException(
                    message = "Network error: ${e.localizedMessage ?: "Check your internet connection."}",
                    isRetryable = true
                )
                lastError = networkError
                if (attempt == maxAttempts) {
                    throw networkError
                }
                delay(1200L * attempt)
            }
        }

        throw lastError ?: GeminiApiException("Failed to reach Gemini API.", isRetryable = true)
    }

    private fun buildRequestPayload(
        base64Image: String,
        settings: AppSettings,
        activeReferences: List<ReferenceDocument>
    ): String {
        val languageInstruction = when (settings.preferredLanguage) {
            PreferredLanguage.AUTO ->
                "Reply in the same language as each question (Arabic for Arabic questions, English for English questions)."
            PreferredLanguage.ARABIC ->
                "Provide answers and explanations in clear Arabic (العربية)."
            PreferredLanguage.ENGLISH ->
                "Provide answers and explanations in clear English."
        }
        val explanationInstruction = if (settings.includeExplanations) {
            "Include a short, clear explanation (1 sentence) for each answer."
        } else {
            "Set explanation to an empty string \"\" to minimize output."
        }

        val referenceInstruction = if (activeReferences.isNotEmpty()) {
            val subjects = activeReferences.map { it.subject }.distinct().joinToString(", ")
            "9. Subject reference materials are attached ($subjects). Use them FIRST to verify facts, definitions, formulas, and grammar rules, and to accurately infer any blurry or partially cut-off question."
        } else {
            ""
        }

        val prompt = """
            You are an expert academic tutor. Analyze the image of a worksheet or exam paper and solve ALL visible questions.
            Rules:
            1. Detect Arabic, English, math, grammar, science, and general educational questions accurately.
            2. Preserve the exact original question numbering from the image. If there are 10 questions, return all 10.
            3. For multiple-choice questions, give the exact option letter/label AND short option text when helpful (e.g., "B) القاهرة" or "B").
            4. If a question is blurry, dim, low-resolution, or partially cropped, use ALL visible words, subject context, grammar/math patterns, and visible multiple-choice options to infer the most likely question and provide your BEST answer. In that case, set "readable": false and note briefly in "explanation" that it was inferred from partial/blurry text (if completely blank or totally impossible to infer, set "answer": "Unreadable").
            5. If there are no visible questions in the image, return an empty "questions" array.
            6. $languageInstruction
            7. $explanationInstruction
            8. Return strictly valid JSON matching the requested schema.
            $referenceInstruction
        """.trimIndent()

        val schema = buildJsonObject {
            put("type", "OBJECT")
            put(
                "properties",
                buildJsonObject {
                    put(
                        "language",
                        buildJsonObject {
                            put("type", "STRING")
                            put("description", "Dominant language code: ar, en, or mixed")
                        }
                    )
                    put(
                        "questions",
                        buildJsonObject {
                            put("type", "ARRAY")
                            put(
                                "items",
                                buildJsonObject {
                                    put("type", "OBJECT")
                                    put(
                                        "properties",
                                        buildJsonObject {
                                            put(
                                                "number",
                                                buildJsonObject {
                                                    put("type", "INTEGER")
                                                    put("description", "Original question number")
                                                }
                                            )
                                            put(
                                                "answer",
                                                buildJsonObject {
                                                    put("type", "STRING")
                                                    put("description", "Concise final answer")
                                                }
                                            )
                                            put(
                                                "explanation",
                                                buildJsonObject {
                                                    put("type", "STRING")
                                                    put("description", "Short explanation or reason if unreadable")
                                                }
                                            )
                                            put(
                                                "readable",
                                                buildJsonObject {
                                                    put("type", "BOOLEAN")
                                                    put("description", "false if blurry/cropped/unreadable")
                                                }
                                            )
                                        }
                                    )
                                    put(
                                        "required",
                                        JsonArray(
                                            listOf(
                                                JsonPrimitive("number"),
                                                JsonPrimitive("answer"),
                                                JsonPrimitive("explanation"),
                                                JsonPrimitive("readable")
                                            )
                                        )
                                    )
                                }
                            )
                        }
                    )
                }
            )
            put(
                "required",
                JsonArray(listOf(JsonPrimitive("language"), JsonPrimitive("questions")))
            )
        }

        val payload: JsonObject = buildJsonObject {
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put(
                                "parts",
                                buildJsonArray {
                                    add(buildJsonObject { put("text", prompt) })
                                    // Attach enabled subject reference materials (PDF / Images / Text)
                                    activeReferences.forEach { ref ->
                                        val file = File(ref.localPath)
                                        if (file.exists()) {
                                            when {
                                                ref.mimeType.startsWith("text/") -> {
                                                    val snippet = runCatching {
                                                        file.readText(Charsets.UTF_8).take(16_000)
                                                    }.getOrNull()
                                                    if (!snippet.isNullOrBlank()) {
                                                        add(
                                                            buildJsonObject {
                                                                put(
                                                                    "text",
                                                                    "--- Reference [${ref.subject}] ${ref.name} ---\n$snippet"
                                                                )
                                                            }
                                                        )
                                                    }
                                                }
                                                ref.mimeType == "application/pdf" || ref.mimeType.startsWith("image/") -> {
                                                    val bytes = runCatching { file.readBytes() }.getOrNull()
                                                    if (bytes != null && bytes.isNotEmpty()) {
                                                        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                                                        add(
                                                            buildJsonObject {
                                                                put("text", "Reference file [${ref.subject}]: ${ref.name}")
                                                            }
                                                        )
                                                        add(
                                                            buildJsonObject {
                                                                put(
                                                                    "inline_data",
                                                                    buildJsonObject {
                                                                        put("mime_type", ref.mimeType)
                                                                        put("data", b64)
                                                                    }
                                                                )
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    add(
                                        buildJsonObject {
                                            put(
                                                "inline_data",
                                                buildJsonObject {
                                                    put("mime_type", "image/jpeg")
                                                    put("data", base64Image)
                                                }
                                            )
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("temperature", 0.1)
                    put("responseMimeType", "application/json")
                    put("responseSchema", schema)
                    val modelLower = settings.modelName.lowercase()
                    when {
                        modelLower.contains("2.5") -> {
                            put(
                                "thinkingConfig",
                                buildJsonObject { put("thinkingBudget", 0) }
                            )
                        }
                        modelLower.contains("3.") || modelLower.contains("4") || modelLower.contains("latest") -> {
                            put(
                                "thinkingConfig",
                                buildJsonObject { put("thinkingLevel", "low") }
                            )
                        }
                    }
                }
            )
        }
        return payload.toString()
    }

    private fun mapHttpError(code: Int, body: String): GeminiApiException {
        return when (code) {
            400 -> GeminiApiException(
                message = "Invalid request (HTTP 400). Check the model name in Settings.",
                statusCode = code,
                isRetryable = false
            )
            401, 403 -> GeminiApiException(
                message = "Invalid or unauthorized API key (HTTP $code). Verify your key in Settings.",
                statusCode = code,
                isRetryable = false
            )
            404 -> GeminiApiException(
                message = "Model not found (HTTP 404). Update the model name in Settings (e.g. gemini-2.5-flash-lite).",
                statusCode = code,
                isRetryable = false
            )
            429 -> GeminiApiException(
                message = "Gemini API rate limit reached (HTTP 429). Pausing briefly before retrying.",
                statusCode = code,
                isRetryable = true
            )
            in 500..599 -> GeminiApiException(
                message = "Gemini service temporarily unavailable (HTTP $code).",
                statusCode = code,
                isRetryable = true
            )
            else -> GeminiApiException(
                message = "API error (HTTP $code): ${body.take(120)}",
                statusCode = code,
                isRetryable = false
            )
        }
    }

    companion object {
        const val GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
