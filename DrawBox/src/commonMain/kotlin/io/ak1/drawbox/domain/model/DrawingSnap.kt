package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** How close (in degrees) a segment must be to a snapped angle. */
internal const val ORTHOGONAL_ANGLE_SNAP_DEGREES: Float = 5f

internal enum class OrthogonalAxis { Horizontal, Vertical, Diagonal }

internal data class OrthogonalSnap(
    val axis: OrthogonalAxis,
    val point: Offset,
    val direction: Offset = Offset.Zero,
    val angleDegrees: Float = 0f,
)

/**
 * Snap a pointer to an axis through [anchor] when it is within
 * [maxAngleDegrees] of an angle the snap allows: 0/180 and 90/270 by default,
 * plus the 45° diagonals when [includeDiagonals] is true.
 */
internal fun snapOrthogonal(
    anchor: Offset,
    pointer: Offset,
    maxSnapDistance: Float,
    includeDiagonals: Boolean = false,
    maxAngleDegrees: Float = ORTHOGONAL_ANGLE_SNAP_DEGREES,
): OrthogonalSnap? {
    val dx = pointer.x - anchor.x
    val dy = pointer.y - anchor.y
    if (dx == 0f && dy == 0f) return null
    val angle = atan2(dy, dx) * 180f / PI.toFloat()
    val step = if (includeDiagonals) 45f else 90f
    val nearest = round(angle / step) * step
    if (abs(angle - nearest) > maxAngleDegrees) return null
    val radians = nearest * PI.toFloat() / 180f
    val direction = Offset(cos(radians), sin(radians))
    val along = dx * direction.x + dy * direction.y
    if (along <= 0f) return null
    val normalized = ((nearest % 360f) + 360f) % 360f
    val axis = when {
        abs(normalized % 180f) < 0.01f -> OrthogonalAxis.Horizontal
        abs(normalized % 90f) < 0.01f -> OrthogonalAxis.Vertical
        else -> OrthogonalAxis.Diagonal
    }
    val point = when (axis) {
        OrthogonalAxis.Horizontal -> Offset(pointer.x, anchor.y)
        OrthogonalAxis.Vertical -> Offset(anchor.x, pointer.y)
        OrthogonalAxis.Diagonal -> anchor + direction * along
    }
    // Keep the snap delta within the same screen-space distance budget as
    // alignment snapping to other shapes. The angle cap only prevents tiny
    // segments from snapping from far-away angles.
    val dxSnap = pointer.x - point.x
    val dySnap = pointer.y - point.y
    if (sqrt(dxSnap * dxSnap + dySnap * dySnap) > maxSnapDistance) return null
    return OrthogonalSnap(
        axis = axis,
        point = point,
        direction = direction,
        angleDegrees = normalized,
    )
}

internal data class PointerSnapResult(
    val point: Offset,
    val guides: List<AlignmentGuide> = emptyList(),
    val vertex: Offset? = null,
    val orthogonalAxis: OrthogonalAxis? = null,
)

/**
 * Shared snapping for a point being placed by a gesture: while drawing a
 * shape/line/polygon, while dragging a line or arrow endpoint, and while
 * dragging a dimension's measured point.
 *
 * Priority: an exact vertex target wins; otherwise the pointer may be
 * constrained to a snapped direction through [anchor]; alignment to other
 * shapes' edges/centres applies on the free axis when no Ctrl/Cmd grid step is
 * active; the grid step quantises the point relative to [anchor] (or
 * absolutely when there is no anchor). Alignment guides are still reported
 * when a grid point happens to coincide with a target feature.
 */
internal fun snapPointer(
    rawPoint: Offset,
    anchor: Offset?,
    targets: List<Rect>,
    vertices: List<Offset>,
    threshold: Float,
    mergeEpsilon: Float,
    gridStep: Float? = null,
    snapOrthogonal: Boolean = false,
    snapDiagonals: Boolean = false,
    gridRelativeToAnchor: Boolean = true,
    snapEnabled: Boolean = true,
): PointerSnapResult {
    if (!snapEnabled) return PointerSnapResult(point = rawPoint)
    nearestSnapVertex(rawPoint, vertices, threshold)?.let { vertex ->
        return PointerSnapResult(point = vertex, vertex = vertex)
    }

    val ortho = if (snapOrthogonal && anchor != null) {
        snapOrthogonal(
            anchor = anchor,
            pointer = rawPoint,
            maxSnapDistance = threshold,
            includeDiagonals = snapDiagonals,
        )
    } else {
        null
    }
    val base = ortho?.point ?: rawPoint

    if (gridStep != null && gridStep.isFinite() && gridStep > 0f) {
        val point = if (ortho?.axis == OrthogonalAxis.Diagonal && anchor != null) {
            // Keep the diagonal exact; snap its progress to the grid in both
            // axes (for 45° the two components are equal).
            val direction = ortho.direction
            val component = max(abs(direction.x), abs(direction.y))
            val along = (base.x - anchor.x) * direction.x +
                (base.y - anchor.y) * direction.y
            val snappedAlong = round(component * along / gridStep) * gridStep / component
            anchor + direction * snappedAlong
        } else {
            val origin = if (gridRelativeToAnchor) anchor else null
            val xOrigin = origin?.x ?: 0f
            val yOrigin = origin?.y ?: 0f
            val x = if (ortho?.axis == OrthogonalAxis.Vertical) {
                anchor!!.x
            } else {
                xOrigin + round((base.x - xOrigin) / gridStep) * gridStep
            }
            val y = if (ortho?.axis == OrthogonalAxis.Horizontal) {
                anchor!!.y
            } else {
                yOrigin + round((base.y - yOrigin) / gridStep) * gridStep
            }
            Offset(x, y)
        }
        val guides = if (targets.isEmpty()) {
            emptyList()
        } else {
            snapMovingBounds(
                moving = Rect(point, point),
                targets = targets,
                threshold = max(0.5f, mergeEpsilon),
                mergeEpsilon = mergeEpsilon,
            ).guides
        }
        return PointerSnapResult(
            point = point,
            guides = guides,
            orthogonalAxis = ortho?.axis,
        )
    }

    // A diagonal has no free axis for target alignment; its directional guide
    // carries the alignment instead. H/V constraints keep one free axis.
    if (targets.isNotEmpty() && ortho?.axis != OrthogonalAxis.Diagonal) {
        val snap = snapMovingBounds(
            moving = Rect(base, base),
            targets = targets,
            threshold = threshold,
            mergeEpsilon = mergeEpsilon,
        )
        if (ortho != null) {
            val freeX = ortho.axis == OrthogonalAxis.Horizontal
            val correction = if (freeX) {
                Offset(snap.correction.x, 0f)
            } else {
                Offset(0f, snap.correction.y)
            }
            val guides = snap.guides.filter { guide ->
                if (freeX) {
                    guide.orientation == AlignmentGuideOrientation.Vertical
                } else {
                    guide.orientation == AlignmentGuideOrientation.Horizontal
                }
            }
            if (correction != Offset.Zero || guides.isNotEmpty()) {
                return PointerSnapResult(
                    point = base + correction,
                    guides = guides,
                    orthogonalAxis = ortho.axis,
                )
            }
        } else if (snap.correction != Offset.Zero || snap.guides.isNotEmpty()) {
            return PointerSnapResult(
                point = base + snap.correction,
                guides = snap.guides,
            )
        }
    }

    return PointerSnapResult(
        point = base,
        orthogonalAxis = ortho?.axis,
    )
}

/** A full-canvas alignment line through an axis- or 45°-aligned segment. */
internal data class DirectionalGuide(
    val start: Offset,
    val end: Offset,
)

/**
 * Guide line for a line/arrow segment aligned to a multiple of 45° in world
 * space, clipped to the visible canvas so it reads as an infinite guide.
 */
internal fun orientationAlignmentGuide(
    start: Offset,
    end: Offset,
    visibleWorld: Rect,
    angleToleranceDegrees: Float = 0.25f,
): DirectionalGuide? {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val length = sqrt(dx * dx + dy * dy)
    if (length <= 0.0001f) return null
    val angle = atan2(dy, dx) * 180f / PI.toFloat()
    val nearest = round(angle / 45f) * 45f
    if (abs(angle - nearest) > angleToleranceDegrees) return null

    val ux = dx / length
    val uy = dy / length
    val mid = (start + end) * 0.5f
    var tMin = -Float.MAX_VALUE
    var tMax = Float.MAX_VALUE

    fun clip(origin: Float, direction: Float, low: Float, high: Float): Boolean {
        if (abs(direction) <= 0.000001f) return origin in low..high
        var t1 = (low - origin) / direction
        var t2 = (high - origin) / direction
        if (t1 > t2) {
            val swap = t1
            t1 = t2
            t2 = swap
        }
        tMin = max(tMin, t1)
        tMax = min(tMax, t2)
        return tMin <= tMax
    }

    if (!clip(mid.x, ux, visibleWorld.left, visibleWorld.right)) return null
    if (!clip(mid.y, uy, visibleWorld.top, visibleWorld.bottom)) return null
    if (tMax - tMin <= 0.001f) return null
    return DirectionalGuide(
        start = Offset(mid.x + ux * tMin, mid.y + uy * tMin),
        end = Offset(mid.x + ux * tMax, mid.y + uy * tMax),
    )
}

/** Straight-line length and screen-clockwise angle (0–360°) of a line/arrow. */
internal data class LineMetrics(
    val length: Float,
    val angleDegrees: Float,
)

internal fun lineMetrics(start: Offset, end: Offset): LineMetrics {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val length = sqrt(dx * dx + dy * dy)
    val angle = if (length > 0.0001f) {
        val raw = atan2(dy, dx) * 180f / PI.toFloat()
        ((raw % 360f) + 360f) % 360f
    } else {
        0f
    }
    return LineMetrics(length, angle)
}
