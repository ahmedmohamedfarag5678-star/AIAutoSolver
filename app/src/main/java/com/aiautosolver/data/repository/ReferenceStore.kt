package com.aiautosolver.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.aiautosolver.domain.model.ReferenceDocument
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Manages user-added subject reference materials (PDF, TXT/MD, Images)
 * stored privately inside app internal storage. No external storage permission required.
 */
class ReferenceStore(private val context: Context) {

    private val refDir: File by lazy {
        File(context.filesDir, "references").apply { mkdirs() }
    }

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class ReferenceDto(
        val id: String,
        val name: String,
        val subject: String,
        val mimeType: String,
        val localPath: String,
        val sizeBytes: Long,
        val enabled: Boolean
    )

    fun loadReferences(): List<ReferenceDocument> {
        val raw = prefs.getString(KEY_REFS, null) ?: return emptyList()
        return try {
            val dtos = json.decodeFromString<List<ReferenceDto>>(raw)
            dtos.filter { File(it.localPath).exists() }.map {
                ReferenceDocument(
                    id = it.id,
                    name = it.name,
                    subject = it.subject,
                    mimeType = it.mimeType,
                    localPath = it.localPath,
                    sizeBytes = it.sizeBytes,
                    enabled = it.enabled
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveReferences(list: List<ReferenceDocument>) {
        val dtos = list.map {
            ReferenceDto(
                id = it.id,
                name = it.name,
                subject = it.subject,
                mimeType = it.mimeType,
                localPath = it.localPath,
                sizeBytes = it.sizeBytes,
                enabled = it.enabled
            )
        }
        prefs.edit().putString(KEY_REFS, json.encodeToString(dtos)).apply()
    }

    fun addFromUri(uri: Uri, subject: String): Result<ReferenceDocument> {
        return try {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(uri) ?: "reference_${System.currentTimeMillis()}"
            val mimeType = resolver.getType(uri) ?: guessMimeType(displayName)

            val safeExt = extensionFor(displayName, mimeType)
            val id = UUID.randomUUID().toString()
            val targetFile = File(refDir, "$id.$safeExt")

            resolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return Result.failure(IllegalStateException("Could not open selected file."))

            val sizeBytes = targetFile.length()
            if (sizeBytes <= 0L) {
                targetFile.delete()
                return Result.failure(IllegalStateException("Selected file is empty."))
            }
            if (sizeBytes > MAX_SINGLE_FILE_BYTES) {
                targetFile.delete()
                return Result.failure(
                    IllegalStateException("File is too large (max 6 MB per file for fast solving).")
                )
            }

            val doc = ReferenceDocument(
                id = id,
                name = displayName,
                subject = subject.trim().ifBlank { "General" },
                mimeType = mimeType,
                localPath = targetFile.absolutePath,
                sizeBytes = sizeBytes,
                enabled = true
            )
            saveReferences(loadReferences() + doc)
            Result.success(doc)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun toggleEnabled(id: String): List<ReferenceDocument> {
        val updated = loadReferences().map {
            if (it.id == id) it.copy(enabled = !it.enabled) else it
        }
        saveReferences(updated)
        return updated
    }

    fun deleteReference(id: String): List<ReferenceDocument> {
        val current = loadReferences()
        val target = current.firstOrNull { it.id == id }
        if (target != null) {
            runCatching { File(target.localPath).delete() }
        }
        val remaining = current.filterNot { it.id == id }
        saveReferences(remaining)
        return remaining
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun guessMimeType(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".md") || lower.endsWith(".txt") || lower.endsWith(".csv") -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    private fun extensionFor(fileName: String, mimeType: String): String {
        val dot = fileName.lastIndexOf('.')
        if (dot in 1 until fileName.length - 1) {
            return fileName.substring(dot + 1).lowercase().take(6)
        }
        return when (mimeType) {
            "application/pdf" -> "pdf"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/jpeg" -> "jpg"
            else -> "txt"
        }
    }

    companion object {
        private const val PREFS_NAME = "ai_auto_solver_refs"
        private const val KEY_REFS = "reference_docs_json"
        private const val MAX_SINGLE_FILE_BYTES = 6L * 1024L * 1024L // 6 MB
    }
}
