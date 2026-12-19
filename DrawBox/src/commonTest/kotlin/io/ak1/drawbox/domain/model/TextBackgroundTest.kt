package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.ak1.drawbox.domain.usecase.SvgExporter
import io.ak1.drawbox.domain.usecase.UseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextBackgroundTest {

    private val background = Color(0xFF33CC33)

    private fun text(
        backgroundColor: Color? = background,
        textFrame: TextFrame? = TextFrame(
            top = 18f,
            height = 40f,
            verticalAlignment = TextVerticalAlignment.MIDDLE,
        ),
    ) = Element.Text(
        id = "chip",
        text = "Chip",
        fontSize = 12f,
        color = Color.Black,
        alignment = TextAlignment.CENTER,
        topLeft = Offset(10f, 20f),
        wrapWidth = 80f,
        measuredHeight = 34f,
        textFrame = textFrame,
        backgroundColor = backgroundColor,
    )

    @Test
    fun backgroundBoundsUseTheFrameWhenFramed() {
        val framed = text()
        assertEquals(Rect(10f, 18f, 90f, 58f), framed.textBackgroundBounds())
        assertEquals(Rect(10f, 18f, 90f, 58f), framed.bounds())
        assertTrue(framed.hitTest(Offset(15f, 56f), tolerance = 0f))

        val unframed = text(textFrame = null)
        assertEquals(Rect(10f, 20f, 90f, 54f), unframed.textBackgroundBounds())
        assertEquals(Rect(10f, 20f, 90f, 54f), unframed.bounds())
    }

    @Test
    fun backgroundGrowsWithEditedTextThatOverflowsTheFrame() {
        // MIDDLE frame 18..58 with 60 px of text centres the block at 8..68.
        val grown = text().copy(
            topLeft = Offset(10f, 8f),
            measuredHeight = 60f,
        )
        assertEquals(Rect(10f, 8f, 90f, 68f), grown.textBackgroundBounds())
        assertEquals(Rect(10f, 8f, 90f, 68f), grown.bounds())
        assertTrue(grown.hitTest(Offset(15f, 10f), tolerance = 0f))
        assertTrue(grown.hitTest(Offset(15f, 66f), tolerance = 0f))
    }

    @Test
    fun withoutBackgroundTheFrameDoesNotExpandBounds() {
        val plain = text(backgroundColor = null)
        assertNull(plain.textBackgroundBounds())
        assertEquals(Rect(10f, 20f, 90f, 54f), plain.bounds())
        assertFalse(plain.hitTest(Offset(15f, 56f), tolerance = 0f))
    }

    @Test
    fun backgroundRoundTripsThroughBothSerializers() {
        val page = PagePayLoad(
            id = "p1",
            name = "Page 1",
            bgColor = Color.White,
            elements = listOf(text()),
        )
        val pagesJson = PagesDrawingSerializer.serialize(
            PagesPayLoad(activePageId = "p1", pages = listOf(page)),
        )
        val loadedPage = PagesDrawingSerializer.deserialize(pagesJson)
            .pages.single()
            .elements.single()
        val fromPages = assertIs<Element.Text>(loadedPage)
        assertEquals(background.toArgb(), fromPages.backgroundColor!!.toArgb())
        assertEquals(text().textFrame, fromPages.textFrame)

        val singleJson = DrawingSerializer.serialize(
            PayLoad(bgColor = Color.White, elements = listOf(text())),
        )
        val fromSingle = assertIs<Element.Text>(
            DrawingSerializer.deserialize(singleJson).elements.single(),
        )
        assertEquals(background.toArgb(), fromSingle.backgroundColor!!.toArgb())

        val plainJson = DrawingSerializer.serialize(
            PayLoad(bgColor = Color.White, elements = listOf(text(backgroundColor = null))),
        )
        assertFalse(plainJson.contains("\"fillColor\""), plainJson)
    }

    @Test
    fun svgPaintsTheBackgroundRectBehindTheText() {
        val svg = SvgExporter.exportToSvg(listOf(text()))
        val rectIndex = svg.indexOf("""<rect x="10.0" y="18.0" width="80.0" height="40.0" fill="#33cc33"/>""")
        val textIndex = svg.indexOf("<text")
        assertTrue(rectIndex >= 0, svg)
        assertTrue(textIndex > rectIndex, svg)
    }

    @Test
    fun borderDrawsAndSerializesWithoutABackground() {
        val border = Color(0xFF112233)
        val bordered = text(backgroundColor = null).copy(
            borderColor = border,
            borderWidth = 2.5f,
        )
        assertEquals(Rect(10f, 18f, 90f, 58f), bordered.bounds())
        assertNull(bordered.textBackgroundBounds())

        val svg = SvgExporter.exportToSvg(listOf(bordered))
        assertTrue(
            svg.contains(
                """<rect x="10.0" y="18.0" width="80.0" height="40.0" fill="none" stroke="#112233" stroke-width="2.5"/>""",
            ),
            svg,
        )

        val json = PagesDrawingSerializer.serialize(
            PagesPayLoad(
                activePageId = "p1",
                pages = listOf(
                    PagePayLoad(
                        id = "p1",
                        name = "Page 1",
                        bgColor = Color.White,
                        elements = listOf(bordered),
                    ),
                ),
            ),
        )
        val loaded = assertIs<Element.Text>(
            PagesDrawingSerializer.deserialize(json).pages.single().elements.single(),
        )
        assertEquals(border.toArgb(), loaded.borderColor!!.toArgb())
        assertEquals(2.5f, loaded.borderWidth)
    }

    @Test
    fun styleSettersTargetTheTextBoxAndGlyphColorSeparately() {
        val useCase = UseCase()
        val original = text(backgroundColor = null)
        val ids = setOf(original.id)

        val fill = useCase.setSelectedFillColor(listOf(original), ids, Color.Yellow)
        val filled = assertIs<Element.Text>(fill.single())
        assertEquals(Color.Yellow.toArgb(), filled.backgroundColor!!.toArgb())
        assertEquals(original.color.toArgb(), filled.color.toArgb())

        val stroke = useCase.setSelectedStrokeColor(fill, ids, Color.Red)
        val bordered = assertIs<Element.Text>(stroke.single())
        assertEquals(Color.Red.toArgb(), bordered.borderColor!!.toArgb())
        assertEquals(original.color.toArgb(), bordered.color.toArgb())

        val thick = useCase.setSelectedStrokeWidth(stroke, ids, 4f)
        assertEquals(4f, assertIs<Element.Text>(thick.single()).borderWidth)

        val hiddenBorder = useCase.setSelectedStrokeEnabled(thick, ids, false)
        assertNull(assertIs<Element.Text>(hiddenBorder.single()).borderColor)
        val shownBorder = useCase.setSelectedStrokeEnabled(hiddenBorder, ids, true)
        assertEquals(
            Color.Black.toArgb(),
            assertIs<Element.Text>(shownBorder.single()).borderColor!!.toArgb(),
        )

        val recolored = useCase.setSelectedTextColor(shownBorder, ids, Color.Green)
        val glyph = assertIs<Element.Text>(recolored.single())
        assertEquals(Color.Green.toArgb(), glyph.color.toArgb())
        assertEquals(Color.Black.toArgb(), glyph.borderColor!!.toArgb())
        assertEquals(Color.Yellow.toArgb(), glyph.backgroundColor!!.toArgb())
    }
}
