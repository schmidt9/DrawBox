@file:OptIn(ExperimentalUuidApi::class)

package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * One color stop of a [ShapeGradient].
 *
 * @property offset Position along the gradient axis, 0..1.
 * @property color Stop color; its alpha participates in the gradient.
 */
data class GradientStop(
    val offset: Float,
    val color: Color,
)

/**
 * Linear gradient fill for an [Element.Shape].
 *
 * Endpoints are stored in the shape's unrotated world coordinate frame, like
 * [Element.Shape.points]; element rotation is applied as a render-time
 * transform and carries the gradient with it. When present this overrides
 * [Element.Shape.fillColor]; the stroke is unaffected.
 */
data class ShapeGradient(
    val start: Offset,
    val end: Offset,
    val stops: List<GradientStop>,
)

/** True when the shape paints a fill, solid or gradient. */
val Element.Shape.hasFill: Boolean
    get() = fillColor != null || fillGradient != null

/** Vertical placement of a [Element.Text] block inside its [TextFrame]. */
enum class TextVerticalAlignment { TOP, MIDDLE, BOTTOM }

/**
 * A fixed-height text frame that positions the laid-out block vertically.
 *
 * Used by Visio import, where the shape's text block (`TxtWidth`/`TxtHeight`
 * and `VerticalAlign`) defines the frame and the text may wrap to a height
 * that is only known after layout. A user resize in the editor also writes a
 * frame so the dragged height is preserved even after the next layout pass;
 * such frames set [userSized] so bounds honor them without text-box paint.
 * [top] and [height] are in the element's unrotated world frame, like
 * [Element.Text.topLeft].
 */
data class TextFrame(
    val top: Float,
    val height: Float,
    val verticalAlignment: TextVerticalAlignment = TextVerticalAlignment.MIDDLE,
    /**
     * True for a frame created by resizing the text box in the editor (as
     * opposed to an imported placement frame). Bounds and hit testing use
     * the frame even when the text has no background/border, and starting an
     * inline edit drops the frame so the box fits the text again.
     */
    val userSized: Boolean = false,
)

/**
 * Top-left of a text block after applying its [Element.Text.textFrame] to a
 * block [layoutHeight] pixels tall. Without a frame this is the stored
 * [Element.Text.topLeft].
 */
/**
 * Effective vertical alignment of a text block: a frame's alignment is
 * authoritative for framed text (Visio import and resized boxes), otherwise
 * the text's own choice applies. The box height equals the text height for an
 * unframed block, so the choice becomes visible once the box is taller.
 */
val Element.Text.effectiveVerticalAlignment: TextVerticalAlignment
    get() = textFrame?.verticalAlignment ?: verticalAlignment

fun Element.Text.framedTopLeft(layoutHeight: Float = measuredHeight): Offset {
    val frame = textFrame ?: return topLeft
    val y = when (frame.verticalAlignment) {
        TextVerticalAlignment.TOP -> frame.top
        TextVerticalAlignment.MIDDLE -> frame.top + (frame.height - layoutHeight) * 0.5f
        TextVerticalAlignment.BOTTOM -> frame.top + frame.height - layoutHeight
    }
    return Offset(topLeft.x, y)
}

/**
 * World-space rectangle of a text box: the union of the wrap/text block
 * ([topLeft], [Element.Text.wrapWidth] × [Element.Text.measuredHeight]) and
 * the fixed [Element.Text.textFrame] when present. The laid-out text block is
 * always included, so the box grows with edited text that overflows its frame.
 */
fun Element.Text.textBoxBounds(): Rect {
    val block = Rect(
        left = topLeft.x,
        top = topLeft.y,
        right = topLeft.x + wrapWidth,
        bottom = topLeft.y + measuredHeight,
    )
    val frame = textFrame
    if (frame == null || !frame.top.isFinite() || !frame.height.isFinite() || frame.height <= 0f) {
        return block
    }
    val frameRect = Rect(
        left = topLeft.x,
        top = frame.top,
        right = topLeft.x + wrapWidth,
        bottom = frame.top + frame.height,
    )
    return Rect(
        left = minOf(block.left, frameRect.left),
        top = minOf(block.top, frameRect.top),
        right = maxOf(block.right, frameRect.right),
        bottom = maxOf(block.bottom, frameRect.bottom),
    )
}

/** Whether this text paints a box (background fill or border). */
fun Element.Text.hasTextBoxPaint(): Boolean = backgroundColor != null || borderColor != null

/**
 * World-space rectangle painted with [Element.Text.backgroundColor]. Null
 * when the text has no background.
 */
fun Element.Text.textBackgroundBounds(): Rect? =
    if (backgroundColor == null) null else textBoxBounds()

/**
 * Base sealed class for all drawable elements on the canvas.
 *
 * The [Element] type system allows the renderer to handle different drawing
 * primitives uniformly. Use pattern matching or `when` expressions to handle
 * different element types.
 *
 * @property id Unique identifier for this element
 * @property zIndex Layering order (higher values appear on top)
 * @property type String identifier of the element type for serialization
 *
 * @see Element.Path
 * @see Element.Shape
 */
/**
 * Sparse per-substring style override over an [Element.Text]'s block-level
 * style. Offsets are UTF-16 code-unit indices into [Element.Text.text] (the
 * same units [androidx.compose.ui.text.AnnotatedString] uses).
 *
 * A `null` field inherits the block style; `false` for [bold] / [italic] means
 * explicitly normal, which matters when the block base is bold or italic.
 * [alignment] is paragraph-scoped: it applies to the whole paragraph containing
 * the run (bounded by `\n`), and normalization keeps at most one
 * alignment-bearing run per paragraph.
 *
 * Runs are kept sorted, non-overlapping, and clamped by
 * [io.ak1.drawbox.domain.model.normalizeTextRuns].
 */
data class TextRun(
    val start: Int,
    val end: Int,
    val fontFamilyKey: String? = null,
    val fontSize: Float? = null,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val alignment: TextAlignment? = null,
)

sealed class Element {
    abstract val id: String
    /**
     * User-owned "lock aspect ratio" switch from Shape properties. Supported
     * for shapes (except lines/arrows), text, paths, images and groups;
     * ignored where [supportsAspectLock] is false.
     */
    abstract val lockAspectRatio: Boolean
    abstract val zIndex: Int
    abstract val type: String

    /**
     * Rotation in degrees, applied around the element's axis-aligned bounding box
     * center at render time. Points stored on the element are in the unrotated
     * (logical) coordinate space.
     *
     * Default 0f preserves back-compat with drawings created before rotation
     * existed.
     */
    abstract val rotation: Float

    /**
     * Epoch milliseconds at which this element was first created. Used for
     * ordered replay (and later as a tie-break source for collab clocks). 0L
     * means "unknown" — element predates the timestamp field; consumers that
     * sort by createdAt should treat 0 as "earliest".
     */
    abstract val createdAt: Long

    /**
     * Epoch milliseconds at which any property of this element last changed.
     * On creation, equals [createdAt]. Bumped via [touched] on every
     * mutation path so sync layers can resolve concurrent edits with LWW
     * semantics.
     */
    abstract val modifiedAt: Long

    /**
     * Human-readable, page-unique name assigned automatically when the element
     * is created (for example `Rectangle 1`, `Group 2`). Used by the layers
     * screen; blank for elements loaded from documents written before names
     * existed, in which case a name is generated on load.
     */
    abstract val name: String

    /**
     * ID of the [Layer] this element belongs to, or null when unattached.
     * Only meaningful on **top-level** elements; nested descendants always
     * carry null. Layer membership affects visibility and interaction only —
     * it never changes z-order.
     */
    abstract val layerId: String?

    /**
     * Represents a freehand drawn path created in PEN mode.
     *
     * A path is a series of connected points drawn by the user. It's rendered
     * as a continuous curve with the specified stroke properties.
     *
     * @property points List of (x, y) coordinates along the path
     * @property strokeColor Color of the path stroke
     * @property strokeWidth Width/thickness of the stroke
     * @property alpha Opacity of the path (0.0 = transparent, 1.0 = opaque)
     * @property zIndex Layer ordering - higher values render on top
     *
     * @see androidx.compose.ui.graphics.drawscope.DrawScope.drawPath with Stroke style
     */
    /**
     * One sample along a freehand pen stroke.
     *
     * The required fields ([position], [width]) are what the OSS renderer
     * consumes. The optional fields are nullable so unit-pressure / mouse /
     * touch strokes carry zero overhead and serialize cleanly:
     *
     * - [tilt] — pen altitude angle in degrees, `0.0` = perpendicular to the
     *   screen, `90.0` = parallel. Reported by Apple Pencil and S Pen.
     *   Consumed by tilt-aware brush renderers (Pro). OSS renders without it.
     * - [azimuth] — pen rotation around its own axis in degrees, `0.0..360.0`.
     *   Reported by Apple Pencil. Drives calligraphy-style brush orientation
     *   in tilt-aware renderers. OSS renders without it.
     *
     * Velocity is intentionally NOT stored — it is derivable from position
     * deltas between successive samples and [Element.modifiedAt]; storing it
     * would duplicate data the renderer can compute on demand.
     */
    data class PathSample(
        val position: Offset,
        val width: Float,
        val tilt: Float? = null,
        val azimuth: Float? = null,
    )

    data class Path(
        override val id: String = Uuid.random().toString(),
        override val type: String = "Path",
        /**
         * Ordered samples along the stroke. Each sample carries both its
         * world-space position and its width, so pressure-modulated strokes
         * are represented natively without a parallel widths list. Uniform
         * strokes simply set every sample's width to [strokeWidth].
         */
        val samples: List<PathSample>,
        val strokeColor: Color,
        /**
         * Default width applied to new samples appended during the active
         * stroke. Existing samples carry their own width; setters that
         * mutate width across the whole stroke (`SetSelectedStrokeWidth`)
         * overwrite every sample's width to keep the stroke uniform.
         */
        val strokeWidth: Float,
        val alpha: Float,
        override val zIndex: Int = 0,
        override val rotation: Float = 0f,
        /** Stroke pattern for the freehand path. SOLID keeps the natural pencil feel. */
        val strokeStyle: StrokeStyle = StrokeStyle.SOLID,
        override val createdAt: Long = 0L,
        override val modifiedAt: Long = 0L,
        override val name: String = "",
        override val layerId: String? = null,
        override val lockAspectRatio: Boolean = false,
    ) : Element()

    /**
     * Represents a geometric shape created in shape modes (RECTANGLE, CIRCLE, etc).
     *
     * A shape is defined by two points (start and end) and a shape type that
     * determines how the space between them is rendered. Shapes can be filled
     * or stroked based on the [fillColor] property.
     *
     * @property shapeType Type of shape to render (RECTANGLE, CIRCLE, etc)
     * @property points Two-element list containing start and end points:
     *   - points[0] = start point
     *   - points[1] = end point (last point)
     * @property strokeColor Color for shape outline/stroke
     * @property fillColor Optional fill color. If null, shape is stroked only
     * @property strokeWidth Width/thickness of the stroke
     * @property zIndex Layer ordering - higher values render on top
     *
     * @see ShapeType for available shape types
     * @see androidx.compose.ui.graphics.drawscope.DrawScope.drawRect, drawCircle, drawPath for rendering details
     */
    /**
     * Bitmap element placed on the canvas. `bytes` is the raw encoded payload
     * (PNG / JPEG / WebP) and the source of truth — the renderer decodes it
     * into an [androidx.compose.ui.graphics.ImageBitmap] on demand and caches
     * the result keyed by [id]. Resize / rotate / move / select reuse the
     * standard two-point AABB infrastructure.
     *
     * @property bytes Raw encoded image bytes; never decoded until rendered.
     * @property intrinsicSize Pixel dimensions of the source image, used to
     *   preserve aspect ratio on initial placement and to drive SVG export's
     *   `width` / `height` attributes.
     * @property points Two-corner AABB in world space: `[topLeft, bottomRight]`.
     * @property opacity Alpha applied at render time, independent of any
     *   alpha already baked into the source pixels.
     */
    data class Image(
        override val id: String = Uuid.random().toString(),
        override val type: String = "Image",
        val bytes: ByteArray,
        val intrinsicSize: Size,
        val points: List<Offset>,
        val opacity: Float = 1f,
        override val zIndex: Int = 0,
        override val rotation: Float = 0f,
        override val createdAt: Long = 0L,
        override val modifiedAt: Long = 0L,
        override val name: String = "",
        override val layerId: String? = null,
        override val lockAspectRatio: Boolean = false,
    ) : Element() {
        // ByteArray defaults to reference equality, which would make two
        // identical-bytes copies of the same image compare unequal. Override
        // so undo/redo snapshots that re-decode the same payload behave
        // correctly. Keep id out of equality so element-level identity is
        // already determined by id elsewhere; here we want structural
        // equality for diffing.
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Image) return false
            if (id != other.id) return false
            if (intrinsicSize != other.intrinsicSize) return false
            if (points != other.points) return false
            if (opacity != other.opacity) return false
            if (zIndex != other.zIndex) return false
            if (rotation != other.rotation) return false
            if (createdAt != other.createdAt) return false
            if (modifiedAt != other.modifiedAt) return false
            if (name != other.name) return false
            if (layerId != other.layerId) return false
            return bytes.contentEquals(other.bytes)
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + intrinsicSize.hashCode()
            result = 31 * result + points.hashCode()
            result = 31 * result + opacity.hashCode()
            result = 31 * result + zIndex
            result = 31 * result + rotation.hashCode()
            result = 31 * result + createdAt.hashCode()
            result = 31 * result + modifiedAt.hashCode()
            result = 31 * result + bytes.size
            result = 31 * result + name.hashCode()
            result = 31 * result + (layerId?.hashCode() ?: 0)
            return result
        }
    }

    /**
     * Block-level plain-text element with optional inline styling. The
     * block-level [fontFamilyKey]/[fontSize]/[bold]/[italic]/[alignment] define
     * the base style; [runs] override it for substrings (including
     * paragraph-level alignment).
     *
     * Two-piece geometry — the user owns the *wrap width* (and, after a
     * vertical resize, an explicit box frame stored in [textFrame]), while the
     * renderer owns the *measured height*. After every layout, if the rendered
     * height drifts from [measuredHeight], the renderer dispatches a
     * non-snapshotting
     * [io.ak1.drawbox.domain.model.Intent.SyncTextMeasuredHeight] to bring the
     * model back in sync — so [bounds] is always accurate without the data
     * layer needing a [androidx.compose.ui.text.TextMeasurer].
     *
     * Resize semantics follow from this split: dragging a horizontal handle
     * changes [wrapWidth] (causing a re-wrap and a height update on the next
     * frame); dragging a vertical or corner handle also writes a user-sized
     * [TextFrame] so the new box height is preserved while not editing.
     * Starting an inline edit drops the frame ([Intent.FitTextHeight]) so the
     * box fits the text again, and that fitted height persists after editing.
     *
     * @property text Raw string content. Newlines (`\n`) are honored as hard
     *   breaks; auto-wrap fills each visual line up to [wrapWidth]. This stays
     *   the canonical plain text; [runs] are offsets into it.
     * @property fontFamilyKey Logical name resolved via the host-side
     *   [io.ak1.drawbox.presentation.viewmodel.DrawBoxController.registerFont]
     *   registry. Unknown keys fall back to `sans`.
     * @property fontSize Em size in world pixels.
     * @property color Text color.
     * @property alignment Horizontal alignment inside the wrap box.
     * @property topLeft World-space top-left corner of the wrap box.
     * @property wrapWidth World-space wrap width — the only knob the user
     *   manipulates via resize handles.
     * @property measuredHeight Renderer-owned cached height. Initialized to a
     *   single-line guess at insertion time and refreshed by the sync intent
     *   after the first layout pass. Never written by user gestures.
     * @property opacity Render-time alpha (0.0..1.0), independent of [color]'s
     *   own alpha channel.
     * @property rotation Clockwise degrees around the wrap box's centre,
     *   applied at render/hit-test/export time like every other element.
     *   [topLeft] and [wrapWidth] stay the unrotated box.
     * @property runs Sparse per-substring style overrides, normalized to be
     *   sorted, clamped and non-overlapping. Empty for uniformly styled text.
     */
    data class Text(
        override val id: String = Uuid.random().toString(),
        override val type: String = "Text",
        val text: String,
        val fontFamilyKey: String = DEFAULT_FONT_FAMILY_KEY,
        val fontSize: Float,
        val color: Color,
        val alignment: TextAlignment = TextAlignment.LEFT,
        val topLeft: Offset,
        val wrapWidth: Float,
        val measuredHeight: Float,
        val opacity: Float = 1f,
        override val zIndex: Int = 0,
        override val rotation: Float = 0f,
        override val createdAt: Long = 0L,
        override val modifiedAt: Long = 0L,
        override val name: String = "",
        override val layerId: String? = null,
        override val lockAspectRatio: Boolean = false,
        /**
         * Render with the platform bold face. Optional and false by default so
         * documents written before bold existed load unchanged.
         */
        val bold: Boolean = false,
        /** Render with the platform italic face; false by default. */
        val italic: Boolean = false,
        /** Sparse inline style overrides; see [TextRun]. */
        val runs: List<TextRun> = emptyList(),
        /**
         * Optional line-height multiplier applied to [fontSize] (Visio's
         * `SpLine = -1.2` becomes `1.2`). Null keeps the platform/font
         * default; additive optional JSON field so older documents are
         * unaffected.
         */
        val lineHeightMultiplier: Float? = null,
        /**
         * Optional fixed text frame. When set, the renderer positions the
         * measured block vertically inside the frame ([framedTopLeft]) and
         * the sync intent updates [topLeft] to match, so bounds, hit testing
         * and the inline editor see the same placement. Additive optional
         * JSON field; null keeps the plain [topLeft] behaviour.
         */
        val textFrame: TextFrame? = null,
        /**
         * Optional fill painted behind the text box: the fixed [textFrame]
         * when present, otherwise the wrap box ([wrapWidth] ×
         * [measuredHeight]). Drawn before the glyphs with the element's
         * rotation and [opacity]. Additive optional JSON field (shared
         * `fillColor` wire slot); null keeps the box transparent.
         */
        val backgroundColor: Color? = null,
        /**
         * Optional border outline around the text box (same rectangle as
         * [backgroundColor]). Null means no border; [borderWidth] is the
         * stroke width in world pixels. Additive optional JSON fields.
         */
        val borderColor: Color? = null,
        val borderWidth: Float = 1f,
        /**
         * Vertical placement of the glyph block inside the text box. TOP is
         * the natural default for unframed text; a resized or imported
         * [textFrame] carries its own alignment, which wins while present
         * ([effectiveVerticalAlignment]). Persisted through the shared
         * `textVerticalAlignment` wire field.
         */
        val verticalAlignment: TextVerticalAlignment = TextVerticalAlignment.TOP,
    ) : Element()

    data class Shape(
        override val id: String = Uuid.random().toString(),
        override val type: String = "Shape",
        val shapeType: ShapeType,
        val points: List<Offset>,
        val strokeColor: Color,
        val fillColor: Color? = null,
        val strokeEnabled: Boolean = true,
        val strokeWidth: Float,
        override val zIndex: Int = 0,
        override val rotation: Float = 0f,
        /**
         * Corner radius in world pixels for [ShapeType.RECTANGLE] and
         * [ShapeType.TRIANGLE]. Ignored for circle, line, arrow. 0 = sharp.
         * Auto-clamped at render time so it never exceeds half the shortest
         * adjacent edge.
         */
        val cornerRadius: Float = 0f,
        /**
         * Stroke pattern for non-filled rendering. Solid by default. For arrows
         * the body line follows this style; the head stays solid for clarity.
         */
        val strokeStyle: StrokeStyle = StrokeStyle.SOLID,
        /**
         * Offset of the curve's mid-point from the straight-line midpoint of
         * `points[0]` → `points.last()`. Only meaningful for [ShapeType.LINE]
         * and [ShapeType.ARROW]; ignored otherwise. `Offset.Zero` (default) =
         * straight. Non-zero = the line/arrow renders as a quadratic bezier
         * arcing through `midpoint + bend`.
         */
        val bend: Offset = Offset.Zero,
        /**
         * ID of the element this arrow's start endpoint is bound to. When set
         * and the bound element moves/resizes/rotates, the arrow's start point
         * follows. Only honored for [ShapeType.ARROW].
         */
        val startBinding: String? = null,
        /**
         * ID of the element this arrow's end endpoint is bound to. Behaves like
         * [startBinding] for the end point. Only honored for [ShapeType.ARROW].
         */
        val endBinding: String? = null,
        override val createdAt: Long = 0L,
        override val modifiedAt: Long = 0L,
        /**
         * Optional linear gradient fill in the shape's unrotated world frame.
         * When non-null it overrides [fillColor]; the stroke is unaffected.
         * Ignored by [ShapeType.LINE] and [ShapeType.ARROW].
         */
        val fillGradient: ShapeGradient? = null,
        override val name: String = "",
        override val layerId: String? = null,
        override val lockAspectRatio: Boolean = false,
        /**
         * Axis-aligned bounds of a [ShapeType.CIRCLE] deformed into an oval by
         * an edge-handle resize. Null keeps the round circle derived from
         * [points] (the two diameter endpoints). When set, [points] is kept as
         * a horizontal diameter for legacy and plugin consumers, but this rect
         * is the authoritative source for bounds, rendering and hit testing.
         */
        val ellipse: Rect? = null,
        /**
         * Compound outline for a [ShapeType.POLYGON] produced by a boolean
         * operation (Union). Empty means the shape is the single contour in
         * [points]. When non-empty this list is authoritative: the shape is
         * filled with the even-odd rule, so nested contours become holes and
         * separate contours are disjoint parts. [points] mirrors the largest
         * outer contour so legacy readers and plugin selection still see a
         * usable outline (holes are not visible to them).
         *
         * Every contour is stored in the same unrotated parent frame as
         * [points]; [rotation] is applied at render time.
         */
        val contours: List<List<Offset>> = emptyList(),
    ) : Element()

    /**
     * A measured distance annotation. [start] and [end] are the measured
     * points (the feet the witness legs point at); [height] is the signed
     * perpendicular distance from that segment to the dimension line.
     * [labelOffset] moves the caption from its default position, in the
     * segment's local frame (along, away from the line).
     *
     * Orientation is carried by the anchor segment itself; [rotation] is
     * unused and remains zero. Transforms rewrite the geometry so handle
     * pinning stays exact. The displayed number is not stored: it is derived
     * from the measured length by a host-supplied formatter.
     */
    data class Dimension(
        override val id: String = Uuid.random().toString(),
        override val type: String = "Dimension",
        val start: Offset,
        val end: Offset,
        val height: Float,
        val labelOffset: Offset = Offset.Zero,
        val strokeColor: Color = Color.Black,
        val strokeWidth: Float = 1f,
        val fontSize: Float = 16f,
        val bold: Boolean = true,
        override val zIndex: Int = 0,
        override val rotation: Float = 0f,
        override val createdAt: Long = 0L,
        override val modifiedAt: Long = 0L,
        override val name: String = "",
        override val layerId: String? = null,
        override val lockAspectRatio: Boolean = false,
    ) : Element()

    /**
     * A container of elements manipulated as one unit. Children are stored in
     * this group's local frame (before [rotation]); nesting is supported.
     * Groups have no paint of their own — only their children are rendered.
     *
     * @property children Elements and nested groups in local-frame coordinates.
     * @property rotation Rotation around [bounds] center, persisted with the
     *   drawing so selection chrome stays rotated across enter/exit.
     */
    data class Group(
        override val id: String = Uuid.random().toString(),
        override val type: String = "Group",
        val children: List<Element>,
        override val zIndex: Int = 0,
        override val rotation: Float = 0f,
        override val createdAt: Long = 0L,
        override val modifiedAt: Long = 0L,
        override val name: String = "",
        override val layerId: String? = null,
        override val lockAspectRatio: Boolean = false,
    ) : Element()
}

/**
 * The spatial positions of every sample in a freehand stroke, in order.
 * Use this when the caller only cares about geometry (bounds, hit testing,
 * path tessellation); reach for [Element.Path.samples] directly when widths
 * are also needed.
 */
val Element.Path.positions: List<Offset> get() = samples.map { it.position }

/**
 * Stamp [Element.modifiedAt] with [now] (defaults to current epoch ms).
 * Call this on every mutation site so sync layers see a fresh LWW timestamp.
 */
@OptIn(kotlin.time.ExperimentalTime::class)
fun Element.touched(now: Long = kotlin.time.Clock.System.now().toEpochMilliseconds()): Element =
    when (this) {
        is Element.Path -> copy(modifiedAt = now)
        is Element.Shape -> copy(modifiedAt = now)
        is Element.Image -> copy(modifiedAt = now)
        is Element.Text -> copy(modifiedAt = now)
        is Element.Dimension -> copy(modifiedAt = now)
        is Element.Group -> copy(modifiedAt = now)
    }

/**
 * Horizontal alignment inside an [Element.Text]'s wrap box.
 */
enum class TextAlignment { LEFT, CENTER, RIGHT }

/**
 * Default font family key used when no [Element.Text.fontFamilyKey] is
 * specified and as the fallback when a referenced key isn't registered.
 */
const val DEFAULT_FONT_FAMILY_KEY: String = "sans"

/** Keys for the SDK's built-in font families. Hosts can register additional
 *  families via the controller; these three are always available. */
object BuiltinFontFamilyKeys {
    const val SANS: String = "sans"
    const val SERIF: String = "serif"
    const val MONO: String = "mono"
}

/**
 * Defines how [Element.Shape] is rendered on the canvas.
 *
 * Each shape type has specific rendering rules and geometry calculations:
 * - RECTANGLE: Axis-aligned rectangle using top-left and dimensions
 * - CIRCLE: Circle with center calculated from start/end points
 * - TRIANGLE: Isosceles triangle pointing upward
 * - ARROW: Arrow with line and scaled arrowhead
 * - LINE: Straight line between two points
 *
 * @see Element.Shape
 * @see io.ak1.drawbox.DrawBox rendering functions (drawRect, drawCircle, drawTriangle, etc)
 */
sealed class ShapeType {
    /** Axis-aligned rectangle shape */
    data object RECTANGLE : ShapeType()
    /** Circular shape */
    data object CIRCLE : ShapeType()
    /** Triangle shape */
    data object TRIANGLE : ShapeType()
    /** Arrow shape with intelligent head sizing */
    data object ARROW : ShapeType()
    /** Straight line shape */
    data object LINE : ShapeType()
    /** Closed polygon defined by an arbitrary ordered list of vertices */
    data object POLYGON : ShapeType()
}

/**
 * Stroke pattern applied when rendering a stroked (non-filled) [Element.Shape].
 *
 * Has no effect on filled shapes, and is intentionally not applied to
 * [Element.Path] (freehand strokes stay continuous to preserve pencil feel).
 */
enum class StrokeStyle { SOLID, DASHED, DOTTED }
