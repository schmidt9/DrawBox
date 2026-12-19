package io.ak1.drawbox.domain.usecase

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.ResizeHandle
import io.ak1.drawbox.domain.model.ShapeType
import io.ak1.drawbox.domain.model.StrokeStyle
import io.ak1.drawbox.domain.model.TextAlignment
import io.ak1.drawbox.domain.model.TextRun
import io.ak1.drawbox.domain.model.TextRunProperty
import io.ak1.drawbox.domain.model.TextVerticalAlignment
import io.ak1.drawbox.domain.model.bakedIntoParent
import io.ak1.drawbox.domain.model.blockStyle
import io.ak1.drawbox.domain.model.bounds
import io.ak1.drawbox.domain.model.childrenAt
import io.ak1.drawbox.domain.model.clearDescendantLayerIds
import io.ak1.drawbox.domain.model.clearTextRunOverride
import io.ak1.drawbox.domain.model.connectorAnchor
import io.ak1.drawbox.domain.model.copyElementLayerId
import io.ak1.drawbox.domain.model.effectiveVerticalAlignment
import io.ak1.drawbox.domain.model.elementParentFrameVector
import io.ak1.drawbox.domain.model.elementWorldAabb
import io.ak1.drawbox.domain.model.findElementById
import io.ak1.drawbox.domain.model.flattenElements
import io.ak1.drawbox.domain.model.framedTopLeft
import io.ak1.drawbox.domain.model.hitTest
import io.ak1.drawbox.domain.model.mapElementById
import io.ak1.drawbox.domain.model.mapped
import io.ak1.drawbox.domain.model.normalizeTextRuns
import io.ak1.drawbox.domain.model.remapTextRunsAfterEdit
import io.ak1.drawbox.domain.model.removeElementsByIds
import io.ak1.drawbox.domain.model.replaceScopeChildren
import io.ak1.drawbox.domain.model.resizeBounds
import io.ak1.drawbox.domain.model.topLevelAncestorId
import io.ak1.drawbox.domain.model.topmostHit
import io.ak1.drawbox.domain.model.touched
import io.ak1.drawbox.domain.model.translate
import io.ak1.drawbox.domain.model.uniqueElementName
import io.ak1.drawbox.domain.model.visualAabb
import io.ak1.drawbox.domain.model.withBounds
import io.ak1.drawbox.domain.model.withFreshNames
import io.ak1.drawbox.domain.model.withRotation
import io.ak1.drawbox.domain.model.withZIndex
import kotlin.math.sqrt
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.Uuid

/** Result of [UseCase.duplicateSelected]. */
data class DuplicateResult(
    val elements: List<Element>,
    val selectedIds: Set<String>,
)

/** Result of [UseCase.pasteElements]. */
data class PasteResult(
    val elements: List<Element>,
    val selectedIds: Set<String>,
)

/** Result of [UseCase.unionSelected]. */
data class UnionResult(
    val elements: List<Element>,
    val selectedShapeId: String,
)

class UseCase {
    // Element operations
    fun addElement(element: Element, currentElements: List<Element>): List<Element> {
        val named = element
            .withFreshNames(currentElements.usedElementNames())
            .let { listOf(it).clearDescendantLayerIds().single() }
        val newElement = when (named) {
            is Element.Path -> named.copy(zIndex = currentElements.size)
            is Element.Shape -> named.copy(zIndex = currentElements.size)
            is Element.Image -> named.copy(zIndex = currentElements.size)
            is Element.Text -> named.copy(zIndex = currentElements.size)
            is Element.Dimension -> named.copy(zIndex = currentElements.size)
            is Element.Group -> named.copy(zIndex = currentElements.size)
        }
        return currentElements + newElement
    }

    /** Lowercase names of every element (nested included) in this listing. */
    private fun List<Element>.usedElementNames(): MutableSet<String> =
        flatMap { listOf(it).flattenElements() }
            .mapNotNullTo(mutableSetOf()) {
                it.name.takeIf(String::isNotBlank)?.lowercase()
            }

    fun updateElement(element: Element, currentElements: List<Element>): List<Element> {
        return currentElements.mapElementById(element.id) { element }
    }

    fun deleteElement(elementId: String, currentElements: List<Element>): List<Element> {
        return currentElements.removeElementsByIds(setOf(elementId))
    }

    // Path operations
    @OptIn(ExperimentalTime::class)
    fun insertNewPath(
        offset: Offset,
        color: Color,
        width: Float,
        alpha: Float,
        strokeStyle: StrokeStyle = StrokeStyle.SOLID,
        pressure: Float = 1f,
    ): Element.Path {
        val now = Clock.System.now().toEpochMilliseconds()
        return Element.Path(
            samples = listOf(Element.PathSample(offset, width * pressure)),
            strokeColor = color,
            strokeWidth = width,
            alpha = alpha,
            strokeStyle = strokeStyle,
            createdAt = now,
            modifiedAt = now,
        )
    }

    fun updateLatestPath(
        newPoint: Offset,
        currentElements: List<Element>,
        pressure: Float = 1f,
    ): List<Element> {
        if (currentElements.isEmpty()) return currentElements

        val lastElement = currentElements.last()
        return if (lastElement is Element.Path) {
            // Decimate sub-pixel samples: a pen drag at 60 Hz easily produces points
            // with sub-world-pixel spacing. The visual difference is invisible but
            // every extra sample grows the Path we rebuild during the active stroke.
            val lastSample = lastElement.samples.lastOrNull()
            if (lastSample != null) {
                val dx = newPoint.x - lastSample.position.x
                val dy = newPoint.y - lastSample.position.y
                if (dx * dx + dy * dy < MIN_PEN_POINT_DIST_SQ) return currentElements
            }
            val newWidth = lastElement.strokeWidth * pressure
            val newSample = Element.PathSample(newPoint, newWidth)
            // The seed sample (inserted by InsertNewPath on tap / drag-start) was
            // created without a pressure reading — Compose's tap and drag-start
            // callbacks don't expose pointer pressure, only position. That seed
            // sits at full strokeWidth while the next sample arrives modulated
            // by pen pressure, which renders as a visible "bigger dot" at the
            // stroke origin. On the first update tick, retroactively conform the
            // seed's width to this tick's pressure so the start cap matches the
            // rest of the stroke.
            val updatedSamples = if (lastElement.samples.size == 1 &&
                lastElement.samples[0].width != newWidth
            ) {
                listOf(lastElement.samples[0].copy(width = newWidth), newSample)
            } else {
                lastElement.samples + newSample
            }
            currentElements.dropLast(1) + lastElement.copy(
                samples = updatedSamples,
            ).touched()
        } else {
            currentElements
        }
    }

    // Shape operations
    @OptIn(ExperimentalTime::class)
    fun insertNewShape(
        shapeType: ShapeType,
        offset: Offset,
        color: Color,
        width: Float,
        cornerRadius: Float = 0f,
        strokeStyle: StrokeStyle = StrokeStyle.SOLID,
        fillColor: Color? = null,
        strokeEnabled: Boolean = true,
    ): Element.Shape {
        val now = Clock.System.now().toEpochMilliseconds()
        return Element.Shape(
            shapeType = shapeType,
            points = listOf(offset),
            strokeColor = color,
            strokeWidth = width,
            cornerRadius = cornerRadius,
            strokeStyle = strokeStyle,
            fillColor = fillColor,
            strokeEnabled = strokeEnabled,
            createdAt = now,
            modifiedAt = now,
        )
    }

    @OptIn(ExperimentalTime::class)
    fun insertNewPolygon(
        offset: Offset,
        color: Color,
        width: Float,
        strokeStyle: StrokeStyle = StrokeStyle.SOLID,
        fillColor: Color? = null,
        strokeEnabled: Boolean = true,
    ): Element.Shape = insertNewShape(
        shapeType = ShapeType.POLYGON,
        offset = offset,
        color = color,
        width = width,
        strokeStyle = strokeStyle,
        fillColor = fillColor,
        strokeEnabled = strokeEnabled,
    )

    // Text operations
    @OptIn(ExperimentalTime::class)
    fun insertText(
        text: String,
        position: Offset,
        fontSize: Float,
        fontFamilyKey: String,
        alignment: TextAlignment,
        color: Color,
        bold: Boolean = false,
        italic: Boolean = false,
        verticalAlignment: TextVerticalAlignment = TextVerticalAlignment.TOP,
    ): Element.Text {
        val now = Clock.System.now().toEpochMilliseconds()
        // Initial guess: a single-line block at fontSize*1.2 tall. The
        // renderer dispatches Intent.SyncTextMeasuredHeight after the first
        // layout pass, so this value is only ever visible for one frame.
        return Element.Text(
            text = text,
            fontFamilyKey = fontFamilyKey,
            fontSize = fontSize,
            color = color,
            alignment = alignment,
            topLeft = position,
            wrapWidth = DEFAULT_TEXT_BOX_WIDTH,
            measuredHeight = (fontSize * 1.2f).coerceAtLeast(fontSize),
            createdAt = now,
            modifiedAt = now,
            bold = bold,
            italic = italic,
            verticalAlignment = verticalAlignment,
        )
    }

    /**
     * Renderer-driven height sync — the canvas measures a text block, sees
     * the rendered height differs from [Element.Text.measuredHeight] and
     * dispatches [io.ak1.drawbox.domain.model.Intent.SyncTextMeasuredHeight]
     * to bring the model in line. Bypasses history so this fixed-point
     * convergence doesn't consume undo slots.
     */
    fun syncTextMeasuredHeight(
        elements: List<Element>,
        id: String,
        height: Float,
    ): List<Element> = elements.mapElementById(id) { el ->
        if (el is Element.Text) {
            // Framed text (Visio import) also moves vertically once the real
            // laid-out height is known; bounds, hit testing and the inline
            // editor read topLeft, so the model must agree with the renderer.
            el.copy(
                measuredHeight = height,
                topLeft = el.framedTopLeft(height),
            )
        } else {
            el
        }
    }

    /**
     * Drop a text element's fixed frame so its box height fits the measured
     * text again. Used when inline editing starts; the stored [Element.Text.topLeft]
     * already points at the laid-out block, so only the frame is removed.
     */
    fun fitTextHeight(
        elements: List<Element>,
        id: String,
    ): List<Element> = elements.mapElementById(id) { el ->
        if (el is Element.Text && el.textFrame != null) {
            // Keep the frame's alignment as the text's preference so a later
            // vertical resize still honors the chosen alignment.
            el.copy(
                verticalAlignment = el.effectiveVerticalAlignment,
                textFrame = null,
            )
        } else {
            el
        }
    }

    /**
     * Replace the [text] field of a single [Element.Text]. Existing run
     * overrides are remapped through the edit so offsets stay valid (plain-text
     * embedders can keep using this). Snapshots history.
     */
    fun updateText(
        elements: List<Element>,
        id: String,
        text: String,
    ): List<Element> = elements.mapElementById(id) { el ->
        if (el is Element.Text) {
            el.copy(
                text = text,
                runs = remapTextRunsAfterEdit(el.text, text, el.runs, el.blockStyle()),
            ).touched()
        } else {
            el
        }
    }

    /**
     * Replace both the text and its inline run overrides (rich-text commit).
     * Runs are normalized/clamped against the new text. Snapshots history.
     */
    fun updateRichText(
        elements: List<Element>,
        id: String,
        text: String,
        runs: List<TextRun>,
    ): List<Element> = elements.mapElementById(id) { el ->
        if (el is Element.Text) {
            el.copy(
                text = text,
                runs = normalizeTextRuns(text, runs, el.blockStyle()),
            ).touched()
        } else {
            el
        }
    }

    /** Set font size on every selected [Element.Text], making it uniform. */
    fun setSelectedFontSize(
        elements: List<Element>,
        ids: Set<String>,
        size: Float,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        if (el is Element.Text) {
            el.copy(fontSize = size).clearingOverride(TextRunProperty.FONT_SIZE).touched()
        } else {
            el
        }
    }

    /** Set text alignment on every selected [Element.Text], making it uniform. */
    fun setSelectedTextAlignment(
        elements: List<Element>,
        ids: Set<String>,
        alignment: TextAlignment,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        if (el is Element.Text) {
            el.copy(alignment = alignment).clearingOverride(TextRunProperty.ALIGNMENT).touched()
        } else {
            el
        }
    }

    /**
     * Set vertical alignment on every selected [Element.Text], applying to the
     * whole block. A framed text updates its frame alignment and repositions
     * the glyph block immediately; unframed text remembers the choice for the
     * next vertical resize.
     */
    fun setSelectedTextVerticalAlignment(
        elements: List<Element>,
        ids: Set<String>,
        alignment: TextVerticalAlignment,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        if (el is Element.Text) el.withVerticalAlignment(alignment).touched() else el
    }

    private fun Element.Text.withVerticalAlignment(
        alignment: TextVerticalAlignment,
    ): Element.Text {
        val next = copy(
            verticalAlignment = alignment,
            textFrame = textFrame?.copy(verticalAlignment = alignment),
        )
        return if (next.textFrame != null) {
            next.copy(topLeft = next.framedTopLeft(next.measuredHeight))
        } else {
            next
        }
    }

    /** Set font family key on every selected [Element.Text], making it uniform. */
    fun setSelectedFontFamily(
        elements: List<Element>,
        ids: Set<String>,
        fontFamilyKey: String,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        if (el is Element.Text) {
            el.copy(fontFamilyKey = fontFamilyKey)
                .clearingOverride(TextRunProperty.FONT_FAMILY).touched()
        } else {
            el
        }
    }

    /** Set bold on every selected [Element.Text], making it uniform. */
    fun setSelectedTextBold(
        elements: List<Element>,
        ids: Set<String>,
        bold: Boolean,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        if (el is Element.Text) {
            el.copy(bold = bold).clearingOverride(TextRunProperty.BOLD).touched()
        } else {
            el
        }
    }

    /** Set italic on every selected [Element.Text], making it uniform. */
    fun setSelectedTextItalic(
        elements: List<Element>,
        ids: Set<String>,
        italic: Boolean,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        if (el is Element.Text) {
            el.copy(italic = italic).clearingOverride(TextRunProperty.ITALIC).touched()
        } else {
            el
        }
    }

    /** Drop [property]'s run overrides after a whole-block change. */
    private fun Element.Text.clearingOverride(property: TextRunProperty): Element.Text = copy(
        runs = clearTextRunOverride(text, runs, blockStyle(), property),
    )

    // Image operations
    @OptIn(ExperimentalTime::class)
    fun insertImage(
        bytes: ByteArray,
        position: Offset,
        intrinsicSize: Size,
    ): Element.Image {
        val now = Clock.System.now().toEpochMilliseconds()
        // Fit the placed image into a sensible default extent: clamp the longer
        // side to MAX_PLACED_EXTENT world pixels and preserve aspect ratio.
        // Hosts that want the source size verbatim can resize via
        // SetElementBounds immediately after dispatch.
        val intrinsicW = intrinsicSize.width.coerceAtLeast(1f)
        val intrinsicH = intrinsicSize.height.coerceAtLeast(1f)
        val longer = maxOf(intrinsicW, intrinsicH)
        val scale = if (longer > MAX_PLACED_EXTENT) MAX_PLACED_EXTENT / longer else 1f
        val placedW = intrinsicW * scale
        val placedH = intrinsicH * scale
        // Anchor the AABB on [position]'s center so the drop point lands in the
        // middle of the placed image — matches the user's mental model when
        // dropping or pasting at the cursor.
        val topLeft = Offset(position.x - placedW * 0.5f, position.y - placedH * 0.5f)
        val bottomRight = Offset(topLeft.x + placedW, topLeft.y + placedH)
        return Element.Image(
            bytes = bytes,
            intrinsicSize = intrinsicSize,
            points = listOf(topLeft, bottomRight),
            createdAt = now,
            modifiedAt = now,
        )
    }

    fun updateLatestShape(newPoint: Offset, currentElements: List<Element>): List<Element> {
        if (currentElements.isEmpty()) return currentElements

        val lastElement = currentElements.last()
        return if (lastElement is Element.Shape) {
            // Shapes use exactly two points (start + current end). Appending on
            // every drag tick — as the original code did — bloats `points` with
            // the cursor's whole path, leaving bounds() bigger than the rendered
            // shape and ballooning serialized JSON. Replace the second slot.
            val start = lastElement.points.firstOrNull() ?: newPoint
            val updatedPoints = listOf(start, newPoint)
            currentElements.dropLast(1) + lastElement.copy(points = updatedPoints).touched()
        } else {
            currentElements
        }
    }

    fun appendPolygonPoint(
        elements: List<Element>,
        id: String,
        point: Offset,
    ): List<Element> = elements.map { el ->
        if (el.id == id && el is Element.Shape && el.shapeType == ShapeType.POLYGON) {
            val last = el.points.lastOrNull()
            if (last != null && (last - point).getDistance() < POLYGON_POINT_EPSILON) {
                el
            } else {
                el.copy(points = el.points + point, contours = emptyList()).touched()
            }
        } else {
            el
        }
    }

    fun updateLatestPolygonPoint(
        elements: List<Element>,
        id: String,
        point: Offset,
    ): List<Element> = elements.map { el ->
        if (el.id == id && el is Element.Shape && el.shapeType == ShapeType.POLYGON) {
            // The first drag starts from a one-vertex polygon. Append the
            // moving endpoint instead of replacing the start vertex; once a
            // second vertex exists, subsequent updates move that endpoint.
            if (el.points.size < 2) {
                el.copy(points = el.points + point, contours = emptyList()).touched()
            } else {
                el.copy(points = el.points.dropLast(1) + point, contours = emptyList()).touched()
            }
        } else {
            el
        }
    }

    // Selection operations

    /** Topmost element at `point`, or null if nothing was hit. */
    fun hitTopmost(elements: List<Element>, point: Offset, tolerance: Float): Element? =
        topmostHit(elements, point, tolerance)

    /**
     * Set of direct-scope element IDs whose rendered bounds intersect `rect`.
     * [groupPath] scopes the selection to the entered group's children; their
     * world AABBs account for ancestor rotations.
     */
    fun selectInRect(
        elements: List<Element>,
        rect: Rect,
        groupPath: List<String> = emptyList(),
    ): Set<String> {
        val norm = Rect(
            left = minOf(rect.left, rect.right),
            top = minOf(rect.top, rect.bottom),
            right = maxOf(rect.left, rect.right),
            bottom = maxOf(rect.top, rect.bottom),
        )
        return elements.childrenAt(groupPath)
            .filter { child ->
                (elements.elementWorldAabb(child.id) ?: child.visualAabb()).overlaps(norm)
            }
            .map { it.id }
            .toSet()
    }

    /** Translate every element whose id is in `ids` by `delta` (world space). */
    fun translateSelected(
        elements: List<Element>,
        ids: Set<String>,
        delta: Offset,
    ): List<Element> {
        if (ids.isEmpty()) return elements
        fun visit(scope: List<Element>): List<Element> = scope.map { el ->
            when {
                el.id in ids -> el.translate(
                    elements.elementParentFrameVector(el.id, delta),
                )
                el is Element.Group -> el.copy(children = visit(el.children))
                else -> el
            }
        }
        return visit(elements)
    }

    /** Replace the bounds of a single element, wherever it lives in the tree. */
    fun setElementBounds(
        elements: List<Element>,
        id: String,
        bounds: Rect,
    ): List<Element> = elements.mapElementById(id) { it.withBounds(bounds) }

    /** Replace the rotation of a single element (degrees). */
    fun setElementRotation(
        elements: List<Element>,
        id: String,
        degrees: Float,
    ): List<Element> = elements.mapElementById(id) { it.withRotation(degrees) }

    /**
     * Recompute new bounds from a resize-handle drag and apply them. Single-
     * element only; multi-selection callers should iterate or refuse.
     */
    fun resizeSingle(
        elements: List<Element>,
        id: String,
        handle: ResizeHandle,
        pointer: Offset,
    ): List<Element> {
        val target = elements.findElementById(id) ?: return elements
        val newBounds = resizeBounds(target.bounds(), target.rotation, handle, pointer)
        return setElementBounds(elements, id, newBounds)
    }

    /** Delete every element whose id is in `ids`, including subtrees. */
    fun deleteSelected(elements: List<Element>, ids: Set<String>): List<Element> =
        elements.removeElementsByIds(ids)

    /**
     * Group the selected direct children of [groupPath] into a new
     * [Element.Group]. Requires at least two selections. The new group takes
     * the topmost selected z-order slot; siblings are renumbered.
     */
    @OptIn(ExperimentalTime::class)
    fun groupSelected(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
    ): List<Element> {
        val now = Clock.System.now().toEpochMilliseconds()
        val scope = elements.childrenAt(groupPath)
        val selected = scope.filter { it.id in ids }.sortedBy { it.zIndex }
        if (selected.size < 2) return elements

        val selectedIds = selected.mapTo(hashSetOf()) { it.id }
        val ordered = scope.sortedBy { it.zIndex }
        val topmostIndex = ordered.indexOfLast { it.id in selectedIds }
        // A new top-level group inherits a layer only when every selected
        // sibling already shares the same one; mixed selections stay free.
        val inheritedLayerId = if (groupPath.isEmpty()) {
            selected.map { it.layerId }.distinct().singleOrNull()
        } else {
            null
        }
        val groupName = uniqueElementName("Group", elements.usedElementNames())
        val group = Element.Group(
            children = selected.mapIndexed { index, child ->
                child.copyElementLayerId(null).withZIndex(index).touched(now)
            },
            createdAt = now,
            modifiedAt = now,
            name = groupName,
            layerId = inheritedLayerId,
        )
        val rebuilt = buildList {
            ordered.forEachIndexed { index, element ->
                if (index == topmostIndex) add(group)
                if (element.id !in selectedIds) add(element)
            }
            if (topmostIndex == -1) add(group)
        }.mapIndexed { index, element -> element.withZIndex(index) }

        return elements.replaceScopeChildren(groupPath, rebuilt)
    }

    /**
     * Ungroup the single selected group at [groupPath]. The group's rotation is
     * baked into its children so their visual position is unchanged.
     */
    fun ungroupSelected(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
    ): List<Element> {
        if (ids.size != 1) return elements
        val scope = elements.childrenAt(groupPath)
        val group = scope.firstOrNull { it.id == ids.first() } as? Element.Group ?: return elements

        val pivot = group.bounds().center
        val baked = group.children.map { it.bakedIntoParent(pivot, group.rotation).let { child ->
            // Top-level ungrouped children take over the group's layer; nested
            // ones stay unattached because only top-level membership is honored.
            if (groupPath.isEmpty()) child.copyElementLayerId(group.layerId) else child
        } }
        val ordered = scope.sortedBy { it.zIndex }
        val rebuilt = buildList {
            ordered.forEach { element ->
                if (element.id == group.id) addAll(baked) else add(element)
            }
        }.sortedBy { it.zIndex }
            .mapIndexed { index, element -> element.withZIndex(index) }

        return elements.replaceScopeChildren(groupPath, rebuilt)
    }

    /**
     * Boolean union of the selected direct children of [groupPath]. Only
     * rectangles, circles/ovals and polygons participate; anything else makes
     * the whole operation a no-op (`null`).
     *
     * The result is one compound [ShapeType.POLYGON] whose geometry is the
     * union outline (holes become nested contours), styled after the first
     * selected shape — [orderedIds] supplies that first shape (marquee coverage
     * order); when it is empty the lowest z-indexed selected shape is used.
     * Originals are removed and the result is appended as the topmost sibling,
     * matching Visio's Union. The new shape id is returned for selection.
     */
    @OptIn(ExperimentalTime::class)
    fun unionSelected(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
        orderedIds: List<String> = emptyList(),
    ): UnionResult? {
        val scope = elements.childrenAt(groupPath)
        val selected = scope.filter { it.id in ids }.sortedBy { it.zIndex }
        if (selected.size < 2) return null
        val shapes = selected.map { it as? Element.Shape ?: return null }
        if (shapes.any { !it.shapeType.supportsUnion() }) return null
        val first = orderedIds.asSequence()
            .mapNotNull { id -> shapes.firstOrNull { it.id == id } }
            .firstOrNull()
            ?: shapes.first()
        val contours = unionContours(shapes) ?: return null
        val largest = contours.maxBy { contourArea(it) }
        val now = Clock.System.now().toEpochMilliseconds()

        val allPoints = contours.flatten()
        val resultBounds = Rect(
            left = allPoints.minOf { it.x },
            top = allPoints.minOf { it.y },
            right = allPoints.maxOf { it.x },
            bottom = allPoints.maxOf { it.y },
        )
        // Gradients are stored in absolute coordinates. Remap from the first
        // shape's box to the result box so the inherited pattern spans the
        // merged outline. A rotated first shape keeps its gradient verbatim:
        // rotating the endpoints is a different (and rarely used) case.
        val inheritedGradient = first.fillGradient?.let { gradient ->
            if (first.rotation == 0f) {
                gradient.mapped(first.bounds(), resultBounds)
            } else {
                gradient
            }
        }
        val inheritedLayerId = if (groupPath.isEmpty()) {
            shapes.map { it.layerId }.distinct().singleOrNull()
        } else {
            null
        }
        val name = first.name.takeIf { it.isNotBlank() }
            ?: uniqueElementName("Polygon", elements.usedElementNames())

        val union = Element.Shape(
            shapeType = ShapeType.POLYGON,
            points = largest,
            contours = contours,
            strokeColor = first.strokeColor,
            fillColor = first.fillColor,
            strokeEnabled = first.strokeEnabled,
            strokeWidth = first.strokeWidth,
            strokeStyle = first.strokeStyle,
            fillGradient = inheritedGradient,
            rotation = 0f,
            ellipse = null,
            createdAt = now,
            modifiedAt = now,
            name = name,
            layerId = inheritedLayerId,
        )
        val selectedIds = shapes.mapTo(hashSetOf()) { it.id }
        val survivors = scope.sortedBy { it.zIndex }
            .filter { it.id !in selectedIds }
        // Visio puts the produced shape on top of its containing shape.
        val rebuilt = (survivors + union).mapIndexed { index, element ->
            element.withZIndex(index)
        }
        return UnionResult(
            elements = elements.replaceScopeChildren(groupPath, rebuilt),
            selectedShapeId = union.id,
        )
    }

    /**
     * Deep-copy selected direct children of [groupPath], assign fresh IDs to
     * every copied node, offset the copies, and return them selected. Bindings
     * pointing inside the duplicated set are remapped; external bindings stay
     * attached to their originals.
     */
    @OptIn(ExperimentalTime::class)
    fun duplicateSelected(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
    ): DuplicateResult? {
        val scope = elements.childrenAt(groupPath)
        val selected = scope.filter { it.id in ids }.sortedBy { it.zIndex }
        if (selected.isEmpty()) return null

        val now = Clock.System.now().toEpochMilliseconds()
        val cloned = cloneSubtreesWithFreshIds(selected, now)

        val offset = elements.elementParentFrameVector(
            selected.first().id,
            DUPLICATE_OFFSET_WORLD,
        )
        val maxZ = scope.maxOfOrNull { it.zIndex } ?: -1
        val usedNames = elements.usedElementNames()
        val clones = cloned
            .map { it.translate(offset) }
            .map { cloned ->
                // Duplicates are new elements: give them fresh unique names.
                // A duplicate inserted inside an entered group is nested, so it
                // cannot carry layer membership; top-level duplicates keep it.
                val topLevel = if (groupPath.isEmpty()) cloned else cloned.copyElementLayerId(null)
                listOf(topLevel).clearDescendantLayerIds().single().withFreshNames(usedNames)
            }
            .mapIndexed { index, element -> element.withZIndex(maxZ + 1 + index) }
        val rebuiltScope = propagateBindings(scope + clones)

        return DuplicateResult(
            elements = elements.replaceScopeChildren(groupPath, rebuiltScope),
            selectedIds = clones.mapTo(hashSetOf()) { it.id },
        )
    }

    /**
     * Insert a host-owned clipboard [clipboard] at the top level.
     *
     * Each root receives a fresh id and name, internal arrow bindings are
     * remapped, and layer membership is dropped (the clipboard may outlive the
     * page or layer it came from). Copies are translated by [offset], placed
     * above the current max z-index, and returned selected.
     */
    @OptIn(ExperimentalTime::class)
    fun pasteElements(
        elements: List<Element>,
        clipboard: List<Element>,
        offset: Offset = Offset(16f, 16f),
    ): PasteResult? {
        if (clipboard.isEmpty()) return null

        val now = Clock.System.now().toEpochMilliseconds()
        val cloned = cloneSubtreesWithFreshIds(clipboard, now)
        val maxZ = elements.maxOfOrNull { it.zIndex } ?: -1
        val usedNames = elements.usedElementNames()
        val pasted = cloned
            .map { it.translate(offset) }
            .map { clonedRoot ->
                // Pasted elements are new and may land on a page without the
                // source layer, so they always start unattached.
                val free = clonedRoot.copyElementLayerId(null)
                listOf(free).clearDescendantLayerIds().single().withFreshNames(usedNames)
            }
            .mapIndexed { index, element -> element.withZIndex(maxZ + 1 + index) }
        val rebuilt = propagateBindings(elements + pasted)

        return PasteResult(
            elements = rebuilt,
            selectedIds = pasted.mapTo(hashSetOf()) { it.id },
        )
    }

    /**
     * Deep-copy [roots] with fresh ids and timestamps. Bindings that point
     * inside the copied set are remapped to the new ids; external bindings keep
     * pointing at their originals.
     */
    private fun cloneSubtreesWithFreshIds(
        roots: List<Element>,
        now: Long,
    ): List<Element> {
        val idMap = HashMap<String, String>()
        fun assignNewIds(element: Element) {
            idMap[element.id] = Uuid.random().toString()
            if (element is Element.Group) element.children.forEach(::assignNewIds)
        }
        roots.forEach(::assignNewIds)

        fun clone(element: Element): Element = when (element) {
            is Element.Path -> element.copy(
                id = idMap.getValue(element.id),
                createdAt = now,
                modifiedAt = now,
            )
            is Element.Image -> element.copy(
                id = idMap.getValue(element.id),
                createdAt = now,
                modifiedAt = now,
            )
            is Element.Text -> element.copy(
                id = idMap.getValue(element.id),
                createdAt = now,
                modifiedAt = now,
            )
            is Element.Shape -> element.copy(
                id = idMap.getValue(element.id),
                startBinding = element.startBinding?.let { idMap[it] ?: it },
                endBinding = element.endBinding?.let { idMap[it] ?: it },
                createdAt = now,
                modifiedAt = now,
            )
            is Element.Dimension -> element.copy(
                id = idMap.getValue(element.id),
                createdAt = now,
                modifiedAt = now,
            )
            is Element.Group -> element.copy(
                id = idMap.getValue(element.id),
                children = element.children.map(::clone),
                createdAt = now,
                modifiedAt = now,
            )
        }

        return roots.map(::clone)
    }

    /**
     * Remove every element whose body is within `radius` of `point`. Reuses the
     * same [hitTest] used by selection, with the eraser disk radius substituted
     * for the pick tolerance — which means stroke width is already accounted
     * for. Returns the original list instance when nothing was hit so callers
     * can skip useless state churn.
     */
    fun eraseAt(
        elements: List<Element>,
        point: Offset,
        radius: Float,
        excludedTopLevelIds: Set<String> = emptySet(),
    ): List<Element> {
        if (elements.isEmpty()) return elements
        val survivors = elements.filterNot { element ->
            element.id !in excludedTopLevelIds && element.hitTest(point, radius)
        }
        return if (survivors.size == elements.size) elements else survivors
    }

    /**
     * Attach [ids] to [layerId] (or detach when null). Selection may point at a
     * nested child; membership is recorded on the top-level ancestor because
     * only top-level elements honor it.
     */
    fun assignLayer(
        elements: List<Element>,
        ids: Set<String>,
        layerId: String?,
    ): List<Element> {
        if (ids.isEmpty()) return elements
        val roots = ids.mapNotNullTo(hashSetOf()) { elements.topLevelAncestorId(it) }
        if (roots.isEmpty()) return elements
        return elements.map { element ->
            if (element.id in roots && element.layerId != layerId) {
                element.copyElementLayerId(layerId).touched()
            } else {
                element
            }
        }
    }

    /** Remove every top-level element attached to [layerId]. */
    fun deleteLayerElements(elements: List<Element>, layerId: String): List<Element> =
        elements.filterNot { it.layerId == layerId }

    /**
     * Promote the selected direct children of [groupPath] to the top of that
     * scope's z-order, preserving their relative order. Returns the original
     * list instance when nothing moves. (The editor's buttons use the
     * one-step [moveSelectionUp] instead; this remains for hosts that want a
     * jump-to-end action.)
     */
    fun bringToFront(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
    ): List<Element> = reorderScopeToEnd(elements, groupPath, ids, selectedFirst = false)

    /** Push the selected elements to the bottom of the scope; see [bringToFront]. */
    fun sendToBack(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
    ): List<Element> = reorderScopeToEnd(elements, groupPath, ids, selectedFirst = true)

    /**
     * Move [ids] to one end of the scope at [groupPath]. Z-indices are
     * renumbered to `0..n-1` so the result is stable. A selection that already
     * occupies the target end yields the original list instance (no-op).
     */
    private fun reorderScopeToEnd(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
        selectedFirst: Boolean,
    ): List<Element> {
        if (ids.isEmpty()) return elements
        val ordered = elements.childrenAt(groupPath).sortedBy { it.zIndex }
        val selected = ordered.filter { it.id in ids }
        if (selected.isEmpty()) return elements
        val rest = ordered.filter { it.id !in ids }
        if (rest.isEmpty()) return elements
        val reordered = if (selectedFirst) selected + rest else rest + selected
        if (reordered.map { it.id } == ordered.map { it.id }) return elements
        return elements.replaceScopeChildren(
            groupPath,
            reordered.mapIndexed { index, element ->
                val moved = element.withZIndex(index)
                if (element.id in ids) moved.touched() else moved
            },
        )
    }

    /**
     * Move the selected direct children of [groupPath] one step toward the top
     * of that scope's z-order. Contiguous runs of selected siblings shift
     * together above the sibling directly above the run and keep their relative
     * order. Returns the original list instance when nothing moves (the
     * selection already reaches the top), so callers can skip an undo snapshot.
     */
    fun moveSelectionUp(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
    ): List<Element> = reorderScopeStep(elements, groupPath, ids, up = true)

    /** Move the selected elements one z-order step down; see [moveSelectionUp]. */
    fun moveSelectionDown(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
    ): List<Element> = reorderScopeStep(elements, groupPath, ids, up = false)

    /**
     * Shift every contiguous run of selected children at [groupPath] one slot
     * toward one end of that scope, preserving order inside each run. Z-indices
     * are renumbered to `0..n-1` so the result is stable; an unchanged order
     * yields the original list instance (no-op).
     */
    private fun reorderScopeStep(
        elements: List<Element>,
        groupPath: List<String>,
        ids: Set<String>,
        up: Boolean,
    ): List<Element> {
        if (ids.isEmpty()) return elements
        val ordered = elements.childrenAt(groupPath).sortedBy { it.zIndex }
        if (ordered.none { it.id in ids } || ordered.all { it.id in ids }) return elements
        val entries = ordered.map { it to (it.id in ids) }.toMutableList()

        if (up) {
            // Walk runs from the top so a moved run never meets one below it.
            var index = entries.lastIndex
            while (index >= 0) {
                if (!entries[index].second) {
                    index--
                    continue
                }
                var start = index
                while (start > 0 && entries[start - 1].second) start--
                if (index < entries.lastIndex) {
                    entries.add(start, entries.removeAt(index + 1))
                }
                index = start - 1
            }
        } else {
            var index = 0
            while (index <= entries.lastIndex) {
                if (!entries[index].second) {
                    index++
                    continue
                }
                var end = index
                while (end < entries.lastIndex && entries[end + 1].second) end++
                if (index > 0) {
                    entries.add(end, entries.removeAt(index - 1))
                }
                index = end + 1
            }
        }

        val reordered = entries.map { it.first }
        if (reordered.map { it.id } == ordered.map { it.id }) return elements
        return elements.replaceScopeChildren(
            groupPath,
            reordered.mapIndexed { index, element ->
                val moved = element.withZIndex(index)
                if (element.id in ids) moved.touched() else moved
            },
        )
    }

    /** Recolor every selected element's stroke. */
    fun setSelectedStrokeColor(
        elements: List<Element>,
        ids: Set<String>,
        color: Color,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        when (el) {
            is Element.Path -> el.copy(strokeColor = color).touched()
            is Element.Shape -> el.copy(strokeColor = color).touched()
            is Element.Dimension -> el.copy(strokeColor = color).touched()
            // Images have no stroke — recolor is a no-op rather than an error,
            // so multi-selecting a mix of shapes and images still works.
            is Element.Image -> el
            // Converted text boxes paint the stroke channel as a border; the
            // glyph color has its own intent (setSelectedTextColor).
            is Element.Text -> el.copy(borderColor = color).touched()
            is Element.Group -> el
        }
    }

    /**
     * Set the fill color of every selected shape. `null` clears the fill so the
     * shape renders stroke-only. Paths and images have no fill concept and are
     * left untouched — multi-selecting a mix still works.
     */
    fun setSelectedFillColor(
        elements: List<Element>,
        ids: Set<String>,
        color: Color?,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        when (el) {
            is Element.Shape -> el.copy(fillColor = color, fillGradient = null).touched()
            is Element.Path -> el
            is Element.Image -> el
            is Element.Text -> el.copy(backgroundColor = color).touched()
            is Element.Dimension -> el
            is Element.Group -> el
        }
    }

    /**
     * Toggle the stroke pass on every selected shape (or the border of a text
     * box). Paths are always stroked, so they're left untouched.
     */
    fun setSelectedStrokeEnabled(
        elements: List<Element>,
        ids: Set<String>,
        enabled: Boolean,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        when (el) {
            is Element.Shape -> el.copy(strokeEnabled = enabled).touched()
            is Element.Path -> el
            is Element.Image -> el
            is Element.Text -> el.copy(
                borderColor = if (enabled) (el.borderColor ?: Color.Black) else null,
            ).touched()
            is Element.Dimension -> el
            is Element.Group -> el
        }
    }

    /** Re-stroke every selected element (or resize a text-box border). */
    fun setSelectedStrokeWidth(
        elements: List<Element>,
        ids: Set<String>,
        width: Float,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        when (el) {
            // For Path: rewrite every sample's width to the new value so the
            // stroke becomes uniform. The user-facing "set stroke width" intent
            // is "make this stroke this thick everywhere," not "leave the
            // pressure-driven shape but change the default for new samples."
            is Element.Path -> el.copy(
                strokeWidth = width,
                samples = el.samples.map { it.copy(width = width) },
            ).touched()
            is Element.Shape -> el.copy(strokeWidth = width).touched()
            is Element.Image -> el
            is Element.Text -> el.copy(borderWidth = width).touched()
            is Element.Dimension -> el.copy(strokeWidth = width).touched()
            is Element.Group -> el
        }
    }

    /** Recolor the glyphs of every selected [Element.Text]. */
    fun setSelectedTextColor(
        elements: List<Element>,
        ids: Set<String>,
        color: Color,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        if (el is Element.Text) el.copy(color = color).touched() else el
    }

    /**
     * Set the corner radius on selected RECTANGLE / TRIANGLE shapes. Other
     * element types in the selection are left untouched.
     */
    fun setSelectedCornerRadius(
        elements: List<Element>,
        ids: Set<String>,
        radius: Float,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        if (el is Element.Shape && el.shapeType.supportsCornerRadius()) {
            el.copy(cornerRadius = radius).touched()
        } else el
    }

    /** Set the stroke pattern on every selected element (shape OR freehand path). */
    fun setSelectedStrokeStyle(
        elements: List<Element>,
        ids: Set<String>,
        style: StrokeStyle,
    ): List<Element> = applyStyleToSelection(elements, ids) { el ->
        when (el) {
            is Element.Shape -> el.copy(strokeStyle = style).touched()
            is Element.Path -> el.copy(strokeStyle = style).touched()
            is Element.Image -> el
            is Element.Text -> el
            is Element.Dimension -> el
            is Element.Group -> el
        }
    }

    // ===== Line / arrow editing =====

    /** Overwrite the points list of a single element. */
    fun setElementPoints(
        elements: List<Element>,
        id: String,
        newPoints: List<Offset>,
    ): List<Element> = elements.mapElementById(id) { el ->
        when (el) {
            // setElementPoints today is only called by LINE/ARROW endpoint
            // dragging, but the sealed `when` forces a Path branch. Preserve
            // existing widths by index when the list length is unchanged; fall
            // back to strokeWidth for any extra slots.
            is Element.Path -> el.copy(
                samples = newPoints.mapIndexed { i, p ->
                    val w = el.samples.getOrNull(i)?.width ?: el.strokeWidth
                    Element.PathSample(p, w)
                },
            ).touched()
            // A manual point replacement invalidates compound (Union)
            // geometry: `points` becomes the whole outline again.
            is Element.Shape -> el.copy(points = newPoints, contours = emptyList()).touched()
            is Element.Image -> el.copy(points = newPoints).touched()
            // Text geometry is topLeft + wrapWidth + measuredHeight; the
            // point-list intent doesn't apply. Treat as a no-op so multi-
            // selecting LINE / ARROW + Text still works.
            is Element.Text -> el
            is Element.Dimension -> {
                if (newPoints.size >= 2) {
                    el.copy(start = newPoints[0], end = newPoints[1]).touched()
                } else {
                    el
                }
            }
            is Element.Group -> el
        }
    }

    /** Update the curve deflection of a single LINE/ARROW shape. */
    fun setLineBend(
        elements: List<Element>,
        id: String,
        bend: Offset,
    ): List<Element> = elements.mapElementById(id) { el ->
        if (el is Element.Shape && el.shapeType.isLineLike()) {
            el.copy(bend = bend).touched()
        } else el
    }

    /**
     * Attach connector bindings to an arrow: each endpoint binds to the topmost
     * non-arrow/line shape it sits inside, or to null if it sits in empty space.
     * When this call is what FIRST makes the arrow connect both endpoints, it
     * also seeds a default perpendicular bend so the connector reads as a curve
     * rather than overlapping with the straight center-to-center line.
     */
    fun finalizeArrowBindings(
        elements: List<Element>,
        arrowId: String,
        allowBindings: Boolean = true,
    ): List<Element> = finalizeArrowInScope(elements, arrowId, allowBindings)

    private fun finalizeArrowInScope(
        scope: List<Element>,
        arrowId: String,
        allowBindings: Boolean = true,
    ): List<Element> {
        val target = scope.firstOrNull { it.id == arrowId } as? Element.Shape
        if (target == null) {
            return scope.map { element ->
                if (element is Element.Group) {
                    element.copy(
                        children = finalizeArrowInScope(element.children, arrowId, allowBindings),
                    )
                } else {
                    element
                }
            }
        }
        if (target.shapeType != ShapeType.ARROW || target.points.size < 2) return scope
        if (!allowBindings) {
            // Precision drags keep the endpoints exactly where the pointer
            // released them and detach any previous connector binding.
            return scope.map { element ->
                if (element.id == arrowId) {
                    (element as Element.Shape).copy(
                        startBinding = null,
                        endBinding = null,
                    ).touched()
                } else {
                    element
                }
            }
        }
        val candidates = scope
            .asSequence()
            .filterIsInstance<Element.Shape>()
            .filter { it.id != arrowId && it.shapeType.isBindable() }
            .sortedByDescending { it.zIndex }
            .toList()
        // Strict bounds.contains() is too unforgiving: dropping an arrow
        // endpoint a few pixels outside a shape produces no binding even when
        // the user clearly meant to connect there. Inflate the AABB by a
        // tolerance so near-misses bind, then propagateBindings will snap the
        // endpoint to the actual visible boundary.
        val startId = candidates.firstOrNull {
            it.bounds().inflate(BINDING_HIT_TOLERANCE).contains(target.points[0])
        }?.id
        val endId = candidates.firstOrNull {
            it.bounds().inflate(BINDING_HIT_TOLERANCE).contains(target.points.last())
        }?.id

        val freshFullyConnected = startId != null && endId != null &&
            (target.startBinding != startId || target.endBinding != endId) &&
            target.bend == Offset.Zero
        val seededBend = if (freshFullyConnected) {
            // Predict where propagateBindings will snap the endpoints to and size
            // the bend relative to THAT segment. Using the raw drag points (often
            // near shape centers) overshoots once snapping moves the endpoints to
            // the boundary — the curve would bulge way past the visible line.
            val startShape = candidates.first { it.id == startId }
            val endShape = candidates.first { it.id == endId }
            val startSnapped = startShape.connectorAnchor(endShape.bounds().center)
            val endSnapped = endShape.connectorAnchor(startShape.bounds().center)
            defaultConnectorBend(startSnapped, endSnapped)
        } else target.bend

        return scope.map { el ->
            if (el.id != arrowId) el
            else (el as Element.Shape).copy(
                startBinding = startId,
                endBinding = endId,
                bend = seededBend,
            ).touched()
        }
    }

    /**
     * Update every arrow's endpoints so they terminate on the bound shape's
     * boundary along the line toward the other endpoint (or its bound center).
     * Idempotent — safe to call after any element mutation. Detaches bindings
     * whose target no longer exists. Bindings are resolved among siblings in
     * the same group frame.
     */
    fun propagateBindings(elements: List<Element>): List<Element> = propagateBindingsInScope(elements)

    private fun propagateBindingsInScope(scope: List<Element>): List<Element> {
        val byId = scope.filterIsInstance<Element.Shape>().associateBy { it.id }
        return scope.map { el ->
            when (el) {
                is Element.Group -> el.copy(children = propagateBindingsInScope(el.children))
                is Element.Shape -> {
                    if (el.shapeType != ShapeType.ARROW ||
                        (el.startBinding == null && el.endBinding == null) ||
                        el.points.size < 2
                    ) {
                        return@map el
                    }
                    val startTarget = el.startBinding?.let { byId[it] }
                    val endTarget = el.endBinding?.let { byId[it] }

                    // Direction reference for boundary clipping: the OTHER endpoint's
                    // bound center if available, else its raw position. We compute the
                    // boundary intersection from each bound shape's center toward that
                    // reference point so the arrow visually starts/ends at the edge.
                    val endRef = endTarget?.bounds()?.center ?: el.points.last()
                    val startRef = startTarget?.bounds()?.center ?: el.points[0]
                    val newStart = startTarget?.connectorAnchor(endRef) ?: el.points[0]
                    val newEnd = endTarget?.connectorAnchor(startRef) ?: el.points.last()
                    val newStartBinding = if (startTarget == null) null else el.startBinding
                    val newEndBinding = if (endTarget == null) null else el.endBinding
                    // Skip touching the arrow when nothing actually changed — propagateBindings
                    // runs after every mutation and most calls are no-ops for any given arrow.
                    val unchanged = newStart == el.points[0] && newEnd == el.points.last() &&
                        newStartBinding == el.startBinding && newEndBinding == el.endBinding
                    if (unchanged) el else el.copy(
                        points = listOf(newStart, newEnd),
                        startBinding = newStartBinding,
                        endBinding = newEndBinding,
                    ).touched()
                }
                else -> el
            }
        }
    }

    /**
     * Apply [transform] to selected elements. Selecting a group applies the
     * transform to every descendant leaf; individual selections apply directly.
     */
    private fun applyStyleToSelection(
        elements: List<Element>,
        ids: Set<String>,
        transform: (Element) -> Element,
    ): List<Element> = elements.map { el ->
        when {
            el.id in ids -> applyToSubtree(el, transform)
            el is Element.Group -> el.copy(
                children = applyStyleToSelection(el.children, ids, transform),
            )
            else -> el
        }
    }

    private fun applyToSubtree(element: Element, transform: (Element) -> Element): Element =
        if (element is Element.Group) {
            element.copy(children = element.children.map { applyToSubtree(it, transform) }).touched()
        } else {
            transform(element)
        }
}

/** Diagonal offset applied to duplicated roots, in the current scope frame. */
private val DUPLICATE_OFFSET_WORLD = Offset(16f, 16f)

/**
 * Minimum world-space distance² between consecutive freehand pen samples.
 * Samples closer than 1 world pixel are dropped — they bloat the active stroke
 * and don't change what the user sees. Squared so we can compare without sqrt.
 */
private const val MIN_PEN_POINT_DIST_SQ: Float = 1f

/** Consecutive polygon vertices closer than this are treated as duplicates. */
private const val POLYGON_POINT_EPSILON: Float = 0.5f

/**
 * World-pixel cap on the longer side of an image placed via [UseCase.insertImage].
 * Large source images (e.g. 4096×3000 screenshots) would otherwise dominate the
 * default-zoom viewport and force the user to immediately resize. 600 px feels
 * roughly notebook-size on a 1× canvas — still readable, easy to grow.
 */
private const val MAX_PLACED_EXTENT: Float = 600f

/**
 * Default world-pixel width for a freshly inserted text block. Wide enough to
 * fit a typical sentence at default font size without immediate re-wrap, and
 * narrow enough that the wrap box's edge-handle is visible inside the
 * default-zoom viewport.
 */
private const val DEFAULT_TEXT_BOX_WIDTH: Float = 240f

/**
 * Slop, in world pixels, applied to a bindable shape's AABB when deciding
 * whether an arrow endpoint counts as "dropped on" that shape. ~24 world-px is
 * enough that hand-eye inaccuracy doesn't break the connector intent but small
 * enough that distinct shapes don't compete for the same drop.
 */
private const val BINDING_HIT_TOLERANCE: Float = 24f

/** Perpendicular bend ~20% of the line length, counter-clockwise of direction. */
private fun defaultConnectorBend(start: Offset, end: Offset): Offset {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = sqrt(dx * dx + dy * dy)
    if (len < 0.5f) return Offset.Zero
    val ux = dx / len
    val uy = dy / len
    val mag = len * 0.2f
    // (-uy, ux) is the counter-clockwise perpendicular.
    return Offset(-uy * mag, ux * mag)
}

private fun ShapeType.isBindable(): Boolean = when (this) {
    ShapeType.RECTANGLE, ShapeType.CIRCLE, ShapeType.TRIANGLE, ShapeType.POLYGON -> true
    ShapeType.LINE, ShapeType.ARROW -> false
}

private fun ShapeType.isLineLike(): Boolean =
    this == ShapeType.LINE || this == ShapeType.ARROW

/** Shape types whose visual outline can be rounded at the corners. */
fun ShapeType.supportsCornerRadius(): Boolean =
    this == ShapeType.RECTANGLE || this == ShapeType.TRIANGLE
