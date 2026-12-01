package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import io.ak1.drawbox.domain.usecase.SvgExporter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CompoundPolygonSerializationTest {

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

    private fun compound() = Element.Shape(
        id = "union",
        shapeType = ShapeType.POLYGON,
        points = outer,
        contours = listOf(outer, hole),
        strokeColor = Color.Red,
        fillColor = Color.Blue,
        strokeWidth = 2f,
    )

    @Test
    fun drawingSerializerRoundTripsContours() {
        val json = DrawingSerializer.serialize(
            PayLoad(bgColor = Color.White, elements = listOf(compound())),
        )
        val shape = DrawingSerializer.deserialize(json).elements.single() as Element.Shape
        assertEquals(listOf(outer, hole), shape.contours)
        assertEquals(outer, shape.points)
    }

    @Test
    fun pagesSerializerRoundTripsContours() {
        val json = PagesDrawingSerializer.serialize(
            PagesPayLoad(
                activePageId = "p1",
                pages = listOf(
                    PagePayLoad(
                        id = "p1",
                        name = "Page 1",
                        bgColor = Color.White,
                        elements = listOf(compound()),
                    ),
                ),
            ),
        )
        assertTrue(json.contains("contours"), json)
        val shape = PagesDrawingSerializer.deserialize(json)
            .pages.single().elements.single() as Element.Shape
        assertEquals(listOf(outer, hole), shape.contours)
        assertEquals(outer, shape.points)
    }

    @Test
    fun singleContourPolygonKeepsTheLegacyWireShape() {
        val plain = Element.Shape(
            id = "plain",
            shapeType = ShapeType.POLYGON,
            points = outer,
            strokeColor = Color.Black,
            strokeWidth = 1f,
        )
        val json = DrawingSerializer.serialize(
            PayLoad(bgColor = Color.White, elements = listOf(plain)),
        )
        val shape = DrawingSerializer.deserialize(json).elements.single() as Element.Shape
        assertTrue(shape.contours.isEmpty())
        assertEquals(outer, shape.points)
    }

    @Test
    fun malformedContoursFallBackToPoints() {
        val dto = ElementDto(
            id = "broken",
            type = "Shape",
            zIndex = 0,
            points = outer.map { "${it.x},${it.y}" },
            strokeColor = "#FF000000",
            strokeWidth = 1f,
            shapeType = "POLYGON",
            contours = listOf(
                listOf("not,a,point"),
                listOf("0,0", "only,two"),
            ),
        )
        val shape = dto.toElement() as Element.Shape
        assertTrue(shape.contours.isEmpty())
        assertEquals(outer, shape.points)
    }

    @Test
    fun svgExportsCompoundPolygonAsEvenOddPath() {
        val svg = SvgExporter.exportToSvg(listOf(compound()))
        assertTrue(svg.contains("<path"), svg)
        assertTrue(svg.contains("fill-rule=\"evenodd\""), svg)
        assertTrue(svg.split("M ").size - 1 == 2, svg)
    }
}
