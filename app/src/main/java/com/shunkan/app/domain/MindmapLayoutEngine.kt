package com.shunkan.app.domain

import com.shunkan.app.data.mindmap.MindmapTreeNode
import kotlin.math.max

data class PlacedMindmapNode(
    val id: String,
    val isBase: Boolean,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val depth: Int,
    val colorDepth: Int
) {
    val left: Float get() = x - width / 2f
    val right: Float get() = x + width / 2f
    val top: Float get() = y - height / 2f
    val bottom: Float get() = y + height / 2f
}

data class PlacedTreeEdge(
    val fromId: String,
    val toId: String,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float
)

data class MindmapLayoutResult(
    val nodes: Map<String, PlacedMindmapNode>,
    val treeEdges: List<PlacedTreeEdge>,
    val worldWidth: Float,
    val worldHeight: Float
)

/**
 * Pure bottom-up tidy tree layout for a single radical/component mind map with
 * generous vertical row spacing so each label cleanly belongs to its own square tile.
 */
object MindmapLayoutEngine {
    const val TILE_SIZE = 48f
    const val BASE_WIDTH = 92f
    const val BASE_HEIGHT = 38f
    const val COL_GAP = 136f
    const val ROW_GAP = 88f
    const val LABEL_CLEARANCE_TOP = 24f
    const val CANVAS_PADDING = 56f

    private data class LocalNode(
        val id: String,
        val isBase: Boolean,
        val localX: Float,
        val localY: Float,
        val width: Float,
        val height: Float,
        val depth: Int,
        val colorDepth: Int
    )

    fun layoutTree(root: MindmapTreeNode): MindmapLayoutResult {
        val localNodes = mutableListOf<LocalNode>()
        val rawEdges = mutableListOf<Pair<String, String>>()
        var cursorY = CANVAS_PADDING + LABEL_CLEARANCE_TOP + TILE_SIZE / 2f

        fun visit(
            node: MindmapTreeNode,
            depth: Int,
            nextColorDepth: Int
        ): Float {
            val w = if (node.isBase) BASE_WIDTH else TILE_SIZE
            val h = if (node.isBase) BASE_HEIGHT else TILE_SIZE
            val x = depth * COL_GAP
            val colorDepth = if (node.isBase) 0 else nextColorDepth
            val childColorDepth = if (node.isBase) 0 else colorDepth + 1

            val y = if (node.children.isEmpty()) {
                val leafY = cursorY
                cursorY += ROW_GAP
                leafY
            } else {
                val childYs = node.children.map { child ->
                    visit(child, depth + 1, childColorDepth)
                }
                val midY = (childYs.first() + childYs.last()) / 2f
                for (child in node.children) {
                    rawEdges.add(node.id to child.id)
                }
                midY
            }

            localNodes.add(
                LocalNode(
                    id = node.id,
                    isBase = node.isBase,
                    localX = x,
                    localY = y,
                    width = w,
                    height = h,
                    depth = depth,
                    colorDepth = colorDepth
                )
            )
            return y
        }

        visit(root, depth = 0, nextColorDepth = 0)

        val minLeft = localNodes.minOf { it.localX - it.width / 2f }
        val xShift = CANVAS_PADDING - minLeft

        val placedNodes = LinkedHashMap<String, PlacedMindmapNode>(localNodes.size)
        var maxRight = 0f
        var maxBottom = 0f
        for (ln in localNodes) {
            val placed = PlacedMindmapNode(
                id = ln.id,
                isBase = ln.isBase,
                x = xShift + ln.localX,
                y = ln.localY,
                width = ln.width,
                height = ln.height,
                depth = ln.depth,
                colorDepth = ln.colorDepth
            )
            placedNodes[placed.id] = placed
            maxRight = max(maxRight, placed.right)
            maxBottom = max(maxBottom, placed.bottom)
        }

        val treeEdges = rawEdges.mapNotNull { (fromId, toId) ->
            val from = placedNodes[fromId] ?: return@mapNotNull null
            val to = placedNodes[toId] ?: return@mapNotNull null
            PlacedTreeEdge(
                fromId = fromId,
                toId = toId,
                x1 = from.right,
                y1 = from.y,
                x2 = to.left,
                y2 = to.y
            )
        }

        return MindmapLayoutResult(
            nodes = placedNodes,
            treeEdges = treeEdges,
            worldWidth = max(240f, maxRight + CANVAS_PADDING),
            worldHeight = max(240f, maxBottom + CANVAS_PADDING)
        )
    }
}
