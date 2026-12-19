package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import io.ak1.drawbox.domain.usecase.UseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextFrameTest {

    private fun framedText(frame: TextFrame?) = Element.Text(
        id = "t",
        text = "Три Ша года",
        fontSize = 20f,
        color = Color.Black,
        topLeft = Offset(10f, 100f),
        wrapWidth = 100f,
        measuredHeight = 48f,
        textFrame = frame,
    )

    @Test
    fun alignmentPositionsTheMeasuredBlockInsideTheFrame() {
        val top = framedText(TextFrame(100f, 80f, TextVerticalAlignment.TOP))
        val middle = framedText(TextFrame(100f, 80f, TextVerticalAlignment.MIDDLE))
        val bottom = framedText(TextFrame(100f, 80f, TextVerticalAlignment.BOTTOM))

        assertEquals(100f, top.framedTopLeft(48f).y)
        assertEquals(116f, middle.framedTopLeft(48f).y)
        assertEquals(132f, bottom.framedTopLeft(48f).y)
        // Horizontal placement comes from topLeft untouched.
        assertEquals(10f, middle.framedTopLeft(48f).x)
    }

    @Test
    fun textWithoutAFrameKeepsItsStoredTopLeft() {
        assertEquals(Offset(10f, 100f), framedText(null).framedTopLeft(48f))
    }

    @Test
    fun frameSurvivesTheRoundTripAndIsAbsentByDefault() {
        val plainJson = PagesDrawingSerializer.serialize(
            PagesPayLoad(
                activePageId = "p1",
                pages = listOf(
                    PagePayLoad(
                        id = "p1",
                        name = "Page 1",
                        bgColor = Color.White,
                        elements = listOf(framedText(null)),
                    ),
                ),
            ),
        )
        assertFalse(plainJson.contains("textFrameTop"), plainJson)

        val frame = TextFrame(90f, 80f, TextVerticalAlignment.BOTTOM)
        val json = PagesDrawingSerializer.serialize(
            PagesPayLoad(
                activePageId = "p1",
                pages = listOf(
                    PagePayLoad(
                        id = "p1",
                        name = "Page 1",
                        bgColor = Color.White,
                        elements = listOf(framedText(frame)),
                    ),
                ),
            ),
        )
        assertTrue(json.contains("\"textFrameTop\""), json)

        val loaded = PagesDrawingSerializer.deserialize(json).pages.single()
        val text = assertIs<Element.Text>(loaded.elements.single())
        assertEquals(frame, text.textFrame)
    }

    @Test
    fun movingTextMovesItsFrameAndResizingUpdatesIt() {
        val frame = TextFrame(100f, 80f, TextVerticalAlignment.MIDDLE)

        val moved = assertIs<Element.Text>(
            framedText(frame).translate(Offset(5f, 7f)),
        )
        assertEquals(Offset(15f, 107f), moved.topLeft)
        assertEquals(107f, assertNotNull(moved.textFrame).top)

        val resized = assertIs<Element.Text>(
            framedText(frame).withBounds(Rect(0f, 0f, 200f, 50f)),
        )
        val resizedFrame = assertNotNull(resized.textFrame)
        assertEquals(0f, resizedFrame.top)
        assertEquals(50f, resizedFrame.height)
        assertEquals(TextVerticalAlignment.MIDDLE, resizedFrame.verticalAlignment)
        assertTrue(resizedFrame.userSized)
        assertEquals(1f, resized.topLeft.y)
        assertEquals(Rect(0f, 0f, 200f, 50f), resized.bounds())
    }

    @Test
    fun verticalResizeIsPreservedAndHonoredWithoutPaint() {
        val plain = framedText(null)
        val resized = assertIs<Element.Text>(
            plain.withBounds(Rect(10f, 100f, 110f, 180f)),
        )
        val frame = assertNotNull(resized.textFrame)
        assertEquals(100f, frame.top)
        assertEquals(80f, frame.height)
        assertEquals(TextVerticalAlignment.TOP, frame.verticalAlignment)
        assertTrue(frame.userSized)
        assertEquals(Offset(10f, 100f), resized.topLeft)
        assertEquals(Rect(10f, 100f, 110f, 180f), resized.bounds())
    }

    @Test
    fun fitTextHeightDropsTheFrameAndBoundsFitTheText() {
        val resized = assertIs<Element.Text>(
            framedText(null).withBounds(Rect(10f, 100f, 110f, 180f)),
        )
        val fitted = assertIs<Element.Text>(
            UseCase().fitTextHeight(listOf(resized), "t").single(),
        )
        assertNull(fitted.textFrame)
        assertEquals(48f, fitted.measuredHeight)
        assertEquals(Rect(10f, 100f, 110f, 148f), fitted.bounds())
    }

    @Test
    fun changingVerticalAlignmentRepositionsFramedTextAndUpdatesFrame() {
        val framed = framedText(
            TextFrame(100f, 80f, TextVerticalAlignment.MIDDLE, userSized = true),
        )
        val bottom = assertIs<Element.Text>(
            UseCase().setSelectedTextVerticalAlignment(
                listOf(framed), setOf("t"), TextVerticalAlignment.BOTTOM,
            ).single(),
        )
        assertEquals(TextVerticalAlignment.BOTTOM, bottom.verticalAlignment)
        assertEquals(TextVerticalAlignment.BOTTOM, bottom.textFrame?.verticalAlignment)
        assertEquals(132f, bottom.topLeft.y)

        val top = assertIs<Element.Text>(
            UseCase().setSelectedTextVerticalAlignment(
                listOf(bottom), setOf("t"), TextVerticalAlignment.TOP,
            ).single(),
        )
        assertEquals(100f, top.topLeft.y)
    }

    @Test
    fun verticalAlignmentSurvivesResizeAndEditAndSerialization() {
        val plain = framedText(null)
        val aligned = assertIs<Element.Text>(
            UseCase().setSelectedTextVerticalAlignment(
                listOf(plain), setOf("t"), TextVerticalAlignment.BOTTOM,
            ).single(),
        )
        assertNull(aligned.textFrame)
        assertEquals(TextVerticalAlignment.BOTTOM, aligned.effectiveVerticalAlignment)

        val resized = assertIs<Element.Text>(
            aligned.withBounds(Rect(10f, 100f, 110f, 180f)),
        )
        assertEquals(TextVerticalAlignment.BOTTOM, resized.textFrame?.verticalAlignment)
        assertEquals(132f, resized.topLeft.y)
        assertEquals(Rect(10f, 100f, 110f, 180f), resized.bounds())

        val fitted = assertIs<Element.Text>(
            UseCase().fitTextHeight(listOf(resized), "t").single(),
        )
        assertNull(fitted.textFrame)
        assertEquals(TextVerticalAlignment.BOTTOM, fitted.verticalAlignment)

        val json = PagesDrawingSerializer.serialize(
            PagesPayLoad(
                activePageId = "p1",
                pages = listOf(
                    PagePayLoad(
                        id = "p1",
                        name = "Page 1",
                        bgColor = Color.White,
                        elements = listOf(fitted),
                    ),
                ),
            ),
        )
        val loaded = PagesDrawingSerializer.deserialize(json)
            .pages.single().elements.single()
        val restored = assertIs<Element.Text>(loaded)
        assertEquals(TextVerticalAlignment.BOTTOM, restored.verticalAlignment)
    }

    @Test
    fun userSizedFrameSurvivesSerialization() {
        val frame = TextFrame(
            top = 100f,
            height = 80f,
            verticalAlignment = TextVerticalAlignment.TOP,
            userSized = true,
        )
        val json = PagesDrawingSerializer.serialize(
            PagesPayLoad(
                activePageId = "p1",
                pages = listOf(
                    PagePayLoad(
                        id = "p1",
                        name = "Page 1",
                        bgColor = Color.White,
                        elements = listOf(framedText(frame)),
                    ),
                ),
            ),
        )
        assertTrue(json.contains("\"textFrameUserSized\""), json)
        val loaded = PagesDrawingSerializer.deserialize(json).pages.single()
        val text = assertIs<Element.Text>(loaded.elements.single())
        assertEquals(frame, text.textFrame)
    }

    @Test
    fun measuredHeightSyncReanchorsFramedText() {
        val frame = TextFrame(100f, 80f, TextVerticalAlignment.MIDDLE)
        val updated = UseCase().syncTextMeasuredHeight(
            elements = listOf(framedText(frame)),
            id = "t",
            height = 40f,
        )

        val text = assertIs<Element.Text>(updated.single())
        assertEquals(40f, text.measuredHeight)
        // 100 + (80 - 40) / 2
        assertEquals(120f, text.topLeft.y)
    }
}
