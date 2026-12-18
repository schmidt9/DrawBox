package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeometryTest {

    private fun pathOf(vararg pts: Pair<Float, Float>): Element.Path = Element.Path(
        samples = pts.map { Element.PathSample(Offset(it.first, it.second), 4f) },
        strokeColor = Color.Red,
        strokeWidth = 4f,
        alpha = 1f,
    )

    private fun rectShape(
        l: Float, t: Float, r: Float, b: Float,
        filled: Boolean = false,
    ): Element.Shape = Element.Shape(
        shapeType = ShapeType.RECTANGLE,
        points = listOf(Offset(l, t), Offset(r, b)),
        strokeColor = Color.Red,
        fillColor = if (filled) Color.Blue else null,
        strokeWidth = 4f,
    )

    private fun assertRectEquals(expected: Rect, actual: Rect, eps: Float = 0.5f) {
        assertTrue(abs(expected.left - actual.left) < eps, "left ${actual.left} != ${expected.left}")
        assertTrue(abs(expected.top - actual.top) < eps, "top ${actual.top} != ${expected.top}")
        assertTrue(abs(expected.right - actual.right) < eps, "right ${actual.right} != ${expected.right}")
        assertTrue(abs(expected.bottom - actual.bottom) < eps, "bottom ${actual.bottom} != ${expected.bottom}")
    }

    @Test
    fun pathBoundsCoversAllPoints() {
        val path = pathOf(0f to 0f, 10f to 20f, -5f to 30f)
        assertRectEquals(Rect(-5f, 0f, 10f, 30f), path.bounds())
    }

    @Test
    fun rectangleShapeBoundsFromCorners() {
        val s = rectShape(10f, 20f, 110f, 220f)
        assertRectEquals(Rect(10f, 20f, 110f, 220f), s.bounds())
    }

    @Test
    fun rectangleHitTestInsideForFilled() {
        val s = rectShape(0f, 0f, 100f, 50f, filled = true)
        assertTrue(s.hitTest(Offset(50f, 25f)))
    }

    @Test
    fun strokedRectangleHitsEdgeNotInterior() {
        val s = rectShape(0f, 0f, 100f, 50f, filled = false)
        assertTrue(s.hitTest(Offset(0f, 25f)))     // left edge
        assertFalse(s.hitTest(Offset(50f, 25f)))   // center, no fill
    }

    @Test
    fun circleHitTestStroked() {
        val s = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 0f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        // Circle: center (50,0), radius 50
        assertTrue(s.hitTest(Offset(0f, 0f)))      // left edge
        assertTrue(s.hitTest(Offset(50f, 50f)))    // bottom edge
        assertFalse(s.hitTest(Offset(50f, 0f)))    // center, no fill
    }

    @Test
    fun lineHitTestRespectsTolerance() {
        val line = Element.Shape(
            shapeType = ShapeType.LINE,
            points = listOf(Offset(0f, 0f), Offset(100f, 0f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        assertTrue(line.hitTest(Offset(50f, 1f)))    // on the line
        assertTrue(line.hitTest(Offset(50f, 5f)))    // within tolerance + stroke
        assertFalse(line.hitTest(Offset(50f, 50f)))  // way off
    }

    @Test
    fun rotatedRectangleHitTestInverseRotates() {
        val s = rectShape(0f, 0f, 100f, 50f, filled = true).copy(rotation = 90f)
        // Original bbox is (0,0)..(100,50), center (50,25).
        // After +90° rotation (clockwise in screen coords), a point that was at
        // (50,25) is still the center, hence still hit.
        assertTrue(s.hitTest(Offset(50f, 25f)))
        // A point above center along the rotated long edge should still hit.
        // The rotated bbox extends roughly from y=-25 to y=75 around center x=50.
        assertTrue(s.hitTest(Offset(50f, -20f)))
        // A point well outside the rotated bbox.
        assertFalse(s.hitTest(Offset(200f, 25f)))
    }

    @Test
    fun topmostHitPicksHighestZIndex() {
        val low = rectShape(0f, 0f, 100f, 100f, filled = true).copy(zIndex = 0, id = "low")
        val high = rectShape(0f, 0f, 100f, 100f, filled = true).copy(zIndex = 5, id = "high")
        val pick = topmostHit(listOf(low, high), Offset(50f, 50f))
        assertNotNull(pick)
        assertEquals("high", pick.id)
    }

    @Test
    fun topmostHitReturnsNullOnMiss() {
        val s = rectShape(0f, 0f, 10f, 10f, filled = true)
        assertNull(topmostHit(listOf(s), Offset(500f, 500f)))
    }

    @Test
    fun translateMovesAllPoints() {
        val path = pathOf(0f to 0f, 10f to 20f)
        val moved = path.translate(Offset(5f, -5f)) as Element.Path
        assertEquals(Offset(5f, -5f), moved.samples[0].position)
        assertEquals(Offset(15f, 15f), moved.samples[1].position)
        assertEquals(0f, moved.rotation, "translate must not change rotation")
    }

    @Test
    fun withBoundsScalesPathPointsLinearly() {
        val path = pathOf(0f to 0f, 100f to 100f)
        val resized = path.withBounds(Rect(0f, 0f, 200f, 50f)) as Element.Path
        assertEquals(Offset(0f, 0f), resized.samples[0].position)
        assertEquals(Offset(200f, 50f), resized.samples[1].position)
    }

    @Test
    fun withBoundsMovesShapeCornersPreservingOrientation() {
        val s = rectShape(0f, 0f, 100f, 100f)
        val resized = s.withBounds(Rect(50f, 50f, 250f, 150f)) as Element.Shape
        assertEquals(Offset(50f, 50f), resized.points[0])
        assertEquals(Offset(250f, 150f), resized.points[1])
    }

    @Test
    fun withRotationSetsAbsoluteAngle() {
        val s = rectShape(0f, 0f, 100f, 100f)
        val rotated = s.withRotation(45f) as Element.Shape
        assertEquals(45f, rotated.rotation)
    }

    @Test
    fun resizeBoundsDragsCornerAnchorsOpposite() {
        val original = Rect(0f, 0f, 100f, 50f)
        // Drag TopLeft corner to (-10, -20): bottom-right stays anchored.
        val resized = resizeBounds(original, 0f, ResizeHandle.TopLeft, Offset(-10f, -20f))
        assertRectEquals(Rect(-10f, -20f, 100f, 50f), resized)
    }

    @Test
    fun resizeBoundsNormalizesInversion() {
        val original = Rect(0f, 0f, 100f, 50f)
        // Drag TopLeft past BottomRight → coords swap; normalized rect must remain valid.
        val resized = resizeBounds(original, 0f, ResizeHandle.TopLeft, Offset(150f, 80f))
        assertTrue(resized.right >= resized.left)
        assertTrue(resized.bottom >= resized.top)
    }

    @Test
    fun resizeBoundsStopsAtMinimumInsteadOfInverting() {
        val original = Rect(0f, 0f, 100f, 50f)

        val resized = resizeBounds(
            original,
            0f,
            ResizeHandle.TopLeft,
            Offset(150f, 80f),
            minSize = 10f,
        )

        assertRectEquals(Rect(90f, 40f, 100f, 50f), resized)
    }

    @Test
    fun edgeResizeClampsToMinimumSize() {
        val shape = rectShape(0f, 0f, 200f, 100f)

        val newBounds = resizeBoundsForElement(
            shape,
            ResizeHandle.Right,
            Offset(-100f, 50f),
            minSize = 20f,
        )

        assertRectEquals(Rect(0f, 0f, 20f, 100f), newBounds)
    }

    @Test
    fun cornerResizeRespectsMinimumSize() {
        val shape = rectShape(0f, 0f, 200f, 100f)

        val newBounds = resizeBoundsForElement(
            shape,
            ResizeHandle.BottomRight,
            Offset(-100f, -100f),
            minSize = 20f,
        )

        // Aspect ratio stays 2:1 and the minimum height (20) wins.
        assertRectEquals(Rect(0f, 0f, 40f, 20f), newBounds)
    }

    @Test
    fun cornerResizeDoesNotForceTinyShapeToGrow() {
        val shape = rectShape(0f, 0f, 4f, 2f)

        val newBounds = resizeBoundsForElement(
            shape,
            ResizeHandle.BottomRight,
            Offset(0f, 0f),
            minSize = 20f,
        )

        assertRectEquals(Rect(0f, 0f, 4f, 2f), newBounds)
    }

    @Test
    fun circleBoundsInscribesCircleNotChordOfPoints() {
        // Diameter from (0,0) to (100,100): center (50,50), radius 50√2 ≈ 70.71.
        // The bbox of the two points is 100×100, but the circle is wider.
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 100f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val r = circle.bounds()
        val expectedRadius = 50f * kotlin.math.sqrt(2f)
        assertRectEquals(
            expected = Rect(50f - expectedRadius, 50f - expectedRadius,
                            50f + expectedRadius, 50f + expectedRadius),
            actual = r,
        )
    }

    @Test
    fun circleWithBoundsBecomesOval() {
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 0f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        // A free resize honors the requested bbox exactly: the circle deforms
        // into an oval instead of snapping to the smaller dimension.
        val resized = circle.withBounds(Rect(0f, 0f, 200f, 100f)) as Element.Shape
        val newBounds = resized.bounds()
        assertEquals(200f, newBounds.width, "width")
        assertEquals(100f, newBounds.height, "height")
        assertNotNull(resized.ellipse, "deformed circle stores oval bounds")
        // Center should match the requested bounds center.
        assertEquals(100f, newBounds.center.x)
        assertEquals(50f, newBounds.center.y)
    }

    @Test
    fun circleWithSquareBoundsStaysRound() {
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 0f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val resized = circle.withBounds(Rect(0f, 0f, 150f, 150f)) as Element.Shape
        assertNull(resized.ellipse, "a square bbox keeps the circle representation")
        assertEquals(150f, resized.bounds().width)
        assertEquals(150f, resized.bounds().height)
    }

    @Test
    fun circleResizeKeepsOppositeEdgeAnchored() {
        // Circle bbox (0,0)-(100,100). Drag Right edge to x=150. Left edge
        // must stay at x=0 after withBounds is applied, and the height must
        // stay 100, producing an oval.
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 50f), Offset(100f, 50f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val newBounds = resizeBoundsForElement(
            element = circle,
            handle = ResizeHandle.Right,
            pointer = Offset(150f, 50f),
        )
        val resized = circle.withBounds(newBounds) as Element.Shape
        val finalBounds = resized.bounds()
        assertEquals(150f, finalBounds.width, "dragged width")
        assertEquals(100f, finalBounds.height, "height must not change")
        assertNotNull(resized.ellipse)
        // Left edge anchored.
        assertTrue(kotlin.math.abs(finalBounds.left - 0f) < 0.5f,
            "left ${finalBounds.left} drifted from 0")
    }

    @Test
    fun circleResizeCornerKeepsOppositeCornerAnchored() {
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 50f), Offset(100f, 50f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val newBounds = resizeBoundsForElement(
            element = circle,
            handle = ResizeHandle.BottomRight,
            pointer = Offset(150f, 130f),
        )
        val resized = circle.withBounds(newBounds) as Element.Shape
        val finalBounds = resized.bounds()
        // TopLeft must stay anchored at (0, 0).
        assertTrue(kotlin.math.abs(finalBounds.left - 0f) < 0.5f, "left drift")
        assertTrue(kotlin.math.abs(finalBounds.top - 0f) < 0.5f, "top drift")
        assertEquals(finalBounds.width, finalBounds.height, "corner resize stays square")
    }

    @Test
    fun cornerResizePreservesOvalAspectRatio() {
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 50f), Offset(200f, 50f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val oval = circle.withBounds(Rect(0f, 0f, 200f, 100f)) as Element.Shape

        // Raw drag is 300 x 250 (scales 1.5 and 2.5); height dominates, so the
        // 2:1 oval grows to 500 x 250 with the top-left anchored.
        val newBounds = resizeBoundsForElement(oval, ResizeHandle.BottomRight, Offset(300f, 250f))
        assertRectEquals(Rect(0f, 0f, 500f, 250f), newBounds)

        val resized = oval.withBounds(newBounds) as Element.Shape
        assertEquals(500f, resized.bounds().width)
        assertEquals(250f, resized.bounds().height)
    }

    @Test
    fun translateMovesOvalBounds() {
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 50f), Offset(100f, 50f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val oval = circle.withBounds(Rect(0f, 0f, 200f, 100f)) as Element.Shape
        val moved = oval.translate(Offset(30f, -10f)) as Element.Shape
        assertRectEquals(Rect(30f, -10f, 230f, 90f), moved.bounds())
        assertRectEquals(
            Rect(30f, -10f, 230f, 90f),
            assertNotNull(moved.ellipse),
        )
    }

    @Test
    fun ovalHitTestUsesEllipseBoundary() {
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 50f), Offset(100f, 50f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val oval = circle.withBounds(Rect(0f, 0f, 200f, 100f)) as Element.Shape
        // Center (100,50), rx 100, ry 50.
        assertTrue(oval.hitTest(Offset(0f, 50f)))       // left extreme
        assertTrue(oval.hitTest(Offset(200f, 50f)))     // right extreme
        assertTrue(oval.hitTest(Offset(100f, 0f)))      // top extreme
        assertTrue(oval.hitTest(Offset(100f, 100f)))    // bottom extreme
        assertFalse(oval.hitTest(Offset(100f, 50f)))    // center, stroked only
        assertFalse(oval.hitTest(Offset(0f, 0f)))       // bbox corner, outside the oval
    }

    @Test
    fun ovalSerializationRoundTrip() {
        val circle = Element.Shape(
            id = "oval",
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 50f), Offset(100f, 50f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val oval = circle.withBounds(Rect(10f, 20f, 210f, 120f)) as Element.Shape
        val json = DrawingSerializer.serialize(
            PayLoad(bgColor = Color.White, elements = listOf(oval)),
        )
        assertTrue(json.contains("\"ellipse\""))
        val loaded = DrawingSerializer.deserialize(json).elements.single()
        val loadedOval = assertIs<Element.Shape>(loaded)
        assertRectEquals(Rect(10f, 20f, 210f, 120f), loadedOval.bounds())
        assertRectEquals(Rect(10f, 20f, 210f, 120f), assertNotNull(loadedOval.ellipse))
    }

    @Test
    fun cornerResizeLocksShapeAspectRatio() {
        val shape = rectShape(0f, 0f, 200f, 100f)

        // Raw drag is 300 x 250 (scales 1.5 and 2.5); height dominates, so the
        // result keeps the 2:1 ratio at 500 x 250 with the top-left anchored.
        val newBounds = resizeBoundsForElement(shape, ResizeHandle.BottomRight, Offset(300f, 250f))

        assertRectEquals(Rect(0f, 0f, 500f, 250f), newBounds)
    }

    @Test
    fun cornerResizeFollowsTheDominantAxisWhenOneEdgeStaysPut() {
        val shape = rectShape(0f, 0f, 200f, 100f)

        // Horizontal corner drag: width scale 1.5 wins over the unchanged
        // height, so the 2:1 box becomes 300 x 150.
        val newBounds = resizeBoundsForElement(shape, ResizeHandle.BottomRight, Offset(300f, 100f))

        assertRectEquals(Rect(0f, 0f, 300f, 150f), newBounds)
    }

    @Test
    fun cornerResizeLocksGroupAspectRatio() {
        val group = Element.Group(children = listOf(rectShape(0f, 0f, 200f, 100f)))

        // Raw 400 x 300 (scales 2 and 3) -> 600 x 300.
        val newBounds = resizeBoundsForElement(group, ResizeHandle.BottomRight, Offset(400f, 300f))

        assertRectEquals(Rect(0f, 0f, 600f, 300f), newBounds)
    }

    @Test
    fun cornerResizeLocksImageAspectRatio() {
        val image = Element.Image(
            bytes = byteArrayOf(1),
            intrinsicSize = Size(200f, 100f),
            points = listOf(Offset(0f, 0f), Offset(200f, 100f)),
        )

        // Raw 300 x 250 (scales 1.5 and 2.5) -> 500 x 250.
        val newBounds = resizeBoundsForElement(image, ResizeHandle.BottomRight, Offset(300f, 250f))

        assertRectEquals(Rect(0f, 0f, 500f, 250f), newBounds)
    }

    @Test
    fun cornerResizeAnchorsTheOppositeCorner() {
        val shape = rectShape(0f, 0f, 200f, 100f)

        // Top-left drag: the bottom-right corner (200, 100) stays fixed.
        val newBounds = resizeBoundsForElement(shape, ResizeHandle.TopLeft, Offset(-50f, -25f))

        assertRectEquals(Rect(-50f, -25f, 200f, 100f), newBounds)
    }

    @Test
    fun edgeResizeStaysFree() {
        val shape = rectShape(0f, 0f, 200f, 100f)

        // Edge handles are not aspect-locked; only the dragged side changes.
        val newBounds = resizeBoundsForElement(shape, ResizeHandle.Right, Offset(300f, 100f))

        assertRectEquals(Rect(0f, 0f, 300f, 100f), newBounds)
    }

    @Test
    fun gridSnapRoundsResizedWidthEvenWithFractionalAnchor() {
        val shape = rectShape(15.5f, 20f, 115.5f, 70f)

        val newBounds = resizeBoundsForElement(
            shape,
            ResizeHandle.Right,
            Offset(137.3f, 45f),
            snapStep = 10f,
        )

        assertRectEquals(Rect(15.5f, 20f, 135.5f, 70f), newBounds)
    }

    @Test
    fun gridSnapRoundsLeftEdgeDimensionAnchoredRight() {
        val shape = rectShape(15.5f, 20f, 115.5f, 70f)

        val newBounds = resizeBoundsForElement(
            shape,
            ResizeHandle.Left,
            Offset(12.3f, 45f),
            snapStep = 10f,
        )

        assertRectEquals(Rect(15.5f, 20f, 115.5f, 70f), newBounds)
    }

    @Test
    fun gridSnapRoundsBothDimensionsForFreeCorner() {
        val text = Element.Text(
            text = "Hi",
            fontSize = 20f,
            color = Color.Black,
            topLeft = Offset(0f, 0f),
            wrapWidth = 100f,
            measuredHeight = 50f,
        )

        val newBounds = resizeBoundsForElement(
            text,
            ResizeHandle.BottomRight,
            Offset(138.4f, 63.2f),
            snapStep = 10f,
        )

        assertRectEquals(Rect(0f, 0f, 140f, 60f), newBounds)
    }

    @Test
    fun gridSnapAspectLockedCornerRoundsBothDimensionsToWholePixels() {
        val shape = rectShape(10.5f, 20.5f, 143.5f, 97.5f)

        val newBounds = resizeBoundsForElement(
            shape,
            ResizeHandle.BottomRight,
            Offset(160.5f, 118.5f),
            snapStep = 10f,
        )

        // Height snaps to 100 and the proportional width (133:77) is 173.
        assertRectEquals(Rect(10.5f, 20.5f, 183.5f, 120.5f), newBounds)
    }

    @Test
    fun cornerResizeLeavesTextUnlocked() {
        val text = Element.Text(
            text = "Hi",
            fontSize = 20f,
            color = Color.Black,
            topLeft = Offset(0f, 0f),
            wrapWidth = 100f,
            measuredHeight = 24f,
        )

        // Text height is renderer-owned, so its corner resize keeps the free
        // (non-proportional) behavior.
        val newBounds = resizeBoundsForElement(text, ResizeHandle.BottomRight, Offset(200f, 48f))

        assertRectEquals(Rect(0f, 0f, 200f, 48f), newBounds)
    }

    @Test
    fun rotatedCornerResizeLocksAspectRatio() {
        val shape = rectShape(0f, 0f, 200f, 100f).copy(rotation = 30f)

        val newBounds = resizeBoundsForElement(
            shape,
            ResizeHandle.BottomRight,
            Offset(300f, 300f),
        )

        assertEquals(2f, newBounds.width / newBounds.height, 0.05f)
    }

    @Test
    fun rectangleBoundsIgnoresStrayMiddlePoints() {
        // Mimics a legacy shape that recorded the cursor's whole drag path:
        // (134, 284) → (562, 1302) detour → (362, 1406) end. Renderer only uses
        // first + last, so bounds must too — width 228, not 428.
        val rect = Element.Shape(
            shapeType = ShapeType.RECTANGLE,
            points = listOf(
                Offset(134f, 284f),
                Offset(562f, 1302f),
                Offset(362f, 1406f),
            ),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        val b = rect.bounds()
        assertEquals(134f, b.left)
        assertEquals(284f, b.top)
        assertEquals(362f, b.right)
        assertEquals(1406f, b.bottom)
    }

    @Test
    fun triangleBoundaryHitsSlantNotAabbCorner() {
        // Triangle inscribed in (0,0)-(100,100). Apex (50,0), bottom corners
        // (100,100) and (0,100). The right slant runs from (50,0) to (100,100).
        // A target up-and-right of the centroid should exit on the slant, not
        // the AABB's empty top-right corner.
        val triangle = Element.Shape(
            shapeType = ShapeType.TRIANGLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 100f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        // Target far to the upper-right. The boundary point must lie ON the
        // right slant — its y must equal x along the line apex→bottom-right,
        // parameterised as y = 2*(x - 50) for x ∈ [50, 100]. We just assert
        // the point sits inside (or on) the triangle bbox AND satisfies the
        // slant equation to within rounding.
        val hit = triangle.boundaryPointToward(Offset(500f, -200f))
        assertTrue(hit.x in 50f..100f, "exit x=${hit.x} not on right half")
        assertTrue(hit.y in 0f..100f, "exit y=${hit.y} not in triangle vertical range")
        // y = 2 * (x - 50)
        val expectedY = 2f * (hit.x - 50f)
        assertTrue(kotlin.math.abs(hit.y - expectedY) < 0.5f,
            "exit (${hit.x}, ${hit.y}) not on slant (expected y≈$expectedY)")
    }

    // ============ connectorAnchor ============

    private fun assertOffsetEquals(
        expected: Offset, actual: Offset, eps: Float = 0.5f,
    ) {
        assertTrue(abs(expected.x - actual.x) < eps,
            "x ${actual.x} != ${expected.x}")
        assertTrue(abs(expected.y - actual.y) < eps,
            "y ${actual.y} != ${expected.y}")
    }

    @Test
    fun connectorAnchorRectangleEastTargetSnapsToRightMidpoint() {
        // Rect (0,0)-(100,60), center (50,30). Target far to the east.
        val rect = rectShape(0f, 0f, 100f, 60f)
        val anchor = rect.connectorAnchor(Offset(1000f, 30f))
        assertOffsetEquals(Offset(100f, 30f), anchor)
    }

    @Test
    fun connectorAnchorRectangleNorthTargetSnapsToTopMidpoint() {
        val rect = rectShape(0f, 0f, 100f, 60f)
        val anchor = rect.connectorAnchor(Offset(50f, -1000f))
        assertOffsetEquals(Offset(50f, 0f), anchor)
    }

    @Test
    fun connectorAnchorRectangleSouthwestTargetSnapsToBottomOrLeft() {
        // 100×60 rect. Target at (-50, 100): dx=-100, dy=70.
        // |dx|/50 = 2.0, |dy|/30 ≈ 2.33 → fy > fx → bottom side.
        val rect = rectShape(0f, 0f, 100f, 60f)
        val anchor = rect.connectorAnchor(Offset(-50f, 100f))
        assertOffsetEquals(Offset(50f, 60f), anchor)
    }

    @Test
    fun connectorAnchorTriangleEastTargetSnapsToRightSlantMidpoint() {
        val triangle = Element.Shape(
            shapeType = ShapeType.TRIANGLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 100f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        // Apex (50,0), br (100,100), bl (0,100). Right slant midpoint = (75, 50).
        val anchor = triangle.connectorAnchor(Offset(500f, 50f))
        assertOffsetEquals(Offset(75f, 50f), anchor)
    }

    @Test
    fun connectorAnchorTriangleSouthTargetSnapsToBottomMidpoint() {
        val triangle = Element.Shape(
            shapeType = ShapeType.TRIANGLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 100f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        // Bottom edge midpoint = (50, 100).
        val anchor = triangle.connectorAnchor(Offset(50f, 500f))
        assertOffsetEquals(Offset(50f, 100f), anchor)
    }

    @Test
    fun connectorAnchorCirclePreservesTangentBehavior() {
        // Circle points are diameter endpoints. Use a horizontal diameter so
        // radius is unambiguously 50 and bounds = (0,0)..(100,100).
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(0f, 50f), Offset(100f, 50f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
        )
        // Target due east → tangent at (100, 50).
        val anchor = circle.connectorAnchor(Offset(1000f, 50f))
        assertOffsetEquals(Offset(100f, 50f), anchor)
    }

    @Test
    fun connectorAnchorRotatedRectangleTracksTheRotatedFacingSide() {
        // 100×60 rect rotated 90° CCW around its center (50, 30).
        // In world coordinates the visual top-facing side after rotation is
        // the local LEFT side; the world right-facing side is the local TOP.
        val rect = Element.Shape(
            shapeType = ShapeType.RECTANGLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 60f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
            rotation = 90f,
        )
        // Target due east in world (relative to center (50, 30)).
        val anchor = rect.connectorAnchor(Offset(500f, 30f))
        // Local top-midpoint (50, 0) rotated 90° CCW around (50, 30):
        //   delta from pivot = (0, -30) → rotated = (30, 0) → +pivot = (80, 30).
        assertOffsetEquals(Offset(80f, 30f), anchor)
    }

    @Test
    fun connectorAnchorRotatedRectangleNorthTargetMapsToLocalLeft() {
        val rect = Element.Shape(
            shapeType = ShapeType.RECTANGLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 60f)),
            strokeColor = Color.Red,
            strokeWidth = 4f,
            rotation = 90f,
        )
        // Target due north in world (50, -1000). Pivot (50, 30).
        // localTarget = rotate(target, pivot, -90°). delta (0, -1030).
        //   With θ=-90°: (dx*c - dy*s, dx*s + dy*c) = (0 - 1030, 0 + 0)
        //   → (-1030, 0). +pivot = (-980, 30). Local target is due WEST.
        // Rect local left midpoint = (0, 30). After rotating back:
        //   delta (-50, 0). θ=90°: (0 - 0, -50 + 0) = (0, -50). +pivot = (50, -20).
        val anchor = rect.connectorAnchor(Offset(50f, -1000f))
        assertOffsetEquals(Offset(50f, -20f), anchor)
    }

    @Test
    fun connectorAnchorScalesWithRectangle() {
        // Same rect resized larger — the anchor must scale with it.
        val rect = rectShape(0f, 0f, 200f, 80f)
        val anchor = rect.connectorAnchor(Offset(1000f, 40f))
        assertOffsetEquals(Offset(200f, 40f), anchor)
    }

    @Test
    fun resizeBoundsKeepsOppositeCornerFixedUnderRotation() {
        // 90° rotation of a 100×100 unit at the origin. The TopLeft corner
        // in world space lands at (100, 0) — that point must not move when we
        // drag the BottomRight handle.
        val original = Rect(0f, 0f, 100f, 100f)
        val rotation = 90f
        // World-space drag of the (rotated) BottomRight handle to (-50, 150).
        val newBounds = resizeBounds(
            originalBounds = original,
            rotation = rotation,
            handle = ResizeHandle.BottomRight,
            pointer = Offset(-50f, 150f),
        )
        // After: render is rotation around newBounds.center. The TopLeft
        // local-space corner is the un-dragged anchor; it must land back at
        // (100, 0) in world space.
        val topLeftWorld = rotateAround(newBounds.topLeft, newBounds.center, rotation)
        val eps = 0.5f
        assertTrue(kotlin.math.abs(topLeftWorld.x - 100f) < eps,
            "topLeft.x ${topLeftWorld.x} drifted from 100")
        assertTrue(kotlin.math.abs(topLeftWorld.y - 0f) < eps,
            "topLeft.y ${topLeftWorld.y} drifted from 0")
    }

    @Test
    fun contentBoundsOfEmptyListIsNull() {
        assertNull(contentBounds(emptyList()))
    }

    @Test
    fun contentBoundsUnionsEveryElement() {
        val bounds = contentBounds(
            listOf(
                rectShape(10f, 20f, 110f, 70f),
                rectShape(-50f, 0f, 0f, 200f),
            ),
        )
        assertNotNull(bounds)
        assertRectEquals(Rect(-50f, 0f, 110f, 200f), bounds)
    }

    @Test
    fun contentBoundsUsesRotationAwareAabb() {
        // A 100×100 square rotated 45° spans ≈141.42 on both axes around its
        // center (50, 50) — the unrotated bounds would be only 100×100.
        val rotated = rectShape(0f, 0f, 100f, 100f).copy(rotation = 45f)
        val bounds = contentBounds(listOf(rotated))
        assertNotNull(bounds)
        assertRectEquals(
            Rect(-20.71f, -20.71f, 120.71f, 120.71f),
            bounds,
        )
    }

    @Test
    fun snapRotationDegreesRoundsToNearestFiveDegreeStep() {
        assertEquals(0f, snapRotationDegrees(0f))
        assertEquals(0f, snapRotationDegrees(2.4f))
        assertEquals(5f, snapRotationDegrees(2.6f))
        assertEquals(35f, snapRotationDegrees(37f))
        assertEquals(40f, snapRotationDegrees(38f))
        assertEquals(45f, snapRotationDegrees(43f))
        assertEquals(90f, snapRotationDegrees(90f))
        assertEquals(-5f, snapRotationDegrees(-3.4f))
        assertEquals(360f, snapRotationDegrees(359f))
        assertEquals(365f, snapRotationDegrees(362.6f))
    }

    @Test
    fun snapRotationDegreesSupportsCustomStep() {
        assertEquals(30f, snapRotationDegrees(31f, step = 15f))
        assertEquals(37.5f, snapRotationDegrees(38f, step = 2.5f))
    }

    @Test
    fun rotationDegreesForDisplayNormalizesAndRounds() {
        assertEquals(0, rotationDegreesForDisplay(0f))
        assertEquals(37, rotationDegreesForDisplay(37.4f))
        assertEquals(38, rotationDegreesForDisplay(37.6f))
        assertEquals(0, rotationDegreesForDisplay(359.6f))
        assertEquals(350, rotationDegreesForDisplay(-10f))
        assertEquals(5, rotationDegreesForDisplay(725f))
        assertEquals(0, rotationDegreesForDisplay(Float.NaN))
    }
}
