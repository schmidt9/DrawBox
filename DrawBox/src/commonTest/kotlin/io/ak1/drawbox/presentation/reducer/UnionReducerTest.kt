package io.ak1.drawbox.presentation.reducer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.Intent
import io.ak1.drawbox.domain.model.Mode
import io.ak1.drawbox.domain.model.ShapeType
import io.ak1.drawbox.domain.model.State
import io.ak1.drawbox.domain.model.bounds
import io.ak1.drawbox.domain.model.visualAabb
import io.ak1.drawbox.domain.usecase.UseCase
import io.ak1.drawbox.presentation.viewmodel.DrawBoxController
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class UnionReducerTest {

    private fun rect(
        id: String,
        x: Float,
        y: Float,
        z: Int = 0,
        stroke: Color = Color.Black,
        fill: Color? = null,
        w: Float = 100f,
        h: Float = 100f,
        rotation: Float = 0f,
        layerId: String? = null,
    ): Element.Shape = Element.Shape(
        id = id,
        shapeType = ShapeType.RECTANGLE,
        points = listOf(Offset(x, y), Offset(x + w, y + h)),
        strokeColor = stroke,
        fillColor = fill,
        strokeWidth = 2f,
        zIndex = z,
        rotation = rotation,
        layerId = layerId,
    )

    private fun controller(vararg elements: Element): DrawBoxController =
        DrawBoxController(
            Reducer(UseCase()),
            State(elements = elements.toList(), mode = Mode.SELECT),
        )

    private fun marquee(controller: DrawBoxController, vararg rects: Rect) {
        rects.forEach { controller.onIntent(Intent.SetMarqueeRect(it)) }
        controller.onIntent(Intent.CommitMarquee(rects.last()))
    }

    @Test
    fun unionMergesShapesAndTakesTheFirstCoveredStyle() {
        val a = rect("a", 0f, 0f, stroke = Color.Red, fill = Color.Yellow)
        val b = rect("b", 80f, 0f, z = 1, stroke = Color.Blue, fill = Color.Green)
        val controller = controller(a, b)
        // The first tick covers only A, the second covers both.
        marquee(
            controller,
            Rect(10f, 10f, 40f, 40f),
            Rect(10f, 10f, 200f, 100f),
        )
        assertEquals(listOf("a", "b"), controller.state.value.selectionOrder)

        controller.unionSelection()

        val state = controller.state.value
        val union = state.elements.single()
        assertIs<Element.Shape>(union)
        assertEquals(ShapeType.POLYGON, union.shapeType)
        assertEquals(Color.Red, union.strokeColor)
        assertEquals(Color.Yellow, union.fillColor)
        assertEquals(setOf(union.id), state.selectedIds)
        assertEquals(listOf(union.id), state.selectionOrder)
        assertEquals(1, state.history.size)
        assertFalse(union.contours.isEmpty())

        controller.undo()
        assertEquals(setOf("a", "b"), controller.state.value.elements.map { it.id }.toSet())
    }

    @Test
    fun unionResultIsTopmostLikeVisio() {
        val a = rect("a", 0f, 0f)
        val b = rect("b", 80f, 0f, z = 1)
        val above = rect("above", 300f, 0f, z = 2)
        val controller = controller(a, b, above)
        marquee(controller, Rect(-10f, -10f, 200f, 200f))
        controller.unionSelection()

        val state = controller.state.value
        val union = state.elements.last()
        assertIs<Element.Shape>(union)
        assertEquals(ShapeType.POLYGON, union.shapeType)
        assertEquals(listOf("above", union.id), state.elements.map { it.id })
        assertEquals(state.elements.size - 1, union.zIndex)
    }

    @Test
    fun unionRejectsUnsupportedShapesWithoutSnapshot() {
        val a = rect("a", 0f, 0f)
        val text = Element.Text(
            id = "t",
            text = "label",
            fontSize = 12f,
            color = Color.Black,
            topLeft = Offset(150f, 10f),
            wrapWidth = 40f,
            measuredHeight = 20f,
            zIndex = 1,
        )
        val controller = controller(a, text)
        marquee(controller, Rect(-10f, -10f, 300f, 200f))
        val before = controller.state.value

        controller.unionSelection()

        assertSame(before, controller.state.value)
        assertFalse(controller.canUndo.value)
    }

    @Test
    fun unionRequiresTwoShapes() {
        val controller = controller(rect("a", 0f, 0f))
        controller.onIntent(Intent.SelectAt(Offset(5f, 5f)))
        controller.unionSelection()
        assertEquals(listOf("a"), controller.state.value.elements.map { it.id })
        assertFalse(controller.canUndo.value)
    }

    @Test
    fun unionOfDisjointShapesKeepsBothContours() {
        val controller = controller(
            rect("a", 0f, 0f),
            rect("b", 200f, 0f, z = 1),
        )
        marquee(controller, Rect(-10f, -10f, 400f, 200f))
        controller.unionSelection()

        val union = controller.state.value.elements.single() as Element.Shape
        assertEquals(2, union.contours.size)
    }

    @Test
    fun unionOfAFrameProducesAHole() {
        val bars = listOf(
            rect("top", 0f, 0f, w = 100f, h = 20f),
            rect("bottom", 0f, 80f, z = 1, w = 100f, h = 20f),
            rect("left", 0f, 0f, z = 2, w = 20f, h = 100f),
            rect("right", 80f, 0f, z = 3, w = 20f, h = 100f),
        )
        val controller = controller(*bars.toTypedArray())
        marquee(controller, Rect(-10f, -10f, 200f, 200f))
        controller.unionSelection()

        val union = controller.state.value.elements.single() as Element.Shape
        assertEquals(2, union.contours.size)
        assertEquals(0f, union.bounds().left, 0.5f)
        assertEquals(100f, union.bounds().right, 0.5f)
    }

    @Test
    fun unionBakesShapeRotation() {
        val rotated = rect("rotated", 0f, 0f, rotation = 45f)
        val inside = rect("inside", 40f, 40f, z = 1, w = 20f, h = 20f)
        val controller = controller(rotated, inside)
        marquee(controller, Rect(-200f, -200f, 200f, 200f))
        controller.unionSelection()

        val union = controller.state.value.elements.single() as Element.Shape
        assertEquals(0f, union.rotation)
        val expected = rotated.visualAabb()
        val actual = union.bounds()
        assertEquals(expected.left, actual.left, 1f)
        assertEquals(expected.right, actual.right, 1f)
        assertEquals(expected.top, actual.top, 1f)
        assertEquals(expected.bottom, actual.bottom, 1f)
        assertTrue(abs(expected.width - actual.width) < 2f)
    }

    @Test
    fun unionWorksInsideAnEnteredGroup() {
        val group = Element.Group(
            id = "g",
            children = listOf(
                rect("a", 0f, 0f, z = 0),
                rect("b", 80f, 0f, z = 1),
            ),
        )
        val controller = DrawBoxController(
            Reducer(UseCase()),
            State(
                elements = listOf(group),
                mode = Mode.SELECT,
                groupPath = listOf("g"),
                selectedIds = setOf("a", "b"),
                selectionOrder = listOf("a", "b"),
            ),
        )
        controller.unionSelection()

        val state = controller.state.value
        val restoredGroup = state.elements.single()
        assertIs<Element.Group>(restoredGroup)
        assertEquals(listOf("g"), state.groupPath)
        val child = restoredGroup.children.single()
        assertIs<Element.Shape>(child)
        assertEquals(setOf(child.id), state.selectedIds)
        assertEquals(listOf(child.id), state.selectionOrder)
    }

    @Test
    fun unionInheritsASharedTopLevelLayerOnly() {
        val shared = controller(
            rect("a", 0f, 0f, layerId = "layer"),
            rect("b", 80f, 0f, z = 1, layerId = "layer"),
        )
        marquee(shared, Rect(-10f, -10f, 200f, 200f))
        shared.unionSelection()
        assertEquals(
            "layer",
            (shared.state.value.elements.single() as Element.Shape).layerId,
        )

        val mixed = controller(
            rect("a", 0f, 0f, layerId = "layer"),
            rect("b", 80f, 0f, z = 1),
        )
        marquee(mixed, Rect(-10f, -10f, 200f, 200f))
        mixed.unionSelection()
        assertEquals(
            null,
            (mixed.state.value.elements.single() as Element.Shape).layerId,
        )
    }
}
