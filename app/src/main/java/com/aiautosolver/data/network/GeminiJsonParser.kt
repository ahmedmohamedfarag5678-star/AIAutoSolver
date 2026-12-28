package com.aiautosolver.data.network

import com.aiautosolver.domain.model.SolveResponse
import com.aiautosolver.domain.model.SolvedQuestion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses structured JSON responses from the Gemini REST API (or compatible proxy).
 */
object GeminiJsonParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * Extracts the model's text payload from a raw Gemini generateContent JSON envelope
     * and parses it into a strongly typed [SolveResponse].
     */
    fun parseEnvelope(rawBody: String): SolveResponse {
        val root = json.parseToJsonElement(rawBody).jsonObject

        // Support proxy returning SolveResponse directly (without Gemini candidates envelope)
        if (root.containsKey("questions") && !root.containsKey("candidates")) {
            return parseSolvePayload(rawBody)
        }

        val candidates = root["candidates"]?.jsonArray
            ?: throw IllegalArgumentException("AI response did not include any candidates.")
        if (candidates.isEmpty()) {
            throw IllegalArgumentException("AI returned no answer candidates (possibly blocked or blank image).")
        }

        val parts = candidates[0].jsonObject["content"]?.jsonObject?.get("parts")?.jsonArray
            ?: throw IllegalArgumentException("AI candidate was missing text content.")

        val text = parts
            .mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }
            .joinToString("\n")
            .trim()

        if (text.isBlank()) {
            throw IllegalArgumentException("AI returned an empty response.")
        }

        return parseSolvePayload(text)
    }

    /**
     * Parses the structured JSON object matching:
     * { "language": "ar|en|mixed", "questions": [ { "number": 1, "answer": "B", "explanation": "...", "readable": true } ] }
     */
    fun parseSolvePayload(rawPayload: String): SolveResponse {
        val cleaned = stripMarkdownCodeFences(rawPayload).trim()
        val parsed = json.decodeFromString<SolveResponse>(cleaned)
        val normalizedQuestions = parsed.questions
            .sortedBy { it.number }
            .map { q -> normalizeQuestion(q) }
        return parsed.copy(questions = normalizedQuestions)
    }

    private fun normalizeQuestion(q: SolvedQuestion): SolvedQuestion {
        val safeAnswer = if (!q.readable && q.answer.isBlank()) {
            "Unreadable"
        } else {
            q.answer.trim()
        }
        return q.copy(
            answer = safeAnswer,
            explanation = q.explanation.trim()
        )
    }

    private fun stripMarkdownCodeFences(input: String): String {
        val trimmed = input.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline == -1) return trimmed
        val withoutStart = trimmed.substring(firstNewline + 1)
        val endFence = withoutStart.lastIndexOf("```")
        return if (endFence >= 0) withoutStart.substring(0, endFence) else withoutStart
    }
}
