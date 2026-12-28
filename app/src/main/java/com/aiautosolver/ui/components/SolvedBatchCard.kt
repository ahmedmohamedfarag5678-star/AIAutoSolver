package com.aiautosolver.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiautosolver.domain.model.SolvedBatch
import com.aiautosolver.domain.model.SolvedQuestion
import com.aiautosolver.ui.theme.SolverColors
import kotlinx.coroutines.delay

private fun containsArabic(text: String): Boolean {
    return text.any { ch ->
        ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF'
    }
}

@Composable
fun SolvedBatchCard(
    batch: SolvedBatch,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

    val isBatchRtl = batch.language.equals("ar", ignoreCase = true)
    val langBadge = when (batch.language.lowercase()) {
        "ar" -> "AR"
        "en" -> "EN"
        else -> "AR / EN"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SolverColors.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, SolverColors.Border)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(SolverColors.PrimaryDim),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SolverColors.Primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sheet #${batch.sheetNumber}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = SolverColors.SurfaceElevated,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = langBadge,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SolverColors.Primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${batch.questions.size} Q • ${"%.1f".format(batch.latencyMs / 1000f)}s",
                        style = MaterialTheme.typography.labelMedium
                    )
                    IconButton(
                        onClick = {
                            val text = batch.questions.joinToString("\n") { q ->
                                if (q.explanation.isNotBlank()) {
                                    "${q.number}) ${q.answer} — ${q.explanation}"
                                } else {
                                    "${q.number}) ${q.answer}"
                                }
                            }
                            clipboardManager.setText(AnnotatedString(text))
                            copied = true
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy all answers",
                            tint = if (copied) SolverColors.Success else SolverColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Numbered questions
            batch.questions.forEach { question ->
                QuestionAnswerRow(
                    question = question,
                    defaultRtl = isBatchRtl
                )
            }
        }
    }
}

@Composable
private fun QuestionAnswerRow(
    question: SolvedQuestion,
    defaultRtl: Boolean
) {
    val rowRtl = defaultRtl || containsArabic(question.answer) || containsArabic(question.explanation)
    val layoutDir = if (rowRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = if (question.readable) SolverColors.SurfaceElevated else SolverColors.WarningDim.copy(alpha = 0.55f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                1.dp,
                if (question.readable) SolverColors.Border.copy(alpha = 0.7f) else SolverColors.Warning.copy(alpha = 0.45f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Number pill
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (question.readable) SolverColors.Primary.copy(alpha = 0.18f)
                            else SolverColors.Warning.copy(alpha = 0.25f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = question.number.toString(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (question.readable) SolverColors.Primary else SolverColors.Warning
                    )
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (question.readable) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (question.readable) SolverColors.Success else SolverColors.Warning,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = question.answer,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (question.readable) SolverColors.TextPrimary else SolverColors.Warning
                        )
                    }
                    if (question.explanation.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = question.explanation,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}
