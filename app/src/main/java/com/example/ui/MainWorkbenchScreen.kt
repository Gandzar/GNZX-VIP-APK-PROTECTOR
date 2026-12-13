package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.ProtectionCatalog
import com.example.domain.model.ProtectionCategory
import com.example.domain.model.ProtectionOption
import com.example.engine.ApkProtectorEngine
import com.example.ui.theme.AppBackground
import com.example.ui.theme.CardSurface
import com.example.ui.theme.DividerGray
import com.example.ui.theme.HeaderDark
import com.example.ui.theme.HeaderOnDark
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MutedLabelGray
import com.example.ui.theme.PrimaryIndigo
import com.example.ui.theme.SecondaryBorder
import com.example.ui.theme.SecondarySurface
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SectionHeaderText
import com.example.ui.theme.VipBadgeRed
import com.example.ui.theme.VipBadgeText

@Composable
fun MainWorkbenchScreen(
    state: MainUiState,
    onSelectApkClick: () -> Unit,
    onStartObfuscateClick: () -> Unit,
    onToggleEmulator: (Boolean) -> Unit,
    onToggleRoot: (Boolean) -> Unit,
    onToggleXposed: (Boolean) -> Unit,
    onToggleVpn: (Boolean) -> Unit,
    onSelectOption: (ProtectionCategory, String) -> Unit,
    onCustomToastChange: (String) -> Unit,
    onOpenHistoryClick: () -> Unit,
    onOpenInfoClick: () -> Unit,
    onSnackbarDismissed: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onSnackbarDismissed()
        }
    }

    Scaffold(
        containerColor = AppBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            // Precision dark #2B2D30 App Bar matching specification
            Surface(
                color = HeaderDark,
                shadowElevation = 3.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .height(58.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = HeaderOnDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenHistoryClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("history_icon_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FileCopy,
                                contentDescription = stringResource(R.string.cd_history),
                                tint = HeaderOnDark
                            )
                        }
                        IconButton(
                            onClick = onOpenInfoClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("info_icon_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(R.string.cd_info),
                                tint = HeaderOnDark
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                // Top Control Panel
                item(key = "top_control_panel") {
                    TopControlPanel(
                        state = state,
                        onSelectApkClick = onSelectApkClick,
                        onStartObfuscateClick = onStartObfuscateClick,
                        onToggleEmulator = onToggleEmulator,
                        onToggleRoot = onToggleRoot,
                        onToggleXposed = onToggleXposed,
                        onToggleVpn = onToggleVpn
                    )
                }

                // Scrollable Radio Option Categories
                ProtectionCategory.entries.forEach { category ->
                    val options = ProtectionCatalog.byCategory[category].orEmpty()
                    val selectedId = state.config.selectedOptionFor(category)

                    item(key = "header_${category.name}") {
                        CategoryHeader(title = category.title)
                    }

                    items(
                        items = options,
                        key = { it.id }
                    ) { option ->
                        val isSelected = option.id == selectedId
                        ProtectionRadioRow(
                            option = option,
                            selected = isSelected,
                            onClick = { onSelectOption(category, option.id) }
                        )

                        if (option.id == "cfg_toast") {
                            AnimatedVisibility(visible = isSelected) {
                                OutlinedTextField(
                                    value = state.config.customToastText,
                                    onValueChange = onCustomToastChange,
                                    label = { Text("Custom Toast Message") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 6.dp)
                                        .testTag("custom_toast_input")
                                )
                            }
                        }
                    }
                }

                item(key = "bottom_inset_spacer") {
                    Spacer(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    )
                }
            }
        }
    }
}

@Composable
private fun TopControlPanel(
    state: MainUiState,
    onSelectApkClick: () -> Unit,
    onStartObfuscateClick: () -> Unit,
    onToggleEmulator: (Boolean) -> Unit,
    onToggleRoot: (Boolean) -> Unit,
    onToggleXposed: (Boolean) -> Unit,
    onToggleVpn: (Boolean) -> Unit
) {
    Surface(
        color = CardSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // Underlined italic label ("Select an Apk" -> file name + size)
            val apk = state.selectedApk
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (apk == null) {
                        stringResource(R.string.select_an_apk)
                    } else {
                        "${apk.fileName} (${ApkProtectorEngine.formatBytes(apk.sizeBytes)})"
                    },
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontStyle = FontStyle.Italic,
                        textDecoration = TextDecoration.Underline,
                        fontWeight = if (apk == null) FontWeight.Normal else FontWeight.SemiBold
                    ),
                    color = if (apk == null) MutedLabelGray else SectionHeaderText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.isInspecting) {
                    Spacer(modifier = Modifier.width(8.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = PrimaryIndigo
                    )
                }
            }

            if (apk != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "DEX: ${apk.dexCount}  •  ARSC: ${if (apk.hasArsc) "Yes" else "No"}  •  " +
                        "Native .so: ${apk.nativeLibCount}  •  Entries: ${apk.entryCount}",
                    fontFamily = JetBrainsMono,
                    fontSize = 11.sp,
                    color = PrimaryIndigo
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Primary Indigo Button: "Select an File"
            Button(
                onClick = onSelectApkClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryIndigo,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("select_file_button")
            ) {
                Text(
                    text = stringResource(R.string.select_an_file),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Secondary Light Gray Bordered Button: "Start Obfuscate"
            OutlinedButton(
                onClick = onStartObfuscateClick,
                enabled = !state.isProcessing,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SecondarySurface,
                    contentColor = SecondaryText
                ),
                border = BorderStroke(1.dp, SecondaryBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("start_obfuscate_button")
            ) {
                Text(
                    text = stringResource(R.string.start_obfuscate),
                    style = MaterialTheme.typography.labelLarge,
                    color = SecondaryText
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2x2 Checkbox Grid
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    CheckGridItem(
                        label = "Check Emulator",
                        checked = state.config.envChecks.checkEmulator,
                        onCheckedChange = onToggleEmulator,
                        testTag = "checkbox_emulator",
                        modifier = Modifier.weight(1f)
                    )
                    CheckGridItem(
                        label = "Check Root",
                        checked = state.config.envChecks.checkRoot,
                        onCheckedChange = onToggleRoot,
                        testTag = "checkbox_root",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    CheckGridItem(
                        label = "Check Xposed",
                        checked = state.config.envChecks.checkXposed,
                        onCheckedChange = onToggleXposed,
                        testTag = "checkbox_xposed",
                        modifier = Modifier.weight(1f)
                    )
                    CheckGridItem(
                        label = "Check VPN",
                        checked = state.config.envChecks.checkVpn,
                        onCheckedChange = onToggleVpn,
                        testTag = "checkbox_vpn",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
    HorizontalDivider(color = DividerGray, thickness = 1.dp)
}

@Composable
private fun CheckGridItem(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(end = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = PrimaryIndigo,
                uncheckedColor = MutedLabelGray
            )
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = SectionHeaderText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CategoryHeader(title: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppBackground)
            .padding(top = 16.dp, bottom = 6.dp, start = 16.dp, end = 16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = SectionHeaderText
        )
    }
}

@Composable
private fun ProtectionRadioRow(
    option: ProtectionOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = CardSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("option_${option.id}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = selected,
                    onClick = onClick,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = PrimaryIndigo,
                        unselectedColor = MutedLabelGray
                    )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = SectionHeaderText,
                    modifier = Modifier.weight(1f)
                )
                if (option.isVip) {
                    Spacer(modifier = Modifier.width(8.dp))
                    VipCapsuleBadge()
                }
            }
            HorizontalDivider(
                color = DividerGray.copy(alpha = 0.65f),
                thickness = 0.5.dp,
                modifier = Modifier.padding(start = 52.dp)
            )
        }
    }
}

@Composable
fun VipCapsuleBadge() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(VipBadgeRed)
            .padding(horizontal = 9.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.vip_badge),
            style = MaterialTheme.typography.labelSmall.copy(
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.ExtraBold
            ),
            color = VipBadgeText
        )
    }
}
