package io.ak1.drawbox.domain.usecase

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathIterator
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.PathSegment
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.ShapeType
import io.ak1.drawbox.domain.model.bounds
import io.ak1.drawbox.domain.model.polygonContours
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Boolean union of closed shape outlines, used by [UseCase.unionSelected].
 *
 * Every input shape is converted to a Compose [Path] in its parent (scope)
 * frame, its own `rotation` is baked in, and the paths are combined with
 * [PathOperation.Union]. The result is flattened back to polygon contours,
 * because the drawing model stores compound polygons (holes are represented by
 * contour nesting and the even-odd fill rule).
 *
 * Compose implements `Path.op` natively on every target: Android delegates to
 * `android.graphics.Path.op` (API 19+; the app's minSdk is 24) and
 * desktop/iOS use Skia's `makeCombining`. Ancestor group rotations are
 * intentionally not applied: the union replaces children of the same group, so
 * input and output share that group's frame.
 */

/** Shape kinds supported by Union. Triangles, lines, arrows and freeform paths are not. */
internal fun ShapeType.supportsUnion(): Boolean = when (this) {
    ShapeType.RECTANGLE, ShapeType.CIRCLE, ShapeType.POLYGON -> true
    ShapeType.TRIANGLE, ShapeType.ARROW, ShapeType.LINE -> false
}

/**
 * This shape's outline as a path in the unrotated parent frame, or null when
 * it cannot participate in a union. Rectangles honor `cornerRadius`; circles
 * and ovals keep their curved outline until the final flattening.
 */
internal fun Element.Shape.toUnionPath(): Path? {
    val rect = bounds()
    if (!rect.width.isFinite() || !rect.height.isFinite() ||
        rect.width <= 0f || rect.height <= 0f
    ) {
        return null
    }
    val path = Path()
    when (shapeType) {
        ShapeType.RECTANGLE -> {
            val radius = cornerRadius.coerceAtMost(min(rect.width, rect.height) * 0.5f)
            if (radius > 0f) {
                path.addRoundRect(RoundRect(rect, CornerRadius(radius, radius)))
            } else {
                path.addRect(rect)
            }
        }

        ShapeType.CIRCLE -> path.addOval(rect)

        ShapeType.POLYGON -> {
            val contours = polygonContours()
            if (contours.isEmpty() || contours.all { it.isEmpty() }) return null
            contours.forEach { contour ->
                if (contour.size < 2) return@forEach
                path.moveTo(contour.first().x, contour.first().y)
                for (i in 1 until contour.size) {
                    path.lineTo(contour[i].x, contour[i].y)
                }
                if (contour.size >= 3) path.close()
            }
            if (contours.size > 1) path.fillType = PathFillType.EvenOdd
        }

        ShapeType.TRIANGLE, ShapeType.ARROW, ShapeType.LINE -> return null
    }
    if (path.isEmpty) return null
    if (rotation != 0f) {
        val center = rect.center
        path.transform(
            Matrix().apply {
                resetToPivotedTransform(
                    pivotX = center.x,
                    pivotY = center.y,
                    rotationZ = rotation,
                )
            },
        )
    }
    return path
}

/**
 * Union of the given shapes' outlines, returned as flattened closed contours.
 * Null when fewer than two shapes are supplied, any shape is unsupported, or
 * the platform boolean operation fails (for example on NaN geometry).
 */
internal fun unionContours(shapes: List<Element.Shape>): List<List<Offset>>? {
    if (shapes.size < 2) return null
    var accumulated: Path? = null
    for (shape in shapes) {
        val path = shape.toUnionPath() ?: return null
        val current = accumulated
        if (current == null) {
            accumulated = path
        } else {
            val combined = Path()
            if (!combined.op(current, path, PathOperation.Union)) return null
            accumulated = combined
        }
    }
    val result = accumulated ?: return null
    if (result.isEmpty) return null
    // 0.25 world px is sub-pixel at normal zoom levels; the cap keeps very
    // large documents from exploding into tens of thousands of vertices.
    val tolerance = 0.25f
    return result.flattenContours(tolerance).takeIf { it.isNotEmpty() }
}

/** Flatten a path into closed contours, sampling quadratic/cubic curves. */
private fun Path.flattenContours(tolerance: Float): List<List<Offset>> {
    val contours = mutableListOf<List<Offset>>()
    var current = mutableListOf<Offset>()

    fun flush() {
        if (current.size >= 3) {
            val cleaned = dedupe(current)
            val ring = if (cleaned.size >= 3 &&
                distance(cleaned.first(), cleaned.last()) <= COINCIDENT_EPSILON
            ) {
                cleaned.dropLast(1)
            } else {
                cleaned
            }
            if (ring.size >= 3 && contourArea(ring) > AREA_EPSILON) {
                contours += ring
            }
        }
        current = mutableListOf()
    }

    fun append(point: Offset) {
        if (current.isNotEmpty() && distance(current.last(), point) <= COINCIDENT_EPSILON) {
            return
        }
        current.add(point)
    }

    val iterator = iterator(PathIterator.ConicEvaluation.AsQuadratics, tolerance)
    while (iterator.hasNext()) {
        val segment = iterator.next()
        val p = segment.points
        when (segment.type) {
            PathSegment.Type.Move -> {
                flush()
                if (p.size >= 2) append(Offset(p[0], p[1]))
            }
            PathSegment.Type.Line -> {
                if (p.size >= 4) {
                    append(Offset(p[0], p[1]))
                    append(Offset(p[2], p[3]))
                }
            }
            PathSegment.Type.Quadratic -> {
                if (p.size >= 6) {
                    val start = Offset(p[0], p[1])
                    val control = Offset(p[2], p[3])
                    val end = Offset(p[4], p[5])
                    append(start)
                    // Skiko reports conic arcs (circles/ovals) as Quadratic
                    // segments but keeps the rational weight; a plain
                    // quadratic has weight 0.
                    sampleRationalQuadratic(start, control, end, segment.weight, ::append)
                }
            }
            PathSegment.Type.Cubic -> {
                if (p.size >= 8) {
                    val start = Offset(p[0], p[1])
                    val c1 = Offset(p[2], p[3])
                    val c2 = Offset(p[4], p[5])
                    val end = Offset(p[6], p[7])
                    append(start)
                    sampleCubic(start, c1, c2, end, ::append)
                }
            }
            PathSegment.Type.Conic -> {
                if (p.size >= 6) {
                    val start = Offset(p[0], p[1])
                    val control = Offset(p[2], p[3])
                    val end = Offset(p[4], p[5])
                    append(start)
                    sampleRationalQuadratic(start, control, end, segment.weight, ::append)
                }
            }
            PathSegment.Type.Close, PathSegment.Type.Done -> flush()
        }
    }
    flush()
    return contours
}

/**
 * Sample a rational quadratic (conic) into points.
 *
 * Skiko's path iterator reports conic arcs — circles and ovals — as
 * [PathSegment.Type.Quadratic] while keeping the rational weight (a circle
 * quadrant uses cos 45° ≈ 0.7071). A plain quadratic carries weight 0. The
 * rational form is `((1-t)²P0 + 2w·t(1-t)·P1 + t²P2) / ((1-t)² + 2w·t(1-t) + t²)`;
 * evaluating it as an ordinary quadratic would bulge the arc outward and
 * visibly deform the circle after Union.
 */
private fun sampleRationalQuadratic(
    start: Offset,
    control: Offset,
    end: Offset,
    weight: Float,
    emit: (Offset) -> Unit,
) {
    val w = if (weight.isFinite() && weight > 0f) weight else 1f
    val length = distance(start, control) + distance(control, end)
    val steps = (length / CURVE_STEP_LENGTH).toInt().coerceIn(4, MAX_CURVE_STEPS)
    for (i in 1..steps) {
        val t = i.toFloat() / steps
        val u = 1f - t
        val a = u * u
        val b = 2f * w * u * t
        val c = t * t
        val denominator = a + b + c
        emit(
            Offset(
                (a * start.x + b * control.x + c * end.x) / denominator,
                (a * start.y + b * control.y + c * end.y) / denominator,
            ),
        )
    }
}

private fun sampleCubic(
    start: Offset,
    c1: Offset,
    c2: Offset,
    end: Offset,
    emit: (Offset) -> Unit,
) {
    val length = distance(start, c1) + distance(c1, c2) + distance(c2, end)
    val steps = (length / CURVE_STEP_LENGTH).toInt().coerceIn(4, MAX_CURVE_STEPS)
    for (i in 1..steps) {
        val t = i.toFloat() / steps
        val u = 1f - t
        val uu = u * u
        val tt = t * t
        emit(
            Offset(
                uu * u * start.x + 3f * uu * t * c1.x + 3f * u * tt * c2.x + tt * t * end.x,
                uu * u * start.y + 3f * uu * t * c1.y + 3f * u * tt * c2.y + tt * t * end.y,
            ),
        )
    }
}

private fun dedupe(points: List<Offset>): List<Offset> {
    if (points.size < 2) return points
    val out = ArrayList<Offset>(points.size)
    for (point in points) {
        if (out.isEmpty() || distance(out.last(), point) > COINCIDENT_EPSILON) {
            out.add(point)
        }
    }
    return out
}

/** Absolute area of a closed polygon ring (shoelace formula). */
internal fun contourArea(points: List<Offset>): Float {
    var twice = 0f
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        twice += a.x * b.y - b.x * a.y
    }
    return abs(twice) * 0.5f
}

private fun distance(a: Offset, b: Offset): Float {
    val dx = a.x - b.x
    val dy = a.y - b.y
    return sqrt(dx * dx + dy * dy)
}

private const val COINCIDENT_EPSILON = 0.01f
private const val AREA_EPSILON = 0.05f

/** Target length in world px between flattened curve samples. */
private const val CURVE_STEP_LENGTH = 4f

/** Upper bound on samples per curve segment; keeps the JSON small. */
private const val MAX_CURVE_STEPS = 48
