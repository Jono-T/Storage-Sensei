package com.example.ui.components

import com.example.data.FileCategory
import com.example.data.TreemapItem
import com.example.data.TreemapRect
import kotlin.math.max
import kotlin.math.min

/**
 * Bruls-Huizing-van Wijk Squarified Treemap layout algorithm.
 * Produces balanced, low-aspect-ratio rectangles proportional to item byte size.
 */
object TreemapLayout {

    const val OTHER_GROUP_ID = "__other_group__"
    const val MAX_DIRECT_TILES = 28
    const val MIN_TILE_SHARE = 0.01

    data class TreemapResult(
        val rects: List<TreemapRect>,
        val overflowItems: List<TreemapItem>,
    )

    private data class Partition(
        val kept: List<TreemapItem>,
        val overflow: List<TreemapItem>,
    )

    private fun partitionItems(rawItems: List<TreemapItem>): Partition {
        val sorted = rawItems.filter { it.sizeBytes > 0L }.sortedByDescending { it.sizeBytes }
        if (sorted.isEmpty()) return Partition(emptyList(), emptyList())
        val total = sorted.sumOf { it.sizeBytes }.toDouble()
        if (total <= 0.0) return Partition(emptyList(), emptyList())

        val minBytes = total * MIN_TILE_SHARE
        val kept = ArrayList<TreemapItem>(minOf(sorted.size, MAX_DIRECT_TILES))
        val overflow = ArrayList<TreemapItem>()

        for (i in sorted.indices) {
            val item = sorted[i]
            val tooMany = kept.size >= MAX_DIRECT_TILES - 1 && i < sorted.lastIndex
            val tooSmall = item.sizeBytes < minBytes && kept.isNotEmpty()
            if (tooMany || tooSmall) {
                overflow.add(item)
            } else {
                kept.add(item)
            }
        }
        // Don't wrap a single tiny item into "Other (1 item)" — just show it directly.
        if (overflow.size == 1 && kept.size < MAX_DIRECT_TILES) {
            kept.add(overflow.removeAt(0))
        }
        return Partition(kept, overflow)
    }

    fun compute(
        rawItems: List<TreemapItem>,
        width: Float,
        height: Float,
    ): List<TreemapRect> = computeWithOverflow(rawItems, width, height).rects

    fun computeWithOverflow(
        rawItems: List<TreemapItem>,
        width: Float,
        height: Float,
        otherLabel: (Int) -> String = { "+$it smaller" },
    ): TreemapResult {
        if (rawItems.isEmpty() || width <= 1f || height <= 1f) {
            return TreemapResult(emptyList(), emptyList())
        }

        val partition = partitionItems(rawItems)
        if (partition.kept.isEmpty()) return TreemapResult(emptyList(), emptyList())

        val overflowItems = partition.overflow
        val items = if (overflowItems.isNotEmpty()) {
            val tailBytes = overflowItems.sumOf { it.sizeBytes }
            val tailCategory = overflowItems.groupBy { it.dominantCategory }
                .maxByOrNull { (_, list) -> list.sumOf { it.sizeBytes } }?.key ?: FileCategory.OTHER
            partition.kept + TreemapItem(
                id = OTHER_GROUP_ID,
                name = otherLabel(overflowItems.size),
                sizeBytes = tailBytes,
                isFolder = false,
                dominantCategory = tailCategory,
                childCount = overflowItems.size,
            )
        } else {
            partition.kept
        }

        val totalSize = items.sumOf { it.sizeBytes }.toDouble()
        if (totalSize <= 0.0) return TreemapResult(emptyList(), emptyList())

        val totalArea = width.toDouble() * height.toDouble()
        val nodes = items.map { item ->
            WeightedNode(item = item, area = (item.sizeBytes.toDouble() / totalSize) * totalArea)
        }

        val output = ArrayList<TreemapRect>(nodes.size)
        squarify(
            remaining = nodes,
            currentRow = mutableListOf(),
            rx = 0.0,
            ry = 0.0,
            rw = width.toDouble(),
            rh = height.toDouble(),
            out = output,
        )
        return TreemapResult(output, overflowItems)
    }

    fun getOverflowItems(rawItems: List<TreemapItem>): List<TreemapItem> = partitionItems(rawItems).overflow

    private data class WeightedNode(
        val item: TreemapItem,
        val area: Double,
    )

    private fun squarify(
        remaining: List<WeightedNode>,
        currentRow: MutableList<WeightedNode>,
        rx: Double,
        ry: Double,
        rw: Double,
        rh: Double,
        out: MutableList<TreemapRect>,
    ) {
        var x = rx
        var y = ry
        var w = rw
        var h = rh
        var idx = 0

        while (idx < remaining.size) {
            val node = remaining[idx]
            val shortSide = min(w, h)
            if (shortSide <= 0.0) break

            if (currentRow.isEmpty()) {
                currentRow.add(node)
                idx++
            } else {
                val currentWorst = worstAspectRatio(currentRow, shortSide)
                currentRow.add(node)
                val nextWorst = worstAspectRatio(currentRow, shortSide)
                if (nextWorst <= currentWorst) {
                    idx++
                } else {
                    currentRow.removeAt(currentRow.lastIndex)
                    val laidOut = layoutRow(currentRow, x, y, w, h, out)
                    x = laidOut.x
                    y = laidOut.y
                    w = laidOut.w
                    h = laidOut.h
                    currentRow.clear()
                }
            }
        }

        if (currentRow.isNotEmpty() && w > 0.0 && h > 0.0) {
            layoutRow(currentRow, x, y, w, h, out)
            currentRow.clear()
        }
    }

    private fun worstAspectRatio(row: List<WeightedNode>, side: Double): Double {
        if (row.isEmpty() || side <= 0.0) return Double.MAX_VALUE
        var sum = 0.0
        var maxArea = 0.0
        var minArea = Double.MAX_VALUE
        for (n in row) {
            sum += n.area
            if (n.area > maxArea) maxArea = n.area
            if (n.area < minArea) minArea = n.area
        }
        if (sum <= 0.0 || minArea <= 0.0) return Double.MAX_VALUE
        val s2 = side * side
        val sum2 = sum * sum
        return max((s2 * maxArea) / sum2, sum2 / (s2 * minArea))
    }

    private data class RectBounds(val x: Double, val y: Double, val w: Double, val h: Double)

    private fun layoutRow(
        row: List<WeightedNode>,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        out: MutableList<TreemapRect>,
    ): RectBounds {
        val rowSum = row.sumOf { it.area }
        if (rowSum <= 0.0) return RectBounds(x, y, w, h)

        return if (w >= h) {
            // Lay out vertically along the left edge (fixed strip width, stacked items)
            val stripWidth = (rowSum / h).coerceAtMost(w)
            var cy = y
            for (i in row.indices) {
                val node = row[i]
                val itemHeight = if (i == row.lastIndex) (y + h) - cy else (node.area / stripWidth)
                out.add(
                    TreemapRect(
                        item = node.item,
                        left = x.toFloat(),
                        top = cy.toFloat(),
                        right = (x + stripWidth).toFloat(),
                        bottom = (cy + itemHeight).toFloat(),
                    )
                )
                cy += itemHeight
            }
            RectBounds(x + stripWidth, y, (w - stripWidth).coerceAtLeast(0.0), h)
        } else {
            // Lay out horizontally along the top edge (fixed strip height, side-by-side items)
            val stripHeight = (rowSum / w).coerceAtMost(h)
            var cx = x
            for (i in row.indices) {
                val node = row[i]
                val itemWidth = if (i == row.lastIndex) (x + w) - cx else (node.area / stripHeight)
                out.add(
                    TreemapRect(
                        item = node.item,
                        left = cx.toFloat(),
                        top = y.toFloat(),
                        right = (cx + itemWidth).toFloat(),
                        bottom = (y + stripHeight).toFloat(),
                    )
                )
                cx += itemWidth
            }
            RectBounds(x, y + stripHeight, w, (h - stripHeight).coerceAtLeast(0.0))
        }
    }
}
