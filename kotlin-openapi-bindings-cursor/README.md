# kotlin-openapi-bindings-cursor

A cursor DSL for editing parsed OpenAPI documents. It navigates the immutable
model in [`kotlin-openapi-bindings`](../README.md) by path and returns an updated
copy, so a nested change does not turn into a chain of `copy()` calls.

The module has no runtime dependency beyond the core bindings library, no Arrow,
and no code generation at build time. It works on JVM, JS and Native.

## Why

The model is deeply nested, immutable, and nearly every level is nullable, so one
edit is a lookup chain **plus** a rebuild chain. Every ancestor has to be copied,
and each `?.` is another place where a wrong path silently skips the edit or
throws far from the field you meant to change.

```kotlin
// Without the cursor: lookup chain + rebuild chain.
val item = model.paths?.get(Path("/pets")) ?: error("no path")
val op = item.post ?: error("no POST")
val body = (op.requestBody as? OpenAPIV31RequestBody) ?: error("ref or missing")
val media = body.content?.get(MediaType("application/json")) ?: error("no JSON")
val schema = (media.schema as? OpenAPIV31Schema) ?: error("ref or missing")
val properties = (schema.properties ?: error("no properties")).mapValues { (name, value) ->
    if (name in setOf("name", "tag") && value is OpenAPIV31Schema) {
        value.copy(pattern = "^[a-z]{1,20}$")
    } else {
        value
    }
}
model.copy(
    paths = model.paths!! + (Path("/pets") to item.copy(
        post = op.copy(
            requestBody = body.copy(
                content = body.content!! + (MediaType("application/json") to media.copy(
                    schema = schema.copy(properties = properties),
                )),
            ),
        ),
    )),
)
```

The cursor encodes the same path as a chain of small steps, checks every hop, and
rebuilds the ancestors as it writes:

```kotlin
// With the cursor: the same edit, no version step needed for shared fields.
model.update {
    paths["/pets"].post.requestBody.jsonMediaType.schema
        .properties("name", "tag") { pattern = "^[a-z]{1,20}$" }
}
```

The cursor is strict: a missing path, a missing method, an absent media type or a
`$ref` where a value is expected is reported, never silently skipped.

## Status

The module is released with the core library and uses the same version:

```kotlin
dependencies {
    implementation("community.flock.kotlinx.openapi.bindings:kotlin-openapi-bindings-cursor:<version>")
}
```

## Quick start

```kotlin
import community.flock.kotlinx.openapi.bindings.OpenAPIV3
import community.flock.kotlinx.openapi.bindings.cursor.*

val spec = OpenAPIV3.decodeFromString(json)

val updated = spec.update {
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

val jsonAgain = OpenAPIV3.encodeToString(updated)
```

`update` returns a new document and leaves the receiver untouched. It throws
`UpdateMiss` on the first step that has no value. `tryUpdate` returns an
`UpdateResult` instead; see [Errors and probing](#errors-and-probing).

## Versions

A decoded document is a sealed `OpenAPIV3Model` (3.0/3.1/3.2) or
`OpenAPIV2Model` (2.0). The shared cursor is version-agnostic: common fields and
unions work directly without selecting a version. Fields that exist only in
some versions and have a shared-compatible type stay on the shared cursor and
miss with `NotSupportedInVersion` on the others.

Version prisms (`v20`/`v30`/`v31`/`v32`) are available on every shared cursor
for concrete types and for fields whose types differ between versions
(`Schema.type`, `exclusiveMinimum`/`exclusiveMaximum`, `discriminator`,
`SecurityScheme.type`/`flows`, `Parameter.in`/`style`). Choosing the wrong
prism on a document is a `WrongVersion` miss:

```kotlin
spec.update { v30 { /* concrete 3.0 cursor */ } }
spec.update { v31 { /* concrete 3.1 cursor */ } }
spec.update { v32 { /* concrete 3.2 cursor */ } }
specV2.update { v20 { /* concrete Swagger 2.0 cursor */ } }
```

The prism is optional at the top and can be used at any shared step where a
conflicting or concrete-only field is needed:

```kotlin
spec.update {
    paths["/pets"].post.requestBody.jsonMediaType.schema.v31 {
        // shared property
        title = "Pet"
        // concrete 3.1 fields
        exclusiveMinimum = 3.0
        discriminatorOrNull = OpenAPIV31Discriminator("kind")
        typeOrNull = OpenAPIV31SingleType(OpenAPIV31Type.STRING)
    }
}

spec30.update {
    paths["/pets"].post.requestBody.jsonMediaType.schema.v30 {
        exclusiveMinimum = true
    }
}
```

## Three equivalent spellings

Every step returns a cursor, so navigation composes with dots; a block (Kotlin's
`invoke`) only saves repeating a prefix, and a bound cursor is a third option:

```kotlin
spec.update { paths["/pets"].post.summary = "Create a pet" }

spec.update {
    paths["/pets"].post {
        summary = "Create a pet"
        operationId = "createPet"
    }
}

spec.update {
    val post = paths["/pets"].post
    post.summary = "Create a pet"
    val body = post.requestBody
    body.required = true
}
```

All three rebuild from the root on every write, so earlier writes are never lost.

## Examples

### Change a regex on request fields (OpenAPI 3.1)

```kotlin
spec.update {
    paths["/pets"].post.requestBody.jsonMediaType.schema
        .properties("name", "tag") { pattern = "^[a-z]{1,20}$"; maxLength = 40 }
}
```

The block runs once per named property; each statement applies to that
property's schema. A missing property or a `$ref` element is a miss.

### One property at a time

```kotlin
spec.update {
    paths["/pets"].post.requestBody.jsonMediaType.schema
        .properties["name"].asSchema.pattern = "^[a-z]+$"
}
```

Map element access does not auto-narrow, so `properties["name"]` focuses the
`SchemaOrReference` union and `.asSchema` narrows it. The block form above does
the narrowing for you.

### Several edits on one operation

```kotlin
spec.update {
    paths["/pets"].post {
        summary = "Create a pet"
        deprecated = false
        tagsOrNull = listOf("pets")
        securityOrNull = listOf(mapOf("petstore_auth" to listOf("write:pets")))
        responses("200", "400") { description = "handled" }
    }
}
```

### Create instead of edit

Nullable navigables have an `…OrNull` accessor for the whole value. Use it when
the structure does not exist yet:

```kotlin
spec.update {
    paths["/health"].get { requestBodyOrNull = OpenAPIV31RequestBody(required = false) }
    componentsOrNull = OpenAPIV31Components()
    pathsOrNull = (pathsOrNull ?: emptyMap()) + (Path("/version") to OpenAPIV31PathItem())
}
```

Writing through a navigation step requires the value to exist; creation is
explicit, so a typo never fabricates a path or operation.

### Replace a value with a `$ref`

```kotlin
spec.update {
    paths["/pets"].post.requestBody.jsonMediaType.schemaOrNull =
        OpenAPIV31Reference(Ref("#/components/schemas/Pet"))
}
```

The cursor never resolves or follows references. A `$ref` where a concrete value
is expected is an `IsReference` miss; replacing the value is the explicit
operation.

### Maps and lists

Map entries and list elements are cursors too:

```kotlin
spec.update {
    paths.put("/health", OpenAPIV31PathItem())
    paths.remove("/legacy")
    serversOrNull = (serversOrNull ?: emptyList()) + Server(url = "https://api.example.com")
    tags.add(TagObject(name = "internal"))
    security.add(mapOf("api_key" to emptyList()))
}
```

Keys accept strings even though the model uses value classes, so
`paths["/pets"]`, `responses["200"]`, `content["application/json"]` and
`securityDefinitions["api_key"]` all work. Where a whole map is a value, a
`content("application/json") { … }`-style accessor selects a named entry:

```kotlin
spec.update {
    paths["/pets"].post.requestBody
        .content("application/json") { schema { properties("name") { maxLength = 20 } } }
}
```

Response links are navigable like any other map, so a single link is editable:

```kotlin
specV2.update {
    paths["/pets"].get.responses("200") {
        links("pet") { description = "the pet" }
    }
}
```

### Narrow a union explicitly

Auto-narrowing covers properties whose union has exactly one concrete value
(`requestBody`, `schema`, `items`, `responses` entries). Unions with several
possible values keep their cursor and explicit steps:

```kotlin
spec.update {
    components.schemas("Pet") {
        // Schema | Boolean | Reference; type is concrete-specific in 3.1
        additionalProperties.asSchema.v31 {
            typeOrNull = OpenAPIV31SingleType(OpenAPIV31Type.STRING)
        }
    }
}

spec.update {
    components.schemas("Pet") { additionalProperties.asBooleanValue.value = true }
}

spec.update {
    components.schemas("Pet") { additionalPropertiesOrNull = OpenAPIV31Boolean(false) }
}
```

`additionalProperties.asSchema` on a boolean value is a `WrongType` miss; on a
`$ref` it is `IsReference`.

### Swagger 2.0

The same shapes, with the 2.0 fields:

```kotlin
val specV2 = OpenAPIV2.decodeFromString(json2)

specV2.update {
    basePath = "/v2"
    paths["/pets"].get { deprecated = true }
    definitions("Pet") { description = "A pet" }
    responses("200") { description = "ok" }
    securityDefinitions("api_key") { description = "API key" }
}
```

Swagger 2.0 `paths` is non-null, so it has no `pathsOrNull`; `paths.put(…)` and
`paths.remove(…)` always work.

### OpenAPI 3.2

3.2-only fields whose type is shared-compatible stay on the shared cursor and
miss with `NotSupportedInVersion` on other versions. Use the `v32` prism when a
concrete 3.2 type is needed:

```kotlin
spec.update {
    paths["/pets"].query { summary = "Query pets" }
    tags.add(TagObject(name = "pets", parent = "root", kind = "nav"))
}
```

Sequential media types (`text/event-stream`, `application/jsonl`,
`multipart/mixed`, ...) use the shared `itemSchema`, `prefixEncoding` and
`itemEncoding` steps:

```kotlin
spec.update {
    paths["/events"].get.responses("200") {
        content("application/jsonl") { itemSchema { description = "One event" } }
        content("multipart/mixed") { itemEncodingOrCreate { contentType = "image/png" } }
    }
}
```

3.2 also adds `components.mediaTypes` and allows a `$ref` as a `content` value.
`content("…") { }` and `jsonMediaType` focus the Media Type Object and miss
with `IsReference` on a `$ref`; add or replace references through the map:

```kotlin
spec.update {
    components { mediaTypes("Event") { schema { description = "An event" } } }
    paths["/events"].post.requestBody {
        content.put("application/json", OpenAPIV32Reference(Ref("#/components/mediaTypes/Event")))
    }
}
```

### X-properties

Vendor extensions decode into `xProperties` maps and are restored on encode:

```kotlin
spec.update {
    xPropertiesOrNull = (xPropertiesOrNull ?: emptyMap()) + ("x-internal" to JsonPrimitive(true))
}

spec.update {
    xProperties.put("x-owner", JsonPrimitive("pets"))   // when the map exists
}
```

`xProperties` is a nullable map like any other: `xProperties.put(…)` requires it
to be present, `xPropertiesOrNull = …` creates or replaces it.

`…OrCreate` steps do both in one call when the value can be empty (maps and
lists) or built with defaults (`Components`, `RequestBody`, `PathItem`, `Schema`,
`Operation`, `Response`, `MediaType`):

```kotlin
spec.update {
    componentsOrCreate { schemasOrCreate.put("Pet", OpenAPIV31Schema()) }
    paths["/pets"].post { requestBodyOrCreate { required = true } }
    serversOrCreate.add(Server(url = "https://api.example.com"))
}
```

## Errors and probing

`update` throws `UpdateMiss` on the first miss and writes nothing:

```kotlin
try {
    spec.update { paths["/dogs"].post { summary = "x" } }
} catch (miss: UpdateMiss) {
    println("${miss.reason} at ${miss.path}")   // Absent at .paths[/dogs]
}
```

`tryUpdate` returns `UpdateResult.Updated(value)` or `UpdateResult.Missed(miss)`:

```kotlin
when (val result = spec.tryUpdate { paths["/pets"].post { requestBody { required = true } } }) {
    is UpdateResult.Updated -> println(OpenAPIV3.encodeToString(result.value))
    is UpdateResult.Missed -> println("${result.miss.reason} at ${result.miss.path}")
}
```

Miss reasons:

| Reason | Meaning |
| --- | --- |
| `Absent` | the path, method, media type, key or property has no value (or is `null`) |
| `IsReference` | the value is a `$ref`, not the concrete value the step needs |
| `WrongType` | the union member is a different type (for example a boolean where a schema was requested) |
| `WrongVersion` | the document is not the version selected by a `vNN` prism |
| `NotSupportedInVersion` | the field does not exist on this document's concrete version |

Paths are absolute from the document. Shared steps omit a version step, e.g.
`.paths[/pets].query`; prism steps include it, e.g.
`.paths[/pets].post.requestBody.jsonMediaType.schema.v31`.

Edits are all-or-nothing: if the third statement of a block misses, none of the
first two are kept.

`tryUpdate` returns an `UpdateResult`; `valueOrNull()`, `valueOrThrow()` and
`fold { }` skip the `when`:

```kotlin
val updated = spec.tryUpdate { paths["/pets"].post.summary = "x" }
updated.valueOrNull()?.let(OpenAPIV3::encodeToString)
```

## Reference

| Member | Meaning |
| --- | --- |
| `doc.update { … }` | apply edits, return a new document, throw `UpdateMiss` on the first miss |
| `doc.tryUpdate { … }` | same, returning `UpdateResult` instead of throwing |
| `UpdateResult.valueOrNull()` / `.valueOrThrow()` / `.fold { }` | unwrap a result |
| `Cursor<A>.current` | the focused value; assigning writes it back |
| `Cursor<A>.currentOrNull()` | the focused value, or `null` on a miss |
| `Cursor<A>.invoke { … }` | scope several edits on the same focus |
| `Cursor<A>.focus(label, get, set, reason)` | the primitive every step is built from |
| `Cursor<Map<K, V>>.get(key)` | focus a map entry (miss when absent) |
| `Cursor<Map<K, V>>.put(key, value)` / `.remove(key)` | write whole entries |
| `Cursor<List<T>>.get(index)` / `.add(value)` | focus an element / append |

Generated conventions:

- shared properties use generic receivers: `<T : Schema> Cursor<T>.name`; their
  families expose version prisms (`val Cursor<Schema>.v31: Cursor<OpenAPIV31Schema>`)
- concrete/common properties use `Cursor<OpenAPIV31Schema>.name`
- both sides use `PropertyOps` for the read/write/create operations; the
  accessor shapes are:
  - a leaf property is a `var Cursor<T>.name`
  - a navigable property is a `val Cursor<T>.name: Cursor<Child>`
  - a nullable navigable adds `var Cursor<T>.nameOrNull: Child?` for creation,
    clearing and whole-value replacement
  - a nullable creatable value adds `val Cursor<T>.nameOrCreate: Cursor<Child>`,
    which creates an empty map/list or a default instance on first access
  - a map of navigable values adds `fun Cursor<T>.name(vararg keys: String, block)`
- shared unions get `as<Family>` steps; concrete versioned unions keep
  `as<ConcreteType>` steps

## Limits

- **No `.all` fan-out.** Select named keys with the block accessors, or iterate
  `cursor.current` yourself. The traversal is deliberately explicit.
- **No `$ref` resolution.** References are values; a step that needs the target
  reports `IsReference`. Replace them with `…OrNull`.
- **Present `null` map values and list elements are not focusable.** A missing
  key/index and a present `null` element both report `Absent`; replace the whole
  container through its `…OrNull` accessor or `put`.
- **Cursors are single-use and must not escape the block.** They hold writes to a
  local copy; using one after `update` returns is meaningless.

## Generated code

The single generator emits the hybrid cursor:

- `src/commonMain/kotlin/.../cursor/generated/shared/` contains one generic file
  per shared model family / union (`Shared<Type>Cursors.kt`), including the
  `v20`/`v30`/`v31`/`v32` prisms. Each shared property has one
  `List<PropertyOps<Family>?>` with an entry per concrete model type (`null`
  when the property is unavailable), and a per-family index lambda does the
  single `when` dispatch. The focus, `OrNull`, `OrCreate` and map-element
  accessors are thin wrappers over the runtime helpers in `PropertyOps.kt`.
- `src/commonMain/kotlin/.../cursor/generated/` contains the unversioned shared
  data classes (`InfoObject`, `Server`, ...) and concrete-only files for the
  conflicting fields and unshared object graphs (`OpenAPIV31SchemaCursors.kt`
  contains only `type`, `discriminator`, `exclusiveMinimum/Maximum`, etc.).
  These use the same pattern: one `PropertyOps<Type>` per property and thin
  accessors over the runtime helpers.

The output is committed (it is the module's public API, so it is reviewable and
binary-compatibility-checkable) and verified against the model by:

- `:kotlin-openapi-bindings-cursor-generator:generateCursors` — regenerate;
- coverage tests that every shared property is declared, every concrete
  property is covered by shared or specifics without duplication, every prism
  and union narrowing exists, and no stale file lingers;
- a CI step that regenerates and fails on any working-tree change.

Do not edit the generated files by hand. Change the model or the generator and
regenerate. GitHub collapses them in diffs via `.gitattributes`
(`linguist-generated=true`).
