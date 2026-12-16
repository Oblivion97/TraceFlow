package com.traceflow.core.data

import com.traceflow.core.domain.model.LayerProps
import com.traceflow.core.domain.model.LayerType
import org.junit.Assert.assertEquals
import org.junit.Test

class ManifestCodecTest {
    private val sample =
        ProjectManifest(
            name = "Cat",
            width = 2048,
            height = 1536,
            activeLayerId = "ink1",
            layers =
                listOf(
                    ManifestCodec.toEntry(
                        LayerProps(
                            id = "ref1",
                            name = "Reference 1",
                            type = LayerType.REFERENCE,
                            opacity = 0.35f,
                            locked = true,
                            excludeFromExport = true,
                            grayscale = true,
                        ),
                    ),
                    ManifestCodec.toEntry(LayerProps(id = "ink1", name = "Layer 1")),
                ),
        )

    @Test
    fun roundTripKeepsEverything() {
        val decoded = ManifestCodec.decode(ManifestCodec.encode(sample))
        assertEquals(sample, decoded)
        val ref = ManifestCodec.toProps(decoded.layers[0])
        assertEquals(LayerType.REFERENCE, ref.type)
        assertEquals(0.35f, ref.opacity, 0f)
        assertEquals(true, ref.excludeFromExport)
    }

    @Test
    fun unknownFieldsAndLayerTypesAreTolerated() {
        val json =
            """
            {"formatVersion":1,"name":"x","width":10,"height":10,"futureField":true,
             "layers":[{"id":"a","name":"A","type":"VECTOR","opacity":3.0}]}
            """.trimIndent()
        val m = ManifestCodec.decode(json)
        val props = ManifestCodec.toProps(m.layers.single())
        assertEquals(LayerType.RASTER, props.type)
        assertEquals(1f, props.opacity, 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun newerFormatIsRejected() {
        ManifestCodec.decode("""{"formatVersion":99,"name":"x","width":10,"height":10,"layers":[]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidSizeIsRejected() {
        ManifestCodec.decode("""{"name":"x","width":0,"height":10,"layers":[]}""")
    }
}
