package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.OpenAPIV3
import community.flock.kotlinx.openapi.bindings.OpenAPIV30Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Boolean
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Components
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Discriminator
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Example
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV31OAuthFlow
import community.flock.kotlinx.openapi.bindings.OpenAPIV31OAuthFlows
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Schema
import community.flock.kotlinx.openapi.bindings.OpenAPIV31SecurityScheme
import community.flock.kotlinx.openapi.bindings.OpenAPIV31SecuritySchemeType
import community.flock.kotlinx.openapi.bindings.OpenAPIV31SingleType
import community.flock.kotlinx.openapi.bindings.OpenAPIV31Type
import community.flock.kotlinx.openapi.bindings.Path
import io.kotest.matchers.shouldBe
import kotlin.test.Test

private val hybridDoc31 = """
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
                "properties": { "name": { "type": "string" } }
              }
            }
          }
        },
        "responses": { "200": { "description": "ok" } }
      }
    }
  },
  "components": {
    "schemas": {
      "Pet": { "type": "object", "additionalProperties": false },
      "Additional": { "type": "object", "additionalProperties": { "type": "object" } }
    },
    "examples": { "Ex": { "summary": "old", "description": "old" } },
    "securitySchemes": { "api": { "type": "apiKey", "name": "api_key", "in": "header" } }
  }
}
""".trimIndent()

private val hybridDoc30 = """
{
  "openapi": "3.0.0",
  "info": { "title": "T", "version": "1" },
  "paths": {
    "/pets": {
      "post": {
        "requestBody": {
          "content": {
            "application/json": {
              "schema": { "type": "object" }
            }
          }
        },
        "responses": { "200": { "description": "ok" } }
      }
    }
  }
}
""".trimIndent()

class HybridCursorTest {

    @Test
    fun prismExposesConflictingFieldsAlongsideSharedProperties() {
        val spec = OpenAPIV3.decodeFromString(hybridDoc31)

        val updated = spec.update {
            paths["/pets"].post.requestBody.jsonMediaType.schema.v31 {
                title = "Pet"
                type { asSingleType { value = OpenAPIV31Type.STRING } }
                exclusiveMinimum = 0.5
                discriminatorOrNull = OpenAPIV31Discriminator("kind")
            }
        }

        val schema = (
            (updated as OpenAPIV31Model).paths?.get(Path("/pets"))?.post!!
                .requestBody as community.flock.kotlinx.openapi.bindings.OpenAPIV31RequestBody
            )
            .content?.get(community.flock.kotlinx.openapi.bindings.MediaType("application/json"))
            ?.schema as OpenAPIV31Schema
        schema.title shouldBe "Pet"
        schema.type shouldBe OpenAPIV31SingleType(OpenAPIV31Type.STRING)
        schema.exclusiveMinimum shouldBe 0.5
        schema.discriminator shouldBe OpenAPIV31Discriminator("kind")
    }

    @Test
    fun v30PrismExposesTheBooleanExclusiveBounds() {
        val spec = OpenAPIV3.decodeFromString(hybridDoc30)

        val updated = spec.update {
            paths["/pets"].post.requestBody.jsonMediaType.schema.v30 {
                exclusiveMinimum = true
                exclusiveMaximum = false
            }
        }

        val schema = (
            (
                (updated as community.flock.kotlinx.openapi.bindings.OpenAPIV30Model)
                    .paths?.get(Path("/pets"))?.post!!
                    .requestBody as community.flock.kotlinx.openapi.bindings.OpenAPIV30RequestBody
                )
                .content?.get(community.flock.kotlinx.openapi.bindings.MediaType("application/json"))
                ?.schema as OpenAPIV30Schema
            )
        schema.exclusiveMinimum shouldBe true
        schema.exclusiveMaximum shouldBe false
    }

    @Test
    fun wrongVersionPrismMissesWithWrongVersion() {
        val result = OpenAPIV3.decodeFromString(hybridDoc31).tryUpdate {
            paths["/pets"].post.requestBody.jsonMediaType.schema.v30 {
                exclusiveMinimum = true
            }
        }

        val miss = (result as UpdateResult.Missed).miss
        miss.path shouldBe ".paths[/pets].post.requestBody.jsonMediaType.schema.v30"
        miss.reason shouldBe MissReason.WrongVersion
    }

    @Test
    fun unsharedExampleGraphIsReachableThroughConcreteSpecifics() {
        val spec = OpenAPIV3.decodeFromString(hybridDoc31)

        val updated = spec.update {
            components.v31 {
                examples("Ex") { summary = "new" }
            }
        }

        val components = (updated as OpenAPIV31Model).components as OpenAPIV31Components
        (components.examples?.get("Ex") as OpenAPIV31Example).summary shouldBe "new"
        (components.examples?.get("Ex") as OpenAPIV31Example).description shouldBe "old"
    }

    @Test
    fun unsharedSecuritySchemeFieldsAreReachableThroughConcreteSpecifics() {
        val spec = OpenAPIV3.decodeFromString(hybridDoc31)

        val updated = spec.update {
            components {
                securitySchemes("api") {
                    v31 {
                        type = OpenAPIV31SecuritySchemeType.HTTP
                        flowsOrCreate {
                            implicitOrCreate {
                                scopesOrCreate.put("read", "Read pets")
                            }
                        }
                    }
                }
            }
        }

        val scheme = (updated as OpenAPIV31Model).components?.securitySchemes?.get("api") as OpenAPIV31SecurityScheme
        scheme.type shouldBe OpenAPIV31SecuritySchemeType.HTTP
        scheme.flows shouldBe OpenAPIV31OAuthFlows(
            implicit = OpenAPIV31OAuthFlow(scopes = mapOf("read" to "Read pets")),
        )
    }

    @Test
    fun sharedUnionAndPrismCompose() {
        val updated = OpenAPIV3.decodeFromString(hybridDoc31).update {
            components {
                schemas("Additional") {
                    additionalProperties.asSchema.v31 {
                        exclusiveMaximum = 10.0
                        typeOrNull = OpenAPIV31SingleType(OpenAPIV31Type.INTEGER)
                    }
                }
            }
        }

        val schema = (updated as OpenAPIV31Model).components?.schemas?.get("Additional") as OpenAPIV31Schema
        val additional = schema.additionalProperties as OpenAPIV31Schema
        additional.exclusiveMaximum shouldBe 10.0
        additional.type shouldBe OpenAPIV31SingleType(OpenAPIV31Type.INTEGER)
    }

    @Test
    fun concreteBooleanSpecificsAndSharedPropertiesStillWorkTogether() {
        val updated = OpenAPIV3.decodeFromString(hybridDoc31).update {
            components {
                schemas("Pet") {
                    additionalProperties.asBooleanValue.value = true
                }
            }
        }

        val schema = (updated as OpenAPIV31Model).components?.schemas?.get("Pet") as OpenAPIV31Schema
        (schema.additionalProperties as OpenAPIV31Boolean).value shouldBe true
    }
}
