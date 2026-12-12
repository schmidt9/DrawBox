package io.ak1.drawbox.domain.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageResourceSerializationTest {

    private class MapCodec : ImageResourceCodec {
        val refs = linkedMapOf<String, ByteArray>()

        override fun refFor(bytes: ByteArray): String {
            val key = bytes.joinToString(",")
            return refs.entries.firstOrNull { it.value.joinToString(",") == key }?.key
                ?: "images/image-${refs.size + 1}.png".also { refs[it] = bytes }
        }

        override fun bytesFor(ref: String): ByteArray =
            refs[ref] ?: throw ImageResourceMissingException(ref)
    }

    private fun image(id: String, bytes: ByteArray, z: Int = 0): Element.Image = Element.Image(
        id = id,
        bytes = bytes,
        intrinsicSize = Size(2f, 2f),
        points = listOf(Offset(10f, 20f), Offset(110f, 120f)),
        zIndex = z,
        name = id,
    )

    private fun page(vararg elements: Element): PagesPayLoad = PagesPayLoad(
        activePageId = "",
        pages = listOf(
            PagePayLoad(
                id = "page",
                name = "Page",
                bgColor = Color.White,
                elements = elements.toList(),
            ),
        ),
    )

    @Test
    fun pagesSerializeImagesAsRefsAndRoundTripThroughTheCodec() {
        val codec = MapCodec()
        val payload = page(image("image", byteArrayOf(1, 2, 3)))
        val json = PagesDrawingSerializer.serialize(payload, codec)

        assertTrue(json.contains("\"imageRef\""), json)
        assertFalse(json.contains("\"imageData\""), json)

        val loaded = PagesDrawingSerializer.deserialize(json, codec)
        val loadedImage = loaded.pages.single().elements.single() as Element.Image
        assertContentEquals(byteArrayOf(1, 2, 3), loadedImage.bytes)
        assertEquals("image", loadedImage.id)
        assertEquals(Size(2f, 2f), loadedImage.intrinsicSize)
    }

    @Test
    fun duplicateImagesShareOneRef() {
        val codec = MapCodec()
        val bytes = byteArrayOf(4, 5, 6)
        val json = PagesDrawingSerializer.serialize(
            page(image("a", bytes, 0), image("b", bytes, 1)),
            codec,
        )

        assertEquals(1, codec.refs.size)
        assertEquals(2, Regex("\"imageRef\": \"images/image-1\\.png\"").findAll(json).count())
    }

    @Test
    fun nestedGroupImagesUseTheCodec() {
        val codec = MapCodec()
        val group = Element.Group(
            id = "group",
            zIndex = 0,
            children = listOf(image("child", byteArrayOf(9, 8, 7))),
            name = "group",
        )
        val json = PagesDrawingSerializer.serialize(page(group), codec)
        val loaded = PagesDrawingSerializer.deserialize(json, codec)
        val loadedGroup = loaded.pages.single().elements.single() as Element.Group
        val child = loadedGroup.children.single() as Element.Image
        assertContentEquals(byteArrayOf(9, 8, 7), child.bytes)
    }

    @Test
    fun missingImageResourceFailsClearly() {
        val codec = MapCodec()
        val json = PagesDrawingSerializer.serialize(
            page(image("image", byteArrayOf(1))),
            codec,
        )
        assertFailsWith<ImageResourceMissingException> {
            PagesDrawingSerializer.deserialize(json)
        }
    }

    @Test
    fun singlePageDrawingSerializerStillUsesInlineBase64() {
        val payload = PayLoad(
            bgColor = Color.White,
            elements = listOf(image("image", byteArrayOf(1, 2, 3))),
        )
        val json = DrawingSerializer.serialize(payload)
        assertTrue(json.contains("\"imageData\""), json)
        assertFalse(json.contains("\"imageRef\""), json)
        val loaded = DrawingSerializer.deserialize(json)
        assertContentEquals(
            byteArrayOf(1, 2, 3),
            (loaded.elements.single() as Element.Image).bytes,
        )
    }

    @Test
    fun readVersionReturnsThePageFormatVersion() {
        val json = PagesDrawingSerializer.serialize(page())
        assertEquals(5, PagesDrawingSerializer.readVersion(json))
        assertEquals(null, PagesDrawingSerializer.readVersion("not json"))
    }
}
