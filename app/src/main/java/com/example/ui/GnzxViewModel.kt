package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.BuildHistoryRepository
import com.example.data.local.BuildRecordEntity
import com.example.data.local.ProtectorDatabase
import com.example.domain.model.EnvironmentChecks
import com.example.domain.model.LogLevel
import com.example.domain.model.ProcessingResult
import com.example.domain.model.ProtectionCategory
import com.example.domain.model.ProtectionConfig
import com.example.domain.model.SelectedApkInfo
import com.example.domain.model.TerminalLogEntry
import com.example.engine.ApkProtectorEngine
import com.example.engine.ApkSigner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MainUiState(
    val selectedApk: SelectedApkInfo? = null,
    val isInspecting: Boolean = false,
    val config: ProtectionConfig = ProtectionConfig(),
    val showTerminalSheet: Boolean = false,
    val isProcessing: Boolean = false,
    val logs: List<TerminalLogEntry> = emptyList(),
    val processingResult: ProcessingResult? = null,
    val errorMessage: String? = null,
    val showHistorySheet: Boolean = false,
    val showInfoDialog: Boolean = false,
    val inspectedHistoryRecord: BuildRecordEntity? = null,
    val signingCertFingerprint: String = "Loading...",
    val snackbarMessage: String? = null
)

class GnzxViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = ApkProtectorEngine(application.applicationContext)
    private val repository = BuildHistoryRepository(
        ProtectorDatabase.getInstance(application.applicationContext).buildHistoryDao()
    )

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val buildHistory: StateFlow<List<BuildRecordEntity>> = repository.allRecords
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val identity = ApkSigner.loadOrCreateSigningIdentity(getApplication())
            _uiState.update { it.copy(signingCertFingerprint = identity.fingerprintSha256) }
        }
    }

    fun onApkUriSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isInspecting = true, errorMessage = null) }
            engine.inspectApk(uri)
                .onSuccess { info ->
                    _uiState.update {
                        it.copy(
                            selectedApk = info,
                            isInspecting = false,
                            snackbarMessage = "Loaded ${info.fileName} (${ApkProtectorEngine.formatBytes(info.sizeBytes)})"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isInspecting = false,
                            snackbarMessage = err.message ?: "Failed to inspect selected APK"
                        )
                    }
                }
        }
    }

    fun updateEnvChecks(transform: (EnvironmentChecks) -> EnvironmentChecks) {
        _uiState.update { state ->
            state.copy(config = state.config.copy(envChecks = transform(state.config.envChecks)))
        }
    }

    fun selectOption(category: ProtectionCategory, optionId: String) {
        _uiState.update { state ->
            val cfg = state.config
            val updated = when (category) {
                ProtectionCategory.WALL_PROTECTION -> cfg.copy(selectedWallOptionId = optionId)
                ProtectionCategory.RESOURCES_CONFUSING -> cfg.copy(
                    selectedResourceOptionId = if (cfg.selectedResourceOptionId == optionId) null else optionId
                )
                ProtectionCategory.CONFIGURATION -> cfg.copy(
                    selectedConfigOptionId = if (cfg.selectedConfigOptionId == optionId) null else optionId
                )
                ProtectionCategory.ADVANCED_SETTINGS -> cfg.copy(
                    selectedAdvancedOptionId = if (cfg.selectedAdvancedOptionId == optionId) null else optionId
                )
                ProtectionCategory.ANTI_DECOMPILE_EXTREME -> cfg.copy(
                    selectedExtremeOptionId = if (cfg.selectedExtremeOptionId == optionId) null else optionId
                )
                ProtectionCategory.PERFORMANCE_BOOST -> cfg.copy(
                    selectedPerfOptionId = if (cfg.selectedPerfOptionId == optionId) null else optionId
                )
            }
            state.copy(config = updated)
        }
    }

    fun updateCustomToastText(text: String) {
        _uiState.update { state ->
            state.copy(config = state.config.copy(customToastText = text))
        }
    }

    fun startObfuscate() {
        val currentApk = _uiState.value.selectedApk
        if (currentApk == null) {
            _uiState.update {
                it.copy(snackbarMessage = "Please tap \"Select an File\" to choose an APK first.")
            }
            return
        }
        if (_uiState.value.isProcessing) return

        val configSnapshot = _uiState.value.config
        _uiState.update {
            it.copy(
                showTerminalSheet = true,
                isProcessing = true,
                logs = emptyList(),
                processingResult = null,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            val result = engine.processApk(currentApk, configSnapshot) { logEntry ->
                _uiState.update { state ->
                    state.copy(logs = state.logs + logEntry)
                }
            }

            result.onSuccess { res ->
                val transcript = _uiState.value.logs.joinToString("\n") {
                    "[${it.timestamp}] [${it.level.name}] ${it.message}"
                }
                repository.insertRecord(
                    BuildRecordEntity(
                        originalFileName = currentApk.fileName,
                        outputFileName = res.outputFileName,
                        outputFilePath = res.outputFilePath,
                        originalSizeBytes = res.originalSizeBytes,
                        protectedSizeBytes = res.protectedSizeBytes,
                        appliedOptionsSummary = res.appliedOptionsSummary,
                        dexChecksumsFixed = res.dexChecksumsFixed,
                        arscChunksPatched = res.arscChunksPatched,
                        zipalignEntries = res.zipalignEntries,
                        logTranscript = transcript
                    )
                )
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingResult = res
                    )
                }
            }.onFailure { err ->
                val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = err.message ?: "Processing failed",
                        logs = it.logs + TerminalLogEntry(
                            timestamp = ts,
                            level = LogLevel.ERROR,
                            message = "FATAL: ${err.message ?: "Unknown binary processing error"}"
                        )
                    )
                }
            }
        }
    }

    fun exportOutputToUri(sourcePath: String, targetUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val src = File(sourcePath)
                    require(src.exists()) { "Protected APK file no longer exists on disk" }
                    getApplication<Application>().contentResolver.openOutputStream(targetUri)?.use { os ->
                        src.inputStream().use { input -> input.copyTo(os) }
                    } ?: error("Unable to write to chosen destination")
                }
            }
            _uiState.update {
                it.copy(
                    snackbarMessage = result.fold(
                        onSuccess = { "Protected APK saved successfully!" },
                        onFailure = { err -> "Save failed: ${err.message}" }
                    )
                )
            }
        }
    }

    fun dismissTerminalSheet() {
        if (!_uiState.value.isProcessing) {
            _uiState.update { it.copy(showTerminalSheet = false) }
        }
    }

    fun setHistorySheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showHistorySheet = visible, inspectedHistoryRecord = null) }
    }

    fun setInfoDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showInfoDialog = visible) }
    }

    fun inspectHistoryRecord(record: BuildRecordEntity?) {
        _uiState.update { it.copy(inspectedHistoryRecord = record) }
    }

    fun deleteHistoryRecord(id: Long) {
        viewModelScope.launch {
            repository.deleteById(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearAll()
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
