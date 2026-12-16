package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.MediaType
import community.flock.kotlinx.openapi.bindings.OpenAPIV3
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV31PathItem
import community.flock.kotlinx.openapi.bindings.OpenAPIV31RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Response
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Schema
import community.flock.kotlinx.openapi.bindings.Path
import community.flock.kotlinx.openapi.bindings.StatusCode
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

private val doc = """
{
  "openapi": "3.1.0",
  "info": { "title": "T", "version": "1", "summary": "old" },
  "paths": {
    "/pets": {
      "post": {
        "summary": "old",
        "operationId": "old",
        "deprecated": true,
        "tags": ["old"],
        "requestBody": {
          "description": "old",
          "required": false,
          "content": {
            "application/json": {
              "schema": {
                "type": "object",
                "properties": {
                  "name": { "type": "string", "pattern": "old" },
                  "tag": { "type": "string" }
                }
              }
            }
          }
        },
        "responses": { "200": { "description": "ok" } }
      }
    },
    "/health": { "get": { "deprecated": false } }
  },
  "components": { "schemas": { "Pet": { "type": "object", "description": "old" } } }
}
""".trimIndent()

class V31UpdateTest {

    @Test
    fun theDesignExampleAppliesToA31Document() {
        val spec = OpenAPIV3.decodeFromString(doc)

        val updated = spec.update {
            v31 {
                paths["/pets"].post {
                    summary = "Create a pet"
                    operationId = "createPet"
                    deprecated = false
                    tagsOrNull = listOf("pets")
                    requestBody {
                        description = "Pet to add"
                        required = true
                        jsonMediaType {
                            schema {
                                properties("name", "tag") {
                                    pattern = "^[a-z]{1,20}$"
                                    maxLength = 40
                                }
                            }
                        }
                    }
                    responses("200") { description = "created" }
                }
                components { schemas("Pet") { description = "A pet" } }
                info { summary = "Petstore" }
            }
        }

        val model = updated as OpenAPIV31Model
        val post = model.paths?.get(Path("/pets"))?.post!!
        post.summary shouldBe "Create a pet"
        post.operationId shouldBe "createPet"
        post.deprecated shouldBe false
        post.tags shouldBe listOf("pets")

        val body = post.requestBody as OpenAPIV31RequestBody
        body.description shouldBe "Pet to add"
        body.required shouldBe true

        val schema = body.content?.get(MediaType("application/json"))?.schema as OpenAPIV31Schema
        (schema.properties?.get("name") as OpenAPIV31Schema).pattern shouldBe "^[a-z]{1,20}$"
        (schema.properties?.get("name") as OpenAPIV31Schema).maxLength shouldBe 40
        (schema.properties?.get("tag") as OpenAPIV31Schema).pattern shouldBe "^[a-z]{1,20}$"

        (post.responses?.get(StatusCode("200")) as OpenAPIV31Response).description shouldBe "created"
        (model.components?.schemas?.get("Pet") as OpenAPIV31Schema).description shouldBe "A pet"
        model.info.summary shouldBe "Petstore"

        // The receiver is untouched.
        (spec as OpenAPIV31Model).paths?.get(Path("/pets"))?.post?.summary shouldBe "old"
    }

    @Test
    fun dotChainsWorkWithoutBlocks() {
        val updated = OpenAPIV3.decodeFromString(doc).update {
            v31.paths["/pets"].post.summary = "dot"
            v31.paths["/pets"].post.requestBody.required = true
        }

        val post = (updated as OpenAPIV31Model).paths?.get(Path("/pets"))?.post!!
        post.summary shouldBe "dot"
        (post.requestBody as OpenAPIV31RequestBody).required shouldBe true
    }

    @Test
    fun theHttpGetStepNavigates() {
        val updated = OpenAPIV3.decodeFromString(doc).update {
            v31.paths["/health"].get { deprecated = true }
        }

        val get = (updated as OpenAPIV31Model).paths?.get(Path("/health"))?.get!!
        get.deprecated shouldBe true
    }

    @Test
    fun orNullAccessorsReplaceAndClear() {
        val updated = OpenAPIV3.decodeFromString(doc).update {
            v31 {
                paths["/health"].get { requestBodyOrNull = OpenAPIV31RequestBody(required = false) }
                paths["/pets"].post { requestBodyOrNull = null }
            }
        }

        val model = updated as OpenAPIV31Model
        (model.paths?.get(Path("/health"))?.get?.requestBody as OpenAPIV31RequestBody).required shouldBe false
        model.paths?.get(Path("/pets"))?.post?.requestBody shouldBe null
    }

    @Test
    fun updatedModelEncodes() {
        val updated = OpenAPIV3.decodeFromString(doc).update {
            v31.paths["/pets"].post { summary = "encoded" }
        }

        OpenAPIV3.encodeToString(updated) shouldContain "\"summary\": \"encoded\""
    }

    @Test
    fun pathsOrNullCreatesAPathItem() {
        val updated = OpenAPIV3.decodeFromString(doc).update {
            v31 {
                pathsOrNull = (pathsOrNull ?: emptyMap()) + (Path("/new") to OpenAPIV31PathItem())
            }
        }

        (updated as OpenAPIV31Model).paths?.containsKey(Path("/new")) shouldBe true
    }
}
