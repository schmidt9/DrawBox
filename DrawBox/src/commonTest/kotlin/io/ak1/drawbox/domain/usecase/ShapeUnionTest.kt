package io.ak1.drawbox.domain.usecase

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.ShapeType
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Regression tests for curve fidelity in Union. Skiko reports conic arcs
 * (circles/ovals) as weighted quadratics; ignoring the rational weight bulges
 * the surviving arc by several pixels.
 */
class ShapeUnionTest {

    private val cx = 100f
    private val cy = 100f
    private val radius = 50f

    private fun circle() = Element.Shape(
        id = "c",
        shapeType = ShapeType.CIRCLE,
        points = listOf(Offset(cx - radius, cy), Offset(cx + radius, cy)),
        strokeColor = Color.Black,
        fillColor = Color.Blue,
        strokeWidth = 2f,
    )

    private fun rect(id: String, l: Float, t: Float, r: Float, b: Float) = Element.Shape(
        id = id,
        shapeType = ShapeType.RECTANGLE,
        points = listOf(Offset(l, t), Offset(r, b)),
        strokeColor = Color.Black,
        fillColor = Color.Red,
        strokeWidth = 2f,
    )

    private fun radialDeviation(point: Offset): Float =
        abs(hypot(point.x - cx, point.y - cy) - radius)

    @Test
    fun unionWithContainedRectangleKeepsTheCircleExact() {
        val contours = unionContours(
            listOf(circle(), rect("r", cx - 10f, cy - 10f, cx + 10f, cy + 10f)),
        )!!
        val points = contours.flatten()

        assertEquals(1, contours.size)
        assertEquals(1, contours.count { it.size >= 3 })
        assertTrue(contourArea(points) > 0f)
        val maxDeviation = points.maxOf { radialDeviation(it) }
        assertTrue(
            maxDeviation < 0.05f,
            "circle arc deviates by $maxDeviation px (${points.size} vertices)",
        )
        assertEquals(cx - radius, points.minOf { it.x }, 0.05f)
        assertEquals(cx + radius, points.maxOf { it.x }, 0.05f)
    }

    @Test
    fun unionWithOverlappingRectangleKeepsTheFreeArcCircular() {
        // The rectangle covers the right half (x >= cx); the left semicircle
        // stays on the union perimeter.
        val contours = unionContours(
            listOf(circle(), rect("r", cx, cy - 60f, cx + 80f, cy + 60f)),
        )!!
        val points = contours.flatten()

        val bounds = listOf(
            points.minOf { it.x },
            points.minOf { it.y },
            points.maxOf { it.x },
            points.maxOf { it.y },
        )
        assertEquals(cx - radius, bounds[0], 0.1f)
        assertEquals(cy - 60f, bounds[1], 0.1f)
        assertEquals(cx + 80f, bounds[2], 0.1f)
        assertEquals(cy + 60f, bounds[3], 0.1f)

        // Cardinal points of the surviving left semicircle are exact vertices.
        assertTrue(points.any { hypot(it.x - (cx - radius), it.y - cy) < 0.05f })
        assertTrue(points.any { hypot(it.x - cx, it.y - (cy - radius)) < 0.05f })
        assertTrue(points.any { hypot(it.x - cx, it.y - (cy + radius)) < 0.05f })

        // Every point that lies on the circle (rather than on the rectangle
        // outline) must be radially exact.
        val arcPoints = points.filter { radialDeviation(it) < 1f }
        assertTrue(arcPoints.size >= 20, "only ${arcPoints.size} arc vertices")
        val maxDeviation = arcPoints.maxOf { radialDeviation(it) }
        assertTrue(
            maxDeviation < 0.05f,
            "free arc deviates by $maxDeviation px (${arcPoints.size} vertices)",
        )
    }
}
