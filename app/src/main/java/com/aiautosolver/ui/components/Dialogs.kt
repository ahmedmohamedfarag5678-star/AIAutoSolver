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
    var proxyUrl by remember(initialSettings) { mutableStateOf(initialSettings.proxyUrl) }
    var modelName by remember(initialSettings) { mutableStateOf(initialSettings.modelName) }
    var cooldownSec by remember(initialSettings) { mutableFloatStateOf(initialSettings.cooldownSeconds.toFloat()) }
    var dailyLimit by remember(initialSettings) { mutableFloatStateOf(initialSettings.dailyLimit.toFloat()) }
    var includeExplanations by remember(initialSettings) { mutableStateOf(initialSettings.includeExplanations) }
    var preferredLanguage by remember(initialSettings) { mutableStateOf(initialSettings.preferredLanguage) }

    val modelPresets = listOf(
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash",
        "gemini-2.0-flash"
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
                            proxyUrl = proxyUrl.trim(),
                            modelName = modelName.trim().ifBlank { "gemini-2.5-flash-lite" },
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
