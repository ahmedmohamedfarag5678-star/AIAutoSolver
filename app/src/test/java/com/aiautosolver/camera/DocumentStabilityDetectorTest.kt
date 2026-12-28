package com.aiautosolver.camera

import com.aiautosolver.domain.model.DetectionPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentStabilityDetectorTest {

    private fun createBlankFrame(width: Int, height: Int, value: Int = 200): ByteArray {
        return ByteArray(width * height) { value.toByte() }
    }

    /**
     * Generates a synthetic bright worksheet with high-contrast dark text-like bars.
     */
    private fun createQuestionSheetFrame(
        width: Int,
        height: Int,
        seedOffset: Int = 0
    ): ByteArray {
        val data = ByteArray(width * height) { 235.toByte() }
        for (y in 20 until height - 20) {
            val rowBand = ((y + seedOffset) / 14) % 2
            if (rowBand == 0) {
                for (x in 18 until width - 18) {
                    val stroke = ((x * 7 + y * 3 + seedOffset * 13) % 11) < 5
                    if (stroke) {
                        data[y * width + x] = 25.toByte()
                    }
                }
            }
        }
        return data
    }

    @Test
    fun blankFrame_staysSearchingAndNeverCaptures() {
        val detector = DocumentStabilityDetector(stabilityDurationMs = 500L)
        val blank = createBlankFrame(160, 120)

        val r1 = detector.analyzeFrame(blank, 160, 120, timestampMs = 1000L)
        val r2 = detector.analyzeFrame(blank, 160, 120, timestampMs = 2000L)

        assertEquals(DetectionPhase.SEARCHING, r1.phase)
        assertEquals(DetectionPhase.SEARCHING, r2.phase)
        assertFalse(r1.shouldCapture)
        assertFalse(r2.shouldCapture)
    }

    @Test
    fun stableQuestionSheet_triggersSingleCaptureAndSkipsDuplicates() {
        val detector = DocumentStabilityDetector(
            stabilityDurationMs = 600L,
            motionThreshold = 0.045f,
            duplicateMaxDistance = 8,
            newSheetMinDistance = 12
        )
        val sheet = createQuestionSheetFrame(160, 120, seedOffset = 0)

        // Frame 1: first seen (motion delta = 1f)
        val r1 = detector.analyzeFrame(sheet, 160, 120, timestampMs = 1000L)
        assertFalse(r1.shouldCapture)
        assertEquals(DetectionPhase.DOCUMENT_DETECTED, r1.phase)

        // Frame 2: starts stabilizing timer
        val r2 = detector.analyzeFrame(sheet, 160, 120, timestampMs = 1200L)
        assertFalse(r2.shouldCapture)
        assertEquals(DetectionPhase.STABILIZING, r2.phase)

        // Frame 3: held steady past 600ms -> triggers automatic capture
        val r3 = detector.analyzeFrame(sheet, 160, 120, timestampMs = 1900L)
        assertTrue(r3.shouldCapture)
        assertEquals(DetectionPhase.CAPTURING, r3.phase)

        // Mark solved -> subsequent identical frame must NOT capture again
        detector.markSolved(r3.dHash)
        val r4 = detector.analyzeFrame(sheet, 160, 120, timestampMs = 2500L)
        assertFalse(r4.shouldCapture)
        assertEquals(DetectionPhase.WAITING_FOR_NEW_SHEET, r4.phase)
    }

    @Test
    fun failedCapture_allowsAutomaticRetry() {
        val detector = DocumentStabilityDetector(stabilityDurationMs = 400L)
        val sheet = createQuestionSheetFrame(160, 120, seedOffset = 0)

        detector.analyzeFrame(sheet, 160, 120, timestampMs = 1000L)
        detector.analyzeFrame(sheet, 160, 120, timestampMs = 1200L)
        val capture = detector.analyzeFrame(sheet, 160, 120, timestampMs = 1700L)
        assertTrue(capture.shouldCapture)

        // Simulate API failure
        detector.markFailed(capture.dHash)

        detector.analyzeFrame(sheet, 160, 120, timestampMs = 2000L)
        val retry = detector.analyzeFrame(sheet, 160, 120, timestampMs = 2600L)
        assertTrue(retry.shouldCapture)
    }
}
