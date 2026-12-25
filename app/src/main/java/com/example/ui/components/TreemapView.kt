package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FormatUtils
import com.example.data.TreemapColorMode
import com.example.data.TreemapItem
import com.example.data.TreemapRect
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.SenseiPalette
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

private data class PreparedTile(
    val rect: TreemapRect,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val cornerRadius: CornerRadius,
    val baseColor: Color,
    val normalBrush: Brush,
    val selectedBrush: Brush,
    val folderTabPath: Path?,
    val titleLayout: TextLayoutResult?,
    val titleLayoutSelected: TextLayoutResult?,
    val titlePos: Offset,
    val sizeLayout: TextLayoutResult?,
    val sizeLayoutSelected: TextLayoutResult?,
    val sizePos: Offset,
    val clipLeft: Float,
    val clipTop: Float,
    val clipRight: Float,
    val clipBottom: Float,
    val a11yDescription: String,
)

@Composable
fun InteractiveTreemap(
    items: List<TreemapItem>,
    selectedItemId: String?,
    colorMode: TreemapColorMode,
    onSelectItem: (TreemapItem) -> Unit,
    onDoubleTapFolder: (TreemapItem) -> Unit,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val textMeasurer = rememberTextMeasurer()
    val highlightColor = MaterialTheme.colorScheme.onBackground

    BoxWithConstraints(
        modifier = modifier
            .semantics { contentDescription = contentDescriptionText }
            .testTag("treemap_canvas"),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        val metrics = remember(density) {
            with(density) {
                TreemapMetrics(
                    gapPx = 2.5.dp.toPx(),
                    cornerPx = 8.dp.toPx(),
                    strokePx = 2.dp.toPx(),
                    thinBorderPx = 1.dp.toPx(),
                    tabHeightPx = 4.dp.toPx(),
                    padXPx = 7.dp.toPx(),
                    padYPx = 6.dp.toPx(),
                    titleTopOffsetPx = 2.dp.toPx(),
                    metaGapPx = 2.dp.toPx(),
                    metaMinHeightPx = 14.dp.toPx(),
                )
            }
        }

        val layoutResult = remember(items, widthPx, heightPx) {
            TreemapLayout.computeWithOverflow(
                rawItems = items,
                width = widthPx,
                height = heightPx,
                otherLabel = { count -> context.getString(R.string.treemap_other_group_fmt, count) },
            )
        }
        val rects = layoutResult.rects
        val maxItemSize = remember(items) {
            items.maxOfOrNull { it.sizeBytes }?.coerceAtLeast(1L) ?: 1L
        }

        val titleStyleBase = remember {
            TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                lineHeight = 14.sp,
            )
        }
        val sizeStyleBase = remember {
            TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontFeatureSettings = "tnum",
            )
        }

        // Precompute brushes, folder tab paths, and TextLayoutResults so selection redraws allocate nothing.
        val preparedTiles = remember(rects, colorMode, palette.isDark, metrics, maxItemSize) {
            val darkText = Color(0xFF0F172A)
            val lightText = Color(0xFFF8FAFC)
            val inset = metrics.gapPx * 0.5f

            rects.mapNotNull { rect ->
                val left = rect.left + inset
                val top = rect.top + inset
                val w = (rect.width - metrics.gapPx).coerceAtLeast(0f)
                val h = (rect.height - metrics.gapPx).coerceAtLeast(0f)
                if (w < 2f || h < 2f) return@mapNotNull null

                val baseColor = when (colorMode) {
                    TreemapColorMode.BY_TYPE -> palette.colorFor(rect.item.dominantCategory)
                    TreemapColorMode.BY_SIZE -> heatColor(rect.item.sizeBytes, maxItemSize, palette)
                }

                val normalTopAlpha = if (palette.isDark) {
                    if (rect.item.isFolder) 0.34f else 0.72f
                } else {
                    if (rect.item.isFolder) 0.24f else 0.80f
                }
                val normalBottomAlpha = if (palette.isDark) {
                    if (rect.item.isFolder) 0.20f else 0.50f
                } else {
                    if (rect.item.isFolder) 0.14f else 0.62f
                }
                val normalBrush = Brush.verticalGradient(
                    colors = listOf(
                        baseColor.copy(alpha = normalTopAlpha),
                        baseColor.copy(alpha = normalBottomAlpha),
                    ),
                    startY = top,
                    endY = top + h,
                )
                val selectedBrush = Brush.verticalGradient(
                    colors = listOf(
                        baseColor.copy(alpha = if (palette.isDark) 0.96f else 0.95f),
                        baseColor.copy(alpha = 0.78f),
                    ),
                    startY = top,
                    endY = top + h,
                )

                val corner = CornerRadius(
                    x = metrics.cornerPx.coerceAtMost(w * 0.25f),
                    y = metrics.cornerPx.coerceAtMost(h * 0.25f),
                )

                val folderTabPath = if (rect.item.isFolder && w > 28f && h > 22f) {
                    val tabW = (w * 0.32f).coerceIn(18f, 46f)
                    val tabH = metrics.tabHeightPx
                    Path().apply {
                        moveTo(left + corner.x * 0.6f, top + 1f)
                        lineTo(left + tabW, top + 1f)
                        lineTo(left + tabW - tabH, top + tabH + 1f)
                        lineTo(left + corner.x * 0.6f, top + tabH + 1f)
                        close()
                    }
                } else null

                val availW = (w - metrics.padXPx * 2f).toInt()
                val availH = (h - metrics.padYPx * 2f).toInt()

                var titleLayout: TextLayoutResult? = null
                var titleLayoutSelected: TextLayoutResult? = null
                var sizeLayout: TextLayoutResult? = null
                var sizeLayoutSelected: TextLayoutResult? = null
                var titlePos = Offset.Zero
                var sizePos = Offset.Zero

                if (availW >= 44 && availH >= 26) {
                    val normalTextColor = when {
                        palette.isDark -> lightText
                        rect.item.isFolder -> darkText
                        else -> Color.White
                    }
                    val selectedTextColor = if (palette.isDark) lightText else Color.White
                    val titleSizeSp = when {
                        w > 220f && h > 110f -> 13.5f
                        w > 130f && h > 70f -> 12f
                        else -> 10.5f
                    }
                    val maxTitleLines = if (availH > 64) 2 else 1
                    val constraints = Constraints(maxWidth = max(1, availW))
                    val tResult = textMeasurer.measure(
                        text = rect.item.name,
                        style = titleStyleBase.copy(color = normalTextColor, fontSize = titleSizeSp.sp),
                        maxLines = maxTitleLines,
                        overflow = TextOverflow.Ellipsis,
                        constraints = constraints,
                    )
                    titleLayout = tResult
                    titleLayoutSelected = if (selectedTextColor == normalTextColor) {
                        tResult
                    } else {
                        textMeasurer.measure(
                            text = rect.item.name,
                            style = titleStyleBase.copy(color = selectedTextColor, fontSize = titleSizeSp.sp),
                            maxLines = maxTitleLines,
                            overflow = TextOverflow.Ellipsis,
                            constraints = constraints,
                        )
                    }

                    val titleY = top + metrics.padYPx +
                        if (rect.item.isFolder && h > 36f) metrics.titleTopOffsetPx else 0f
                    titlePos = Offset(left + metrics.padXPx, titleY)

                    val nextY = titleY + tResult.size.height + metrics.metaGapPx
                    if (nextY + metrics.metaMinHeightPx < top + h - metrics.padYPx * 0.5f) {
                        val metaLabel = if (rect.item.isFolder) {
                            "${FormatUtils.formatBytes(rect.item.sizeBytes)} · ${rect.item.childCount}"
                        } else {
                            FormatUtils.formatBytes(rect.item.sizeBytes)
                        }
                        val sResult = textMeasurer.measure(
                            text = metaLabel,
                            style = sizeStyleBase.copy(color = normalTextColor.copy(alpha = 0.82f)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            constraints = constraints,
                        )
                        sizeLayout = sResult
                        sizeLayoutSelected = if (selectedTextColor == normalTextColor) {
                            sResult
                        } else {
                            textMeasurer.measure(
                                text = metaLabel,
                                style = sizeStyleBase.copy(color = selectedTextColor.copy(alpha = 0.88f)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                constraints = constraints,
                            )
                        }
                        sizePos = Offset(left + metrics.padXPx, nextY)
                    }
                }

                val sizeText = FormatUtils.formatBytes(rect.item.sizeBytes)
                val a11yLabel = if (rect.item.isFolder) {
                    context.getString(R.string.treemap_tile_a11y_folder, rect.item.name, sizeText, rect.item.childCount)
                } else {
                    context.getString(R.string.treemap_tile_a11y_file, rect.item.name, sizeText)
                }

                PreparedTile(
                    rect = rect,
                    left = left,
                    top = top,
                    width = w,
                    height = h,
                    cornerRadius = corner,
                    baseColor = baseColor,
                    normalBrush = normalBrush,
                    selectedBrush = selectedBrush,
                    folderTabPath = folderTabPath,
                    titleLayout = titleLayout,
                    titleLayoutSelected = titleLayoutSelected,
                    titlePos = titlePos,
                    sizeLayout = sizeLayout,
                    sizeLayoutSelected = sizeLayoutSelected,
                    sizePos = sizePos,
                    clipLeft = left + metrics.padXPx * 0.6f,
                    clipTop = top + metrics.padYPx * 0.6f,
                    clipRight = left + w - metrics.padXPx * 0.6f,
                    clipBottom = top + h - metrics.padYPx * 0.6f,
                    a11yDescription = a11yLabel,
                )
            }
        }

        val selectedStroke = remember(metrics) { Stroke(width = metrics.strokePx) }
        val normalStroke = remember(metrics) { Stroke(width = metrics.thinBorderPx) }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(rects) {
                    detectTapGestures(
                        onTap = { offset ->
                            val hit = hitTest(rects, offset)
                            if (hit != null) onSelectItem(hit.item)
                        },
                        onDoubleTap = { offset ->
                            val hit = hitTest(rects, offset)
                            if (hit != null && hit.item.isFolder) {
                                onDoubleTapFolder(hit.item)
                            } else if (hit != null) {
                                onSelectItem(hit.item)
                            }
                        },
                    )
                },
        ) {
            drawRect(color = palette.treemapGap)

            for (tile in preparedTiles) {
                val isSelected = tile.rect.item.id == selectedItemId
                val topLeft = Offset(tile.left, tile.top)
                val tileSize = Size(tile.width, tile.height)

                drawRoundRect(
                    brush = if (isSelected) tile.selectedBrush else tile.normalBrush,
                    topLeft = topLeft,
                    size = tileSize,
                    cornerRadius = tile.cornerRadius,
                )

                val tabPath = tile.folderTabPath
                if (tabPath != null) {
                    drawPath(
                        path = tabPath,
                        color = tile.baseColor.copy(alpha = if (isSelected) 1f else 0.85f),
                    )
                }

                drawRoundRect(
                    color = when {
                        isSelected -> highlightColor
                        tile.rect.item.isFolder -> tile.baseColor.copy(alpha = 0.70f)
                        else -> tile.baseColor.copy(alpha = 0.28f)
                    },
                    topLeft = topLeft,
                    size = tileSize,
                    cornerRadius = tile.cornerRadius,
                    style = if (isSelected) selectedStroke else normalStroke,
                )

                val title = if (isSelected) tile.titleLayoutSelected else tile.titleLayout
                if (title != null) {
                    clipRect(
                        left = tile.clipLeft,
                        top = tile.clipTop,
                        right = tile.clipRight,
                        bottom = tile.clipBottom,
                    ) {
                        drawText(textLayoutResult = title, topLeft = tile.titlePos)
                        val sizeText = if (isSelected) tile.sizeLayoutSelected else tile.sizeLayout
                        if (sizeText != null) {
                            drawText(textLayoutResult = sizeText, topLeft = tile.sizePos)
                        }
                    }
                }
            }
        }

        // Virtual TalkBack semantics overlays (pass-through for normal touch/double-tap)
        preparedTiles.forEach { tile ->
            val tileW = with(density) { tile.rect.width.coerceAtLeast(1f).toDp() }
            val tileH = with(density) { tile.rect.height.coerceAtLeast(1f).toDp() }
            Box(
                modifier = Modifier
                    .offset { IntOffset(tile.rect.left.roundToInt(), tile.rect.top.roundToInt()) }
                    .size(width = tileW, height = tileH)
                    .semantics(mergeDescendants = true) {
                        contentDescription = tile.a11yDescription
                        role = Role.Button
                        onClick(label = tile.rect.item.name) {
                            onSelectItem(tile.rect.item)
                            true
                        }
                    },
            )
        }
    }
}

private data class TreemapMetrics(
    val gapPx: Float,
    val cornerPx: Float,
    val strokePx: Float,
    val thinBorderPx: Float,
    val tabHeightPx: Float,
    val padXPx: Float,
    val padYPx: Float,
    val titleTopOffsetPx: Float,
    val metaGapPx: Float,
    val metaMinHeightPx: Float,
)

private fun hitTest(rects: List<TreemapRect>, offset: Offset): TreemapRect? {
    for (i in rects.lastIndex downTo 0) {
        val r = rects[i]
        if (offset.x in r.left..r.right && offset.y in r.top..r.bottom) {
            return r
        }
    }
    return null
}

private fun heatColor(sizeBytes: Long, maxSizeBytes: Long, palette: SenseiPalette): Color {
    val ratio = sqrt((sizeBytes.toDouble() / maxSizeBytes.toDouble()).coerceIn(0.0, 1.0)).toFloat()
    return when {
        ratio < 0.35f -> lerp(palette.heatLow, palette.heatMid, ratio / 0.35f)
        ratio < 0.70f -> lerp(palette.heatMid, palette.heatHigh, (ratio - 0.35f) / 0.35f)
        else -> lerp(palette.heatHigh, palette.heatMax, (ratio - 0.70f) / 0.30f)
    }
}
