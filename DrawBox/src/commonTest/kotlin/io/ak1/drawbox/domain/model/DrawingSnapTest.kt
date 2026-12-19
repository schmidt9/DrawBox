package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DrawingSnapTest {

    @Test
    fun orthogonalSnapLocksHorizontalAndVerticalAxes() {
        val anchor = Offset.Zero
        val horizontal = snapOrthogonal(anchor, Offset(100f, 4f), maxSnapDistance = 6f)
        assertNotNull(horizontal)
        assertEquals(OrthogonalAxis.Horizontal, horizontal.axis)
        assertEquals(Offset(100f, 0f), horizontal.point)

        val reverse = snapOrthogonal(anchor, Offset(-100f, -4f), maxSnapDistance = 6f)
        assertEquals(OrthogonalAxis.Horizontal, reverse?.axis)

        val vertical = snapOrthogonal(anchor, Offset(3f, 100f), maxSnapDistance = 6f)
        assertNotNull(vertical)
        assertEquals(OrthogonalAxis.Vertical, vertical.axis)
        assertEquals(Offset(0f, 100f), vertical.point)

        assertNull(snapOrthogonal(anchor, Offset(100f, 20f), maxSnapDistance = 6f))
    }

    @Test
    fun orthogonalLineStillAlignsItsFreeAxis() {
        val target = Rect(100f, 200f, 200f, 300f)
        val result = snapPointer(
            rawPoint = Offset(97f, 3f),
            anchor = Offset.Zero,
            targets = listOf(target),
            vertices = emptyList(),
            threshold = 6f,
            mergeEpsilon = 0.5f,
            snapOrthogonal = true,
        )
        assertEquals(OrthogonalAxis.Horizontal, result.orthogonalAxis)
        assertEquals(Offset(100f, 0f), result.point)
        val guide = result.guides.single()
        assertEquals(AlignmentGuideOrientation.Vertical, guide.orientation)
        assertEquals(100f, guide.position, 0.001f)
    }

    @Test
    fun vertexSnapWinsOverAxisSnapping() {
        val vertex = Offset(100f, 5f)
        val result = snapPointer(
            rawPoint = Offset(101f, 4f),
            anchor = Offset.Zero,
            targets = emptyList(),
            vertices = listOf(vertex),
            threshold = 6f,
            mergeEpsilon = 0.5f,
            snapOrthogonal = true,
        )
        assertEquals(vertex, result.point)
        assertEquals(vertex, result.vertex)
    }

    @Test
    fun lineMetricsReportLengthAndClockwiseAngle() {
        val right = lineMetrics(Offset.Zero, Offset(100f, 0f))
        assertEquals(100f, right.length, 0.001f)
        assertEquals(0f, right.angleDegrees, 0.001f)

        val down = lineMetrics(Offset.Zero, Offset(0f, 100f))
        assertEquals(100f, down.length, 0.001f)
        assertEquals(90f, down.angleDegrees, 0.001f)

        val left = lineMetrics(Offset.Zero, Offset(-100f, 0f))
        assertEquals(180f, left.angleDegrees, 0.001f)

        val up = lineMetrics(Offset.Zero, Offset(0f, -100f))
        assertEquals(270f, up.angleDegrees, 0.001f)
    }

    @Test
    fun precisionModeReturnsTheRawPointWithoutAnySnapping() {
        val raw = Offset(101f, 102f)
        val result = snapPointer(
            rawPoint = raw,
            anchor = Offset.Zero,
            targets = listOf(Rect(95f, 0f, 105f, 200f)),
            vertices = listOf(Offset(100f, 100f)),
            threshold = 20f,
            mergeEpsilon = 0.5f,
            gridStep = 10f,
            snapOrthogonal = true,
            snapDiagonals = true,
            snapEnabled = false,
        )
        assertEquals(raw, result.point)
        assertEquals(null, result.vertex)
        assertEquals(null, result.orthogonalAxis)
        assertEquals(emptyList(), result.guides)
    }

    @Test
    fun orientationSnapUsesTheSameDistanceBudgetAsShapeAlignment() {
        // A long segment stays unsnapped when the pointer is moved further
        // than the shared 6-unit budget, even though the angle is tiny.
        assertNull(
            snapOrthogonal(
                anchor = Offset.Zero,
                pointer = Offset(1000f, 7f),
                maxSnapDistance = 6f,
            ),
        )
        assertEquals(
            Offset(1000f, 0f),
            snapOrthogonal(
                anchor = Offset.Zero,
                pointer = Offset(1000f, 6f),
                maxSnapDistance = 6f,
            )?.point,
        )
    }

    @Test
    fun diagonalSnapCoversAllMultiplesOf45Degrees() {
        val diagonal = snapOrthogonal(
            anchor = Offset.Zero,
            pointer = Offset(100f, 102f),
            maxSnapDistance = 6f,
            includeDiagonals = true,
        )
        assertNotNull(diagonal)
        assertEquals(OrthogonalAxis.Diagonal, diagonal.axis)
        assertEquals(101f, diagonal.point.x, 0.01f)
        assertEquals(101f, diagonal.point.y, 0.01f)

        assertNull(
            snapOrthogonal(
                anchor = Offset.Zero,
                pointer = Offset(100f, 102f),
                maxSnapDistance = 6f,
                includeDiagonals = false,
            ),
        )
    }

    @Test
    fun alignedSegmentsAt45DegreesGetGuidesSpanningTheVisibleCanvas() {
        val visible = Rect(-100f, -50f, 500f, 400f)
        val horizontal = orientationAlignmentGuide(
            start = Offset(0f, 120f),
            end = Offset(250f, 120f),
            visibleWorld = visible,
        )
        assertNotNull(horizontal)
        assertEquals(visible.left, horizontal.start.x, 0.001f)
        assertEquals(visible.right, horizontal.end.x, 0.001f)
        assertEquals(120f, horizontal.start.y, 0.001f)

        val diagonal = orientationAlignmentGuide(
            start = Offset(0f, 0f),
            end = Offset(100f, 100f),
            visibleWorld = visible,
        )
        assertNotNull(diagonal)
        assertEquals(-50f, diagonal.start.x, 0.001f)
        assertEquals(-50f, diagonal.start.y, 0.001f)
        assertEquals(400f, diagonal.end.x, 0.001f)
        assertEquals(400f, diagonal.end.y, 0.001f)

        assertNull(
            orientationAlignmentGuide(
                start = Offset(0f, 0f),
                end = Offset(100f, 40f),
                visibleWorld = visible,
            ),
        )
    }

    @Test
    fun gridSnapsRelativeToTheFixedAnchor() {
        val result = snapPointer(
            rawPoint = Offset(46f, 49f),
            anchor = Offset(23f, 23f),
            targets = emptyList(),
            vertices = emptyList(),
            threshold = 6f,
            mergeEpsilon = 0.5f,
            gridStep = 10f,
        )
        assertEquals(Offset(43f, 53f), result.point)

        val horizontal = snapPointer(
            rawPoint = Offset(46f, 26f),
            anchor = Offset(23f, 23f),
            targets = emptyList(),
            vertices = emptyList(),
            threshold = 6f,
            mergeEpsilon = 0.5f,
            gridStep = 10f,
            snapOrthogonal = true,
        )
        assertEquals(Offset(43f, 23f), horizontal.point)
    }
}
