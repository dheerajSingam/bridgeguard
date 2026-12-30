package io.bridgeguard.core

const val SNAPSHOT_SCHEMA_VERSION = 1

enum class DeclarationKind { CLASS, PROTOCOL, ENUM, ENUM_CASE, FUNCTION, METHOD, INITIALIZER, PROPERTY, STRUCT, TYPE_ALIAS }
enum class Nullability { NON_NULL, NULLABLE, UNKNOWN }

/** Complete inventory of a declaration kind within one exact Swift owner (null for module scope). */
data class InventoryScope(val kind: DeclarationKind, val owner: String?)

data class ApiTarget(val platform: String, val variant: String?, val architecture: String) {
    init {
        require(platform.isNotBlank() && architecture.isNotBlank() && (variant == null || variant.isNotBlank())) {
            "Target platform, architecture and any variant must be nonblank"
        }
    }
    override fun toString(): String = listOfNotNull(platform, variant, architecture).joinToString("-")
}

data class ExtractionMetadata(
    val method: String,
    val identityScheme: String,
    val completeKinds: Set<DeclarationKind> = emptySet(),
    val toolchain: Map<String, String> = emptyMap(),
    val limitations: List<String> = emptyList(),
    val completeScopes: Set<InventoryScope> = emptySet(),
) {
    init { require(method.isNotBlank() && identityScheme.isNotBlank()) }

    fun covers(declaration: Declaration): Boolean = declaration.kind in completeKinds ||
        InventoryScope(declaration.kind, declaration.owner) in completeScopes

    /** Legacy live snapshots did not distinguish header-only from binary-backed extraction. */
    val uncorroboratedLiveArtifact: Boolean
        get() = completeKinds.isEmpty() && completeScopes.isEmpty() &&
            (toolchain["artifactObservation"] == "binary-backed" ||
                (toolchain["artifactObservation"] == null && "targetEvidence" in toolchain))
}

data class ApiType(val spelling: String, val nullability: Nullability = Nullability.UNKNOWN) {
    init { require(spelling.isNotBlank()) }

    fun normalized(): ApiType = copy(spelling = spelling.trim()
        .replace(Regex("\\s+"), " ")
        .replace(Regex("\\s*([<>,.\\[\\]()?:!&])\\s*"), "$1")
        .replace(Regex("\\s*->\\s*"), "->"))
}

/** A null label means unknown. An underscore denotes an explicitly unlabeled parameter. */
data class Parameter(val label: String?, val type: ApiType?) {
    init { require(label == null || label.isNotBlank()) }
}

data class Availability(
    val introduced: String? = null,
    val unavailable: Boolean? = null,
    val deprecated: Boolean? = null,
    val obsoleted: String? = null,
) {
    init { require(listOfNotNull(introduced, obsoleted).all { it.matches(Regex("[0-9]+(\\.[0-9]+)*")) }) }
}

/** The name is the exported base name. Owner references another declaration's stable identity. */
data class Declaration(
    val identity: String,
    val kind: DeclarationKind,
    val name: String,
    val owner: String? = null,
    val parameters: List<Parameter>? = null,
    val returnType: ApiType? = null,
    val propertyType: ApiType? = null,
    val writable: Boolean? = null,
    val required: Boolean? = null,
    val open: Boolean? = null,
    val availability: Availability? = null,
    val selector: String? = null,
    val genericParameters: List<String>? = null,
    val inheritance: List<String>? = null,
    val conformances: List<String>? = null,
    val isThrowing: Boolean? = null,
    val isAsync: Boolean? = null,
) {
    init {
        require(identity.isNotBlank() && name.isNotBlank()) { "Declaration identity and name must be nonblank" }
        require(owner == null || (owner.isNotBlank() && owner != identity)) { "Invalid declaration owner for $identity" }
    }

    fun normalized(): Declaration = copy(
        parameters = parameters?.map { it.copy(type = it.type?.normalized()) },
        returnType = returnType?.normalized(),
        propertyType = propertyType?.normalized(),
        inheritance = inheritance?.distinct()?.sorted(),
        conformances = conformances?.distinct()?.sorted(),
    )
}

data class ApiSnapshot(
    val module: String,
    val target: ApiTarget,
    val extraction: ExtractionMetadata,
    val declarations: List<Declaration>,
    val schemaVersion: Int = SNAPSHOT_SCHEMA_VERSION,
    val availableTargets: Set<ApiTarget>? = null,
) {
    init {
        require(schemaVersion == SNAPSHOT_SCHEMA_VERSION) { "Unsupported snapshot schema: $schemaVersion" }
        require(module.isNotBlank()) { "Module must be nonblank" }
        require(declarations.map { it.identity }.toSet().size == declarations.size) { "Duplicate declaration identities" }
        require(availableTargets == null || target in availableTargets) { "Snapshot target must be included in known artifact targets" }
    }

    fun normalized(): ApiSnapshot = copy(
        declarations = declarations.map { it.normalized() }.sortedBy { it.identity },
        extraction = extraction.copy(limitations = extraction.limitations.distinct().sorted()),
    )
}
