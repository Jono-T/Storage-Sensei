package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FormatUtils
import com.example.data.TreemapColorMode
import com.example.data.TreemapItem
import com.example.data.TreemapRect
import com.example.ui.theme.HeatHighDark
import com.example.ui.theme.HeatLowDark
import com.example.ui.theme.HeatMaxDark
import com.example.ui.theme.HeatMidDark
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSenseiPalette
import kotlin.math.max
import kotlin.math.sqrt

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
    val textMeasurer = rememberTextMeasurer()
    val highlightColor = MaterialTheme.colorScheme.onBackground

    BoxWithConstraints(
        modifier = modifier
            .semantics { contentDescription = contentDescriptionText }
            .testTag("treemap_canvas"),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val gapPx = with(density) { 2.5.dp.toPx() }
        val cornerPx = with(density) { 8.dp.toPx() }
        val strokePx = with(density) { 2.dp.toPx() }
        val thinBorderPx = with(density) { 1.dp.toPx() }

        val rects = remember(items, widthPx, heightPx) {
            TreemapLayout.compute(items, widthPx, heightPx)
        }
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

            for (rect in rects) {
                val inset = gapPx * 0.5f
                val left = rect.left + inset
                val top = rect.top + inset
                val w = (rect.width - gapPx).coerceAtLeast(0f)
                val h = (rect.height - gapPx).coerceAtLeast(0f)
                if (w < 2f || h < 2f) continue

                val isSelected = rect.item.id == selectedItemId
                val baseColor = when (colorMode) {
                    TreemapColorMode.BY_TYPE -> palette.colorFor(rect.item.dominantCategory)
                    TreemapColorMode.BY_SIZE -> heatColor(rect.item.sizeBytes, maxItemSize, palette.isDark)
                }

                val fillTop = if (palette.isDark) {
                    baseColor.copy(alpha = if (isSelected) 0.96f else if (rect.item.isFolder) 0.34f else 0.72f)
                } else {
                    baseColor.copy(alpha = if (isSelected) 0.95f else if (rect.item.isFolder) 0.24f else 0.80f)
                }
                val fillBottom = if (palette.isDark) {
                    baseColor.copy(alpha = if (isSelected) 0.78f else if (rect.item.isFolder) 0.20f else 0.50f)
                } else {
                    baseColor.copy(alpha = if (isSelected) 0.78f else if (rect.item.isFolder) 0.14f else 0.62f)
                }

                val radius = CornerRadius(
                    x = cornerPx.coerceAtMost(w * 0.25f),
                    y = cornerPx.coerceAtMost(h * 0.25f),
                )

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(fillTop, fillBottom),
                        startY = top,
                        endY = top + h,
                    ),
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = radius,
                )

                // Folder structural cue: subtle top-left corner tab indicator
                if (rect.item.isFolder && w > 28f && h > 22f) {
                    val tabW = (w * 0.32f).coerceIn(18f, 46f)
                    val tabH = with(density) { 4.dp.toPx() }
                    val tabPath = Path().apply {
                        moveTo(left + radius.x * 0.6f, top + 1f)
                        lineTo(left + tabW, top + 1f)
                        lineTo(left + tabW - tabH, top + tabH + 1f)
                        lineTo(left + radius.x * 0.6f, top + tabH + 1f)
                        close()
                    }
                    drawPath(path = tabPath, color = baseColor.copy(alpha = if (isSelected) 1f else 0.85f))
                }

                // Crisp border (stronger when selected or for folders)
                drawRoundRect(
                    color = when {
                        isSelected -> highlightColor
                        rect.item.isFolder -> baseColor.copy(alpha = 0.70f)
                        else -> baseColor.copy(alpha = 0.28f)
                    },
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = radius,
                    style = Stroke(width = if (isSelected) strokePx else thinBorderPx),
                )

                // Label text clipped cleanly inside tile bounds
                val padX = with(density) { 7.dp.toPx() }
                val padY = with(density) { 6.dp.toPx() }
                val availW = (w - padX * 2f).toInt()
                val availH = (h - padY * 2f).toInt()

                if (availW >= 44 && availH >= 26) {
                    val textColor = when {
                        palette.isDark -> Color(0xFFF8FAFC)
                        rect.item.isFolder && !isSelected -> Color(0xFF0F172A)
                        else -> Color.White
                    }
                    val subTextColor = textColor.copy(alpha = 0.82f)
                    val titleSizeSp = when {
                        w > 220f && h > 110f -> 13.5f
                        w > 130f && h > 70f -> 12f
                        else -> 10.5f
                    }
                    val titleResult = textMeasurer.measure(
                        text = rect.item.name,
                        style = titleStyleBase.copy(
                            color = textColor,
                            fontSize = titleSizeSp.sp,
                        ),
                        maxLines = if (availH > 64) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = max(1, availW)),
                    )

                    clipRect(
                        left = left + padX * 0.6f,
                        top = top + padY * 0.6f,
                        right = left + w - padX * 0.6f,
                        bottom = top + h - padY * 0.6f,
                    ) {
                        val titleY = top + padY + (if (rect.item.isFolder && h > 36f) with(density) { 2.dp.toPx() } else 0f)
                        drawText(
                            textLayoutResult = titleResult,
                            topLeft = Offset(left + padX, titleY),
                        )

                        val nextY = titleY + titleResult.size.height + with(density) { 2.dp.toPx() }
                        if (nextY + with(density) { 14.dp.toPx() } < top + h - padY * 0.5f) {
                            val metaLabel = if (rect.item.isFolder) {
                                "${FormatUtils.formatBytes(rect.item.sizeBytes)} · ${rect.item.childCount}"
                            } else {
                                FormatUtils.formatBytes(rect.item.sizeBytes)
                            }
                            val sizeResult = textMeasurer.measure(
                                text = metaLabel,
                                style = sizeStyleBase.copy(color = subTextColor),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = max(1, availW)),
                            )
                            drawText(
                                textLayoutResult = sizeResult,
                                topLeft = Offset(left + padX, nextY),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun hitTest(rects: List<TreemapRect>, offset: Offset): TreemapRect? {
    for (i in rects.lastIndex downTo 0) {
        val r = rects[i]
        if (offset.x in r.left..r.right && offset.y in r.top..r.bottom) {
            return r
        }
    }
    return null
}

private fun heatColor(sizeBytes: Long, maxSizeBytes: Long, isDark: Boolean): Color {
    val ratio = sqrt((sizeBytes.toDouble() / maxSizeBytes.toDouble()).coerceIn(0.0, 1.0)).toFloat()
    val c0 = if (isDark) HeatLowDark else Color(0xFF0E7490)
    val c1 = if (isDark) HeatMidDark else Color(0xFF0D9488)
    val c2 = if (isDark) HeatHighDark else Color(0xFFD97706)
    val c3 = if (isDark) HeatMaxDark else Color(0xFFE11D48)
    return when {
        ratio < 0.35f -> lerp(c0, c1, ratio / 0.35f)
        ratio < 0.70f -> lerp(c1, c2, (ratio - 0.35f) / 0.35f)
        else -> lerp(c2, c3, (ratio - 0.70f) / 0.30f)
    }
}
