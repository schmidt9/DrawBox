package io.ak1.drawbox

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.TextAlignment
import io.ak1.drawbox.domain.model.TextBlockStyle
import io.ak1.drawbox.domain.model.TextRun
import io.ak1.drawbox.text.buildAnnotatedText
import io.ak1.drawbox.text.toComposeTextStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.ceil


fun createPath(points: List<Offset>) = Path().apply {
    if (points.size > 1) {
        var oldPoint: Offset? = null
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) {
            val point = points[i]
            oldPoint?.let {
                val midPoint = calculateMidpoint(it, point)
                if (i == 1) {
                    lineTo(midPoint.x, midPoint.y)
                } else {
                    quadraticTo(it.x, it.y, midPoint.x, midPoint.y)
                }
            }
            oldPoint = point
        }
        oldPoint?.let { lineTo(it.x, it.y) }
    }
}

private fun calculateMidpoint(start: Offset, end: Offset) = Offset((start.x + end.x) / 2, (start.y + end.y) / 2)

/**
 * Allocation-free check: do the entries of [current] (in order, excluding those
 * whose id is in [activeIds] or [hiddenIds]) exactly match [reference] by
 * reference identity?
 *
 * Used as the freshness gate for the cached `finalizedLayer` recording in
 * `DrawBox`. The reducer always produces a fresh [Element] instance via
 * `copy(...)` on any mutation, so reference equality is both correct (catches
 * every meaningful change) and cheap (no field comparison).
 *
 * [hiddenIds] is what flips a cache that was recorded *before* the host
 * decided to hide an element. Without including it in the skip set, a Text
 * element about to be edited inline would replay from the cache and ghost
 * underneath the editor.
 *
 * Iterates `current` exactly once, no intermediate list, no boxed iterators.
 */
internal fun staticRefsMatch(
    current: List<Element>,
    activeIds: Set<String>,
    hiddenIds: Set<String>,
    reference: List<Element>,
): Boolean {
    var refIdx = 0
    for (idx in 0 until current.size) {
        val e = current[idx]
        if (e.id in activeIds || e.id in hiddenIds) continue
        if (refIdx >= reference.size) return false
        if (reference[refIdx] !== e) return false
        refIdx++
    }
    return refIdx == reference.size
}

/**
 * Returns the list sorted by [Element.zIndex], or the original instance when it
 * is already in ascending zIndex order. Insertion via `addElement` keeps the
 * list sorted by construction, so the common case is the O(N) scan with zero
 * allocations; only the z-order reorder intents (`bringToFront`/`sendToBack`,
 * `moveSelectionUp`/`moveSelectionDown`) or out-of-order undo state trigger
 * the actual sort.
 */
internal fun List<Element>.sortedByZIndexIfNeeded(): List<Element> {
    var prev = Int.MIN_VALUE
    for (e in this) {
        if (e.zIndex < prev) return this.sortedBy { it.zIndex }
        prev = e.zIndex
    }
    return this
}

/**
 * Per-canvas cache of [Path] objects keyed by [Element.id]. A cache hit requires
 * the stored points list to be the *same instance* as the lookup's points; any
 * mutation in the reducer produces a fresh list via `copy(points = ...)`, so
 * reference equality is both correct and free.
 *
 * Created with `remember { PathCache() }` so it survives recompositions. Stale
 * entries are reclaimed lazily — when the cache grows materially larger than
 * the current element set, [retainOnly] drops the orphans.
 */
internal class PathCache {
    private data class Entry(val pointsRef: List<Offset>, val path: Path)
    private val byId = HashMap<String, Entry>()

    fun pathFor(id: String, points: List<Offset>): Path {
        val existing = byId[id]
        if (existing != null && existing.pointsRef === points) return existing.path
        val fresh = createPath(points)
        byId[id] = Entry(points, fresh)
        return fresh
    }

    /**
     * Drop entries whose ids are no longer in [liveIds]. Cheap to call but not
     * free — only invoke when the live set actually shrank.
     */
    fun retainOnly(liveIds: Set<String>) {
        if (byId.isEmpty()) return
        byId.keys.retainAll(liveIds)
    }

    fun size(): Int = byId.size
}

/**
 * Per-canvas async cache of decoded [ImageBitmap] objects for
 * [io.ak1.drawbox.domain.model.Element.Image] elements. Decoding a typical
 * 1 MB PNG takes several milliseconds and used to run on the UI thread
 * inside the draw pass; this cache moves it onto [Dispatchers.Default] and
 * stores at mip-level (a power-of-two cap on the longer side) so a small
 * placement doesn't hold a source-resolution bitmap in memory.
 *
 * ### Lookup contract
 *
 * [bitmapFor] is **synchronous and non-blocking** — it returns whatever is
 * currently in the cache for `id`:
 *
 * - Exact hit (same `bytes` reference, same mip level): returns the cached
 *   bitmap.
 * - Mip-level mismatch (resize): returns the stale lower / higher-res
 *   bitmap immediately and kicks off a background decode at the new level.
 * - Bytes mismatch (image replaced): returns null (or stale) and kicks off
 *   a fresh decode.
 * - Cold miss: returns null and kicks off the first decode.
 *
 * The draw pass should treat null as "show placeholder"; the next
 * recomposition (triggered by the [androidx.compose.runtime.snapshots.SnapshotStateMap]
 * write) draws the bitmap.
 *
 * ### Race protection
 *
 * Each new decode request bumps a monotonic generation counter. When a
 * decode completes, it only updates the cache if the entry's generation
 * still matches — so a fast-resize storm that supersedes an in-flight
 * decode discards the stale result instead of clobbering the newer one.
 *
 * ### Mip levels
 *
 * The target dimension passed by the caller (typically `placedSize ×
 * viewport.scale`) is rounded **up** to the next power of two within
 * `[MIN_MIP_PX, MAX_MIP_PX]`. The decoded bitmap fits inside that cap on
 * its longer side; the shorter side scales proportionally.
 */
internal class ImageBitmapCache(
    private val scope: CoroutineScope,
) {
    private data class Entry(
        val gen: Long,
        val bytesRef: ByteArray,
        val mipLevelPx: Int,
        val bitmap: ImageBitmap?,
    )

    private val byId = mutableStateMapOf<String, Entry>()
    private var nextGen: Long = 0L

    /**
     * Returns the current cached bitmap for [id], starting a background
     * decode when the key differs from what's stored. The returned value
     * may be `null` (no bitmap available yet) or a stale-resolution bitmap
     * from a previous decode — both are valid "show this now" results.
     *
     * @param targetDim longer-side target in screen pixels (callers
     *   typically pass `max(placedWidth, placedHeight) × viewport.scale`).
     *   Used to pick a mip level; smaller targets get smaller bitmaps.
     */
    fun bitmapFor(id: String, bytes: ByteArray, targetDim: Int): ImageBitmap? {
        val mipLevelPx = mipLevelFor(targetDim)
        val existing = byId[id]
        if (existing != null &&
            existing.bytesRef === bytes &&
            existing.mipLevelPx == mipLevelPx
        ) {
            return existing.bitmap
        }

        // Key changed (bytes swapped, different mip level, or never decoded).
        // Bump the generation, write a provisional entry with the stale bitmap
        // (so the renderer can keep showing something), and kick off a fresh
        // decode in the background. Any prior in-flight decode for the same
        // id with an older generation will be discarded on completion.
        val myGen = ++nextGen
        val staleBitmap = existing?.bitmap
        byId[id] = Entry(
            gen = myGen,
            bytesRef = bytes,
            mipLevelPx = mipLevelPx,
            bitmap = staleBitmap,
        )
        scope.launch(Dispatchers.Default) {
            val decoded = decodeImageBitmapDownsampled(bytes, mipLevelPx, mipLevelPx)
            // Only land the result if our generation is still current. A
            // newer request that arrived during the decode (fast resize,
            // new bytes) supersedes us; we drop the result.
            val current = byId[id]
            if (current != null && current.gen == myGen) {
                byId[id] = current.copy(bitmap = decoded)
            }
        }
        return staleBitmap
    }

    fun retainOnly(liveIds: Set<String>) {
        if (byId.isEmpty()) return
        // SnapshotStateMap.keys.retainAll exists but does an iteration-time
        // check. Build the drop list first to avoid mutation while iterating.
        val drop = byId.keys.filter { it !in liveIds }
        for (id in drop) byId.remove(id)
    }

    fun size(): Int = byId.size

    private fun mipLevelFor(targetDim: Int): Int {
        val clamped = targetDim.coerceIn(MIN_MIP_PX, MAX_MIP_PX)
        var px = MIN_MIP_PX
        while (px < clamped) px *= 2
        return px
    }
}

/**
 * Smallest mip level the cache will produce. A 64×64 thumbnail still fits
 * in this cap, so we don't decode at sub-thumbnail resolutions.
 */
private const val MIN_MIP_PX: Int = 128

/**
 * Largest mip level. Caps memory at this resolution; placements drawn at
 * larger sizes will scale up via the GPU rather than the cache holding a
 * source-resolution bitmap. 2048 px is a reasonable ceiling for canvas
 * use cases (annotation, whiteboard) — much smaller than the photographic
 * source size for typical screenshots.
 */
private const val MAX_MIP_PX: Int = 2048

/**
 * Layout density for [Element.Text]: world pixels map 1:1 onto layout pixels.
 *
 * `Element.Text.fontSize`, `wrapWidth` and `measuredHeight` are all world
 * units, and the wrap box is expressed in the same world space as every other
 * element. Measuring at the device density (the [TextMeasurer] default) would
 * multiply the glyph size by `density × fontScale`, so the same document would
 * render with different text-to-geometry ratios on Android (density ≈ 3) and
 * on desktop (density 1) — and would disagree with `SvgExporter`, which emits
 * `fontSize` as world units. Laying out at density 1 / fontScale 1 keeps one
 * canonical pixel size across platforms and system font-scale settings.
 */
private val WorldTextDensity = Density(density = 1f, fontScale = 1f)

/**
 * Per-canvas cache of [TextLayoutResult] entries for [Element.Text]
 * elements. Laying out a multi-line block runs the platform text shaper —
 * cheap individually but cumulative across hundreds of elements per frame.
 *
 * The cache key is the tuple of fields that participate in layout: the
 * text content, font family key, font size, alignment, bold flag and wrap
 * width. Anything else (color, opacity, rotation, position) is applied at draw
 * time and doesn't invalidate the layout.
 *
 * Entries survive recompositions via `remember`; stale entries are
 * reclaimed by [retainOnly] when the live element set shrinks.
 */
/**
 * Extra layout pixels allowed beyond the element's wrap box.
 *
 * Imported drawings were laid out in Visio's Calibri; the app substitutes the
 * platform sans, whose bold face is a little wider. Visio sets label boxes very
 * tightly (a "ЮВ" cardinal can be 43.19 px wide while the substituted bold
 * glyphs need 44.20 px), so wrapping on the exact box splits single words.
 * The slack is visual only: [Element.Text.wrapWidth], serialization and exports
 * keep the source width.
 */
private const val WRAP_SLACK_PX: Int = 3

/**
 * Whole layout pixels available for a world-space wrap width. Round **up**:
 * layout constraints are integers, and truncating a fractional wrap box can
 * make text that fits its world width wrap onto another line. Add
 * [WRAP_SLACK_PX] for font-substitution differences.
 */
internal fun textLayoutWidth(wrapWidth: Float): Int {
    if (wrapWidth <= 0f) return 1
    return ceil(wrapWidth).toInt() + WRAP_SLACK_PX
}

/**
 * Horizontal draw offset (world px) that places a laid-out text block inside
 * the element's nominal wrap box [wrapWidth].
 *
 * Layout is measured against [textLayoutWidth], which is wider than the wrap
 * box by [WRAP_SLACK_PX]. Compose resolves CENTER/RIGHT alignment inside that
 * wider layout box, which would shift the glyphs right by half the slack
 * (center) or the full slack (right) relative to bounds(), the inline editor
 * and SVG export, which all use the nominal wrap width. LEFT-aligned text
 * starts at the box's left edge and needs no correction.
 */
internal fun textAlignmentOffsetX(
    alignment: TextAlignment,
    wrapWidth: Float,
    layoutWidth: Float,
): Float = when (alignment) {
    TextAlignment.LEFT -> 0f
    TextAlignment.CENTER -> (wrapWidth - layoutWidth) * 0.5f
    TextAlignment.RIGHT -> wrapWidth - layoutWidth
}

/**
 * Largest relative overflow a single word may take just to avoid a mid-word
 * break. Visible labels sit a few percent over their box after font
 * substitution; anything further is a genuinely overlong word that the source
 * layout would have broken too.
 */
private const val SINGLE_WORD_OVERFLOW_FRACTION = 0.25f

/**
 * Layout width that keeps a single word on one line, or null when the word is
 * so much wider than the box that wrapping is correct.
 */
internal fun singleWordLayoutWidth(layoutWidth: Int, intrinsicWidth: Int): Int? {
    if (intrinsicWidth <= layoutWidth) return null
    val maxWidth = layoutWidth + (layoutWidth * SINGLE_WORD_OVERFLOW_FRACTION).toInt()
    return intrinsicWidth.takeIf { it <= maxWidth }
}

internal class TextLayoutCache {
    private data class Key(
        val text: String,
        val fontFamilyKey: String,
        val fontSize: Float,
        val alignment: TextAlignment,
        val wrapWidth: Float,
        val bold: Boolean,
        val italic: Boolean,
        val runs: List<TextRun>,
        val lineHeightMultiplier: Float?,
    )
    private data class Entry(val key: Key, val layout: TextLayoutResult)
    private val byId = HashMap<String, Entry>()

    fun layoutFor(
        id: String,
        text: String,
        fontFamilyKey: String,
        fontSize: Float,
        alignment: TextAlignment,
        wrapWidth: Float,
        measurer: TextMeasurer,
        bold: Boolean = false,
        italic: Boolean = false,
        runs: List<TextRun> = emptyList(),
        lineHeightMultiplier: Float? = null,
    ): TextLayoutResult {
        val key = Key(
            text,
            fontFamilyKey,
            fontSize,
            alignment,
            wrapWidth,
            bold,
            italic,
            runs,
            lineHeightMultiplier,
        )
        val existing = byId[id]
        if (existing != null && existing.key == key) return existing.layout
        val base = TextBlockStyle(
            fontFamilyKey = fontFamilyKey,
            fontSize = fontSize,
            bold = bold,
            italic = italic,
            alignment = alignment,
            lineHeightMultiplier = lineHeightMultiplier,
        )
        val style = base.toComposeTextStyle()
        // Pin both constraints to the wrap box. Measuring with maxWidth only
        // returns the intrinsic line width, which makes TextAlign.CENTER/RIGHT
        // a no-op for text shorter than its box (Visio labels, for example).
        val layoutWidth = textLayoutWidth(wrapWidth)
        val annotated = buildAnnotatedText(text, runs, base)
        fun layoutAt(width: Int): TextLayoutResult = measurer.measure(
            text = annotated,
            style = style,
            constraints = Constraints(
                minWidth = width,
                maxWidth = width,
            ),
            softWrap = true,
            // `fontSize.sp` under this density = `fontSize` layout pixels, i.e.
            // world units (see [WorldTextDensity]).
            density = WorldTextDensity,
        )
        var layout = layoutAt(layoutWidth)
        // Visio never breaks a single word: a label that only exceeds its box
        // because the substituted font is wider must stay on one line. Measure
        // its intrinsic width only for such near-boundary cases.
        if (layout.lineCount > 1 && text.isNotEmpty() && text.none { it.isWhitespace() }) {
            val intrinsicWidth = ceil(
                measurer.measure(
                    text = annotated,
                    style = style,
                    constraints = Constraints(),
                    softWrap = false,
                    density = WorldTextDensity,
                ).size.width.toFloat(),
            ).toInt()
            singleWordLayoutWidth(layoutWidth, intrinsicWidth)?.let { width ->
                layout = layoutAt(width)
            }
        }
        byId[id] = Entry(key, layout)
        return layout
    }

    fun retainOnly(liveIds: Set<String>) {
        if (byId.isEmpty()) return
        byId.keys.retainAll(liveIds)
    }

    fun size(): Int = byId.size
}

