package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FormatUtils
import com.example.data.ScannedSource
import com.example.data.StorageScanResult
import com.example.data.StorageVolumeInfo
import com.example.data.TreemapColorMode
import com.example.data.TreemapItem
import com.example.ui.StorageViewModel
import com.example.ui.components.BreadcrumbBar
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.InteractiveTreemap
import com.example.ui.components.SavedSourcesStrip
import com.example.ui.components.SegmentedCategoryBar
import com.example.ui.components.StorageVolumeCard
import com.example.ui.components.categoryIcon
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataLarge
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall

@Composable
fun MapScreen(
    result: StorageScanResult,
    volumes: List<StorageVolumeInfo>,
    savedSources: List<ScannedSource>,
    folderStack: List<String>,
    selectedItemId: String?,
    colorMode: TreemapColorMode,
    onSelectSavedSource: (ScannedSource) -> Unit,
    onRemoveSavedSource: (ScannedSource) -> Unit,
    onAddSource: () -> Unit,
    onAnalyzeVolume: (StorageVolumeInfo) -> Unit,
    onJumpBreadcrumb: (Int) -> Unit,
    onNavigateUp: () -> Boolean,
    onToggleColorMode: (TreemapColorMode) -> Unit,
    onSelectTreemapItem: (String?) -> Unit,
    onDrillIntoFolder: (String) -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onJumpToInsight: (FileCategory?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    val currentFolderId = folderStack.lastOrNull() ?: result.rootFolderId
    val currentFolder = result.folders[currentFolderId] ?: result.folders[result.rootFolderId]

    BackHandler(enabled = folderStack.size > 1) {
        onNavigateUp()
    }

    val treemapItems = remember(result, currentFolder) {
        if (currentFolder != null) StorageViewModel.buildTreemapItems(result, currentFolder) else emptyList()
    }

    val selectedItem = remember(treemapItems, selectedItemId) {
        treemapItems.firstOrNull { it.id == selectedItemId }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        // Saved scanned sources quick switcher
        SavedSourcesStrip(
            sources = savedSources,
            activeUri = result.source.treeUri,
            onSelectSource = onSelectSavedSource,
            onRemoveSource = onRemoveSavedSource,
            onAddSource = onAddSource,
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Summary header for currently viewed folder/root
        if (currentFolder != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (folderStack.size > 1) {
                                IconButton(
                                    onClick = { onNavigateUp() },
                                    modifier = Modifier.testTag("map_back_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(R.string.action_navigate_up),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = FormatUtils.formatBytes(currentFolder.totalBytes),
                                    style = MonoDataLarge.copy(
                                        fontSize = MaterialTheme.typography.headlineMedium.fontSize,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${currentFolder.recursiveFileCount} files · ${currentFolder.recursiveFolderCount} folders",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Color mode segmented toggle (By Type / By Size)
                        ColorModeToggle(
                            mode = colorMode,
                            onModeChange = onToggleColorMode,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    SegmentedCategoryBar(
                        categoryBytes = currentFolder.categoryBytes,
                        totalBytes = currentFolder.totalBytes,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Interactive breadcrumb navigation
        BreadcrumbBar(
            stack = folderStack,
            folders = result.folders,
            onJump = onJumpBreadcrumb,
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Squarified Treemap Canvas Container
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(340.dp),
            shape = MaterialTheme.shapes.large,
            color = palette.treemapGap,
            border = BorderStroke(1.dp, palette.hairline),
        ) {
            if (treemapItems.isEmpty()) {
                EmptyFilterState(
                    icon = Icons.Rounded.GridView,
                    title = stringResource(R.string.empty_folder_title),
                    subtitle = stringResource(R.string.empty_folder_subtitle),
                )
            } else {
                InteractiveTreemap(
                    items = treemapItems,
                    selectedItemId = selectedItemId,
                    colorMode = colorMode,
                    onSelectItem = { item ->
                        if (item.id == selectedItemId) {
                            if (item.isFolder && item.folderNode != null) {
                                onDrillIntoFolder(item.folderNode.id)
                            } else if (item.fileEntry != null) {
                                onInspectFile(item.fileEntry)
                            }
                        } else {
                            onSelectTreemapItem(item.id)
                        }
                    },
                    onDoubleTapFolder = { item ->
                        item.folderNode?.let { onDrillIntoFolder(it.id) }
                    },
                    contentDescriptionText = stringResource(R.string.cd_treemap_canvas),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            }
        }

        // Contextual selection dock for tapped treemap cell
        AnimatedVisibility(
            visible = selectedItem != null,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
        ) {
            selectedItem?.let { item ->
                val parentTotal = currentFolder?.totalBytes ?: result.totalBytes
                val share = if (parentTotal > 0L) item.sizeBytes.toFloat() / parentTotal.toFloat() else 0f
                val accent = palette.colorFor(item.dominantCategory)

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("treemap_selection_bar"),
                    shape = MaterialTheme.shapes.large,
                    color = palette.cardElevated,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (item.isFolder) Icons.Rounded.Folder else categoryIcon(item.dominantCategory),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${FormatUtils.formatBytes(item.sizeBytes)} · ${stringResource(R.string.label_of_parent_fmt, FormatUtils.formatPercent(share))}",
                                style = MonoDataSmall,
                                color = accent,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        when {
                            item.isFolder && item.folderNode != null -> {
                                Button(
                                    onClick = { onDrillIntoFolder(item.folderNode.id) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("treemap_drill_in_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                ) {
                                    Text(stringResource(R.string.action_drill_in))
                                }
                            }
                            item.fileEntry != null -> {
                                Button(
                                    onClick = { onInspectFile(item.fileEntry) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("treemap_inspect_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Inspect")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedItem == null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tap any block to inspect · Double-tap folders to zoom in",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textTertiary,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Tappable category legend chips
        val categoryRows = remember(currentFolder) {
            val map = currentFolder?.categoryBytes.orEmpty()
            val total = currentFolder?.totalBytes ?: 0L
            FileCategory.entries
                .map { Triple(it, map[it] ?: 0L, if (total > 0L) (map[it] ?: 0L).toFloat() / total.toFloat() else 0f) }
                .filter { it.second > 0L }
                .sortedByDescending { it.second }
        }
        if (categoryRows.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(categoryRows, key = { it.first.name }) { (cat, bytes, _) ->
                    val catColor = palette.colorFor(cat)
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenCategory(cat) }
                            .testTag("legend_chip_${cat.name.lowercase()}"),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(catColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(cat.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = FormatUtils.formatBytes(bytes),
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Deterministic local Storage Insight card
        result.insight?.let { insight ->
            val accent = insight.accentCategory?.let { palette.colorFor(it) } ?: MaterialTheme.colorScheme.primary
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(MaterialTheme.shapes.large)
                    .clickable { onJumpToInsight(insight.targetCategory) }
                    .testTag("insight_card"),
                shape = MaterialTheme.shapes.large,
                color = accent.copy(alpha = if (palette.isDark) 0.11f else 0.08f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = insight.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = insight.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = accent,
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        // Physical Device Volumes strip (Phone + External SD/USB Drives)
        if (volumes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.volumes_header),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${volumes.size} detected",
                    style = MonoDataSmall,
                    color = palette.textTertiary,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(volumes, key = { it.id }) { vol ->
                    StorageVolumeCard(
                        volume = vol,
                        onAnalyzeVolume = { onAnalyzeVolume(vol) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorModeToggle(
    mode: TreemapColorMode,
    onModeChange: (TreemapColorMode) -> Unit,
) {
    val palette = LocalSenseiPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.cardElevated,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Row(modifier = Modifier.padding(3.dp)) {
            ToggleSegment(
                selected = mode == TreemapColorMode.BY_TYPE,
                onClick = { onModeChange(TreemapColorMode.BY_TYPE) },
                icon = Icons.Rounded.Palette,
                label = stringResource(R.string.action_color_by_type),
                tag = "color_mode_type",
            )
            ToggleSegment(
                selected = mode == TreemapColorMode.BY_SIZE,
                onClick = { onModeChange(TreemapColorMode.BY_SIZE) },
                icon = Icons.Rounded.Whatshot,
                label = stringResource(R.string.action_color_by_heat),
                tag = "color_mode_heat",
            )
        }
    }
}

@Composable
private fun ToggleSegment(
    selected: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
