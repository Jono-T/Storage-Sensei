package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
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
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.FileRowItem
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataSmall

@Composable
fun FilesScreen(
    result: StorageScanResult,
    searchQuery: String,
    selectedCategory: FileCategory?,
    sortOption: FileSortOption,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (FileCategory?) -> Unit,
    onSelectSort: (FileSortOption) -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val filteredFiles = remember(result.files, searchQuery, selectedCategory, sortOption) {
        val q = searchQuery.trim().lowercase()
        val matching = result.files.filter { file ->
            (selectedCategory == null || file.category == selectedCategory) &&
                (q.isEmpty() || file.name.lowercase().contains(q) || file.relativePath.lowercase().contains(q))
        }
        when (sortOption) {
            FileSortOption.SIZE_DESC -> matching.sortedByDescending { it.sizeBytes }
            FileSortOption.SIZE_ASC -> matching.sortedBy { it.sizeBytes }
            FileSortOption.NAME_ASC -> matching.sortedBy { it.name.lowercase() }
            FileSortOption.NAME_DESC -> matching.sortedByDescending { it.name.lowercase() }
            FileSortOption.MODIFIED_DESC -> matching.sortedByDescending { it.lastModified }
            FileSortOption.MODIFIED_ASC -> matching.sortedBy { it.lastModified }
            FileSortOption.TYPE -> matching.sortedWith(compareBy({ it.category.ordinal }, { -it.sizeBytes }))
        }
    }

    val filteredTotalBytes = remember(filteredFiles) { filteredFiles.sumOf { it.sizeBytes } }
    val maxFileBytes = remember(filteredFiles) { filteredFiles.maxOfOrNull { it.sizeBytes } ?: 0L }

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

        // Category filter chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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

        Spacer(modifier = Modifier.height(6.dp))

        // Active sort + count status bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${filteredFiles.size} files · ${stringResource(sortOption.labelRes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = FormatUtils.formatBytes(filteredTotalBytes),
                style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.7f))

        if (filteredFiles.isEmpty()) {
            EmptyFilterState(
                icon = Icons.Rounded.SearchOff,
                title = stringResource(R.string.no_results_title),
                subtitle = stringResource(R.string.no_results_subtitle),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(filteredFiles, key = { it.id }) { file ->
                    FileRowItem(
                        file = file,
                        maxReferenceBytes = maxFileBytes,
                        showPath = true,
                        onClick = { onInspectFile(file) },
                    )
                    HorizontalDivider(
                        color = palette.hairline.copy(alpha = 0.45f),
                        modifier = Modifier.padding(start = 68.dp),
                    )
                }
            }
        }
    }
}
