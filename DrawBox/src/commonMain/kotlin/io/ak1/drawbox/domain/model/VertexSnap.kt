package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Vertices a dimension may snap to. Only real outline corners and endpoints
 * count; there is no persistence or binding — this returns a point to assign
 * once, during the gesture.
 */
fun collectSnapVertices(
    elements: List<Element>,
    excludedIds: Set<String> = emptySet(),
    hiddenIds: Set<String> = emptySet(),
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): List<Offset> {
    val result = ArrayList<Offset>()

    fun localVertices(element: Element): List<Offset> = when (element) {
        is Element.Shape -> when (element.shapeType) {
            ShapeType.LINE, ShapeType.ARROW -> {
                if (element.points.size >= 2) listOf(element.points.first(), element.points.last()) else emptyList()
            }
            ShapeType.POLYGON -> element.polygonContours().flatten()
            ShapeType.RECTANGLE -> {
                if (element.points.size >= 2) {
                    val a = element.points.first()
                    val b = element.points.last()
                    val l = min(a.x, b.x); val t = min(a.y, b.y)
                    val r = max(a.x, b.x); val bo = max(a.y, b.y)
                    listOf(Offset(l, t), Offset(r, t), Offset(r, bo), Offset(l, bo))
                } else emptyList()
            }
            ShapeType.TRIANGLE -> {
                if (element.points.size >= 2) {
                    val a = element.points.first()
                    val b = element.points.last()
                    val l = min(a.x, b.x); val t = min(a.y, b.y)
                    val r = max(a.x, b.x); val bo = max(a.y, b.y)
                    listOf(Offset((l + r) * 0.5f, t), Offset(r, bo), Offset(l, bo))
                } else emptyList()
            }
            // A circle has no corners; its bounding-box corners are not part
            // of the shape and make unintuitive snap targets.
            ShapeType.CIRCLE -> emptyList()
        }
        is Element.Image -> if (element.points.size >= 2) {
            val a = element.points.first()
            val b = element.points.last()
            listOf(a, Offset(b.x, a.y), b, Offset(a.x, b.y))
        } else emptyList()
        is Element.Text -> element.bounds().let { b ->
            listOf(b.topLeft, Offset(b.right, b.top), b.bottomRight, Offset(b.left, b.bottom))
        }
        is Element.Path -> when {
            element.samples.isEmpty() -> emptyList()
            element.samples.size == 1 -> listOf(element.samples.first().position)
            else -> listOf(element.samples.first().position, element.samples.last().position)
        }
        is Element.Dimension -> {
            val g = element.layout(formatter)
            g.arrowStart + g.arrowEnd + listOf(element.start, element.end)
        }
        is Element.Group -> emptyList()
    }

    fun visit(element: Element, outer: (Offset) -> Offset) {
        if (element.id in excludedIds || element.id in hiddenIds) return
        val own: (Offset) -> Offset = { point ->
            val rotated = if (element.rotation != 0f) {
                rotateAround(point, element.bounds().center, element.rotation)
            } else point
            outer(rotated)
        }
        if (element is Element.Group) {
            element.children.forEach { visit(it, own) }
        } else {
            localVertices(element).forEach { result += own(it) }
        }
    }

    elements.forEach { visit(it) { p -> p } }
    return result
}

/** Nearest target within [threshold], or null. */
fun nearestSnapVertex(
    pointer: Offset,
    targets: List<Offset>,
    threshold: Float,
): Offset? {
    var best: Offset? = null
    var bestDistance = threshold
    targets.forEach { target ->
        val dx = target.x - pointer.x
        val dy = target.y - pointer.y
        val d = sqrt(dx * dx + dy * dy)
        if (d <= bestDistance) {
            bestDistance = d
            best = target
        }
    }
    return best
}
