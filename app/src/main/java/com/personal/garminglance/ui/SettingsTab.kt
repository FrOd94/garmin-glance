package com.personal.garminglance.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.personal.garminglance.R
import com.personal.garminglance.data.AlertSettings
import com.personal.garminglance.data.AppSettings
import com.personal.garminglance.data.DataSourceMode
import com.personal.garminglance.data.DataSourcePolicy
import com.personal.garminglance.data.DataSourceSettings
import com.personal.garminglance.data.EndpointDiagnostic
import com.personal.garminglance.data.RichHealthCache
import com.personal.garminglance.data.UnitSystem
import com.personal.garminglance.data.UpdateCheckResult
import com.personal.garminglance.data.UpdateChecker
import com.personal.garminglance.data.UserGoals
import com.personal.garminglance.bridge.ConnectIqBridge
import com.personal.garminglance.tile.GarminGlanceTileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsTab(
    settings: AppSettings,
    richHealth: RichHealthCache,
    maskedKeyHint: String?,
    isTesting: Boolean,
    statusBanner: UiMessage?,
    diagnostics: List<EndpointDiagnostic>,
    onTestConnection: (String) -> Unit,
    onClearKey: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSyncIntervalChange: (Int) -> Unit,
    onRequestHealthConnectPermissions: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onExportBackup: suspend () -> String = { "" },
    onImportBackup: suspend (String) -> Result<Int> = { Result.failure(IllegalStateException("Not configured")) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVersionName = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.0.2" }
            .getOrDefault("2.0.2")
    }
    var apiKeyInput by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showGoalsDialog by remember { mutableStateOf(false) }
    var showAlertsDialog by remember { mutableStateOf(false) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var showWhereDataDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var tileMsg by remember { mutableStateOf<String?>(null) }
    var backupMsg by remember { mutableStateOf<UiMessage?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val payload = onExportBackup()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open destination file.")
                }
            }.onSuccess {
                backupMsg = UiMessage("Backup saved (API keys excluded for security).")
            }.onFailure { err ->
                backupMsg = UiMessage("Export failed: ${err.message}", isError = true)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Could not read selected file.")
                }
                onImportBackup(raw).getOrThrow()
            }.onSuccess { count ->
                backupMsg = UiMessage("Restored settings and $count widget layout(s).")
            }.onFailure { err ->
                backupMsg = UiMessage("Import failed: ${err.message}", isError = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)

        // Preferences Section
        SectionHeader("PREFERENCES")
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                // Recent timeline window
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recent timeline", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                    Text("${settings.recentTimelineDays} days shown on Home & Health", fontSize = 12.sp, color = AppColors.TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppSettings.TIMELINE_OPTIONS.forEach { days ->
                            PillChip(
                                text = "$days days",
                                selected = settings.recentTimelineDays == days,
                                onClick = { onUpdateSettings { it.copy(recentTimelineDays = days) } },
                            )
                        }
                    }
                }
                RowDivider()
                // Units (Follows phone system / Metric / Imperial)
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Units", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                    Text(settings.unitSystem.label, fontSize = 12.sp, color = AppColors.TextMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        UnitSystem.entries.forEach { sys ->
                            PillChip(
                                text = when (sys) {
                                    UnitSystem.SYSTEM -> "Phone System"
                                    UnitSystem.METRIC -> "Metric"
                                    UnitSystem.IMPERIAL -> "Imperial"
                                },
                                selected = settings.unitSystem == sys,
                                onClick = { onUpdateSettings { it.copy(unitSystem = sys) } },
                            )
                        }
                    }
                }
                RowDivider()
                SettingsRow(
                    title = "Goals",
                    subtitle = "${settings.goals.dailyStepsGoal} steps • ${settings.goals.dailyFloorsGoal} floors • ${settings.goals.sleepDurationSecondsGoal / 3600}h sleep",
                    onClick = { showGoalsDialog = true },
                )
                RowDivider()
                SettingsRow(
                    title = "Add to Quick Settings",
                    subtitle = tileMsg ?: "Body Battery at a glance, tap to sync",
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val sbm = context.getSystemService(StatusBarManager::class.java)
                            sbm?.requestAddTileService(
                                ComponentName(context, GarminGlanceTileService::class.java),
                                "Body Battery",
                                android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_battery),
                                ContextCompat.getMainExecutor(context),
                            ) { result ->
                                tileMsg = when (result) {
                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Added to Quick Settings!"
                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Already added to Quick Settings"
                                    else -> "Drag \"Body Battery\" in Quick Settings edit panel"
                                }
                            }
                        } else {
                            tileMsg = "Open Quick Settings → Edit → drag \"Body Battery\""
                        }
                    },
                )
            }
        }

        // Data & Device Section
        SectionHeader("DATA & DEVICE")
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Device & sync (Garmin Personal API)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                if (maskedKeyHint != null) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Keystore saved: $maskedKeyHint", fontSize = 12.sp, color = AppColors.Steps)
                        Text(
                            text = "Remove",
                            fontSize = 12.sp,
                            color = AppColors.Error,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { showClearConfirm = true }.padding(6.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    placeholder = { Text(if (maskedKeyHint != null) "Paste new key to replace…" else "Paste Garmin Personal API key", color = AppColors.TextMuted) },
                    singleLine = true,
                    visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(onClick = { revealKey = !revealKey }) {
                            Text(if (revealKey) "Hide" else "Show", fontSize = 12.sp, color = AppColors.Distance)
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
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Distance, contentColor = Color(0xFF05131E)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF05131E), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Syncing…", fontWeight = FontWeight.Bold)
                    } else {
                        Text(if (maskedKeyHint != null && apiKeyInput.isBlank()) "Test Connection & Sync" else "Save Key & Test Connection", fontWeight = FontWeight.Bold)
                    }
                }
                if (maskedKeyHint != null && !settings.dataSources.effectiveApiEnabled()) {
                    Text(
                        text = "Personal API is currently off in Data Sources (${settings.dataSources.mode.label}). Tap here to enable it.",
                        color = AppColors.Warning,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showSourcesDialog = true }
                            .padding(vertical = 2.dp),
                    )
                }
                statusBanner?.let { banner ->
                    Text(
                        text = banner.text,
                        color = if (banner.isError) AppColors.Error else AppColors.Steps,
                        fontSize = 12.sp,
                    )
                }

                HorizontalDivider(color = AppColors.Border)
                Text("Background Sync Interval", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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

                HorizontalDivider(color = AppColors.Border)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Health Connect (Garmin only)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                        Text(
                            text = when {
                                !richHealth.healthConnectAvailable -> "Not available on this device"
                                richHealth.healthConnectGranted -> "Connected • reading Garmin Connect data"
                                else -> "Tap Allow to read sleep stages & workouts"
                            },
                            fontSize = 11.sp,
                            color = if (richHealth.healthConnectGranted) AppColors.Steps else AppColors.TextMuted,
                        )
                    }
                    OutlinedButton(
                        onClick = onRequestHealthConnectPermissions,
                        enabled = richHealth.healthConnectAvailable,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AppColors.Distance),
                    ) {
                        Text(if (richHealth.healthConnectGranted) "Review" else "Allow", color = AppColors.Distance, fontSize = 12.sp)
                    }
                }

                HorizontalDivider(color = AppColors.Border)
                val bridgeStatus by ConnectIqBridge.status.collectAsState()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Connect IQ Watch Bridge (fenix 8 47mm)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                        Text(
                            text = buildString {
                                append(bridgeStatus.connectedDeviceName ?: "Not connected")
                                bridgeStatus.lastMessage?.let { append(" • $it") }
                            },
                            fontSize = 11.sp,
                            color = if (bridgeStatus.appRegistered) AppColors.Steps else AppColors.TextMuted,
                        )
                    }
                    OutlinedButton(
                        onClick = { ConnectIqBridge.requestImmediateWatchSync(context) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AppColors.Distance),
                    ) {
                        Text("Sync", color = AppColors.Distance, fontSize = 12.sp)
                    }
                }
            }
        }

        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                SettingsRow(
                    title = "Watch data alerts",
                    subtitle = "Low battery, stale sync, recovery ready, morning brief",
                    onClick = {
                        onRequestNotificationPermission()
                        showAlertsDialog = true
                    },
                )
                RowDivider()
                SettingsRow(
                    title = "Data Sources",
                    subtitle = DataSourcePolicy.summarize(settings.dataSources),
                    onClick = { showSourcesDialog = true },
                )
                RowDivider()
                SettingsRow(
                    title = "Glance Bridge (Connect IQ Store)",
                    subtitle = "Install or update the companion watch app on 14 watch families",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://apps.garmin.com/apps/c0950781-31f0-4972-9c1e-d1230dbc55ce"))
                            )
                        }
                    },
                )
                RowDivider()
                SettingsRow(
                    title = "Backup & restore settings",
                    subtitle = "Export/import preferences & widget layouts (API key never exported)",
                    onClick = { exportLauncher.launch("garmin-glance-backup.json") },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("garmin-glance-backup.json") },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AppColors.Border),
                        modifier = Modifier.weight(1f),
                    ) { Text("Export JSON", fontSize = 12.sp, color = AppColors.TextPrimary) }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AppColors.Border),
                        modifier = Modifier.weight(1f),
                    ) { Text("Import JSON", fontSize = 12.sp, color = AppColors.Distance) }
                }
                backupMsg?.let { msg ->
                    Text(
                        text = msg.text,
                        color = if (msg.isError) AppColors.Error else AppColors.Steps,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                    )
                }
                RowDivider()
                SettingsRow(
                    title = "Check for app updates",
                    subtitle = when (val res = updateResult) {
                        null -> "Current version: v$currentVersionName • Checks GitHub Releases"
                        is UpdateCheckResult.UpToDate -> "Up to date (v${res.currentVersion})"
                        is UpdateCheckResult.UpdateAvailable -> "v${res.latestVersion} available — tap to open release"
                        is UpdateCheckResult.Error -> "Check failed: ${res.message}"
                    },
                    trailing = {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AppColors.Distance)
                        } else {
                            Text(
                                text = if (updateResult is UpdateCheckResult.UpdateAvailable) "Open" else "Check",
                                color = if (updateResult is UpdateCheckResult.UpdateAvailable) AppColors.Steps else AppColors.Distance,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    },
                    onClick = {
                        val avail = updateResult as? UpdateCheckResult.UpdateAvailable
                        if (avail != null) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(avail.releaseUrl))) }
                        } else if (!isCheckingUpdate) {
                            scope.launch {
                                isCheckingUpdate = true
                                updateResult = UpdateChecker.checkLatestRelease(currentVersionName)
                                isCheckingUpdate = false
                            }
                        }
                    },
                )
                RowDivider()
                SettingsRow(
                    title = "Battery optimization",
                    subtitle = "Set Garmin Glance to Unrestricted for reliable auto-sync",
                    onClick = {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        runCatching { context.startActivity(intent) }.onFailure {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                        }
                    },
                )
                RowDivider()
                SettingsRow(
                    title = "Where data comes from",
                    subtitle = "Live watch data vs synced cloud & Health Connect history",
                    onClick = { showWhereDataDialog = true },
                )
                RowDivider()
                SettingsRow(
                    title = "Privacy & permissions",
                    subtitle = "On-device encryption, notifications, and Android app settings",
                    onClick = { showPrivacyDialog = true },
                )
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
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { showDiagnostics = !showDiagnostics }.padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Connection & Field Diagnostics", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                    Text(if (showDiagnostics) "Hide" else "Show", fontSize = 12.sp, color = AppColors.Distance)
                }
                AnimatedVisibility(visible = showDiagnostics) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = AppColors.Border)
                        Spacer(modifier = Modifier.height(10.dp))
                        DiagnosticsList(diagnostics)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showGoalsDialog) {
        GoalsEditorDialog(
            initial = settings.goals,
            onDismiss = { showGoalsDialog = false },
            onSave = { g ->
                onUpdateSettings { it.copy(goals = g) }
                showGoalsDialog = false
            },
        )
    }

    if (showAlertsDialog) {
        AlertsEditorDialog(
            initial = settings.alerts,
            onDismiss = { showAlertsDialog = false },
            onSave = { a ->
                onUpdateSettings { it.copy(alerts = a) }
                showAlertsDialog = false
            },
        )
    }

    if (showSourcesDialog) {
        DataSourcesDialog(
            initial = settings.dataSources,
            onDismiss = { showSourcesDialog = false },
            onSave = { ds ->
                onUpdateSettings { it.copy(dataSources = ds) }
                showSourcesDialog = false
            },
        )
    }

    if (showWhereDataDialog) {
        AlertDialog(
            onDismissRequest = { showWhereDataDialog = false },
            containerColor = AppColors.Surface,
            title = { Text("Where data comes from", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("1. Watch Bridge (Connect IQ — Phase 2): Watch Battery, Recovery Time (hrs), Move Bar, Floors, Active Minutes, Respiration & intraday Stress/Body Battery curves.", color = AppColors.TextSecondary, fontSize = 12.sp)
                    Text("2. Garmin Personal API: Sleep Score & Stages, HRV, VO2 Max, Fitness Age, Stress, Body Battery, Steps, Weight, Nutrition, Women's Health & Activities.", color = AppColors.TextSecondary, fontSize = 12.sp)
                    Text("3. Health Connect (Garmin Connect only): Fallback/supplement for sleep stage timeline, workouts, steps, distance, calories, floors & HR.", color = AppColors.TextSecondary, fontSize = 12.sp)
                    Text("Note: Recovery/Readiness Score (0–100) is computed locally from these real Garmin signals.", color = AppColors.Distance, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showWhereDataDialog = false }) { Text("Close", color = AppColors.Distance) } },
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = AppColors.Surface,
            title = { Text("Privacy & permissions", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("All API keys and tokens stay encrypted on-device using Android Keystore (AES-256-GCM). Backups, analytics, and secret logging are disabled.", color = AppColors.TextSecondary, fontSize = 12.sp)
                    Text("Health Connect reads are strictly filtered to Garmin Connect origin packages.", color = AppColors.TextSecondary, fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    context.startActivity(intent)
                }) { Text("App Settings", color = AppColors.Distance) }
            },
            confirmButton = { TextButton(onClick = { showPrivacyDialog = false }) { Text("Close", color = AppColors.TextSecondary) } },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = AppColors.Surface,
            title = { Text("Remove API Key?", color = AppColors.TextPrimary) },
            text = { Text("Your encrypted Garmin API key and cached token will be removed from this device.", color = AppColors.TextSecondary) },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Cancel", color = AppColors.TextSecondary) } },
            confirmButton = { TextButton(onClick = { showClearConfirm = false; onClearKey() }) { Text("Remove", color = AppColors.Error) } },
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextMuted, letterSpacing = 0.9.sp)
}

@Composable
private fun RowDivider() {
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AppColors.Border.copy(alpha = 0.55f)))
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
            Text(subtitle, fontSize = 12.sp, color = AppColors.TextMuted)
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        } else {
            Text("›", color = AppColors.TextMuted, fontSize = 20.sp)
        }
    }
}

@Composable
private fun GoalsEditorDialog(initial: UserGoals, onDismiss: () -> Unit, onSave: (UserGoals) -> Unit) {
    var steps by remember { mutableStateOf(initial.dailyStepsGoal.toString()) }
    var distKm by remember { mutableStateOf((initial.dailyDistanceMetersGoal / 1000.0).toInt().toString()) }
    var kcal by remember { mutableStateOf(initial.dailyActiveCaloriesGoal.toInt().toString()) }
    var floors by remember { mutableStateOf(initial.dailyFloorsGoal.toString()) }
    var sleepHours by remember { mutableStateOf((initial.sleepDurationSecondsGoal / 3600L).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        title = { Text("Daily Goals", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GoalField("Steps goal", steps) { steps = it.filter(Char::isDigit) }
                GoalField("Distance goal (km)", distKm) { distKm = it.filter(Char::isDigit) }
                GoalField("Active calories goal", kcal) { kcal = it.filter(Char::isDigit) }
                GoalField("Floors goal", floors) { floors = it.filter(Char::isDigit) }
                GoalField("Sleep goal (hours)", sleepHours) { sleepHours = it.filter(Char::isDigit) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = AppColors.TextSecondary) } },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    initial.copy(
                        dailyStepsGoal = steps.toIntOrNull()?.coerceAtLeast(1000) ?: initial.dailyStepsGoal,
                        dailyDistanceMetersGoal = (distKm.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 8.0) * 1000.0,
                        dailyActiveCaloriesGoal = kcal.toDoubleOrNull()?.coerceAtLeast(50.0) ?: 500.0,
                        dailyFloorsGoal = floors.toIntOrNull()?.coerceAtLeast(1) ?: 10,
                        sleepDurationSecondsGoal = (sleepHours.toLongOrNull()?.coerceIn(4L, 12L) ?: 8L) * 3600L,
                    )
                )
            }) { Text("Save", color = AppColors.Distance, fontWeight = FontWeight.Bold) }
        },
    )
}

@Composable
private fun GoalField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = garminTextFieldColors(),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AlertsEditorDialog(initial: AlertSettings, onDismiss: () -> Unit, onSave: (AlertSettings) -> Unit) {
    var lowBatt by remember { mutableStateOf(initial.lowWatchBatteryEnabled) }
    var stale by remember { mutableStateOf(initial.staleSyncEnabled) }
    var recovery by remember { mutableStateOf(initial.recoveryReadyEnabled) }
    var brief by remember { mutableStateOf(initial.morningBriefEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        title = { Text("Watch Data Alerts", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ToggleRow("Low watch battery (<20%)", lowBatt) { lowBatt = it }
                ToggleRow("Stale sync reminder (>6h)", stale) { stale = it }
                ToggleRow("Recovery ready (≥80)", recovery) { recovery = it }
                ToggleRow("Daily morning brief (7:00+)", brief) { brief = it }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = AppColors.TextSecondary) } },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    initial.copy(
                        lowWatchBatteryEnabled = lowBatt,
                        staleSyncEnabled = stale,
                        recoveryReadyEnabled = recovery,
                        morningBriefEnabled = brief,
                    )
                )
            }) { Text("Save", color = AppColors.Distance, fontWeight = FontWeight.Bold) }
        },
    )
}

@Composable
private fun DataSourcesDialog(initial: DataSourceSettings, onDismiss: () -> Unit, onSave: (DataSourceSettings) -> Unit) {
    var mode by remember { mutableStateOf(initial.mode) }
    var api by remember { mutableStateOf(initial.personalApiEnabled) }
    var hc by remember { mutableStateOf(initial.healthConnectEnabled) }
    var watch by remember { mutableStateOf(initial.watchBridgeEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        title = { Text("Data Source Mode", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DataSourceMode.entries.forEach { m ->
                    Surface(
                        color = if (mode == m) AppColors.Distance.copy(alpha = 0.16f) else AppColors.SurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (mode == m) AppColors.Distance else AppColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val next = DataSourcePolicy.switchMode(
                                    DataSourceSettings(mode = mode, personalApiEnabled = api, healthConnectEnabled = hc, watchBridgeEnabled = watch),
                                    m,
                                )
                                mode = next.mode
                                api = next.personalApiEnabled
                                hc = next.healthConnectEnabled
                                watch = next.watchBridgeEnabled
                            },
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(m.label, color = if (mode == m) AppColors.Distance else AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(m.description, color = AppColors.TextMuted, fontSize = 11.sp)
                        }
                    }
                }
                if (mode == DataSourceMode.HYBRID) {
                    HorizontalDivider(color = AppColors.Border)
                    ToggleRow("Garmin Personal API", api) { api = it }
                    ToggleRow("Health Connect (Garmin only)", hc) { hc = it }
                    ToggleRow("Watch Bridge (Connect IQ)", watch) { watch = it }
                } else if (mode == DataSourceMode.WATCH_ONLY) {
                    HorizontalDivider(color = AppColors.Border)
                    ToggleRow("Supplement with Health Connect", hc) { hc = it }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = AppColors.TextSecondary) } },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    DataSourceSettings(
                        mode = mode,
                        personalApiEnabled = if (mode == DataSourceMode.API_ONLY) true else if (mode == DataSourceMode.WATCH_ONLY) false else api,
                        healthConnectEnabled = if (mode == DataSourceMode.API_ONLY) false else hc,
                        watchBridgeEnabled = if (mode == DataSourceMode.API_ONLY) false else if (mode == DataSourceMode.WATCH_ONLY) true else watch,
                    )
                )
            }) { Text("Save", color = AppColors.Distance, fontWeight = FontWeight.Bold) }
        },
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = AppColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
