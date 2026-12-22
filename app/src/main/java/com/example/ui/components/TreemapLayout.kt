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

    private const val MAX_DIRECT_TILES = 28

    fun compute(
        rawItems: List<TreemapItem>,
        width: Float,
        height: Float,
    ): List<TreemapRect> {
        if (rawItems.isEmpty() || width <= 1f || height <= 1f) return emptyList()

        val sorted = rawItems.filter { it.sizeBytes > 0L }.sortedByDescending { it.sizeBytes }
        if (sorted.isEmpty()) return emptyList()

        val items = if (sorted.size > MAX_DIRECT_TILES) {
            val head = sorted.take(MAX_DIRECT_TILES - 1)
            val tail = sorted.drop(MAX_DIRECT_TILES - 1)
            val tailBytes = tail.sumOf { it.sizeBytes }
            val tailCategory = tail.groupBy { it.dominantCategory }
                .maxByOrNull { (_, list) -> list.sumOf { it.sizeBytes } }?.key ?: FileCategory.OTHER
            head + TreemapItem(
                id = "__other_group__",
                name = "+${tail.size} smaller",
                sizeBytes = tailBytes,
                isFolder = false,
                dominantCategory = tailCategory,
                childCount = tail.size,
            )
        } else {
            sorted
        }

        val totalSize = items.sumOf { it.sizeBytes }.toDouble()
        if (totalSize <= 0.0) return emptyList()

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
        return output
    }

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
