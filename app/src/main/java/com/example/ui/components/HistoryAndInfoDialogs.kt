package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BuildRecordEntity
import com.example.engine.ApkProtectorEngine
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardSurface
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MutedLabelGray
import com.example.ui.theme.PrimaryIndigo
import com.example.ui.theme.TerminalBg
import com.example.ui.theme.TerminalSuccess
import com.example.ui.theme.VipBadgeRed
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildHistorySheet(
    records: List<BuildRecordEntity>,
    inspectedRecord: BuildRecordEntity?,
    onInspectRecord: (BuildRecordEntity?) -> Unit,
    onSaveRecord: (BuildRecordEntity) -> Unit,
    onShareRecord: (BuildRecordEntity) -> Unit,
    onDeleteRecord: (Long) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dateFormat = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.US) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = PrimaryIndigo
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Protection History (${records.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (records.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("clear_history_button")
                    ) {
                        Text("Clear All", color = VipBadgeRed)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (records.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MutedLabelGray.copy(alpha = 0.5f),
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "No protected APKs yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Select an APK file and run Start Obfuscate to archive builds here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedLabelGray
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(records, key = { it.id }) { record ->
                        val fileExists = File(record.outputFilePath).exists()
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8F9FC)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = record.outputFileName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = dateFormat.format(Date(record.timestampMillis)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MutedLabelGray
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${ApkProtectorEngine.formatBytes(record.originalSizeBytes)} -> " +
                                        "${ApkProtectorEngine.formatBytes(record.protectedSizeBytes)}  •  " +
                                        "DEX: ${record.dexChecksumsFixed}  •  ARSC: ${record.arscChunksPatched}",
                                    fontFamily = JetBrainsMono,
                                    fontSize = 11.sp,
                                    color = PrimaryIndigo
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = record.appliedOptionsSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MutedLabelGray,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { onInspectRecord(record) }) {
                                        Icon(
                                            imageVector = Icons.Filled.Terminal,
                                            contentDescription = "View log transcript",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (fileExists) {
                                        IconButton(onClick = { onSaveRecord(record) }) {
                                            Icon(
                                                imageVector = Icons.Filled.Download,
                                                contentDescription = "Save protected APK",
                                                tint = PrimaryIndigo
                                            )
                                        }
                                        IconButton(onClick = { onShareRecord(record) }) {
                                            Icon(
                                                imageVector = Icons.Filled.Share,
                                                contentDescription = "Share protected APK",
                                                tint = PrimaryIndigo
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteRecord(record.id) }) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete history entry",
                                            tint = VipBadgeRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (inspectedRecord != null) {
        AlertDialog(
            onDismissRequest = { onInspectRecord(null) },
            title = { Text(inspectedRecord.outputFileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(TerminalBg)
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = inspectedRecord.logTranscript,
                        fontFamily = JetBrainsMono,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = TerminalSuccess
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onInspectRecord(null) }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
fun EngineInfoDialog(
    certFingerprint: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Surface(
                color = PrimaryIndigo.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = PrimaryIndigo,
                    modifier = Modifier.padding(10.dp)
                )
            }
        },
        title = {
            Text(
                text = "GNZX VIP PROTECTOR",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "On-device APK binary hardening and ART optimization engine:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "• resources.arsc RES_TABLE_TYPE padding & key StringPool stripping\n" +
                        "• Fake ZIP Encryption Flag (Bit 0x0001) header poisoning\n" +
                        "• classes*.dex unreachable trap injection & Adler-32 / SHA-1 repair\n" +
                        "• ART Baseline Profile (assets/dexopt/baseline.prof) injection\n" +
                        "• STORED 4-byte / 4096-byte Zipalign & RSA-2048 v2 signing",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedLabelGray
                )
                Surface(
                    color = Color(0xFFF3F4F8),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Signing Certificate (SHA-256)",
                            style = MaterialTheme.typography.labelSmall,
                            color = PrimaryIndigo
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = certFingerprint,
                            fontFamily = JetBrainsMono,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("info_dialog_close_button")
            ) {
                Text("OK", fontWeight = FontWeight.Bold)
            }
        }
    )
}
