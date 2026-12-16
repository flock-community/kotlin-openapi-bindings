package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.OpenAPIV2
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV20PathItem
import community.flock.kotlinx.openapi.bindings.OpenAPIV20RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV3
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Boolean
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Components
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV31PathItem
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Reference
import community.flock.kotlinx.openapi.bindings.OpenAPIV31RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV31SingleType
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Type
import community.flock.kotlinx.openapi.bindings.OpenAPIV32Reference
import community.flock.kotlinx.openapi.bindings.Path
import community.flock.kotlinx.openapi.bindings.Ref
import community.flock.kotlinx.openapi.bindings.Server
import community.flock.kotlinx.openapi.bindings.TagObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test

private val v3doc = """
{
  "openapi": "3.1.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/pets": {
      "post": {
        "summary": "old",
        "requestBody": {
          "content": {
            "application/json": {
              "schema": {
                "type": "object",
                "properties": {
                  "name": { "type": "string" },
                  "tag": { "type": "string" },
                  "extra": { "${'$'}ref": "#/components/schemas/Extra" }
                }
              }
            }
          }
        },
        "responses": { "200": { "description": "ok" }, "201": { "description": "created" }, "400": { "description": "bad" } }
      }
    },
    "/legacy": { "get": { "responses": { "200": { "description": "ok" } } } },
    "/health": { "get": { "responses": { "200": { "description": "ok" } } } }
  },
  "servers": [ { "url": "https://old.example.com" } ],
  "security": [ { "api_key": [] } ],
  "tags": [ { "name": "old" } ],
  "components": {
    "schemas": {
      "Pet": { "type": "object", "additionalProperties": { "type": "string" } },
      "Flag": { "type": "object", "additionalProperties": false },
      "Extra": { "type": "string" }
    }
  }
}
""".trimIndent()

private val v2doc = """
{
  "swagger": "2.0",
  "info": { "title": "T", "version": "1" },
  "basePath": "/v1",
  "paths": { "/pets": { "get": { "responses": { "200": { "description": "ok", "links": { "pet": { "operationId": "getPet" } } } } } } },
  "definitions": { "Pet": { "type": "object" } },
  "responses": { "200": { "description": "ok" } },
  "securityDefinitions": { "api_key": { "type": "apiKey", "name": "X", "in": "header" } }
}
""".trimIndent()

private val v32doc = """
{
  "openapi": "3.2.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/pets": { "query": { "responses": { "200": { "description": "ok" } } } },
    "/events": {
      "post": {
        "requestBody": { "content": { "application/json": { "schema": { "type": "object" } } } },
        "responses": { "200": { "description": "ok" } }
      },
      "get": {
        "responses": {
          "200": {
            "description": "ok",
            "content": {
              "application/jsonl": { "itemSchema": { "type": "object" } },
              "multipart/mixed": { "itemSchema": { "type": "string" } }
            }
          }
        }
      }
    }
  },
  "tags": [ { "name": "old" } ],
  "components": { "mediaTypes": { "Event": { "schema": { "type": "object" } } } }
}
""".trimIndent()

@Suppress("UNUSED_VARIABLE", "UNUSED_EXPRESSION")
class ReadmeExamplesTest {

    @Test
    fun readmeExamplesCompile() {
        val spec = OpenAPIV3.decodeFromString(v3doc)

        // Quick start and the canonical edit.
        val updated = spec.update {
            v31 {
                paths["/pets"].post {
                    summary = "Create a pet"
                    operationId = "createPet"
                    requestBody {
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
                    responses("201") { description = "created" }
                }
            }
        }

        // Three spellings.
        spec.update { v31.paths["/pets"].post.summary = "Create a pet" }
        spec.update {
            v31.paths["/pets"].post {
                summary = "Create a pet"
                operationId = "createPet"
            }
        }
        spec.update {
            val post = v31.paths["/pets"].post
            post.summary = "Create a pet"
            val body = post.requestBody
            body.required = true
        }

        // Several edits, containers are OrNull.
        spec.update {
            v31.paths["/pets"].post {
                summary = "Create a pet"
                deprecated = false
                tagsOrNull = listOf("pets")
                securityOrNull = listOf(mapOf("petstore_auth" to listOf("write:pets")))
                responses("200", "400") { description = "handled" }
            }
        }

        // Create instead of edit.
        spec.update {
            v31 {
                paths["/health"].get { requestBodyOrNull = OpenAPIV31RequestBody(required = false) }
                componentsOrNull = OpenAPIV31Components()
                pathsOrNull = (pathsOrNull ?: emptyMap()) + (Path("/version") to OpenAPIV31PathItem())
                componentsOrCreate { schemasOrCreate.put("Extra", OpenAPIV31Schema()) }
                pathsOrCreate.put("/created", OpenAPIV31PathItem())
            }
        }

        // Replace with a $ref.
        spec.update {
            v31.paths["/pets"].post.requestBody.jsonMediaType.schemaOrNull =
                OpenAPIV31Reference(Ref("#/components/schemas/Pet"))
        }

        // Maps and lists.
        spec.update {
            v31 {
                paths.put("/health", OpenAPIV31PathItem())
                paths.remove("/legacy")
                serversOrNull = (serversOrNull ?: emptyList()) + Server(url = "https://api.example.com")
                tags.add(TagObject(name = "internal"))
                security.add(mapOf("api_key" to emptyList()))
            }
        }

        spec.update {
            v31.paths["/pets"].post.requestBody
                .content("application/json") { schema { properties("name") { maxLength = 20 } } }
        }

        // Explicit narrowing.
        spec.update {
            v31.components.schemas("Pet") {
                additionalProperties.asSchema.v31 { typeOrNull = OpenAPIV31SingleType(OpenAPIV31Type.STRING) }
            }
        }
        spec.update {
            v31.components.schemas("Flag") { additionalProperties.asBooleanValue.value = true }
        }
        spec.update {
            v31.components.schemas("Pet") { additionalPropertiesOrNull = OpenAPIV31Boolean(false) }
        }

        // X-properties.
        spec.update {
            v31 { xPropertiesOrNull = (xPropertiesOrNull ?: emptyMap()) + ("x-internal" to JsonPrimitive(true)) }
        }
        spec.update { v31 { xPropertiesOrNull = (xPropertiesOrNull ?: emptyMap()) } }

        // Errors.
        val result = spec.tryUpdate { v31.paths["/pets"].post { requestBody { required = true } } }
        when (result) {
            is UpdateResult.Updated -> result.value as OpenAPIV31Model
            is UpdateResult.Missed -> result.miss.reason to result.miss.path
        }
        spec.tryUpdate { v31.paths["/pets"].post { summary = "x" } }.valueOrNull()
            ?.let(OpenAPIV3::encodeToString)

        // v2.0.
        val specV2 = OpenAPIV2.decodeFromString(v2doc)
        specV2.update {
            v20 {
                basePath = "/v2"
                paths["/pets"].get { deprecated = true }
                definitions("Pet") { description = "A pet" }
                responses("200") { description = "ok" }
                securityDefinitions("api_key") { description = "API key" }
            }
        }
        specV2.update { v20 { paths.put("/health", OpenAPIV20PathItem()) } }
        specV2.update {
            v20.paths["/pets"].get.responses("200") { links("pet") { description = "the pet" } }
        }
        val v20: OpenAPIV20Model = specV2 as OpenAPIV20Model
        v20.paths[Path("/pets")]

        // 3.2.
        OpenAPIV3.decodeFromString(v32doc).update {
            v32 {
                paths["/pets"].query { summary = "Query pets" }
                tags.add(TagObject(name = "pets", parent = "root", kind = "nav"))
            }
        }
        OpenAPIV3.decodeFromString(v32doc).update {
            paths["/events"].get.responses("200") {
                content("application/jsonl") { itemSchema { description = "One event" } }
                content("multipart/mixed") { itemEncodingOrCreate { contentType = "image/png" } }
            }
        }
        OpenAPIV3.decodeFromString(v32doc).update {
            components { mediaTypes("Event") { schema { description = "An event" } } }
            paths["/events"].post.requestBody {
                content.put("application/json", OpenAPIV32Reference(Ref("#/components/mediaTypes/Event")))
            }
        }

        // Keep the unused imports honest.
        (updated as OpenAPIV31Model).paths
        OpenAPIV31RequestBody(required = false)
        OpenAPIV20RequestBody(required = true)
    }
}
