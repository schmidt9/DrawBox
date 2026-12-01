package io.ak1.drawbox

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Proves the platform boolean engine used by Union is available on the JVM
 * (Skiko) test runtime. Android and iOS delegate to their own native
 * implementations of the same Compose API.
 */
class PathBooleanSmokeTest {

    @Test
    fun unionOfTwoOverlappingRectanglesSucceeds() {
        val a = Path().apply { addRect(Rect(0f, 0f, 100f, 100f)) }
        val b = Path().apply { addRect(Rect(50f, 50f, 150f, 150f)) }
        val out = Path()

        assertTrue(out.op(a, b, PathOperation.Union))
        assertFalse(out.isEmpty)

        val bounds = out.getBounds()
        assertEquals(0f, bounds.left, 0.01f)
        assertEquals(0f, bounds.top, 0.01f)
        assertEquals(150f, bounds.right, 0.01f)
        assertEquals(150f, bounds.bottom, 0.01f)
    }
}
