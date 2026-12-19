package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AspectLockTest {

    private fun rectangle(lock: Boolean) = Element.Shape(
        shapeType = ShapeType.RECTANGLE,
        points = listOf(Offset(0f, 0f), Offset(200f, 100f)),
        strokeColor = Color.Black,
        strokeWidth = 1f,
        lockAspectRatio = lock,
    )

    @Test
    fun lockedEdgeResizePreservesRatioAroundOppositeEdgeCentre() {
        val locked = rectangle(lock = true)
        val resized = resizeBoundsForElement(
            element = locked,
            handle = ResizeHandle.Right,
            pointer = Offset(300f, 50f),
            minSize = 1f,
        )
        assertEquals(300f, resized.width, 0.01f)
        assertEquals(150f, resized.height, 0.01f)
        assertEquals(0f, resized.left, 0.01f)
        assertEquals(-25f, resized.top, 0.01f)
    }

    @Test
    fun unlockedEdgeResizeRemainsFree() {
        val resized = resizeBoundsForElement(
            element = rectangle(lock = false),
            handle = ResizeHandle.Right,
            pointer = Offset(300f, 50f),
            minSize = 1f,
        )
        assertEquals(300f, resized.width, 0.01f)
        assertEquals(100f, resized.height, 0.01f)
    }

    @Test
    fun aspectLockOnlyAppliesToSupportedElements() {
        val rect = rectangle(lock = false)
        assertTrue(rect.supportsAspectLock())
        assertTrue(rect.withAspectLock(true).hasAspectLock())

        val line = Element.Shape(
            shapeType = ShapeType.LINE,
            points = listOf(Offset.Zero, Offset(100f, 0f)),
            strokeColor = Color.Black,
            strokeWidth = 1f,
        )
        assertFalse(line.supportsAspectLock())
        assertFalse(line.withAspectLock(true).lockAspectRatio)

        val arrow = line.copy(shapeType = ShapeType.ARROW)
        assertFalse(arrow.supportsAspectLock())

        val dimension = Element.Dimension(start = Offset.Zero, end = Offset(100f, 0f), height = 20f)
        assertFalse(dimension.supportsAspectLock())
    }

    @Test
    fun aspectLockRoundTripsThroughThePageSerializer() {
        val page = PagePayLoad(
            id = "p1",
            name = "Page 1",
            bgColor = Color.White,
            elements = listOf(rectangle(lock = true).copy(name = "Rectangle 1")),
        )
        val json = PagesDrawingSerializer.serialize(
            PagesPayLoad(activePageId = "p1", pages = listOf(page)),
        )
        val loaded = PagesDrawingSerializer.deserialize(json)
        val shape = loaded.pages.single().elements.single() as Element.Shape
        assertTrue(shape.lockAspectRatio)
    }
}
