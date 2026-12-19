package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns a measured world length into the caption drawn on a dimension.
 * The host supplies one that applies the document's drawing scale and the
 * current UI language; the default keeps DrawBox standalone and tests stable.
 */
fun interface DimensionLabelFormatter {
    fun format(worldLength: Float): String
}

object DefaultDimensionLabelFormatter : DimensionLabelFormatter {
    override fun format(worldLength: Float): String = formatDimensionNumber(worldLength, '.')
}

/** Formats with two decimals and an explicit decimal separator. */
fun formatDimensionNumber(worldLength: Float, decimalSeparator: Char): String {
    val scaled = (abs(worldLength) * 100f + 0.5f).toDouble().toLong()
    val whole = scaled / 100
    val fraction = (scaled % 100).toString().padStart(2, '0')
    val sign = if (worldLength < 0f && scaled != 0L) "-" else ""
    return "$sign$whole$decimalSeparator$fraction"
}

/** Canonical local frame of a dimension's anchor segment. */
data class DimensionBasis(
    val tangent: Offset,
    val normal: Offset,
    val length: Float,
)

private const val EPSILON = 0.0001f

/**
 * The segment is treated as unoriented: its tangent is flipped to the reading
 * direction (rightwards, or downwards when near vertical), so captions never
 * turn upside down. The normal is the "above" side of that tangent.
 */
fun dimensionBasis(start: Offset, end: Offset): DimensionBasis {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val length = sqrt(dx * dx + dy * dy)
    if (length < EPSILON) {
        return DimensionBasis(Offset(1f, 0f), Offset(0f, -1f), 0f)
    }
    var tx = dx / length
    var ty = dy / length
    val backwards = tx < -EPSILON || (abs(tx) <= EPSILON && ty < 0f)
    if (backwards) {
        tx = -tx
        ty = -ty
    }
    val tangent = Offset(tx, ty)
    return DimensionBasis(tangent, Offset(ty, -tx), length)
}

private data class DimensionMetrics(
    val gap: Float,
    val overrun: Float,
    val arrowLength: Float,
    val arrowHalfWidth: Float,
    val captionGap: Float,
    val lineHeight: Float,
    val rotationGap: Float,
)

private fun Element.Dimension.metrics(rotationOffset: Float) = DimensionMetrics(
    gap = max(6f, strokeWidth * 2.5f),
    overrun = max(7f, strokeWidth * 2.5f),
    arrowLength = max(10f, strokeWidth * 4f),
    arrowHalfWidth = max(4f, strokeWidth * 2f),
    captionGap = max(4f, strokeWidth),
    lineHeight = max(1f, fontSize) * 1.25f,
    rotationGap = rotationOffset,
)

private fun estimatedCaptionWidth(text: String, fontSize: Float): Float =
    max(fontSize * 1.2f, text.length * fontSize * 0.62f)

/**
 * Everything needed to paint, hit-test, bound and place handles for a
 * dimension. All coordinates are in the element's parent frame.
 */
data class DimensionLayout(
    val start: Offset,
    val end: Offset,
    val tangent: Offset,
    val normal: Offset,
    val outward: Offset,
    val length: Float,
    val lineStart: Offset,
    val lineEnd: Offset,
    val visibleLineStart: Offset,
    val visibleLineEnd: Offset,
    val arrowStart: List<Offset>,
    val arrowEnd: List<Offset>,
    val legs: List<Pair<Offset, Offset>>,
    val captionText: String,
    val captionCenter: Offset,
    val defaultCaptionCenter: Offset,
    val captionAngleDegrees: Float,
    val captionWidth: Float,
    val lineHeight: Float,
    val underlineStart: Offset,
    val underlineEnd: Offset,
    val leaderStart: Offset?,
    val leaderEnd: Offset?,
    val bounds: Rect,
    val heightHandle: Offset,
    val captionHandle: Offset,
    val rotationHandle: Offset,
)

fun Element.Dimension.layout(
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
    rotationOffset: Float = 24f,
    measuredCaptionWidth: Float? = null,
): DimensionLayout {
    val basis = dimensionBasis(start, end)
    val t = basis.tangent
    val n = basis.normal
    val m = metrics(rotationOffset)
    val text = formatter.format(basis.length)
    val width = measuredCaptionWidth ?: estimatedCaptionWidth(text, fontSize)
    val lineStart = start + n * height
    val lineEnd = end + n * height
    val lineMid = (lineStart + lineEnd) * 0.5f
    val axisVector = lineEnd - lineStart
    val axisLength = sqrt(axisVector.x * axisVector.x + axisVector.y * axisVector.y)
    val axis = if (axisLength > EPSILON) {
        Offset(axisVector.x / axisLength, axisVector.y / axisLength)
    } else {
        t
    }
    val arrowLength = minOf(m.arrowLength, axisLength * 0.45f).coerceAtLeast(0.5f)
    val arrowHalf = m.arrowHalfWidth
    val visibleStart = lineStart + axis * arrowLength
    val visibleEnd = lineEnd - axis * arrowLength
    val arrowStart = listOf(
        lineStart,
        lineStart + axis * arrowLength + n * arrowHalf,
        lineStart + axis * arrowLength - n * arrowHalf,
    )
    val arrowEnd = listOf(
        lineEnd,
        lineEnd - axis * arrowLength - n * arrowHalf,
        lineEnd - axis * arrowLength + n * arrowHalf,
    )

    val heightDirection = if (height < 0f) -n else n
    val outward = heightDirection
    fun leg(anchor: Offset, linePoint: Offset): Pair<Offset, Offset> {
        val v = linePoint - anchor
        val d = sqrt(v.x * v.x + v.y * v.y)
        if (d < EPSILON) return linePoint to linePoint + heightDirection * m.overrun
        val dir = Offset(v.x / d, v.y / d)
        val begin = if (d > m.gap) anchor + dir * m.gap else linePoint
        return begin to linePoint + dir * m.overrun
    }
    val legs = listOf(leg(start, lineStart), leg(end, lineEnd))

    val defaultCenter = lineMid + outward * (m.captionGap + m.lineHeight * 0.5f)
    val captionCenter = defaultCenter + t * labelOffset.x + outward * labelOffset.y
    val captionAngle = atan2(t.y, t.x) * 180f / PI.toFloat()
    val underlineCenter = captionCenter - outward * (m.lineHeight * 0.5f - 1.5f)
    val underlineStart = underlineCenter - t * (width * 0.5f)
    val underlineEnd = underlineCenter + t * (width * 0.5f)
    val movedCaption = abs(labelOffset.x) > 0.5f || abs(labelOffset.y) > 0.5f
    val leaderStart = if (movedCaption) lineMid else null
    val leaderEnd = if (movedCaption) {
        captionCenter - outward * (m.lineHeight * 0.5f + 2f)
    } else {
        null
    }

    val rotationHandle = defaultCenter + outward * (m.lineHeight * 0.5f + m.rotationGap)

    val points = ArrayList<Offset>(16)
    points += lineStart
    points += lineEnd
    points += arrowStart
    points += arrowEnd
    legs.forEach { points += it.first; points += it.second }
    leaderStart?.let { points += it }
    leaderEnd?.let { points += it }
    val halfW = width * 0.5f
    val halfH = m.lineHeight * 0.5f
    points += captionCenter + t * halfW + outward * halfH
    points += captionCenter - t * halfW + outward * halfH
    points += captionCenter - t * halfW - outward * halfH
    points += captionCenter + t * halfW - outward * halfH
    val pad = strokeWidth * 0.5f
    val bounds = Rect(
        left = points.minOf { it.x } - pad,
        top = points.minOf { it.y } - pad,
        right = points.maxOf { it.x } + pad,
        bottom = points.maxOf { it.y } + pad,
    )

    return DimensionLayout(
        start = start,
        end = end,
        tangent = t,
        normal = n,
        outward = outward,
        length = basis.length,
        lineStart = lineStart,
        lineEnd = lineEnd,
        visibleLineStart = visibleStart,
        visibleLineEnd = visibleEnd,
        arrowStart = arrowStart,
        arrowEnd = arrowEnd,
        legs = legs,
        captionText = text,
        captionCenter = captionCenter,
        defaultCaptionCenter = defaultCenter,
        captionAngleDegrees = captionAngle,
        captionWidth = width,
        lineHeight = m.lineHeight,
        underlineStart = underlineStart,
        underlineEnd = underlineEnd,
        leaderStart = leaderStart,
        leaderEnd = leaderEnd,
        bounds = bounds,
        heightHandle = lineStart,
        // Always below the caption box, never over its glyphs. At the default
        // position this lands exactly on the line midpoint.
        captionHandle = captionCenter - outward * (m.lineHeight * 0.5f + m.captionGap),
        rotationHandle = rotationHandle,
    )
}

fun Element.Dimension.captionText(
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): String = formatter.format(distanceBetween(start, end))

private fun distanceBetween(a: Offset, b: Offset): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    return sqrt(dx * dx + dy * dy)
}

private fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
    val ab = b - a
    val lengthSquared = ab.x * ab.x + ab.y * ab.y
    if (lengthSquared < EPSILON) return distanceBetween(p, a)
    val ap = p - a
    val t = ((ap.x * ab.x + ap.y * ab.y) / lengthSquared).coerceIn(0f, 1f)
    return distanceBetween(p, a + ab * t)
}

private fun pointInTriangle(p: Offset, a: Offset, b: Offset, c: Offset): Boolean {
    fun sign(pa: Offset, pb: Offset, pc: Offset): Float =
        (pa.x - pc.x) * (pb.y - pc.y) - (pb.x - pc.x) * (pa.y - pc.y)
    val d1 = sign(p, a, b)
    val d2 = sign(p, b, c)
    val d3 = sign(p, c, a)
    val hasNeg = d1 < 0f || d2 < 0f || d3 < 0f
    val hasPos = d1 > 0f || d2 > 0f || d3 > 0f
    return !(hasNeg && hasPos)
}

/** True when the point touches a painted part of the dimension. */
fun Element.Dimension.hitTestDimension(
    point: Offset,
    tolerance: Float,
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): Boolean {
    val g = layout(formatter)
    val reach = tolerance + strokeWidth * 0.5f
    if (distanceToSegment(point, g.lineStart, g.lineEnd) <= reach) return true
    if (g.legs.any { distanceToSegment(point, it.first, it.second) <= reach }) return true
    if (g.leaderStart != null && g.leaderEnd != null &&
        distanceToSegment(point, g.leaderStart!!, g.leaderEnd!!) <= reach
    ) return true
    if (pointInTriangle(point, g.arrowStart[0], g.arrowStart[1], g.arrowStart[2])) return true
    if (pointInTriangle(point, g.arrowEnd[0], g.arrowEnd[1], g.arrowEnd[2])) return true
    val rel = point - g.captionCenter
    val along = rel.x * g.tangent.x + rel.y * g.tangent.y
    val up = rel.x * g.outward.x + rel.y * g.outward.y
    return abs(along) <= g.captionWidth * 0.5f + tolerance &&
        abs(up) <= g.lineHeight * 0.5f + tolerance
}

fun Element.Dimension.translatedDimension(delta: Offset): Element.Dimension =
    copy(start = start + delta, end = end + delta)

/**
 * Rebuilds the parameters from a rotated copy of the painted geometry, so a
 * canonical reading-direction flip never swaps the side the line sits on.
 */
private fun Element.Dimension.rebuilt(
    newStart: Offset,
    newEnd: Offset,
    newLinePoint: Offset,
    newCaptionCenter: Offset,
    newFontSize: Float = fontSize,
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): Element.Dimension {
    val basis = dimensionBasis(newStart, newEnd)
    val gap = max(4f, strokeWidth)
    val lineHeight = max(1f, newFontSize) * 1.25f
    val newHeight = dot(newLinePoint - newStart, basis.normal)
    val outward = if (newHeight < 0f) -basis.normal else basis.normal
    val newLineStart = newStart + basis.normal * newHeight
    val newLineEnd = newEnd + basis.normal * newHeight
    val defaultCenter = (newLineStart + newLineEnd) * 0.5f +
        outward * (gap + lineHeight * 0.5f)
    val rel = newCaptionCenter - defaultCenter
    val labelOffset = Offset(dot(rel, basis.tangent), dot(rel, outward))
    return copy(
        start = newStart,
        end = newEnd,
        height = newHeight,
        labelOffset = labelOffset,
        fontSize = newFontSize,
    )
}

private fun dot(a: Offset, b: Offset): Float = a.x * b.x + a.y * b.y

private fun rotate(point: Offset, pivot: Offset, degrees: Float): Offset {
    val radians = degrees * PI.toFloat() / 180f
    val c = cos(radians)
    val s = sin(radians)
    val dx = point.x - pivot.x
    val dy = point.y - pivot.y
    return Offset(pivot.x + dx * c - dy * s, pivot.y + dx * s + dy * c)
}

/** Rigidly rotate the dimension by [degrees] around [pivot]. */
fun Element.Dimension.rotatedDimension(
    degrees: Float,
    pivot: Offset,
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): Element.Dimension {
    if (degrees == 0f) return this
    val g = layout(formatter)
    return rebuilt(
        newStart = rotate(start, pivot, degrees),
        newEnd = rotate(end, pivot, degrees),
        newLinePoint = rotate(g.lineStart, pivot, degrees),
        newCaptionCenter = rotate(g.captionCenter, pivot, degrees),
    )
}

/** Rotate the dimension clockwise by an absolute angle of its baseline. */
fun Element.Dimension.withDimensionRotation(
    degrees: Float,
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): Element.Dimension {
    val current = layout(formatter).captionAngleDegrees
    return rotatedDimension(degrees - current, layout(formatter).bounds.center, formatter)
}

/** Current canonical baseline angle in degrees. */
fun Element.Dimension.dimensionAngle(): Float = dimensionBasis(start, end)
    .let { atan2(it.tangent.y, it.tangent.x) * 180f / PI.toFloat() }

/** Map the whole dimension through a bounds-to-bounds resize. */
fun Element.Dimension.resizedDimension(
    newBounds: Rect,
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): Element.Dimension {
    val g = layout(formatter)
    val old = g.bounds
    val target = newBounds
    fun map(p: Offset): Offset {
        val tx = if (old.width <= EPSILON) 0f else (p.x - old.left) / old.width
        val ty = if (old.height <= EPSILON) 0f else (p.y - old.top) / old.height
        return Offset(target.left + tx * target.width, target.top + ty * target.height)
    }
    return rebuilt(
        newStart = map(start),
        newEnd = map(end),
        newLinePoint = map(g.lineStart),
        newCaptionCenter = map(g.captionCenter),
        // Caption text keeps its readable size when a group or the element is
        // resized, just like a standalone text element.
        newFontSize = fontSize,
    )
}

/** Dragging an anchor gives it a new point; the other anchor is the caller's. */
fun Element.Dimension.withAnchor(isStart: Boolean, point: Offset): Element.Dimension =
    if (isStart) copy(start = point) else copy(end = point)

/** Set [height] from a pointer in the parent frame. */
fun Element.Dimension.withHeightAt(pointer: Offset, formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter): Element.Dimension {
    val basis = dimensionBasis(start, end)
    val raw = dot(pointer - start, basis.normal)
    val minimum = 1f
    val height = if (abs(raw) < minimum) (if (raw < 0f) -minimum else minimum) else raw
    return copy(height = height)
}

/** Set the caption offset from a pointer in the parent frame. */
fun Element.Dimension.withCaptionAt(
    pointer: Offset,
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): Element.Dimension {
    val g = layout(formatter)
    val rel = pointer - g.defaultCaptionCenter
    return copy(
        labelOffset = Offset(dot(rel, g.tangent), dot(rel, g.outward)),
    )
}

/**
 * Move the caption by a parent-frame delta. The default handle sits on the
 * line midpoint, so dragging it must shift the caption by the pointer delta
 * rather than teleport the caption onto the pointer.
 */
fun Element.Dimension.withCaptionMovedBy(
    delta: Offset,
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
): Element.Dimension {
    val g = layout(formatter)
    val next = Offset(
        labelOffset.x + dot(delta, g.tangent),
        labelOffset.y + dot(delta, g.outward),
    )
    // Near the default slot the caption snaps back and drops its leader.
    val snapped = if (abs(next.x) < 4f && abs(next.y) < 4f) Offset.Zero else next
    return copy(labelOffset = snapped)
}


private fun snapOffsetToStep(value: Float, step: Float): Float = round(value / step) * step

/**
 * Ctrl/Cmd grid snapping for an anchor drag: the moved anchor's offset from
 * the pinned opposite anchor is rounded to [step] on both axes. Mirrors how
 * resizing a shape snaps its changed width and height while pinning the
 * opposite corner.
 */
fun Element.Dimension.withGridSnappedAnchor(
    isStart: Boolean,
    pointer: Offset,
    step: Float,
): Element.Dimension {
    if (step <= 0f || !step.isFinite()) return withAnchor(isStart, pointer)
    val fixed = if (isStart) end else start
    val dx = snapOffsetToStep(pointer.x - fixed.x, step)
    val dy = snapOffsetToStep(pointer.y - fixed.y, step)
    // Never collapse both axes onto the pinned anchor.
    if (abs(dx) < 0.01f && abs(dy) < 0.01f) return withAnchor(isStart, pointer)
    return withAnchor(isStart, Offset(fixed.x + dx, fixed.y + dy))
}

/** Ctrl/Cmd grid snapping for the height handle: offset snaps to [step]. */
fun Element.Dimension.withGridSnappedHeightAt(
    pointer: Offset,
    step: Float,
): Element.Dimension {
    val candidate = withHeightAt(pointer)
    if (step <= 0f || !step.isFinite()) return candidate
    val sign = if (candidate.height < 0f) -1f else 1f
    val snapped = snapOffsetToStep(candidate.height, step).let {
        if (abs(it) < 0.01f) sign * step else it
    }
    return candidate.copy(height = snapped)
}

/** Ctrl/Cmd grid snapping for the caption handle: its offset snaps to [step]. */
fun Element.Dimension.withGridSnappedCaptionMovedBy(
    delta: Offset,
    formatter: DimensionLabelFormatter = DefaultDimensionLabelFormatter,
    step: Float,
): Element.Dimension {
    val candidate = withCaptionMovedBy(delta, formatter)
    if (step <= 0f || !step.isFinite()) return candidate
    val snapped = Offset(
        snapOffsetToStep(candidate.labelOffset.x, step),
        snapOffsetToStep(candidate.labelOffset.y, step),
    )
    return candidate.copy(
        labelOffset = if (abs(snapped.x) < 0.01f && abs(snapped.y) < 0.01f) Offset.Zero else snapped,
    )
}
