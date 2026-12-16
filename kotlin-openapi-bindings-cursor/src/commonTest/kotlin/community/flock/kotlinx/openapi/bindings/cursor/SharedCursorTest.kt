package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.MediaType
import community.flock.kotlinx.openapi.bindings.OpenAPIV2
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Link
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Response
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV3
import community.flock.kotlinx.openapi.bindings.OpenAPIV30Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV30RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV30Response
import community.flock.kotlinx.openapi.bindings.OpenAPIV30Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Components
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Reference
import community.flock.kotlinx.openapi.bindings.OpenAPIV31RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV32EncodingProperty
import community.flock.kotlinx.openapi.bindings.OpenAPIV32MediaType
import community.flock.kotlinx.openapi.bindings.OpenAPIV32Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV32Reference
import community.flock.kotlinx.openapi.bindings.OpenAPIV32RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV32Response
import community.flock.kotlinx.openapi.bindings.OpenAPIV32Schema
import community.flock.kotlinx.openapi.bindings.Path
import community.flock.kotlinx.openapi.bindings.Ref
import community.flock.kotlinx.openapi.bindings.StatusCode
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

private val doc31Shared = """
{
  "openapi": "3.1.0",
  "info": { "title": "T", "version": "1", "summary": "old" },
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
                  "name": { "type": "string", "pattern": "old" }
                }
              }
            }
          }
        },
        "responses": { "200": { "description": "ok" } }
      }
    },
    "/health": { "get": { "responses": { "200": { "description": "ok" } } } }
  },
  "components": {
    "schemas": {
      "Pet": { "type": "object", "description": "old", "additionalProperties": false }
    }
  }
}
""".trimIndent()

private val doc30Shared = """
{
  "openapi": "3.0.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/pets": {
      "post": {
        "requestBody": {
          "content": {
            "application/json": {
              "schema": { "type": "object", "nullable": false }
            }
          }
        },
        "responses": { "200": { "description": "ok" } }
      }
    }
  },
  "components": { "schemas": { "Pet": { "type": "object" } } }
}
""".trimIndent()

private val doc32Shared = """
{
  "openapi": "3.2.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/pets": {
      "query": {
        "summary": "old",
        "responses": { "200": { "description": "ok" } }
      }
    }
  }
}
""".trimIndent()

private val doc32Streams = """
{
  "openapi": "3.2.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/events": {
      "get": {
        "responses": {
          "200": {
            "description": "ok",
            "content": {
              "application/jsonl": { "itemSchema": { "type": "object" } },
              "multipart/mixed": {
                "prefixEncoding": [ {}, { "contentType": "multipart/mixed" } ],
                "itemEncoding": { "contentType": "image/png" }
              }
            }
          }
        }
      }
    }
  }
}
""".trimIndent()

private val doc32MediaTypeRefs = """
{
  "openapi": "3.2.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/events": {
      "post": {
        "requestBody": {
          "content": {
            "application/json": { "${'$'}ref": "#/components/mediaTypes/Event" }
          }
        },
        "responses": {
          "200": {
            "description": "ok",
            "content": {
              "application/json": { "schema": { "type": "object" } }
            }
          }
        }
      }
    }
  },
  "components": {
    "mediaTypes": {
      "Event": { "schema": { "type": "object" } },
      "Alias": { "${'$'}ref": "#/components/mediaTypes/Event" }
    }
  }
}
""".trimIndent()

private val doc20Shared = """
{
  "swagger": "2.0",
  "info": { "title": "T", "version": "1" },
  "basePath": "/v1",
  "paths": {
    "/pets": {
      "get": {
        "responses": {
          "200": {
            "description": "ok",
            "links": {
              "pet": { "operationId": "getPet" }
            }
          }
        }
      }
    }
  },
  "definitions": { "Pet": { "type": "object", "description": "old" } },
  "responses": { "200": { "description": "ok" } },
  "securityDefinitions": {
    "api_key": { "type": "apiKey", "name": "api_key", "in": "header", "description": "old" }
  }
}
""".trimIndent()

private fun missOf3(document: String, block: Cursor<community.flock.kotlinx.openapi.bindings.OpenAPIV3Model>.() -> Unit): UpdateMiss = (OpenAPIV3.decodeFromString(document).tryUpdate(block) as UpdateResult.Missed).miss

class SharedCursorTest {

    @Test
    fun v31DeepEditWithoutVersionStep() {
        val spec = OpenAPIV3.decodeFromString(doc31Shared)

        val updated = spec.update {
            paths["/pets"].post {
                summary = "new"
                requestBody {
                    description = "body"
                    required = true
                    jsonMediaType {
                        schema {
                            properties("name") { pattern = "^x$" }
                        }
                    }
                }
                responses("200") { description = "created" }
            }
            components { schemas("Pet") { description = "pet" } }
        }

        val model = updated as OpenAPIV31Model
        val post = model.paths?.get(Path("/pets"))?.post!!
        post.summary shouldBe "new"
        val body = post.requestBody as OpenAPIV31RequestBody
        body.description shouldBe "body"
        val nameSchema = (body.content?.get(MediaType("application/json"))?.schema as OpenAPIV31Schema)
            .properties?.get("name") as OpenAPIV31Schema
        nameSchema.pattern shouldBe "^x$"
        (post.responses?.get(StatusCode("200")) as community.flock.kotlinx.openapi.bindings.OpenAPIV31Response)
            .description shouldBe "created"
        (model.components?.schemas?.get("Pet") as OpenAPIV31Schema).description shouldBe "pet"
        (spec as OpenAPIV31Model).paths?.get(Path("/pets"))?.post?.summary shouldBe "old"
        OpenAPIV3.encodeToString(updated) shouldContain "\"summary\": \"new\""
    }

    @Test
    fun v30DeepEditUsesTheSameSharedSteps() {
        val spec = OpenAPIV3.decodeFromString(doc30Shared)

        val updated = spec.update {
            paths["/pets"].post {
                requestBody {
                    jsonMediaType {
                        schema { nullable = true }
                    }
                }
                responses("200") { description = "created" }
            }
        }

        val post = (updated as OpenAPIV30Model).paths?.get(Path("/pets"))?.post!!
        val body = post.requestBody as OpenAPIV30RequestBody
        val schema = body.content?.get(MediaType("application/json"))?.schema as OpenAPIV30Schema
        schema.nullable shouldBe true
        (post.responses?.get(StatusCode("200")) as OpenAPIV30Response).description shouldBe "created"
    }

    @Test
    fun v32OnlyFieldWorksOnV32AndMissesOnV31() {
        val updated = OpenAPIV3.decodeFromString(doc32Shared).update {
            paths["/pets"].query { summary = "Query pets" }
        }
        val query = (updated as OpenAPIV32Model).paths?.get(Path("/pets"))?.query!!
        query.summary shouldBe "Query pets"
        (query.responses?.get(StatusCode("200")) as OpenAPIV32Response).description shouldBe "ok"

        val miss = missOf3(doc31Shared) { paths["/pets"].query { summary = "x" } }
        miss.path shouldBe ".paths[/pets].query"
        miss.reason shouldBe MissReason.NotSupportedInVersion
    }

    @Test
    fun v32SequentialMediaTypeFieldsWorkOnV32AndMissOnV31() {
        val updated = OpenAPIV3.decodeFromString(doc32Streams).update {
            paths["/events"].get.responses("200") {
                content("application/jsonl") { itemSchema { description = "one event" } }
                content("multipart/mixed") {
                    prefixEncoding[1] { itemEncodingOrCreate { contentType = "image/jpeg" } }
                    itemEncoding { contentType = "image/webp" }
                }
            }
        }
        val content = (
            (updated as OpenAPIV32Model).paths?.get(Path("/events"))?.get
                ?.responses?.get(StatusCode("200")) as OpenAPIV32Response
            ).content!!
        ((content.getValue(MediaType("application/jsonl")) as OpenAPIV32MediaType).itemSchema as OpenAPIV32Schema)
            .description shouldBe "one event"
        val mixed = content.getValue(MediaType("multipart/mixed")) as OpenAPIV32MediaType
        mixed.prefixEncoding?.get(0) shouldBe OpenAPIV32EncodingProperty()
        mixed.prefixEncoding?.get(1) shouldBe OpenAPIV32EncodingProperty(
            contentType = "multipart/mixed",
            itemEncoding = OpenAPIV32EncodingProperty(contentType = "image/jpeg"),
        )
        mixed.itemEncoding?.contentType shouldBe "image/webp"

        val itemSchemaMiss = missOf3(doc31Shared) {
            paths["/pets"].post.requestBody.jsonMediaType.itemSchema { description = "x" }
        }
        itemSchemaMiss.path shouldBe ".paths[/pets].post.requestBody.jsonMediaType.itemSchema"
        itemSchemaMiss.reason shouldBe MissReason.NotSupportedInVersion

        val itemEncodingMiss = missOf3(doc31Shared) {
            paths["/pets"].post.requestBody.jsonMediaType.itemEncodingOrCreate { contentType = "x" }
        }
        itemEncodingMiss.path shouldBe ".paths[/pets].post.requestBody.jsonMediaType.itemEncoding"
        itemEncodingMiss.reason shouldBe MissReason.NotSupportedInVersion
    }

    @Test
    fun v32ContentReferencesAndComponentMediaTypes() {
        val spec = OpenAPIV3.decodeFromString(doc32MediaTypeRefs)

        val updated = spec.update {
            components {
                mediaTypes("Event") { schema { description = "an event" } }
                mediaTypes.put("Lines", OpenAPIV32MediaType(itemSchema = OpenAPIV32Schema()))
            }
            paths["/events"].post {
                responses("200") { jsonMediaType { schema { description = "ok body" } } }
                requestBody { content.put("application/jsonl", OpenAPIV32Reference(Ref("#/components/mediaTypes/Lines"))) }
            }
        }

        val model = updated as OpenAPIV32Model
        val mediaTypes = model.components?.mediaTypes!!
        ((mediaTypes.getValue("Event") as OpenAPIV32MediaType).schema as OpenAPIV32Schema).description shouldBe "an event"
        mediaTypes.getValue("Lines") shouldBe OpenAPIV32MediaType(itemSchema = OpenAPIV32Schema())
        mediaTypes.getValue("Alias") shouldBe OpenAPIV32Reference(Ref("#/components/mediaTypes/Event"))
        val post = model.paths?.get(Path("/events"))?.post!!
        val body = (post.requestBody as OpenAPIV32RequestBody).content!!
        body.getValue(MediaType("application/json")) shouldBe OpenAPIV32Reference(Ref("#/components/mediaTypes/Event"))
        body.getValue(MediaType("application/jsonl")) shouldBe OpenAPIV32Reference(Ref("#/components/mediaTypes/Lines"))
        val response = post.responses?.get(StatusCode("200")) as OpenAPIV32Response
        ((response.content!!.getValue(MediaType("application/json")) as OpenAPIV32MediaType).schema as OpenAPIV32Schema)
            .description shouldBe "ok body"
        OpenAPIV3.encodeToString(updated) shouldContain "#/components/mediaTypes/Lines"
    }

    @Test
    fun v32ContentReferenceReportsIsReference() {
        val jsonMiss = missOf3(doc32MediaTypeRefs) {
            paths["/events"].post.requestBody.jsonMediaType { schema { description = "x" } }
        }
        jsonMiss.path shouldBe ".paths[/events].post.requestBody.jsonMediaType"
        jsonMiss.reason shouldBe MissReason.IsReference

        val blockMiss = missOf3(doc32MediaTypeRefs) {
            paths["/events"].post.requestBody.content("application/json") { example = null }
        }
        blockMiss.path shouldBe ".paths[/events].post.requestBody.content[application/json]"
        blockMiss.reason shouldBe MissReason.IsReference

        val componentMiss = missOf3(doc32MediaTypeRefs) {
            components { mediaTypes("Alias") { example = null } }
        }
        componentMiss.path shouldBe ".components.mediaTypes[Alias]"
        componentMiss.reason shouldBe MissReason.IsReference
    }

    @Test
    fun componentMediaTypesMissOnV31() {
        val miss = missOf3(doc31Shared) {
            components { mediaTypesOrCreate.put("Event", OpenAPIV32MediaType()) }
        }
        miss.path shouldBe ".components.mediaTypes"
        miss.reason shouldBe MissReason.NotSupportedInVersion
    }

    @Test
    fun v30OnlyFieldMissesOnV31WithTheFieldPath() {
        val miss = missOf3(doc31Shared) {
            paths["/pets"].post.requestBody.jsonMediaType.schema { nullable = true }
        }
        miss.path shouldBe ".paths[/pets].post.requestBody.jsonMediaType.schema.nullable"
        miss.reason shouldBe MissReason.NotSupportedInVersion
    }

    @Test
    fun v31OnlyComponentsFieldMissesOnV30() {
        val miss = missOf3(doc30Shared) {
            components { pathItems.put("Pet", OpenAPIV31Reference(Ref("#/components/pathItems/Pet"))) }
        }
        miss.path shouldBe ".components.pathItems"
        miss.reason shouldBe MissReason.NotSupportedInVersion
    }

    @Test
    fun v20DeepEditThroughSharedModel() {
        val spec = OpenAPIV2.decodeFromString(doc20Shared)

        val updated = spec.update {
            basePath = "/v2"
            paths["/pets"].get { deprecated = true }
            responses("200") { description = "ok2" }
            definitions("Pet") { description = "pet" }
            securityDefinitions("api_key") { description = "key" }
        }

        val model = updated as OpenAPIV20Model
        model.basePath shouldBe "/v2"
        model.paths[Path("/pets")]?.get?.deprecated shouldBe true
        (model.responses?.get("200") as OpenAPIV20Response).description shouldBe "ok2"
        (model.definitions?.get("Pet") as OpenAPIV20Schema).description shouldBe "pet"
        model.securityDefinitions?.get("api_key")?.description shouldBe "key"
        OpenAPIV2.encodeToString(updated) shouldContain "\"basePath\": \"/v2\""
    }

    @Test
    fun sharedLinksMapIsNavigable() {
        val spec = OpenAPIV2.decodeFromString(doc20Shared)

        val updated = spec.update {
            paths["/pets"].get.responses("200") {
                links("pet") { description = "the pet" }
            }
        }

        val response = (updated as OpenAPIV20Model).paths[Path("/pets")]?.get
            ?.responses?.get(StatusCode("200")) as OpenAPIV20Response
        (response.links?.get("pet") as OpenAPIV20Link).description shouldBe "the pet"
    }

    @Test
    fun sharedInfoPropertyWorksOnBothRootFamilies() {
        val updated = OpenAPIV3.decodeFromString(doc31Shared).update {
            info { summary = "Petstore" }
        }
        (updated as OpenAPIV31Model).info.summary shouldBe "Petstore"

        val updated2 = OpenAPIV2.decodeFromString(doc20Shared).update {
            info { summary = "Swagger" }
        }
        (updated2 as OpenAPIV20Model).info.summary shouldBe "Swagger"
    }

    @Test
    fun sharedUnionNarrowingWorks() {
        val updated = OpenAPIV3.decodeFromString(doc31Shared).update {
            components { schemas("Pet") { additionalProperties.asBooleanValue.value = true } }
        }
        val schema = (updated as OpenAPIV31Model).components?.schemas?.get("Pet") as OpenAPIV31Schema
        (schema.additionalProperties as community.flock.kotlinx.openapi.bindings.OpenAPIV31Boolean).value shouldBe true

        val asSchemaMiss = (
            OpenAPIV3.decodeFromString(doc31Shared).tryUpdate {
                components { schemas("Pet") { additionalProperties.asSchema.current } }
            } as UpdateResult.Missed
            ).miss
        asSchemaMiss.reason shouldBe MissReason.WrongType
        asSchemaMiss.path shouldBe ".components.schemas[Pet].additionalProperties.asSchema"
    }

    @Test
    fun sharedOrCreateBuildsTheConcreteVersion() {
        val spec = OpenAPIV3.decodeFromString(doc31Shared)

        val updated = spec.update {
            paths["/health"].get { requestBodyOrCreate { required = true } }
            componentsOrCreate { schemasOrCreate.put("New", OpenAPIV31Schema()) }
        }

        val model = updated as OpenAPIV31Model
        val body = model.paths?.get(Path("/health"))?.get?.requestBody as OpenAPIV31RequestBody
        body.required shouldBe true
        (model.components is OpenAPIV31Components) shouldBe true
    }

    @Test
    fun sharedOrNullAccessorReplacesWithReferenceAndClears() {
        val updated = OpenAPIV3.decodeFromString(doc31Shared).update {
            paths["/pets"].post {
                requestBodyOrNull = OpenAPIV31Reference(Ref("#/components/requestBodies/X"))
            }
        }
        val post = (updated as OpenAPIV31Model).paths?.get(Path("/pets"))?.post!!
        post.requestBody shouldBe OpenAPIV31Reference(Ref("#/components/requestBodies/X"))
    }

    @Test
    fun absentPathReportsTheSharedPathWithoutAVersionStep() {
        val miss = missOf3(doc31Shared) { paths["/dogs"].post { summary = "x" } }
        miss.path shouldBe ".paths[/dogs]"
        miss.reason shouldBe MissReason.Absent
    }

    @Test
    fun referenceRequestBodiesReportIsReference() {
        val doc = """
            {
              "openapi": "3.1.0",
              "info": { "title": "T", "version": "1" },
              "paths": {
                "/ref": {
                  "post": {
                    "requestBody": { "${'$'}ref": "#/components/requestBodies/X" },
                    "responses": { "200": { "description": "ok" } }
                  }
                }
              }
            }
        """.trimIndent()
        val miss = missOf3(doc) { paths["/ref"].post { requestBody { required = true } } }
        miss.path shouldBe ".paths[/ref].post.requestBody"
        miss.reason shouldBe MissReason.IsReference
    }
}
