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

        val mixed = content.getValue(MediaType("multipart/mixed")) as OpenAPIV32MediaType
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

        val related = content.getValue(MediaType("multipart/related")) as OpenAPIV32MediaType
        related.prefixEncoding shouldBe listOf(OpenAPIV32EncodingProperty(contentType = "text/html"))
        related.itemEncoding shouldBe OpenAPIV32EncodingProperty(
            contentType = "text/css,text/javascript,image/*",
            itemEncoding = OpenAPIV32EncodingProperty(contentType = "image/png"),
        )

        val form = content.getValue(MediaType("multipart/form-data")) as OpenAPIV32MediaType
        form.encoding?.get("meta")?.encoding shouldBe mapOf(
            "note" to OpenAPIV32EncodingProperty(contentType = "text/plain"),
        )
    }

    @Test
    fun `content entries and components mediaTypes accept references`() {
        val spec = readFile("feature-coverage.json", V32).let(OpenAPIV3::decodeFromString) as OpenAPIV32Model
        val feed = spec.paths!![Path("/feed")]!!
        val post = feed.post!!

        (post.requestBody as OpenAPIV32RequestBody).content!!.getValue(MediaType("application/jsonl")) shouldBe
            OpenAPIV32Reference(
                ref = Ref("#/components/mediaTypes/EventLines"),
                summary = "Events",
                description = "Newline-delimited events",
            )
        val response = post.responses!![StatusCode("200")] as OpenAPIV32Response
        response.content!!.getValue(MediaType("text/event-stream")) shouldBe
            OpenAPIV32Reference(Ref("#/components/mediaTypes/EventStream"))
        (response.headers!!.getValue("X-Cursor") as OpenAPIV32Header).content!!.getValue(MediaType("text/plain")) shouldBe
            OpenAPIV32Reference(Ref("#/components/mediaTypes/Cursor"))
        (feed.parameters!!.single() as OpenAPIV32Parameter).content!!.getValue(MediaType("application/json")) shouldBe
            OpenAPIV32Reference(Ref("#/components/mediaTypes/Filter"))

        val mediaTypes = spec.components!!.mediaTypes!!
        (mediaTypes.getValue("EventStream") as OpenAPIV32MediaType).itemSchema shouldBe
            OpenAPIV32Reference(Ref("#/components/schemas/Event"))
        mediaTypes.getValue("EventLines") shouldBe OpenAPIV32Reference(Ref("#/components/mediaTypes/EventStream"))
        (mediaTypes.getValue("Cursor") as OpenAPIV32MediaType).schema shouldBe
            OpenAPIV32Schema(type = OpenAPIV32SingleType(OpenAPIV32Type.STRING))
    }

    @Test
    fun `a media type reference is a MediaTypeObjectOrReference through the shared RequestBody`() {
        val spec = readFile("feature-coverage.json", V32).let(OpenAPIV3::decodeFromString)
        val body: RequestBody = spec.paths!![Path("/feed")]!!.post!!.requestBody as RequestBody
        val value: MediaTypeObjectOrReference = body.content!!.getValue(MediaType("application/jsonl"))
        (value is Reference) shouldBe true
    }

    private fun OpenAPIV3Model.mediaType(path: String, status: String, mediaType: String): OpenAPIV32MediaType {
        val response = (this as OpenAPIV32Model).paths!![Path(path)]!!.get!!.responses!![StatusCode(status)] as OpenAPIV32Response
        return response.content!!.getValue(MediaType(mediaType)) as OpenAPIV32MediaType
    }

    private fun openAPIv32(fileName: String) {
        readFile(fileName, V32).let {
            it shouldEqualJson it
                .let(OpenAPIV3::decodeFromString)
                .let(OpenAPIV3::encodeToString)
        }
    }
}
