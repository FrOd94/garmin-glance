package com.personal.garminglance.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.garminglance.data.DashboardSnapshot
import com.personal.garminglance.data.GarminRepository
import com.personal.garminglance.widget.GarminGlanceWidget
import com.personal.garminglance.worker.GarminSyncWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UiMessage(
    val text: String,
    val isError: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GarminRepository(application)

    val snapshot: StateFlow<DashboardSnapshot> = repository.snapshotFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardSnapshot(hasKeyConfigured = repository.hasApiKey()),
    )

    private val _maskedKeyHint = MutableStateFlow(repository.getMaskedKeyHint())
    val maskedKeyHint: StateFlow<String?> = _maskedKeyHint.asStateFlow()

    private val _isTesting = MutableStateFlow(false)
    val isTesting: StateFlow<Boolean> = _isTesting.asStateFlow()

    private val _statusBanner = MutableStateFlow<UiMessage?>(null)
    val statusBanner: StateFlow<UiMessage?> = _statusBanner.asStateFlow()

    fun saveAndTestConnection(rawKeyInput: String) {
        viewModelScope.launch {
            val trimmed = rawKeyInput.trim()
            if (trimmed.isNotEmpty()) {
                runCatching { repository.saveApiKey(trimmed) }.onFailure {
                    _statusBanner.value = UiMessage("Could not save API key securely.", isError = true)
                    return@launch
                }
                _maskedKeyHint.value = repository.getMaskedKeyHint()
                GarminSyncWorker.schedulePeriodic(getApplication())
            } else if (!repository.hasApiKey()) {
                _statusBanner.value = UiMessage("Paste your Garmin Personal API key first.", isError = true)
                return@launch
            }

            _isTesting.value = true
            _statusBanner.value = null

            val updated = repository.refresh(markRefreshing = true)
            GarminGlanceWidget().updateAllSafe(getApplication())

            _isTesting.value = false
            _statusBanner.value = when {
                updated.needsNewKey -> UiMessage(
                    updated.errorMessage ?: "API key was rejected. Please generate and paste a new key.",
                    isError = true,
                )
                updated.errorMessage != null -> UiMessage(
                    updated.errorMessage + if (updated.hasAnyMetric) " Showing saved values." else "",
                    isError = true,
                )
                else -> UiMessage(
                    "Connected to Garmin! Metrics updated.",
                    isError = false,
                )
            }
        }
    }

    fun clearSavedKey() {
        viewModelScope.launch {
            repository.removeApiKey()
            _maskedKeyHint.value = null
            _statusBanner.value = UiMessage("API key removed from this device.", isError = false)
            GarminGlanceWidget().updateAllSafe(getApplication())
        }
    }
}
