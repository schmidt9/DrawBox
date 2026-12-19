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

/**
 * Per-element geometry primitives used by selection, hit testing, and resize/
 * rotate transforms. Pure functions — no Compose UI state, no side effects.
 *
 * Coordinate model:
 *   - Element `points` are stored in unrotated (logical) space.
 *   - `bounds()` returns the axis-aligned bounding box of those points.
 *   - Rendering and hit testing apply `rotation` around `bounds().center`.
 */

/**
 * Whether Shape properties may persist an aspect-ratio lock for this element.
 * Lines, arrows and dimensions are oriented by their endpoints, so a width /
 * height ratio does not describe them.
 */
fun Element.supportsAspectLock(): Boolean = when (this) {
    is Element.Dimension -> false
    is Element.Shape -> shapeType != ShapeType.LINE && shapeType != ShapeType.ARROW
    else -> true
}

/** True when the user's persisted aspect lock applies to this element. */
fun Element.hasAspectLock(): Boolean = lockAspectRatio && supportsAspectLock()

/** Copy with the persisted aspect lock changed; unsupported elements ignore it. */
fun Element.withAspectLock(enabled: Boolean): Element {
    if (!supportsAspectLock() || lockAspectRatio == enabled) return this
    return when (this) {
        is Element.Path -> copy(lockAspectRatio = enabled).touched()
        is Element.Image -> copy(lockAspectRatio = enabled).touched()
        is Element.Text -> copy(lockAspectRatio = enabled).touched()
        is Element.Shape -> copy(lockAspectRatio = enabled).touched()
        is Element.Group -> copy(lockAspectRatio = enabled).touched()
        is Element.Dimension -> this
    }
}

/** Axis-aligned bounding box of the element in unrotated logical space. */
fun Element.bounds(): Rect = when (this) {
    is Element.Path -> pointsBounds(positions)
    is Element.Image -> pointsBounds(points)
    is Element.Group -> {
        if (children.isEmpty()) {
            Rect.Zero
        } else {
            children.map { it.visualAabb() }.reduce { acc, r -> acc.union(r) }
        }
    }
    is Element.Text -> if (hasTextBoxPaint() || textFrame?.userSized == true) {
        textBoxBounds()
    } else {
        Rect(
            left = topLeft.x,
            top = topLeft.y,
            right = topLeft.x + wrapWidth,
            bottom = topLeft.y + measuredHeight,
        )
    }
    is Element.Dimension -> layout().bounds
    is Element.Shape -> when (shapeType) {
        // A deformed circle stores its exact oval bounds; a round one is
        // defined by two diameter endpoints, so the circle extends past them.
        // The bbox is the square inscribing the circle.
        ShapeType.CIRCLE -> ellipse ?: circleBounds(points)
        ShapeType.LINE, ShapeType.ARROW -> lineArrowBounds(this)
        // Every polygon vertex is part of the rendered shape. A compound
        // polygon (boolean operation) may have several contours; all of them
        // contribute to the bounds.
        ShapeType.POLYGON -> pointsBounds(polygonContours().flatten())
        // Rectangles + triangles render from points[0] to points.last(); the
        // intermediate points (if any) are dead weight from older code that
        // appended on every drag tick. Match what the renderer actually draws.
        else -> if (points.size >= 2) {
            pointsBounds(listOf(points.first(), points.last()))
        } else {
            pointsBounds(points)
        }
    }
}

private fun Rect.union(other: Rect): Rect = Rect(
    left = min(left, other.left),
    top = min(top, other.top),
    right = max(right, other.right),
    bottom = max(bottom, other.bottom),
)

/**
 * Axis-aligned bounds of the element's rendered shape in its parent frame —
 * [bounds] with the element's own rotation applied around its center.
 */
fun Element.visualAabb(): Rect {
    val b = bounds()
    if (rotation == 0f) return b
    val corners = listOf(
        b.topLeft,
        Offset(b.right, b.top),
        b.bottomRight,
        Offset(b.left, b.bottom),
    ).map { rotateAround(it, b.center, rotation) }
    return Rect(
        left = corners.minOf { it.x },
        top = corners.minOf { it.y },
        right = corners.maxOf { it.x },
        bottom = corners.maxOf { it.y },
    )
}

/**
 * World-space union of every element's rotation-aware rendered bounds
 * ([visualAabb]), or null when [elements] is empty. Nothing is filtered:
 * callers pass [State.visibleElements] to drop hidden layers.
 */
fun contentBounds(elements: List<Element>): Rect? =
    elements.map { it.visualAabb() }.reduceOrNull { acc, rect -> acc.union(rect) }

/**
 * Closed contours that make up this shape's outline. A compound
 * [ShapeType.POLYGON] (produced by a boolean operation) stores its geometry in
 * [Element.Shape.contours]; every other shape is the single contour in
 * [Element.Shape.points].
 */
internal fun Element.Shape.polygonContours(): List<List<Offset>> =
    if (shapeType == ShapeType.POLYGON && contours.isNotEmpty()) contours else listOf(points)

private fun lineArrowBounds(shape: Element.Shape): Rect {
    if (shape.points.size < 2) return pointsBounds(shape.points)
    val start = shape.points[0]
    val end = shape.points.last()
    if (shape.bend == Offset.Zero) return pointsBounds(listOf(start, end))
    // Quadratic bezier with control = midpoint + bend stays inside the convex
    // hull of {start, end, control}, so its bbox = bbox of those three points.
    val mid = Offset((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f)
    val control = Offset(mid.x + shape.bend.x, mid.y + shape.bend.y)
    return pointsBounds(listOf(start, end, control))
}

/** Quadratic-bezier control point for a curved [ShapeType.LINE] / [ShapeType.ARROW]. */
fun Element.Shape.controlPoint(): Offset {
    val start = points[0]
    val end = points.last()
    val mid = Offset((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f)
    return Offset(mid.x + bend.x, mid.y + bend.y)
}

/** World-space point on the curve at t = 0.5 — the spot where the bend handle sits. */
fun Element.Shape.bezierMidpoint(): Offset {
    val start = points[0]
    val end = points.last()
    val mid = Offset((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f)
    return Offset(mid.x + bend.x * 0.5f, mid.y + bend.y * 0.5f)
}

/**
 * World-space attachment point for an arrow connector binding to this shape.
 *
 * Snaps to the **center of the side that faces [target]**, instead of letting
 * the connector slide along the outline:
 *
 * - **Rectangle / square / fallback**: midpoint of whichever of the four
 *   AABB edges faces [target].
 * - **Triangle**: midpoint of whichever of the three edges (right slant,
 *   bottom, left slant) the ray from the centroid toward [target] crosses.
 * - **Circle**: tangent point on the circle in [target]'s direction. Circles
 *   have no sides, so a smooth analytic point is the natural anchor.
 *
 * Rotation-aware. The shape's `rotation` is undone on [target], the anchor
 * is computed in the unrotated frame, then rotated back to world. Scale is
 * automatically handled because [bounds] reflects the post-scale points.
 *
 * Used by `propagateBindings` and `finalizeArrowBindings` so a bound arrow
 * rides the bound shape's facing side through move / resize / rotate.
 */
fun Element.Shape.connectorAnchor(target: Offset): Offset {
    val b = bounds()
    val pivot = b.center
    val localTarget = if (rotation == 0f) target
                      else rotateAround(target, pivot, -rotation)
    val localAnchor: Offset = when (shapeType) {
        ShapeType.CIRCLE -> if (ellipse != null) {
            ellipseBoundary(b, localTarget)
        } else {
            circleBoundary(pivot, b.width * 0.5f, localTarget)
        }
        ShapeType.TRIANGLE -> triangleSideMidpoint(b, localTarget)
        else -> rectSideMidpoint(b, localTarget)
    }
    return if (rotation == 0f) localAnchor
           else rotateAround(localAnchor, pivot, rotation)
}

/**
 * Midpoint of whichever AABB side faces [target]. The "facing" axis is the
 * one along which [target] escapes the box first — i.e. the larger of
 * `|dx|/halfW` vs `|dy|/halfH`.
 */
private fun rectSideMidpoint(bounds: Rect, target: Offset): Offset {
    val center = bounds.center
    val halfW = bounds.width * 0.5f
    val halfH = bounds.height * 0.5f
    val dx = target.x - center.x
    val dy = target.y - center.y
    if (dx == 0f && dy == 0f) return Offset(bounds.right, center.y)
    val fx = if (halfW > 0f) abs(dx) / halfW else Float.MAX_VALUE
    val fy = if (halfH > 0f) abs(dy) / halfH else Float.MAX_VALUE
    return if (fx >= fy) {
        Offset(if (dx > 0f) bounds.right else bounds.left, center.y)
    } else {
        Offset(center.x, if (dy > 0f) bounds.bottom else bounds.top)
    }
}

/**
 * Midpoint of whichever triangle edge the ray from the centroid toward
 * [target] crosses first. Uses the same edge order as [triangleBoundary]
 * and shares [raySegmentParam] for the intersection math.
 */
private fun triangleSideMidpoint(bounds: Rect, target: Offset): Offset {
    val apex = Offset(bounds.center.x, bounds.top)
    val br = Offset(bounds.right, bounds.bottom)
    val bl = Offset(bounds.left, bounds.bottom)
    val origin = Offset(bounds.center.x, (bounds.top + 2f * bounds.bottom) / 3f)
    val dx = target.x - origin.x
    val dy = target.y - origin.y
    if (dx == 0f && dy == 0f) {
        return Offset((apex.x + br.x) * 0.5f, (apex.y + br.y) * 0.5f)
    }
    val edges = arrayOf(apex to br, br to bl, bl to apex)
    var bestT = Float.MAX_VALUE
    var hitEdge = edges[0]
    for (edge in edges) {
        val t = raySegmentParam(origin, dx, dy, edge.first, edge.second) ?: continue
        if (t > 0f && t < bestT) {
            bestT = t
            hitEdge = edge
        }
    }
    return Offset(
        (hitEdge.first.x + hitEdge.second.x) * 0.5f,
        (hitEdge.first.y + hitEdge.second.y) * 0.5f,
    )
}

/**
 * Point on this shape's outline closest to the ray from the shape's center
 * toward [target]. Used by arrow connectors to terminate at the boundary
 * instead of sinking into the shape.
 *
 * - Circle: exact analytic boundary at radius.
 * - Triangle: ray intersected against the three actual edges; the slanted
 *   sides return a point on the slant, not the AABB.
 * - Rectangle / fallback: AABB boundary along the ray.
 *
 * Note: this slides along the outline. For connector binding, prefer
 * [connectorAnchor] which snaps to side midpoints and respects rotation.
 */
fun Element.Shape.boundaryPointToward(target: Offset): Offset {
    val b = bounds()
    val center = b.center
    return when (shapeType) {
        ShapeType.CIRCLE -> if (ellipse != null) {
            ellipseBoundary(b, target)
        } else {
            circleBoundary(center, b.width * 0.5f, target)
        }
        ShapeType.TRIANGLE -> triangleBoundary(b, target)
        else -> rectBoundary(b, target)
    }
}

private fun circleBoundary(center: Offset, radius: Float, target: Offset): Offset {
    val dx = target.x - center.x
    val dy = target.y - center.y
    val len = sqrt(dx * dx + dy * dy)
    if (len < 0.5f) return Offset(center.x + radius, center.y)
    return Offset(center.x + dx / len * radius, center.y + dy / len * radius)
}

/** Point where the ray from the ellipse center toward [target] crosses the outline. */
private fun ellipseBoundary(bounds: Rect, target: Offset): Offset {
    val center = bounds.center
    val rx = bounds.width * 0.5f
    val ry = bounds.height * 0.5f
    val dx = target.x - center.x
    val dy = target.y - center.y
    if (rx <= 0f || ry <= 0f) return center
    val norm = sqrt((dx / rx) * (dx / rx) + (dy / ry) * (dy / ry))
    if (norm < 1e-4f) return Offset(bounds.right, center.y)
    return Offset(center.x + dx / norm, center.y + dy / norm)
}

private fun rectBoundary(bounds: Rect, target: Offset): Offset {
    val center = bounds.center
    val dx = target.x - center.x
    val dy = target.y - center.y
    if (dx == 0f && dy == 0f) return Offset(bounds.right, center.y)
    // Largest t ≤ 1 with center + t*(dx, dy) still inside the box.
    val tx = if (dx != 0f) {
        val edge = if (dx > 0f) bounds.right else bounds.left
        (edge - center.x) / dx
    } else Float.MAX_VALUE
    val ty = if (dy != 0f) {
        val edge = if (dy > 0f) bounds.bottom else bounds.top
        (edge - center.y) / dy
    } else Float.MAX_VALUE
    val t = min(tx, ty).coerceAtLeast(0f)
    return Offset(center.x + t * dx, center.y + t * dy)
}

private fun triangleBoundary(bounds: Rect, target: Offset): Offset {
    // Isosceles triangle drawn with apex at top-center; vertices match DrawBox's
    // drawTriangle path. The centroid is height/6 below the AABB center.
    val apex = Offset(bounds.center.x, bounds.top)
    val br = Offset(bounds.right, bounds.bottom)
    val bl = Offset(bounds.left, bounds.bottom)
    val origin = Offset(bounds.center.x, (bounds.top + 2f * bounds.bottom) / 3f)
    val dx = target.x - origin.x
    val dy = target.y - origin.y
    if (dx == 0f && dy == 0f) return apex
    val edges = arrayOf(apex to br, br to bl, bl to apex)
    var bestT = Float.MAX_VALUE
    var hit = apex
    for ((a, b) in edges) {
        val t = raySegmentParam(origin, dx, dy, a, b) ?: continue
        if (t > 0f && t < bestT) {
            bestT = t
            hit = Offset(origin.x + t * dx, origin.y + t * dy)
        }
    }
    return hit
}

/**
 * Solve `origin + t*(dx, dy) = segA + s*(segB - segA)` for `t`. Returns `t` if
 * `s ∈ [0, 1]` and `t > 0`, else null. Used for triangle boundary intersection.
 */
private fun raySegmentParam(
    origin: Offset,
    dx: Float,
    dy: Float,
    segA: Offset,
    segB: Offset,
): Float? {
    val sx = segB.x - segA.x
    val sy = segB.y - segA.y
    val denom = dx * sy - dy * sx
    if (kotlin.math.abs(denom) < 1e-6f) return null
    val ox = segA.x - origin.x
    val oy = segA.y - origin.y
    val t = (ox * sy - oy * sx) / denom
    val s = (ox * dy - oy * dx) / denom
    if (t <= 0f) return null
    if (s !in 0f..1f) return null
    return t
}

private fun circleBounds(points: List<Offset>): Rect {
    if (points.size < 2) return pointsBounds(points)
    val start = points[0]
    val end = points.last()
    val cx = (start.x + end.x) * 0.5f
    val cy = (start.y + end.y) * 0.5f
    val dx = end.x - start.x
    val dy = end.y - start.y
    val radius = sqrt(dx * dx + dy * dy) * 0.5f
    return Rect(cx - radius, cy - radius, cx + radius, cy + radius)
}

private fun pointsBounds(points: List<Offset>): Rect {
    if (points.isEmpty()) return Rect(0f, 0f, 0f, 0f)
    var minX = points[0].x
    var minY = points[0].y
    var maxX = minX
    var maxY = minY
    for (i in 1 until points.size) {
        val p = points[i]
        if (p.x < minX) minX = p.x
        if (p.y < minY) minY = p.y
        if (p.x > maxX) maxX = p.x
        if (p.y > maxY) maxY = p.y
    }
    return Rect(minX, minY, maxX, maxY)
}

/**
 * Hit test against a world-space point. Inverse-rotates the point into the
 * element's logical space, then applies a per-type test that accounts for
 * stroke width and the provided pick tolerance.
 */
fun Element.hitTest(point: Offset, tolerance: Float = 8f): Boolean {
    val b = bounds()
    val local = if (rotation == 0f) point else rotateAround(point, b.center, -rotation)
    return when (this) {
        is Element.Path -> hitTestPath(this, local, tolerance)
        is Element.Shape -> hitTestShape(this, local, b, tolerance)
        is Element.Image -> b.inflate(tolerance).contains(local)
        is Element.Text -> b.inflate(tolerance).contains(local)
        is Element.Dimension -> hitTestDimension(local, tolerance)
        is Element.Group -> children.any { it.hitTest(local, tolerance) }
    }
}

private fun hitTestPath(path: Element.Path, p: Offset, tolerance: Float): Boolean {
    val samples = path.samples
    if (samples.isEmpty()) return false
    if (samples.size == 1) {
        return distance(samples[0].position, p) <= tolerance + samples[0].width * 0.5f
    }
    for (i in 0 until samples.size - 1) {
        val a = samples[i]
        val b = samples[i + 1]
        // Per-segment hit radius widens with the local stroke (taking the
        // average of the two endpoint widths), so variable-pressure strokes
        // are pickable where they're visually thick.
        val hitRadius = tolerance + ((a.width + b.width) * 0.5f) * 0.5f
        if (distanceToSegment(p, a.position, b.position) <= hitRadius) return true
    }
    return false
}

private fun hitTestShape(
    shape: Element.Shape,
    p: Offset,
    bounds: Rect,
    tolerance: Float,
): Boolean {
    val hitRadius = tolerance + shape.strokeWidth * 0.5f
    // A compound polygon may keep an empty `points` fallback in malformed
    // files; its contours are still hittable.
    if (shape.points.size < 2 && shape.contours.isEmpty()) return false
    val start = shape.points.firstOrNull() ?: Offset.Zero
    val end = shape.points.lastOrNull() ?: start
    return when (shape.shapeType) {
        ShapeType.RECTANGLE -> {
            if (shape.hasFill) {
                bounds.inflate(hitRadius).contains(p)
            } else {
                val outer = bounds.inflate(hitRadius)
                val inner = bounds.deflate(hitRadius)
                outer.contains(p) && !inner.contains(p)
            }
        }
        ShapeType.CIRCLE -> {
            val oval = shape.ellipse
            if (oval != null) {
                // Normalized radial distance: 1 is the outline. The tolerance
                // is converted with the smaller radius, which is conservative
                // on the flatter sides of a very elongated oval.
                val rx = max(oval.width * 0.5f, 0.5f)
                val ry = max(oval.height * 0.5f, 0.5f)
                val nx = (p.x - oval.center.x) / rx
                val ny = (p.y - oval.center.y) / ry
                val d = sqrt(nx * nx + ny * ny)
                val toleranceUnits = hitRadius / min(rx, ry)
                if (shape.hasFill) {
                    d <= 1f + toleranceUnits
                } else {
                    abs(d - 1f) <= toleranceUnits
                }
            } else {
                val center = Offset(
                    (start.x + end.x) * 0.5f,
                    (start.y + end.y) * 0.5f,
                )
                val radius = distance(start, end) * 0.5f
                val d = distance(p, center)
                if (shape.hasFill) {
                    d <= radius + hitRadius
                } else {
                    abs(d - radius) <= hitRadius
                }
            }
        }
        ShapeType.TRIANGLE -> {
            val w = abs(end.x - start.x)
            val h = abs(end.y - start.y)
            val tl = Offset(min(start.x, end.x), min(start.y, end.y))
            val apex = Offset(tl.x + w * 0.5f, tl.y)
            val br = Offset(tl.x + w, tl.y + h)
            val bl = Offset(tl.x, tl.y + h)
            if (shape.hasFill) {
                pointInTriangle(p, apex, br, bl)
            } else {
                distanceToSegment(p, apex, br) <= hitRadius ||
                    distanceToSegment(p, br, bl) <= hitRadius ||
                    distanceToSegment(p, bl, apex) <= hitRadius
            }
        }
        ShapeType.LINE, ShapeType.ARROW -> {
            if (shape.bend == Offset.Zero) {
                distanceToSegment(p, start, end) <= hitRadius
            } else {
                val control = shape.controlPoint()
                distanceToQuadraticBezier(p, start, control, end) <= hitRadius
            }
        }
        ShapeType.POLYGON -> {
            // Compound polygons are filled with the even-odd rule: a point is
            // inside when an odd number of contours contain it. This makes
            // nested contours holes and separate contours disjoint parts.
            val contours = shape.polygonContours()
            val edges = contours.flatMap { polygonEdges(it) }
            if (shape.hasFill) {
                val inside = contours.count {
                    it.size >= 3 && pointInPolygon(p, it)
                } % 2 == 1
                inside || edges.any { (a, b) -> distanceToSegment(p, a, b) <= hitRadius }
            } else {
                edges.any { (a, b) -> distanceToSegment(p, a, b) <= hitRadius }
            }
        }
    }
}

private fun polygonEdges(vertices: List<Offset>): List<Pair<Offset, Offset>> =
    vertices.indices.map { i -> vertices[i] to vertices[(i + 1) % vertices.size] }

/**
 * Ray-casting point-in-polygon test. Vertices are treated as a closed loop.
 */
private fun pointInPolygon(p: Offset, vertices: List<Offset>): Boolean {
    if (vertices.size < 3) return false
    var inside = false
    var j = vertices.lastIndex
    for (i in vertices.indices) {
        val vi = vertices[i]
        val vj = vertices[j]
        val crosses = (vi.y > p.y) != (vj.y > p.y) &&
            p.x < (vj.x - vi.x) * (p.y - vi.y) / (vj.y - vi.y) + vi.x
        if (crosses) inside = !inside
        j = i
    }
    return inside
}

private fun distanceToQuadraticBezier(p: Offset, p0: Offset, p1: Offset, p2: Offset): Float {
    // Sample the curve at N points and approximate by closest sample distance.
    // 24 samples is plenty for sub-pixel hit-tests at typical view scales.
    val steps = 24
    var best = Float.MAX_VALUE
    var i = 0
    while (i <= steps) {
        val t = i.toFloat() / steps
        val u = 1f - t
        val x = u * u * p0.x + 2f * u * t * p1.x + t * t * p2.x
        val y = u * u * p0.y + 2f * u * t * p1.y + t * t * p2.y
        val dx = p.x - x
        val dy = p.y - y
        val d2 = dx * dx + dy * dy
        if (d2 < best) best = d2
        i++
    }
    return sqrt(best)
}

/** Topmost element under `point`, picked by descending zIndex. */
fun topmostHit(elements: List<Element>, point: Offset, tolerance: Float = 8f): Element? {
    return elements
        .sortedByDescending { it.zIndex }
        .firstOrNull { it.hitTest(point, tolerance) }
}

/** Translate all points by `delta`. Rotation unchanged. */
fun Element.translate(delta: Offset): Element = when (this) {
    is Element.Path -> copy(
        samples = samples.map { it.copy(position = it.position + delta) },
    ).touched()
    is Element.Shape -> copy(
        points = points.map { it + delta },
        contours = contours.map { contour -> contour.map { it + delta } },
        fillGradient = fillGradient?.translated(delta),
        ellipse = ellipse?.translate(delta.x, delta.y),
    ).touched()
    is Element.Image -> copy(points = points.map { it + delta }).touched()
    is Element.Text -> copy(
        topLeft = topLeft + delta,
        // A framed block (Visio import) carries its frame along when the user
        // moves it; otherwise the next height sync would snap it back.
        textFrame = textFrame?.copy(top = textFrame.top + delta.y),
    ).touched()
    is Element.Dimension -> translatedDimension(delta)
    is Element.Group -> copy(children = children.map { it.translate(delta) }).touched()
}

/**
 * Scale points so the bounding box matches `newBounds`. For two-point shapes
 * this snaps start/end to the new bbox corners (preserving orientation of the
 * original drag direction). For freedraw paths every point is scaled linearly.
 * Rotation unchanged.
 *
 * Resizing a **group** also scales the font size of its text descendants by the
 * horizontal axis factor, so a composed diagram keeps its text proportions
 * instead of leaving tiny labels inside enlarged shapes. Text size follows the
 * width (the same dimension the Visio templates derive their fonts from), and
 * the text's wrap box already scales with width, so the labels cannot overflow
 * horizontally. A height-only resize leaves the font alone. The rule is stable
 * under repeated edge resizes — shrinking and then re-enlarging the same edge
 * restores the original font. Resizing a standalone text still keeps its font
 * size (resize edits the box frame and wrap width). Stroke widths and path
 * sample widths are never scaled.
 */
fun Element.withBounds(newBounds: Rect): Element {
    // A group's own resize scales every text inside it; the factor is computed
    // once at the root and propagated unchanged through nested groups so it is
    // not compounded at each level.
    val textScale = if (this is Element.Group) {
        val target = newBounds.normalized().minSize(1f)
        val old = bounds()
        val scaleX = if (old.width > 0f) target.width / old.width else 1f
        scaleX.takeIf { it.isFinite() && it > 0f } ?: 1f
    } else {
        1f
    }
    return withBounds(newBounds, textScale)
}

private fun Element.withBounds(newBounds: Rect, textScale: Float): Element {
    val safeBounds = newBounds.normalized().minSize(1f)
    return when (this) {
        is Element.Path -> {
            // Scale spatial positions to the new bbox. Sample widths are NOT
            // scaled — pen pressure is a property of how the user drew the
            // stroke, not of the canvas zoom; preserving per-sample width
            // keeps the visual character of the original stroke after resize.
            val mapped = scalePoints(positions, bounds(), safeBounds)
            copy(samples = samples.mapIndexed { i, s -> s.copy(position = mapped[i]) }).touched()
        }
        is Element.Image -> copy(
            points = listOf(safeBounds.topLeft, safeBounds.bottomRight),
        ).touched()
        is Element.Group -> {
            val old = bounds()
            copy(
                children = children.map { child ->
                    val cb = child.bounds()
                    child.withBounds(
                        Rect(
                            mapCorner(cb.topLeft, old, safeBounds),
                            mapCorner(cb.bottomRight, old, safeBounds),
                        ),
                        textScale,
                    )
                },
            ).touched()
        }
        // A standalone text resize edits both extents: width via wrapWidth and
        // height via a user-sized frame. The frame keeps its vertical alignment
        // (TOP for unframed text, the imported alignment for framed text), so
        // the glyph block stays anchored while the box around it is resized.
        // Measured height still follows layout; it may exceed the frame, and
        // textBoxBounds keeps the overflowing text visible. Text inside a
        // resized group also scales its font by [textScale].
        is Element.Text -> {
            val nextFontSize = if (textScale == 1f) {
                fontSize
            } else {
                (fontSize * textScale).coerceAtLeast(1f)
            }
            val nextMeasuredHeight = if (textScale == 1f) {
                measuredHeight
            } else {
                (measuredHeight * textScale).coerceAtLeast(1f)
            }
            val alignment = effectiveVerticalAlignment
            val frame = TextFrame(
                top = safeBounds.top,
                height = safeBounds.height,
                verticalAlignment = alignment,
                userSized = true,
            )
            val framedY = when (alignment) {
                TextVerticalAlignment.TOP -> frame.top
                TextVerticalAlignment.MIDDLE ->
                    frame.top + (frame.height - nextMeasuredHeight) * 0.5f
                TextVerticalAlignment.BOTTOM ->
                    frame.top + frame.height - nextMeasuredHeight
            }
            copy(
                topLeft = Offset(safeBounds.left, framedY),
                wrapWidth = safeBounds.width,
                fontSize = nextFontSize,
                measuredHeight = nextMeasuredHeight,
                textFrame = frame,
                verticalAlignment = alignment,
            ).touched()
        }
        is Element.Shape -> {
            val old = bounds()
            val resized = when (shapeType) {
                ShapeType.CIRCLE -> resizeCircle(this, safeBounds)
                ShapeType.POLYGON -> copy(
                    points = scalePoints(points, old, safeBounds),
                    contours = contours.map { scalePoints(it, old, safeBounds) },
                )
                else -> {
                    if (points.size < 2) {
                        copy(points = listOf(safeBounds.topLeft, safeBounds.bottomRight))
                    } else {
                        // Map (start, end) into the new bbox, preserving which corner
                        // each point originally landed on.
                        copy(
                            points = listOf(
                                mapCorner(points[0], old, safeBounds),
                                mapCorner(points.last(), old, safeBounds),
                            ),
                        )
                    }
                }
            }
            resized.copy(
                fillGradient = fillGradient?.mapped(old, safeBounds),
            ).touched()
        }
        is Element.Dimension -> resizedDimension(safeBounds)
    }
}

private fun resizeCircle(shape: Element.Shape, newBounds: Rect): Element.Shape {
    val maxSide = max(newBounds.width, newBounds.height).coerceAtLeast(1f)
    val square = abs(newBounds.width - newBounds.height) <= 0.01f * maxSide
    val newCenter = newBounds.center
    if (square) {
        // Round again. The diameter direction is preserved so the visual
        // orientation encoded by the two points survives a resize.
        val newRadius = newBounds.width * 0.5f
        val start = shape.points.firstOrNull() ?: Offset.Zero
        val end = shape.points.lastOrNull() ?: start
        val dx = end.x - start.x
        val dy = end.y - start.y
        val len = sqrt(dx * dx + dy * dy)
        val dirX = if (len > 0f) dx / len else 1f
        val dirY = if (len > 0f) dy / len else 0f
        val hx = dirX * newRadius
        val hy = dirY * newRadius
        return shape.copy(
            points = listOf(
                Offset(newCenter.x - hx, newCenter.y - hy),
                Offset(newCenter.x + hx, newCenter.y + hy),
            ),
            ellipse = null,
        )
    }
    // Deformed by an edge handle: an axis-aligned oval. The stored points
    // stay a coherent horizontal diameter for consumers that only read the
    // two endpoints; [Element.Shape.ellipse] is the authoritative geometry.
    val rx = newBounds.width * 0.5f
    return shape.copy(
        points = listOf(
            Offset(newCenter.x - rx, newCenter.y),
            Offset(newCenter.x + rx, newCenter.y),
        ),
        ellipse = newBounds,
    )
}

private fun mapCorner(p: Offset, from: Rect, to: Rect): Offset {
    val tx = if (from.width <= 0f) 0f else (p.x - from.left) / from.width
    val ty = if (from.height <= 0f) 0f else (p.y - from.top) / from.height
    return Offset(to.left + tx * to.width, to.top + ty * to.height)
}

private fun scalePoints(points: List<Offset>, from: Rect, to: Rect): List<Offset> {
    if (points.isEmpty()) return points
    return points.map { mapCorner(it, from, to) }
}

/** Shift gradient endpoints with the shape's points. */
private fun ShapeGradient.translated(delta: Offset): ShapeGradient =
    copy(start = start + delta, end = end + delta)

/** Map gradient endpoints through the same normalized bounds map as the points. */
internal fun ShapeGradient.mapped(from: Rect, to: Rect): ShapeGradient =
    copy(
        start = mapCorner(start, from, to),
        end = mapCorner(end, from, to),
    )

/** Absolute rotation in degrees. */
fun Element.withRotation(degrees: Float): Element = when (this) {
    is Element.Path -> copy(rotation = degrees).touched()
    is Element.Shape -> copy(rotation = degrees).touched()
    is Element.Image -> copy(rotation = degrees).touched()
    is Element.Text -> copy(rotation = degrees).touched()
    is Element.Dimension -> withDimensionRotation(degrees)
    is Element.Group -> copy(rotation = degrees).touched()
}

/**
 * Compose a parent rotation of [degrees] around [pivot] into this element's
 * rendered transform, returning an equivalent standalone element. Used when a
 * rotated group is ungrouped. Exact for nested groups: geometry is translated
 * so the composed rotation center is preserved, and the angle is added.
 */
fun Element.bakedIntoParent(pivot: Offset, degrees: Float): Element {
    if (degrees == 0f) return this
    if (this is Element.Dimension) return rotatedDimension(degrees, pivot)
    val delta = rotateAround(bounds().center, pivot, degrees) - bounds().center
    return translate(delta).withRotation(rotation + degrees)
}

/**
 * Compute new bounds when dragging [handle] of [originalBounds] to world-space
 * pointer [pointer]. The opposite corner / edge midpoint stays anchored in
 * **world** space, even when the element is rotated.
 *
 * The math: with a rotation θ around the bbox center, applying the local-space
 * handle drag shifts the bbox center from C_old to C_new. Without correction
 * the opposite anchor (fixed in local space) drifts in world space by
 * `R_θ(C_new − C_old) − (C_new − C_old)`. We translate the new bounds by
 * `(I − R_θ)(C_old − C_new)` to cancel that drift.
 */
fun resizeBounds(
    originalBounds: Rect,
    rotation: Float,
    handle: ResizeHandle,
    pointer: Offset,
    minSize: Float = 1f,
): Rect {
    val centerOld = originalBounds.center
    val localPointer = if (rotation == 0f) pointer
                       else rotateAround(pointer, centerOld, -rotation)
    val newBoundsLocal = applyHandleDrag(originalBounds, handle, localPointer, minSize)
    if (rotation == 0f) return newBoundsLocal

    val centerNew = newBoundsLocal.center
    val deltaCenter = Offset(centerOld.x - centerNew.x, centerOld.y - centerNew.y)
    val rotatedDelta = rotateAround(deltaCenter, Offset.Zero, rotation)
    val shift = Offset(deltaCenter.x - rotatedDelta.x, deltaCenter.y - rotatedDelta.y)
    return Rect(
        left = newBoundsLocal.left + shift.x,
        top = newBoundsLocal.top + shift.y,
        right = newBoundsLocal.right + shift.x,
        bottom = newBoundsLocal.bottom + shift.y,
    )
}

/**
 * Move the edges owned by [handle] to [p] without letting any edge cross its
 * opposite edge: each axis keeps at least [minSize] (capped at the original
 * dimension so already-tiny elements are not forced to grow). This stops a
 * drag past the opposite edge from flipping the element inside out.
 */
private fun applyHandleDrag(
    rect: Rect,
    handle: ResizeHandle,
    p: Offset,
    minSize: Float = 1f,
): Rect {
    val safeMin = if (minSize.isFinite() && minSize > 0f) minSize else 1f
    val minW = min(safeMin, rect.width)
    val minH = min(safeMin, rect.height)
    return when (handle) {
        ResizeHandle.TopLeft -> Rect(
            min(p.x, rect.right - minW),
            min(p.y, rect.bottom - minH),
            rect.right,
            rect.bottom,
        )
        ResizeHandle.Top -> Rect(
            rect.left,
            min(p.y, rect.bottom - minH),
            rect.right,
            rect.bottom,
        )
        ResizeHandle.TopRight -> Rect(
            rect.left,
            min(p.y, rect.bottom - minH),
            max(p.x, rect.left + minW),
            rect.bottom,
        )
        ResizeHandle.Right -> Rect(
            rect.left,
            rect.top,
            max(p.x, rect.left + minW),
            rect.bottom,
        )
        ResizeHandle.BottomRight -> Rect(
            rect.left,
            rect.top,
            max(p.x, rect.left + minW),
            max(p.y, rect.top + minH),
        )
        ResizeHandle.Bottom -> Rect(
            rect.left,
            rect.top,
            rect.right,
            max(p.y, rect.top + minH),
        )
        ResizeHandle.BottomLeft -> Rect(
            min(p.x, rect.right - minW),
            rect.top,
            rect.right,
            max(p.y, rect.top + minH),
        )
        ResizeHandle.Left -> Rect(
            min(p.x, rect.right - minW),
            rect.top,
            rect.right,
            rect.bottom,
        )
    }
}

/**
 * Type-aware variant of [resizeBounds]. The returned bounds is sized so that
 * `element.withBounds(returnedBounds).bounds() == returnedBounds` — i.e., no
 * second-pass snapping inside [withBounds] can shift the result.
 *
 * For circles, edge handles resize freely and deform the shape into an oval
 * anchored at the un-dragged edge; corner handles keep the current aspect
 * ratio anchored at the opposite corner (1:1 while the shape is round).
 * Corner handles also lock the original aspect ratio for other shapes, groups
 * and images; edge handles remain free. The rotation shift is then applied to
 * keep that anchor's WORLD position fixed.
 */
fun resizeBoundsForElement(
    element: Element,
    handle: ResizeHandle,
    pointer: Offset,
    minSize: Float = 1f,
    snapStep: Float? = null,
): Rect {
    val originalBounds = element.bounds()
    val rotation = element.rotation
    val centerOld = originalBounds.center
    val localPointer = if (rotation == 0f) pointer
                       else rotateAround(pointer, centerOld, -rotation)
    val raw = applyHandleDrag(originalBounds, handle, localPointer, minSize)
    val constrained = constrainBoundsForType(element, handle, raw, originalBounds, minSize)
    val finalBounds = if (snapStep != null && snapStep.isFinite() && snapStep > 0f) {
        snapBoundsDimensions(
            element = element,
            handle = handle,
            constrained = constrained,
            raw = raw,
            original = originalBounds,
            minSize = minSize,
            step = snapStep,
        )
    } else {
        constrained
    }
    if (rotation == 0f) return finalBounds

    val centerNew = finalBounds.center
    val deltaCenter = Offset(centerOld.x - centerNew.x, centerOld.y - centerNew.y)
    val rotatedDelta = rotateAround(deltaCenter, Offset.Zero, rotation)
    val shift = Offset(deltaCenter.x - rotatedDelta.x, deltaCenter.y - rotatedDelta.y)
    return Rect(
        left = finalBounds.left + shift.x,
        top = finalBounds.top + shift.y,
        right = finalBounds.right + shift.x,
        bottom = finalBounds.bottom + shift.y,
    )
}

/**
 * Snap the dimensions changed by [handle] to multiples of [step] while keeping
 * the opposite edge/corner anchored. Aspect-locked corner resizes snap their
 * dominant axis to [step] and round the proportional counterpart to whole
 * pixels, so the result stays proportional without a fractional readout.
 */
private fun snapBoundsDimensions(
    element: Element,
    handle: ResizeHandle,
    constrained: Rect,
    raw: Rect,
    original: Rect,
    minSize: Float,
    step: Float,
): Rect {
    val corner = handle == ResizeHandle.TopLeft || handle == ResizeHandle.TopRight ||
        handle == ResizeHandle.BottomLeft || handle == ResizeHandle.BottomRight
    val defaultCornerAspect = corner && when (element) {
        is Element.Shape, is Element.Group, is Element.Image -> true
        else -> false
    }
    val aspectLocked = defaultCornerAspect || element.hasAspectLock()
    val safeMin = if (minSize.isFinite() && minSize > 0f) minSize else 1f
    val minW = min(safeMin, original.width)
    val minH = min(safeMin, original.height)

    if (aspectLocked && original.width > 0f && original.height > 0f &&
        constrained.width > 0f && constrained.height > 0f
    ) {
        val minScale = max(minW / original.width, minH / original.height)
        val anchor = anchorLocalForHandle(handle, original)
        if (corner) {
            val scaleX = raw.width / original.width
            val scaleY = raw.height / original.height
            val widthDominates = abs(scaleX - 1f) >= abs(scaleY - 1f)
            val chosen = if (widthDominates) {
                snapDimensionToStep(constrained.width, step, minW) / original.width
            } else {
                snapDimensionToStep(constrained.height, step, minH) / original.height
            }
            val safeScale = max(chosen, minScale)
            val width = max(round(original.width * safeScale), minW)
            val height = max(round(original.height * safeScale), minH)
            return when (handle) {
                ResizeHandle.TopLeft ->
                    Rect(anchor.x - width, anchor.y - height, anchor.x, anchor.y)
                ResizeHandle.TopRight ->
                    Rect(anchor.x, anchor.y - height, anchor.x + width, anchor.y)
                ResizeHandle.BottomLeft ->
                    Rect(anchor.x - width, anchor.y, anchor.x, anchor.y + height)
                else ->
                    Rect(anchor.x, anchor.y, anchor.x + width, anchor.y + height)
            }
        }
        // Persisted lock on an edge handle: the dragged dimension snaps to the
        // grid and the perpendicular dimension follows the locked ratio.
        val horizontal = handle == ResizeHandle.Left || handle == ResizeHandle.Right
        val chosenScale = if (horizontal) {
            snapDimensionToStep(constrained.width, step, minW) / original.width
        } else {
            snapDimensionToStep(constrained.height, step, minH) / original.height
        }
        val safeScale = max(chosenScale, minScale)
        val width = original.width * safeScale
        val height = original.height * safeScale
        return when (handle) {
            ResizeHandle.Left ->
                Rect(anchor.x - width, anchor.y - height * 0.5f, anchor.x, anchor.y + height * 0.5f)
            ResizeHandle.Right ->
                Rect(anchor.x, anchor.y - height * 0.5f, anchor.x + width, anchor.y + height * 0.5f)
            ResizeHandle.Top ->
                Rect(anchor.x - width * 0.5f, anchor.y - height, anchor.x + width * 0.5f, anchor.y)
            ResizeHandle.Bottom ->
                Rect(anchor.x - width * 0.5f, anchor.y, anchor.x + width * 0.5f, anchor.y + height)
            else -> constrained
        }
    }

    val changesWidth = handle != ResizeHandle.Top && handle != ResizeHandle.Bottom
    val changesHeight = handle != ResizeHandle.Left && handle != ResizeHandle.Right
    val width = if (changesWidth) {
        snapDimensionToStep(constrained.width, step, minW)
    } else {
        constrained.width
    }
    val height = if (changesHeight) {
        snapDimensionToStep(constrained.height, step, minH)
    } else {
        constrained.height
    }
    val anchor = anchorLocalForHandle(handle, original)
    var left = constrained.left
    var right = constrained.right
    if (changesWidth) {
        when (handle) {
            ResizeHandle.TopLeft, ResizeHandle.BottomLeft, ResizeHandle.Left -> {
                right = anchor.x
                left = right - width
            }
            ResizeHandle.TopRight, ResizeHandle.BottomRight, ResizeHandle.Right -> {
                left = anchor.x
                right = left + width
            }
        }
    }
    var top = constrained.top
    var bottom = constrained.bottom
    if (changesHeight) {
        when (handle) {
            ResizeHandle.TopLeft, ResizeHandle.TopRight, ResizeHandle.Top -> {
                bottom = anchor.y
                top = bottom - height
            }
            ResizeHandle.BottomLeft, ResizeHandle.BottomRight, ResizeHandle.Bottom -> {
                top = anchor.y
                bottom = top + height
            }
        }
    }
    return Rect(left, top, right, bottom)
}

private fun snapDimensionToStep(value: Float, step: Float, minValue: Float): Float =
    max(round(value / step) * step, minValue)

private fun constrainBoundsForType(
    element: Element,
    handle: ResizeHandle,
    raw: Rect,
    original: Rect,
    minSize: Float,
): Rect {
    val corner = handle == ResizeHandle.TopLeft || handle == ResizeHandle.TopRight ||
        handle == ResizeHandle.BottomLeft || handle == ResizeHandle.BottomRight
    // Corner handles keep a shape's, group's or image's aspect ratio by
    // default; the persisted lock also applies aspect preservation to edge
    // handles and to text/path corners.
    val defaultCornerAspect = corner && (element is Element.Shape ||
        element is Element.Group || element is Element.Image)
    if (!defaultCornerAspect && !element.hasAspectLock()) return raw
    return if (corner) {
        constrainCornerAspectRatio(handle, raw, original, minSize)
    } else {
        constrainEdgeAspectRatio(handle, raw, original, minSize)
    }
}

/** Edge resize under a locked aspect ratio: anchors the opposite edge centre. */
private fun constrainEdgeAspectRatio(
    handle: ResizeHandle,
    raw: Rect,
    original: Rect,
    minSize: Float,
): Rect {
    if (original.width <= 0f || original.height <= 0f) return raw
    val safeMin = if (minSize.isFinite() && minSize > 0f) minSize else 1f
    val horizontal = handle == ResizeHandle.Left || handle == ResizeHandle.Right
    val scale = if (horizontal) raw.width / original.width else raw.height / original.height
    val minScale = max(
        min(safeMin, original.width) / original.width,
        min(safeMin, original.height) / original.height,
    )
    val safeScale = scale.coerceAtLeast(minScale)
    val width = original.width * safeScale
    val height = original.height * safeScale
    val anchor = anchorLocalForHandle(handle, original)
    return when (handle) {
        ResizeHandle.Left ->
            Rect(anchor.x - width, anchor.y - height * 0.5f, anchor.x, anchor.y + height * 0.5f)
        ResizeHandle.Right ->
            Rect(anchor.x, anchor.y - height * 0.5f, anchor.x + width, anchor.y + height * 0.5f)
        ResizeHandle.Top ->
            Rect(anchor.x - width * 0.5f, anchor.y - height, anchor.x + width * 0.5f, anchor.y)
        ResizeHandle.Bottom ->
            Rect(anchor.x - width * 0.5f, anchor.y, anchor.x + width * 0.5f, anchor.y + height)
        else -> raw
    }
}

/**
 * Proportional corner resize: follows the axis with the larger relative change,
 * keeps the opposite corner anchored, and never lets either side fall below
 * [minSize] (capped at each original dimension so already-tiny elements are
 * not forced to grow).
 */
private fun constrainCornerAspectRatio(
    handle: ResizeHandle,
    raw: Rect,
    original: Rect,
    minSize: Float,
): Rect {
    if (original.width <= 0f || original.height <= 0f) return raw
    val safeMin = if (minSize.isFinite() && minSize > 0f) minSize else 1f
    val scaleX = raw.width / original.width
    val scaleY = raw.height / original.height
    val scale = if (abs(scaleX - 1f) >= abs(scaleY - 1f)) scaleX else scaleY
    val minScale = max(
        min(safeMin, original.width) / original.width,
        min(safeMin, original.height) / original.height,
    )
    val safeScale = scale.coerceAtLeast(minScale)
    val width = original.width * safeScale
    val height = original.height * safeScale
    val anchor = anchorLocalForHandle(handle, original)
    return when (handle) {
        ResizeHandle.TopLeft -> Rect(anchor.x - width, anchor.y - height, anchor.x, anchor.y)
        ResizeHandle.TopRight -> Rect(anchor.x, anchor.y - height, anchor.x + width, anchor.y)
        ResizeHandle.BottomLeft -> Rect(anchor.x - width, anchor.y, anchor.x, anchor.y + height)
        else -> Rect(anchor.x, anchor.y, anchor.x + width, anchor.y + height)
    }
}

/** Local-space anchor point that must stay fixed when [handle] is dragged. */
private fun anchorLocalForHandle(handle: ResizeHandle, bounds: Rect): Offset = when (handle) {
    ResizeHandle.TopLeft -> Offset(bounds.right, bounds.bottom)
    ResizeHandle.Top -> Offset(bounds.center.x, bounds.bottom)
    ResizeHandle.TopRight -> Offset(bounds.left, bounds.bottom)
    ResizeHandle.Right -> Offset(bounds.left, bounds.center.y)
    ResizeHandle.BottomRight -> Offset(bounds.left, bounds.top)
    ResizeHandle.Bottom -> Offset(bounds.center.x, bounds.top)
    ResizeHandle.BottomLeft -> Offset(bounds.right, bounds.top)
    ResizeHandle.Left -> Offset(bounds.right, bounds.center.y)
}

/**
 * Angle in degrees from `center` to `pointer` measured from the positive x-axis,
 * clockwise positive (matching Compose's rotation direction).
 */
fun angleFromCenter(center: Offset, pointer: Offset): Float {
    val rad = atan2(pointer.y - center.y, pointer.x - center.x)
    return rad * (180f / PI.toFloat())
}

/** Rotation step (degrees) used while rotation snapping is active. */
const val ROTATION_SNAP_STEP_DEGREES: Float = 5f

/**
 * Round [degrees] to the nearest multiple of [step], so rotation proceeds in
 * equal increments and lands on exact angles such as 45° and 90°. An angle
 * already between steps snaps to the nearest one first (e.g. 37° → 35°), then
 * continues 40°, 45°, …
 */
fun snapRotationDegrees(
    degrees: Float,
    step: Float = ROTATION_SNAP_STEP_DEGREES,
): Float = round(degrees / step) * step

/**
 * Whole degrees in `0..359` for a rotation readout. Wraps negative and
 * multi-turn angles; a value that rounds up to 360 displays as 0.
 */
fun rotationDegreesForDisplay(degrees: Float): Int {
    if (!degrees.isFinite()) return 0
    val rounded = round(degrees.mod(360f)).toInt()
    return if (rounded == 360) 0 else rounded
}

// ---------- Geometry helpers ----------

internal fun distance(a: Offset, b: Offset): Float {
    val dx = a.x - b.x
    val dy = a.y - b.y
    return sqrt(dx * dx + dy * dy)
}

private fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lengthSq = dx * dx + dy * dy
    if (lengthSq == 0f) return distance(p, a)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSq).coerceIn(0f, 1f)
    val projX = a.x + t * dx
    val projY = a.y + t * dy
    val ex = p.x - projX
    val ey = p.y - projY
    return sqrt(ex * ex + ey * ey)
}

private fun pointInTriangle(p: Offset, a: Offset, b: Offset, c: Offset): Boolean {
    val s1 = sign(p, a, b)
    val s2 = sign(p, b, c)
    val s3 = sign(p, c, a)
    val hasNeg = s1 < 0 || s2 < 0 || s3 < 0
    val hasPos = s1 > 0 || s2 > 0 || s3 > 0
    return !(hasNeg && hasPos)
}

private fun sign(p: Offset, a: Offset, b: Offset): Float =
    (p.x - b.x) * (a.y - b.y) - (a.x - b.x) * (p.y - b.y)

/** Rotate `point` around `pivot` by `degrees` (counter-clockwise positive). */
internal fun rotateAround(point: Offset, pivot: Offset, degrees: Float): Offset {
    if (degrees == 0f) return point
    val rad = degrees * (PI.toFloat() / 180f)
    val s = sin(rad)
    val c = cos(rad)
    val dx = point.x - pivot.x
    val dy = point.y - pivot.y
    return Offset(
        pivot.x + dx * c - dy * s,
        pivot.y + dx * s + dy * c,
    )
}

internal fun Rect.normalized(): Rect = Rect(
    left = min(left, right),
    top = min(top, bottom),
    right = max(left, right),
    bottom = max(top, bottom),
)

internal fun Rect.minSize(min: Float): Rect {
    val w = max(width, min)
    val h = max(height, min)
    return Rect(left, top, left + w, top + h)
}
