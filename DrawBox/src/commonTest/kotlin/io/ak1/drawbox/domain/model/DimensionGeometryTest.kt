package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DimensionGeometryTest {

    private fun dimension(
        start: Offset = Offset(0f, 0f),
        end: Offset = Offset(100f, 0f),
        height: Float = 20f,
    ) = Element.Dimension(
        start = start,
        end = end,
        height = height,
        strokeColor = Color.Black,
        strokeWidth = 1f,
    )

    @Test
    fun horizontalDimensionSitsAboveSegmentWithGapAndOverrun() {
        val g = dimension().layout()
        assertEquals(100f, g.length, 0.001f)
        assertEquals(Offset(0f, -20f), g.lineStart)
        assertEquals(Offset(100f, -20f), g.lineEnd)
        assertTrue(g.captionCenter.y < g.lineStart.y)
        assertEquals(50f, g.captionCenter.x, 0.01f)
        // Legs stop short of the measured anchors and pass the line.
        val (legStart, legEnd) = g.legs.first()
        assertTrue(legStart.y < 0f)
        assertTrue(legStart.y > -20f)
        assertTrue(legEnd.y < -20f)
        // Outward arrowheads point away from each other.
        assertTrue(g.arrowStart[0].x < g.arrowStart[1].x)
        assertTrue(g.arrowEnd[0].x > g.arrowEnd[1].x)
    }

    @Test
    fun movingCaptionCreatesLeaderAndReturningRemovesIt() {
        val base = dimension()
        assertNull(base.layout().leaderStart)
        val moved = base.withCaptionAt(Offset(90f, -80f))
        val g = moved.layout()
        assertNotNull(g.leaderStart)
        assertNotNull(g.leaderEnd)
        // The leader always starts at the middle of the dimension line.
        assertEquals(50f, g.leaderStart!!.x, 0.01f)
        assertTrue(g.captionCenter.y < base.layout().captionCenter.y)
    }

    @Test
    fun captionHandleSitsBelowTheTextEvenAfterMovingIt() {
        val base = dimension()
        val g0 = base.layout()
        assertEquals(50f, g0.captionHandle.x, 0.01f)
        assertEquals(-20f, g0.captionHandle.y, 0.01f)

        val moved = base.withCaptionAt(Offset(90f, -80f)).layout()
        assertTrue(moved.captionHandle.y > moved.captionCenter.y)
        assertTrue(moved.captionHandle.y > moved.captionCenter.y + moved.lineHeight * 0.5f)
    }

    @Test
    fun aDimensionPointAlignsToShapeFeaturesWithGuides() {
        val target = androidx.compose.ui.geometry.Rect(40f, 100f, 140f, 160f)
        val point = Offset(43f, 250f)
        val snap = snapMovingBounds(
            moving = androidx.compose.ui.geometry.Rect(point, point),
            targets = listOf(target),
            threshold = 6f,
            mergeEpsilon = 0.5f,
        )
        assertEquals(-3f, snap.correction.x, 0.001f)
        assertEquals(0f, snap.correction.y, 0.001f)
        val guide = snap.guides.single()
        assertEquals(AlignmentGuideOrientation.Vertical, guide.orientation)
        assertEquals(40f, guide.position, 0.001f)
        assertTrue(guide.start <= point.y && guide.end >= point.y)
    }

    @Test
    fun ctrlGridSnappingQuantizesAnchorHeightAndCaptionInTens() {
        val base = dimension()
        val anchorSnapped = base.withGridSnappedAnchor(
            isStart = true,
            pointer = Offset(-23f, 17f),
            step = 10f,
        )
        assertEquals(Offset(100f, 0f), anchorSnapped.end)
        assertEquals(Offset(-20f, 20f), anchorSnapped.start)

        val heightSnapped = base.withGridSnappedHeightAt(Offset(0f, -33f), 10f)
        assertEquals(30f, heightSnapped.height, 0.001f)
        assertEquals(base.start, heightSnapped.start)
        assertEquals(base.end, heightSnapped.end)

        val captionSnapped = base.withGridSnappedCaptionMovedBy(
            delta = Offset(13f, -17f),
            step = 10f,
        )
        assertEquals(Offset(10f, 20f), captionSnapped.labelOffset)
    }

    @Test
    fun draggingAnchorPinsTheOtherOne() {
        val original = dimension()
        val moved = original.withAnchor(isStart = true, point = Offset(-30f, 40f))
        assertEquals(Offset(-30f, 40f), moved.start)
        assertEquals(original.end, moved.end)
        assertEquals(100f, original.end.x)
    }

    @Test
    fun rotatingHalfTurnKeepsDimensionLineOnTheRotatedSide() {
        val original = dimension()
        val g0 = original.layout()
        val rotated = original.rotatedDimension(180f, g0.bounds.center)
        val g1 = rotated.layout()
        // The line used to be above the anchors; after a half turn it is below.
        assertTrue(g1.lineStart.y > rotated.start.y)
        assertEquals(100f, g1.length, 0.01f)
    }

    @Test
    fun resizingMapsAnchorsWithoutChangingCaptionFont() {
        val original = dimension()
        val old = original.bounds()
        val target = androidx.compose.ui.geometry.Rect(
            old.left,
            old.top,
            old.left + old.width * 2f,
            old.top + old.height * 2f,
        )
        val resized = original.resizedDimension(target)
        assertEquals(200f, distance(resized.start, resized.end), 0.1f)
        assertEquals(original.fontSize, resized.fontSize, 0.001f)
        assertTrue(abs(resized.height) > 20f)
    }

    @Test
    fun snapTargetsFindShapeCornersButNotCircles() {
        val rectangle = Element.Shape(
            shapeType = ShapeType.RECTANGLE,
            points = listOf(Offset(10f, 20f), Offset(50f, 60f)),
            strokeColor = Color.Black,
            strokeWidth = 1f,
        )
        val circle = Element.Shape(
            shapeType = ShapeType.CIRCLE,
            points = listOf(Offset(200f, 0f), Offset(300f, 0f)),
            strokeColor = Color.Black,
            strokeWidth = 1f,
        )
        val targets = collectSnapVertices(listOf(rectangle, circle))
        assertTrue(Offset(10f, 20f) in targets)
        assertTrue(Offset(50f, 60f) in targets)
        assertTrue(targets.none { it.x in 200f..300f })
        assertEquals(Offset(10f, 20f), nearestSnapVertex(Offset(12f, 22f), targets, 5f))
    }

    @Test
    fun dimensionRoundTripsThroughThePageSerializer() {
        val page = PagePayLoad(
            id = "p1",
            name = "Page 1",
            bgColor = Color.White,
            elements = listOf(dimension().copy(labelOffset = Offset(12f, 5f), name = "Dimension 1")),
        )
        val json = PagesDrawingSerializer.serialize(
            PagesPayLoad(
                activePageId = "p1",
                pages = listOf(page),
                measurementUnit = "mm",
                worldUnitsPerMeasurement = 3.78f,
            ),
        )
        val loaded = PagesDrawingSerializer.deserialize(json)
        val loadedDimension = loaded.pages.single().elements.single() as Element.Dimension
        assertEquals(Offset(0f, 0f), loadedDimension.start)
        assertEquals(Offset(100f, 0f), loadedDimension.end)
        assertEquals(20f, loadedDimension.height)
        assertEquals(Offset(12f, 5f), loadedDimension.labelOffset)
        assertEquals("Dimension 1", loadedDimension.name)
        assertEquals("mm", loaded.measurementUnit)
        assertEquals(3.78f, loaded.worldUnitsPerMeasurement)
    }

    @Test
    fun formatterChangesTheDisplayedNumberOnly() {
        val d = dimension()
        val mm = d.layout(DimensionLabelFormatter { formatDimensionNumber(it / 3.7795275f, ',') })
        assertEquals("26,46", mm.captionText)
        assertEquals(100f, d.end.x - d.start.x, 0.001f)
    }

    @Test
    fun insertDimensionIsOneUndoStepAndSelectsIt() {
        val controller = io.ak1.drawbox.presentation.viewmodel.DrawBoxController(
            io.ak1.drawbox.presentation.reducer.Reducer(
                io.ak1.drawbox.domain.usecase.UseCase(),
            ),
            State(mode = Mode.DIMENSION),
        )
        controller.onIntent(Intent.InsertDimension(Offset(0f, 0f), Offset(80f, 0f), 20f))
        val state = controller.state.value
        val inserted = state.elements.single() as Element.Dimension
        assertEquals(Mode.SELECT, state.mode)
        assertEquals(setOf(inserted.id), state.selectedIds)
        assertEquals("Dimension 1", inserted.name)
        assertEquals(1, state.history.size)
        controller.undo()
        assertTrue(controller.state.value.elements.isEmpty())
    }

    @Test
    fun movingAndResizingAGroupCarriesDimensionGeometry() {
        val shape = Element.Shape(
            shapeType = ShapeType.RECTANGLE,
            points = listOf(Offset(0f, 0f), Offset(100f, 30f)),
            strokeColor = Color.Black,
            strokeWidth = 1f,
        )
        val group = Element.Group(
            children = listOf(shape, dimension(height = 20f)),
        )
        val moved = group.translate(Offset(10f, 15f)) as Element.Group
        val movedDim = moved.children.filterIsInstance<Element.Dimension>().single()
        assertEquals(Offset(10f, 15f), movedDim.start)
        assertEquals(Offset(110f, 15f), movedDim.end)
        val resized = group.withBounds(
            androidx.compose.ui.geometry.Rect(0f, 0f, 200f, 100f),
        ) as Element.Group
        val resizedDim = resized.children.filterIsInstance<Element.Dimension>().single()
        assertTrue(distance(resizedDim.start, resizedDim.end) > 190f)
        assertEquals(16f, resizedDim.fontSize, 0.001f)
    }

    private fun distance(a: Offset, b: Offset): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
