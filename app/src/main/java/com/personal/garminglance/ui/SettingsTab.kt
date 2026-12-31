package com.personal.garminglance.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.R
import com.personal.garminglance.data.AppSettings
import com.personal.garminglance.data.EndpointDiagnostic
import com.personal.garminglance.data.UnitSystem

@Composable
fun SettingsTab(
    settings: AppSettings,
    maskedKeyHint: String?,
    isTesting: Boolean,
    statusBanner: UiMessage?,
    diagnostics: List<EndpointDiagnostic>,
    onTestConnection: (String) -> Unit,
    onClearKey: () -> Unit,
    onUnitSystemChange: (UnitSystem) -> Unit,
    onSyncIntervalChange: (Int) -> Unit,
) {
    var apiKeyInput by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(true) }
    var showClearConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Settings",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
            )
            Text(
                text = "API key, measurement units, sync interval, and redacted diagnostics.",
                fontSize = 12.sp,
                color = AppColors.TextSecondary,
            )
        }

        // API Key Card
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_key),
                        contentDescription = null,
                        tint = AppColors.Distance,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Garmin Personal API Key",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary,
                    )
                }

                if (maskedKeyHint != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Saved securely (Keystore): $maskedKeyHint",
                            fontSize = 12.sp,
                            color = AppColors.Steps,
                        )
                        Text(
                            text = "Remove",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.Error,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showClearConfirm = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                } else {
                    Text(
                        text = "Paste your key from connect.garmin.com → Personal API Key. Encrypted with Android Keystore (AES-256-GCM).",
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary,
                        lineHeight = 17.sp,
                    )
                }

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    placeholder = {
                        Text(
                            if (maskedKeyHint != null) "Paste a new key to replace…" else "Paste Garmin Personal API key",
                            color = AppColors.TextMuted,
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(onClick = { revealKey = !revealKey }) {
                            Text(
                                text = if (revealKey) "Hide" else "Show",
                                fontSize = 12.sp,
                                color = AppColors.Distance,
                            )
                        }
                    },
                    colors = garminTextFieldColors(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    onClick = {
                        val submitted = apiKeyInput
                        apiKeyInput = ""
                        onTestConnection(submitted)
                    },
                    enabled = !isTesting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Distance,
                        contentColor = Color(0xFF05131E),
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color(0xFF05131E),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Checking Garmin…", fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            text = if (maskedKeyHint != null && apiKeyInput.isBlank()) "Test Connection & Sync" else "Save Key & Test Connection",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                statusBanner?.let { banner ->
                    Surface(
                        color = (if (banner.isError) AppColors.Error else AppColors.Steps).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            (if (banner.isError) AppColors.Error else AppColors.Steps).copy(alpha = 0.45f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = banner.text,
                            color = if (banner.isError) AppColors.Error else AppColors.Steps,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }

        // Units Card
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Units", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UnitSystem.entries.forEach { system ->
                        val selected = settings.unitSystem == system
                        Surface(
                            color = if (selected) AppColors.Distance.copy(alpha = 0.18f) else AppColors.SurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) AppColors.Distance else AppColors.Border),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onUnitSystemChange(system) },
                        ) {
                            Text(
                                text = system.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) AppColors.Distance else AppColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }
        }

        // Sync interval Card
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Background Sync Interval", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                Text(
                    text = "Only calls endpoints needed by your active placed widgets (deduplicated to minimize API calls).",
                    fontSize = 11.sp,
                    color = AppColors.TextMuted,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppSettings.SYNC_INTERVAL_OPTIONS.forEach { (minutes, label) ->
                        PillChip(
                            text = label,
                            selected = settings.syncIntervalMinutes == minutes,
                            accent = AppColors.Steps,
                            onClick = { onSyncIntervalChange(minutes) },
                        )
                    }
                }
            }
        }

        // Redacted Diagnostics Card
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showDiagnostics = !showDiagnostics }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Connection & Field Diagnostics",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary,
                    )
                    Text(
                        text = if (showDiagnostics) "Hide" else "Show",
                        fontSize = 12.sp,
                        color = AppColors.Distance,
                    )
                }
                AnimatedVisibility(visible = showDiagnostics) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = AppColors.Border)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Shows HTTP status codes, matched field names, and top-level JSON keys only (never secrets or raw health values).",
                            fontSize = 11.sp,
                            color = AppColors.TextMuted,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        DiagnosticsList(diagnostics)
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = AppColors.Surface,
            title = { Text("Remove API Key?", color = AppColors.TextPrimary) },
            text = {
                Text(
                    "Your encrypted Garmin API key and cached token will be removed from this device.",
                    color = AppColors.TextSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = AppColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearKey()
                    }
                ) {
                    Text("Remove", color = AppColors.Error)
                }
            },
        )
    }
}
