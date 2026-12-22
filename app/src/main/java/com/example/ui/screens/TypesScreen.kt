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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CategorySummary
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FormatUtils
import com.example.data.StorageScanResult
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.FileRowItem
import com.example.ui.components.categoryIcon
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataLarge
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

@Composable
fun TypesScreen(
    result: StorageScanResult,
    selectedCategoryDetail: FileCategory?,
    highlightedCategory: FileCategory?,
    categorySearchQuery: String,
    onHighlightCategory: (FileCategory?) -> Unit,
    onOpenCategoryDetail: (FileCategory) -> Unit,
    onCloseCategoryDetail: () -> Boolean,
    onCategorySearchChange: (String) -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selectedCategoryDetail != null) {
        CategoryDetailScreen(
            result = result,
            category = selectedCategoryDetail,
            searchQuery = categorySearchQuery,
            onSearchChange = onCategorySearchChange,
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
                            "${activeSummary.fileCount} files · ${FormatUtils.formatPercent(activeSummary.shareFraction)}"
                        } else {
                            "${result.totalFiles} files"
                        },
                        modifier = Modifier.size(216.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Tap a slice to highlight · Tap a category card to view files",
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
    result: StorageScanResult,
    category: FileCategory,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onBack: () -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val palette = LocalSenseiPalette.current
    val catColor = palette.colorFor(category)

    val files = remember(result.files, category, searchQuery) {
        val q = searchQuery.trim().lowercase()
        result.files.filter {
            it.category == category &&
                (q.isEmpty() || it.name.lowercase().contains(q) || it.relativePath.lowercase().contains(q))
        }.sortedByDescending { it.sizeBytes }
    }
    val totalCatBytes = remember(files) { files.sumOf { it.sizeBytes } }
    val maxBytes = files.firstOrNull()?.sizeBytes ?: 0L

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
                    text = "${files.size} files · ${FormatUtils.formatBytes(totalCatBytes)}",
                    style = MonoDataSmall,
                    color = catColor,
                )
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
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

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.7f))

        if (files.isEmpty()) {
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
                            "${summary.fileCount} files · ${stringResource(R.string.label_avg_size)} ${FormatUtils.formatBytes(summary.averageBytes)}"
                        } else {
                            "0 files"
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
    val chartCd = stringResource(R.string.cd_donut_chart)
    val progress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "donut_sweep",
    )

    val slices = remember(summaries, totalBytes) {
        var angle = -90f
        summaries.map { summary ->
            val sweep = if (totalBytes > 0L) (summary.totalBytes.toFloat() / totalBytes.toFloat()) * 360f else 0f
            val slice = DonutSlice(summary.category, angle, sweep)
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
)
