package io.bridgeguard.core

import kotlinx.serialization.json.*

/** Explicit versioned codec, independent of compiler serialization plugins. */
object SnapshotJson {
    private val json = Json { prettyPrint = true }

    fun encode(snapshot: ApiSnapshot): String {
        val normalized = snapshot.normalized()
        return json.encodeToString(JsonObject.serializer(), buildJsonObject {
            put("schemaVersion", normalized.schemaVersion)
            put("module", normalized.module)
            put("target", target(normalized.target))
            put("extraction", buildJsonObject {
                put("method", normalized.extraction.method)
                put("identityScheme", normalized.extraction.identityScheme)
                put("completeKinds", strings(normalized.extraction.completeKinds.map { it.name }.sorted()))
                if (normalized.extraction.completeScopes.isNotEmpty()) {
                    put("completeScopes", JsonArray(normalized.extraction.completeScopes
                        .sortedWith(compareBy({ it.kind.name }, { it.owner ?: "" })).map { scope -> buildJsonObject {
                            put("kind", scope.kind.name)
                            put("owner", scope.owner?.let(::JsonPrimitive) ?: JsonNull)
                        } }))
                }
                put("toolchain", buildJsonObject {
                    normalized.extraction.toolchain.toSortedMap().forEach { (key, value) -> put(key, value) }
                })
                put("limitations", strings(normalized.extraction.limitations))
            })
            put("availableTargets", normalized.availableTargets?.sortedBy { it.toString() }?.map(::target)?.let(::JsonArray) ?: JsonNull)
            normalized.artifactIdentity?.let { identity -> put("artifactIdentity", buildJsonObject {
                put("format", identity.format)
                put("artifactSha256", identity.artifactSha256)
                put("compilerInputsSha256", identity.compilerInputsSha256)
            }) }
            normalized.verifiedTargets?.let { put("verifiedTargets", JsonArray(it.sortedBy(ApiTarget::toString).map(::target))) }
            normalized.advertisedTargets?.let { put("advertisedTargets", JsonArray(it.sortedBy(ApiTarget::toString).map(::target))) }
            put("declarations", JsonArray(normalized.declarations.map(::declaration)))
            normalized.evidence?.let { evidence -> put("evidence", buildJsonObject {
                evidence.digesterDump?.let { put("digesterDump", it) }
                put("complete", evidence.complete)
                put("limitations", strings(evidence.limitations))
                put("declarations", JsonArray(evidence.declarations.map { observation -> buildJsonObject {
                    put("identity", observation.identity)
                    observation.signature?.let { put("signature", it) }
                    put("sources", strings(observation.sources.sorted()))
                    put("state", observation.state.name)
                    observation.detail?.let { put("detail", it) }
                    if (observation.signatureComplete) put("signatureComplete", true)
                } }))
            }) }
        }) + "\n"
    }

    fun decode(text: String): ApiSnapshot {
        val root = json.parseToJsonElement(text).jsonObject
        val schemaField = root.getValue("schemaVersion").jsonPrimitive
        require(!schemaField.isString) { "Snapshot schema version must be a number" }
        val schema = schemaField.int
        require(schema in 1..SNAPSHOT_SCHEMA_VERSION) { "Unsupported snapshot schema: $schema" }
        val extraction = root.getValue("extraction").jsonObject
        return ApiSnapshot(
            module = root.string("module"),
            target = readTarget(root.getValue("target")),
            extraction = ExtractionMetadata(
                method = extraction.string("method"),
                identityScheme = extraction.string("identityScheme"),
                completeKinds = extraction.stringList("completeKinds")?.map { DeclarationKind.valueOf(it) }?.toSet()
                    ?: emptySet(),
                toolchain = extraction.getValue("toolchain").jsonObject.mapValues { (_, value) -> value.strictString() },
                limitations = extraction.stringList("limitations") ?: emptyList(),
                completeScopes = extraction.optional("completeScopes")?.jsonArray?.map { item ->
                    val scope = item.jsonObject
                    InventoryScope(DeclarationKind.valueOf(scope.string("kind")), scope.optionalString("owner"))
                }?.toSet().orEmpty(),
            ),
            declarations = root.getValue("declarations").jsonArray.map(::readDeclaration),
            schemaVersion = schema,
            availableTargets = readTargetSet(root.optional("availableTargets")),
            artifactIdentity = root.optional("artifactIdentity")?.jsonObject?.let {
                ArtifactIdentity(it.string("artifactSha256"), it.string("compilerInputsSha256"), it.string("format"))
            },
            verifiedTargets = readTargetSet(root.optional("verifiedTargets")),
            advertisedTargets = readTargetSet(root.optional("advertisedTargets")),
            evidence = root.optional("evidence")?.jsonObject?.let { evidence -> ArtifactEvidence(
                digesterDump = evidence.optionalString("digesterDump"),
                declarations = evidence.getValue("declarations").jsonArray.map { record -> record.jsonObject.let {
                    DeclarationEvidence(it.string("identity"), it.optionalString("signature"),
                        it.stringList("sources")!!.toSet(), EvidenceState.valueOf(it.string("state")), it.optionalString("detail"),
                        it.optionalBoolean("signatureComplete") ?: false)
                } },
                complete = evidence.optionalBoolean("complete") ?: false,
                limitations = evidence.stringList("limitations").orEmpty(),
            ) },
        ).normalized()
    }

    internal fun declaration(value: Declaration): JsonObject = buildJsonObject {
        put("identity", value.identity)
        put("kind", value.kind.name)
        put("name", value.name)
        put("owner", value.owner?.let(::JsonPrimitive) ?: JsonNull)
        put("parameters", value.parameters?.map { parameter -> buildJsonObject {
            put("label", parameter.label?.let(::JsonPrimitive) ?: JsonNull)
            put("type", type(parameter.type))
        } }?.let(::JsonArray) ?: JsonNull)
        put("returnType", type(value.returnType))
        put("propertyType", type(value.propertyType))
        put("writable", value.writable?.let(::JsonPrimitive) ?: JsonNull)
        put("required", value.required?.let(::JsonPrimitive) ?: JsonNull)
        put("open", value.open?.let(::JsonPrimitive) ?: JsonNull)
        put("availability", value.availability?.let { availability -> buildJsonObject {
            put("introduced", availability.introduced?.let(::JsonPrimitive) ?: JsonNull)
            put("unavailable", availability.unavailable?.let(::JsonPrimitive) ?: JsonNull)
            availability.deprecated?.let { put("deprecated", it) }
            availability.obsoleted?.let { put("obsoleted", it) }
        } } ?: JsonNull)
        put("selector", value.selector?.let(::JsonPrimitive) ?: JsonNull)
        put("genericParameters", value.genericParameters?.let(::strings) ?: JsonNull)
        put("inheritance", value.inheritance?.let(::strings) ?: JsonNull)
        put("conformances", value.conformances?.let(::strings) ?: JsonNull)
        value.isThrowing?.let { put("isThrowing", it) }
        value.isAsync?.let { put("isAsync", it) }
    }

    private fun readDeclaration(element: JsonElement): Declaration {
        val objectValue = element.jsonObject
        return Declaration(
            identity = objectValue.string("identity"),
            kind = DeclarationKind.valueOf(objectValue.string("kind")),
            name = objectValue.string("name"),
            owner = objectValue.optionalString("owner"),
            parameters = objectValue.optional("parameters")?.jsonArray?.map { parameter ->
                Parameter(parameter.jsonObject.optionalString("label"), readType(parameter.jsonObject.optional("type")))
            },
            returnType = readType(objectValue.optional("returnType")),
            propertyType = readType(objectValue.optional("propertyType")),
            writable = objectValue.optionalBoolean("writable"),
            required = objectValue.optionalBoolean("required"),
            open = objectValue.optionalBoolean("open"),
            availability = objectValue.optional("availability")?.jsonObject?.let {
                Availability(it.optionalString("introduced"), it.optionalBoolean("unavailable"), it.optionalBoolean("deprecated"), it.optionalString("obsoleted"))
            },
            selector = objectValue.optionalString("selector"),
            genericParameters = objectValue.stringList("genericParameters"),
            inheritance = objectValue.stringList("inheritance"),
            conformances = objectValue.stringList("conformances"),
            isThrowing = objectValue.optionalBoolean("isThrowing"),
            isAsync = objectValue.optionalBoolean("isAsync"),
        )
    }

    private fun target(value: ApiTarget) = buildJsonObject {
        put("platform", value.platform)
        put("variant", value.variant?.let(::JsonPrimitive) ?: JsonNull)
        put("architecture", value.architecture)
    }

    private fun readTargetSet(element: JsonElement?): Set<ApiTarget>? = element?.jsonArray?.map(::readTarget)?.let { targets ->
        require(targets.size == targets.toSet().size) { "Duplicate artifact targets" }
        targets.toSet()
    }

    private fun readTarget(element: JsonElement) = element.jsonObject.let {
        ApiTarget(it.string("platform"), it.optionalString("variant"), it.string("architecture"))
    }

    private fun type(value: ApiType?): JsonElement = value?.let { known -> buildJsonObject {
        put("spelling", known.spelling)
        put("nullability", known.nullability.name)
    } } ?: JsonNull

    private fun readType(element: JsonElement?): ApiType? = element?.jsonObject?.let {
        ApiType(it.string("spelling"), Nullability.valueOf(it.string("nullability")))
    }

    private fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))
    private fun JsonElement.strictString(): String = jsonPrimitive.let {
        require(it.isString) { "Expected JSON string" }
        it.content
    }
    private fun JsonObject.string(key: String): String = getValue(key).strictString()
    private fun JsonObject.optional(key: String): JsonElement? = this[key]?.takeUnless { it is JsonNull }
    private fun JsonObject.optionalString(key: String): String? = optional(key)?.strictString()
    private fun JsonObject.optionalBoolean(key: String): Boolean? = optional(key)?.jsonPrimitive?.let {
        require(!it.isString) { "Expected JSON boolean" }
        it.boolean
    }
    private fun JsonObject.stringList(key: String): List<String>? = optional(key)?.jsonArray?.map { it.strictString() }
}
