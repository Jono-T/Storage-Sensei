package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FileSortOption
import com.example.data.FormatUtils
import com.example.data.StorageScanResult
import com.example.ui.FilteredFilesState
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.FileRowItem
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataSmall

private const val SIZE_100MB_BYTES = 100L * 1024L * 1024L
private const val SIZE_1GB_BYTES = 1024L * 1024L * 1024L
private const val DAYS_6_MONTHS = 183
private const val DAYS_1_YEAR = 365

@Composable
fun FilesScreen(
    result: StorageScanResult,
    filteredState: FilteredFilesState,
    searchQuery: String,
    selectedCategory: FileCategory?,
    sortOption: FileSortOption,
    minSizeBytes: Long?,
    olderThanDays: Int?,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (FileCategory?) -> Unit,
    onSelectSort: (FileSortOption) -> Unit,
    onSetMinSize: (Long?) -> Unit,
    onSetOlderDays: (Int?) -> Unit,
    onClearFilters: () -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    onShareBatch: (List<FileEntry>) -> Unit,
    onDeleteBatch: (List<FileEntry>) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val palette = LocalSenseiPalette.current
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var confirmBatchDelete by remember { mutableStateOf(false) }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedIds = emptySet()
    }

    val filteredFiles = filteredState.files
    val filteredTotalBytes = filteredState.totalBytes
    val maxFileBytes = filteredState.maxFileBytes
    val hasActiveFilter = searchQuery.isNotBlank() || selectedCategory != null || minSizeBytes != null || olderThanDays != null

    val selectedFiles = remember(filteredFiles, selectedIds) {
        filteredFiles.filter { it.id in selectedIds }
    }
    val selectedBytes = remember(selectedFiles) { selectedFiles.sumOf { it.sizeBytes } }
    val deletableSelected = remember(selectedFiles) { selectedFiles.filter { it.canDelete } }

    Column(modifier = modifier.fillMaxSize()) {
        // Search + Sort row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("files_search_input"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_files_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_clear_search),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = palette.hairline,
                ),
            )

            Box {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("files_sort_button"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    onClick = { sortMenuExpanded = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = stringResource(R.string.action_sort),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                ) {
                    FileSortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            leadingIcon = {
                                if (option == sortOption) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                onSelectSort(option)
                                sortMenuExpanded = false
                            },
                            modifier = Modifier.testTag("sort_file_${option.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Quick filters + Category filter chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "__quick_large_100__") {
                val selected = minSizeBytes == SIZE_100MB_BYTES
                FilterChip(
                    selected = selected,
                    onClick = { onSetMinSize(if (selected) null else SIZE_100MB_BYTES) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.filter_large_files)) },
                    modifier = Modifier.testTag("filter_chip_large"),
                    shape = RoundedCornerShape(10.dp),
                )
            }
            item(key = "__quick_large_1gb__") {
                val selected = minSizeBytes == SIZE_1GB_BYTES
                FilterChip(
                    selected = selected,
                    onClick = { onSetMinSize(if (selected) null else SIZE_1GB_BYTES) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.filter_over_1gb)) },
                    modifier = Modifier.testTag("filter_chip_over_1gb"),
                    shape = RoundedCornerShape(10.dp),
                )
            }
            item(key = "__quick_older_6m__") {
                val selected = olderThanDays == DAYS_6_MONTHS
                FilterChip(
                    selected = selected,
                    onClick = { onSetOlderDays(if (selected) null else DAYS_6_MONTHS) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.filter_older_6m)) },
                    modifier = Modifier.testTag("filter_chip_older"),
                    shape = RoundedCornerShape(10.dp),
                )
            }
            item(key = "__quick_older_1y__") {
                val selected = olderThanDays == DAYS_1_YEAR
                FilterChip(
                    selected = selected,
                    onClick = { onSetOlderDays(if (selected) null else DAYS_1_YEAR) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.filter_older_1y)) },
                    modifier = Modifier.testTag("filter_chip_older_1y"),
                    shape = RoundedCornerShape(10.dp),
                )
            }
            item(key = "__all__") {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { onSelectCategory(null) },
                    label = { Text("${stringResource(R.string.cat_all)} (${result.totalFiles})") },
                    modifier = Modifier.testTag("filter_chip_all"),
                    shape = RoundedCornerShape(10.dp),
                )
            }
            items(result.categorySummaries.filter { it.fileCount > 0 }, key = { it.category.name }) { summary ->
                val catColor = palette.colorFor(summary.category)
                val selected = selectedCategory == summary.category
                FilterChip(
                    selected = selected,
                    onClick = {
                        onSelectCategory(if (selected) null else summary.category)
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(catColor)
                        )
                    },
                    label = {
                        Text("${stringResource(summary.category.labelRes)} (${summary.fileCount})")
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = catColor.copy(alpha = 0.18f),
                        selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.testTag("filter_chip_${summary.category.name.lowercase()}"),
                    shape = RoundedCornerShape(10.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Contextual multi-select bar OR normal status bar
        AnimatedVisibility(visible = isSelectionMode) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("files_batch_bar"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                isSelectionMode = false
                                selectedIds = emptySet()
                            },
                            modifier = Modifier.testTag("files_batch_close"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.selected_count_fmt, selectedFiles.size),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = FormatUtils.formatBytes(selectedBytes),
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                selectedIds = if (selectedIds.size == filteredFiles.size) {
                                    emptySet()
                                } else {
                                    filteredFiles.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.testTag("files_select_all_button"),
                        ) {
                            Text(
                                text = if (selectedIds.size == filteredFiles.size && filteredFiles.isNotEmpty()) {
                                    stringResource(R.string.action_clear)
                                } else {
                                    stringResource(R.string.action_select_all)
                                }
                            )
                        }
                        IconButton(
                            onClick = { onShareBatch(selectedFiles) },
                            enabled = selectedFiles.isNotEmpty(),
                            modifier = Modifier.testTag("files_batch_share_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.action_share_file),
                            )
                        }
                        IconButton(
                            onClick = { confirmBatchDelete = true },
                            enabled = deletableSelected.isNotEmpty(),
                            modifier = Modifier.testTag("files_batch_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete_file),
                                tint = if (deletableSelected.isNotEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    palette.textTertiary
                                },
                            )
                        }
                    }
                }
            }
        }

        if (!isSelectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            R.string.files_status_fmt,
                            filteredFiles.size,
                            stringResource(sortOption.labelRes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = FormatUtils.formatBytes(filteredTotalBytes),
                    style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
                if (filteredFiles.isNotEmpty()) {
                    IconButton(
                        onClick = { isSelectionMode = true },
                        modifier = Modifier.testTag("files_select_mode_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckBox,
                            contentDescription = stringResource(R.string.action_select),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.7f))

        if (filteredFiles.isEmpty()) {
            EmptyFilterState(
                icon = Icons.Rounded.SearchOff,
                title = stringResource(R.string.no_results_title),
                subtitle = stringResource(R.string.no_results_subtitle),
                actionLabel = if (hasActiveFilter) stringResource(R.string.action_clear_filters) else null,
                onAction = if (hasActiveFilter) onClearFilters else null,
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(filteredFiles, key = { it.id }) { file ->
                    if (isSelectionMode) {
                        val isChecked = file.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedIds = if (isChecked) selectedIds - file.id else selectedIds + file.id
                                }
                                .padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selectedIds = if (checked) selectedIds + file.id else selectedIds - file.id
                                },
                            )
                            FileRowItem(
                                file = file,
                                maxReferenceBytes = maxFileBytes,
                                showPath = true,
                                onClick = {
                                    selectedIds = if (isChecked) selectedIds - file.id else selectedIds + file.id
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        FileRowItem(
                            file = file,
                            maxReferenceBytes = maxFileBytes,
                            showPath = true,
                            onClick = { onInspectFile(file) },
                            onLongClick = {
                                isSelectionMode = true
                                selectedIds = setOf(file.id)
                            },
                        )
                    }
                    HorizontalDivider(
                        color = palette.hairline.copy(alpha = 0.45f),
                        modifier = Modifier.padding(start = if (isSelectionMode) 112.dp else 68.dp),
                    )
                }
            }
        }
    }

    if (confirmBatchDelete) {
        val skippedCount = selectedFiles.size - deletableSelected.size
        val deleteBytes = deletableSelected.sumOf { it.sizeBytes }
        AlertDialog(
            onDismissRequest = { confirmBatchDelete = false },
            title = { Text(stringResource(R.string.batch_delete_title, deletableSelected.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(
                            R.string.batch_delete_body,
                            deletableSelected.size,
                            FormatUtils.formatBytes(deleteBytes),
                        )
                    )
                    if (skippedCount > 0) {
                        Text(
                            text = stringResource(R.string.batch_delete_skipped_note, skippedCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmBatchDelete = false
                        onDeleteBatch(deletableSelected)
                        isSelectionMode = false
                        selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("files_confirm_batch_delete"),
                ) {
                    Text(stringResource(R.string.action_confirm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchDelete = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
