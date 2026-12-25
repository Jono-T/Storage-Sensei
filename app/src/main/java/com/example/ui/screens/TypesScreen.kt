package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CategorySummary
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FileSortOption
import com.example.data.FormatUtils
import com.example.data.StorageScanResult
import com.example.ui.FilteredFilesState
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.FileRowItem
import com.example.ui.components.categoryIcon
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataLarge
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun TypesScreen(
    result: StorageScanResult,
    categoryFilesState: FilteredFilesState,
    selectedCategoryDetail: FileCategory?,
    highlightedCategory: FileCategory?,
    categorySearchQuery: String,
    categorySortOption: FileSortOption,
    onHighlightCategory: (FileCategory?) -> Unit,
    onOpenCategoryDetail: (FileCategory) -> Unit,
    onCloseCategoryDetail: () -> Boolean,
    onCategorySearchChange: (String) -> Unit,
    onSelectCategorySort: (FileSortOption) -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    if (selectedCategoryDetail != null) {
        CategoryDetailScreen(
            categoryFilesState = categoryFilesState,
            category = selectedCategoryDetail,
            searchQuery = categorySearchQuery,
            sortOption = categorySortOption,
            onSearchChange = onCategorySearchChange,
            onSelectSort = onSelectCategorySort,
            onBack = { onCloseCategoryDetail() },
            onInspectFile = onInspectFile,
            modifier = modifier,
        )
        return
    }

    val palette = LocalSenseiPalette.current
    val activeSummary = remember(result, highlightedCategory) {
        result.categorySummaries.firstOrNull { it.category == highlightedCategory }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "__donut_card__") {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StorageDonutChart(
                        summaries = result.categorySummaries.filter { it.totalBytes > 0L },
                        totalBytes = result.totalBytes,
                        highlightedCategory = highlightedCategory,
                        onSelectCategory = { cat ->
                            if (cat == highlightedCategory && cat != null) {
                                onOpenCategoryDetail(cat)
                            } else {
                                onHighlightCategory(cat)
                            }
                        },
                        centerTitle = activeSummary?.let { stringResource(it.category.labelRes) }
                            ?: stringResource(R.string.label_scanned_total),
                        centerSize = FormatUtils.formatBytes(activeSummary?.totalBytes ?: result.totalBytes),
                        centerSubtitle = if (activeSummary != null) {
                            stringResource(
                                R.string.types_files_share_fmt,
                                activeSummary.fileCount,
                                FormatUtils.formatPercent(activeSummary.shareFraction),
                            )
                        } else {
                            stringResource(R.string.types_files_count_fmt, result.totalFiles)
                        },
                        modifier = Modifier.size(216.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.types_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textTertiary,
                    )
                }
            }
        }

        items(result.categorySummaries, key = { it.category.name }) { summary ->
            CategoryBreakdownCard(
                summary = summary,
                isHighlighted = summary.category == highlightedCategory,
                onClick = { onOpenCategoryDetail(summary.category) },
            )
        }

        item(key = "__bottom_spacer__") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun CategoryDetailScreen(
    categoryFilesState: FilteredFilesState,
    category: FileCategory,
    searchQuery: String,
    sortOption: FileSortOption,
    onSearchChange: (String) -> Unit,
    onSelectSort: (FileSortOption) -> Unit,
    onBack: () -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val palette = LocalSenseiPalette.current
    val catColor = palette.colorFor(category)
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val files = categoryFilesState.files
    val totalCatBytes = categoryFilesState.totalBytes
    val maxBytes = categoryFilesState.maxFileBytes

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("category_detail_back"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(catColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIcon(category),
                    contentDescription = null,
                    tint = catColor,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(category.labelRes),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(
                        R.string.types_files_share_fmt,
                        files.size,
                        FormatUtils.formatBytes(totalCatBytes),
                    ),
                    style = MonoDataSmall,
                    color = catColor,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("category_search_input"),
                placeholder = { Text(stringResource(R.string.search_files_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear_search), modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = catColor,
                    unfocusedBorderColor = palette.hairline,
                ),
            )

            Box {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("category_sort_button"),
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
                            tint = catColor,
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
                                        tint = catColor,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                onSelectSort(option)
                                sortMenuExpanded = false
                            },
                            modifier = Modifier.testTag("sort_category_${option.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.7f))

        if (files.isEmpty()) {
            EmptyFilterState(
                icon = Icons.Rounded.SearchOff,
                title = stringResource(R.string.no_results_title),
                subtitle = stringResource(R.string.no_results_subtitle),
                actionLabel = if (searchQuery.isNotBlank()) stringResource(R.string.action_clear_search) else null,
                onAction = if (searchQuery.isNotBlank()) ({ onSearchChange("") }) else null,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(files, key = { it.id }) { file ->
                    FileRowItem(
                        file = file,
                        maxReferenceBytes = maxBytes,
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

@Composable
private fun CategoryBreakdownCard(
    summary: CategorySummary,
    isHighlighted: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalSenseiPalette.current
    val catColor = palette.colorFor(summary.category)
    val enabled = summary.fileCount > 0

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("category_card_${summary.category.name.lowercase()}"),
        shape = MaterialTheme.shapes.large,
        color = if (isHighlighted) catColor.copy(alpha = if (palette.isDark) 0.12f else 0.08f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isHighlighted) 1.5.dp else 1.dp,
            color = if (isHighlighted) catColor.copy(alpha = 0.7f) else palette.hairline,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(catColor.copy(alpha = if (enabled) 0.16f else 0.07f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = categoryIcon(summary.category),
                        contentDescription = stringResource(R.string.cd_file_category_icon),
                        tint = if (enabled) catColor else palette.textTertiary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(summary.category.labelRes),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else palette.textTertiary,
                    )
                    Text(
                        text = if (enabled) {
                            "${stringResource(R.string.types_files_count_fmt, summary.fileCount)} · ${stringResource(R.string.label_avg_size)} ${FormatUtils.formatBytes(summary.averageBytes)}"
                        } else {
                            stringResource(R.string.types_zero_files)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = FormatUtils.formatBytes(summary.totalBytes),
                        style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else palette.textTertiary,
                    )
                    Text(
                        text = FormatUtils.formatPercent(summary.shareFraction),
                        style = MonoDataSmall,
                        color = if (enabled) catColor else palette.textTertiary,
                    )
                }
                if (enabled) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.textTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (enabled) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(palette.subtleFill),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(summary.shareFraction.coerceAtLeast(0.015f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(catColor),
                    )
                }
                summary.largestFile?.let { largest ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${stringResource(R.string.label_largest_file)}: ${largest.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = FormatUtils.formatBytes(largest.sizeBytes),
                            style = MonoDataSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageDonutChart(
    summaries: List<CategorySummary>,
    totalBytes: Long,
    highlightedCategory: FileCategory?,
    onSelectCategory: (FileCategory?) -> Unit,
    centerTitle: String,
    centerSize: String,
    centerSubtitle: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val chartCd = stringResource(R.string.cd_donut_chart)
    var chartStarted by remember(totalBytes, summaries.size) { mutableStateOf(false) }
    LaunchedEffect(totalBytes, summaries.size) {
        chartStarted = true
    }
    val progress by animateFloatAsState(
        targetValue = if (chartStarted) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "donut_sweep",
    )

    val slices = remember(summaries, totalBytes) {
        var angle = -90f
        summaries.map { summary ->
            val sweep = if (totalBytes > 0L) (summary.totalBytes.toFloat() / totalBytes.toFloat()) * 360f else 0f
            val slice = DonutSlice(
                category = summary.category,
                startAngle = angle,
                sweepAngle = sweep,
                totalBytes = summary.totalBytes,
                shareFraction = summary.shareFraction,
            )
            angle += sweep
            slice
        }
    }

    Box(
        modifier = modifier.semantics { contentDescription = chartCd },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(slices) {
                    detectTapGestures { tap ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = tap.x - cx
                        val dy = tap.y - cy
                        val dist = hypot(dx, dy)
                        val radius = minOf(size.width, size.height) / 2f
                        if (dist < radius * 0.55f || dist > radius) {
                            onSelectCategory(null)
                            return@detectTapGestures
                        }
                        var deg = (atan2(dy, dx) * (180.0 / PI)).toFloat()
                        if (deg < -90f) deg += 360f
                        val hit = slices.firstOrNull { deg >= it.startAngle && deg <= it.startAngle + it.sweepAngle }
                        onSelectCategory(hit?.category)
                    }
                },
        ) {
            val baseStroke = 24.dp.toPx()
            val activeStroke = 30.dp.toPx()
            val pad = activeStroke / 2f + 4.dp.toPx()
            val diameter = size.minDimension - pad * 2f
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)

            drawArc(
                color = palette.subtleFill,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = baseStroke),
            )

            if (progress > 0.005f) {
                slices.forEach { slice ->
                    val isSelected = slice.category == highlightedCategory
                    val gap = if (slices.size > 1) 2.2f else 0f
                    val drawSweep = ((slice.sweepAngle - gap) * progress).coerceAtLeast(1f)
                    val catColor = palette.colorFor(slice.category)
                    drawArc(
                        color = if (highlightedCategory == null || isSelected) catColor else catColor.copy(alpha = 0.35f),
                        startAngle = slice.startAngle + gap / 2f,
                        sweepAngle = drawSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(
                            width = if (isSelected) activeStroke else baseStroke,
                            cap = StrokeCap.Butt,
                        ),
                    )
                }
            }
        }

        // Non-blocking TalkBack slice nodes positioned around the ring
        val ringRadiusPx = with(density) { 89.dp.toPx() }
        slices.forEach { slice ->
            val midAngleRad = ((slice.startAngle + slice.sweepAngle / 2f) * PI / 180.0)
            val dx = (cos(midAngleRad) * ringRadiusPx).roundToInt()
            val dy = (sin(midAngleRad) * ringRadiusPx).roundToInt()
            val catLabel = context.getString(slice.category.labelRes)
            val a11yDesc = context.getString(
                R.string.donut_slice_a11y,
                catLabel,
                FormatUtils.formatBytes(slice.totalBytes),
                FormatUtils.formatPercent(slice.shareFraction),
            )
            Box(
                modifier = Modifier
                    .offset { IntOffset(dx, dy) }
                    .size(28.dp)
                    .semantics {
                        contentDescription = a11yDesc
                        role = Role.Button
                        onClick(label = catLabel) {
                            onSelectCategory(slice.category)
                            true
                        }
                    },
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = centerSize,
                style = MonoDataLarge.copy(
                    fontSize = MaterialTheme.typography.headlineSmall.fontSize,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = centerSubtitle,
                style = MonoDataSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private data class DonutSlice(
    val category: FileCategory,
    val startAngle: Float,
    val sweepAngle: Float,
    val totalBytes: Long,
    val shareFraction: Float,
)
