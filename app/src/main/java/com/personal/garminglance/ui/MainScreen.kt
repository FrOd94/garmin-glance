package com.personal.garminglance.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.R
import com.personal.garminglance.data.DashboardSnapshot
import com.personal.garminglance.data.EndpointDiagnostic
import com.personal.garminglance.widget.GarminGlanceWidgetReceiver

@Composable
fun MainScreen(
    snapshot: DashboardSnapshot,
    maskedKeyHint: String?,
    isTesting: Boolean,
    statusBanner: UiMessage?,
    onTestConnection: (String) -> Unit,
    onClearKey: () -> Unit,
) {
    val context = LocalContext.current
    var apiKeyInput by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showManualPinDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Header
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Garmin Glance",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
            )
            Text(
                text = "Direct connection to Garmin Connect Personal API • refreshes every 30 min",
                fontSize = 13.sp,
                color = AppColors.TextSecondary,
            )
        }

        // Expired / rejected key alert banner
        if (snapshot.needsNewKey && snapshot.hasKeyConfigured) {
            Surface(
                color = AppColors.Error.copy(alpha = 0.14f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "API key expired or rejected",
                        color = AppColors.Error,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = snapshot.errorMessage
                            ?: "Create a new Personal API key on Garmin Connect Web and paste it below.",
                        color = AppColors.TextPrimary.copy(alpha = 0.9f),
                        fontSize = 13.sp,
                    )
                }
            }
        }

        // 4-Metric Preview (mirrors the 4x2 home screen widget)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "WIDGET PREVIEW (4×2)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = AppColors.TextMuted,
                )
                Text(
                    text = snapshot.formattedLastUpdated(),
                    fontSize = 12.sp,
                    color = if (snapshot.isStale) AppColors.Warning else AppColors.TextSecondary,
                )
            }
            WidgetPreviewCard(
                snapshot = snapshot,
                onRefreshClick = {
                    if (!isTesting) {
                        onTestConnection(apiKeyInput)
                        apiKeyInput = ""
                    }
                },
            )
        }

        // API Key Setup Card
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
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
                        text = "Personal API Key",
                        fontSize = 16.sp,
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
                        text = "Paste your key from connect.garmin.com → Personal API Key. It is encrypted with Android Keystore and never leaves your phone except to talk to Garmin.",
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.Distance,
                        unfocusedBorderColor = AppColors.Border,
                        focusedTextColor = AppColors.TextPrimary,
                        unfocusedTextColor = AppColors.TextPrimary,
                        cursorColor = AppColors.Distance,
                        focusedContainerColor = AppColors.SurfaceElevated,
                        unfocusedContainerColor = AppColors.SurfaceElevated,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    onClick = {
                        onTestConnection(apiKeyInput)
                        apiKeyInput = ""
                    },
                    enabled = !isTesting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Distance,
                        contentColor = Color(0xFF04141F),
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF04141F),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Testing Garmin connection…", fontWeight = FontWeight.SemiBold)
                    } else {
                        Text(
                            text = if (apiKeyInput.isNotBlank()) "Save Key & Test Connection" else "Test Connection & Refresh",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                statusBanner?.let { banner ->
                    Text(
                        text = banner.text,
                        fontSize = 13.sp,
                        color = if (banner.isError) AppColors.Error else AppColors.Steps,
                    )
                }
            }
        }

        // Add Widget to Home Screen Button
        OutlinedButton(
            onClick = {
                val manager = AppWidgetManager.getInstance(context)
                val provider = ComponentName(context, GarminGlanceWidgetReceiver::class.java)
                if (manager.isRequestPinAppWidgetSupported) {
                    val requested = manager.requestPinAppWidget(provider, null, null)
                    if (!requested) showManualPinDialog = true
                } else {
                    showManualPinDialog = true
                }
            },
            border = BorderStroke(1.dp, AppColors.Steps.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Steps),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(
                text = "Add Widget to Home Screen",
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            )
        }

        // Collapsible Connection Diagnostics (strictly redacted — no keys or raw data)
        if (snapshot.diagnostics.isNotEmpty()) {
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
                            .clickable { showDiagnostics = !showDiagnostics },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Connection check details",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.TextPrimary,
                        )
                        Text(
                            text = if (showDiagnostics) "Hide" else "Show",
                            fontSize = 12.sp,
                            color = AppColors.Distance,
                        )
                    }

                    AnimatedVisibility(visible = showDiagnostics) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider(color = AppColors.Border)
                            snapshot.diagnostics.forEach { diag ->
                                DiagnosticRow(diag)
                            }
                            Text(
                                text = "API keys, bearer tokens, and raw health payloads are never logged or shown here.",
                                fontSize = 11.sp,
                                color = AppColors.TextMuted,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = AppColors.SurfaceElevated,
            title = { Text("Remove API key?", color = AppColors.TextPrimary) },
            text = {
                Text(
                    "This deletes your encrypted Garmin API key, cached token, and saved metrics from this phone.",
                    color = AppColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearKey()
                }) {
                    Text("Remove", color = AppColors.Error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = AppColors.TextPrimary)
                }
            },
        )
    }

    if (showManualPinDialog) {
        AlertDialog(
            onDismissRequest = { showManualPinDialog = false },
            containerColor = AppColors.SurfaceElevated,
            title = { Text("Add Widget Manually", color = AppColors.TextPrimary) },
            text = {
                Text(
                    "Touch and hold an empty spot on your Galaxy S24 Ultra home screen → tap Widgets → find Garmin Glance → drag Garmin Metrics (4×2) onto your screen.",
                    color = AppColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { showManualPinDialog = false }) {
                    Text("Got it", color = AppColors.Distance)
                }
            },
        )
    }
}

@Composable
private fun WidgetPreviewCard(
    snapshot: DashboardSnapshot,
    onRefreshClick: () -> Unit,
) {
    val dotColor = when {
        snapshot.needsNewKey || !snapshot.hasKeyConfigured -> AppColors.Error
        snapshot.isRefreshing -> AppColors.Distance
        snapshot.isStale -> AppColors.Warning
        snapshot.lastUpdatedEpochMillis != null -> AppColors.Steps
        else -> AppColors.TextMuted
    }

    val statusLabel = when {
        snapshot.isRefreshing -> "Updating…"
        !snapshot.hasKeyConfigured -> "Paste API key to connect"
        snapshot.needsNewKey -> "Key rejected • add a new key"
        snapshot.lastUpdatedEpochMillis == null -> "No data yet"
        else -> snapshot.formattedLastUpdated()
    }

    Surface(
        color = Color(0xFF0B0E14),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, Color(0xFF1C2333)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusLabel,
                    fontSize = 12.sp,
                    color = if (snapshot.needsNewKey) AppColors.Error else Color(0xFF9BA6B8),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1D2535))
                        .clickable(onClick = onRefreshClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_refresh),
                        contentDescription = "Refresh",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PreviewTile(
                    modifier = Modifier.weight(1f),
                    iconRes = R.drawable.ic_sleep,
                    label = "SLEEP",
                    value = snapshot.formattedSleepScore(),
                    unit = if (snapshot.sleepScore != null) "/100" else "",
                    subtitle = if (snapshot.sleepDurationSeconds != null) {
                        snapshot.formattedSleepDuration()
                    } else {
                        "No data"
                    },
                    accent = AppColors.Sleep,
                    isStale = snapshot.isStale,
                )
                PreviewTile(
                    modifier = Modifier.weight(1f),
                    iconRes = R.drawable.ic_distance,
                    label = "WEEK",
                    value = snapshot.formattedWeeklyDistanceKm(),
                    unit = if (snapshot.weeklyDistanceMeters != null) " km" else "",
                    subtitle = "Mon–Today",
                    accent = AppColors.Distance,
                    isStale = snapshot.isStale,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Steps tile with progress bar
                Surface(
                    color = Color(0xFF141A26),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_steps),
                                contentDescription = null,
                                tint = AppColors.Steps,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "STEPS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF8B96A8),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = snapshot.formattedSteps(),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (snapshot.isStale) Color(0xFFBFC8D6) else AppColors.TextPrimary,
                        )
                        Text(
                            text = snapshot.formattedStepGoal(),
                            fontSize = 11.sp,
                            color = Color(0xFF8B96A8),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { snapshot.stepProgress },
                            color = if (snapshot.isStale) AppColors.Warning else AppColors.Steps,
                            trackColor = Color(0xFF263042),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                    }
                }

                val bbAccent = when {
                    snapshot.bodyBatteryCurrent == null -> AppColors.TextMuted
                    snapshot.bodyBatteryCurrent >= 70 -> AppColors.Steps
                    snapshot.bodyBatteryCurrent >= 30 -> AppColors.BatteryMid
                    else -> AppColors.Error
                }
                PreviewTile(
                    modifier = Modifier.weight(1f),
                    iconRes = R.drawable.ic_battery,
                    label = "RECOVERY",
                    value = snapshot.formattedBodyBattery(),
                    unit = if (snapshot.bodyBatteryCurrent != null) "/100" else "",
                    subtitle = snapshot.formattedBodyBatterySubtitle(),
                    accent = bbAccent,
                    isStale = snapshot.isStale,
                )
            }
        }
    }
}

@Composable
private fun PreviewTile(
    modifier: Modifier,
    iconRes: Int,
    label: String,
    value: String,
    unit: String,
    subtitle: String,
    accent: Color,
    isStale: Boolean,
) {
    Surface(
        color = Color(0xFF141A26),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF8B96A8),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isStale) Color(0xFFBFC8D6) else AppColors.TextPrimary,
                )
                if (unit.isNotEmpty()) {
                    Text(
                        text = unit,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
            }
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = Color(0xFF8B96A8),
            )
        }
    }
}

@Composable
private fun DiagnosticRow(diag: EndpointDiagnostic) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(7.dp)
                .clip(CircleShape)
                .background(if (diag.ok) AppColors.Steps else AppColors.Error),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildString {
                    append(diag.name)
                    if (diag.statusCode != null) append(" (HTTP ${diag.statusCode})")
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = AppColors.TextPrimary,
            )
            Text(
                text = diag.detail,
                fontSize = 11.sp,
                color = AppColors.TextSecondary,
            )
        }
    }
}
