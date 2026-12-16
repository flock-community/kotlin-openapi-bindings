package community.flock.kotlinx.openapi.bindings

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.SerializationException
import kotlin.test.Test

class OpenAPIV3StrictModeTests {

    @Test
    fun `webhooks in a 3 dot 0 doc throws`() {
        val doc = """
            {
              "openapi": "3.0.0",
              "info": {"title":"t","version":"1"},
              "paths": {},
              "webhooks": {}
            }
        """.trimIndent()
        // OpenAPIV30Model does not have a webhooks field — strict mode rejects it.
        shouldThrow<SerializationException> { OpenAPIV3.decodeFromString(doc) }
            .message!! shouldContain "webhooks"
    }

    @Test
    fun `dynamicAnchor in a 3 dot 1 schema throws`() {
        val doc = """
            {
              "openapi": "3.1.0",
              "info": {"title":"t","version":"1"},
              "components": {
                "schemas": {
                  "X": { "type": "string", "${'$'}dynamicAnchor": "x" }
                }
              }
            }
        """.trimIndent()
        shouldThrow<SerializationException> { OpenAPIV3.decodeFromString(doc) }
            .message!! shouldContain "dynamicAnchor"
    }

    @Test
    fun `itemSchema in a 3 dot 1 media type throws`() {
        val doc = """
            {
              "openapi": "3.1.0",
              "info": {"title":"t","version":"1"},
              "paths": {
                "/events": {
                  "get": {
                    "responses": {
                      "200": {
                        "description": "ok",
                        "content": {
                          "application/jsonl": { "itemSchema": { "type": "object" } }
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        // itemSchema is a 3.2 addition — OpenAPIV31MediaType does not model it.
        shouldThrow<SerializationException> { OpenAPIV3.decodeFromString(doc) }
            .message!! shouldContain "itemSchema"
    }

    @Test
    fun `a reference as content value in a 3 dot 1 doc throws`() {
        val doc = """
            {
              "openapi": "3.1.0",
              "info": {"title":"t","version":"1"},
              "paths": {
                "/events": {
                  "get": {
                    "responses": {
                      "200": {
                        "description": "ok",
                        "content": {
                          "application/json": { "${'$'}ref": "#/components/mediaTypes/Event" }
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        // Reference Objects in content maps are a 3.2 addition.
        shouldThrow<SerializationException> { OpenAPIV3.decodeFromString(doc) }
            .message!! shouldContain "${'$'}ref"
    }

    @Test
    fun `components mediaTypes in a 3 dot 1 doc throws`() {
        val doc = """
            {
              "openapi": "3.1.0",
              "info": {"title":"t","version":"1"},
              "components": { "mediaTypes": { "Event": { "schema": { "type": "object" } } } }
            }
        """.trimIndent()
        shouldThrow<SerializationException> { OpenAPIV3.decodeFromString(doc) }
            .message!! shouldContain "mediaTypes"
    }

    @Test
    fun `unsupported version throws with version string`() {
        val doc = """{"openapi":"3.3.0","info":{"title":"t","version":"1"}}"""
        shouldThrow<IllegalStateException> { OpenAPIV3.decodeFromString(doc) }
            .message shouldBe "Unsupported OpenAPI version: 3.3.0"
    }

    @Test
    fun `missing openapi field throws`() {
        val doc = """{"info":{"title":"t","version":"1"},"paths":{}}"""
        shouldThrow<IllegalStateException> { OpenAPIV3.decodeFromString(doc) }
            .message shouldBe "No valid openapi v3 element 'openapi' is missing"
    }
}
