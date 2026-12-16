package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.MediaType
import community.flock.kotlinx.openapi.bindings.OpenAPIV2
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Link
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV20PathItem
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Response
import community.flock.kotlinx.openapi.bindings.OpenAPIV20Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV2Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV3
import community.flock.kotlinx.openapi.bindings.OpenAPIV30Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV30RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV30Response
import community.flock.kotlinx.openapi.bindings.OpenAPIV30Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV31RequestBody
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV32Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV32Response
import community.flock.kotlinx.openapi.bindings.OpenAPIV3Model
import community.flock.kotlinx.openapi.bindings.Path
import community.flock.kotlinx.openapi.bindings.Server
import community.flock.kotlinx.openapi.bindings.StatusCode
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

private val doc31Empty = """
{
  "openapi": "3.1.0",
  "info": { "title": "T", "version": "1" },
  "paths": { "/pets": { "post": { "responses": { "200": { "description": "ok" } } } } }
}
""".trimIndent()

private val doc30 = """
{
  "openapi": "3.0.0",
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
                "properties": { "name": { "type": "string", "pattern": "old" } }
              }
            }
          }
        },
        "responses": { "200": { "description": "ok" } }
      }
    }
  },
  "components": { "schemas": { "Pet": { "type": "object", "description": "old" } } }
}
""".trimIndent()

private val doc31 = """{"openapi":"3.1.0","info":{"title":"T","version":"1"},"paths":{}}"""

private val doc32 = """
{
  "openapi": "3.2.0",
  "info": { "title": "T", "version": "1" },
  "tags": [ { "name": "pets", "description": "Pet operations" } ],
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

private val doc20Links = """
{
  "swagger": "2.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/pets": {
      "get": {
        "responses": {
          "200": {
            "description": "ok",
            "links": {
              "pet": { "operationId": "getPet", "parameters": { "id": "${'$'}response.body#/id" } }
            }
          },
          "201": {
            "description": "created",
            "links": { "ref": { "${'$'}ref": "#/definitions/PetLink" } }
          }
        }
      }
    }
  },
  "definitions": { "Pet": { "type": "object" } }
}
""".trimIndent()

private val doc20 = """
{
  "swagger": "2.0",
  "info": { "title": "T", "version": "1" },
  "basePath": "/v1",
  "paths": {
    "/pets": {
      "get": { "responses": { "200": { "description": "ok" } } }
    }
  },
  "definitions": { "Pet": { "type": "object", "description": "old" } },
  "responses": { "200": { "description": "ok" } },
  "securityDefinitions": {
    "api_key": { "type": "apiKey", "name": "api_key", "in": "header", "description": "old" }
  }
}
""".trimIndent()

private val doc20Refs = """
{
  "swagger": "2.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/pets": {
      "get": {
        "responses": {
          "200": { "${'$'}ref": "#/responses/Ok" },
          "201": { "description": "created" }
        }
      }
    }
  },
  "definitions": {
    "Pet": { "${'$'}ref": "#/definitions/Other" },
    "Other": { "type": "object" }
  }
}
""".trimIndent()

private fun missOf2(document: String, block: Cursor<OpenAPIV2Model>.() -> Unit): UpdateMiss = (OpenAPIV2.decodeFromString(document).tryUpdate(block) as UpdateResult.Missed).miss

private fun missOf3(document: String, block: Cursor<OpenAPIV3Model>.() -> Unit): UpdateMiss = (OpenAPIV3.decodeFromString(document).tryUpdate(block) as UpdateResult.Missed).miss

class AllVersionsUpdateTest {

    @Test
    fun v30DeepEdit() {
        val spec = OpenAPIV3.decodeFromString(doc30)

        val updated = spec.update {
            v30 {
                paths["/pets"].post {
                    summary = "new"
                    requestBody {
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
        }

        val model = updated as OpenAPIV30Model
        val post = model.paths?.get(Path("/pets"))?.post!!
        post.summary shouldBe "new"

        val body = post.requestBody as OpenAPIV30RequestBody
        val schema = body.content?.get(MediaType("application/json"))?.schema as OpenAPIV30Schema
        (schema.properties?.get("name") as OpenAPIV30Schema).pattern shouldBe "^x$"

        (post.responses?.get(StatusCode("200")) as OpenAPIV30Response).description shouldBe "created"
        (model.components?.schemas?.get("Pet") as OpenAPIV30Schema).description shouldBe "pet"

        // The receiver is untouched.
        (spec as OpenAPIV30Model).paths?.get(Path("/pets"))?.post?.summary shouldBe "old"
        OpenAPIV3.encodeToString(updated) shouldContain "\"summary\": \"new\""
    }

    @Test
    fun v32DeepEdit() {
        val spec = OpenAPIV3.decodeFromString(doc32)

        val updated = spec.update {
            v32 {
                paths["/pets"].query {
                    summary = "new"
                    responses("200") { description = "ok2" }
                }
            }
        }

        val model = updated as OpenAPIV32Model
        val query = model.paths?.get(Path("/pets"))?.query!!
        query.summary shouldBe "new"
        (query.responses?.get(StatusCode("200")) as OpenAPIV32Response).description shouldBe "ok2"
        model.tags?.map { it.name } shouldBe listOf("pets")

        // The receiver is untouched.
        (spec as OpenAPIV32Model).paths?.get(Path("/pets"))?.query?.summary shouldBe "old"
        OpenAPIV3.encodeToString(updated) shouldContain "\"summary\": \"new\""
    }

    @Test
    fun v20DeepEdit() {
        val spec = OpenAPIV2.decodeFromString(doc20)

        val updated = spec.update {
            v20 {
                basePath = "/v2"
                paths["/pets"].get { deprecated = true }
                responses("200") { description = "ok2" }
                definitions("Pet") { description = "pet" }
                securityDefinitions("api_key") { description = "key" }
                paths.put("/health", OpenAPIV20PathItem())
            }
        }

        val model = updated as OpenAPIV20Model
        model.basePath shouldBe "/v2"
        model.paths[Path("/pets")]?.get?.deprecated shouldBe true
        model.responses?.get("200")?.description shouldBe "ok2"
        (model.definitions?.get("Pet") as OpenAPIV20Schema).description shouldBe "pet"
        model.securityDefinitions?.get("api_key")?.description shouldBe "key"
        model.paths.containsKey(Path("/health")) shouldBe true

        // The receiver is untouched.
        (spec as OpenAPIV20Model).basePath shouldBe "/v1"
        OpenAPIV2.encodeToString(updated) shouldContain "\"basePath\": \"/v2\""
    }

    @Test
    fun v20ResponseLinksAreNavigable() {
        val spec = OpenAPIV2.decodeFromString(doc20Links)

        val byBlock = spec.update {
            v20.paths["/pets"].get.responses("200") {
                links("pet") { description = "the pet" }
            }
        }
        val model = byBlock as OpenAPIV20Model
        val response = model.paths[Path("/pets")]?.get?.responses?.get(StatusCode("200")) as OpenAPIV20Response
        (response.links?.get("pet") as OpenAPIV20Link).description shouldBe "the pet"

        val byElement = spec.update {
            v20.paths["/pets"].get.responses("200") { links["pet"].asLink.operationId = "getPetById" }
        }
        val elementResponse = (byElement as OpenAPIV20Model).paths[Path("/pets")]?.get
            ?.responses?.get(StatusCode("200")) as OpenAPIV20Response
        (elementResponse.links?.get("pet") as OpenAPIV20Link).operationId shouldBe "getPetById"

        val miss = (
            spec.tryUpdate {
                v20.paths["/pets"].get.responses("201") { links("ref") { description = "x" } }
            } as UpdateResult.Missed
            ).miss
        miss.reason shouldBe MissReason.IsReference
        miss.path shouldBe ".v20.paths[/pets].get.responses[201].links[ref]"
    }

    @Test
    fun orCreateBuildsMissingStructures() {
        val spec = OpenAPIV3.decodeFromString(doc31Empty)

        val updated = spec.update {
            v31 {
                componentsOrCreate { schemasOrCreate.put("Pet", OpenAPIV31Schema(description = "A pet")) }
                paths["/pets"].post { requestBodyOrCreate { required = true } }
                serversOrCreate.add(Server(url = "https://api.example.com"))
            }
        }

        val model = updated as OpenAPIV31Model
        (model.components?.schemas?.get("Pet") as OpenAPIV31Schema).description shouldBe "A pet"
        (model.paths?.get(Path("/pets"))?.post?.requestBody as OpenAPIV31RequestBody).required shouldBe true
        model.servers?.single()?.url shouldBe "https://api.example.com"
    }

    @Test
    fun wrongVersionSteps() {
        val miss31 = missOf3(doc30) { v31.paths.current }

        miss31.path shouldBe ".v31"
        miss31.reason shouldBe MissReason.WrongVersion

        val miss30 = missOf3(doc31) { v30.paths.current }

        miss30.path shouldBe ".v30"
        miss30.reason shouldBe MissReason.WrongVersion

        // `v20` cannot be the wrong version: OpenAPIV2Model has a single
        // implementation, so the step always narrows. Version selection for v2
        // happens in OpenAPIV2.decodeFromString instead.
    }

    @Test
    fun v20Refs() {
        val definitionMiss = missOf2(doc20Refs) { v20.definitions("Pet") { description = "x" } }

        definitionMiss.path shouldBe ".v20.definitions[Pet]"
        definitionMiss.reason shouldBe MissReason.IsReference

        val responseMiss = missOf2(doc20Refs) { v20.paths["/pets"].get.responses("200") { description = "x" } }

        responseMiss.path shouldBe ".v20.paths[/pets].get.responses[200]"
        responseMiss.reason shouldBe MissReason.IsReference
    }

    @Test
    fun sharedInfoAcrossVersions() {
        val updated30 = OpenAPIV3.decodeFromString(doc30).update {
            v30 { info { summary = "shared summary" } }
        }
        (updated30 as OpenAPIV30Model).info.summary shouldBe "shared summary"

        val updated20 = OpenAPIV2.decodeFromString(doc20).update {
            v20 { info { summary = "shared summary" } }
        }
        (updated20 as OpenAPIV20Model).info.summary shouldBe "shared summary"
    }
}
