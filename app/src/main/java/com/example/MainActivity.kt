package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.GnzxViewModel
import com.example.ui.MainWorkbenchScreen
import com.example.ui.components.BuildHistorySheet
import com.example.ui.components.EngineInfoDialog
import com.example.ui.components.TerminalLogSheet
import com.example.ui.theme.GnzxProtectorTheme
import java.io.File

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            GnzxProtectorTheme {
                val vm: GnzxViewModel = viewModel()
                val state by vm.uiState.collectAsStateWithLifecycle()
                val history by vm.buildHistory.collectAsStateWithLifecycle()

                var pendingExportSourcePath by remember { mutableStateOf<String?>(null) }

                val openApkLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        vm.onApkUriSelected(uri)
                    }
                }

                val createApkLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
                ) { destUri ->
                    val srcPath = pendingExportSourcePath
                    pendingExportSourcePath = null
                    if (destUri != null && srcPath != null) {
                        vm.exportOutputToUri(srcPath, destUri)
                    }
                }

                fun shareProtectedApk(filePath: String, fileName: String) {
                    val file = File(filePath)
                    if (!file.exists()) return
                    val contentUri = FileProvider.getUriForFile(
                        this,
                        "${packageName}.fileprovider",
                        file
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        putExtra(Intent.EXTRA_SUBJECT, fileName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "Share $fileName"))
                }

                MainWorkbenchScreen(
                    state = state,
                    onSelectApkClick = {
                        openApkLauncher.launch(
                            arrayOf(
                                "application/vnd.android.package-archive",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    },
                    onStartObfuscateClick = { vm.startObfuscate() },
                    onToggleEmulator = { checked ->
                        vm.updateEnvChecks { it.copy(checkEmulator = checked) }
                    },
                    onToggleRoot = { checked ->
                        vm.updateEnvChecks { it.copy(checkRoot = checked) }
                    },
                    onToggleXposed = { checked ->
                        vm.updateEnvChecks { it.copy(checkXposed = checked) }
                    },
                    onToggleVpn = { checked ->
                        vm.updateEnvChecks { it.copy(checkVpn = checked) }
                    },
                    onSelectOption = { category, optionId ->
                        vm.selectOption(category, optionId)
                    },
                    onCustomToastChange = { vm.updateCustomToastText(it) },
                    onOpenHistoryClick = { vm.setHistorySheetVisible(true) },
                    onOpenInfoClick = { vm.setInfoDialogVisible(true) },
                    onSnackbarDismissed = { vm.clearSnackbar() }
                )

                if (state.showTerminalSheet) {
                    TerminalLogSheet(
                        isProcessing = state.isProcessing,
                        logs = state.logs,
                        result = state.processingResult,
                        errorMessage = state.errorMessage,
                        onDismiss = { vm.dismissTerminalSheet() },
                        onSaveApk = { result ->
                            pendingExportSourcePath = result.outputFilePath
                            createApkLauncher.launch(result.outputFileName)
                        },
                        onShareApk = { result ->
                            shareProtectedApk(result.outputFilePath, result.outputFileName)
                        }
                    )
                }

                if (state.showHistorySheet) {
                    BuildHistorySheet(
                        records = history,
                        inspectedRecord = state.inspectedHistoryRecord,
                        onInspectRecord = { vm.inspectHistoryRecord(it) },
                        onSaveRecord = { record ->
                            pendingExportSourcePath = record.outputFilePath
                            createApkLauncher.launch(record.outputFileName)
                        },
                        onShareRecord = { record ->
                            shareProtectedApk(record.outputFilePath, record.outputFileName)
                        },
                        onDeleteRecord = { id -> vm.deleteHistoryRecord(id) },
                        onClearAll = { vm.clearHistory() },
                        onDismiss = { vm.setHistorySheetVisible(false) }
                    )
                }

                if (state.showInfoDialog) {
                    EngineInfoDialog(
                        certFingerprint = state.signingCertFingerprint,
                        onDismiss = { vm.setInfoDialogVisible(false) }
                    )
                }
            }
        }
    }
}
