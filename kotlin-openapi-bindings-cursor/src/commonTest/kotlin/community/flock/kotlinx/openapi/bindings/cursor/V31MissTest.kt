package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.MediaType
import community.flock.kotlinx.openapi.bindings.OpenAPIV3
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV31RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV3Model
import community.flock.kotlinx.openapi.bindings.Path
import io.kotest.matchers.shouldBe
import kotlin.test.Test

private val doc = """
{
  "openapi": "3.1.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/pets": {
      "post": {
        "requestBody": {
          "content": {
            "application/json": {
              "schema": {
                "type": "object",
                "properties": {
                  "name": { "type": "string", "pattern": "old" },
                  "pet": { "${'$'}ref": "#/components/schemas/Pet" }
                }
              }
            }
          }
        },
        "responses": { "200": { "description": "ok" } }
      }
    },
    "/health": { "get": { "deprecated": false } },
    "/refbody": {
      "post": { "requestBody": { "${'$'}ref": "#/components/requestBodies/X" } }
    },
    "/text": {
      "post": {
        "requestBody": { "content": { "text/plain": { "schema": { "type": "string" } } } }
      }
    },
    "/refschema": {
      "post": {
        "requestBody": {
          "content": {
            "application/json": { "schema": { "${'$'}ref": "#/components/schemas/Pet" } }
          }
        }
      }
    }
  },
  "components": {
    "schemas": {
      "Pet": { "type": "object", "additionalProperties": false }
    }
  }
}
""".trimIndent()

private val doc30 = """{"openapi":"3.0.0","info":{"title":"T","version":"1"},"paths":{}}"""

private fun missOf(document: String, block: Cursor<OpenAPIV3Model>.() -> Unit): UpdateMiss = (OpenAPIV3.decodeFromString(document).tryUpdate(block) as UpdateResult.Missed).miss

class V31MissTest {

    @Test
    fun absentPathReportsThePath() {
        val miss = missOf(doc) { v31.paths["/dogs"].post { summary = "x" } }

        miss.path shouldBe ".v31.paths[/dogs]"
        miss.reason shouldBe MissReason.Absent
    }

    @Test
    fun absentMethodReportsTheMethod() {
        val miss = missOf(doc) { v31.paths["/health"].post { summary = "x" } }

        miss.path shouldBe ".v31.paths[/health].post"
        miss.reason shouldBe MissReason.Absent
    }

    @Test
    fun aRefRequestBodyIsAMiss() {
        val miss = missOf(doc) { v31.paths["/refbody"].post { requestBody { required = true } } }

        miss.path shouldBe ".v31.paths[/refbody].post.requestBody"
        miss.reason shouldBe MissReason.IsReference
    }

    @Test
    fun anAbsentRequestBodyReportsAbsentRatherThanAReference() {
        val miss = missOf(doc) { v31.paths["/health"].get { requestBody { required = true } } }

        miss.path shouldBe ".v31.paths[/health].get.requestBody"
        miss.reason shouldBe MissReason.Absent
    }

    @Test
    fun anAbsentSchemaKeyReportsAbsentRatherThanAReference() {
        val miss = missOf(doc) { v31.components { schemas("Nope") { title = "x" } } }

        miss.path shouldBe ".v31.components.schemas[Nope]"
        miss.reason shouldBe MissReason.Absent
    }

    @Test
    fun aBooleanAdditionalPropertiesNarrowedAsASchemaReportsWrongType() {
        val miss = missOf(doc) {
            v31.components.schemas("Pet") { additionalProperties.asSchema.current }
        }

        miss.path shouldBe ".v31.components.schemas[Pet].additionalProperties.asSchema"
        miss.reason shouldBe MissReason.WrongType
    }

    @Test
    fun aSchemaNarrowedAsAReferenceReportsWrongType() {
        val miss = missOf(doc) {
            v31.paths["/pets"].post.requestBody.jsonMediaType.schema.properties["name"].asReference.current
        }

        miss.path shouldBe ".v31.paths[/pets].post.requestBody.jsonMediaType.schema.properties[name].asReference"
        miss.reason shouldBe MissReason.WrongType
    }

    @Test
    fun anAbsentMediaTypeIsAMiss() {
        val miss = missOf(doc) { v31.paths["/text"].post { requestBody { jsonMediaType.current } } }

        miss.path shouldBe ".v31.paths[/text].post.requestBody.jsonMediaType"
        miss.reason shouldBe MissReason.Absent
    }

    @Test
    fun aRefSchemaIsAMiss() {
        val miss = missOf(doc) { v31.paths["/refschema"].post { requestBody { jsonMediaType { schema { pattern = "x" } } } } }

        miss.path shouldBe ".v31.paths[/refschema].post.requestBody.jsonMediaType.schema"
        miss.reason shouldBe MissReason.IsReference
    }

    @Test
    fun anAbsentSelectedPropertyIsAMissAndEarlierKeysAreDiscarded() {
        val spec = OpenAPIV3.decodeFromString(doc)

        val result = spec.tryUpdate {
            v31.paths["/pets"].post.requestBody.jsonMediaType.schema
                .properties("name", "nope") { pattern = "changed" }
        }

        (result as UpdateResult.Missed).miss.path shouldBe
            ".v31.paths[/pets].post.requestBody.jsonMediaType.schema.properties[nope]"
        val schema = (spec as OpenAPIV31Model).paths?.get(Path("/pets"))?.post
            ?.requestBody as OpenAPIV31RequestBody
        val json = schema.content?.get(MediaType("application/json"))?.schema as OpenAPIV31Schema
        (json.properties?.get("name") as OpenAPIV31Schema).pattern shouldBe "old"
    }

    @Test
    fun explicitAsSchemaOnARefReportsIsReference() {
        val result = OpenAPIV3.decodeFromString(doc).tryUpdate {
            v31.paths["/pets"].post.requestBody.jsonMediaType.schema
                .properties["pet"].asSchema.current
        }

        val miss = (result as UpdateResult.Missed).miss
        miss.reason shouldBe MissReason.IsReference
        miss.path shouldBe
            ".v31.paths[/pets].post.requestBody.jsonMediaType.schema.properties[pet].asSchema"
    }

    @Test
    fun theWrongVersionStepIsAMiss() {
        val miss = missOf(doc30) { v31.paths.current }

        miss.path shouldBe ".v31"
        miss.reason shouldBe MissReason.WrongVersion
    }

    @Test
    fun aMissAfterASuccessfulStatementLeavesTheReceiverUntouched() {
        val spec = OpenAPIV3.decodeFromString(doc)

        val result = spec.tryUpdate {
            v31.paths["/pets"].post { summary = "new" }
            v31.paths["/dogs"].post { summary = "x" }
        }

        (result is UpdateResult.Missed) shouldBe true
        (spec as OpenAPIV31Model).paths?.get(Path("/pets"))?.post?.summary shouldBe null
    }
}
