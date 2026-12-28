package com.aiautosolver.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiautosolver.domain.model.AppSettings
import com.aiautosolver.domain.model.PreferredLanguage
import com.aiautosolver.domain.model.ReferenceDocument
import com.aiautosolver.ui.theme.SolverColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    initialSettings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit
) {
    var apiKey by remember(initialSettings) { mutableStateOf(initialSettings.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var backupApiKey by remember(initialSettings) { mutableStateOf(initialSettings.backupApiKey) }
    var backupModelName by remember(initialSettings) { mutableStateOf(initialSettings.backupModelName) }
    var proxyUrl by remember(initialSettings) { mutableStateOf(initialSettings.proxyUrl) }
    var modelName by remember(initialSettings) { mutableStateOf(initialSettings.modelName) }
    var cooldownSec by remember(initialSettings) { mutableFloatStateOf(initialSettings.cooldownSeconds.toFloat()) }
    var dailyLimit by remember(initialSettings) { mutableFloatStateOf(initialSettings.dailyLimit.toFloat()) }
    var includeExplanations by remember(initialSettings) { mutableStateOf(initialSettings.includeExplanations) }
    var preferredLanguage by remember(initialSettings) { mutableStateOf(initialSettings.preferredLanguage) }

    val modelPresets = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-flash-latest"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SolverColors.Surface,
        title = {
            Text(
                text = "Gemini API & Scan Settings",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = SolverColors.PrimaryDim.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "Your key is stored encrypted on this device using Android Keystore and never hardcoded in the APK. For public distribution, use an HTTPS backend proxy URL instead.",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = SolverColors.TextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Gemini API Key (AI Studio)") },
                    placeholder = { Text("AIza...") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showKey) "Hide key" else "Show key"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = backupApiKey,
                    onValueChange = { backupApiKey = it },
                    label = { Text("Backup Gemini API Key (Optional)") },
                    placeholder = { Text("AIza... (used if primary hits limit)") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = backupModelName,
                    onValueChange = { backupModelName = it },
                    label = { Text("Backup Model Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = proxyUrl,
                    onValueChange = { proxyUrl = it },
                    label = { Text("Optional HTTPS Backend Proxy URL") },
                    placeholder = { Text("https://your-proxy.example.com/solve") },
                    singleLine = true,
                    supportingText = {
                        Text("If set, requests go through your proxy and the device needs no API key.")
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("Model Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    modelPresets.forEach { preset ->
                        FilterChip(
                            selected = modelName.trim() == preset,
                            onClick = { modelName = preset },
                            label = { Text(preset, fontSize = 11.sp) }
                        )
                    }
                }

                Text(
                    text = "Answer Language",
                    fontWeight = FontWeight.SemiBold,
                    color = SolverColors.TextPrimary,
                    fontSize = 13.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PreferredLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = preferredLanguage == lang,
                            onClick = { preferredLanguage = lang },
                            label = { Text(lang.displayName, fontSize = 11.5.sp) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Include short explanations",
                        color = SolverColors.TextPrimary,
                        fontSize = 13.5.sp
                    )
                    Switch(
                        checked = includeExplanations,
                        onCheckedChange = { includeExplanations = it }
                    )
                }

                Column {
                    Text(
                        text = "Cooldown between API calls: ${cooldownSec.toInt()}s",
                        color = SolverColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
                    Slider(
                        value = cooldownSec,
                        onValueChange = { cooldownSec = it },
                        valueRange = 2f..20f,
                        steps = 17
                    )
                }

                Column {
                    Text(
                        text = "Daily request limit: ${dailyLimit.toInt()} / day",
                        color = SolverColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
                    Slider(
                        value = dailyLimit,
                        onValueChange = { dailyLimit = it },
                        valueRange = 10f..200f,
                        steps = 18
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = SolverColors.Primary),
                onClick = {
                    onSave(
                        initialSettings.copy(
                            apiKey = apiKey.trim(),
                            backupApiKey = backupApiKey.trim(),
                            backupModelName = backupModelName.trim().ifBlank { "gemini-3.5-flash-lite" },
                            proxyUrl = proxyUrl.trim(),
                            modelName = modelName.trim().ifBlank { "gemini-3.8-flash" },
                            cooldownSeconds = cooldownSec.toInt(),
                            dailyLimit = dailyLimit.toInt(),
                            includeExplanations = includeExplanations,
                            preferredLanguage = preferredLanguage
                        )
                    )
                }
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun PrivacyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SolverColors.Surface,
        title = {
            Text(
                text = "Privacy & Data Notice",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "• Camera frames are analyzed locally in memory to detect stability and document changes.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "• Only a single resized JPEG snapshot (max 1280px) is sent over HTTPS when a new stable question sheet is detected.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "• No video is recorded and no images are permanently stored on your device.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "• On the Gemini API Free Tier, Google may use submitted images/prompts to improve its products. Switching to a paid billing tier in Google AI Studio disables product-improvement data usage.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "• Your API key is encrypted locally via Android Keystore (AES-256-GCM). For multi-user deployments, configure an HTTPS backend proxy.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Got it")
            }
        }
    )
}

@Composable
fun ReferencesDialog(
    references: List<ReferenceDocument>,
    onPickFile: (subject: String) -> Unit,
    onToggleReference: (String) -> Unit,
    onDeleteReference: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var subjectName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SolverColors.Surface,
        title = {
            Text(
                text = "Subject Reference Files",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Attach PDF, TXT, or summary photos (max 6 MB each) for a subject. Active references are sent with each scan to improve accuracy and help infer blurry or partial questions.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = SolverColors.TextSecondary
                )

                OutlinedTextField(
                    value = subjectName,
                    onValueChange = { subjectName = it },
                    label = { Text("Subject Name (e.g. نحو، فيزياء، Math)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onPickFile(subjectName.trim().ifBlank { "General" }) },
                    colors = ButtonDefaults.buttonColors(containerColor = SolverColors.Primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null
                    )
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text("Add PDF / TXT / Image", fontWeight = FontWeight.Bold)
                }

                if (references.isEmpty()) {
                    Text(
                        text = "No reference files added yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                } else {
                    references.forEach { doc ->
                        Surface(
                            color = SolverColors.SurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (doc.enabled) SolverColors.Primary else SolverColors.TextMuted
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = doc.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SolverColors.TextPrimary,
                                        maxLines = 1
                                    )
                                    val sizeKb = (doc.sizeBytes / 1024L).coerceAtLeast(1L)
                                    Text(
                                        text = "${doc.subject} • ${sizeKb} KB",
                                        fontSize = 11.sp,
                                        color = SolverColors.TextSecondary
                                    )
                                }
                                Switch(
                                    checked = doc.enabled,
                                    onCheckedChange = { onToggleReference(doc.id) }
                                )
                                IconButton(onClick = { onDeleteReference(doc.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete reference",
                                        tint = SolverColors.Error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}
