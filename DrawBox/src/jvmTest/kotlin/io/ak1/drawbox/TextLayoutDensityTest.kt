package io.ak1.drawbox

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import io.ak1.drawbox.domain.model.TextAlignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `Element.Text.fontSize` / `wrapWidth` / `measuredHeight` are world units, so
 * text layout must not depend on the device density or system font scale.
 * Before `WorldTextDensity` the layout was measured at the composition
 * density, which made the same document render ~3× larger on Android than on
 * desktop and broke two-letter labels onto a second line.
 */
class TextLayoutDensityTest {

    private fun layoutHeight(density: Float, text: String = "NE"): Float {
        val measurer = TextMeasurer(
            defaultFontFamilyResolver = createFontFamilyResolver(),
            defaultDensity = Density(density = density),
            defaultLayoutDirection = LayoutDirection.Ltr,
        )
        return TextLayoutCache().layoutFor(
            id = "text",
            text = text,
            fontFamilyKey = "sans",
            fontSize = 40f,
            alignment = TextAlignment.CENTER,
            wrapWidth = 80f,
            measurer = measurer,
        ).size.height.toFloat()
    }

    @Test
    fun layoutSizeIsIndependentOfDeviceDensity() {
        assertEquals(layoutHeight(1f), layoutHeight(3f), 1e-3f)
    }

    @Test
    fun twoLetterLabelFitsOnOneLine() {
        // A single 40 px line is ~47 px tall; wrapping would roughly double it.
        assertTrue(
            layoutHeight(3f) < 40f * 1.6f,
            "label wrapped: ${layoutHeight(3f)} px tall for a 40 px em",
        )
    }

    @Test
    fun importedFractionalLabelStaysOnOneLine() {
        // Exact values from a Visio import: a "ЮВ" cardinal label with a
        // 24.84 px wrap box at 15.16 px text. It must not wrap, matching the
        // source drawing.
        val measurer = TextMeasurer(
            defaultFontFamilyResolver = createFontFamilyResolver(),
            defaultDensity = Density(1f),
            defaultLayoutDirection = LayoutDirection.Ltr,
        )
        val layout = TextLayoutCache().layoutFor(
            id = "label",
            text = "ЮВ",
            fontFamilyKey = "sans",
            fontSize = 15.16f,
            alignment = TextAlignment.CENTER,
            wrapWidth = 24.836895f,
            measurer = measurer,
        )
        assertEquals(1, layout.lineCount)
    }

    @Test
    fun importedSample1BoldLabelStaysOnOneLine() {
        // Sample1's cardinal labels are Calibri bold in a 43.19 px box. The
        // substituted platform bold sans needs ~44.2 px, so the fixed slack
        // must absorb the font difference instead of splitting Ю / В.
        val measurer = TextMeasurer(
            defaultFontFamilyResolver = createFontFamilyResolver(),
            defaultDensity = Density(1f),
            defaultLayoutDirection = LayoutDirection.Ltr,
        )
        val layout = TextLayoutCache().layoutFor(
            id = "bold-label",
            text = "ЮВ",
            fontFamilyKey = "sans",
            fontSize = 25.92f,
            alignment = TextAlignment.CENTER,
            wrapWidth = 43.1946f,
            measurer = measurer,
            bold = true,
        )
        assertEquals(1, layout.lineCount)
    }

    @Test
    fun singleWordIsKeptOnOneLineWhenSlightlyWiderThanTheBox() {
        // Font substitution can make a label a few percent wider than the
        // source box. Visio never breaks a single word, so the renderer must
        // let it overflow its wrap box instead.
        val measurer = TextMeasurer(
            defaultFontFamilyResolver = createFontFamilyResolver(),
            defaultDensity = Density(1f),
            defaultLayoutDirection = LayoutDirection.Ltr,
        )
        val intrinsicWidth = measurer.measure(
            text = AnnotatedString("ЮВ"),
            style = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 40.sp),
            constraints = Constraints(),
            softWrap = false,
            density = Density(1f, 1f),
        ).size.width.toFloat()

        val layout = TextLayoutCache().layoutFor(
            id = "word",
            text = "ЮВ",
            fontFamilyKey = "sans",
            fontSize = 40f,
            alignment = TextAlignment.CENTER,
            wrapWidth = intrinsicWidth * 0.85f,
            measurer = measurer,
        )

        assertEquals(1, layout.lineCount)
    }

    @Test
    fun muchWiderSingleWordStillWraps() {
        // Beyond the single-word overflow allowance the word is genuinely
        // wider than the box and must wrap as before.
        val measurer = TextMeasurer(
            defaultFontFamilyResolver = createFontFamilyResolver(),
            defaultDensity = Density(1f),
            defaultLayoutDirection = LayoutDirection.Ltr,
        )
        val layout = TextLayoutCache().layoutFor(
            id = "long",
            text = "ЮЮЮЮЮЮЮЮ",
            fontFamilyKey = "sans",
            fontSize = 40f,
            alignment = TextAlignment.CENTER,
            wrapWidth = 10f,
            measurer = measurer,
        )

        assertTrue(layout.lineCount > 1)
    }

    @Test
    fun singleWordOverflowAllowanceIsBounded() {
        assertEquals(12, singleWordLayoutWidth(10, 12))
        assertNull(singleWordLayoutWidth(10, 14))
        assertNull(singleWordLayoutWidth(10, 10))
    }

    @Test
    fun alignmentOffsetCompensatesForWrapSlack() {
        // Layout width is widened by WRAP_SLACK_PX; CENTER/RIGHT alignment is
        // resolved in that wider box and must be shifted back into the
        // element's nominal wrap box.
        assertEquals(0f, textAlignmentOffsetX(TextAlignment.LEFT, 100f, 103f))
        assertEquals(-1.5f, textAlignmentOffsetX(TextAlignment.CENTER, 100f, 103f), 1e-4f)
        assertEquals(-3f, textAlignmentOffsetX(TextAlignment.RIGHT, 100f, 103f), 1e-4f)
        assertEquals(-1.58f, textAlignmentOffsetX(TextAlignment.CENTER, 24.84f, 28f), 1e-4f)
    }

    @Test
    fun fractionalWrapWidthRoundsUpInsteadOfTruncating() {
        // Imported Visio labels can have sub-pixel wrap widths. A "ЮВ" label
        // with a 24.84 px box needs 24.13 px; flooring the layout width to 24
        // broke it onto two lines. The constraint must round up, plus the
        // fixed font-substitution slack.
        assertEquals(28, textLayoutWidth(24.84f))
        assertEquals(28, textLayoutWidth(24.0001f))
        assertEquals(27, textLayoutWidth(24f))
        assertEquals(1, textLayoutWidth(0f))
        assertEquals(1, textLayoutWidth(-3f))
    }
}
