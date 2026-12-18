package io.ak1.drawbox

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.unit.Density
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.Mode
import io.ak1.drawbox.domain.model.ShapeType
import io.ak1.drawbox.domain.model.State
import io.ak1.drawbox.domain.model.bounds
import io.ak1.drawbox.domain.usecase.UseCase
import io.ak1.drawbox.presentation.reducer.Reducer
import io.ak1.drawbox.presentation.viewmodel.DrawBoxController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class ResizeGridInteractionTest {

    @Test
    fun ctrlResizeStartsAndSnaps() {
        lateinit var controller: DrawBoxController
        val scene = ImageComposeScene(width = 400, height = 300, density = Density(1f)) {
            controller = remember {
                DrawBoxController(
                    Reducer(UseCase()),
                    State(
                        elements = listOf(
                            Element.Shape(
                                id = "s",
                                shapeType = ShapeType.RECTANGLE,
                                points = listOf(Offset(50f, 50f), Offset(150f, 150f)),
                                strokeColor = Color.Black,
                                strokeWidth = 2f,
                            ),
                        ),
                        selectedIds = setOf("s"),
                        mode = Mode.SELECT,
                    ),
                )
            }
            val state by controller.state.collectAsState()
            DrawBox(
                state = state,
                onIntent = controller::onIntent,
                showGrid = false,
                modifier = Modifier.fillMaxSize(),
            )
        }
        scene.render()
        val mods = PointerKeyboardModifiers(isCtrlPressed = true)
        // macOS reports Ctrl+click as a secondary button; the gesture must
        // still start and snap the right edge to 190 (from raw 199).
        val down = PointerButtons(isSecondaryPressed = true)
        val up = PointerButtons()
        // Right edge handle of Rect(50,50,150,150): x=150+6 padding=156, y=100.
        scene.sendPointerEvent(PointerEventType.Move, Offset(156f, 100f), keyboardModifiers = mods)
        scene.sendPointerEvent(PointerEventType.Press, Offset(156f, 100f), buttons = down, keyboardModifiers = mods)
        scene.render()
        scene.sendPointerEvent(PointerEventType.Move, Offset(196f, 100f), buttons = down, keyboardModifiers = mods)
        scene.render()
        scene.sendPointerEvent(PointerEventType.Move, Offset(199f, 100f), buttons = down, keyboardModifiers = mods)
        scene.render()
        scene.sendPointerEvent(PointerEventType.Release, Offset(199f, 100f), buttons = up, keyboardModifiers = mods)
        scene.render()

        val b = controller.state.value.elements.single().bounds()
        assertEquals(Rect(50f, 50f, 190f, 150f), b)
    }

    @Test
    fun ctrlResizeRotatedShape() {
        lateinit var controller: DrawBoxController
        val scene = ImageComposeScene(width = 400, height = 300, density = Density(1f)) {
            controller = remember {
                DrawBoxController(
                    Reducer(UseCase()),
                    State(
                        elements = listOf(
                            Element.Shape(
                                id = "s",
                                shapeType = ShapeType.RECTANGLE,
                                points = listOf(Offset(50f, 50f), Offset(150f, 150f)),
                                strokeColor = Color.Black,
                                strokeWidth = 2f,
                                rotation = 30f,
                            ),
                        ),
                        selectedIds = setOf("s"),
                        mode = Mode.SELECT,
                    ),
                )
            }
            val state by controller.state.collectAsState()
            DrawBox(
                state = state,
                onIntent = controller::onIntent,
                showGrid = false,
                modifier = Modifier.fillMaxSize(),
            )
        }
        scene.render()
        val mods = PointerKeyboardModifiers(isCtrlPressed = true)
        val down = PointerButtons(isPrimaryPressed = true)
        val up = PointerButtons()
        // Padded right handle rotated 30 degrees around center (100,100).
        val ang = Math.toRadians(30.0)
        val hx = 100f + 56f * kotlin.math.cos(ang).toFloat()
        val hy = 100f + 56f * kotlin.math.sin(ang).toFloat()
        scene.sendPointerEvent(PointerEventType.Move, Offset(hx, hy), keyboardModifiers = mods)
        scene.sendPointerEvent(PointerEventType.Press, Offset(hx, hy), buttons = down, keyboardModifiers = mods)
        scene.render()
        scene.sendPointerEvent(PointerEventType.Move, Offset(hx + 30f, hy), buttons = down, keyboardModifiers = mods)
        scene.render()
        scene.sendPointerEvent(PointerEventType.Move, Offset(hx + 40f, hy), buttons = down, keyboardModifiers = mods)
        scene.render()
        scene.sendPointerEvent(PointerEventType.Release, Offset(hx + 40f, hy), buttons = up, keyboardModifiers = mods)
        scene.render()

        val b = controller.state.value.elements.single().bounds()
        assertTrue(b.width > 100.5f, "expected resize, got $b")
    }
}
