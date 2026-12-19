package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color

/**
 * Represents the current drawing mode, determining what type of element is created
 * when the user interacts with the canvas.
 *
 * Each mode maps to a specific [Element] type and rendering behavior:
 * - [PEN]: Creates [Element.Path] for freehand drawing
 * - [RECTANGLE]: Creates [Element.Shape] with [ShapeType.RECTANGLE]
 * - [CIRCLE]: Creates [Element.Shape] with [ShapeType.CIRCLE]
 * - [TRIANGLE]: Creates [Element.Shape] with [ShapeType.TRIANGLE]
 * - [ARROW]: Creates [Element.Shape] with [ShapeType.ARROW]
 * - [LINE]: Creates [Element.Shape] with [ShapeType.LINE]
 * - [SELECT]: Selects existing elements. Tap to select, drag to move, drag a handle
 *   to resize or rotate, drag on empty space to marquee-select multiple elements.
 * - [ERASER]: Tap or drag to delete elements whose body intersects the eraser
 *   radius. Whole-element (object) eraser — strokes/shapes are removed atomically.
 *
 * The mode is read from [State.mode] and passed to [DrawBox], which uses it to
 * determine how to interpret user gestures.
 */
sealed class Mode {
    /** Freehand drawing mode - creates continuous paths from user input */
    data object PEN : Mode()
    /** Rectangle shape mode */
    data object RECTANGLE : Mode()
    /** Circle shape mode */
    data object CIRCLE : Mode()
    /** Triangle shape mode */
    data object TRIANGLE : Mode()
    /** Arrow shape mode with intelligent head sizing */
    data object ARROW : Mode()
    /** Line shape mode */
    data object LINE : Mode()
    /**
     * Polygon mode — tap or drag adds a vertex to the active polygon.
     * The host finishes or cancels it with [Intent.FinishPolygon] /
     * [Intent.CancelPolygon]; [State.activePolygonId] tracks the in-progress
     * element.
     */
    data object POLYGON : Mode()
    /** Dimension mode — drag from the first measured point to the second. */
    data object DIMENSION : Mode()
    /** Selection mode - tap / drag to select, move, resize, rotate existing elements */
    data object SELECT : Mode()
    /** Pan mode - drag pans the camera; useful for navigating the infinite canvas */
    data object PAN : Mode()
    /**
     * Plain-text mode — a tap on a top-level [Element.Text] opens it for
     * in-place editing ([Event.TextEditRequested]); a tap on empty canvas
     * inserts a new empty [Element.Text] at the tap position. The sample app
     * opens a modal text field to gather the actual content; embedders can
     * mirror that pattern or provide an inline editor.
     */
    data object TEXT : Mode()
    /**
     * Object eraser — tap or drag to delete any element whose body intersects
     * the eraser radius. Whole-element (not pixel-level): a single hit removes
     * the entire stroke or shape. Undoable as one gesture.
     */
    data object ERASER : Mode()
}

/**
 * Per-tool snapshot captured by [State.toolMemory]. Restored to [State]'s
 * top-level style fields when the user swaps back to a tool.
 */
data class ToolSettings(
    val strokeColor: Color,
    val strokeWidth: Float,
    val strokeStyle: StrokeStyle,
    val cornerRadius: Float,
    val fillColor: Color?,
    val strokeEnabled: Boolean,
    val fontSize: Float,
    val fontFamilyKey: String,
    val textAlignment: TextAlignment,
    val textBold: Boolean = false,
    val textItalic: Boolean = false,
    val textVerticalAlignment: TextVerticalAlignment = TextVerticalAlignment.TOP,
)

/** Modes that carry meaningful per-tool style. Utility modes are excluded. */
private val PersistedModes: Set<Mode> = setOf(
    Mode.PEN, Mode.RECTANGLE, Mode.CIRCLE, Mode.TRIANGLE,
    Mode.ARROW, Mode.LINE, Mode.POLYGON, Mode.TEXT,
)

/**
 * Whether [mode] participates in [State.toolMemory] save/restore on
 * [Intent.SetMode].
 */
fun Mode.persistsSettings(): Boolean = this in PersistedModes

/**
 * Resize handle positions around a selected element's bounding box. Eight
 * handles in total: four corners and four edge midpoints.
 */
enum class ResizeHandle {
    TopLeft, Top, TopRight, Right, BottomRight, Bottom, BottomLeft, Left,
}

/**
 * Represents the complete immutable state of the drawing canvas.
 *
 * All drawing operations produce a new [State] instance rather than mutating
 * the existing one, following functional programming principles. This ensures:
 * - Clear state history for undo/redo
 * - Predictable state changes
 * - Easy debugging and testing
 *
 * @property elements List of all drawable elements currently on canvas
 * @property history Stack of prior element snapshots for undo. Newest entry is last.
 * @property future Stack of element snapshots for redo (populated when Undo runs).
 * @property selectedIds IDs of currently selected elements. Drives selection chrome
 *           rendering and the targets of move/resize/rotate/delete intents.
 * @property marqueeRect Transient rectangle drawn while a marquee selection is in
 *           progress. Null when no marquee is active. Not undoable.
 * @property strokeColor Color for drawing lines and shape strokes
 * @property strokeWidth Width/thickness of strokes in pixels
 * @property opacity Alpha channel for drawing (0.0 = transparent, 1.0 = opaque)
 * @property bgColor Solid background color of the canvas (painted underneath [bgPattern])
 * @property bgPattern Optional repeating image tiled above [bgColor] and below all elements;
 *           runtime decoration only and not persisted by JSON/SVG export
 * @property mode Current drawing mode determining what gets created on user input
 *
 * @see Element
 * @see Intent
 * @see Mode
 * @see BackgroundPattern
 */
/**
 * One undo/redo checkpoint. Elements and layers are captured atomically so a
 * layer deletion can restore its attached shapes and the layer itself in one
 * step.
 */
data class StateSnapshot(
    val elements: List<Element> = emptyList(),
    val layers: List<Layer> = emptyList(),
)

data class State(
    val elements: List<Element> = emptyList(),
    /**
     * Page-local layers in creation order. Layers control visibility and
     * interaction of attached top-level elements; they never affect z-order
     * and cannot be reordered.
     */
    val layers: List<Layer> = emptyList(),
    val history: List<StateSnapshot> = emptyList(),
    val future: List<StateSnapshot> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    /**
     * IDs of entered groups, outermost first. Transient selection scope: while
     * non-empty, selection targets are direct children of the innermost group.
     * Not serialized; cleared by undo/redo, import, and mode changes.
     */
    val groupPath: List<String> = emptyList(),
    val marqueeRect: Rect? = null,
    /**
     * ID of the polygon currently being built in [Mode.POLYGON], if any.
     * Transient: not serialized; cleared by finish, cancel, delete, undo/redo,
     * or switching away from [Mode.POLYGON].
     */
    val activePolygonId: String? = null,
    val viewport: Viewport = Viewport(),
    val tempPanActive: Boolean = false,
    val strokeColor: Color = Color.Red,
    val strokeWidth: Float = 10f,
    val currentItemCornerRadius: Float = 0f,
    val currentItemStrokeStyle: StrokeStyle = StrokeStyle.SOLID,
    /**
     * Default fill color applied to new [Element.Shape]s (rect/circle/triangle).
     * `null` means stroke-only — the shape renders without a fill. Mutated by
     * [Intent.SetFillColor]; the selection form [Intent.SetSelectedFillColor]
     * writes to selected elements instead.
     */
    val currentItemFillColor: Color? = null,
    /**
     * Whether the outline pass is drawn on new [Element.Shape]s. When `false`,
     * new shapes render fill-only. Mutated by [Intent.SetStrokeEnabled]; the
     * selection form [Intent.SetSelectedStrokeEnabled] writes to selected
     * elements instead.
     */
    val currentItemStrokeEnabled: Boolean = true,
    /**
     * Per-tool memory: each drawing mode (PEN, RECTANGLE, CIRCLE, TRIANGLE,
     * ARROW, LINE, TEXT) snapshots its own color / width / style / fill /
     * corner / text settings. On [Intent.SetMode] the outgoing mode's current
     * top-level fields are captured here, and the incoming mode's saved
     * settings are restored to the top-level fields. Non-drawing modes
     * (SELECT, ERASER, PAN) don't participate — they pass through settings
     * untouched. Users get the "each pen remembers its own color" behavior
     * Samsung Notes / OPPO Notes use.
     */
    val toolMemory: Map<Mode, ToolSettings> = emptyMap(),
    /**
     * Default font size in world pixels applied to text elements inserted via
     * [Mode.TEXT]. Mutated by [Intent.SetFontSize] (the non-selection form);
     * the selection form [Intent.SetSelectedFontSize] writes to the selected
     * element instead and leaves this default untouched.
     */
    val currentItemFontSize: Float = 24f,
    /**
     * Default font family key applied to new text elements. See
     * [Intent.SetFontFamily]. Always resolves via the host's
     * [io.ak1.drawbox.text.FontRegistry] at render time, so an unregistered
     * key here falls back to `sans` without crashing the canvas.
     */
    val currentItemFontFamilyKey: String = DEFAULT_FONT_FAMILY_KEY,
    /**
     * Default horizontal alignment for new text elements; see
     * [Intent.SetTextAlignment].
     */
    val currentItemTextAlignment: TextAlignment = TextAlignment.LEFT,
    /**
     * Default vertical alignment for new text elements; see
     * [Intent.SetTextVerticalAlignment].
     */
    val currentItemTextVerticalAlignment: TextVerticalAlignment = TextVerticalAlignment.TOP,
    /** Default weight for new text elements; see [Intent.SetTextBold]. */
    val currentItemTextBold: Boolean = false,
    /** Default style for new text elements; see [Intent.SetTextItalic]. */
    val currentItemTextItalic: Boolean = false,
    val opacity: Float = 1f,
    val bgColor: Color = Color.Black,
    val bgPattern: BackgroundPattern? = null,
    val mode: Mode = Mode.PEN,
    /**
     * World-space radius used by [Mode.ERASER] for hit-testing. Pressure-aware
     * platforms can modulate this at the gesture layer without persisting the
     * modulated value here.
     */
    val eraserSize: Float = 20f,
    /**
     * Within a single erase gesture: has any tick actually removed an element
     * yet? Used to guarantee at most one history snapshot per gesture, taken
     * lazily on the first hit. A tap or drag that never intersects an element
     * therefore consumes no undo slot. Cleared by [Intent.BeginErase] and
     * [Intent.EndErase]; not persisted.
     */
    val erasingSessionDirty: Boolean = false,
    /**
     * Selected ids in the order they entered the selection. [selectedIds]
     * stays the authoritative unordered set; this list only supplies a
     * deterministic "first selected" for operations such as Union. A marquee
     * fills it with the order in which shapes were covered while the rectangle
     * grew. Always sanitize against [selectedIds] before reading. Transient:
     * not serialized.
     */
    val selectionOrder: List<String> = emptyList(),
    /**
     * IDs covered by the in-progress marquee, in coverage order, accumulated
     * from each [Intent.SetMarqueeRect] tick. Committed into
     * [selectionOrder] on [Intent.CommitMarquee] and cleared when the marquee
     * ends or is cancelled. Transient: not serialized.
     */
    val marqueeOrder: List<String> = emptyList(),
)

/**
 * The mode currently driving user input. Equals [State.mode] unless the user
 * is holding the space bar (or has otherwise activated a temporary pan), in
 * which case it returns [Mode.PAN]. The original [State.mode] is preserved so
 * release of the temp-pan modifier restores the previous tool.
 */
val State.effectiveMode: Mode get() = if (tempPanActive) Mode.PAN else mode

/** Maximum number of snapshots kept in [State.history] and [State.future]. */
internal const val HISTORY_CAP: Int = 100
