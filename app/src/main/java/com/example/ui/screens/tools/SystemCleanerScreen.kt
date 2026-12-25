package com.example.ui.screens.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FormatUtils
import com.example.data.JunkItem
import com.example.data.JunkType
import com.example.data.SenseiToolsAnalyzer
import com.example.ui.components.EmptyFilterState
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataSmall

@Composable
fun SystemCleanerScreen(
    items: List<JunkItem>,
    capReason: String?,
    isScanning: Boolean,
    shizukuReady: Boolean,
    hasSafScan: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onConnectShizuku: () -> Unit,
    onPickFolder: () -> Unit,
    onDeleteItem: (JunkItem) -> Unit,
    onCleanAll: (List<JunkItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val palette = LocalSenseiPalette.current
    var selectedType by remember { mutableStateOf<JunkType?>(null) }
    var selectedIds by remember(items) {
        mutableStateOf(
            items.filter { SenseiToolsAnalyzer.isDefaultSelectedJunk(it.type) }
                .map { it.id }
                .toSet(),
        )
    }
    var pendingDelete by remember { mutableStateOf<JunkItem?>(null) }
    var confirmCleanSelected by remember { mutableStateOf(false) }

    val filtered = remember(items, selectedType) {
        if (selectedType == null) items else items.filter { it.type == selectedType }
    }
    val selectedFiltered = remember(filtered, selectedIds) {
        filtered.filter { it.id in selectedIds }
    }
    val totalBytes = remember(filtered) { filtered.sumOf { it.sizeBytes } }
    val selectedBytes = remember(selectedFiltered) { selectedFiltered.sumOf { it.sizeBytes } }
    val typesPresent = remember(items) { items.groupBy { it.type }.mapValues { it.value.size } }

    Column(modifier = modifier.fillMaxSize()) {
        ToolTopBar(
            title = stringResource(R.string.tool_system_cleaner),
            subtitle = stringResource(
                R.string.junk_subtitle_fmt,
                filtered.size,
                FormatUtils.formatBytes(totalBytes),
            ),
            isBusy = isScanning,
            onBack = onBack,
            onScan = onScan,
        )
        if (isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        if (!shizukuReady && !hasSafScan) {
            PermissionHintBanner(
                text = stringResource(R.string.junk_hint_banner),
                primaryLabel = stringResource(R.string.action_connect_shizuku),
                onPrimary = onConnectShizuku,
                secondaryLabel = stringResource(R.string.action_pick_folder),
                onSecondary = onPickFolder,
            )
        }

        if (capReason != null && !isScanning) {
            androidx.compose.material3.Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("junk_capped_banner"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = stringResource(R.string.junk_capped_banner, capReason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }

        if (typesPresent.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = selectedType == null,
                        onClick = { selectedType = null },
                        label = { Text(stringResource(R.string.junk_all_count_fmt, items.size)) },
                    )
                }
                items(typesPresent.entries.toList(), key = { it.key.name }) { (type, count) ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = if (selectedType == type) null else type },
                        label = { Text("${type.label} ($count)") },
                    )
                }
            }
        }

        if (filtered.isNotEmpty()) {
            val hasCautionItems = remember(filtered) {
                filtered.any { !SenseiToolsAnalyzer.isDefaultSelectedJunk(it.type) }
            }
            if (hasCautionItems) {
                Text(
                    text = stringResource(R.string.junk_caution_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            selectedIds = items
                                .filter { SenseiToolsAnalyzer.isDefaultSelectedJunk(it.type) }
                                .map { it.id }
                                .toSet()
                        },
                    ) { Text(stringResource(R.string.junk_select_safe)) }
                    TextButton(onClick = { selectedIds = emptySet() }) {
                        Text(stringResource(R.string.action_clear))
                    }
                }
                TextButton(
                    onClick = { confirmCleanSelected = true },
                    enabled = selectedFiltered.isNotEmpty(),
                    modifier = Modifier.testTag("junk_clean_selected_button"),
                ) {
                    Text(
                        text = if (selectedFiltered.isEmpty()) {
                            stringResource(R.string.junk_clean_selected)
                        } else {
                            stringResource(
                                R.string.junk_clean_selected_fmt,
                                selectedFiltered.size,
                                FormatUtils.formatBytes(selectedBytes),
                            )
                        },
                        color = if (selectedFiltered.isNotEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (filtered.isEmpty() && !isScanning) {
            EmptyFilterState(
                icon = Icons.Rounded.CleaningServices,
                title = stringResource(R.string.junk_empty_title),
                subtitle = stringResource(R.string.junk_empty_subtitle),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(filtered, key = { it.id }) { junk ->
                    val checked = junk.id in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedIds = if (checked) selectedIds - junk.id else selectedIds + junk.id
                            }
                            .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedIds = if (isChecked) selectedIds + junk.id else selectedIds - junk.id
                            },
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.documents.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (junk.isDirectory) {
                                    Icons.Rounded.Folder
                                } else {
                                    Icons.Rounded.CleaningServices
                                },
                                contentDescription = null,
                                tint = palette.documents,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                junk.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${junk.type.label} · ${junk.path}",
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (junk.isDirectory && junk.sizeBytes == 0L) {
                                stringResource(R.string.junk_label_empty)
                            } else {
                                FormatUtils.formatBytes(junk.sizeBytes)
                            },
                            style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                        IconButton(onClick = { pendingDelete = junk }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete_file),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    HorizontalDivider(
                        color = palette.hairline.copy(alpha = 0.4f),
                        modifier = Modifier.padding(start = 66.dp),
                    )
                }
            }
        }
    }

    pendingDelete?.let { junk ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.junk_delete_title)) },
            text = {
                Text(stringResource(R.string.junk_delete_body, junk.name, junk.type.label))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteItem(junk)
                        pendingDelete = null
                    },
                ) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (confirmCleanSelected) {
        AlertDialog(
            onDismissRequest = { confirmCleanSelected = false },
            title = {
                Text(stringResource(R.string.junk_clean_selected_title, selectedFiltered.size))
            },
            text = {
                Text(
                    stringResource(
                        R.string.junk_clean_selected_body,
                        selectedFiltered.size,
                        FormatUtils.formatBytes(selectedBytes),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCleanSelected = false
                        onCleanAll(selectedFiltered)
                    },
                ) {
                    Text(
                        stringResource(R.string.action_delete_selected),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanSelected = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
