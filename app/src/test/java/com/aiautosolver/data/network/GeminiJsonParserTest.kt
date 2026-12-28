package com.aiautosolver.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiJsonParserTest {

    @Test
    fun parseEnvelope_validArabicAndEnglishQuestions() {
        val rawEnvelope = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "text": "{\"language\":\"ar\",\"questions\":[{\"number\":2,\"answer\":\"ج) مفعول به\",\"explanation\":\"لأنه وقع عليه فعل الفاعل\",\"readable\":true},{\"number\":1,\"answer\":\"أ) مبتدأ مرفوع\",\"explanation\":\"بدأ به الكلام في الجملة الاسمية\",\"readable\":true}]}"
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = GeminiJsonParser.parseEnvelope(rawEnvelope)
        assertEquals("ar", result.language)
        assertEquals(2, result.questions.size)
        // Sorted by original question number
        assertEquals(1, result.questions[0].number)
        assertEquals("أ) مبتدأ مرفوع", result.questions[0].answer)
        assertEquals(2, result.questions[1].number)
        assertTrue(result.questions[0].readable)
    }

    @Test
    fun parseSolvePayload_handlesMarkdownFencesAndUnreadableQuestion() {
        val fenced = """
            ```json
            {
              "language": "en",
              "questions": [
                {
                  "number": 1,
                  "answer": "B",
                  "explanation": "2x + 4 = 10 implies x = 3.",
                  "readable": true
                },
                {
                  "number": 2,
                  "answer": "",
                  "explanation": "Question is cropped at the bottom margin.",
                  "readable": false
                }
              ]
            }
            ```
        """.trimIndent()

        val result = GeminiJsonParser.parseSolvePayload(fenced)
        assertEquals(2, result.questions.size)
        assertEquals("B", result.questions[0].answer)
        assertFalse(result.questions[1].readable)
        assertEquals("Unreadable", result.questions[1].answer)
    }
}
