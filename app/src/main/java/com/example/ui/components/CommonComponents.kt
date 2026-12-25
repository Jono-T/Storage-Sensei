package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CategorySummary
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FolderNode
import com.example.data.FormatUtils
import com.example.data.ScanProgress
import com.example.data.ScannedSource
import com.example.data.StorageVolumeInfo
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall

fun categoryIcon(category: FileCategory): ImageVector = when (category) {
    FileCategory.VIDEOS -> Icons.Rounded.VideoFile
    FileCategory.IMAGES -> Icons.Rounded.Image
    FileCategory.AUDIO -> Icons.Rounded.AudioFile
    FileCategory.DOCUMENTS -> Icons.Rounded.Description
    FileCategory.ARCHIVES -> Icons.Rounded.FolderZip
    FileCategory.APPS -> Icons.Rounded.Android
    FileCategory.OTHER -> Icons.Rounded.InsertDriveFile
}

@Composable
fun StorageVolumeCard(
    volume: StorageVolumeInfo,
    onAnalyzeVolume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    val accent = if (volume.isRemovable) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val icon = when {
        volume.isPrimary -> Icons.Rounded.PhoneAndroid
        volume.label.contains("usb", ignoreCase = true) -> Icons.Rounded.Usb
        else -> Icons.Rounded.SdCard
    }

    Surface(
        modifier = modifier
            .width(268.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onAnalyzeVolume)
            .testTag("volume_card_${volume.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(R.string.cd_volume_icon),
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = volume.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                if (volume.isRemovable) R.string.removable_badge else R.string.primary_badge
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                    }
                }
                if (volume.totalBytes > 0L) {
                    Text(
                        text = FormatUtils.formatPercent(volume.usedFraction),
                        style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (volume.usedFraction > 0.88f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            LinearProgressIndicator(
                progress = { volume.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape),
                color = if (volume.usedFraction > 0.88f) MaterialTheme.colorScheme.error else accent,
                trackColor = palette.subtleFill,
                strokeCap = StrokeCap.Round,
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (volume.totalBytes > 0L) {
                        stringResource(
                            R.string.free_space_fmt,
                            FormatUtils.formatBytes(volume.freeBytes),
                            FormatUtils.formatBytes(volume.totalBytes),
                        )
                    } else {
                        stringResource(R.string.tap_to_browse_scan)
                    },
                    style = MonoDataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textTertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
fun SavedSourcesStrip(
    sources: List<ScannedSource>,
    activeUri: String?,
    onSelectSource: (ScannedSource) -> Unit,
    onRemoveSource: (ScannedSource) -> Unit,
    onAddSource: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(sources, key = { it.treeUri }) { source ->
            val selected = source.treeUri == activeUri
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectSource(source) }
                    .testTag("saved_source_chip_${source.displayName}"),
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else palette.hairline,
                ),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (source.isExternalVolume) Icons.Rounded.SdCard else Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = source.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (source.lastTotalBytes > 0L) {
                            Text(
                                text = FormatUtils.formatBytes(source.lastTotalBytes),
                                style = MonoDataSmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    IconButton(
                        onClick = { onRemoveSource(source) },
                        modifier = Modifier.testTag("remove_source_${source.displayName}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_remove_source),
                            tint = palette.textTertiary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
        item(key = "__add_source__") {
            OutlinedButton(
                onClick = onAddSource,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("add_source_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.hairline),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_add_source),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
fun BreadcrumbBar(
    stack: List<String>,
    folders: Map<String, FolderNode>,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val palette = LocalSenseiPalette.current

    LaunchedEffect(stack.size, stack.lastOrNull(), scrollState.maxValue) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        stack.forEachIndexed { index, folderId ->
            val node = folders[folderId] ?: return@forEachIndexed
            val isLast = index == stack.lastIndex
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isLast) { onJump(index) }
                    .testTag("breadcrumb_$index"),
                shape = RoundedCornerShape(8.dp),
                color = if (isLast) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (index == 0) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = if (isLast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = node.name,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (isLast) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (!isLast) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textTertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
fun SegmentedCategoryBar(
    categoryBytes: Map<FileCategory, Long>,
    totalBytes: Long,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    val nonZero = FileCategory.entries
        .map { it to (categoryBytes[it] ?: 0L) }
        .filter { it.second > 0L }
        .sortedByDescending { it.second }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(palette.subtleFill),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (totalBytes <= 0L || nonZero.isEmpty()) return@Row
        nonZero.forEach { (category, bytes) ->
            val targetWeight = (bytes.toFloat() / totalBytes.toFloat()).coerceAtLeast(0.01f)
            val animatedWeight by animateFloatAsState(
                targetValue = targetWeight,
                animationSpec = spring(stiffness = Spring.StiffnessLow),
                label = "seg_weight_${category.name}",
            )
            Box(
                modifier = Modifier
                    .weight(animatedWeight.coerceAtLeast(0.005f))
                    .fillMaxHeight()
                    .background(palette.colorFor(category))
            )
        }
    }
}

@Composable
fun SegmentedSummaryBar(
    summaries: List<CategorySummary>,
    totalBytes: Long,
    modifier: Modifier = Modifier,
) {
    SegmentedCategoryBar(
        categoryBytes = summaries.associate { it.category to it.totalBytes },
        totalBytes = totalBytes,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRowItem(
    file: FileEntry,
    maxReferenceBytes: Long,
    showPath: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val palette = LocalSenseiPalette.current
    val catColor = palette.colorFor(file.category)
    val ratio = if (maxReferenceBytes > 0L) {
        (file.sizeBytes.toFloat() / maxReferenceBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("file_row_${file.id}"),
        color = Color.Transparent,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FileThumbnail(
                    file = file,
                    size = 42.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val subtitle = if (showPath) {
                        val folderPart = file.relativePath.substringBeforeLast('/', missingDelimiterValue = stringResource(R.string.label_root))
                        "$folderPart · ${FormatUtils.formatDate(file.lastModified)}"
                    } else {
                        "${stringResource(file.category.labelRes)} · ${FormatUtils.formatDate(file.lastModified)}"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = FormatUtils.formatBytes(file.sizeBytes),
                        style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (maxReferenceBytes > 0L) {
                        Text(
                            text = FormatUtils.formatPercent(ratio),
                            style = MonoDataSmall,
                            color = catColor,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 52.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(palette.subtleFill),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio.coerceAtLeast(if (file.sizeBytes > 0L) 0.015f else 0f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(catColor.copy(alpha = 0.85f)),
                )
            }
        }
    }
}

@Composable
fun ScanningOverlayBanner(
    progress: ScanProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("scanning_banner"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        tonalElevation = 4.dp,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.scanning_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = progress.sourceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("cancel_scan_button"),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = palette.subtleFill,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(
                        R.string.scanning_counts_fmt,
                        progress.filesScanned,
                        progress.foldersScanned,
                    ),
                    style = MonoDataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = FormatUtils.formatBytes(progress.bytesIndexed),
                    style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (progress.currentFolder.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = progress.currentFolder,
                    style = MonoDataSmall,
                    color = palette.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun OnboardingEmptyView(
    volumes: List<StorageVolumeInfo>,
    savedSources: List<ScannedSource>,
    onScanAnyFolder: () -> Unit,
    onAnalyzeVolume: (StorageVolumeInfo) -> Unit,
    onSelectSavedSource: (ScannedSource) -> Unit,
    onRemoveSavedSource: (ScannedSource) -> Unit,
    onOpenSystemStorage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    val scroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 16.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, palette.hairline),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.empty_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.empty_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onScanAnyFolder,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("scan_folder_primary_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_scan_folder),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenSystemStorage,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("system_storage_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.action_system_storage),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.cardElevated)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (savedSources.isNotEmpty()) {
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.saved_sources_header),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 16.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            SavedSourcesStrip(
                sources = savedSources,
                activeUri = null,
                onSelectSource = onSelectSavedSource,
                onRemoveSource = onRemoveSavedSource,
                onAddSource = onScanAnyFolder,
            )
        }

        if (volumes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.volumes_header),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 16.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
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
fun EmptyFilterState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val palette = LocalSenseiPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardElevated),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.textTertiary,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
                onClick = onAction,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("empty_state_action_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Text(actionLabel)
            }
        }
    }
}
