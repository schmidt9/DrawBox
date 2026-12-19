package io.ak1.drawbox

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isCtrlPressed as isKeyCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed as isKeyMetaPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.ak1.drawbox.domain.model.AlignmentGuide
import io.ak1.drawbox.domain.model.AlignmentSnap
import io.ak1.drawbox.domain.model.AlignmentGuideOrientation
import io.ak1.drawbox.domain.model.BackgroundPattern
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.DefaultDimensionLabelFormatter
import io.ak1.drawbox.domain.model.DimensionLabelFormatter
import io.ak1.drawbox.domain.model.Intent
import io.ak1.drawbox.domain.model.TextAlignment
import io.ak1.drawbox.domain.model.captionText
import io.ak1.drawbox.domain.model.elementParentFrameVector
import io.ak1.drawbox.domain.model.elementWorldPoint
import io.ak1.drawbox.domain.model.translatedDimension
import io.ak1.drawbox.domain.model.collectSnapVertices
import io.ak1.drawbox.domain.model.dimensionAngle
import io.ak1.drawbox.domain.model.hasAspectLock
import io.ak1.drawbox.domain.model.hitTestDimension
import io.ak1.drawbox.domain.model.lineMetrics
import io.ak1.drawbox.domain.model.layout
import io.ak1.drawbox.domain.model.nearestSnapVertex
import io.ak1.drawbox.domain.model.rotatedDimension
import io.ak1.drawbox.domain.model.withAnchor
import io.ak1.drawbox.domain.model.withCaptionAt
import io.ak1.drawbox.domain.model.withCaptionMovedBy
import io.ak1.drawbox.domain.model.withGridSnappedAnchor
import io.ak1.drawbox.domain.model.withGridSnappedCaptionMovedBy
import io.ak1.drawbox.domain.model.withGridSnappedHeightAt
import io.ak1.drawbox.domain.model.orientationAlignmentGuide
import io.ak1.drawbox.domain.model.withHeightAt
import io.ak1.drawbox.domain.model.Mode
import io.ak1.drawbox.domain.model.MoveSnapState
import io.ak1.drawbox.domain.model.ResizeHandle
import io.ak1.drawbox.domain.model.ShapeType
import io.ak1.drawbox.domain.model.State
import io.ak1.drawbox.domain.model.StrokeStyle
import io.ak1.drawbox.domain.model.Viewport
import io.ak1.drawbox.input.normalizeHorizontalWheelDelta
import io.ak1.drawbox.domain.model.alignmentMovingBounds
import io.ak1.drawbox.domain.model.alignmentTargetRects
import io.ak1.drawbox.domain.model.angleFromCenter
import io.ak1.drawbox.domain.model.bezierMidpoint
import io.ak1.drawbox.domain.model.bounds
import io.ak1.drawbox.domain.model.containsAnyId
import io.ak1.drawbox.domain.model.positions
import io.ak1.drawbox.domain.model.controlPoint
import io.ak1.drawbox.domain.model.distance
import io.ak1.drawbox.domain.model.effectiveMode
import io.ak1.drawbox.domain.model.elementWorldAabb
import io.ak1.drawbox.domain.model.findElementById
import io.ak1.drawbox.domain.model.flattenElements
import io.ak1.drawbox.domain.model.framedTopLeft
import io.ak1.drawbox.domain.model.hasTextBoxPaint
import io.ak1.drawbox.domain.model.textBoxBounds
import io.ak1.drawbox.domain.model.hasRotatedAncestor
import io.ak1.drawbox.domain.model.hiddenLayerTopLevelIds
import io.ak1.drawbox.domain.model.hittableElements
import io.ak1.drawbox.domain.model.pathToElement
import io.ak1.drawbox.domain.model.pointerInElementParentFrame
import io.ak1.drawbox.domain.model.polygonContours
import io.ak1.drawbox.domain.model.resolveHitPath
import io.ak1.drawbox.domain.model.resolveTap
import io.ak1.drawbox.domain.model.resizeBoundsForElement
import io.ak1.drawbox.domain.model.rotateAround
import io.ak1.drawbox.domain.model.rotatedAncestorSubtreeIds
import io.ak1.drawbox.domain.model.rotationDegreesForDisplay
import io.ak1.drawbox.domain.model.RESIZE_GRID_SNAP_STEP
import io.ak1.drawbox.domain.model.snapMovingBounds
import io.ak1.drawbox.domain.model.snapPointer
import io.ak1.drawbox.domain.model.snapResizePointer
import io.ak1.drawbox.domain.model.snapRotationDegrees
import io.ak1.drawbox.domain.model.stepMoveSnap
import io.ak1.drawbox.domain.model.subtreeIds
import io.ak1.drawbox.domain.model.topLevelAncestorId
import io.ak1.drawbox.domain.model.visualAabb
import io.ak1.drawbox.domain.model.withBounds
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Main drawing canvas composable supporting both freehand drawing and geometric shapes.
 *
 * [DrawBox] is a high-performance drawing surface that:
 * - Renders both [Element.Path] (freehand) and [Element.Shape] (geometric) elements
 * - Handles user gestures (tap, drag) and converts them to intents
 * - Adapts gesture behavior based on the current [Mode]
 * - Supports undo/redo for all drawing operations
 * - Captures canvas as bitmap for saving
 *
 * **Drawing Modes:**
 * - **PEN** ([Mode.PEN]): Tap/drag creates [Element.Path] for freehand drawing
 * - **RECTANGLE/CIRCLE/TRIANGLE/ARROW/LINE**: Tap/drag creates [Element.Shape] of that type
 *
 * **Rendering Pipeline:**
 * 1. Solid [State.bgColor] fill
 * 2. Optional [State.bgPattern] tiled via a cached [ShaderBrush] (rasterized once
 *    per pattern change with tint baked in; per-frame cost is a single `drawRect`)
 * 3. Sort elements by [Element.zIndex] (lower values render first)
 * 4. Render each element using [renderElement]
 * 5. Paths are rendered with strokes, shapes with their specific geometry
 *
 * **Architecture:**
 * ```
 * DrawBox (UI Layer)
 *   ↓ gesture input
 * Intent dispatch
 *   ↓
 * ViewMode/Reducer (State Layer)
 *   ↓ new state
 * DrawBox recomposes
 *   ↓ reads state.mode
 * Changes gesture behavior
 * ```
 *
 * **Performance Notes:**
 * - Uses [rememberGraphicsLayer] to render elements efficiently
 * - Pointer input is keyed by [State.mode] to update on mode changes
 * - [State.bgPattern] is converted to a tiled [ShaderBrush] via [remember];
 *   per-frame work is a single `drawRect` rather than an N×M painter tile loop
 * - Large element lists may impact frame rate; consider implementing virtualization
 * - On-screen canvas changes are tracked via state hashCode
 *
 * @param state Current drawing state containing elements, colors, and current mode
 * @param onIntent Callback to dispatch intents (user actions)
 * @param modifier Layout modifier for the canvas (defaults to fillMaxSize)
 *
 * @see State
 * @see Intent
 * @see Mode
 * @see Element
 * @see BackgroundPattern
 * @see renderElement for element-specific rendering
 */
@Composable
// ⚠️ Kotlin/Wasm + Compose workaround — DO NOT REMOVE without running the web app.
// `State` is a pure-`val` data class, so the Compose compiler infers it STABLE. A
// stable param puts DrawBox on Compose's structural-equality recompose-SKIPPING
// path, and that path crashes on Kotlin/Wasm with "ref.cast failed to cast
// reference to target heap type" (in ComposableLambdaImpl.invoke) the instant a
// stroke mutates state — it compiles and renders, but drawing dies on the first
// gesture. Marking DrawBox non-skippable forces it to always run its body instead
// of taking the buggy skip path. Cost is negligible: DrawBox is driven by state
// changes every frame it matters, so it rarely skipped anyway.
@NonSkippableComposable
fun DrawBox(
    state: State,
    onIntent: (Intent) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    showGrid: Boolean = true,
    /**
     * IDs of elements that should be skipped entirely by the renderer and
     * the selection chrome. Used by the sample app to suppress the
     * underlying text while an inline editor overlays it; without this the
     * editing TextField and the rendered text element would double-paint
     * the same content (and ghost as the user types).
     */
    hiddenElementIds: Set<String> = emptySet(),
    /**
     * Host-owned composable rendered inside the same [Box] as the canvas,
     * on top of all strokes and selection chrome. Composed in screen space
     * — hosts that need world-space anchoring map through [State.viewport].
     *
     * The [BoxScope] receiver gives the host the usual `align` / `matchParentSize`
     * helpers for placing chrome (brush preview, presence cursors, floating
     * inspector chips) relative to the canvas bounds. Default is a no-op, so
     * existing call sites are unaffected.
     */
    overlay: @Composable BoxScope.() -> Unit = {},
    /**
     * Visual tuning for the selection chrome (the accent-colored box + handles
     * drawn around selected elements). Adjust [SelectionChromeStyle.padding] to
     * grow or shrink the gap between an element and its selection box.
     */
    selectionStyle: SelectionChromeStyle = SelectionChromeStyle.Default,
    /**
     * When true, rotation always snaps to equal [ROTATION_SNAP_STEP_DEGREES]
     * steps. When false (default), snapping is active only while Ctrl (Cmd on
     * macOS) is held. Hosts expose this as a setting for touch platforms,
     * which have no modifier key.
     */
    snapRotationAlways: Boolean = false,
    /**
     * Master switch for alignment, vertex, orientation, grid and rotation
     * snapping. Holding Shift while dragging temporarily overrides it off.
     */
    alignmentSnapEnabled: Boolean = true,
    /**
     * Host-supplied text for dimension captions. Keep the same instance while
     * the value is unchanged: a new instance invalidates the static cache and
     * repaints dimensions, which is what a scale or language change needs.
     */
    dimensionFormatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
    /**
     * One-letter width/height labels shown in the live resize readout, so the
     * host can localize them (defaults are the English `w` / `h`).
     */
    resizeWidthLabel: String = "w",
    resizeHeightLabel: String = "h",
    /**
     * Length prefix shown in the live line/arrow endpoint readout, so the host
     * can localize it (defaults to the English `L`).
     */
    lineLengthLabel: String = "L",
    /**
     * Host hook for desktop context-menu behavior. When non-null, a secondary
     * (right) mouse click in SELECT mode calls this with the canvas-local
     * screen position and the hit target's id (`null` on empty space). A hit
     * on an unselected element selects it first; a hit on an already-selected
     * element keeps the current selection (including a multi-selection). The
     * right click is consumed so primary-click/drag gestures are unaffected.
     */
    onSelectionRightClick: ((screenPosition: Offset, elementId: String?) -> Unit)? = null,
) {
    // finalizedLayer: cached display list of "static" elements (everything not
    // currently being mutated). Re-recorded only when the static set OR the
    // viewport changes — so a 500-element scene replays for free during an
    // active drag, since nothing changes outside the one element being drawn.
    val finalizedLayer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    // Survives recompositions; rebuilt only when an Element.Path's points list
    // reference actually changes, so finalized strokes don't allocate a new
    // Path every frame during pan/zoom or active drag.
    val pathCache = remember { PathCache() }
    // ImageBitmapCache needs a CoroutineScope for off-main-thread decode +
    // race-safe completion. Tied to the composable's scope so cancellation
    // and lifecycle follow the canvas. Mip-level keyed so a small placement
    // doesn't hold a source-resolution bitmap in memory.
    val imageCache = remember(scope) { ImageBitmapCache(scope) }
    // Text layout cache: lay out each text block once per (id, text, style,
    // wrap width); reuse the result on subsequent frames. TextMeasurer is
    // composition-scoped and must come from rememberTextMeasurer.
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val textCache = remember { TextLayoutCache() }

    // Pre-measure every text element at composition time (cache hit when
    // unchanged) and dispatch SyncTextMeasuredHeight when the rendered
    // height drifts from what the model has stored. This is the loop that
    // keeps bounds() / hit-test / selection chrome accurate without putting
    // a TextMeasurer in the data layer.
    //
    // The effect runs after composition completes, so the first frame after
    // an InsertText draws with the initial-guess height. The sync intent
    // fires immediately, the reducer accepts (no snapshot), and the second
    // frame has the correct geometry. The 0.5px drift gate in both the
    // dispatch and the reducer ensures fixed-point convergence in one step.
    LaunchedEffect(state.elements, textMeasurer) {
        state.elements.flattenElements().forEach { el ->
            if (el !is Element.Text) return@forEach
            val layout = textCache.layoutFor(
                id = el.id,
                text = el.text,
                fontFamilyKey = el.fontFamilyKey,
                fontSize = el.fontSize,
                alignment = el.alignment,
                wrapWidth = el.wrapWidth.coerceAtLeast(1f),
                measurer = textMeasurer,
                bold = el.bold,
                italic = el.italic,
                runs = el.runs,
                lineHeightMultiplier = el.lineHeightMultiplier,
            )
            val measured = layout.size.height.toFloat()
            val targetTopLeft = el.framedTopLeft(measured)
            if (kotlin.math.abs(measured - el.measuredHeight) > 0.5f ||
                kotlin.math.abs(targetTopLeft.y - el.topLeft.y) > 0.5f
            ) {
                onIntent(Intent.SyncTextMeasuredHeight(el.id, measured))
            }
        }
    }

    // Drag-in-progress signal lifted out of the gesture coroutine so the render
    // path can tell when an element is being actively mutated (drawn, moved,
    // resized, rotated, line-edited). Marquee and pan drags do NOT flip this,
    // since they don't change any element's geometry.
    var dragInProgress by remember { mutableStateOf(false) }

    // Dotted alignment guides for the active move/resize drag. Interaction
    // chrome only: never stored in State, serialized, or exported.
    var alignmentGuides by remember {
        mutableStateOf<List<AlignmentGuide>>(emptyList())
    }
    // Full-canvas guides for lines/arrows lying on a multiple of 45°.
    var directionGuides by remember {
        mutableStateOf<List<io.ak1.drawbox.domain.model.DirectionalGuide>>(emptyList())
    }

    // Snapshot of (viewport, static element refs) at the last finalizedLayer
    // record. We use REFERENCE equality on element entries — the reducer always
    // produces new instances via `copy(...)` on mutation, so any change to a
    // static element is detected without scanning fields.
    var lastRecordedVp by remember { mutableStateOf<Viewport?>(null) }
    var lastRecordedStaticRefs by remember { mutableStateOf<List<Element>>(emptyList()) }
    var lastRecordedDimensionFormatter by remember { mutableStateOf<DimensionLabelFormatter?>(null) }
    var dimensionDraft by remember { mutableStateOf<DimensionDraft?>(null) }
    var dimensionSnapMarker by remember { mutableStateOf<Offset?>(null) }

    // Rasterize + tile the pattern once per [bgPattern] / density / layoutDirection
    // change. Without remember, every drag tick recomposes DrawBox, rebuilds the
    // modifier chain, and re-tiles N×M painter draws per frame; with remember the
    // per-frame work in `.drawBehind` collapses to a single shader-backed drawRect.
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val patternBrush: ShaderBrush? = remember(state.bgPattern, density, layoutDirection) {
        state.bgPattern?.toTiledBrush(density, layoutDirection)
    }

    val handleHitPx = with(density) { 16.dp.toPx() }
    val rotationOffsetPx = with(density) { 28.dp.toPx() }
    val dimensionDefaultOffsetPx = with(density) { 36.dp.toPx() }
    val pickTolerancePx = with(density) { 12.dp.toPx() }
    val rightClickSlopPx = with(density) { 4.dp.toPx() }
    // A shape dragged smaller than this on screen is discarded on release; a
    // tap or a click with a couple of pixels of jitter otherwise leaves an
    // invisible element behind.
    val minDrawnShapeSpanPx = with(density) { 4.dp.toPx() }
    // Screen-space alignment snap distance. Divided by the viewport scale per
    // drag tick so the feel stays constant at any zoom.
    val alignmentSnapThresholdPx = with(density) { 6.dp.toPx() }
    // Two co-linear target features within this screen distance are merged into
    // one guide line.
    val alignmentMergeEpsilonPx = with(density) { 0.5.dp.toPx() }
    // Screen-space metrics for the selection chrome. Kept in px here (resolved
    // once per density change) and scaled by inverseScale at draw time so the
    // box, handles, and padding stay a constant on-screen size at any zoom.
    val chromeMetrics = with(density) {
        SelectionChromeMetrics(
            handleSizePx = selectionStyle.handleSize.toPx(),
            paddingPx = selectionStyle.padding.toPx(),
            cornerRadiusPx = selectionStyle.cornerRadius.toPx(),
            strokeWidthPx = selectionStyle.strokeWidth.toPx(),
            accent = selectionStyle.accent,
        )
    }

    // The pointerInput coroutines are long-lived; reading state/onIntent through
    // rememberUpdatedState lets gesture callbacks see the current value without
    // re-keying (and re-allocating) the pointerInput block on every state change.
    val latestState by rememberUpdatedState(state)
    val latestOnIntent by rememberUpdatedState(onIntent)
    val latestHiddenIds by rememberUpdatedState(hiddenElementIds)
    val latestSnapRotationAlways by rememberUpdatedState(snapRotationAlways)
    val latestAlignmentSnapEnabled by rememberUpdatedState(alignmentSnapEnabled)
    val latestOnSelectionRightClick by rememberUpdatedState(onSelectionRightClick)

    // Ctrl (Cmd on macOS) as reported by the latest pointer event. The pointer
    // observer below records it because detectTapGestures doesn't expose
    // keyboard modifiers: taps with the modifier toggle selection membership
    // instead of replacing the selection, and rotations with it snap to
    // [ROTATION_SNAP_STEP_DEGREES]. Also remembers the press points so a quick
    // second Ctrl-click on another shape can be replayed as two toggles
    // (detectTapGestures reports that pair as a double tap and drops the first
    // tap).
    val commandModifierDown = remember { mutableStateOf(false) }
    // Holding Shift suspends every snap for pixel-precise placement.
    val shiftModifierDown = remember { mutableStateOf(false) }
    val lastPressWorld = remember { mutableStateOf<Offset?>(null) }
    val priorPressWorld = remember { mutableStateOf<Offset?>(null) }

    // Live angle readout for an in-flight rotation drag: anchored at the
    // top-left of the element's world bounding box at the gesture's start
    // (including any rotation it already had). Null when no rotation is active.
    var rotationReadout by remember { mutableStateOf<RotationReadout?>(null) }
    // Live dimension readout for an in-flight resize drag: same callout style
    // and anchor convention as the rotation readout. Edge handles show the one
    // dimension they change; corner handles show both on one line.
    var resizeReadout by remember { mutableStateOf<ResizeReadout?>(null) }
    // Live length/angle callout for a line or arrow endpoint drag.
    var lineReadout by remember { mutableStateOf<LineReadout?>(null) }

    // Keyboard focus for the space-bar temp-pan. On platforms without hardware
    // keyboards (mobile) this is harmless dead weight.
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    // Cursor: hand in PAN (incl. temp-pan via Space), crosshair for drawing
    // modes, default otherwise. The eraser draws its own circular overlay so
    // the system cursor is hidden (Default) under it to avoid double-cursoring.
    // Picked up by Compose Desktop / Web / IDE preview; no-op on mobile.
    val cursor = when (state.effectiveMode) {
        Mode.PAN -> PointerIcon.Hand
        Mode.SELECT -> PointerIcon.Default
        Mode.ERASER -> PointerIcon.Default
        else -> PointerIcon.Crosshair
    }

    // Live pointer position in WORLD coords for the eraser cursor overlay.
    // Null when the cursor is outside the canvas or no hover events are
    // arriving (mobile/touch). The overlay collapses gracefully in that case.
    var eraserPointerWorld by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = modifier
            .pointerHoverIcon(cursor)
            // Keyboard: Space → SetTempPan(true/false). Routed before pointer
            // handlers so it always wins focus.
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Escape) {
                    if (event.type == KeyEventType.KeyDown) {
                        if (latestState.groupPath.isNotEmpty()) {
                            latestOnIntent(Intent.ExitGroup)
                        } else {
                            latestOnIntent(Intent.ClearSelection)
                        }
                        true
                    } else {
                        false
                    }
                } else if (event.key == Key.D &&
                    event.type == KeyEventType.KeyDown &&
                    (event.isKeyCtrlPressed || event.isKeyMetaPressed)
                ) {
                    if (latestState.mode == Mode.SELECT &&
                        latestState.selectedIds.isNotEmpty()
                    ) {
                        latestOnIntent(Intent.DuplicateSelected)
                    }
                    true
                } else if (event.key == Key.Spacebar) {
                    when (event.type) {
                        KeyEventType.KeyDown -> {
                            if (!latestState.tempPanActive) {
                                latestOnIntent(Intent.SetTempPan(true))
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            if (latestState.tempPanActive) {
                                latestOnIntent(Intent.SetTempPan(false))
                            }
                            true
                        }
                        else -> false
                    }
                } else false
            }
            // Layering: solid bgColor → tiled bgPattern (panned with viewport) →
            // grid (also session-only chrome) → graphicsLayer of strokes/shapes.
            //
            // Grid lives in .drawBehind so it is NOT recorded into graphicsLayer,
            // which means saved bitmaps don't include it. SVG export iterates
            // state.elements directly, so it's already grid-free.
            .background(state.bgColor)
            .drawBehind {
                val vp = state.viewport
                patternBrush?.let { brush ->
                    withTransform({
                        translate(vp.offset.x, vp.offset.y)
                        scale(vp.scale, vp.scale, pivot = Offset.Zero)
                    }) {
                        // Cover the visible viewport in world coordinates.
                        val worldTL = vp.screenToWorld(Offset.Zero)
                        val worldBR = vp.screenToWorld(Offset(size.width, size.height))
                        drawRect(
                            brush = brush,
                            topLeft = worldTL,
                            size = Size(worldBR.x - worldTL.x, worldBR.y - worldTL.y),
                        )
                    }
                }
                if (showGrid) drawGrid(vp, state.bgColor)
            }
            // Re-acquire keyboard focus on every press. Without this, clicking a
            // Material button (mode menu, zoom toolbar, etc.) steals focus and
            // Space/key handlers stop firing on the canvas until the user
            // explicitly refocuses it.
            .pointerInput(focusRequester) {
                awaitPointerEventScope {
                    var rightPressPos: Offset? = null
                    var rightDragged = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        // Track the command modifier on every event, not only
                        // presses, so starting to hold Ctrl/Cmd mid-drag takes
                        // effect on the next move.
                        val mods = event.keyboardModifiers
                        commandModifierDown.value =
                            mods.isCtrlPressed || mods.isMetaPressed
                        shiftModifierDown.value = mods.isShiftPressed
                        val change = event.changes.firstOrNull()
                        // On macOS Ctrl+secondary is Ctrl+click, a primary-like
                        // gesture handled by the drag/tap detectors, not a
                        // context-menu click.
                        val contextClicked =
                            event.buttons.isSecondaryPressed && !mods.isCtrlPressed
                        if (event.type == PointerEventType.Press && contextClicked) {
                            // Secondary mouse button: own the whole gesture so
                            // primary tap/drag detectors ignore it.
                            rightPressPos = change?.position
                            rightDragged = false
                            event.changes.forEach { it.consume() }
                        } else if (rightPressPos != null && contextClicked) {
                            if (change != null &&
                                (change.position - rightPressPos!!).getDistance() > rightClickSlopPx
                            ) {
                                rightDragged = true
                            }
                            event.changes.forEach { it.consume() }
                        } else if (rightPressPos != null) {
                            val releasePos = rightPressPos
                            rightPressPos = null
                            event.changes.forEach { it.consume() }
                            if (!rightDragged && releasePos != null) {
                                val s = latestState
                                if (s.effectiveMode == Mode.SELECT) {
                                    val world = s.viewport.screenToWorld(releasePos)
                                    val tol = pickTolerancePx / s.viewport.scale
                                    val target = s.hittableElements()
                                        .resolveTap(s.groupPath, world, tol)
                                        .target
                                    if (target != null && target.id !in s.selectedIds) {
                                        latestOnIntent(Intent.SelectAt(world, tol))
                                    }
                                    latestOnSelectionRightClick?.invoke(releasePos, target?.id)
                                }
                            }
                            rightDragged = false
                        }
                        if (event.type == PointerEventType.Press && !contextClicked) {
                            change?.let { down ->
                                priorPressWorld.value = lastPressWorld.value
                                lastPressWorld.value =
                                    latestState.viewport.screenToWorld(down.position)
                            }
                            runCatching { focusRequester.requestFocus() }
                        }
                    }
                }
            }
            // Eraser hover tracking: keep the world-space cursor position fresh
            // for the eraser overlay circle. Only fires when ERASER is the
            // active mode — otherwise every pointer Move during PEN drawing
            // would force a recomposition and tank frame rate. Touch platforms
            // emit no hover events; the overlay collapses gracefully in that
            // case.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (latestState.effectiveMode != Mode.ERASER) continue
                        when (event.type) {
                            PointerEventType.Move,
                            PointerEventType.Enter,
                            PointerEventType.Press,
                            -> {
                                val pos = event.changes.firstOrNull()?.position
                                eraserPointerWorld = pos?.let {
                                    latestState.viewport.screenToWorld(it)
                                }
                            }
                            PointerEventType.Exit -> {
                                eraserPointerWorld = null
                            }
                        }
                    }
                }
            }
            // Middle-mouse-button drag → pan in any mode. Reliable desktop UX
            // that doesn't depend on Compose Desktop's horizontal-scroll bridge
            // (which is inconsistent on macOS trackpad / AWT MouseWheelEvent).
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var panning = false
                    var lastPos = Offset.Zero
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.buttons.isTertiaryPressed
                        val pos = event.changes.firstOrNull()?.position ?: continue
                        when {
                            pressed && !panning -> {
                                panning = true
                                lastPos = pos
                                event.changes.forEach { it.consume() }
                            }
                            pressed && panning -> {
                                val delta = pos - lastPos
                                if (delta.x != 0f || delta.y != 0f) {
                                    latestOnIntent(Intent.PanBy(delta))
                                    lastPos = pos
                                }
                                event.changes.forEach { it.consume() }
                            }
                            !pressed && panning -> {
                                panning = false
                            }
                        }
                    }
                }
            }
            // Multi-touch: pinch-zoom (focal-preserving) + two-finger pan.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var prevDistance = 0f
                    var prevCentroid = Offset.Zero
                    var multi = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val p1 = pressed[0].position
                            val p2 = pressed[1].position
                            val d = (p1 - p2).getDistance()
                            val centroid = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
                            if (!multi) {
                                multi = true
                                prevDistance = d
                                prevCentroid = centroid
                                // Cancel any in-progress marquee on the other handler.
                                if (latestState.marqueeRect != null) {
                                    latestOnIntent(Intent.SetMarqueeRect(null))
                                }
                            } else {
                                if (prevDistance > 1f && d > 1f) {
                                    latestOnIntent(Intent.ZoomBy(d / prevDistance, centroid))
                                }
                                latestOnIntent(Intent.PanBy(centroid - prevCentroid))
                                prevDistance = d
                                prevCentroid = centroid
                            }
                            event.changes.forEach { it.consume() }
                        } else if (multi) {
                            multi = false
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            }
            // Scroll wheel + trackpad: Ctrl/Cmd=zoom at the pointer, Shift=force
            // horizontal (for mice without a horizontal wheel), default=2D pan
            // using whichever axes the device supplies. Trackpad two-finger
            // scroll sends both delta.x and delta.y; classic mouse wheels send
            // only delta.y. Compose Desktop reports Shift+wheel as delta.x with
            // delta.y == 0, so every branch falls back to the other axis.
            // macOS Cmd arrives as isMetaPressed, not isCtrlPressed.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.firstOrNull() ?: continue
                        val delta = change.scrollDelta
                        val mods = event.keyboardModifiers
                        when {
                            mods.isCtrlPressed || mods.isMetaPressed -> {
                                // Ctrl+Shift also lands on the x axis on Desktop;
                                // normalize its coarse macOS units like Shift-pan.
                                val zoomDelta = if (delta.y != 0f) {
                                    delta.y
                                } else {
                                    normalizeHorizontalWheelDelta(delta.x)
                                }
                                if (zoomDelta != 0f) {
                                    latestOnIntent(
                                        Intent.ZoomBy(
                                            factor = Viewport.wheelZoomFactor(zoomDelta),
                                            focalScreen = change.position,
                                        ),
                                    )
                                }
                            }
                            mods.isShiftPressed -> {
                                // macOS reports Shift+wheel x in coarse units
                                // (~10x vertical); normalize so speeds match.
                                val horizontal = if (delta.x != 0f) {
                                    normalizeHorizontalWheelDelta(delta.x)
                                } else {
                                    delta.y
                                }
                                if (horizontal != 0f) {
                                    latestOnIntent(
                                        Intent.PanBy(Offset(-horizontal * WHEEL_PAN_STEP_PX, 0f)),
                                    )
                                }
                            }
                            else -> {
                                latestOnIntent(
                                    Intent.PanBy(
                                        Offset(
                                            x = -delta.x * WHEEL_PAN_STEP_PX,
                                            y = -delta.y * WHEEL_PAN_STEP_PX *
                                                WHEEL_VERTICAL_PAN_DAMPING,
                                        ),
                                    ),
                                )
                            }
                        }
                        change.consume()
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { screenPos ->
                        // Double-tap enters a group (selecting the clicked
                        // direct child) or requests in-place text editing at
                        // the current scope. The controller emits
                        // Event.TextEditRequested for hosts with an editor.
                        val s = latestState
                        if (s.effectiveMode == Mode.SELECT) {
                            val world = s.viewport.screenToWorld(screenPos)
                            val tol = pickTolerancePx / s.viewport.scale
                            if (commandModifierDown.value) {
                                // Two quick Ctrl/Cmd-clicks: detectTapGestures
                                // swallows the first tap, so replay both as
                                // additive toggles instead of entering a group.
                                priorPressWorld.value?.let {
                                    latestOnIntent(Intent.ToggleSelectAt(it, tol))
                                }
                                latestOnIntent(Intent.ToggleSelectAt(world, tol))
                            } else {
                                latestOnIntent(Intent.DoubleTapAt(world, tol))
                            }
                        }
                    },
                    onTap = { screenPos ->
                        val s = latestState
                        val world = s.viewport.screenToWorld(screenPos)
                        val tol = pickTolerancePx / s.viewport.scale
                        when (s.effectiveMode) {
                            Mode.SELECT -> latestOnIntent(
                                if (commandModifierDown.value) {
                                    Intent.ToggleSelectAt(world, tol)
                                } else {
                                    Intent.SelectAt(world, tol)
                                },
                            )
                            Mode.PEN -> {
                                latestOnIntent(Intent.InsertNewPath(world))
                                latestOnIntent(Intent.UpdateLatestPath(world))
                            }
                            Mode.PAN -> {} // taps in pan mode are no-ops
                            Mode.ERASER -> {
                                // Single tap = atomic erase session. BeginErase
                                // clears the dirty flag; EraseAt snapshots only
                                // if it actually removes something. A tap on
                                // empty space therefore consumes no undo slot.
                                latestOnIntent(Intent.BeginErase)
                                latestOnIntent(Intent.EraseAt(world, s.eraserSize / s.viewport.scale))
                                latestOnIntent(Intent.EndErase)
                            }
                            Mode.TEXT -> {
                                // A tap on an existing top-level text edits it
                                // instead. On a miss, insert an empty Text at
                                // the tap using the State defaults the user
                                // pre-configured via the ContextBar. The
                                // edit-or-insert decision lives in the reducer
                                // (TapTextAt).
                                latestOnIntent(Intent.TapTextAt(world, tol))
                            }
                            Mode.POLYGON -> {
                                if (s.activePolygonId == null) {
                                    latestOnIntent(Intent.StartPolygon(world))
                                } else {
                                    latestOnIntent(Intent.AppendPolygonPoint(world))
                                }
                            }
                            else -> {
                                // Shape modes draw from a drag. A plain tap
                                // must not insert a zero-size element; a tiny
                                // drag is discarded on drag end.
                            }
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                var interaction: SelectionInteraction? = null
                // What the current gesture inserted, so a multi-touch abort can
                // remove exactly that element (the reducer's last element).
                var insertedShapeType: ShapeType? = null
                var insertedPath = false
                var lastWorld = Offset.Zero
                // Alignment snapping state, valid for the current gesture only.
                var moveSnap: MoveSnapState? = null
                var moveTargets: List<Rect> = emptyList()
                var resizeTargets: List<Rect> = emptyList()
                var resizeSnapEnabled = false
                var dimensionSnapTargets: List<Offset> = emptyList()
                var dimensionAlignmentTargets: List<Rect> = emptyList()
                // Targets shared by drawing gestures and line/arrow endpoint drags.
                var drawingVertexTargets: List<Offset> = emptyList()
                var drawingAlignmentTargets: List<Rect> = emptyList()
                var drawingAnchorWorld: Offset? = null

                fun snappingActive(): Boolean =
                    latestAlignmentSnapEnabled && !shiftModifierDown.value

                // Gesture callbacks are the same logic detectDragGestures used to
                // drive; they're hoisted to local functions so the custom
                // awaitEachGesture loop below can start drawing gestures with
                // zero touch-slop while keeping slop for SELECT/PAN.
                fun onDragStart(screenPos: Offset) {
                    val s = latestState
                    val world = s.viewport.screenToWorld(screenPos)
                    insertedShapeType = null
                    insertedPath = false
                    // Hidden layers count as hidden targets for alignment too.
                    val hiddenIds = latestHiddenIds + s.hiddenLayerTopLevelIds()
                    lastWorld = world
                    alignmentGuides = emptyList()
                    directionGuides = emptyList()
                    lineReadout = null
                    moveSnap = null
                    moveTargets = emptyList()
                    resizeTargets = emptyList()
                    resizeSnapEnabled = false
                    when (s.effectiveMode) {
                        Mode.PAN -> {
                            interaction = SelectionInteraction.Pan
                        }
                        Mode.SELECT -> {
                            val classified = classifySelection(
                                state = s,
                                pointerWorld = world,
                                handleHitWorld = handleHitPx / s.viewport.scale,
                                rotationOffsetWorld = rotationOffsetPx / s.viewport.scale,
                                pickToleranceWorld = pickTolerancePx / s.viewport.scale,
                                paddingWorld = chromeMetrics.paddingPx / s.viewport.scale,
                                dimensionFormatter = dimensionFormatter,
                            )
                            interaction = when (classified) {
                                is SelectionInteraction.SelectAndMove -> {
                                    latestOnIntent(Intent.SelectAt(world, pickTolerancePx / s.viewport.scale))
                                    latestOnIntent(Intent.BeginTransform)
                                    dragInProgress = true
                                    val ids = setOf(classified.targetId)
                                    s.elements.alignmentMovingBounds(ids)?.let {
                                        moveSnap = MoveSnapState(it)
                                    }
                                    moveTargets = s.elements.alignmentTargetRects(
                                        excludedSubtreeIds = s.elements.subtreeIds(ids) +
                                            s.elements.rotatedAncestorSubtreeIds(ids),
                                        hiddenIds = hiddenIds,
                                        movingIds = ids,
                                    )
                                    SelectionInteraction.Move
                                }
                                is SelectionInteraction.Move -> {
                                    latestOnIntent(Intent.BeginTransform)
                                    dragInProgress = true
                                    val ids = s.selectedIds
                                    s.elements.alignmentMovingBounds(ids)?.let {
                                        moveSnap = MoveSnapState(it)
                                    }
                                    moveTargets = s.elements.alignmentTargetRects(
                                        excludedSubtreeIds = s.elements.subtreeIds(ids) +
                                            s.elements.rotatedAncestorSubtreeIds(ids),
                                        hiddenIds = hiddenIds,
                                        movingIds = ids,
                                    )
                                    classified
                                }
                                is SelectionInteraction.Resize -> {
                                    latestOnIntent(Intent.BeginTransform)
                                    dragInProgress = true
                                    resizeSnapEnabled =
                                        !s.elements.hasRotatedAncestor(classified.elementId)
                                    if (resizeSnapEnabled) {
                                        val ids = setOf(classified.elementId)
                                        resizeTargets = s.elements.alignmentTargetRects(
                                            excludedSubtreeIds = s.elements.subtreeIds(ids),
                                            hiddenIds = hiddenIds,
                                            movingIds = ids,
                                        )
                                    }
                                    val originalBounds = classified.originalElement.bounds()
                                    resizeReadout = s.elements
                                        .elementWorldAabb(classified.elementId)
                                        ?.let {
                                            ResizeReadout(
                                                anchorWorld = it.topLeft,
                                                handle = classified.handle,
                                                width = originalBounds.width,
                                                height = originalBounds.height,
                                                aspectLocked = classified.originalElement.hasAspectLock(),
                                            )
                                        }
                                    classified
                                }
                                is SelectionInteraction.Rotate -> {
                                    latestOnIntent(Intent.BeginTransform)
                                    dragInProgress = true
                                    // Pin the readout to the top-left corner of
                                    // the AABB as it was when the drag started,
                                    // so it stays put while the shape turns.
                                    rotationReadout = s.elements
                                        .elementWorldAabb(classified.elementId)
                                        ?.let {
                                            RotationReadout(
                                                anchorWorld = it.topLeft,
                                                degrees = classified.originalRotation,
                                            )
                                        }
                                    classified
                                }
                                is SelectionInteraction.LineEndpoint -> {
                                    latestOnIntent(Intent.BeginTransform)
                                    dragInProgress = true
                                    val ids = setOf(classified.elementId)
                                    drawingVertexTargets = collectSnapVertices(
                                        elements = s.hittableElements(),
                                        excludedIds = s.elements.subtreeIds(ids),
                                        hiddenIds = hiddenIds,
                                        formatter = dimensionFormatter,
                                    )
                                    drawingAlignmentTargets = s.elements.alignmentTargetRects(
                                        excludedSubtreeIds = s.elements.subtreeIds(ids) +
                                            s.elements.rotatedAncestorSubtreeIds(ids),
                                        hiddenIds = hiddenIds,
                                        movingIds = ids,
                                    )
                                    dimensionSnapMarker = null
                                    (s.elements.findElementById(classified.elementId) as? Element.Shape)
                                        ?.takeIf { it.points.size >= 2 }
                                        ?.let { shape ->
                                            val startWorld = s.elements.elementWorldPoint(
                                                shape.id, shape.points.first(),
                                            )
                                            val endWorld = s.elements.elementWorldPoint(
                                                shape.id, shape.points.last(),
                                            )
                                            val metrics = lineMetrics(startWorld, endWorld)
                                            lineReadout = s.elements.elementWorldAabb(shape.id)
                                                ?.let { aabb ->
                                                    LineReadout(
                                                        anchorWorld = aabb.topLeft,
                                                        length = metrics.length,
                                                        angleDegrees = metrics.angleDegrees,
                                                    )
                                                }
                                        }
                                    classified
                                }
                                is SelectionInteraction.LineBend -> {
                                    latestOnIntent(Intent.BeginTransform)
                                    dragInProgress = true
                                    dimensionSnapMarker = null
                                    alignmentGuides = emptyList()
                                    classified
                                }
                                is SelectionInteraction.DimensionHandle -> {
                                    if (classified.elementId !in s.selectedIds) {
                                        latestOnIntent(
                                            Intent.SelectAt(world, pickTolerancePx / s.viewport.scale),
                                        )
                                    }
                                    latestOnIntent(Intent.BeginTransform)
                                    dragInProgress = true
                                    dimensionSnapTargets = collectSnapVertices(
                                        elements = s.hittableElements(),
                                        excludedIds = s.elements.subtreeIds(setOf(classified.elementId)),
                                        hiddenIds = hiddenIds,
                                        formatter = dimensionFormatter,
                                    )
                                    dimensionAlignmentTargets = s.elements.alignmentTargetRects(
                                        excludedSubtreeIds = s.elements.subtreeIds(
                                            setOf(classified.elementId),
                                        ) + s.elements.rotatedAncestorSubtreeIds(
                                            setOf(classified.elementId),
                                        ),
                                        hiddenIds = hiddenIds,
                                        movingIds = setOf(classified.elementId),
                                    )
                                    if (classified.grip == DimensionGrip.Rotate) {
                                        rotationReadout = s.elements
                                            .elementWorldAabb(classified.elementId)
                                            ?.let {
                                                RotationReadout(
                                                    anchorWorld = it.topLeft,
                                                    degrees = classified.originalAngle,
                                                )
                                            }
                                    }
                                    classified
                                }
                                is SelectionInteraction.Marquee -> {
                                    // Marquee doesn't mutate any element —
                                    // keep dragInProgress=false so the cached
                                    // layer keeps replaying for free.
                                    latestOnIntent(Intent.SetMarqueeRect(Rect(world, world)))
                                    classified
                                }
                                SelectionInteraction.Pan -> classified
                            }
                        }
                        Mode.PEN -> {
                            insertedPath = true
                            latestOnIntent(Intent.InsertNewPath(world))
                            dragInProgress = true
                        }
                        Mode.ERASER -> {
                            // Open the erase gesture: BeginErase clears the
                            // dirty flag so EraseAt can snapshot lazily on
                            // the first actual hit. A drag that never
                            // intersects an element pushes nothing to undo.
                            latestOnIntent(Intent.BeginErase)
                            latestOnIntent(Intent.EraseAt(world, s.eraserSize / s.viewport.scale))
                            dragInProgress = true
                        }
                        Mode.POLYGON -> {
                            val active = s.activePolygonId?.let { id ->
                                s.elements.findElementById(id) as? Element.Shape
                            }
                            val excluded = active?.id?.let { s.elements.subtreeIds(setOf(it)) }
                                ?: emptySet()
                            drawingVertexTargets = collectSnapVertices(
                                elements = s.hittableElements(),
                                excludedIds = excluded,
                                hiddenIds = hiddenIds,
                                formatter = dimensionFormatter,
                            )
                            drawingAlignmentTargets = s.elements.alignmentTargetRects(
                                excludedSubtreeIds = excluded,
                                hiddenIds = hiddenIds,
                                movingIds = emptySet(),
                            )
                            val snap = snapPointer(
                                rawPoint = world,
                                anchor = active?.points?.lastOrNull(),
                                targets = drawingAlignmentTargets,
                                vertices = drawingVertexTargets,
                                threshold = alignmentSnapThresholdPx / s.viewport.scale,
                                mergeEpsilon = alignmentMergeEpsilonPx / s.viewport.scale,
                                gridStep = if (commandModifierDown.value) {
                                    RESIZE_GRID_SNAP_STEP
                                } else {
                                    null
                                },
                                snapEnabled = snappingActive(),
                            )
                            val point = snap.point
                            drawingAnchorWorld = active?.points?.lastOrNull() ?: point
                            alignmentGuides = snap.guides
                            dimensionSnapMarker = snap.vertex
                            if (active == null) {
                                latestOnIntent(Intent.StartPolygon(point))
                            } else {
                                latestOnIntent(Intent.AppendPolygonPoint(point))
                            }
                            dragInProgress = true
                        }
                        Mode.DIMENSION -> {
                            dimensionSnapTargets = collectSnapVertices(
                                elements = s.hittableElements(),
                                hiddenIds = hiddenIds,
                                formatter = dimensionFormatter,
                            )
                            dimensionAlignmentTargets = s.elements.alignmentTargetRects(
                                excludedSubtreeIds = emptySet(),
                                hiddenIds = hiddenIds,
                                movingIds = emptySet(),
                            )
                            val snap = snapPointer(
                                rawPoint = world,
                                anchor = null,
                                targets = dimensionAlignmentTargets,
                                vertices = dimensionSnapTargets,
                                threshold = alignmentSnapThresholdPx / s.viewport.scale,
                                mergeEpsilon = alignmentMergeEpsilonPx / s.viewport.scale,
                                gridStep = if (commandModifierDown.value) {
                                    RESIZE_GRID_SNAP_STEP
                                } else {
                                    null
                                },
                                snapEnabled = snappingActive(),
                            )
                            dimensionSnapMarker = snap.vertex
                            alignmentGuides = snap.guides
                            dimensionDraft = DimensionDraft(
                                start = snap.point,
                                end = snap.point,
                                height = dimensionDefaultOffsetPx / s.viewport.scale,
                            )
                        }
                        else -> modeShapeType(s.effectiveMode)?.let { st ->
                            insertedShapeType = st
                            drawingVertexTargets = collectSnapVertices(
                                elements = s.hittableElements(),
                                hiddenIds = hiddenIds,
                                formatter = dimensionFormatter,
                            )
                            drawingAlignmentTargets = s.elements.alignmentTargetRects(
                                excludedSubtreeIds = emptySet(),
                                hiddenIds = hiddenIds,
                                movingIds = emptySet(),
                            )
                            val snap = snapPointer(
                                rawPoint = world,
                                anchor = null,
                                targets = drawingAlignmentTargets,
                                vertices = drawingVertexTargets,
                                threshold = alignmentSnapThresholdPx / s.viewport.scale,
                                mergeEpsilon = alignmentMergeEpsilonPx / s.viewport.scale,
                                gridStep = if (commandModifierDown.value) {
                                    RESIZE_GRID_SNAP_STEP
                                } else {
                                    null
                                },
                                snapEnabled = snappingActive(),
                            )
                            drawingAnchorWorld = snap.point
                            alignmentGuides = snap.guides
                            dimensionSnapMarker = snap.vertex
                            latestOnIntent(Intent.InsertNewShape(st, snap.point))
                            dragInProgress = true
                        }
                    }
                }

                fun onDragEnd() {
                    val s = latestState
                    if (s.mode == Mode.DIMENSION) {
                        val draft = dimensionDraft
                        if (draft != null &&
                            distance(draft.start, draft.end) * s.viewport.scale >= minDrawnShapeSpanPx
                        ) {
                            latestOnIntent(
                                Intent.InsertDimension(draft.start, draft.end, draft.height),
                            )
                        }
                        dimensionDraft = null
                        dimensionSnapMarker = null
                    }
                    if (s.mode == Mode.SELECT) {
                        val rect = s.marqueeRect
                        if (interaction is SelectionInteraction.Marquee && rect != null) {
                            latestOnIntent(Intent.CommitMarquee(rect))
                        } else if (interaction is SelectionInteraction.Marquee) {
                            latestOnIntent(Intent.SetMarqueeRect(null))
                        }
                        val maybeEndpoint = interaction as? SelectionInteraction.LineEndpoint
                        if (maybeEndpoint != null) {
                            val target = s.elements.findElementById(maybeEndpoint.elementId)
                            if (target is Element.Shape && target.shapeType == ShapeType.ARROW) {
                                latestOnIntent(
                                    Intent.FinalizeArrowBindings(
                                        target.id,
                                        allowBindings = snappingActive(),
                                    ),
                                )
                            }
                        }
                    } else if (s.mode == Mode.ARROW) {
                        // Just finished drawing an arrow — bind endpoints sitting
                        // over a shape so the arrow becomes a connector.
                        val justDrawn = s.elements.lastOrNull()
                        if (justDrawn is Element.Shape && justDrawn.shapeType == ShapeType.ARROW) {
                            if (justDrawn.drawnSpanPx(s.viewport.scale) < minDrawnShapeSpanPx) {
                                latestOnIntent(Intent.DiscardNewShape(justDrawn.id))
                            } else {
                                latestOnIntent(
                                    Intent.FinalizeArrowBindings(
                                        justDrawn.id,
                                        allowBindings = snappingActive(),
                                    ),
                                )
                            }
                        }
                    } else if (s.mode == Mode.ERASER) {
                        latestOnIntent(Intent.EndErase)
                    } else if (modeShapeType(s.effectiveMode) != null) {
                        // A press that never grew into a usable shape (a click
                        // with a few pixels of jitter) leaves nothing behind
                        // instead of an invisible element.
                        val drawn = s.elements.lastOrNull()
                        if (drawn != null && drawn.drawnSpanPx(s.viewport.scale) < minDrawnShapeSpanPx) {
                            latestOnIntent(Intent.DiscardNewShape(drawn.id))
                        }
                    }
                    latestOnIntent(Intent.EndTransform)
                    interaction = null
                    dragInProgress = false
                    rotationReadout = null
                    resizeReadout = null
                    lineReadout = null
                    insertedShapeType = null
                    insertedPath = false
                    alignmentGuides = emptyList()
                    directionGuides = emptyList()
                    moveSnap = null
                    moveTargets = emptyList()
                    resizeTargets = emptyList()
                    resizeSnapEnabled = false
                    dimensionSnapMarker = null
                }

                fun onDragCancel(discardDrawn: Boolean) {
                    dimensionDraft = null
                    dimensionSnapMarker = null
                    if (latestState.mode == Mode.SELECT &&
                        interaction is SelectionInteraction.Marquee
                    ) {
                        latestOnIntent(Intent.SetMarqueeRect(null))
                    }
                    if (latestState.mode == Mode.ERASER) {
                        latestOnIntent(Intent.EndErase)
                    }
                    if (discardDrawn) {
                        // A second pointer turned this into a pan/pinch. The
                        // camera may already have moved, so the screen-space
                        // 4dp guard is meaningless: remove whatever this
                        // gesture inserted, regardless of its size.
                        insertedShapeType?.let {
                            latestOnIntent(Intent.DiscardLatestShape(it))
                        }
                        if (insertedPath) latestOnIntent(Intent.DiscardLatestPath)
                    } else if (insertedShapeType != null) {
                        // A cancelled shape gesture can leave the same invisible
                        // sliver a release would, so apply the same guard.
                        val drawn = latestState.elements.lastOrNull()
                        if (drawn != null &&
                            drawn.drawnSpanPx(latestState.viewport.scale) < minDrawnShapeSpanPx
                        ) {
                            latestOnIntent(Intent.DiscardNewShape(drawn.id))
                        }
                    }
                    latestOnIntent(Intent.EndTransform)
                    interaction = null
                    dragInProgress = false
                    rotationReadout = null
                    resizeReadout = null
                    lineReadout = null
                    insertedShapeType = null
                    insertedPath = false
                    alignmentGuides = emptyList()
                    directionGuides = emptyList()
                    moveSnap = null
                    moveTargets = emptyList()
                    resizeTargets = emptyList()
                    resizeSnapEnabled = false
                }

                fun onDrag(change: PointerInputChange, dragAmount: Offset) {
                    val s = latestState
                    val world = s.viewport.screenToWorld(change.position)
                    when (s.effectiveMode) {
                        Mode.PAN -> latestOnIntent(Intent.PanBy(dragAmount))
                        Mode.SELECT -> when (val i = interaction) {
                            is SelectionInteraction.Move -> {
                                val rawDelta = world - lastWorld
                                lastWorld = world
                                val snap = moveSnap
                                val precision = !snappingActive()
                                if (snap != null) {
                                    val step = stepMoveSnap(
                                        state = snap,
                                        rawDelta = rawDelta,
                                        targets = if (precision) emptyList() else moveTargets,
                                        threshold = alignmentSnapThresholdPx /
                                            s.viewport.scale,
                                        mergeEpsilon = alignmentMergeEpsilonPx /
                                            s.viewport.scale,
                                    )
                                    moveSnap = step.next
                                    alignmentGuides = if (precision) emptyList() else step.guides
                                    if (step.emitDelta != Offset.Zero) {
                                        latestOnIntent(
                                            Intent.MoveSelected(step.emitDelta),
                                        )
                                    }
                                } else {
                                    latestOnIntent(Intent.MoveSelected(rawDelta))
                                    alignmentGuides = emptyList()
                                }
                            }
                            is SelectionInteraction.Resize -> {
                                // The drawn handle floats [paddingWorld] outside the
                                // element; map the pointer back to the true edge so
                                // resizing tracks without a padding-sized jump.
                                val paddingWorld = chromeMetrics.paddingPx / s.viewport.scale
                                val minResizeWorld =
                                    chromeMetrics.minResizeDimensionWorld(s.viewport.scale)
                                val localOffset = i.handle.outwardDir() * paddingWorld
                                val rot = i.originalElement.rotation
                                val worldOffset = if (rot == 0f) localOffset
                                    else rotateAround(localOffset, Offset.Zero, rot)
                                val pointerLocal = s.elements.pointerInElementParentFrame(
                                    i.elementId, world,
                                )
                                val rawPointer = pointerLocal - worldOffset
                                val direction = i.handle.outwardDir()
                                val edgeX = direction.x.toInt()
                                val edgeY = direction.y.toInt()
                                val aabbOf: (Offset) -> Rect = { p ->
                                    i.originalElement.withBounds(
                                        resizeBoundsForElement(
                                            i.originalElement, i.handle, p, minResizeWorld,
                                        ),
                                    ).visualAabb()
                                }

                                val precision = !snappingActive()
                                var snappedPointer = rawPointer
                                var guides: List<AlignmentGuide> = emptyList()
                                var snappedToShape = false
                                if (!precision && resizeSnapEnabled && resizeTargets.isNotEmpty()) {
                                    val snap = snapResizePointer(
                                        rawPointer = rawPointer,
                                        aabbOf = aabbOf,
                                        edgeX = edgeX,
                                        edgeY = edgeY,
                                        targets = resizeTargets,
                                        threshold = alignmentSnapThresholdPx /
                                            s.viewport.scale,
                                        mergeEpsilon = alignmentMergeEpsilonPx /
                                            s.viewport.scale,
                                    )
                                    if (snap.parentPointerCorrection != Offset.Zero ||
                                        snap.guides.isNotEmpty()
                                    ) {
                                        snappedPointer = rawPointer +
                                            snap.parentPointerCorrection
                                        guides = snap.guides
                                        snappedToShape = true
                                    }
                                }
                                // Desktop grid snapping: Ctrl/Cmd snaps the
                                // changed dimension(s) to 10 px steps, but only
                                // when no snapping to another shape was found
                                // above.
                                val gridSnapStep =
                                    if (!precision && !snappedToShape && resizeSnapEnabled &&
                                        commandModifierDown.value
                                    ) {
                                        RESIZE_GRID_SNAP_STEP
                                    } else {
                                        null
                                    }
                                alignmentGuides = guides
                                val newBounds = resizeBoundsForElement(
                                    i.originalElement,
                                    i.handle,
                                    snappedPointer,
                                    minResizeWorld,
                                    snapStep = gridSnapStep,
                                )
                                latestOnIntent(Intent.SetElementBounds(i.elementId, newBounds))
                                resizeReadout = resizeReadout?.copy(
                                    width = newBounds.width,
                                    height = newBounds.height,
                                )
                            }
                            is SelectionInteraction.Rotate -> {
                                val pointerLocal = s.elements.pointerInElementParentFrame(
                                    i.elementId, world,
                                )
                                val current = angleFromCenter(i.center, pointerLocal)
                                val raw = i.originalRotation + (current - i.initialAngle)
                                // Snapping is always on when the host enables
                                // it (touch platforms); otherwise Ctrl/Cmd
                                // enables it for the gesture. An off-step
                                // start (e.g. 37°) rounds to the nearest step
                                // first, then continues 40°, 45°, …
                                val snap = snappingActive() && (
                                    latestSnapRotationAlways ||
                                        commandModifierDown.value
                                    )
                                val rotation = if (snap) snapRotationDegrees(raw) else raw
                                latestOnIntent(Intent.SetElementRotation(i.elementId, rotation))
                                rotationReadout = rotationReadout?.copy(degrees = rotation)
                            }
                            is SelectionInteraction.DimensionHandle -> {
                                val pointerLocal = s.elements.pointerInElementParentFrame(
                                    i.elementId, world,
                                )
                                val threshold = alignmentSnapThresholdPx / s.viewport.scale
                                val mergeEpsilon = alignmentMergeEpsilonPx / s.viewport.scale

                                fun snapWorldCandidate(candidateLocal: Offset): Pair<Offset, Offset?> {
                                    val candidateWorld = s.elements.elementWorldPoint(
                                        i.elementId, candidateLocal,
                                    )
                                    val target = nearestSnapVertex(
                                        candidateWorld, dimensionSnapTargets, threshold,
                                    ) ?: return candidateLocal to null
                                    return s.elements.pointerInElementParentFrame(
                                        i.elementId, target,
                                    ) to target
                                }

                                /** Snap a parent-frame point to other shapes' alignment features. */
                                fun alignmentAt(candidateLocal: Offset): Pair<Offset, List<AlignmentGuide>> {
                                    if (dimensionAlignmentTargets.isEmpty()) {
                                        return candidateLocal to emptyList()
                                    }
                                    val worldPoint = s.elements.elementWorldPoint(
                                        i.elementId, candidateLocal,
                                    )
                                    val snap = snapMovingBounds(
                                        moving = Rect(worldPoint, worldPoint),
                                        targets = dimensionAlignmentTargets,
                                        threshold = threshold,
                                        mergeEpsilon = mergeEpsilon,
                                    )
                                    if (snap.correction == Offset.Zero && snap.guides.isEmpty()) {
                                        return candidateLocal to emptyList()
                                    }
                                    val correctionLocal = s.elements.elementParentFrameVector(
                                        i.elementId, snap.correction,
                                    )
                                    return (candidateLocal + correctionLocal) to snap.guides
                                }

                                /**
                                 * Guides for a point already placed by grid snapping.
                                 * Alignment must not move the grid-snapped point, but an
                                 * exact coincidence with a target feature is still worth
                                 * showing as a guide.
                                 */
                                fun guidesAtGridPoint(
                                    candidateLocal: Offset,
                                    only: AlignmentGuideOrientation? = null,
                                ): List<AlignmentGuide> {
                                    if (dimensionAlignmentTargets.isEmpty()) return emptyList()
                                    val worldPoint = s.elements.elementWorldPoint(
                                        i.elementId, candidateLocal,
                                    )
                                    val snap = snapMovingBounds(
                                        moving = Rect(worldPoint, worldPoint),
                                        targets = dimensionAlignmentTargets,
                                        threshold = maxOf(0.5f, mergeEpsilon),
                                        mergeEpsilon = mergeEpsilon,
                                    )
                                    return snap.guides.filter { guide ->
                                        only == null || guide.orientation == only
                                    }
                                }

                                val precisionMode = !snappingActive()
                                val gridSnapEnabled = !precisionMode &&
                                    commandModifierDown.value &&
                                    !s.elements.hasRotatedAncestor(i.elementId)
                                val basis = i.original.layout(dimensionFormatter)
                                val normalWorld = s.elements.elementParentFrameVector(
                                    i.elementId, basis.normal,
                                )
                                val heightGuideOrientation: AlignmentGuideOrientation? = when {
                                    abs(normalWorld.x) > abs(normalWorld.y) &&
                                        abs(normalWorld.y) < 0.02f ->
                                        AlignmentGuideOrientation.Vertical
                                    abs(normalWorld.y) > abs(normalWorld.x) &&
                                        abs(normalWorld.x) < 0.02f ->
                                        AlignmentGuideOrientation.Horizontal
                                    else -> null
                                }

                                val updated: Element.Dimension = when (i.grip) {
                                    DimensionGrip.StartAnchor -> {
                                        val rawWorld = s.elements.elementWorldPoint(
                                            i.elementId, pointerLocal,
                                        )
                                        val fixedWorld = s.elements.elementWorldPoint(
                                            i.elementId, i.original.end,
                                        )
                                        val snap = snapPointer(
                                            rawPoint = rawWorld,
                                            anchor = fixedWorld,
                                            targets = dimensionAlignmentTargets,
                                            vertices = dimensionSnapTargets,
                                            threshold = threshold,
                                            mergeEpsilon = mergeEpsilon,
                                            gridStep = if (gridSnapEnabled) {
                                                RESIZE_GRID_SNAP_STEP
                                            } else {
                                                null
                                            },
                                            snapOrthogonal = true,
                                            snapDiagonals = true,
                                            snapEnabled = snappingActive(),
                                        )
                                        dimensionSnapMarker = snap.vertex
                                        alignmentGuides = snap.guides
                                        directionGuides = if (!snappingActive()) {
                                            emptyList()
                                        } else {
                                            listOfNotNull(
                                                orientationAlignmentGuide(
                                                    start = snap.point,
                                                    end = fixedWorld,
                                                    visibleWorld = visibleWorldRect(s.viewport, size),
                                                ),
                                            )
                                        }
                                        val local = s.elements.pointerInElementParentFrame(
                                            i.elementId, snap.point,
                                        )
                                        i.original.withAnchor(isStart = true, point = local)
                                    }
                                    DimensionGrip.EndAnchor -> {
                                        val rawWorld = s.elements.elementWorldPoint(
                                            i.elementId, pointerLocal,
                                        )
                                        val fixedWorld = s.elements.elementWorldPoint(
                                            i.elementId, i.original.start,
                                        )
                                        val snap = snapPointer(
                                            rawPoint = rawWorld,
                                            anchor = fixedWorld,
                                            targets = dimensionAlignmentTargets,
                                            vertices = dimensionSnapTargets,
                                            threshold = threshold,
                                            mergeEpsilon = mergeEpsilon,
                                            gridStep = if (gridSnapEnabled) {
                                                RESIZE_GRID_SNAP_STEP
                                            } else {
                                                null
                                            },
                                            snapOrthogonal = true,
                                            snapDiagonals = true,
                                            snapEnabled = snappingActive(),
                                        )
                                        dimensionSnapMarker = snap.vertex
                                        alignmentGuides = snap.guides
                                        directionGuides = if (!snappingActive()) {
                                            emptyList()
                                        } else {
                                            listOfNotNull(
                                                orientationAlignmentGuide(
                                                    start = fixedWorld,
                                                    end = snap.point,
                                                    visibleWorld = visibleWorldRect(s.viewport, size),
                                                ),
                                            )
                                        }
                                        val local = s.elements.pointerInElementParentFrame(
                                            i.elementId, snap.point,
                                        )
                                        i.original.withAnchor(isStart = false, point = local)
                                    }
                                    DimensionGrip.Height -> {
                                        dimensionSnapMarker = null
                                        val candidate = i.original.withHeightAt(
                                            pointerLocal, dimensionFormatter,
                                        )
                                        var result: Element.Dimension? = null
                                        if (!precisionMode && !gridSnapEnabled &&
                                            heightGuideOrientation != null &&
                                            dimensionAlignmentTargets.isNotEmpty()
                                        ) {
                                            val candidateStart = candidate.layout(dimensionFormatter).lineStart
                                            val startWorld = s.elements.elementWorldPoint(
                                                i.elementId, candidateStart,
                                            )
                                            val snap = snapMovingBounds(
                                                moving = Rect(startWorld, startWorld),
                                                targets = dimensionAlignmentTargets,
                                                threshold = threshold,
                                                mergeEpsilon = mergeEpsilon,
                                            )
                                            val guides = snap.guides.filter {
                                                it.orientation == heightGuideOrientation
                                            }
                                            val guide = guides.firstOrNull()
                                            if (guide != null) {
                                                val correctionWorld =
                                                    if (guide.orientation ==
                                                        AlignmentGuideOrientation.Vertical
                                                    ) {
                                                        Offset(guide.position - startWorld.x, 0f)
                                                    } else {
                                                        Offset(0f, guide.position - startWorld.y)
                                                    }
                                                val correctionLocal =
                                                    s.elements.elementParentFrameVector(
                                                        i.elementId, correctionWorld,
                                                    )
                                                val adjusted = i.original.withHeightAt(
                                                    pointerLocal + correctionLocal,
                                                    dimensionFormatter,
                                                )
                                                val finalWorld = s.elements.elementWorldPoint(
                                                    i.elementId,
                                                    adjusted.layout(dimensionFormatter).lineStart,
                                                )
                                                val onGuide =
                                                    if (guide.orientation ==
                                                        AlignmentGuideOrientation.Vertical
                                                    ) {
                                                        abs(finalWorld.x - guide.position) < 0.5f
                                                    } else {
                                                        abs(finalWorld.y - guide.position) < 0.5f
                                                    }
                                                if (onGuide) {
                                                    alignmentGuides = guides
                                                    result = adjusted
                                                }
                                            }
                                        }
                                        result ?: if (gridSnapEnabled) {
                                            val snapped = i.original.withGridSnappedHeightAt(
                                                pointerLocal,
                                                RESIZE_GRID_SNAP_STEP,
                                            )
                                            alignmentGuides = guidesAtGridPoint(
                                                snapped.layout(dimensionFormatter).lineStart,
                                                only = heightGuideOrientation,
                                            )
                                            snapped
                                        } else {
                                            alignmentGuides = emptyList()
                                            candidate
                                        }
                                    }
                                    DimensionGrip.Caption -> {
                                        dimensionSnapMarker = null
                                        val delta = pointerLocal - i.downLocal
                                        val rawCandidate = i.original.withCaptionMovedBy(
                                            delta, dimensionFormatter,
                                        )
                                        val rawCenter = rawCandidate.layout(dimensionFormatter).captionCenter
                                        var aligned: Element.Dimension? = null
                                        val alignedPair = if (gridSnapEnabled || precisionMode) {
                                            null
                                        } else {
                                            alignmentAt(rawCenter)
                                        }
                                        val alignedCenter = alignedPair?.first ?: rawCenter
                                        val guides = alignedPair?.second.orEmpty()
                                        if (alignedPair != null &&
                                            (alignedCenter != rawCenter || guides.isNotEmpty())
                                        ) {
                                            val adjusted = i.original.withCaptionMovedBy(
                                                delta + (alignedCenter - rawCenter),
                                                dimensionFormatter,
                                            )
                                            val finalCenter = adjusted.layout(dimensionFormatter).captionCenter
                                            if (distance(finalCenter, alignedCenter) < 0.5f) {
                                                alignmentGuides = guides
                                                aligned = adjusted
                                            }
                                        }
                                        aligned ?: if (gridSnapEnabled) {
                                            val snapped = i.original.withGridSnappedCaptionMovedBy(
                                                delta,
                                                dimensionFormatter,
                                                RESIZE_GRID_SNAP_STEP,
                                            )
                                            alignmentGuides = guidesAtGridPoint(
                                                snapped.layout(dimensionFormatter).captionCenter,
                                            )
                                            snapped
                                        } else {
                                            alignmentGuides = emptyList()
                                            rawCandidate
                                        }
                                    }
                                    DimensionGrip.Rotate -> {
                                        dimensionSnapMarker = null
                                        alignmentGuides = emptyList()
                                        val pivotWorld = s.elements.elementWorldPoint(
                                            i.elementId, i.pivotLocal,
                                        )
                                        val pointerWorldParent = s.elements.elementWorldPoint(
                                            i.elementId, pointerLocal,
                                        )
                                        val current = angleFromCenter(pivotWorld, pointerWorldParent)
                                        val raw = current - i.initialPointerAngle
                                        val snapEnabled = !precisionMode && (
                                            latestSnapRotationAlways ||
                                                commandModifierDown.value
                                            )
                                        val delta = if (snapEnabled) {
                                            snapRotationDegrees(i.originalAngle + raw) - i.originalAngle
                                        } else raw
                                        rotationReadout = rotationReadout?.copy(
                                            degrees = i.originalAngle + delta,
                                        )
                                        i.original.rotatedDimension(
                                            delta, i.pivotLocal, dimensionFormatter,
                                        )
                                    }
                                    DimensionGrip.Body -> {
                                        alignmentGuides = emptyList()
                                        val deltaLocal = pointerLocal - i.downLocal
                                        var moved = i.original.translatedDimension(deltaLocal)
                                        // Snap either measured point to a nearby vertex.
                                        var marker: Offset? = null
                                        for (isStart in if (precisionMode) {
                                            emptyList()
                                        } else {
                                            listOf(true, false)
                                        }) {
                                            val anchorLocal = if (isStart) moved.start else moved.end
                                            val anchorWorld = s.elements.elementWorldPoint(
                                                i.elementId, anchorLocal,
                                            )
                                            val target = nearestSnapVertex(
                                                anchorWorld, dimensionSnapTargets, threshold,
                                            )
                                            if (target != null) {
                                                val correctionWorld = target - anchorWorld
                                                val correctionLocal =
                                                    s.elements.elementParentFrameVector(
                                                        i.elementId, correctionWorld,
                                                    )
                                                moved = i.original.translatedDimension(
                                                    deltaLocal + correctionLocal,
                                                )
                                                marker = target
                                                break
                                            }
                                        }
                                        dimensionSnapMarker = marker
                                        moved
                                    }
                                }
                                latestOnIntent(Intent.UpdateElement(updated))
                            }
                            is SelectionInteraction.LineEndpoint -> {
                                val pointerLocal = s.elements.pointerInElementParentFrame(
                                    i.elementId, world,
                                )
                                val target = s.elements.findElementById(i.elementId)
                                if (target is Element.Shape && target.points.size >= 2) {
                                    val anchorLocal = if (i.isStart) {
                                        target.points.last()
                                    } else {
                                        target.points.first()
                                    }
                                    val rawWorld = s.elements.elementWorldPoint(
                                        i.elementId, pointerLocal,
                                    )
                                    val anchorWorld = s.elements.elementWorldPoint(
                                        i.elementId, anchorLocal,
                                    )
                                    val snap = snapPointer(
                                        rawPoint = rawWorld,
                                        anchor = anchorWorld,
                                        targets = drawingAlignmentTargets,
                                        vertices = drawingVertexTargets,
                                        threshold = alignmentSnapThresholdPx / s.viewport.scale,
                                        mergeEpsilon = alignmentMergeEpsilonPx / s.viewport.scale,
                                        gridStep = if (commandModifierDown.value &&
                                            !s.elements.hasRotatedAncestor(i.elementId)
                                        ) {
                                            RESIZE_GRID_SNAP_STEP
                                        } else {
                                            null
                                        },
                                        snapOrthogonal = true,
                                        snapDiagonals = true,
                                        snapEnabled = snappingActive(),
                                    )
                                    val segmentStartWorld = if (i.isStart) snap.point else anchorWorld
                                    val segmentEndWorld = if (i.isStart) anchorWorld else snap.point
                                    val metrics = lineMetrics(segmentStartWorld, segmentEndWorld)
                                    lineReadout = lineReadout?.copy(
                                        length = metrics.length,
                                        angleDegrees = metrics.angleDegrees,
                                    )
                                    alignmentGuides = snap.guides
                                    directionGuides = if (!snappingActive()) {
                                        emptyList()
                                    } else {
                                        listOfNotNull(
                                            orientationAlignmentGuide(
                                                start = segmentStartWorld,
                                                end = segmentEndWorld,
                                                visibleWorld = visibleWorldRect(s.viewport, size),
                                            ),
                                        )
                                    }
                                    dimensionSnapMarker = snap.vertex
                                    val snappedLocal = s.elements.pointerInElementParentFrame(
                                        i.elementId, snap.point,
                                    )
                                    val newPoints = if (i.isStart) {
                                        listOf(snappedLocal, target.points.last())
                                    } else {
                                        listOf(target.points.first(), snappedLocal)
                                    }
                                    latestOnIntent(Intent.SetElementPoints(i.elementId, newPoints))
                                }
                            }
                            is SelectionInteraction.LineBend -> {
                                val pointerLocal = s.elements.pointerInElementParentFrame(
                                    i.elementId, world,
                                )
                                alignmentGuides = emptyList()
                                directionGuides = emptyList()
                                dimensionSnapMarker = null
                                lineReadout = null
                                val target = s.elements.findElementById(i.elementId)
                                if (target is Element.Shape && target.points.size >= 2) {
                                    val start = target.points[0]
                                    val end = target.points.last()
                                    // bend such that bezierMidpoint = world:
                                    //   bezierMidpoint = midpoint + bend/2 → bend = 2 * (world − midpoint)
                                    val midX = (start.x + end.x) * 0.5f
                                    val midY = (start.y + end.y) * 0.5f
                                    val newBend = Offset(
                                        2f * (pointerLocal.x - midX),
                                        2f * (pointerLocal.y - midY),
                                    )
                                    latestOnIntent(Intent.SetLineBend(i.elementId, newBend))
                                }
                            }
                            is SelectionInteraction.Marquee -> {
                                latestOnIntent(Intent.SetMarqueeRect(Rect(i.anchor, world)))
                            }
                            SelectionInteraction.Pan -> latestOnIntent(Intent.PanBy(dragAmount))
                            else -> {}
                        }
                        Mode.PEN -> latestOnIntent(
                            Intent.UpdateLatestPath(world, change.pressureMultiplier()),
                        )
                        Mode.ERASER -> {
                            // Pressure modulates eraser radius live: light press
                            // shrinks, hard press grows. Floor at strokeWidth's
                            // multiplier (0.2) so a barely-touching pen still
                            // catches something.
                            val r = s.eraserSize * change.pressureMultiplier() / s.viewport.scale
                            latestOnIntent(Intent.EraseAt(world, r))
                        }
                        Mode.POLYGON -> {
                            val snap = snapPointer(
                                rawPoint = world,
                                anchor = drawingAnchorWorld,
                                targets = drawingAlignmentTargets,
                                vertices = drawingVertexTargets,
                                threshold = alignmentSnapThresholdPx / s.viewport.scale,
                                mergeEpsilon = alignmentMergeEpsilonPx / s.viewport.scale,
                                gridStep = if (commandModifierDown.value) {
                                    RESIZE_GRID_SNAP_STEP
                                } else {
                                    null
                                },
                                snapEnabled = snappingActive(),
                            )
                            alignmentGuides = snap.guides
                            dimensionSnapMarker = snap.vertex
                            latestOnIntent(Intent.UpdateLatestPolygonPoint(snap.point))
                        }
                        Mode.DIMENSION -> {
                            val dimensionStart = dimensionDraft?.start
                            val snap = snapPointer(
                                rawPoint = world,
                                anchor = dimensionStart,
                                targets = dimensionAlignmentTargets,
                                vertices = dimensionSnapTargets,
                                threshold = alignmentSnapThresholdPx / s.viewport.scale,
                                mergeEpsilon = alignmentMergeEpsilonPx / s.viewport.scale,
                                gridStep = if (commandModifierDown.value) {
                                    RESIZE_GRID_SNAP_STEP
                                } else {
                                    null
                                },
                                snapOrthogonal = true,
                                snapDiagonals = true,
                                snapEnabled = snappingActive(),
                            )
                            dimensionDraft = dimensionDraft?.copy(end = snap.point)
                            dimensionSnapMarker = snap.vertex
                            alignmentGuides = snap.guides
                            directionGuides = if (snappingActive() && dimensionStart != null) {
                                listOfNotNull(
                                    orientationAlignmentGuide(
                                        start = dimensionStart,
                                        end = snap.point,
                                        visibleWorld = visibleWorldRect(s.viewport, size),
                                    ),
                                )
                            } else {
                                emptyList()
                            }
                        }
                        else -> modeShapeType(s.effectiveMode)?.let { shapeType ->
                            val lineLike = shapeType == ShapeType.LINE ||
                                shapeType == ShapeType.ARROW
                            val snap = snapPointer(
                                rawPoint = world,
                                anchor = drawingAnchorWorld,
                                targets = drawingAlignmentTargets,
                                vertices = drawingVertexTargets,
                                threshold = alignmentSnapThresholdPx / s.viewport.scale,
                                mergeEpsilon = alignmentMergeEpsilonPx / s.viewport.scale,
                                gridStep = if (commandModifierDown.value) {
                                    RESIZE_GRID_SNAP_STEP
                                } else {
                                    null
                                },
                                snapOrthogonal = lineLike,
                                snapDiagonals = lineLike,
                                snapEnabled = snappingActive(),
                            )
                            alignmentGuides = snap.guides
                            directionGuides = if (snappingActive() &&
                                lineLike && drawingAnchorWorld != null
                            ) {
                                listOfNotNull(
                                    orientationAlignmentGuide(
                                        start = drawingAnchorWorld!!,
                                        end = snap.point,
                                        visibleWorld = visibleWorldRect(s.viewport, size),
                                    ),
                                )
                            } else {
                                emptyList()
                            }
                            dimensionSnapMarker = snap.vertex
                            latestOnIntent(Intent.UpdateLatestShape(snap.point))
                        }
                    }
                }

                awaitEachGesture {
                    val down = awaitFirstDownOrMacCtrlClick(
                        allowCtrlClick = latestState.effectiveMode == Mode.SELECT,
                    )
                    val drawing = latestState.effectiveMode.isDrawingMode()

                    // Two fingers landed together: this is a pan/pinch, not a
                    // drawing gesture.
                    if (drawing && currentEvent.changes.count { it.pressed } > 1) {
                        return@awaitEachGesture
                    }

                    // Drawing modes begin on the first movement with zero touch-
                    // slop, so a stroke / shape / eraser pass starts the instant
                    // the finger moves and exactly at the press point — no ~8dp
                    // lead-in. Precision-pointer resize and rotate handles also
                    // skip the slop, so grabbing a handle with a mouse/stylus
                    // starts the transform immediately instead of freezing until
                    // the pointer crosses the drag threshold. Touch keeps the
                    // slop (finger jitter would otherwise micro-resize on taps),
                    // as do other SELECT / PAN drags, so a click with small
                    // jitter isn't misread as a drag. A plain tap (no movement)
                    // returns early and is handled by the detectTapGestures
                    // handler above, so nothing is double-inserted and a pinch
                    // that starts before any drag leaves no stray dot.
                    val downState = latestState
                    val precisionPointer =
                        down.type == PointerType.Mouse || down.type == PointerType.Stylus
                    val onTransformHandle = precisionPointer &&
                        downState.effectiveMode == Mode.SELECT &&
                        run {
                            val downWorld =
                                downState.viewport.screenToWorld(down.position)
                            val hit = classifySelection(
                                state = downState,
                                pointerWorld = downWorld,
                                handleHitWorld = handleHitPx / downState.viewport.scale,
                                rotationOffsetWorld =
                                    rotationOffsetPx / downState.viewport.scale,
                                pickToleranceWorld =
                                    pickTolerancePx / downState.viewport.scale,
                                paddingWorld =
                                    chromeMetrics.paddingPx / downState.viewport.scale,
                                dimensionFormatter = dimensionFormatter,
                            )
                            hit is SelectionInteraction.Resize ||
                                hit is SelectionInteraction.Rotate ||
                                (hit is SelectionInteraction.DimensionHandle &&
                                    hit.grip != DimensionGrip.Body)
                        }
                    val zeroSlop = drawing || onTransformHandle
                    var overSlop = Offset.Zero
                    val firstDrag = if (zeroSlop) {
                        awaitSinglePointerDragOrCancellation(down.id)
                    } else {
                        awaitTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            overSlop = over
                        }
                    }
                    if (firstDrag == null || firstDrag.changedToUpIgnoreConsumed()) {
                        return@awaitEachGesture
                    }

                    onDragStart(down.position)
                    onDrag(firstDrag, if (zeroSlop) firstDrag.positionChange() else overSlop)
                    if (zeroSlop) firstDrag.consume()

                    if (drawing) {
                        when (dragSinglePointer(firstDrag.id) { change ->
                            onDrag(change, change.positionChange())
                            change.consume()
                        }) {
                            SinglePointerDragResult.Completed -> onDragEnd()
                            SinglePointerDragResult.Cancelled ->
                                onDragCancel(discardDrawn = false)
                            SinglePointerDragResult.MultiTouch ->
                                onDragCancel(discardDrawn = true)
                        }
                    } else {
                        val completed = drag(firstDrag.id) { change ->
                            onDrag(change, change.positionChange())
                            change.consume()
                        }
                        if (completed) onDragEnd() else onDragCancel(discardDrawn = false)
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Grid stays in the parent's .drawBehind so it never enters
            // finalizedLayer — that keeps it out of the cached rendering, while
            // still painting on every frame.
            val vp = state.viewport
            val orderedElements = state.elements.sortedByZIndexIfNeeded()

            // Active id set: which elements does the current gesture mutate?
            // - PEN / shape modes: the just-inserted element (always elements.last())
            // - SELECT (Move/Resize/Rotate/LineEndpoint/LineBend): state.selectedIds
            // - Marquee / Pan / no drag: empty
            val activeIds: Set<String> = if (!dragInProgress) {
                emptySet()
            } else {
                when (state.effectiveMode) {
                    Mode.SELECT -> state.selectedIds
                        .mapNotNull { state.elements.topLevelAncestorId(it) }
                        .toSet()
                    Mode.PAN -> emptySet()
                    // The eraser removes elements from the static set on each
                    // tick. Surviving elements are unchanged, so leave activeIds
                    // empty and let staticRefsMatch handle the cache rebuild
                    // when the element list shrinks.
                    Mode.ERASER -> emptySet()
                    // A TEXT-mode tap is single-step: TapTextAt either edits an
                    // existing text or inserts an empty one, so there's no
                    // "drag-being-mutated" element to mark active. The editor
                    // dispatches the eventual UpdateText separately.
                    Mode.TEXT -> emptySet()
                    // The polygon is appended to as the gesture advances; mark
                    // only the in-progress element active.
                    Mode.POLYGON -> state.activePolygonId?.let { setOf(it) } ?: emptySet()
                    Mode.DIMENSION -> emptySet()
                    Mode.PEN, Mode.RECTANGLE, Mode.CIRCLE, Mode.TRIANGLE, Mode.ARROW, Mode.LINE -> {
                        val lastId = orderedElements.lastOrNull()?.id
                        if (lastId == null) emptySet() else setOf(lastId)
                    }
                }
            }

            // A hidden nested text must invalidate its top-level ancestor group,
            // because the cached layer contains the whole group's pixels.
            // Layer-hidden roots are treated the same way.
            val hiddenTopLevelIds = hiddenElementIds
                .map { hidden -> state.elements.topLevelAncestorId(hidden) ?: hidden }
                .toSet() + state.hiddenLayerTopLevelIds()

            // Freshness check on the cached layer. Walks orderedElements once,
            // comparing non-active and non-hidden entries against
            // lastRecordedStaticRefs by reference (allocation-free). Hidden
            // ids are skipped so a freshly-hidden element invalidates the
            // cache instead of replaying from a recording made before it was
            // hidden (otherwise the inline editor would ghost over the
            // still-cached text).
            val cacheFresh = lastRecordedVp == vp &&
                lastRecordedDimensionFormatter == dimensionFormatter &&
                staticRefsMatch(
                    orderedElements,
                    activeIds,
                    hiddenTopLevelIds,
                    lastRecordedStaticRefs,
                )

            if (!cacheFresh) {
                // Re-record at screen-space (transform baked in). This means
                // pan/zoom invalidates the cache — explicitly accepted trade-off:
                // the win is during active drawing, where the viewport is stable
                // but elements churn. Pan/zoom optimization is a follow-up.
                finalizedLayer.record {
                    withTransform({
                        translate(vp.offset.x, vp.offset.y)
                        scale(vp.scale, vp.scale, pivot = Offset.Zero)
                    }) {
                        orderedElements.forEach { el ->
                            if (el.id !in activeIds && el.id !in hiddenTopLevelIds) {
                                renderElement(
                                    el, pathCache, imageCache, textCache, textMeasurer, vp.scale,
                                    hiddenElementIds, dimensionFormatter,
                                )
                            }
                        }
                    }
                }
                lastRecordedVp = vp
                lastRecordedDimensionFormatter = dimensionFormatter
                lastRecordedStaticRefs = orderedElements
                    .filter { it.id !in activeIds && it.id !in hiddenTopLevelIds }
            }

            // Play the cached static layer. No transform — it was baked in at
            // record time and the layer replays in screen-space.
            drawLayer(finalizedLayer)

            // Draw the active element(s) + selection chrome live, through the
            // same world→screen transform.
            withTransform({
                translate(vp.offset.x, vp.offset.y)
                scale(vp.scale, vp.scale, pivot = Offset.Zero)
            }) {
                if (activeIds.isNotEmpty()) {
                    orderedElements.forEach { el ->
                        if (el.id in activeIds && el.id !in hiddenTopLevelIds) {
                            renderElement(
                                el, pathCache, imageCache, textCache, textMeasurer, vp.scale,
                                hiddenElementIds, dimensionFormatter,
                            )
                        }
                    }
                }
                if (alignmentGuides.isNotEmpty()) {
                    drawAlignmentGuides(
                        guides = alignmentGuides,
                        inverseScale = 1f / vp.scale,
                        accent = chromeMetrics.accent,
                        strokeWidthPx = chromeMetrics.strokeWidthPx,
                    )
                }
                if (directionGuides.isNotEmpty()) {
                    drawDirectionGuides(
                        guides = directionGuides,
                        inverseScale = 1f / vp.scale,
                        accent = chromeMetrics.accent,
                        strokeWidthPx = chromeMetrics.strokeWidthPx,
                    )
                }
                drawSelectionChrome(
                    state = state,
                    metrics = chromeMetrics,
                    rotationOffsetPx = rotationOffsetPx,
                    inverseScale = 1f / vp.scale,
                    hiddenElementIds = hiddenElementIds,
                    dimensionFormatter = dimensionFormatter,
                )
                if (state.effectiveMode == Mode.DIMENSION) {
                    dimensionDraft?.let { draft ->
                        drawDimensionElement(
                            element = Element.Dimension(
                                start = draft.start,
                                end = draft.end,
                                height = draft.height,
                                strokeColor = state.strokeColor,
                                strokeWidth = state.strokeWidth.coerceIn(1f, 3f),
                            ),
                            textCache = textCache,
                            textMeasurer = textMeasurer,
                            formatter = dimensionFormatter,
                        )
                    }
                }
                dimensionSnapMarker?.let { marker ->
                    val r = 5f / vp.scale
                    drawCircle(chromeMetrics.accent, r, marker, style = Stroke(1.5f / vp.scale))
                    drawCircle(chromeMetrics.accent, 1.5f / vp.scale, marker)
                }
                // Eraser cursor overlay: outline circle at the world-space
                // pointer with the configured eraser radius. Drawn inside the
                // world transform so the radius matches the actual hit area at
                // any zoom level. Skipped on touch (no hover events → null pos)
                // and outside ERASER mode.
                if (state.effectiveMode == Mode.ERASER) {
                    eraserPointerWorld?.let { center ->
                        val r = state.eraserSize
                        val ringColor = if (state.bgColor.luminance() < 0.5f) {
                            Color.White
                        } else {
                            Color.Black
                        }
                        drawCircle(
                            color = ringColor,
                            radius = r,
                            center = center,
                            style = Stroke(width = 1.5f / vp.scale),
                        )
                    }
                }
            }

            // Rotation angle readout, in screen space after the world
            // transform so the chip stays a constant size at any zoom.
            rotationReadout?.let { readout ->
                drawRotationReadout(
                    readout = readout,
                    viewport = vp,
                    textMeasurer = textMeasurer,
                    accent = chromeMetrics.accent,
                )
            }
            // Live resize dimension readout, same callout style/anchor.
            resizeReadout?.let { readout ->
                drawResizeReadout(
                    readout = readout,
                    viewport = vp,
                    textMeasurer = textMeasurer,
                    accent = chromeMetrics.accent,
                    widthLabel = resizeWidthLabel,
                    heightLabel = resizeHeightLabel,
                )
            }
            lineReadout?.let { readout ->
                drawLineReadout(
                    readout = readout,
                    viewport = vp,
                    textMeasurer = textMeasurer,
                    accent = chromeMetrics.accent,
                    lengthLabel = lineLengthLabel,
                )
            }

            // Reclaim PathCache + ImageBitmapCache + TextLayoutCache entries
            // for deleted elements. Cheap (HashMap key-retain over the live id
            // set); only worth doing when the live set actually shrank.
            if (pathCache.size() + imageCache.size() + textCache.size() > state.elements.size) {
                val liveIds = state.elements.mapTo(HashSet(state.elements.size)) { it.id }
                pathCache.retainOnly(liveIds)
                imageCache.retainOnly(liveIds)
                textCache.retainOnly(liveIds)
            }
        }
        overlay()
    }
}

/**
 * Render-only preview of a set of [Element]s. No gestures, no chrome, no grid.
 * Useful for replay scrubbing, thumbnails, and read-only embeds.
 *
 * Elements are drawn in [Element.zIndex] order, projected through [viewport]
 * the same way [DrawBox] does for its main canvas.
 */
@Composable
fun DrawingPreview(
    elements: List<Element>,
    bgColor: Color,
    modifier: Modifier = Modifier.fillMaxSize(),
    viewport: Viewport = Viewport(),
    dimensionFormatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
) {
    // Preview path threads a real TextMeasurer + cache + per-element image
    // cache so [Element.Text] and [Element.Image] render their actual content
    // instead of placeholders. The main [DrawBox] composable does the same;
    // duplicating here so headless / read-only consumers (replay screen,
    // roborazzi tests) get the same fidelity.
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val textCache = remember { TextLayoutCache() }
    val previewScope = rememberCoroutineScope()
    val imageCache = remember(previewScope) { ImageBitmapCache(previewScope) }
    Canvas(modifier = modifier) {
        drawRect(color = bgColor)
        withTransform({
            translate(viewport.offset.x, viewport.offset.y)
            scale(viewport.scale, viewport.scale, pivot = Offset.Zero)
        }) {
            elements
                .sortedBy { it.zIndex }
                .forEach {
                    renderElement(
                        element = it,
                        pathCache = null,
                        imageCache = imageCache,
                        textCache = textCache,
                        textMeasurer = textMeasurer,
                        viewportScale = viewport.scale,
                        dimensionFormatter = dimensionFormatter,
                    )
                }
        }
    }
}

private val GridLightOnDark = Color(0x40FFFFFF)  // ~25% white over dark bgs
private val GridDarkOnLight = Color(0x33000000)  // ~20% black over light bgs
private const val GRID_BASE_STEP_WORLD = 50f

/**
 * Pan distance per raw wheel unit. Vertical is damped because macOS reports
 * vertical and (normalized) horizontal wheel deltas at different scales; at
 * 0.275 one vertical notch moves about half as far as a horizontal one.
 */
private const val WHEEL_PAN_STEP_PX = 50f
private const val WHEEL_VERTICAL_PAN_DAMPING = 0.275f

private fun DrawScope.drawGrid(vp: Viewport, bgColor: Color) {
    val step = GRID_BASE_STEP_WORLD * vp.scale
    if (step < 6f) return // collapse to avoid moiré at extreme zoom-out
    // Auto-contrast: light grid on dark bg, dark grid on light bg.
    val color = if (bgColor.luminance() < 0.5f) GridLightOnDark else GridDarkOnLight
    val offX = vp.offset.x.mod(step)
    val offY = vp.offset.y.mod(step)
    var x = offX
    while (x < size.width) {
        drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        x += step
    }
    var y = offY
    while (y < size.height) {
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        y += step
    }
}

/**
 * Unit-clamped pressure multiplier for the current pointer sample.
 *
 * Returns `1.0` (no-signal default — uniform stroke) for every pointer type
 * except [PointerType.Stylus] and [PointerType.Eraser], the only inputs
 * with real pressure sensors. Mouse pressure isn't meaningful, and touch
 * pressure is unreliable: Android reports noisy area-based estimates, and
 * the W3C Pointer Events spec has browsers return the constant default
 * `0.5` when touch hardware has no pressure sensor. Trusting that would
 * silently halve every finger stroke on WASM/desktop (issue #98) and, when
 * the value jitters between samples, drop the renderer into the
 * variable-width path whose per-segment round caps bead visibly under an
 * alpha color (issue #97).
 *
 * For pen/stylus input the reading is clamped to `[0.2, 1.0]` so a
 * barely-touching pen still produces a visible stroke instead of a
 * zero-width segment. `0.0` / `NaN` from a stylus is treated as no-signal.
 */
private fun PointerInputChange.pressureMultiplier(): Float {
    if (type != PointerType.Stylus && type != PointerType.Eraser) return 1f
    val p = pressure
    if (p == 0f || p.isNaN()) return 1f
    return p.coerceIn(0.2f, 1f)
}

/** World rectangle currently covered by the canvas. */
private fun visibleWorldRect(viewport: Viewport, size: IntSize): Rect {
    val topLeft = viewport.screenToWorld(Offset.Zero)
    val bottomRight = viewport.screenToWorld(
        Offset(size.width.toFloat(), size.height.toFloat()),
    )
    return Rect(
        left = minOf(topLeft.x, bottomRight.x),
        top = minOf(topLeft.y, bottomRight.y),
        right = maxOf(topLeft.x, bottomRight.x),
        bottom = maxOf(topLeft.y, bottomRight.y),
    )
}

private fun modeShapeType(mode: Mode): ShapeType? = when (mode) {
    Mode.RECTANGLE -> ShapeType.RECTANGLE
    Mode.CIRCLE -> ShapeType.CIRCLE
    Mode.TRIANGLE -> ShapeType.TRIANGLE
    Mode.ARROW -> ShapeType.ARROW
    Mode.LINE -> ShapeType.LINE
    Mode.PEN, Mode.SELECT, Mode.PAN, Mode.ERASER, Mode.TEXT, Mode.POLYGON, Mode.DIMENSION -> null
}

/**
 * Longest axis of the element's world bounds in screen pixels. Used to reject
 * shapes a gesture never really drew: a click or a jittery drag leaves a
 * near-zero-size element that is invisible on the canvas but still hit-testable
 * and selectable. A line's AABB is fine here — one axis may be zero, but a line
 * worth keeping always has a long other axis.
 */
private fun Element.drawnSpanPx(viewportScale: Float): Float {
    val bounds = bounds()
    return maxOf(bounds.width, bounds.height) * viewportScale
}

/**
 * Modes whose drag seeds a new element (freehand stroke, shape, or eraser pass).
 * These start with zero touch-slop, so the gesture begins on the first movement
 * at the exact finger-down point rather than after the ~8dp system slop.
 */
private fun Mode.isDrawingMode(): Boolean =
    this == Mode.PEN || this == Mode.POLYGON || this == Mode.ERASER ||
        this == Mode.DIMENSION || modeShapeType(this) != null

/** How a single-pointer drawing drag ended. */
private enum class SinglePointerDragResult { Completed, Cancelled, MultiTouch }

/**
 * `awaitFirstDown(requireUnconsumed = false)`, but on macOS a Ctrl+click is
 * delivered as a secondary mouse button and Compose's desktop guard ignores
 * non-primary mouse presses. When [allowCtrlClick] is set, a Ctrl+secondary
 * press is treated as a primary down so SELECT-mode Ctrl/Cmd-drag gestures
 * (such as resizing with grid snapping) still start.
 */
private suspend fun AwaitPointerEventScope.awaitFirstDownOrMacCtrlClick(
    allowCtrlClick: Boolean,
): PointerInputChange {
    while (true) {
        val event = awaitPointerEvent()
        val mouseOnly = event.changes.all { it.type == PointerType.Mouse }
        val ctrlClick = allowCtrlClick &&
            event.buttons.isSecondaryPressed &&
            event.keyboardModifiers.isCtrlPressed
        if (mouseOnly && !event.buttons.isPrimaryPressed && !ctrlClick) continue
        val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
            ?: continue
        return down
    }
}

/**
 * Zero-touch-slop variant of `awaitDragOrCancellation` that returns null as
 * soon as any other pointer is pressed. A second finger means the gesture
 * belongs to the multi-touch pan/zoom handler, not to drawing.
 *
 * Unlike `drag()`, this never retargets to another pointer when the tracked
 * one lifts: with two fingers down that case is a multi-touch gesture.
 */
private suspend fun AwaitPointerEventScope.awaitSinglePointerDragOrCancellation(
    pointerId: PointerId,
): PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.any { it.pressed && it.id != pointerId }) return null
        val change = event.changes.firstOrNull { it.id == pointerId } ?: return null
        if (change.changedToUpIgnoreConsumed()) return change
        if (change.positionChangedIgnoreConsumed()) {
            return if (change.isConsumed) null else change
        }
    }
}

/**
 * Drag loop for drawing modes that mirrors `drag()` but aborts with
 * [SinglePointerDragResult.MultiTouch] the moment a second pointer is pressed
 * (including when the tracked pointer lifts while another is down).
 */
private suspend fun AwaitPointerEventScope.dragSinglePointer(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): SinglePointerDragResult {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.any { it.pressed && it.id != pointerId }) {
            return SinglePointerDragResult.MultiTouch
        }
        val change = event.changes.firstOrNull { it.id == pointerId }
            ?: return SinglePointerDragResult.Cancelled
        if (change.changedToUpIgnoreConsumed()) return SinglePointerDragResult.Completed
        if (!change.positionChangedIgnoreConsumed()) continue
        if (change.isConsumed) return SinglePointerDragResult.Cancelled
        onDrag(change)
        change.consume()
    }
}

// ==================== Selection gesture support ====================

/**
 * Active interaction inferred from a drag-start. SELECT-mode drags resolve to
 * one of [Move] / [SelectAndMove] / [Resize] / [Rotate] / [LineEndpoint] /
 * [LineBend] / [Marquee]; PAN-mode drags resolve to [Pan]. Stored coordinates
 * are all in world space.
 */
private sealed class SelectionInteraction {
    data object Move : SelectionInteraction()
    /** Pointer landed on an unselected element; [targetId] is the element that
     * will be selected and moved. Carrying it lets the drag start capture the
     * moving AABB before the asynchronous state update lands. */
    data class SelectAndMove(val targetId: String) : SelectionInteraction()
    data object Pan : SelectionInteraction()
    data class Resize(
        val elementId: String,
        val handle: ResizeHandle,
        val originalElement: Element,
    ) : SelectionInteraction()
    data class Rotate(
        val elementId: String,
        val center: Offset,
        val initialAngle: Float,
        val originalRotation: Float,
    ) : SelectionInteraction()
    /** Dragging the start or end endpoint of a [ShapeType.LINE]/[ShapeType.ARROW]. */
    data class LineEndpoint(
        val elementId: String,
        val isStart: Boolean,
    ) : SelectionInteraction()
    /** Dragging the bend handle (curve midpoint) of a [ShapeType.LINE]/[ShapeType.ARROW]. */
    data class LineBend(
        val elementId: String,
    ) : SelectionInteraction()
    data class Marquee(val anchor: Offset) : SelectionInteraction()
    /** Dragging a dimension handle or its painted body. */
    data class DimensionHandle(
        val elementId: String,
        val grip: DimensionGrip,
        val original: Element.Dimension,
        val downLocal: Offset,
        val pivotLocal: Offset,
        val originalAngle: Float,
        val initialPointerAngle: Float,
    ) : SelectionInteraction()
}

private enum class DimensionGrip { StartAnchor, EndAnchor, Height, Caption, Rotate, Body }

private data class DimensionDraft(
    val start: Offset,
    val end: Offset,
    val height: Float,
)

private fun ShapeType.isLineLike(): Boolean = this == ShapeType.LINE || this == ShapeType.ARROW

private fun classifySelection(
    state: State,
    pointerWorld: Offset,
    handleHitWorld: Float,
    rotationOffsetWorld: Float,
    pickToleranceWorld: Float,
    paddingWorld: Float,
    dimensionFormatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): SelectionInteraction {
    // Single-selection: check shape-specific handles first.
    if (state.selectedIds.size == 1) {
        val element = state.elements.findElementById(state.selectedIds.first())
        if (element != null) {
            // Handles live in the selected element's parent frame; ancestor
            // group rotations must be undone before hit testing.
            val pointerLocal = state.elements
                .pointerInElementParentFrame(element.id, pointerWorld)
            if (element is Element.Dimension) {
                val g = element.layout(dimensionFormatter, rotationOffsetWorld)
                fun handle(grip: DimensionGrip, at: Offset) = SelectionInteraction.DimensionHandle(
                    elementId = element.id,
                    grip = grip,
                    original = element,
                    downLocal = pointerLocal,
                    pivotLocal = g.bounds.center,
                    originalAngle = element.dimensionAngle(),
                    initialPointerAngle = angleFromCenter(g.bounds.center, pointerLocal),
                )
                if (distance(pointerLocal, g.rotationHandle) <= handleHitWorld) {
                    return handle(DimensionGrip.Rotate, g.rotationHandle)
                }
                if (distance(pointerLocal, g.start) <= handleHitWorld) {
                    return handle(DimensionGrip.StartAnchor, g.start)
                }
                if (distance(pointerLocal, g.end) <= handleHitWorld) {
                    return handle(DimensionGrip.EndAnchor, g.end)
                }
                if (distance(pointerLocal, g.heightHandle) <= handleHitWorld) {
                    return handle(DimensionGrip.Height, g.heightHandle)
                }
                if (distance(pointerLocal, g.captionHandle) <= handleHitWorld) {
                    return handle(DimensionGrip.Caption, g.captionHandle)
                }
                if (element.hitTestDimension(pointerLocal, pickToleranceWorld, dimensionFormatter)) {
                    return handle(DimensionGrip.Body, pointerLocal)
                }
            }
            // LINE / ARROW use a 3-dot chrome: start, end, bend midpoint.
            if (element is Element.Shape && element.shapeType.isLineLike() &&
                element.points.size >= 2
            ) {
                val start = element.points[0]
                val end = element.points.last()
                if (distance(pointerLocal, start) <= handleHitWorld) {
                    return SelectionInteraction.LineEndpoint(element.id, isStart = true)
                }
                if (distance(pointerLocal, end) <= handleHitWorld) {
                    return SelectionInteraction.LineEndpoint(element.id, isStart = false)
                }
                if (distance(pointerLocal, element.bezierMidpoint()) <= handleHitWorld) {
                    return SelectionInteraction.LineBend(element.id)
                }
                // Fall through: drag on the line body = move existing selection.
            } else {
                // Inflate by the chrome padding so the grab targets line up with
                // the drawn box, which floats [paddingWorld] off the tight bounds.
                val tight = element.bounds()
                val b = Rect(
                    left = tight.left - paddingWorld,
                    top = tight.top - paddingWorld,
                    right = tight.right + paddingWorld,
                    bottom = tight.bottom + paddingWorld,
                )
                val rotHandle = rotationHandleWorld(b, element.rotation, rotationOffsetWorld)
                if (distance(pointerLocal, rotHandle) <= handleHitWorld) {
                    return SelectionInteraction.Rotate(
                        elementId = element.id,
                        center = b.center,
                        initialAngle = angleFromCenter(b.center, pointerLocal),
                        originalRotation = element.rotation,
                    )
                }
                for ((h, p) in resizeHandlesWorld(b, element.rotation)) {
                    if (distance(pointerLocal, p) <= handleHitWorld) {
                        return SelectionInteraction.Resize(
                            elementId = element.id,
                            handle = h,
                            originalElement = element,
                        )
                    }
                }
            }
        }
    }
    // Drag inside already-selected → move existing selection. Resolve the hit
    // path so nested (entered-group) selections work. Hidden/locked layers are
    // not hit-testable.
    val hittable = state.hittableElements()
    val hitPath = hittable.resolveHitPath(pointerWorld, pickToleranceWorld)
    if (hitPath.any { it.id in state.selectedIds }) {
        return SelectionInteraction.Move
    }
    // Drag on unselected element → select-then-move.
    val any = hittable.resolveTap(
        state.groupPath,
        pointerWorld,
        pickToleranceWorld,
    ).target
    if (any is Element.Dimension) {
        val g = any.layout(dimensionFormatter, rotationOffsetWorld)
        val local = state.elements.pointerInElementParentFrame(any.id, pointerWorld)
        return SelectionInteraction.DimensionHandle(
            elementId = any.id,
            grip = DimensionGrip.Body,
            original = any,
            downLocal = local,
            pivotLocal = g.bounds.center,
            originalAngle = any.dimensionAngle(),
            initialPointerAngle = angleFromCenter(g.bounds.center, local),
        )
    }
    if (any != null) return SelectionInteraction.SelectAndMove(any.id)
    // Empty space → marquee.
    return SelectionInteraction.Marquee(pointerWorld)
}

/**
 * Outward direction (components in {-1, 0, 1}) a handle sits relative to the
 * tight bounds. Multiplied by the chrome padding, this is how far the drawn
 * handle floats off the true edge — subtract it from the resize pointer so a
 * padded handle still maps back to the element's real edge instead of jumping.
 */
private fun ResizeHandle.outwardDir(): Offset = when (this) {
    ResizeHandle.TopLeft -> Offset(-1f, -1f)
    ResizeHandle.Top -> Offset(0f, -1f)
    ResizeHandle.TopRight -> Offset(1f, -1f)
    ResizeHandle.Right -> Offset(1f, 0f)
    ResizeHandle.BottomRight -> Offset(1f, 1f)
    ResizeHandle.Bottom -> Offset(0f, 1f)
    ResizeHandle.BottomLeft -> Offset(-1f, 1f)
    ResizeHandle.Left -> Offset(-1f, 0f)
}

/** Corners resize both axes at once; edge midpoints resize a single axis. */
private fun ResizeHandle.isCorner(): Boolean = when (this) {
    ResizeHandle.TopLeft, ResizeHandle.TopRight,
    ResizeHandle.BottomRight, ResizeHandle.BottomLeft,
    -> true
    else -> false
}

private fun resizeHandlesLocal(bounds: Rect): List<Pair<ResizeHandle, Offset>> = listOf(
    ResizeHandle.TopLeft to Offset(bounds.left, bounds.top),
    ResizeHandle.Top to Offset(bounds.center.x, bounds.top),
    ResizeHandle.TopRight to Offset(bounds.right, bounds.top),
    ResizeHandle.Right to Offset(bounds.right, bounds.center.y),
    ResizeHandle.BottomRight to Offset(bounds.right, bounds.bottom),
    ResizeHandle.Bottom to Offset(bounds.center.x, bounds.bottom),
    ResizeHandle.BottomLeft to Offset(bounds.left, bounds.bottom),
    ResizeHandle.Left to Offset(bounds.left, bounds.center.y),
)

private fun resizeHandlesWorld(
    bounds: Rect,
    rotation: Float,
): List<Pair<ResizeHandle, Offset>> {
    val local = resizeHandlesLocal(bounds)
    return if (rotation == 0f) local
    else local.map { (h, p) -> h to rotateAround(p, bounds.center, rotation) }
}

private fun rotationHandleLocal(bounds: Rect, offsetPx: Float): Offset =
    Offset(bounds.center.x, bounds.top - offsetPx)

private fun rotationHandleWorld(
    bounds: Rect,
    rotation: Float,
    offsetPx: Float,
): Offset {
    val local = rotationHandleLocal(bounds, offsetPx)
    return if (rotation == 0f) local else rotateAround(local, bounds.center, rotation)
}

// ==================== Selection chrome rendering ====================

/**
 * Visual configuration for the selection chrome — the accent-colored box and
 * handles DrawBox paints around selected elements. All sizes are in [Dp] and
 * stay a constant on-screen size regardless of zoom.
 *
 * @property padding Gap between an element's tight bounds and the drawn
 *   selection box. Increase for more breathing room around the element,
 *   decrease to hug it tightly.
 * @property handleSize Diameter of the round resize / rotation handles.
 * @property cornerRadius Corner radius of the selection box's rounded edges.
 * @property strokeWidth Line thickness of the box and handle outlines.
 * @property accent Accent color of the box, handles, and marquee.
 */
data class SelectionChromeStyle(
    val padding: Dp = 6.dp,
    val handleSize: Dp = 11.dp,
    val cornerRadius: Dp = 8.dp,
    val strokeWidth: Dp = 1.5.dp,
    val accent: Color = Color(0xFF2196F3),
) {
    companion object {
        val Default = SelectionChromeStyle()
    }
}

/** Screen-space (px) resolution of a [SelectionChromeStyle], scaled per-frame. */
private class SelectionChromeMetrics(
    val handleSizePx: Float,
    val paddingPx: Float,
    val cornerRadiusPx: Float,
    val strokeWidthPx: Float,
    val accent: Color,
)

/** Edge-midpoint handles are drawn slightly smaller than corner handles. */
private const val EDGE_HANDLE_RADIUS_FACTOR = 0.8f

/**
 * Smallest tight element dimension (world units) at which two adjacent corner
 * handles on the selection box touch each other. Each corner handle's outer
 * extent is half its diameter plus half the outline stroke; the box sits
 * [paddingPx] outside the tight bounds on both sides. Clamped to at least one
 * world unit (the model's own minimum).
 */
private fun SelectionChromeMetrics.minResizeDimensionWorld(viewportScale: Float): Float {
    if (viewportScale <= 0f) return 1f
    val cornerOuterRadius = handleSizePx * 0.5f + strokeWidthPx * 0.5f
    val minScreenPx = 2f * cornerOuterRadius - 2f * paddingPx
    return maxOf(1f, minScreenPx / viewportScale)
}

/**
 * State of the live rotation readout: where the gesture's starting bounding
 * box sat in world space and the element's current absolute rotation.
 */
private data class RotationReadout(
    val anchorWorld: Offset,
    val degrees: Float,
)

/**
 * State of the live resize readout: where the gesture's starting bounding box
 * sat in world space, which handle is being dragged, and the current size.
 */
private data class ResizeReadout(
    val anchorWorld: Offset,
    val handle: ResizeHandle,
    val width: Float,
    val height: Float,
    /** Persisted aspect lock: side handles also change the other dimension. */
    val aspectLocked: Boolean = false,
)

private data class LineReadout(
    val anchorWorld: Offset,
    val length: Float,
    val angleDegrees: Float,
)

private val GestureReadoutTextStyle = TextStyle(
    color = Color.White,
    fontSize = 18.sp,
    fontWeight = FontWeight.Bold,
)

/**
 * Draw the angle readout above the top-left corner of the rotation gesture's
 * starting bounding box. White bold text with an accent-colored outline, so
 * it stays legible over any drawing or background without a chip. Lives in
 * screen space so its size is independent of the viewport zoom. Read-only: it
 * only reflects the in-flight rotation.
 */
private fun DrawScope.drawRotationReadout(
    readout: RotationReadout,
    viewport: Viewport,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    accent: Color,
) {
    drawGestureReadout(
        text = "${rotationDegreesForDisplay(readout.degrees)}°",
        anchorWorld = readout.anchorWorld,
        viewport = viewport,
        textMeasurer = textMeasurer,
        accent = accent,
    )
}

/**
 * Draw the live resize readout: the changed dimension for an edge handle, or
 * both dimensions on one line for a corner (proportional) handle.
 */
private fun DrawScope.drawResizeReadout(
    readout: ResizeReadout,
    viewport: Viewport,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    accent: Color,
    widthLabel: String,
    heightLabel: String,
) {
    val both = readout.handle.isCorner() || readout.aspectLocked
    val text = resizeReadoutText(
        width = readout.width,
        height = readout.height,
        showsWidth = both ||
            readout.handle == ResizeHandle.Left ||
            readout.handle == ResizeHandle.Right,
        showsHeight = both ||
            readout.handle == ResizeHandle.Top ||
            readout.handle == ResizeHandle.Bottom,
        widthLabel = widthLabel,
        heightLabel = heightLabel,
    )
    if (text.isEmpty()) return
    drawGestureReadout(
        text = text,
        anchorWorld = readout.anchorWorld,
        viewport = viewport,
        textMeasurer = textMeasurer,
        accent = accent,
    )
}

/** Live length and angle callout while dragging a line or arrow endpoint. */
private fun DrawScope.drawLineReadout(
    readout: LineReadout,
    viewport: Viewport,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    accent: Color,
    lengthLabel: String,
) {
    val text = "$lengthLabel ${formatResizeReadoutValue(readout.length)}, " +
        "${rotationDegreesForDisplay(readout.angleDegrees)}°"
    drawGestureReadout(
        text = text,
        anchorWorld = readout.anchorWorld,
        viewport = viewport,
        textMeasurer = textMeasurer,
        accent = accent,
    )
}

/** Formats the live resize readout text from the current dimensions. */
internal fun resizeReadoutText(
    width: Float,
    height: Float,
    showsWidth: Boolean,
    showsHeight: Boolean,
    widthLabel: String,
    heightLabel: String,
): String {
    val parts = buildList {
        if (showsWidth) add("$widthLabel ${formatResizeReadoutValue(width)}")
        if (showsHeight) add("$heightLabel ${formatResizeReadoutValue(height)}")
    }
    return parts.joinToString(", ")
}

/** Rounds a dimension to one decimal for the readout, dropping `.0`. */
private fun formatResizeReadoutValue(value: Float): String {
    if (!value.isFinite()) return "0"
    if (abs(value) > 10_000_000f) return value.toString()
    val tenths = (value * 10f).roundToInt()
    val whole = tenths / 10
    val fraction = abs(tenths % 10)
    return if (fraction == 0) whole.toString() else "$whole.$fraction"
}

/**
 * Shared callout drawing: white bold text with an accent outline above the
 * anchored world point, in screen space so its size is zoom-independent.
 */
private fun DrawScope.drawGestureReadout(
    text: String,
    anchorWorld: Offset,
    viewport: Viewport,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    accent: Color,
) {
    val layout = textMeasurer.measure(
        text = text,
        style = GestureReadoutTextStyle,
    )
    val gap = 6.dp.toPx()
    val strokeWidth = 3.dp.toPx()
    val corner = viewport.worldToScreen(anchorWorld)
    val topLeft = Offset(corner.x, corner.y - gap - layout.size.height)
    drawText(
        textLayoutResult = layout,
        color = accent,
        topLeft = topLeft,
        drawStyle = Stroke(width = strokeWidth, join = StrokeJoin.Round),
    )
    drawText(
        textLayoutResult = layout,
        color = Color.White,
        topLeft = topLeft,
    )
}


private fun DrawScope.drawSelectionChrome(
    state: State,
    metrics: SelectionChromeMetrics,
    rotationOffsetPx: Float,
    inverseScale: Float,
    hiddenElementIds: Set<String> = emptySet(),
    dimensionFormatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
) {
    val rotationOffsetWorld = rotationOffsetPx * inverseScale

    fun drawElementChrome(element: Element) {
        if (element is Element.Dimension && state.selectedIds.size == 1) {
            drawDimensionSelectionChrome(element, metrics, inverseScale, rotationOffsetWorld, dimensionFormatter)
            return
        }
        // LINE / ARROW get a minimal 3-dot chrome: start, end, and bend midpoint.
        if (element is Element.Shape && element.shapeType.isLineLike() &&
            element.points.size >= 2
        ) {
            drawLineSelectionChrome(element, metrics, inverseScale)
            return
        }
        val b = element.bounds()
        if (element.rotation == 0f) {
            drawSelectionForElement(b, metrics, rotationOffsetWorld, inverseScale)
        } else {
            withTransform({ rotate(element.rotation, pivot = b.center) }) {
                drawSelectionForElement(b, metrics, rotationOffsetWorld, inverseScale)
            }
        }
    }

    // Ancestor groups of the current selection: drawn as thin dotted scope
    // outlines so a child selected inside a group still shows its containing
    // group (including nested groups).
    val scopeGroupIds = buildSet {
        state.selectedIds.forEach { id ->
            state.elements.pathToElement(id)
                ?.dropLast(1)
                ?.forEach { ancestor ->
                    if (ancestor is Element.Group) add(ancestor.id)
                }
        }
    }

    fun drawScopeOutline(group: Element.Group) {
        val b = group.bounds()
        val pad = metrics.paddingPx * inverseScale
        val box = Rect(
            left = b.left - pad,
            top = b.top - pad,
            right = b.right + pad,
            bottom = b.bottom + pad,
        )
        val strokeWidth = metrics.strokeWidthPx * 0.65f * inverseScale
        val dash = floatArrayOf(2f * inverseScale, 3f * inverseScale)
        val corner = CornerRadius(
            metrics.cornerRadiusPx * inverseScale,
            metrics.cornerRadiusPx * inverseScale,
        )
        fun drawOutline() {
            drawRoundRect(
                color = metrics.accent.copy(alpha = 0.55f),
                topLeft = box.topLeft,
                size = Size(box.width, box.height),
                cornerRadius = corner,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(dash),
                ),
            )
        }
        if (group.rotation == 0f) {
            drawOutline()
        } else {
            withTransform({ rotate(group.rotation, pivot = b.center) }) {
                drawOutline()
            }
        }
    }

    fun visit(element: Element) {
        if (element is Element.Group) {
            if (element.id in state.selectedIds && element.id !in hiddenElementIds) {
                // A selected group gets one aggregate box; its children are not
                // individually selected.
                drawElementChrome(element)
                return
            }
            if (element.containsAnyId(state.selectedIds)) {
                if (element.id in scopeGroupIds) drawScopeOutline(element)
                if (element.rotation == 0f) {
                    element.children.forEach(::visit)
                } else {
                    withTransform({ rotate(element.rotation, pivot = element.bounds().center) }) {
                        element.children.forEach(::visit)
                    }
                }
            }
        } else if (element.id in state.selectedIds && element.id !in hiddenElementIds) {
            drawElementChrome(element)
        }
    }

    state.elements.forEach(::visit)
    state.marqueeRect?.let { rect ->
        val r = Rect(
            left = minOf(rect.left, rect.right),
            top = minOf(rect.top, rect.bottom),
            right = maxOf(rect.left, rect.right),
            bottom = maxOf(rect.top, rect.bottom),
        )
        val cornerWorld = metrics.cornerRadiusPx * inverseScale
        drawRoundRect(
            color = metrics.accent.copy(alpha = 0.13f),
            topLeft = r.topLeft,
            size = Size(r.width, r.height),
            cornerRadius = CornerRadius(cornerWorld, cornerWorld),
        )
        drawRoundRect(
            color = metrics.accent,
            topLeft = r.topLeft,
            size = Size(r.width, r.height),
            cornerRadius = CornerRadius(cornerWorld, cornerWorld),
            style = Stroke(
                width = metrics.strokeWidthPx * inverseScale,
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(8f * inverseScale, 6f * inverseScale),
                ),
            ),
        )
    }
}

private fun DrawScope.drawLineSelectionChrome(
    shape: Element.Shape,
    metrics: SelectionChromeMetrics,
    inverseScale: Float,
) {
    val start = shape.points[0]
    val end = shape.points.last()
    val mid = shape.bezierMidpoint()
    val dotRadius = metrics.handleSizePx * 0.5f * inverseScale
    listOf(start, end, mid).forEach { p ->
        drawSquareHandle(p, dotRadius, metrics.strokeWidthPx * inverseScale, metrics.accent)
    }
}

private fun DrawScope.drawDimensionSelectionChrome(
    dimension: Element.Dimension,
    metrics: SelectionChromeMetrics,
    inverseScale: Float,
    rotationOffsetWorld: Float,
    formatter: DimensionLabelFormatter,
) {
    val g = dimension.layout(formatter, rotationOffset = rotationOffsetWorld)
    val dotRadius = metrics.handleSizePx * 0.5f * inverseScale
    val strokeWorld = metrics.strokeWidthPx * inverseScale
    drawLine(
        color = metrics.accent.copy(alpha = 0.75f),
        start = g.defaultCaptionCenter + g.outward * (g.lineHeight * 0.5f),
        end = g.rotationHandle,
        strokeWidth = strokeWorld,
        cap = StrokeCap.Round,
    )
    listOf(
        g.start,
        g.end,
        g.heightHandle,
        g.captionHandle,
        g.rotationHandle,
    ).forEach { p ->
        drawSquareHandle(p, dotRadius, strokeWorld, metrics.accent)
    }
}

private fun DrawScope.drawAlignmentGuides(
    guides: List<AlignmentGuide>,
    inverseScale: Float,
    accent: Color,
    strokeWidthPx: Float,
) {
    if (guides.isEmpty()) return
    val dash = PathEffect.dashPathEffect(
        floatArrayOf(4f * inverseScale, 4f * inverseScale),
    )
    val strokeWidth = strokeWidthPx * inverseScale
    guides.forEach { guide ->
        if (guide.end - guide.start <= 0f) return@forEach
        val start: Offset
        val end: Offset
        when (guide.orientation) {
            AlignmentGuideOrientation.Vertical -> {
                start = Offset(guide.position, guide.start)
                end = Offset(guide.position, guide.end)
            }
            AlignmentGuideOrientation.Horizontal -> {
                start = Offset(guide.start, guide.position)
                end = Offset(guide.end, guide.position)
            }
        }
        drawLine(
            color = accent.copy(alpha = 0.9f),
            start = start,
            end = end,
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
            pathEffect = dash,
        )
    }
}

private fun DrawScope.drawDirectionGuides(
    guides: List<io.ak1.drawbox.domain.model.DirectionalGuide>,
    inverseScale: Float,
    accent: Color,
    strokeWidthPx: Float,
) {
    if (guides.isEmpty()) return
    val dash = PathEffect.dashPathEffect(
        floatArrayOf(4f * inverseScale, 4f * inverseScale),
    )
    val strokeWidth = strokeWidthPx * inverseScale
    guides.forEach { guide ->
        if ((guide.end - guide.start).getDistance() <= 0.01f) return@forEach
        drawLine(
            color = accent.copy(alpha = 0.9f),
            start = guide.start,
            end = guide.end,
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
            pathEffect = dash,
        )
    }
}

private fun DrawScope.drawSelectionForElement(
    bounds: Rect,
    metrics: SelectionChromeMetrics,
    rotationOffsetWorld: Float,
    inverseScale: Float,
) {
    // Inflate the tight bounds by the configured padding so the box floats a
    // constant on-screen gap off the element rather than hugging it.
    val pad = metrics.paddingPx * inverseScale
    val box = Rect(
        left = bounds.left - pad,
        top = bounds.top - pad,
        right = bounds.right + pad,
        bottom = bounds.bottom + pad,
    )
    val strokeWorld = metrics.strokeWidthPx * inverseScale
    val cornerWorld = metrics.cornerRadiusPx * inverseScale
    val handleRadius = metrics.handleSizePx * 0.5f * inverseScale
    val edgeRadius = handleRadius * EDGE_HANDLE_RADIUS_FACTOR
    val rotHandle = rotationHandleLocal(box, rotationOffsetWorld)
    // Edge-midpoint handles disappear once they would touch a corner handle on
    // the same side, leaving only the corner handles on a very small element.
    val midpointTouchDistance =
        handleRadius + edgeRadius + strokeWorld
    val hideHorizontalMidpoints = box.width * 0.5f <= midpointTouchDistance
    val hideVerticalMidpoints = box.height * 0.5f <= midpointTouchDistance

    // Every handle as (center, radius): full-size rounded squares on the corners
    // (both-axis resize), slightly smaller on the edge midpoints (single-axis),
    // plus the rotation handle floated above the box.
    val handles = buildList {
        add(rotHandle to handleRadius)
        resizeHandlesLocal(box).forEach { (handle, p) ->
            val hiddenMidpoint = when (handle) {
                ResizeHandle.Top, ResizeHandle.Bottom -> hideHorizontalMidpoints
                ResizeHandle.Left, ResizeHandle.Right -> hideVerticalMidpoints
                else -> false
            }
            if (!hiddenMidpoint) {
                add(p to if (handle.isCorner()) handleRadius else edgeRadius)
            }
        }
    }

    // Mask out the handle squares so the box outline and rotation connector are
    // never drawn inside a hollow handle. EvenOdd turns the inner rects into holes.
    val mask = Path().apply {
        addRect(
            Rect(
                left = box.left - handleRadius,
                top = rotHandle.y - handleRadius,
                right = box.right + handleRadius,
                bottom = box.bottom + handleRadius,
            ),
        )
        handles.forEach { (c, r) ->
            addRoundRect(
                RoundRect(
                    rect = Rect(c.x - r, c.y - r, c.x + r, c.y + r),
                    cornerRadius = CornerRadius(r * 0.35f, r * 0.35f),
                ),
            )
        }
        fillType = PathFillType.EvenOdd
    }
    clipPath(mask) {
        // Rounded bounding box.
        drawRoundRect(
            color = metrics.accent,
            topLeft = box.topLeft,
            size = Size(box.width, box.height),
            cornerRadius = CornerRadius(cornerWorld, cornerWorld),
            style = Stroke(width = strokeWorld),
        )
        // Rotation connector: short line from the box up to the rotation handle.
        drawLine(
            color = metrics.accent,
            start = Offset(box.center.x, box.top),
            end = rotHandle,
            strokeWidth = strokeWorld,
        )
    }
    // Handles drawn on top, unclipped, so their outlines stay whole.
    handles.forEach { (c, r) -> drawSquareHandle(c, r, strokeWorld, metrics.accent) }
}

/**
 * A single handle: a hollow rounded-corner square outlined in the accent color.
 * Used for every grip — corners, edge midpoints, the rotation handle, and
 * line/arrow dots — for one consistent look. Corners are rounded to harmonize
 * with the selection box; no fill, so the element beneath shows through.
 */
private fun DrawScope.drawSquareHandle(
    center: Offset,
    radius: Float,
    strokeWidth: Float,
    accent: Color,
) {
    val topLeft = Offset(center.x - radius, center.y - radius)
    val size = Size(radius * 2f, radius * 2f)
    val corner = CornerRadius(radius * 0.35f, radius * 0.35f)
    drawRoundRect(
        color = accent,
        topLeft = topLeft,
        size = size,
        cornerRadius = corner,
        style = Stroke(strokeWidth),
    )
}

/**
 * Build a [ShaderBrush] that tiles the pattern's painter across the canvas via a
 * GPU-cached [ImageShader] with [TileMode.Repeated]. The painter is rasterized
 * to an [ImageBitmap] at its intrinsic size (64dp square fallback), with the
 * optional [BackgroundPattern.tint] baked in as a SrcIn color filter. Built once
 * per pattern change and reused across recompositions, so per-frame work in
 * `.drawBehind` reduces to a single [androidx.compose.ui.graphics.drawscope.DrawScope.drawRect] call.
 */
private fun BackgroundPattern.toTiledBrush(
    density: Density,
    layoutDirection: LayoutDirection,
): ShaderBrush {
    val intrinsic = painter.intrinsicSize
    val tileSize = if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
        IntSize(
            intrinsic.width.toInt().coerceAtLeast(1),
            intrinsic.height.toInt().coerceAtLeast(1),
        )
    } else {
        val fallback = with(density) { 64.dp.toPx().toInt() }.coerceAtLeast(1)
        IntSize(fallback, fallback)
    }
    val bitmap = painter.rasterize(tileSize, density, layoutDirection, tint)
    return ShaderBrush(
        ImageShader(bitmap, TileMode.Repeated, TileMode.Repeated),
    )
}

/**
 * Render the painter into a freshly allocated [ImageBitmap] sized to [tileSize],
 * applying an optional SrcIn [tint]. Used to bake a tileable bitmap for shader-based
 * background tiling.
 */
private fun Painter.rasterize(
    tileSize: IntSize,
    density: Density,
    layoutDirection: LayoutDirection,
    tint: Color?,
): ImageBitmap {
    val bitmap = ImageBitmap(tileSize.width, tileSize.height)
    val canvas = Canvas(bitmap)
    val sizeF = Size(tileSize.width.toFloat(), tileSize.height.toFloat())
    val filter = tint?.let { ColorFilter.tint(it, BlendMode.SrcIn) }
    CanvasDrawScope().draw(
        density = density,
        layoutDirection = layoutDirection,
        canvas = canvas,
        size = sizeF,
    ) {
        with(this@rasterize) { draw(size = sizeF, colorFilter = filter) }
    }
    return bitmap
}

/**
 * Render an element on the canvas based on its type.
 *
 * Dispatches to specific rendering functions:
 * - [Element.Path]: Draws as a continuous stroke using [DrawScope.drawPath]
 * - [Element.Shape]: Delegates to [drawShape] for type-specific rendering
 *
 * @param element The element to render
 *
 * @see drawShape for shape-specific rendering
 */
internal fun DrawScope.renderElement(
    element: Element,
    pathCache: PathCache? = null,
    imageCache: ImageBitmapCache? = null,
    textCache: TextLayoutCache? = null,
    textMeasurer: androidx.compose.ui.text.TextMeasurer? = null,
    viewportScale: Float = 1f,
    hiddenElementIds: Set<String> = emptySet(),
    dimensionFormatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
) {
    if (element.rotation == 0f) {
        renderElementContent(
            element, pathCache, imageCache, textCache, textMeasurer, viewportScale,
            hiddenElementIds, dimensionFormatter,
        )
    } else {
        withTransform({ rotate(element.rotation, pivot = element.bounds().center) }) {
            renderElementContent(
                element, pathCache, imageCache, textCache, textMeasurer, viewportScale,
                hiddenElementIds, dimensionFormatter,
            )
        }
    }
}

private fun DrawScope.renderElementContent(
    element: Element,
    pathCache: PathCache?,
    imageCache: ImageBitmapCache?,
    textCache: TextLayoutCache?,
    textMeasurer: androidx.compose.ui.text.TextMeasurer?,
    viewportScale: Float,
    hiddenElementIds: Set<String> = emptySet(),
    dimensionFormatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
) {
    when (element) {
        is Element.Path -> {
            val samples = element.samples
            // Uniform-width fast path when every sample carries the same width
            // (mouse / capacitive touch / programmatic insertion). One drawPath
            // call with cached geometry — keeps the existing perf characteristics
            // and respects DASHED / DOTTED stroke styles.
            val firstWidth = samples.firstOrNull()?.width ?: element.strokeWidth
            val uniform = samples.all { it.width == firstWidth }
            if (uniform || samples.size < 2) {
                val positions = element.positions
                val path = pathCache?.pathFor(element.id, positions)
                    ?: createPath(positions)
                drawPath(
                    path,
                    color = element.strokeColor,
                    alpha = element.alpha,
                    style = Stroke(
                        // Round caps always for paths — keeps pencil-like ends for
                        // solid strokes and makes individual dots visible for dotted.
                        width = firstWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = element.strokeStyle.toPathEffect(firstWidth),
                    ),
                )
            } else {
                // Variable-width path (pen pressure). Compose's Stroke path
                // effects (DASHED / DOTTED) only apply to a single drawPath
                // call with one stroke width, so they can't be reused as-is.
                // Walk arc length and split the stroke into on / off intervals
                // sized by the LOCAL sample width — that way a dashed stroke
                // at light pressure has small dashes and at heavy pressure has
                // large dashes, preserving both signals.
                drawVariableWidthPath(
                    samples = samples,
                    color = element.strokeColor,
                    alpha = element.alpha,
                    style = element.strokeStyle,
                )
            }
        }
        is Element.Shape -> {
            drawShape(element)
        }
        is Element.Image -> {
            drawImageElement(element, imageCache, viewportScale)
        }
        is Element.Text -> {
            drawTextElement(element, textCache, textMeasurer)
        }
        is Element.Group -> {
            element.children
                .sortedByZIndexIfNeeded()
                .forEach { child ->
                    if (child.id !in hiddenElementIds) {
                        renderElement(
                            child,
                            pathCache,
                            imageCache,
                            textCache,
                            textMeasurer,
                            viewportScale,
                            hiddenElementIds,
                            dimensionFormatter,
                        )
                    }
                }
        }
        is Element.Dimension -> drawDimensionElement(element, textCache, textMeasurer, dimensionFormatter)
    }
}

/**
 * Render an [Element.Text] inside its wrap box. Layout is delegated to
 * [TextLayoutCache] so re-rendering an unchanged block is allocation-free.
 *
 * When the layout cache or [textMeasurer] isn't available (e.g. the
 * read-only [DrawingPreview] preview path), the element falls back to a
 * grey placeholder rectangle — preview surfaces don't need to lay out
 * text and would otherwise pay a TextMeasurer cost per frame.
 */
private fun DrawScope.drawTextElement(
    element: Element.Text,
    textCache: TextLayoutCache?,
    textMeasurer: androidx.compose.ui.text.TextMeasurer?,
) {
    val box = if (element.hasTextBoxPaint()) element.textBoxBounds() else null
    val backgroundColor = element.backgroundColor
    if (box != null && backgroundColor != null) {
        drawRect(
            color = backgroundColor,
            topLeft = box.topLeft,
            size = Size(box.width, box.height),
            alpha = element.opacity,
        )
    }
    fun drawBorder() {
        val borderColor = element.borderColor ?: return
        val borderWidth = element.borderWidth
        if (box == null || !borderWidth.isFinite() || borderWidth <= 0f) return
        drawRect(
            color = borderColor,
            topLeft = box.topLeft,
            size = Size(box.width, box.height),
            style = Stroke(width = borderWidth),
            alpha = element.opacity,
        )
    }
    val wrapWidth = element.wrapWidth.coerceAtLeast(1f)
    if (textCache == null || textMeasurer == null) {
        // Preview path: outline the wrap box so the reader can see the
        // placeholder. No layout cost.
        drawRect(
            color = Color(0x33888888),
            topLeft = element.topLeft,
            size = Size(wrapWidth, element.measuredHeight.coerceAtLeast(1f)),
            style = Stroke(width = 1f),
        )
        drawBorder()
        return
    }
    val layout = textCache.layoutFor(
        id = element.id,
        text = element.text,
        fontFamilyKey = element.fontFamilyKey,
        fontSize = element.fontSize,
        alignment = element.alignment,
        wrapWidth = wrapWidth,
        measurer = textMeasurer,
        bold = element.bold,
        italic = element.italic,
        runs = element.runs,
        lineHeightMultiplier = element.lineHeightMultiplier,
    )
    val layoutTopLeft = element.framedTopLeft(layout.size.height.toFloat())
    // Paragraph-level alignment overrides are laid out against the wider
    // layout box, so keep the base placement for those rather than shifting
    // every paragraph by the block alignment's correction.
    val hasAlignmentOverrides = element.runs.any {
        it.alignment != null && it.alignment != element.alignment
    }
    val offsetX = if (hasAlignmentOverrides) {
        0f
    } else {
        textAlignmentOffsetX(
            alignment = element.alignment,
            wrapWidth = wrapWidth,
            layoutWidth = layout.size.width.toFloat(),
        )
    }
    drawText(
        textLayoutResult = layout,
        color = element.color,
        topLeft = Offset(layoutTopLeft.x + offsetX, layoutTopLeft.y),
        alpha = element.opacity,
    )
    drawBorder()
}

private fun DrawScope.drawDimensionElement(
    element: Element.Dimension,
    textCache: TextLayoutCache?,
    textMeasurer: androidx.compose.ui.text.TextMeasurer?,
    formatter: DimensionLabelFormatter,
) {
    val estimate = element.layout(formatter)
    var measuredWidth = estimate.captionWidth
    var measured: androidx.compose.ui.text.TextLayoutResult? = null
    if (textCache != null && textMeasurer != null) {
        val result = textCache.layoutFor(
            id = "dimension:${element.id}",
            text = estimate.captionText,
            fontFamilyKey = "sans",
            fontSize = element.fontSize,
            alignment = TextAlignment.CENTER,
            wrapWidth = maxOf(estimate.captionWidth, 1f),
            measurer = textMeasurer,
            bold = element.bold,
        )
        measured = result
        if (result.lineCount > 0) {
            measuredWidth = maxOf(
                result.getLineRight(0) - result.getLineLeft(0),
                element.fontSize * 0.5f,
            )
        }
    }
    val g = element.layout(formatter, measuredCaptionWidth = measuredWidth)
    val color = element.strokeColor
    val width = element.strokeWidth.coerceAtLeast(0.5f)
    drawLine(color, g.visibleLineStart, g.visibleLineEnd, width, StrokeCap.Butt)
    g.legs.forEach { drawLine(color, it.first, it.second, width, StrokeCap.Butt) }
    g.leaderStart?.let { start ->
        g.leaderEnd?.let { end -> drawLine(color, start, end, width, StrokeCap.Butt) }
    }
    fun triangle(points: List<Offset>) {
        val path = Path().apply {
            moveTo(points[0].x, points[0].y)
            lineTo(points[1].x, points[1].y)
            lineTo(points[2].x, points[2].y)
            close()
        }
        drawPath(path, color)
    }
    triangle(g.arrowStart)
    triangle(g.arrowEnd)
    drawLine(color, g.underlineStart, g.underlineEnd, maxOf(1f, width), StrokeCap.Butt)
    measured?.let { layout ->
        withTransform({ rotate(g.captionAngleDegrees, pivot = g.captionCenter) }) {
            drawText(
                textLayoutResult = layout,
                color = color,
                topLeft = Offset(
                    g.captionCenter.x - layout.size.width * 0.5f,
                    g.captionCenter.y - layout.size.height * 0.5f,
                ),
            )
        }
    }
}

/**
 * Render an [Element.Image] inside its current AABB. Decoding is deferred to
 * [ImageBitmapCache] so the per-frame work is just a translated + scaled
 * `drawImage` call. When the cache misses (no [imageCache] supplied, or
 * decode failed), we draw a neutral grey placeholder rectangle so the canvas
 * still reflects the element's footprint and selection chrome remains usable.
 */
private fun DrawScope.drawImageElement(
    image: Element.Image,
    imageCache: ImageBitmapCache?,
    viewportScale: Float,
) {
    if (image.points.size < 2) return
    val topLeft = image.points[0]
    val bottomRight = image.points[1]
    val targetW = bottomRight.x - topLeft.x
    val targetH = bottomRight.y - topLeft.y
    if (targetW <= 0f || targetH <= 0f) return

    // The cache picks a mip level from the longer dimension in *screen*
    // pixels — multiplying by viewport.scale gives the renderable size.
    // A 600 px placement on a HiDPI 2× display at 1.5× zoom decodes at
    // 1800 px, not 600 (or 4096 source).
    val targetDimPx = (maxOf(targetW, targetH) * viewportScale).toInt()
    val bitmap = imageCache?.bitmapFor(image.id, image.bytes, targetDimPx)
        ?: decodeImageBitmap(image.bytes)
    if (bitmap == null) {
        // Visible placeholder so a corrupt / unsupported payload doesn't render
        // as an invisible hole that's still selectable/movable.
        drawRect(
            color = Color(0xFFE0E0E0),
            topLeft = topLeft,
            size = Size(targetW, targetH),
        )
        drawRect(
            color = Color(0xFFB0B0B0),
            topLeft = topLeft,
            size = Size(targetW, targetH),
            style = Stroke(width = 1.5f),
        )
        return
    }

    val srcW = bitmap.width
    val srcH = bitmap.height
    if (srcW <= 0 || srcH <= 0) return

    // Scale the source bitmap into the placed AABB. `withTransform` keeps the
    // outer world transform intact while applying the per-image translate +
    // scale, so element rotation (applied one level up in renderElement)
    // composes correctly. The `IntOffset` / `IntSize` `drawImage` overload is
    // used because its parameter names are stable across Compose versions —
    // the `Offset`-based variant has shifted between `topLeftOffset` and
    // `topLeft` over time.
    withTransform({
        translate(topLeft.x, topLeft.y)
        scale(
            scaleX = targetW / srcW,
            scaleY = targetH / srcH,
            pivot = Offset.Zero,
        )
    }) {
        drawImage(
            image = bitmap,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(srcW, srcH),
            alpha = image.opacity,
        )
    }
}

/**
 * Render a geometric shape on the canvas.
 *
 * Dispatches to type-specific rendering based on [Element.Shape.shapeType].
 * All shapes are defined by two points (start and end) and render within
 * the bounding box formed by these points.
 *
 * **Bounding Box Calculation:**
 * - topLeft: minimum (x, y) of start and end points
 * - width: absolute difference in x coordinates
 * - height: absolute difference in y coordinates
 *
 * **Fill and stroke (independent):**
 * - If [Element.Shape.fillColor] is set, a fill pass is drawn with that color.
 * - If [Element.Shape.strokeEnabled] is true AND [Element.Shape.strokeWidth] > 0,
 *   a stroke pass is drawn on top with [Element.Shape.strokeColor].
 * - Both can be on (filled with a colored border), either alone, or — for an
 *   invisible shape — neither.
 *
 * @param shape The shape element to render
 *
 * @see DrawScope.drawRect for rectangle rendering
 * @see DrawScope.drawCircle for circle rendering
 * @see drawTriangle for triangle rendering
 * @see drawArrowShape for arrow rendering
 */
private fun DrawScope.drawShape(shape: Element.Shape) {
    if (shape.points.isEmpty()) return
    // A polygon starts with a single vertex; show it while the user places
    // the next points instead of rendering an invisible element.
    if (shape.shapeType == ShapeType.POLYGON && shape.points.size == 1) {
        if (shape.strokeEnabled && shape.strokeWidth > 0f) {
            drawCircle(
                color = shape.strokeColor,
                radius = maxOf(shape.strokeWidth * 0.5f, 2f),
                center = shape.points.first(),
            )
        }
        return
    }
    if (shape.points.size < 2) return

    val start = shape.points[0]
    val end = shape.points.last()
    val width = (end.x - start.x).absoluteValue
    val height = (end.y - start.y).absoluteValue
    val topLeft = Offset(
        minOf(start.x, end.x),
        minOf(start.y, end.y)
    )
    val hasStroke = shape.strokeEnabled && shape.strokeWidth > 0f
    val fillBrush = shape.fillBrush()

    when (shape.shapeType) {
        ShapeType.RECTANGLE -> {
            val r = shape.cornerRadius.coerceAtMost(minOf(width, height) * 0.5f)
            val size = Size(width, height)
            if (fillBrush != null) {
                if (r > 0f) {
                    drawRoundRect(
                        brush = fillBrush,
                        topLeft = topLeft,
                        size = size,
                        cornerRadius = CornerRadius(r, r),
                        style = Fill,
                    )
                } else {
                    drawRect(
                        brush = fillBrush,
                        topLeft = topLeft,
                        size = size,
                        style = Fill,
                    )
                }
            }
            if (hasStroke) {
                if (r > 0f) {
                    drawRoundRect(
                        color = shape.strokeColor,
                        topLeft = topLeft,
                        size = size,
                        cornerRadius = CornerRadius(r, r),
                        style = shape.strokeDrawStyle(),
                    )
                } else {
                    drawRect(
                        color = shape.strokeColor,
                        topLeft = topLeft,
                        size = size,
                        style = shape.strokeDrawStyle(),
                    )
                }
            }
        }
        ShapeType.CIRCLE -> {
            val oval = shape.ellipse
            if (oval != null) {
                if (fillBrush != null) {
                    drawOval(
                        brush = fillBrush,
                        topLeft = oval.topLeft,
                        size = oval.size,
                        style = Fill,
                    )
                }
                if (hasStroke) {
                    drawOval(
                        color = shape.strokeColor,
                        topLeft = oval.topLeft,
                        size = oval.size,
                        style = shape.strokeDrawStyle(),
                    )
                }
            } else {
                val center = start + Offset(
                    (end.x - start.x) / 2,
                    (end.y - start.y) / 2
                )
                val distance = sqrt((end.x - start.x) * (end.x - start.x) + (end.y - start.y) * (end.y - start.y))
                val radius = distance / 2
                if (fillBrush != null) {
                    drawCircle(
                        brush = fillBrush,
                        radius = radius,
                        center = center,
                        style = Fill,
                    )
                }
                if (hasStroke) {
                    drawCircle(
                        color = shape.strokeColor,
                        radius = radius,
                        center = center,
                        style = shape.strokeDrawStyle(),
                    )
                }
            }
        }
        ShapeType.TRIANGLE -> {
            drawTriangle(topLeft, width, height, shape)
        }
        ShapeType.ARROW -> {
            drawArrowShape(shape)
        }
        ShapeType.POLYGON -> {
            val contours = shape.polygonContours().filter { it.size >= 2 }
            if (contours.isEmpty()) return
            val path = Path().apply {
                contours.forEach { contour ->
                    moveTo(contour.first().x, contour.first().y)
                    for (i in 1 until contour.size) {
                        lineTo(contour[i].x, contour[i].y)
                    }
                    if (contour.size >= 3) close()
                }
                if (contours.size > 1) {
                    // Compound union outline: nested contours are holes.
                    fillType = PathFillType.EvenOdd
                }
            }
            val closed = contours.any { it.size >= 3 }
            if (fillBrush != null && closed) {
                drawPath(path, brush = fillBrush, style = Fill)
            }
            if (hasStroke) {
                drawPath(path, color = shape.strokeColor, style = shape.strokeDrawStyle())
            }
        }
        ShapeType.LINE -> {
            if (shape.bend == Offset.Zero) {
                drawLine(
                    color = shape.strokeColor,
                    start = start,
                    end = end,
                    strokeWidth = shape.strokeWidth,
                    cap = strokeCapFor(shape.strokeStyle),
                    pathEffect = shape.strokeStyle.toPathEffect(shape.strokeWidth),
                )
            } else {
                val control = shape.controlPoint()
                val path = Path().apply {
                    moveTo(start.x, start.y)
                    quadraticTo(control.x, control.y, end.x, end.y)
                }
                drawPath(
                    path,
                    color = shape.strokeColor,
                    style = Stroke(
                        width = shape.strokeWidth,
                        cap = strokeCapFor(shape.strokeStyle),
                        join = StrokeJoin.Round,
                        pathEffect = shape.strokeStyle.toPathEffect(shape.strokeWidth),
                    ),
                )
            }
        }
    }
}

/**
 * The Stroke style for an [Element.Shape] respecting its [StrokeStyle]. Always
 * returns a Stroke — fill is drawn as a separate pass in [drawShape] so a
 * shape can carry both a fill color and an outline.
 */
private fun Element.Shape.strokeDrawStyle(): androidx.compose.ui.graphics.drawscope.DrawStyle =
    Stroke(
        width = strokeWidth,
        cap = strokeCapFor(strokeStyle),
        join = StrokeJoin.Round,
        pathEffect = strokeStyle.toPathEffect(strokeWidth),
    )

private fun strokeCapFor(style: StrokeStyle): StrokeCap = when (style) {
    // Round caps + tiny dashes render as visible dots; for dashed and solid,
    // butt caps give a crisp edge so dashes don't blur into one another.
    StrokeStyle.DOTTED -> StrokeCap.Round
    else -> StrokeCap.Butt
}

private fun StrokeStyle.toPathEffect(strokeWidth: Float): PathEffect? = when (this) {
    StrokeStyle.SOLID -> null
    StrokeStyle.DASHED -> PathEffect.dashPathEffect(
        floatArrayOf(strokeWidth * DASH_ON_MULTIPLIER, strokeWidth * DASH_OFF_MULTIPLIER),
    )
    StrokeStyle.DOTTED -> PathEffect.dashPathEffect(
        floatArrayOf(strokeWidth * DOT_ON_MULTIPLIER, strokeWidth * DOT_OFF_MULTIPLIER),
    )
}

// On / off interval lengths for dashed and dotted strokes, expressed as
// multipliers of the local stroke width. Shared by the uniform-width path
// effect and the variable-width arc-length walker so both renderers agree on
// rhythm.
private const val DASH_ON_MULTIPLIER: Float = 4f
private const val DASH_OFF_MULTIPLIER: Float = 2f
private const val DOT_ON_MULTIPLIER: Float = 0.5f
private const val DOT_OFF_MULTIPLIER: Float = 2f

/**
 * Width-local on-interval length (in world pixels) for [style].
 * `SOLID` returns positive infinity so the arc-length walker never flips off.
 */
private fun StrokeStyle.onLength(width: Float): Float = when (this) {
    StrokeStyle.SOLID -> Float.POSITIVE_INFINITY
    StrokeStyle.DASHED -> width * DASH_ON_MULTIPLIER
    StrokeStyle.DOTTED -> width * DOT_ON_MULTIPLIER
}

/**
 * Width-local off-interval length for [style]. `SOLID` returns zero — never
 * consulted because [onLength] is infinite, but defined for symmetry.
 */
private fun StrokeStyle.offLength(width: Float): Float = when (this) {
    StrokeStyle.SOLID -> 0f
    StrokeStyle.DASHED -> width * DASH_OFF_MULTIPLIER
    StrokeStyle.DOTTED -> width * DOT_OFF_MULTIPLIER
}

private fun lerp(a: Offset, b: Offset, t: Float): Offset =
    Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * Render a variable-width pen-pressure stroke that also respects [style].
 *
 * Walks the polyline in arc-length space, alternating between "on" (visible)
 * and "off" (gap) intervals. The length of each interval is sized by the
 * stroke width at the position where the interval STARTS — so dashes shrink
 * with light pressure and grow with heavy pressure, matching the visual
 * intuition that lighter strokes carry finer detail.
 *
 * Each on-interval is drawn as a `drawLine` between the interval endpoints
 * with the average of the two endpoint widths and round caps, mirroring the
 * solid variable-width pencil feel. Linear width interpolation between
 * adjacent samples keeps thickness coherent across sample boundaries.
 *
 * For `SOLID` styles this collapses to a single linear sweep with no flips,
 * matching the simpler segment-per-sample render.
 *
 * **Safety floors.** A naive implementation will hang on three real cases:
 *   - A `remaining` value tiny relative to `segLen` underflows the
 *     `remaining / segLen` division to `0`, leaving `t` not advancing.
 *   - A sample width of `0` (degenerate input, NaN-propagation through
 *     pressure math, or float underflow at extreme low pressure) makes
 *     `onLength` / `offLength` both `0`, so the state machine flips
 *     forever without consuming arc length.
 *   - DOTTED at a 0.5px width can spawn ~200 segments per 100px of stroke
 *     — fine for correctness, terrible for frame budget on an active drag.
 *
 * The fix enforces a minimum effective dash width and a minimum interval
 * length, plus a per-segment iteration cap as a last-resort safeguard.
 * These floors are conservatively small (≈ 0.5 px) so they don't change
 * visible output for realistic strokes.
 */
private fun DrawScope.drawVariableWidthPath(
    samples: List<Element.PathSample>,
    color: Color,
    alpha: Float,
    style: StrokeStyle,
) {
    if (samples.size < 2) return

    fun safeOn(w: Float): Float =
        style.onLength(w.coerceAtLeast(MIN_DASH_WIDTH)).coerceAtLeast(MIN_INTERVAL_LENGTH)

    fun safeOff(w: Float): Float =
        style.offLength(w.coerceAtLeast(MIN_DASH_WIDTH)).coerceAtLeast(MIN_INTERVAL_LENGTH)

    // Segment-per-sample rendering with round caps beads under alpha: each
    // cap overlaps its neighbour and the alphas accumulate at every junction
    // (issue #97). Composite the whole stroke into an offscreen layer at
    // full opacity and blit it once at the requested alpha so overlapping
    // caps read as a single translucent stroke instead of a chain of dots.
    val useLayer = alpha < 1f
    if (useLayer) {
        drawContext.canvas.saveLayer(
            bounds = Rect(Offset.Zero, size),
            paint = Paint().apply { this.alpha = alpha },
        )
    }
    val segAlpha = if (useLayer) 1f else alpha

    var inOn = true
    var remaining = safeOn(samples[0].width)

    for (i in 0 until samples.size - 1) {
        val a = samples[i]
        val b = samples[i + 1]
        val dx = b.position.x - a.position.x
        val dy = b.position.y - a.position.y
        val segLen = sqrt(dx * dx + dy * dy)
        if (segLen < 1e-6f || !segLen.isFinite()) continue

        var t = 0f
        var iters = 0
        while (t < 1f && iters < MAX_DASH_ITERS_PER_SEGMENT) {
            iters++
            val parameterStep = (remaining / segLen).coerceAtMost(1f - t).coerceAtLeast(0f)
            // Numerical underflow guard: if the requested step rounds to zero
            // arc length, force this segment to complete in one shot instead
            // of looping with no progress.
            val span = if (parameterStep * segLen < MIN_INTERVAL_LENGTH * 0.5f) {
                1f - t
            } else {
                parameterStep
            }
            val tNext = t + span
            if (inOn && span > 0f) {
                val startPos = lerp(a.position, b.position, t)
                val endPos = lerp(a.position, b.position, tNext)
                val startW = lerp(a.width, b.width, t)
                val endW = lerp(a.width, b.width, tNext)
                drawLine(
                    color = color,
                    start = startPos,
                    end = endPos,
                    strokeWidth = (startW + endW) * 0.5f,
                    cap = StrokeCap.Round,
                    alpha = segAlpha,
                )
            }
            val consumed = span * segLen
            remaining -= consumed
            t = tNext
            if (remaining <= 0f && style != StrokeStyle.SOLID) {
                inOn = !inOn
                val widthHere = lerp(a.width, b.width, t)
                remaining = if (inOn) safeOn(widthHere) else safeOff(widthHere)
            }
        }
    }

    if (useLayer) drawContext.canvas.restore()
}

/**
 * Minimum effective stroke width used inside the dash/dot walker. Prevents
 * zero-length intervals when a sample reports width 0 (degenerate input,
 * float underflow at extreme low pressure, NaN-propagation).
 */
private const val MIN_DASH_WIDTH: Float = 0.5f

/**
 * Minimum on/off interval length, in world pixels. Floors the walker's
 * arc-length step so a tiny `remaining` value can never trap the loop in
 * a zero-progress iteration.
 */
private const val MIN_INTERVAL_LENGTH: Float = 0.5f

/**
 * Per-segment iteration cap. A realistic worst case (5px segment,
 * 0.5px dot period) is ~10 iterations. 1024 is a paranoid backstop that
 * absolutely cannot be reached without a math bug — if it ever is, we
 * give up gracefully on that segment instead of pinning the main thread.
 */
private const val MAX_DASH_ITERS_PER_SEGMENT: Int = 1024

/**
 * Render an isosceles triangle shape.
 *
 * The triangle is drawn with the apex at the top center, and the base at the bottom.
 * The shape is filled if [Element.Shape.fillColor] is set, otherwise stroked.
 *
 * **Geometry:**
 * - Top apex: (topLeft.x + width/2, topLeft.y)
 * - Bottom right: (topLeft.x + width, topLeft.y + height)
 * - Bottom left: (topLeft.x, topLeft.y + height)
 *
 * @param topLeft Top-left corner of the bounding box
 * @param width Width of the bounding box
 * @param height Height of the bounding box
 * @param shape Shape element containing color and stroke information
 */
private fun DrawScope.drawTriangle(
    topLeft: Offset,
    width: Float,
    height: Float,
    shape: Element.Shape,
) {
    val apex = Offset(topLeft.x + width / 2, topLeft.y)
    val br = Offset(topLeft.x + width, topLeft.y + height)
    val bl = Offset(topLeft.x, topLeft.y + height)
    val path = if (shape.cornerRadius > 0f) {
        roundedTrianglePath(apex, br, bl, shape.cornerRadius)
    } else {
        Path().apply {
            moveTo(apex.x, apex.y)
            lineTo(br.x, br.y)
            lineTo(bl.x, bl.y)
            close()
        }
    }
    val fillBrush = shape.fillBrush()
    if (fillBrush != null) {
        drawPath(path, brush = fillBrush, style = Fill)
    }
    if (shape.strokeEnabled && shape.strokeWidth > 0f) {
        drawPath(path, color = shape.strokeColor, style = shape.strokeDrawStyle())
    }
}

/**
 * Resolve a shape's fill paint: a linear-gradient brush when
 * [Element.Shape.fillGradient] is present (and valid), otherwise a solid color
 * brush for [Element.Shape.fillColor], otherwise null.
 */
private fun Element.Shape.fillBrush(): Brush? {
    val gradient = fillGradient
    if (gradient != null) {
        val stops = gradient.stops.sortedBy { it.offset }
        if (stops.isNotEmpty()) {
            return if (stops.size == 1) {
                SolidColor(stops.first().color)
            } else {
                Brush.linearGradient(
                    *stops.map { it.offset to it.color }.toTypedArray(),
                    start = gradient.start,
                    end = gradient.end,
                    tileMode = TileMode.Clamp,
                )
            }
        }
    }
    return fillColor?.let { SolidColor(it) }
}

/**
 * Build a triangle path with rounded corners by replacing each sharp vertex
 * with a quadratic-bezier arc. The radius is clamped to half the shortest edge
 * so adjacent tangent points never cross.
 */
private fun roundedTrianglePath(v0: Offset, v1: Offset, v2: Offset, radius: Float): Path {
    val verts = listOf(v0, v1, v2)
    val edges = listOf(
        distance(v0, v1),
        distance(v1, v2),
        distance(v2, v0),
    )
    val r = radius.coerceAtMost(edges.min() * 0.5f)
    if (r <= 0f) {
        return Path().apply {
            moveTo(v0.x, v0.y); lineTo(v1.x, v1.y); lineTo(v2.x, v2.y); close()
        }
    }
    // For each vertex i: t1 lies on edge (i-1 → i) near i; t2 lies on edge
    // (i → i+1) near i. The quadratic from t1 to t2 with the vertex as the
    // control point approximates a circular arc.
    val t1 = Array(3) { Offset.Zero }
    val t2 = Array(3) { Offset.Zero }
    for (i in 0..2) {
        val prev = verts[(i + 2) % 3]
        val curr = verts[i]
        val next = verts[(i + 1) % 3]
        val toPrev = normalizeOffset(prev - curr)
        val toNext = normalizeOffset(next - curr)
        t1[i] = curr + toPrev * r
        t2[i] = curr + toNext * r
    }
    return Path().apply {
        moveTo(t2[0].x, t2[0].y)
        for (i in 0..2) {
            val ni = (i + 1) % 3
            lineTo(t1[ni].x, t1[ni].y)
            quadraticTo(verts[ni].x, verts[ni].y, t2[ni].x, t2[ni].y)
        }
        close()
    }
}

private fun normalizeOffset(v: Offset): Offset {
    val len = sqrt(v.x * v.x + v.y * v.y)
    return if (len > 0f) Offset(v.x / len, v.y / len) else Offset.Zero
}

/**
 * Render an arrow shape with intelligent head sizing.
 *
 * The arrow consists of:
 * 1. **Line**: From start to lineEnd (calculated to not overlap arrow head)
 * 2. **Arrowhead**: Equilateral triangle at the end point, filled and stroked
 *
 * **Features:**
 * - Arrow head scales with stroke width: `arrowSize = max(30f, strokeWidth * 3f)`
 * - Line length reduced by arrow depth: `arrowDepth = arrowSize * cos(π/6)`
 * - Arrowhead has both fill and stroke for visibility at any zoom level
 * - Rotates to match line direction using angle calculation
 *
 * **Geometry:**
 * ```
 *         /\  ← arrowhead (filled + stroked)
 *        /  \
 *       /____\
 *       |    |  ← line (stroked, length reduced by arrowDepth)
 *       |____|
 *      start
 * ```
 *
 * @param start Starting point of the arrow line
 * @param end Ending point (arrowhead apex)
 * @param color Color for line and arrowhead
 * @param strokeWidth Width of the line stroke (arrowhead scales with this)
 */
private fun DrawScope.drawArrowShape(shape: Element.Shape) {
    val start = shape.points[0]
    val end = shape.points.last()
    val color = shape.strokeColor
    val strokeWidth = shape.strokeWidth
    val arrowSize = maxOf(30f, strokeWidth * 3f)
    val arrowDepth = arrowSize * cos(PI / 6).toFloat()

    val angle: Float
    if (shape.bend == Offset.Zero) {
        // Straight arrow — body is shortened so the head sits cleanly at the tip.
        val dx = end.x - start.x
        val dy = end.y - start.y
        angle = atan2(dy, dx)
        val distance = sqrt(dx * dx + dy * dy)
        val lineEnd = if (distance > 0) Offset(
            end.x - (dx / distance) * arrowDepth,
            end.y - (dy / distance) * arrowDepth,
        ) else end
        drawLine(
            color = color,
            start = start,
            end = lineEnd,
            strokeWidth = strokeWidth,
            cap = strokeCapFor(shape.strokeStyle),
            pathEffect = shape.strokeStyle.toPathEffect(strokeWidth),
        )
    } else {
        // Curved arrow — quadratic bezier; head direction comes from the tangent
        // at t = 1, i.e. 2 * (end - control), simplified to (end - control).
        val control = shape.controlPoint()
        val tx = end.x - control.x
        val ty = end.y - control.y
        angle = atan2(ty, tx)
        val path = Path().apply {
            moveTo(start.x, start.y)
            quadraticTo(control.x, control.y, end.x, end.y)
        }
        drawPath(
            path,
            color = color,
            style = Stroke(
                width = strokeWidth,
                cap = strokeCapFor(shape.strokeStyle),
                join = StrokeJoin.Round,
                pathEffect = shape.strokeStyle.toPathEffect(strokeWidth),
            ),
        )
    }

    val arrowPoint1 = Offset(
        end.x - arrowSize * cos(angle - PI / 6).toFloat(),
        end.y - arrowSize * sin(angle - PI / 6).toFloat()
    )
    val arrowPoint2 = Offset(
        end.x - arrowSize * cos(angle + PI / 6).toFloat(),
        end.y - arrowSize * sin(angle + PI / 6).toFloat()
    )

    val arrowPath = Path().apply {
        moveTo(end.x, end.y)
        lineTo(arrowPoint1.x, arrowPoint1.y)
        lineTo(arrowPoint2.x, arrowPoint2.y)
        close()
    }
    drawPath(arrowPath, color = color, style = Fill)
    drawPath(
        arrowPath,
        color = color,
        style = Stroke(width = maxOf(1f, strokeWidth * 0.5f), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}
