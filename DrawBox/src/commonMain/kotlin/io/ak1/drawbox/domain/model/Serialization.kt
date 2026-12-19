@file:OptIn(ExperimentalEncodingApi::class)

package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Host-supplied storage for image bytes when documents are serialized with
 * external image resources instead of inline Base64.
 *
 * [refFor] must be deterministic for the same bytes: the reference participates
 * in the serialized document and is used for change detection. [bytesFor]
 * resolves a reference produced by [refFor] (or stored in a document).
 */
interface ImageResourceCodec {
    fun refFor(bytes: ByteArray): String
    fun bytesFor(ref: String): ByteArray
}

/** Thrown when a document references image bytes the supplied codec cannot resolve. */
class ImageResourceMissingException(val ref: String) :
    IllegalArgumentException("Image resource \"$ref\" is missing.")

fun Color.toHexString(): String {
    val r = (red * 255).toInt().toString(16).padStart(2, '0')
    val g = (green * 255).toInt().toString(16).padStart(2, '0')
    val b = (blue * 255).toInt().toString(16).padStart(2, '0')
    val a = (alpha * 255).toInt().toString(16).padStart(2, '0')
    return "#$r$g$b$a"
}

fun String.toColor(): Color {
    val hex = this.removePrefix("#")
    return if (hex.length == 8) {
        val r = hex.substring(0, 2).toInt(16) / 255f
        val g = hex.substring(2, 4).toInt(16) / 255f
        val b = hex.substring(4, 6).toInt(16) / 255f
        val a = hex.substring(6, 8).toInt(16) / 255f
        Color(r, g, b, a)
    } else {
        Color.Black
    }
}

fun Offset.toJsonString(): String = "${x},${y}"

fun Rect.toJsonString(): String = "$left,$top,$right,$bottom"

/** Parses `"left,top,right,bottom"`; malformed or non-finite input yields null. */
fun String.toRectOrNull(): Rect? {
    val parts = split(",")
    if (parts.size != 4) return null
    val values = parts.map { it.trim().toFloatOrNull() ?: return null }
    if (values.any { !it.isFinite() }) return null
    return Rect(values[0], values[1], values[2], values[3])
}

fun String.toOffset(): Offset {
    val parts = this.split(",")
    return if (parts.size == 2) {
        Offset(parts[0].toFloat(), parts[1].toFloat())
    } else {
        Offset.Zero
    }
}

/** Parses `"x,y"`; malformed or non-finite input yields null. */
private fun String.toOffsetOrNull(): Offset? {
    val parts = split(",")
    if (parts.size != 2) return null
    val x = parts[0].trim().toFloatOrNull() ?: return null
    val y = parts[1].trim().toFloatOrNull() ?: return null
    if (!x.isFinite() || !y.isFinite()) return null
    return Offset(x, y)
}

/**
 * Parses compound-polygon contours. Malformed points are dropped and rings
 * with fewer than three valid vertices are discarded, so a corrupted entry
 * degrades to the legacy single-contour [ElementDto.points] path.
 */
private fun List<List<String>>?.toContoursOrEmpty(): List<List<Offset>> =
    orEmpty().mapNotNull { ring ->
        ring.mapNotNull { it.toOffsetOrNull() }.takeIf { it.size >= 3 }
    }

private fun List<Offset>.absoluteArea(): Float {
    if (size < 3) return 0f
    var twice = 0f
    for (i in indices) {
        val a = this[i]
        val b = this[(i + 1) % size]
        twice += a.x * b.y - b.x * a.y
    }
    return kotlin.math.abs(twice) * 0.5f
}

/**
 * Encode a [Element.PathSample] as a comma-separated string. Chosen over a
 * JSON-object form to keep PEN strokes (which can have thousands of samples)
 * small on the wire.
 *
 * Length-adaptive: only emits fields that carry signal.
 *   - 3 parts: "x,y,w"            — position + width only
 *   - 4 parts: "x,y,w,t"          — adds tilt
 *   - 5 parts: "x,y,w,t,a"        — adds tilt + azimuth
 *
 * When only azimuth is present (tilt null), tilt is emitted as the literal
 * `_` so positional parsing stays unambiguous.
 */
fun Element.PathSample.toJsonString(): String {
    val base = "${position.x},${position.y},${width}"
    if (tilt == null && azimuth == null) return base
    val t = tilt?.toString() ?: "_"
    return if (azimuth == null) "$base,$t" else "$base,$t,${azimuth}"
}

fun String.toPathSample(fallbackWidth: Float): Element.PathSample {
    val parts = this.split(",")
    fun parseTilt(s: String): Float? = if (s == "_") null else s.toFloatOrNull()
    return when (parts.size) {
        5 -> Element.PathSample(
            position = Offset(parts[0].toFloat(), parts[1].toFloat()),
            width = parts[2].toFloat(),
            tilt = parseTilt(parts[3]),
            azimuth = parts[4].toFloatOrNull(),
        )
        4 -> Element.PathSample(
            position = Offset(parts[0].toFloat(), parts[1].toFloat()),
            width = parts[2].toFloat(),
            tilt = parseTilt(parts[3]),
        )
        3 -> Element.PathSample(
            position = Offset(parts[0].toFloat(), parts[1].toFloat()),
            width = parts[2].toFloat(),
        )
        2 -> Element.PathSample(
            position = Offset(parts[0].toFloat(), parts[1].toFloat()),
            width = fallbackWidth,
        )
        else -> Element.PathSample(Offset.Zero, fallbackWidth)
    }
}

fun ShapeType.toTypeString(): String = when (this) {
    ShapeType.RECTANGLE -> "RECTANGLE"
    ShapeType.CIRCLE -> "CIRCLE"
    ShapeType.TRIANGLE -> "TRIANGLE"
    ShapeType.ARROW -> "ARROW"
    ShapeType.LINE -> "LINE"
    ShapeType.POLYGON -> "POLYGON"
}

fun String.toShapeType(): ShapeType = when (this) {
    "RECTANGLE" -> ShapeType.RECTANGLE
    "CIRCLE" -> ShapeType.CIRCLE
    "TRIANGLE" -> ShapeType.TRIANGLE
    "ARROW" -> ShapeType.ARROW
    "LINE" -> ShapeType.LINE
    "POLYGON" -> ShapeType.POLYGON
    else -> ShapeType.RECTANGLE
}

fun StrokeStyle.toWireString(): String = name

fun String?.toStrokeStyle(): StrokeStyle = when (this) {
    "DASHED" -> StrokeStyle.DASHED
    "DOTTED" -> StrokeStyle.DOTTED
    else -> StrokeStyle.SOLID
}

private fun ShapeGradient.toGradientDto(): ShapeGradientDto = ShapeGradientDto(
    start = start.toJsonString(),
    end = end.toJsonString(),
    stops = stops.map { GradientStopDto(offset = it.offset, color = it.color.toHexString()) },
)

private fun ShapeGradientDto.toShapeGradient(): ShapeGradient = ShapeGradient(
    start = start.toOffset(),
    end = end.toOffset(),
    stops = stops.map { GradientStop(offset = it.offset, color = it.color.toColor()) },
)

@kotlinx.serialization.Serializable
data class GradientStopDto(
    val offset: Float,
    /** Stop color as 8-digit `#RRGGBBAA`. */
    val color: String,
)

@kotlinx.serialization.Serializable
data class ShapeGradientDto(
    /** Gradient start, encoded as "x,y". */
    val start: String,
    /** Gradient end, encoded as "x,y". */
    val end: String,
    val stops: List<GradientStopDto>,
)

/**
 * Wire format for one [TextRun]: a sparse style override over a substring.
 * Null fields inherit the block-level text style. Absent on legacy documents.
 */
@kotlinx.serialization.Serializable
data class TextRunDto(
    val start: Int,
    val end: Int,
    val fontFamilyKey: String? = null,
    val fontSize: Float? = null,
    /** Explicit `false` overrides a bold base; null inherits. */
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    /** `LEFT`, `CENTER`, or `RIGHT`; applies to the whole paragraph. */
    val alignment: String? = null,
)

data class ElementDto(
    val id: String,
    val type: String,
    val zIndex: Int,
    /**
     * Shape / image position list, encoded as "x,y" strings. Empty for Path
     * elements — paths use [samples] instead so per-sample widths are
     * colocated. For Image, this is `[topLeft, bottomRight]`.
     */
    val points: List<String>,
    val strokeColor: String,
    val strokeWidth: Float,
    val alpha: Float? = null,
    val shapeType: String? = null,
    /** Shape fill, or the Text box background; null/absent means unfilled. */
    val fillColor: String? = null,
    /** Optional linear gradient fill; overrides [fillColor] when present. */
    val fillGradient: ShapeGradientDto? = null,
    val rotation: Float? = null,
    val cornerRadius: Float? = null,
    val strokeStyle: String? = null,
    val bend: String? = null,
    /**
     * Axis-aligned oval bounds (`"left,top,right,bottom"`) for a CIRCLE
     * deformed by an edge-handle resize. Absent keeps the round circle from
     * [points]. Only meaningful for `shapeType = "CIRCLE"`.
     */
    val ellipse: String? = null,
    val startBinding: String? = null,
    val endBinding: String? = null,
    val createdAt: Long? = null,
    val modifiedAt: Long? = null,
    /**
     * Path sample list, encoded as "x,y,w" strings. One entry per stroke
     * sample. Only set for `type = "Path"`; null on Shape / Image DTOs.
     */
    val samples: List<String>? = null,
    /**
     * Tri-state Shape stroke toggle. `null` (omitted) and `true` both mean
     * "draw stroke" so legacy exports keep rendering; `false` skips the
     * stroke pass entirely (fill-only shapes).
     */
    val strokeEnabled: Boolean? = null,
    /**
     * Raw encoded image payload, base64-encoded. Only set for Image
     * elements when no [ImageResourceCodec] is supplied. Used by the
     * single-page [DrawingSerializer]; resource-backed page documents store
     * [imageRef] instead.
     */
    val imageData: String? = null,
    /**
     * External image resource reference for Image elements. Only set when
     * serializing with an [ImageResourceCodec]; mutually exclusive with
     * [imageData].
     */
    val imageRef: String? = null,
    /** Source image's intrinsic pixel width. Only set for Image elements. */
    val intrinsicWidth: Float? = null,
    /** Source image's intrinsic pixel height. Only set for Image elements. */
    val intrinsicHeight: Float? = null,
    /** Render-time alpha for Image / Text elements (0.0..1.0). */
    val opacity: Float? = null,
    /** Raw text content. Only set for Text elements. */
    val text: String? = null,
    /** Logical font family key resolved by the host's font registry. */
    val fontFamilyKey: String? = null,
    /** Em size in world pixels. */
    val fontSize: Float? = null,
    /** Horizontal alignment inside the wrap box: `LEFT`, `CENTER`, or `RIGHT`. */
    val alignment: String? = null,
    /**
     * World-space top-left corner of a text element's wrap box, encoded as
     * `"x,y"`. Only set for Text elements; Shape / Path / Image use the
     * existing `points` field.
     */
    val textTopLeft: String? = null,
    /** World-space wrap width for a text element. */
    val wrapWidth: Float? = null,
    /** Bold text flag; absent/null means normal weight. */
    val bold: Boolean? = null,
    /** Italic text flag; absent/null means upright. */
    val italic: Boolean? = null,
    /** Inline style overrides over substrings; absent for uniform text. */
    val runs: List<TextRunDto>? = null,
    /**
     * Optional line-height multiplier applied to the font size (Visio
     * `SpLine = -1.2` becomes `1.2`). Absent/null keeps the platform default.
     */
    val lineHeightMultiplier: Float? = null,
    /** Optional fixed text frame top, in world pixels. */
    val textFrameTop: Float? = null,
    /** Optional fixed text frame height, in world pixels. */
    val textFrameHeight: Float? = null,
    /** Vertical alignment inside the text frame: `TOP`, `MIDDLE`, `BOTTOM`. */
    val textVerticalAlignment: String? = null,
    /** Present/true when the frame was created by resizing the text box. */
    val textFrameUserSized: Boolean? = null,
    /** Optional text-box border color as 8-digit `#RRGGBBAA`; absent = no border. */
    val borderColor: String? = null,
    /** Optional text-box border width in world pixels. */
    val borderWidth: Float? = null,
    /**
     * Nested children of a `"Group"` element, in the group's local coordinate
     * frame. Null/absent on leaf elements and in legacy files.
     */
    val children: List<ElementDto>? = null,
    /**
     * Compound outline of a [ShapeType.POLYGON] produced by a boolean
     * operation, one `"x,y"` point list per closed contour. Absent/null keeps
     * the single contour in [points]. Filled with the even-odd rule, so nested
     * contours are holes. Additive optional field (format version unchanged):
     * older readers drop it and render only the largest contour in [points].
     */
    val contours: List<List<String>>? = null,
    /** Signed offset from the measured segment to the dimension line. */
    val dimensionHeight: Float? = null,
    /** Caption offset within the dimension's local frame, encoded as `"x,y"`. */
    val dimensionLabelOffset: String? = null,
    /** Auto-assigned display name; absent in legacy files. */
    val name: String? = null,
    /** Owning layer id; null/absent when the element is unattached. */
    val layerId: String? = null,
    /** Persisted Shape properties "lock aspect ratio" switch. */
    val lockAspectRatio: Boolean? = null,
)

fun Element.toDto(imageCodec: ImageResourceCodec? = null): ElementDto = when (this) {
    is Element.Path -> ElementDto(
        id = id,
        type = "Path",
        zIndex = zIndex,
        points = emptyList(),
        samples = samples.map { it.toJsonString() },
        strokeColor = strokeColor.toHexString(),
        strokeWidth = strokeWidth,
        alpha = alpha,
        rotation = rotation.takeIf { it != 0f },
        strokeStyle = strokeStyle.toWireString().takeIf { strokeStyle != StrokeStyle.SOLID },
        createdAt = createdAt.takeIf { it != 0L },
        modifiedAt = modifiedAt.takeIf { it != 0L },
        name = name.takeIf { it.isNotBlank() },
        layerId = layerId,
        lockAspectRatio = lockAspectRatio.takeIf { it },
    )
    is Element.Image -> ElementDto(
        id = id,
        type = "Image",
        zIndex = zIndex,
        points = points.map { it.toJsonString() },
        // Image has no stroke; emit zeros so the field's contract (always
        // present) is preserved. Loader ignores them.
        strokeColor = "#00000000",
        strokeWidth = 0f,
        rotation = rotation.takeIf { it != 0f },
        createdAt = createdAt.takeIf { it != 0L },
        modifiedAt = modifiedAt.takeIf { it != 0L },
        imageData = if (imageCodec == null) Base64.encode(bytes) else null,
        imageRef = imageCodec?.refFor(bytes),
        intrinsicWidth = intrinsicSize.width,
        intrinsicHeight = intrinsicSize.height,
        opacity = opacity.takeIf { it != 1f },
        name = name.takeIf { it.isNotBlank() },
        layerId = layerId,
        lockAspectRatio = lockAspectRatio.takeIf { it },
    )
    is Element.Text -> ElementDto(
        id = id,
        type = "Text",
        zIndex = zIndex,
        // Text geometry moved off the `points` list onto dedicated wire
        // fields (textTopLeft + wrapWidth). measuredHeight is intentionally
        // not serialized — it's renderer-cached and refreshed on load by
        // the first SyncTextMeasuredHeight pass.
        points = emptyList(),
        // Text has no stroke; reuse strokeColor as the wire slot for the
        // text color so legacy readers still parse a meaningful value.
        // The dedicated `text` / `fontSize` fields below carry the rest.
        strokeColor = color.toHexString(),
        strokeWidth = 0f,
        rotation = rotation.takeIf { it != 0f },
        createdAt = createdAt.takeIf { it != 0L },
        modifiedAt = modifiedAt.takeIf { it != 0L },
        text = text,
        fontFamilyKey = fontFamilyKey,
        fontSize = fontSize,
        alignment = alignment.name,
        opacity = opacity.takeIf { it != 1f },
        textTopLeft = topLeft.toJsonString(),
        wrapWidth = wrapWidth,
        bold = true.takeIf { bold },
        italic = true.takeIf { italic },
        runs = runs.map {
            TextRunDto(
                start = it.start,
                end = it.end,
                fontFamilyKey = it.fontFamilyKey,
                fontSize = it.fontSize,
                bold = it.bold,
                italic = it.italic,
                alignment = it.alignment?.name,
            )
        }.takeIf { it.isNotEmpty() },
        lineHeightMultiplier = lineHeightMultiplier,
        textFrameTop = textFrame?.top,
        textFrameHeight = textFrame?.height,
        // Shared wire slot: framed text stores its frame alignment; unframed
        // text stores a non-TOP preference (TOP is the implicit default).
        textVerticalAlignment = (textFrame?.verticalAlignment
            ?: verticalAlignment.takeIf { it != TextVerticalAlignment.TOP })?.name,
        textFrameUserSized = textFrame?.userSized?.takeIf { it },
        fillColor = backgroundColor?.toHexString(),
        borderColor = borderColor?.toHexString(),
        borderWidth = borderWidth.takeIf { it.isFinite() && it != 1f },
        name = name.takeIf { it.isNotBlank() },
        layerId = layerId,
        lockAspectRatio = lockAspectRatio.takeIf { it },
    )
    is Element.Shape -> ElementDto(
        id = id,
        type = "Shape",
        zIndex = zIndex,
        shapeType = shapeType.toTypeString(),
        points = points.map { it.toJsonString() },
        strokeColor = strokeColor.toHexString(),
        strokeWidth = strokeWidth,
        fillColor = fillColor?.toHexString(),
        fillGradient = fillGradient?.toGradientDto(),
        rotation = rotation.takeIf { it != 0f },
        cornerRadius = cornerRadius.takeIf { it != 0f },
        strokeStyle = strokeStyle.toWireString().takeIf { strokeStyle != StrokeStyle.SOLID },
        bend = bend.toJsonString().takeIf { bend != Offset.Zero },
        ellipse = ellipse?.toJsonString(),
        startBinding = startBinding,
        endBinding = endBinding,
        createdAt = createdAt.takeIf { it != 0L },
        modifiedAt = modifiedAt.takeIf { it != 0L },
        strokeEnabled = false.takeIf { !strokeEnabled },
        name = name.takeIf { it.isNotBlank() },
        layerId = layerId,
        lockAspectRatio = lockAspectRatio.takeIf { it },
        contours = if (shapeType == ShapeType.POLYGON && contours.size > 1) {
            contours.map { contour -> contour.map { it.toJsonString() } }
        } else {
            null
        },
    )
    is Element.Dimension -> ElementDto(
        id = id,
        type = "Dimension",
        zIndex = zIndex,
        points = listOf(start.toJsonString(), end.toJsonString()),
        strokeColor = strokeColor.toHexString(),
        strokeWidth = strokeWidth,
        fontSize = fontSize,
        bold = true.takeIf { bold },
        dimensionHeight = height,
        dimensionLabelOffset = labelOffset.takeIf { it != Offset.Zero }?.toJsonString(),
        createdAt = createdAt.takeIf { it != 0L },
        modifiedAt = modifiedAt.takeIf { it != 0L },
        name = name.takeIf { it.isNotBlank() },
        layerId = layerId,
        lockAspectRatio = lockAspectRatio.takeIf { it },
    )
    is Element.Group -> ElementDto(
        id = id,
        type = "Group",
        zIndex = zIndex,
        points = emptyList(),
        // Groups paint nothing; emit neutral values for the required fields.
        strokeColor = "#00000000",
        strokeWidth = 0f,
        rotation = rotation.takeIf { it != 0f },
        createdAt = createdAt.takeIf { it != 0L },
        modifiedAt = modifiedAt.takeIf { it != 0L },
        children = children.map { it.toDto(imageCodec) },
        name = name.takeIf { it.isNotBlank() },
        layerId = layerId,
        lockAspectRatio = lockAspectRatio.takeIf { it },
    )
}

fun ElementDto.toElement(imageCodec: ImageResourceCodec? = null): Element = when (type) {
    "Path" -> Element.Path(
        id = id,
        // Prefer the new `samples` wire format; fall back to the legacy
        // `points` field so old exports keep loading. Legacy points get a
        // uniform width = strokeWidth.
        samples = (samples?.map { it.toPathSample(fallbackWidth = strokeWidth) }
            ?: points.map { Element.PathSample(it.toOffset(), strokeWidth) }),
        strokeColor = strokeColor.toColor(),
        strokeWidth = strokeWidth,
        alpha = alpha ?: 1f,
        zIndex = zIndex,
        rotation = rotation ?: 0f,
        strokeStyle = strokeStyle.toStrokeStyle(),
        createdAt = createdAt ?: 0L,
        modifiedAt = modifiedAt ?: createdAt ?: 0L,
        name = name ?: "",
        layerId = layerId,
        lockAspectRatio = lockAspectRatio ?: false,
    )
    "Image" -> Element.Image(
        id = id,
        bytes = when {
            imageRef != null -> imageCodec?.bytesFor(imageRef)
                ?: throw ImageResourceMissingException(imageRef)
            imageData != null -> Base64.decode(imageData)
            else -> ByteArray(0)
        },
        intrinsicSize = Size(
            intrinsicWidth ?: 0f,
            intrinsicHeight ?: 0f,
        ),
        points = points.map { it.toOffset() },
        opacity = opacity ?: 1f,
        zIndex = zIndex,
        rotation = rotation ?: 0f,
        createdAt = createdAt ?: 0L,
        modifiedAt = modifiedAt ?: createdAt ?: 0L,
        name = name ?: "",
        layerId = layerId,
        lockAspectRatio = lockAspectRatio ?: false,
    )
    "Text" -> {
        val resolvedText = text ?: ""
        val resolvedFontSize = fontSize ?: 24f
        // Prefer the dedicated `textTopLeft` / `wrapWidth` fields; fall back
        // to the first/last of `points` for any (in-development) JSON that
        // predates the two-piece text geometry.
        val resolvedTopLeft = textTopLeft?.toOffset()
            ?: points.firstOrNull()?.toOffset()
            ?: Offset.Zero
        val resolvedWrapWidth = wrapWidth ?: run {
            val pts = points.map { it.toOffset() }
            if (pts.size >= 2) pts.last().x - pts.first().x else 240f
        }
        val baseStyle = TextBlockStyle(
            fontFamilyKey = fontFamilyKey ?: io.ak1.drawbox.domain.model.DEFAULT_FONT_FAMILY_KEY,
            fontSize = resolvedFontSize,
            bold = bold == true,
            italic = italic == true,
            alignment = when (alignment) {
                "CENTER" -> io.ak1.drawbox.domain.model.TextAlignment.CENTER
                "RIGHT" -> io.ak1.drawbox.domain.model.TextAlignment.RIGHT
                else -> io.ak1.drawbox.domain.model.TextAlignment.LEFT
            },
            lineHeightMultiplier = lineHeightMultiplier,
        )
        val hasTextFrame = textFrameTop != null && textFrameHeight != null &&
            textFrameTop.isFinite() && textFrameHeight.isFinite() &&
            textFrameHeight > 0f
        // Legacy framed documents without an alignment defaulted to MIDDLE;
        // unframed text naturally defaults to TOP.
        val parsedVerticalAlignment = when (textVerticalAlignment) {
            "TOP" -> TextVerticalAlignment.TOP
            "MIDDLE" -> TextVerticalAlignment.MIDDLE
            "BOTTOM" -> TextVerticalAlignment.BOTTOM
            else -> if (hasTextFrame) TextVerticalAlignment.MIDDLE else TextVerticalAlignment.TOP
        }
        val parsedTextFrame = if (hasTextFrame) {
            TextFrame(
                top = textFrameTop!!,
                height = textFrameHeight!!,
                verticalAlignment = parsedVerticalAlignment,
                userSized = textFrameUserSized == true,
            )
        } else {
            null
        }
        Element.Text(
            id = id,
            text = resolvedText,
            fontFamilyKey = baseStyle.fontFamilyKey,
            fontSize = resolvedFontSize,
            color = strokeColor.toColor(),
            alignment = baseStyle.alignment,
            topLeft = resolvedTopLeft,
            wrapWidth = resolvedWrapWidth.coerceAtLeast(1f),
            // Single-line guess — the renderer's first layout pass dispatches
            // SyncTextMeasuredHeight to bring this to the actual rendered
            // height on the next frame.
            measuredHeight = (
                resolvedFontSize * (lineHeightMultiplier ?: 1.2f)
                ).coerceAtLeast(resolvedFontSize),
            opacity = opacity ?: 1f,
            zIndex = zIndex,
            rotation = rotation ?: 0f,
            createdAt = createdAt ?: 0L,
            modifiedAt = modifiedAt ?: createdAt ?: 0L,
            name = name ?: "",
            layerId = layerId,
            lockAspectRatio = lockAspectRatio ?: false,
            bold = baseStyle.bold,
            italic = baseStyle.italic,
            runs = normalizeTextRuns(
                text = resolvedText,
                runs = runs.orEmpty().mapNotNull { it.toTextRunOrNull() },
                base = baseStyle,
            ),
            lineHeightMultiplier = lineHeightMultiplier,
            textFrame = parsedTextFrame,
            verticalAlignment = parsedVerticalAlignment,
            backgroundColor = fillColor?.toColor(),
            borderColor = borderColor?.toColor(),
            borderWidth = borderWidth?.takeIf { it.isFinite() && it > 0f } ?: 1f,
        )
    }
    "Shape" -> {
        val parsedContours = contours.toContoursOrEmpty()
        Element.Shape(
            id = id,
            shapeType = shapeType?.toShapeType() ?: ShapeType.RECTANGLE,
            // `points` is authored as the largest outer contour when compound
            // contours are present; recompute it so a hand-edited file stays
            // consistent with `polygonContours()`.
            points = if (parsedContours.isNotEmpty()) {
                parsedContours.maxBy { it.absoluteArea() }
            } else {
                points.map { it.toOffset() }
            },
            strokeColor = strokeColor.toColor(),
            fillColor = fillColor?.toColor(),
            fillGradient = fillGradient?.toShapeGradient(),
            strokeEnabled = strokeEnabled ?: true,
            strokeWidth = strokeWidth,
            zIndex = zIndex,
            rotation = rotation ?: 0f,
            cornerRadius = cornerRadius ?: 0f,
            strokeStyle = strokeStyle.toStrokeStyle(),
            bend = bend?.toOffset() ?: Offset.Zero,
            ellipse = ellipse?.toRectOrNull(),
            startBinding = startBinding,
            endBinding = endBinding,
            createdAt = createdAt ?: 0L,
            modifiedAt = modifiedAt ?: createdAt ?: 0L,
            name = name ?: "",
            layerId = layerId,
            lockAspectRatio = lockAspectRatio ?: false,
            contours = parsedContours,
        )
    }
    "Dimension" -> {
        val anchors = points.map { it.toOffset() }
        val first = anchors.firstOrNull() ?: Offset.Zero
        val second = anchors.getOrNull(1) ?: first
        Element.Dimension(
            id = id,
            start = first,
            end = second,
            height = dimensionHeight ?: 30f,
            labelOffset = dimensionLabelOffset?.toOffset() ?: Offset.Zero,
            strokeColor = strokeColor.toColor(),
            strokeWidth = strokeWidth,
            fontSize = fontSize ?: 16f,
            bold = bold ?: true,
            zIndex = zIndex,
            createdAt = createdAt ?: 0L,
            modifiedAt = modifiedAt ?: createdAt ?: 0L,
            name = name ?: "",
            layerId = layerId,
            lockAspectRatio = lockAspectRatio ?: false,
        )
    }
    "Group" -> Element.Group(
        id = id,
        zIndex = zIndex,
        rotation = rotation ?: 0f,
        createdAt = createdAt ?: 0L,
        modifiedAt = modifiedAt ?: createdAt ?: 0L,
        children = children.orEmpty().map { it.toElement(imageCodec) },
        name = name ?: "",
        layerId = layerId,
        lockAspectRatio = lockAspectRatio ?: false,
    )
    else -> Element.Path(
        id = id,
        samples = (samples?.map { it.toPathSample(fallbackWidth = strokeWidth) }
            ?: points.map { Element.PathSample(it.toOffset(), strokeWidth) }),
        strokeColor = strokeColor.toColor(),
        strokeWidth = strokeWidth,
        alpha = alpha ?: 1f,
        zIndex = zIndex,
        rotation = rotation ?: 0f,
        strokeStyle = strokeStyle.toStrokeStyle(),
        createdAt = createdAt ?: 0L,
        modifiedAt = modifiedAt ?: createdAt ?: 0L,
        name = name ?: "",
        layerId = layerId,
        lockAspectRatio = lockAspectRatio ?: false,
    )
}

data class DrawingExportDto(
    val bgColor: String,
    val elements: List<ElementDto>,
    val layers: List<Layer> = emptyList(),
)

fun PayLoad.toDto(imageCodec: ImageResourceCodec? = null): DrawingExportDto = DrawingExportDto(
    bgColor = bgColor.toHexString(),
    elements = elements.map { it.toDto(imageCodec) },
    layers = layers,
)

fun DrawingExportDto.toPayLoad(imageCodec: ImageResourceCodec? = null): PayLoad = PayLoad(
    bgColor = bgColor.toColor(),
    elements = elements.map { it.toElement(imageCodec) }
        .withNormalizedNames()
        .sanitizeLayerIds(layers),
    layers = layers,
)

@kotlinx.serialization.Serializable
data class SerializableElement(
    val id: String,
    val type: String,
    val zIndex: Int,
    val points: List<String>,
    val strokeColor: String,
    val strokeWidth: Float,
    val alpha: Float? = null,
    val shapeType: String? = null,
    /** Shape fill, or the Text box background; null/absent means unfilled. */
    val fillColor: String? = null,
    /** Optional linear gradient fill; overrides [fillColor] when present. */
    val fillGradient: ShapeGradientDto? = null,
    val rotation: Float? = null,
    val cornerRadius: Float? = null,
    val strokeStyle: String? = null,
    val bend: String? = null,
    /**
     * Axis-aligned oval bounds (`"left,top,right,bottom"`) for a CIRCLE
     * deformed by an edge-handle resize. Absent keeps the round circle from
     * [points]. Only meaningful for `shapeType = "CIRCLE"`.
     */
    val ellipse: String? = null,
    val startBinding: String? = null,
    val endBinding: String? = null,
    val createdAt: Long? = null,
    val modifiedAt: Long? = null,
    val samples: List<String>? = null,
    val strokeEnabled: Boolean? = null,
    val imageData: String? = null,
    /** External image resource reference; see [ElementDto.imageRef]. */
    val imageRef: String? = null,
    val intrinsicWidth: Float? = null,
    val intrinsicHeight: Float? = null,
    val opacity: Float? = null,
    val text: String? = null,
    val fontFamilyKey: String? = null,
    val fontSize: Float? = null,
    val alignment: String? = null,
    val textTopLeft: String? = null,
    val wrapWidth: Float? = null,
    /** Bold text flag; absent/null means normal weight. */
    val bold: Boolean? = null,
    /** Italic text flag; absent/null means upright. */
    val italic: Boolean? = null,
    /** Inline style overrides over substrings; absent for uniform text. */
    val runs: List<TextRunDto>? = null,
    /** Optional line-height multiplier; absent/null = platform default. */
    val lineHeightMultiplier: Float? = null,
    /** Optional fixed text frame top in world pixels. */
    val textFrameTop: Float? = null,
    /** Optional fixed text frame height in world pixels. */
    val textFrameHeight: Float? = null,
    /** Vertical alignment inside the text frame: `TOP`, `MIDDLE`, `BOTTOM`. */
    val textVerticalAlignment: String? = null,
    /** Present/true when the frame was created by resizing the text box. */
    val textFrameUserSized: Boolean? = null,
    /** Optional text-box border color; absent = no border. */
    val borderColor: String? = null,
    /** Optional text-box border width in world pixels. */
    val borderWidth: Float? = null,
    val children: List<SerializableElement>? = null,
    /** Compound polygon contours; see [ElementDto.contours]. */
    val contours: List<List<String>>? = null,
    val dimensionHeight: Float? = null,
    val dimensionLabelOffset: String? = null,
    /** Auto-assigned display name; absent in legacy files. */
    val name: String? = null,
    /** Owning layer id; absent when the element is unattached. */
    val layerId: String? = null,
    val lockAspectRatio: Boolean? = null,
)

/** Wire format for one page-local layer. */
@kotlinx.serialization.Serializable
data class SerializableLayer(
    val id: String,
    val name: String,
    val isVisible: Boolean = true,
    val isLocked: Boolean = false,
)

private fun Layer.toSerializableLayer(): SerializableLayer = SerializableLayer(
    id = id,
    name = name,
    isVisible = isVisible,
    isLocked = isLocked,
)

private fun SerializableLayer.toLayer(): Layer = Layer(
    id = id,
    name = name,
    isVisible = isVisible,
    isLocked = isLocked,
)

@kotlinx.serialization.Serializable
data class SerializableDrawing(
    val bgColor: String,
    val elements: List<SerializableElement>,
    val layers: List<SerializableLayer>? = null,
)

private fun ElementDto.toSerializableElement(): SerializableElement = SerializableElement(
    id = id,
    type = type,
    zIndex = zIndex,
    points = points,
    strokeColor = strokeColor,
    strokeWidth = strokeWidth,
    alpha = alpha,
    shapeType = shapeType,
    fillColor = fillColor,
    fillGradient = fillGradient,
    rotation = rotation,
    cornerRadius = cornerRadius,
    strokeStyle = strokeStyle,
    bend = bend,
    ellipse = ellipse,
    startBinding = startBinding,
    endBinding = endBinding,
    createdAt = createdAt,
    modifiedAt = modifiedAt,
    samples = samples,
    strokeEnabled = strokeEnabled,
    imageData = imageData,
    imageRef = imageRef,
    intrinsicWidth = intrinsicWidth,
    intrinsicHeight = intrinsicHeight,
    opacity = opacity,
    text = text,
    fontFamilyKey = fontFamilyKey,
    fontSize = fontSize,
    alignment = alignment,
    textTopLeft = textTopLeft,
    wrapWidth = wrapWidth,
    bold = bold,
    italic = italic,
    runs = runs,
    lineHeightMultiplier = lineHeightMultiplier,
    textFrameTop = textFrameTop,
    textFrameHeight = textFrameHeight,
    textVerticalAlignment = textVerticalAlignment,
    textFrameUserSized = textFrameUserSized,
    borderColor = borderColor,
    borderWidth = borderWidth,
    children = children?.map { it.toSerializableElement() },
    contours = contours,
    dimensionHeight = dimensionHeight,
    dimensionLabelOffset = dimensionLabelOffset,
    name = name,
    layerId = layerId,
    lockAspectRatio = lockAspectRatio,
)

private fun SerializableElement.toElementDto(): ElementDto = ElementDto(
    id = id,
    type = type,
    zIndex = zIndex,
    points = points,
    strokeColor = strokeColor,
    strokeWidth = strokeWidth,
    alpha = alpha,
    shapeType = shapeType,
    fillColor = fillColor,
    fillGradient = fillGradient,
    rotation = rotation,
    cornerRadius = cornerRadius,
    strokeStyle = strokeStyle,
    bend = bend,
    ellipse = ellipse,
    startBinding = startBinding,
    endBinding = endBinding,
    createdAt = createdAt,
    modifiedAt = modifiedAt,
    samples = samples,
    strokeEnabled = strokeEnabled,
    imageData = imageData,
    imageRef = imageRef,
    intrinsicWidth = intrinsicWidth,
    intrinsicHeight = intrinsicHeight,
    opacity = opacity,
    text = text,
    fontFamilyKey = fontFamilyKey,
    fontSize = fontSize,
    alignment = alignment,
    textTopLeft = textTopLeft,
    wrapWidth = wrapWidth,
    bold = bold,
    italic = italic,
    runs = runs,
    lineHeightMultiplier = lineHeightMultiplier,
    textFrameTop = textFrameTop,
    textFrameHeight = textFrameHeight,
    textVerticalAlignment = textVerticalAlignment,
    textFrameUserSized = textFrameUserSized,
    borderColor = borderColor,
    borderWidth = borderWidth,
    children = children?.map { it.toElementDto() },
    contours = contours,
    dimensionHeight = dimensionHeight,
    dimensionLabelOffset = dimensionLabelOffset,
    name = name,
    layerId = layerId,
    lockAspectRatio = lockAspectRatio,
)

/** Wire run → model run; unknown alignment strings inherit the block style. */
private fun TextRunDto.toTextRunOrNull(): TextRun? {
    if (end <= start) return null
    return TextRun(
        start = start,
        end = end,
        fontFamilyKey = fontFamilyKey?.takeIf { it.isNotBlank() },
        fontSize = fontSize?.takeIf { it.isFinite() && it > 0f },
        bold = bold,
        italic = italic,
        alignment = when (alignment) {
            "LEFT" -> TextAlignment.LEFT
            "CENTER" -> TextAlignment.CENTER
            "RIGHT" -> TextAlignment.RIGHT
            else -> null
        },
    )
}

object DrawingSerializer {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    fun serialize(payLoad: PayLoad): String {
        val dto = payLoad.toDto()
        val serializableDrawing = SerializableDrawing(
            bgColor = dto.bgColor,
            elements = dto.elements.map { it.toSerializableElement() },
            layers = dto.layers.map { it.toSerializableLayer() },
        )
        return json.encodeToString(SerializableDrawing.serializer(), serializableDrawing)
    }

    fun deserialize(jsonString: String): PayLoad {
        val serializableDrawing = json.decodeFromString(SerializableDrawing.serializer(), jsonString)
        val dto = DrawingExportDto(
            bgColor = serializableDrawing.bgColor,
            elements = serializableDrawing.elements.map { it.toElementDto() },
            layers = serializableDrawing.layers.orEmpty().map { it.toLayer() },
        )
        return dto.toPayLoad()
    }
}

/**
 * One page of a multi-page drawing document: an identity/name pair plus the
 * same background + elements payload a single-page drawing uses.
 */
data class PagePayLoad(
    val id: String,
    val name: String,
    val bgColor: Color,
    val elements: List<Element>,
    val layers: List<Layer> = emptyList(),
    /**
     * Saved camera for this page, or null when the page was never viewed (or
     * comes from an importer); such pages are fitted to the visible canvas by
     * the host the first time they are shown.
     */
    val viewport: Viewport? = null,
)

/** A multi-page document plus the page the editor should open. */
data class PagesPayLoad(
    val activePageId: String,
    val pages: List<PagePayLoad>,
    /** Optional host-owned display unit for measured annotations. */
    val measurementUnit: String? = null,
    /** Optional host-owned canvas units per [measurementUnit]. */
    val worldUnitsPerMeasurement: Float? = null,
)

@kotlinx.serialization.Serializable
data class SerializablePage(
    val id: String,
    val name: String,
    val bgColor: String,
    val elements: List<SerializableElement>,
    /** Page-local layers; null/absent in documents written before layers. */
    val layers: List<SerializableLayer>? = null,
    /** Saved camera; null/absent in documents written before cameras. */
    val viewport: SerializableViewport? = null,
)

@kotlinx.serialization.Serializable
data class SerializableViewport(
    val offsetX: Float,
    val offsetY: Float,
    val scale: Float,
)

@kotlinx.serialization.Serializable
data class SerializablePagesDrawing(
    // No default: kotlinx-serialization omits defaulted fields, so an explicit
    // argument is what keeps "version" on the wire without enabling
    // encodeDefaults (which would also emit every null optional element field).
    val version: Int,
    val activePageId: String,
    val pages: List<SerializablePage>,
    /** Additive document-scale metadata; absent for documents saved before it. */
    val measurementUnit: String? = null,
    val worldUnitsPerMeasurement: Float? = null,
)

private fun PagePayLoad.toSerializablePage(
    imageCodec: ImageResourceCodec?,
): SerializablePage = SerializablePage(
    id = id,
    name = name,
    bgColor = bgColor.toHexString(),
    elements = elements.map { it.toDto(imageCodec).toSerializableElement() },
    layers = layers.map { it.toSerializableLayer() },
    viewport = viewport?.let {
        SerializableViewport(
            offsetX = it.offset.x,
            offsetY = it.offset.y,
            scale = it.scale,
        )
    },
)

private fun SerializablePage.toPagePayLoad(
    imageCodec: ImageResourceCodec?,
): PagePayLoad {
    val layers = layers.orEmpty().map { it.toLayer() }
    return PagePayLoad(
        id = id,
        name = name,
        bgColor = bgColor.toColor(),
        elements = elements.map { it.toElementDto().toElement(imageCodec) }
            .withNormalizedNames()
            .sanitizeLayerIds(layers),
        layers = layers,
        viewport = viewport?.toViewportOrNull(),
    )
}

/**
 * Restores a saved camera, dropping malformed values so a damaged entry falls
 * back to fitting the page instead of showing an unusable view.
 */
private fun SerializableViewport.toViewportOrNull(): Viewport? {
    if (!offsetX.isFinite() || !offsetY.isFinite() || !scale.isFinite() || scale <= 0f) {
        return null
    }
    return Viewport(
        offset = Offset(offsetX, offsetY),
        scale = scale.coerceIn(Viewport.MIN_SCALE, Viewport.MAX_SCALE),
    )
}

/**
 * JSON codec for multi-page documents. Reuses the element wire format of
 * [DrawingSerializer]; old single-page JSON is intentionally not supported and
 * fails to deserialize (the missing `version`/`activePageId`/`pages` fields are
 * required).
 */
object PagesDrawingSerializer {
    /**
     * Current document format version written as `version`. v5 adds external
     * image references (`imageRef`) for resource-backed projects; the
     * single-page [DrawingSerializer] keeps inline Base64. v4 documents used
     * inline `imageData` for every image.
     */
    const val FORMAT_VERSION: Int = 5

    private val json = Json {
        prettyPrint = true
        // Tolerate additive fields from newer writers; missing required
        // fields still fail.
        ignoreUnknownKeys = true
    }

    fun serialize(
        payLoad: PagesPayLoad,
        imageCodec: ImageResourceCodec? = null,
    ): String {
        val drawing = SerializablePagesDrawing(
            version = FORMAT_VERSION,
            activePageId = payLoad.activePageId,
            pages = payLoad.pages.map { it.toSerializablePage(imageCodec) },
            measurementUnit = payLoad.measurementUnit,
            worldUnitsPerMeasurement = payLoad.worldUnitsPerMeasurement,
        )
        return json.encodeToString(SerializablePagesDrawing.serializer(), drawing)
    }

    fun deserialize(
        jsonString: String,
        imageCodec: ImageResourceCodec? = null,
    ): PagesPayLoad {
        val drawing = json.decodeFromString(
            SerializablePagesDrawing.serializer(),
            jsonString,
        )
        return PagesPayLoad(
            activePageId = drawing.activePageId,
            pages = drawing.pages.map { it.toPagePayLoad(imageCodec) },
            measurementUnit = drawing.measurementUnit,
            worldUnitsPerMeasurement = drawing.worldUnitsPerMeasurement,
        )
    }

    /** Reads only the top-level `version` field; null when the JSON is invalid. */
    fun readVersion(jsonString: String): Int? = runCatching {
        json.parseToJsonElement(jsonString).jsonObject["version"]
            ?.jsonPrimitive?.intOrNull
    }.getOrNull()
}
