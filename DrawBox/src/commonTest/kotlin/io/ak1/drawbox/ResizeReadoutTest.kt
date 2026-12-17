package io.ak1.drawbox

import kotlin.test.Test
import kotlin.test.assertEquals

class ResizeReadoutTest {

    @Test
    fun edgeHandleShowsOnlyTheChangedDimension() {
        assertEquals(
            "w 200",
            resizeReadoutText(
                width = 200f,
                height = 300f,
                showsWidth = true,
                showsHeight = false,
                widthLabel = "w",
                heightLabel = "h",
            ),
        )
        assertEquals(
            "h 300",
            resizeReadoutText(
                width = 200f,
                height = 300f,
                showsWidth = false,
                showsHeight = true,
                widthLabel = "w",
                heightLabel = "h",
            ),
        )
    }

    @Test
    fun cornerHandleShowsBothDimensionsOnOneLine() {
        assertEquals(
            "w 200, h 300",
            resizeReadoutText(
                width = 200f,
                height = 300f,
                showsWidth = true,
                showsHeight = true,
                widthLabel = "w",
                heightLabel = "h",
            ),
        )
    }

    @Test
    fun labelsAreLocalizedAndDecimalsUseOnePlace() {
        assertEquals(
            "ш 12.3, в 300",
            resizeReadoutText(
                width = 12.34f,
                height = 300f,
                showsWidth = true,
                showsHeight = true,
                widthLabel = "ш",
                heightLabel = "в",
            ),
        )
    }
}
