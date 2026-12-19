package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

/**
 * Represents a user action or system event that should change the drawing state.
 *
 * Intent is the input to the MVI (Model-View-Intent) pattern. All state changes
 * flow through this sealed class:
 *
 * ```
 * User Action → Intent → Reducer → New State → UI Update
 * ```
 *
 * Intent instances are immutable data classes that capture the parameters of
 * what the user wants to do. The [io.ak1.drawbox.presentation.reducer.Reducer] interprets these intents and produces
 * new state.
 *
 * @see io.ak1.drawbox.presentation.reducer.Reducer.reduce for how intents are processed
 * @see State for the resulting state after intent handling
 */
sealed class Intent {
    // ==================== Element Operations ====================

    /** Add a new element to the canvas */
    data class AddElement(val element: Element) : Intent()

    /** Update an existing element in place */
    data class UpdateElement(val element: Element) : Intent()

    /** Delete an element from the canvas */
    data class DeleteElement(val elementId: String) : Intent()

    // ==================== Layer Operations ====================

    /** Create a layer at the end of the creation-ordered list. */
    data class AddLayer(val id: String, val name: String) : Intent()

    /** Rename a layer; the reducer rejects blank or duplicate names. */
    data class RenameLayer(val id: String, val name: String) : Intent()

    /** Delete a layer and every top-level element attached to it. */
    data class DeleteLayer(val id: String) : Intent()

    /** Show or hide every element attached to a layer. */
    data class SetLayerVisible(val id: String, val visible: Boolean) : Intent()

    /** Lock or unlock every element attached to a layer. */
    data class SetLayerLocked(val id: String, val locked: Boolean) : Intent()

    /**
     * Attach top-level elements (promoted to their top-level ancestors) to
     * [layerId], or detach them when it is null.
     */
    data class SetElementsLayer(
        val elementIds: Set<String>,
        val layerId: String?,
    ) : Intent()

    // ==================== Path Operations ====================

    /**
     * Start a new freehand path at the specified offset.
     *
     * This intent is dispatched when the user begins drawing in PEN mode.
     * It creates a new [Element.Path] with a single starting point.
     */
    data class InsertNewPath(val offset: Offset) : Intent()

    /**
     * Add a new point to the current path being drawn.
     *
     * This intent is dispatched continuously during drag operations in PEN mode.
     * It updates the latest path element with the new point.
     *
     * [pressure] is a unit-clamped multiplier applied to the active
     * [State.strokeWidth] for *this sample only*. `1.0` is the no-signal /
     * mouse / capacitive-touch default and produces uniform-width strokes
     * (back-compat with pre-pressure builds). Values that differ from `1.0`
     * promote the path's `pointWidths` from null to a per-sample list on the
     * first non-unit reading.
     */
    data class UpdateLatestPath(
        val newPoint: Offset,
        val pressure: Float = 1f,
    ) : Intent()

    // ==================== Image Operations ====================

    /**
     * Place an [Element.Image] at [position] in world space, sized from
     * [intrinsicSize] so the placed bitmap preserves its source aspect ratio
     * by default. Hosts that want different placement can dispatch
     * [SetElementBounds] right after.
     *
     * Snapshots history once.
     */
    data class InsertImage(
        val bytes: ByteArray,
        val position: Offset,
        val intrinsicSize: Size,
    ) : Intent() {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is InsertImage) return false
            return position == other.position &&
                intrinsicSize == other.intrinsicSize &&
                bytes.contentEquals(other.bytes)
        }
        override fun hashCode(): Int {
            var r = position.hashCode()
            r = 31 * r + intrinsicSize.hashCode()
            r = 31 * r + bytes.size
            return r
        }
    }

    // ==================== Text Operations ====================

    /**
     * Insert an [Element.Text] at [position] with the given style. The wrap
     * box is sized from a sensible default width; embedders that want a
     * different layout can dispatch [SetElementBounds] immediately after.
     * Snapshots history once.
     */
    data class InsertText(
        val text: String,
        val position: Offset,
        val fontSize: Float,
        val fontFamilyKey: String,
        val alignment: TextAlignment,
        val color: Color,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val verticalAlignment: TextVerticalAlignment = TextVerticalAlignment.TOP,
    ) : Intent()

    /**
     * Tap with the text tool ([Mode.TEXT]). Resolves the topmost text at
     * [offset] in the current group scope; when one is hit it becomes the sole
     * selection (no history snapshot) and the controller emits
     * [Event.TextEditRequested] so the host can open its inline editor. On a
     * miss, inserts a new empty [Element.Text] at [offset] with the State's
     * preconfigured text defaults, exactly like [InsertText] (one history
     * snapshot).
     */
    data class TapTextAt(val offset: Offset, val tolerance: Float = 8f) : Intent()

    /**
     * Replace the [text] content of an existing [Element.Text]. Snapshots
     * history so a typing session can be undone as a single revision when
     * the embedder commits with a single dispatch (typical for modal
     * editors); embedders implementing inline editing should batch their
     * own undo boundaries.
     */
    data class UpdateText(val id: String, val text: String) : Intent()

    /**
     * Replace the text **and** its inline run overrides in one history step
     * (rich-text commit from the inline editor). [runs] are normalized and
     * clamped against [text]. Snapshots history once.
     */
    data class UpdateRichText(
        val id: String,
        val text: String,
        val runs: List<TextRun> = emptyList(),
    ) : Intent()

    /**
     * Drop a text element's fixed [Element.Text.textFrame] so its box height
     * is driven by the laid-out text again. Dispatched when inline editing
     * starts: a manually resized text box snaps back to fit its text, and the
     * fitted height persists when editing ends. Does **not** snapshot history
     * — the box-fit change belongs to the editing session, whose text commit
     * snapshots normally.
     */
    data class FitTextHeight(val id: String) : Intent()

    /** Replace font size on every selected text element. Snapshots history. */
    data class SetSelectedFontSize(val size: Float) : Intent()

    /** Replace text alignment on every selected text element. Snapshots history. */
    data class SetSelectedTextAlignment(val alignment: TextAlignment) : Intent()

    /**
     * Replace vertical alignment on every selected text element as a whole
     * block (inline runs only override horizontal alignment). Updates any
     * fixed frame's alignment too, and preserves the choice for a resized
     * box. Snapshots history.
     */
    data class SetSelectedTextVerticalAlignment(
        val alignment: TextVerticalAlignment,
    ) : Intent()

    /** Replace font family key on every selected text element. Snapshots history. */
    data class SetSelectedFontFamily(val fontFamilyKey: String) : Intent()

    /** Set bold on every selected text element. Snapshots history. */
    data class SetSelectedTextBold(val bold: Boolean) : Intent()

    /** Set italic on every selected text element. Snapshots history. */
    data class SetSelectedTextItalic(val italic: Boolean) : Intent()

    /**
     * Default font size for future text inserts. Mirrors [SetStrokeWidth] for
     * shapes: mutates the State default without touching any existing element.
     * Not history-tracked — the default is session-level UI state.
     */
    data class SetFontSize(val size: Float) : Intent()

    /** Default font family key for future text inserts. Not history-tracked. */
    data class SetFontFamily(val fontFamilyKey: String) : Intent()

    /** Default text alignment for future text inserts. Not history-tracked. */
    data class SetTextAlignment(val alignment: TextAlignment) : Intent()

    /** Default vertical text alignment for future text inserts. Not history-tracked. */
    data class SetTextVerticalAlignment(val alignment: TextVerticalAlignment) : Intent()

    /** Default bold for future text inserts. Not history-tracked. */
    data class SetTextBold(val bold: Boolean) : Intent()

    /** Default italic for future text inserts. Not history-tracked. */
    data class SetTextItalic(val italic: Boolean) : Intent()

    /**
     * Renderer-driven height reconciliation for a single text element.
     *
     * The canvas measures the text's actual rendered height each frame; when
     * that differs from [Element.Text.measuredHeight], it fires this intent
     * so the model converges to what the user actually sees. Behavior notes:
     *
     * - Does **not** snapshot history — this is fixed-point convergence
     *   driven by the renderer, not a user gesture, so it must not consume
     *   undo slots or split a typing session across multiple reverts.
     * - Does **not** bump `modifiedAt` — measuredHeight is renderer-cached
     *   state, not a user edit; bumping LWW would corrupt collab merge.
     * - Is idempotent — re-dispatching with the same value is a no-op (the
     *   reducer short-circuits when the existing value is within 0.5px).
     *
     * Embedders building custom renderers should mirror this contract. The
     * intent is intentionally typed so it cannot be confused with user-edit
     * intents that DO snapshot.
     */
    data class SyncTextMeasuredHeight(val id: String, val height: Float) : Intent()

    // ==================== Shape Operations ====================

    /**
     * Start a new shape at the specified offset.
     *
     * This intent is dispatched when the user begins drawing in a shape mode
     * (RECTANGLE, CIRCLE, TRIANGLE, ARROW, or LINE). It creates a new [Element.Shape]
     * with the shape type and starting point.
     *
     * @param shapeType The type of shape being drawn
     * @param offset The starting point (usually where user began the drag)
     */
    data class InsertNewShape(val shapeType: ShapeType, val offset: Offset) : Intent()

    /**
     * Insert a finished dimension drawn by dragging from [start] to [end].
     * The dimension line sits [height] away from that segment. One undo
     * snapshot; the new dimension becomes the sole selection and the editor
     * returns to SELECT so its handles are immediately usable.
     */
    data class InsertDimension(
        val start: Offset,
        val end: Offset,
        val height: Float,
    ) : Intent()

    /**
     * Update the current shape's dimensions by providing the end point.
     *
     * This intent is dispatched continuously during drag operations in shape modes.
     * The shape's geometry is calculated from the start point and this end point.
     */
    data class UpdateLatestShape(val newPoint: Offset) : Intent()

    /**
     * Remove a just-drawn shape that never reached a usable size (a click or a
     * jittery press in a shape mode). Also drops the snapshot
     * [InsertNewShape] pushed, so the empty gesture leaves no undo entry.
     */
    data class DiscardNewShape(val id: String) : Intent()

    /**
     * Remove the element most recently inserted by the active gesture if it is
     * a [Element.Shape] of [shapeType], and drop its undo snapshot. Used when a
     * second pointer turns a drawing gesture into a pan/pinch; unlike
     * [DiscardNewShape] it needs no id from the (possibly lagging) UI state.
     */
    data class DiscardLatestShape(val shapeType: ShapeType) : Intent()

    /**
     * Remove the element most recently inserted by the active gesture if it is
     * a freehand [Element.Path], and drop its undo snapshot. See
     * [DiscardLatestShape].
     */
    data object DiscardLatestPath : Intent()

    // ==================== Polygon Operations ====================

    /**
     * Start a new polygon at [offset]. Creates an [Element.Shape] with
     * [ShapeType.POLYGON] and a single vertex, and snapshots history once.
     */
    data class StartPolygon(val offset: Offset) : Intent()

    /** Append a vertex to the active polygon. Does not snapshot history. */
    data class AppendPolygonPoint(val point: Offset) : Intent()

    /** Replace the last vertex of the active polygon (drag preview). */
    data class UpdateLatestPolygonPoint(val point: Offset) : Intent()

    /**
     * Finish the active polygon and keep it. A polygon with fewer than three
     * vertices is cancelled instead.
     */
    data object FinishPolygon : Intent()

    /** Discard the active polygon and its undo snapshot. */
    data object CancelPolygon : Intent()

    // ==================== Style Operations ====================

    /** Change the stroke color for new drawings */
    data class SetStrokeColor(val color: Color) : Intent()

    /** Change the stroke width for new drawings */
    data class SetStrokeWidth(val width: Float) : Intent()

    /**
     * Default corner radius applied to new RECTANGLE / TRIANGLE shapes. Has
     * no effect on shapes that ignore it (circle, line, arrow) and on shapes
     * already on the canvas.
     */
    data class SetCornerRadius(val radius: Float) : Intent()

    /**
     * Default stroke pattern applied to new shapes. Has no effect on existing
     * shapes on the canvas; use [SetSelectedStrokeStyle] to retro-edit those.
     */
    data class SetStrokeStyle(val style: StrokeStyle) : Intent()

    /**
     * Default fill color for new [Element.Shape]s. `null` clears the fill so
     * new shapes render stroke-only. Has no effect on shapes already on the
     * canvas; use [SetSelectedFillColor] to retro-edit those.
     */
    data class SetFillColor(val color: Color?) : Intent()

    /**
     * Default outline pass for new [Element.Shape]s. When `false`, new shapes
     * render fill-only. Has no effect on shapes already on the canvas; use
     * [SetSelectedStrokeEnabled] to retro-edit those.
     */
    data class SetStrokeEnabled(val enabled: Boolean) : Intent()

    /** Change the opacity/alpha for new drawings (0.0 to 1.0) */
    data class SetOpacity(val opacity: Float) : Intent()

    /** Change the canvas background color */
    data class SetBgColor(val bgColor: Color) : Intent()

    /**
     * Set or clear the repeating background pattern painted above [SetBgColor]
     * and below all drawing elements.
     *
     * Pass `null` to remove an existing pattern. The pattern is purely a runtime
     * decoration — it is not captured by PNG/JSON/SVG export.
     */
    data class SetBackgroundPattern(val pattern: BackgroundPattern?) : Intent()

    /**
     * Switch to a different drawing mode.
     *
     * Changes what type of element is created on the next user interaction.
     * For example, switching from [Mode.PEN] to [Mode.RECTANGLE] causes the
     * next drag to create a rectangle instead of a path.
     */
    data class SetMode(val mode: Mode) : Intent()

    // ==================== Selection Operations ====================

    /**
     * Pick the topmost element at [offset] and make it the sole selection. If no
     * element is hit, clears selection. Tolerance is in canvas pixels.
     */
    data class SelectAt(val offset: Offset, val tolerance: Float = 8f) : Intent()

    /**
     * Additively select the topmost element at [offset] (Ctrl-click on
     * Windows/Linux, Cmd-click on macOS). A hit that is already selected is
     * removed from the selection; any other hit is added to it. A miss clears
     * the selection, matching [SelectAt]. Not undoable — selection changes
     * only.
     */
    data class ToggleSelectAt(val offset: Offset, val tolerance: Float = 8f) : Intent()

    /**
     * Request in-place text editing at [offset] (dispatched on a double-tap in
     * [Mode.SELECT]; hosts also use it to switch editors when the user taps
     * another text while one is being edited). Selects the topmost
     * [Element.Text] under the point within [tolerance]; when one is hit, the
     * controller emits [Event.TextEditRequested]. A no-op when the topmost hit
     * is not a text element. Not undoable — selection changes only.
     */
    data class RequestTextEditAt(val offset: Offset, val tolerance: Float = 8f) : Intent()

    /**
     * Double-tap in [Mode.SELECT]. Enters the hit group (selecting the direct
     * child under the pointer) or selects a direct text child for editing.
     * The controller emits [Event.TextEditRequested] when the resolved target
     * is an [Element.Text] at the current scope.
     */
    data class DoubleTapAt(val offset: Offset, val tolerance: Float = 8f) : Intent()

    /**
     * Group the selected direct children of the current scope into a new
     * [Element.Group]. Requires at least two selections. Snapshots history.
     */
    data object GroupSelected : Intent()

    /** Ungroup the single selected group at the current scope. Snapshots history. */
    data object UngroupSelected : Intent()

    /**
     * Boolean-union the selected direct children of the current scope into one
     * compound polygon. Only rectangles, circles/ovals and polygons are
     * supported; any other selected kind makes this a no-op. The result takes
     * the style of the first selected shape (marquee coverage order) and
     * becomes the sole selection. Snapshots history once.
     */
    data object UnionSelected : Intent()

    /**
     * Deep-copy the selected direct children of the current scope, offset the
     * copies, and select them. Snapshots history once.
     */
    data object DuplicateSelected : Intent()

    /**
     * Insert [elements] from a host-owned clipboard at the top level.
     *
     * Every root gets a fresh id and name, internal arrow bindings are
     * remapped, and layer membership is cleared. The copies are translated by
     * [offset], inserted above the current max z-index, and selected. The
     * entered group scope is left because the clipboard stores root-level
     * elements. Snapshots history once.
     */
    data class PasteElements(
        val elements: List<Element>,
        val offset: Offset = Offset(16f, 16f),
    ) : Intent()

    /**
     * Leave the innermost entered group one level. Selects the group being
     * exited; with no entered group, clears the selection. Not undoable.
     */
    data object ExitGroup : Intent()

    /** Replace the current marquee rectangle (or clear with null). Not undoable. */
    data class SetMarqueeRect(val rect: Rect?) : Intent()

    /**
     * Finalize a marquee selection: select every element whose bounding box
     * intersects [rect]. Also clears [State.marqueeRect].
     */
    data class CommitMarquee(val rect: Rect) : Intent()

    /** Clear the current selection. */
    data object ClearSelection : Intent()

    /** Delete every element in [State.selectedIds]. */
    data object DeleteSelected : Intent()

    /**
     * Push the current elements onto the undo history. Use at the start of a
     * gesture that mutates the selection across many tiny updates (drag move,
     * resize, rotate) so a single undo reverts the whole gesture.
     */
    data object BeginTransform : Intent()

    /**
     * Marks the end of a drag-driven mutation. State is already up to date by
     * this point; the reducer treats this as a no-op. Provided as a *hint* for
     * transaction-aware observers (sync layers, autosave debouncers,
     * analytics): a coherent gesture just ended, commit/flush now.
     *
     * **Best-effort.** May be missed on app crash, force-quit, OS interrupt,
     * or unusual gesture-detector teardown. Observers must NOT rely on this
     * for correctness — treat it as an optimization signal layered on top of
     * timeout/idle-based commit policies.
     */
    data object EndTransform : Intent()

    /** Translate every selected element by [delta]. Does not snapshot history. */
    data class MoveSelected(val delta: Offset) : Intent()

    /**
     * Set the absolute bounding box of a single element. Used during resize.
     * Does not snapshot history (caller should dispatch [BeginTransform] first).
     */
    data class SetElementBounds(val id: String, val bounds: Rect) : Intent()

    /**
     * Set the absolute rotation in degrees of a single element. Used during
     * rotate. Does not snapshot history.
     */
    data class SetElementRotation(val id: String, val rotationDegrees: Float) : Intent()

    /**
     * Replace the points list of a single element. Used when dragging the
     * endpoint of a LINE/ARROW. Does not snapshot history.
     */
    data class SetElementPoints(val id: String, val points: List<Offset>) : Intent()

    /**
     * Update the curve deflection of a LINE/ARROW. Does not snapshot history.
     */
    data class SetLineBend(val id: String, val bend: Offset) : Intent()

    /**
     * Recompute connector bindings for an ARROW based on where its endpoints
     * currently sit. Called at drag-end after creating or moving the arrow.
     *
     * Does NOT snapshot history — every gesture that dispatches this already
     * snapshotted at its start (InsertNewShape for a fresh arrow,
     * BeginTransform for an endpoint drag), so this intent is the tail of an
     * existing transaction and an extra snapshot would double-count the undo.
     */
    data class FinalizeArrowBindings(
        val id: String,
        val allowBindings: Boolean = true,
    ) : Intent()

    /** Replace the stroke color of every selected element. Snapshots history. */
    data class SetSelectedStrokeColor(val color: Color) : Intent()

    /**
     * Replace the fill color of every selected [Element.Shape]. Pass `null` to
     * clear the fill so the shape renders stroke-only. Paths and images in the
     * selection are left untouched. Snapshots history.
     */
    data class SetSelectedFillColor(val color: Color?) : Intent()

    /**
     * Toggle the stroke pass on every selected [Element.Shape]. `false` makes
     * the shape fill-only; `true` restores the outline. Paths and images
     * (always stroked) are left untouched. Snapshots history.
     */
    data class SetSelectedStrokeEnabled(val enabled: Boolean) : Intent()

    /** Replace the stroke width of every selected element. Snapshots history. */
    data class SetSelectedStrokeWidth(val width: Float) : Intent()

    /** Replace the glyph color of every selected text element. Snapshots history. */
    data class SetSelectedTextColor(val color: Color) : Intent()

    /**
     * Set the corner radius of every selected RECTANGLE / TRIANGLE shape.
     * Snapshots history. Other shape types in the selection are left alone.
     */
    data class SetSelectedCornerRadius(val radius: Float) : Intent()

    /**
     * Set the stroke pattern of every selected [Element.Shape]. Snapshots
     * history. Freehand paths in the selection are left alone.
     */
    data class SetSelectedStrokeStyle(val style: StrokeStyle) : Intent()

    // ==================== Eraser Operations ====================

    /**
     * Open an erase session. Resets [State.erasingSessionDirty] so the next
     * [EraseAt] that actually removes an element will snapshot history once.
     * A session that never lands on an element snapshots nothing — taps and
     * drags through empty space consume no undo slot.
     *
     * Not undoable, not history-relevant on its own.
     */
    data object BeginErase : Intent()

    /**
     * Delete every element whose body intersects a disk of [radius] around
     * [point] (world space). Snapshots history lazily on the first hit within
     * the current erase session (see [BeginErase]). Subsequent hits inside the
     * same session mutate elements in place without snapshotting, so a single
     * undo reverts the entire sweep. No-op when no element is hit — no
     * snapshot is pushed and no [State] copy is emitted.
     */
    data class EraseAt(val point: Offset, val radius: Float) : Intent()

    /**
     * Close an erase session. Clears [State.erasingSessionDirty] so the next
     * session starts fresh. Also serves as a transaction-end signal for sync /
     * autosave observers (see [EndTransform]).
     */
    data object EndErase : Intent()

    /** Change the world-space eraser radius used by [Mode.ERASER]. */
    data class SetEraserSize(val size: Float) : Intent()

    /**
     * Move the selected direct children of the current group scope to the top
     * of the z-order (a jump, unlike [MoveSelectionUp]). Snapshots history.
     */
    data object BringSelectionToFront : Intent()

    /** Move the selected elements to the bottom of the z-order; see [BringSelectionToFront]. */
    data object SendSelectionToBack : Intent()

    /**
     * Move the selected direct children of the current group scope one step
     * toward the top of the z-order. Contiguous runs of selected siblings
     * shift together and keep their relative order; the operand never jumps
     * to the top. Snapshots history; a selection already at the top is a no-op
     * that snapshots nothing.
     */
    data object MoveSelectionUp : Intent()

    /** Move the selected elements one z-order step down; see [MoveSelectionUp]. */
    data object MoveSelectionDown : Intent()

    // ==================== Camera / Viewport Operations ====================

    /** Translate the camera by [delta] screen pixels. Not undoable (session state). */
    data class PanBy(val delta: Offset) : Intent()

    /**
     * Multiplicatively zoom the camera by [factor] anchored at [focalScreen]
     * (a point in screen pixels that stays put). Not undoable.
     */
    data class ZoomBy(val factor: Float, val focalScreen: Offset) : Intent()

    /** Set absolute scale to [targetScale] anchored at [focalScreen]. Not undoable. */
    data class ZoomTo(val targetScale: Float, val focalScreen: Offset) : Intent()

    /**
     * Center and scale all visible elements inside [viewportSize] screen px
     * with a [padding] px margin. May zoom in on small content up to
     * [maxScale] (pass 1f to cap at 100%). No-op for an empty canvas or a
     * zero-sized viewport. Not undoable.
     */
    data class FitToScreen(
        val viewportSize: Size,
        val padding: Float = 0f,
        val maxScale: Float = Viewport.MAX_SCALE,
    ) : Intent()

    /** Reset the viewport to identity (offset = Zero, scale = 1). Not undoable. */
    data object ResetCamera : Intent()

    /** Toggle the transient pan-while-held flag (e.g. for space bar). Not undoable. */
    data class SetTempPan(val active: Boolean) : Intent()

    // ==================== History Operations ====================

    /** Undo the last drawing action */
    object Undo : Intent()

    /** Redo the last undone action */
    object Redo : Intent()

    /** Clear all elements and reset to empty canvas */
    object Reset : Intent()

    // ==================== Persistence Operations ====================

    /** Load a previously saved drawing from storage */
    object LoadDrawing : Intent()
}
