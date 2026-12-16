package community.flock.kotlinx.openapi.bindings

import community.flock.kotlinx.openapi.bindings.IO.readFile
import community.flock.kotlinx.openapi.bindings.Version.V32
import io.kotest.assertions.json.shouldEqualJson
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test

class OpenAPIV32Tests {

    @Test
    fun `feature-coverage`() = openAPIv32("feature-coverage.json")

    @Test
    fun `itemSchema on a sequential media type decodes typed and roundtrips`() {
        val doc = """
            {
              "openapi": "3.2.0",
              "info": { "title": "t", "version": "1" },
              "paths": {
                "/events": {
                  "get": {
                    "responses": {
                      "200": {
                        "description": "A stream of events",
                        "content": {
                          "application/jsonl": {
                            "itemSchema": { "${'$'}ref": "#/components/schemas/Event" }
                          }
                        }
                      }
                    }
                  }
                }
              },
              "components": { "schemas": { "Event": { "type": "object" } } }
            }
        """.trimIndent()

        val media = OpenAPIV3.decodeFromString(doc).mediaType("/events", "200", "application/jsonl")

        media.schema shouldBe null
        media.itemSchema shouldBe OpenAPIV32Reference(Ref("#/components/schemas/Event"))
        OpenAPIV3.encodeToString(OpenAPIV3.decodeFromString(doc)) shouldEqualJson doc
    }

    @Test
    fun `x-properties inside an inline itemSchema are captured`() {
        val media = readFile("feature-coverage.json", V32)
            .let(OpenAPIV3::decodeFromString)
            .mediaType("/events", "200", "text/event-stream")

        val itemSchema = media.itemSchema as OpenAPIV32Schema
        itemSchema.type shouldBe OpenAPIV32SingleType(OpenAPIV32Type.OBJECT)
        itemSchema.required shouldBe listOf("data")
        itemSchema.xProperties shouldBe mapOf("x-stream" to JsonPrimitive("sse"))
    }

    @Test
    fun `itemEncoding and prefixEncoding decode typed`() {
        val spec = readFile("feature-coverage.json", V32).let(OpenAPIV3::decodeFromString)

        val byteRanges = spec.mediaType("/videos/{id}", "206", "multipart/byteranges")
        byteRanges.itemEncoding?.contentType shouldBe "video/mp4"
        (byteRanges.itemEncoding?.headers?.get("Content-Range") as OpenAPIV32Header).required shouldBe true

        val content = ((spec as OpenAPIV32Model).paths!![Path("/bundles")]!!.post!!.requestBody as OpenAPIV32RequestBody).content!!

        val mixed = content.getValue(MediaType("multipart/mixed"))
        mixed.encoding shouldBe null
        mixed.prefixEncoding shouldBe listOf(
            OpenAPIV32EncodingProperty(),
            OpenAPIV32EncodingProperty(
                contentType = "multipart/mixed",
                prefixEncoding = listOf(
                    OpenAPIV32EncodingProperty(contentType = "application/xml"),
                    OpenAPIV32EncodingProperty(),
                    OpenAPIV32EncodingProperty(contentType = "image/png"),
                ),
            ),
        )

        val related = content.getValue(MediaType("multipart/related"))
        related.prefixEncoding shouldBe listOf(OpenAPIV32EncodingProperty(contentType = "text/html"))
        related.itemEncoding shouldBe OpenAPIV32EncodingProperty(
            contentType = "text/css,text/javascript,image/*",
            itemEncoding = OpenAPIV32EncodingProperty(contentType = "image/png"),
        )

        val form = content.getValue(MediaType("multipart/form-data"))
        form.encoding?.get("meta")?.encoding shouldBe mapOf(
            "note" to OpenAPIV32EncodingProperty(contentType = "text/plain"),
        )
    }

    private fun OpenAPIV3Model.mediaType(path: String, status: String, mediaType: String): OpenAPIV32MediaType {
        val response = (this as OpenAPIV32Model).paths!![Path(path)]!!.get!!.responses!![StatusCode(status)] as OpenAPIV32Response
        return response.content!!.getValue(MediaType(mediaType))
    }

    private fun openAPIv32(fileName: String) {
        readFile(fileName, V32).let {
            it shouldEqualJson it
                .let(OpenAPIV3::decodeFromString)
                .let(OpenAPIV3::encodeToString)
        }
    }
}
