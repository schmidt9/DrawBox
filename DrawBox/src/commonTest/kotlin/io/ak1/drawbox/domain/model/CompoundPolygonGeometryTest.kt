package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import io.ak1.drawbox.domain.usecase.UseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CompoundPolygonGeometryTest {

    private val outer = listOf(
        Offset(0f, 0f),
        Offset(100f, 0f),
        Offset(100f, 100f),
        Offset(0f, 100f),
    )
    private val hole = listOf(
        Offset(30f, 30f),
        Offset(70f, 30f),
        Offset(70f, 70f),
        Offset(30f, 70f),
    )

    private fun compound(
        contours: List<List<Offset>> = listOf(outer, hole),
        fill: Color? = Color.Blue,
    ): Element.Shape = Element.Shape(
        id = "p",
        shapeType = ShapeType.POLYGON,
        points = outer,
        contours = contours,
        strokeColor = Color.Black,
        fillColor = fill,
        strokeWidth = 1f,
    )

    @Test
    fun boundsIncludeEveryContour() {
        val detached = listOf(
            Offset(200f, 0f),
            Offset(240f, 0f),
            Offset(240f, 40f),
            Offset(200f, 40f),
        )
        val bounds = compound(listOf(outer, hole, detached)).bounds()
        assertEquals(0f, bounds.left, 0.001f)
        assertEquals(0f, bounds.top, 0.001f)
        assertEquals(240f, bounds.right, 0.001f)
        assertEquals(100f, bounds.bottom, 0.001f)
    }

    @Test
    fun fillHitTestUsesEvenOddAcrossContours() {
        val shape = compound()
        assertTrue(shape.hitTest(Offset(10f, 10f), tolerance = 1f))
        // Inside both the outer and the hole ring: even, therefore empty.
        assertFalse(shape.hitTest(Offset(50f, 50f), tolerance = 1f))
        assertFalse(shape.hitTest(Offset(-20f, -20f), tolerance = 1f))
    }

    @Test
    fun strokeOnlyCompoundHitsOnlyItsEdges() {
        val shape = compound(fill = null)
        assertFalse(shape.hitTest(Offset(50f, 50f), tolerance = 1f))
        assertTrue(shape.hitTest(Offset(30.5f, 50f), tolerance = 1f))
        assertTrue(shape.hitTest(Offset(0.5f, 50f), tolerance = 1f))
    }

    @Test
    fun translateMovesContoursAndFallbackPoints() {
        val moved = compound().translate(Offset(10f, 20f)) as Element.Shape
        assertEquals(Offset(10f, 20f), moved.contours.first().first())
        assertEquals(moved.contours.first(), moved.points)
    }

    @Test
    fun withBoundsScalesContoursAndFallbackPoints() {
        val scaled = compound()
            .withBounds(Rect(0f, 0f, 200f, 200f)) as Element.Shape
        assertEquals(Offset(0f, 0f), scaled.contours.first()[0])
        assertEquals(200f, scaled.contours.first()[2].x, 0.001f)
        assertEquals(200f, scaled.contours.first()[2].y, 0.001f)
        assertEquals(60f, scaled.contours[1][0].x, 0.001f)
        assertEquals(60f, scaled.contours[1][0].y, 0.001f)
        assertEquals(scaled.contours.first(), scaled.points)
    }

    @Test
    fun replacingPointsDropsCompoundGeometry() {
        val useCase = UseCase()
        val updated = useCase.setElementPoints(
            listOf(compound()),
            "p",
            listOf(Offset(0f, 0f), Offset(50f, 50f)),
        ).single() as Element.Shape
        assertTrue(updated.contours.isEmpty())
        assertEquals(listOf(Offset(0f, 0f), Offset(50f, 50f)), updated.points)
    }
}
