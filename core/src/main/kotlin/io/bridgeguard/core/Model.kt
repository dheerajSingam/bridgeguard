package io.bridgeguard.core

const val SNAPSHOT_SCHEMA_VERSION = 3

enum class DeclarationKind { CLASS, PROTOCOL, ENUM, ENUM_CASE, FUNCTION, METHOD, INITIALIZER, PROPERTY, STRUCT, TYPE_ALIAS }
enum class Nullability { NON_NULL, NULLABLE, UNKNOWN }

/** Independent observations can expose declarations or signature changes absent from a graph. */
enum class EvidenceState { CONFIRMED, PARTIAL, MISSING_SIGNATURE, CONFLICTING, UNSUPPORTED }

data class DeclarationEvidence(
    val identity: String,
    val signature: String?,
    val sources: Set<String>,
    val state: EvidenceState,
    val detail: String? = null,
    /** A partial observation may retain exact, complete independent source declaration text.
     * Label-only or otherwise incomplete signatures must leave this false. */
    val signatureComplete: Boolean = false,
) {
    init {
        require(identity.isNotBlank() && sources.isNotEmpty() && sources.none { it.isBlank() })
        require(signature == null || signature.isNotBlank())
        require(state != EvidenceState.CONFIRMED || signature != null)
        require(!signatureComplete || signature != null)
    }
}

/** The saved compiler dump enables a subsequent Apple-tool comparison; stable declaration
 * signatures enable conservative portable comparisons without requiring Xcode. */
data class ArtifactEvidence(
    val digesterDump: String? = null,
    val declarations: List<DeclarationEvidence> = emptyList(),
    val complete: Boolean = false,
    val limitations: List<String> = emptyList(),
) {
    init {
        require(digesterDump == null || digesterDump.isNotBlank())
        require(declarations.map { it.identity }.toSet().size == declarations.size) { "Duplicate independent declaration evidence identities" }
    }

    fun normalized(): ArtifactEvidence = copy(
        declarations = declarations.sortedBy { it.identity },
        limitations = limitations.distinct().sorted(),
    )
}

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
    val evidence: ArtifactEvidence? = null,
    val artifactIdentity: ArtifactIdentity? = null,
    /** All verified targets, even when another slice is invalid or cannot be inspected. */
    val verifiedTargets: Set<ApiTarget>? = null,
    /** Complete target advertisements, parsed from bundle metadata (not binary proof). */
    val advertisedTargets: Set<ApiTarget>? = null,
) {
    init {
        require(schemaVersion in 1..SNAPSHOT_SCHEMA_VERSION) { "Unsupported snapshot schema: $schemaVersion" }
        require(schemaVersion >= 2 || evidence == null) { "Independent evidence requires snapshot schema 2" }
        require(schemaVersion >= 3 || (artifactIdentity == null && verifiedTargets == null && advertisedTargets == null)) {
            "Artifact identity and partial target evidence require snapshot schema 3"
        }
        require(advertisedTargets == null || verifiedTargets == null || advertisedTargets.containsAll(verifiedTargets)) {
            "Verified targets must be advertised"
        }
        require(availableTargets == null || verifiedTargets == null || availableTargets == verifiedTargets) {
            "Complete and verified target inventories disagree"
        }
        require(availableTargets == null || advertisedTargets == null || availableTargets == advertisedTargets) {
            "Complete and advertised target inventories disagree"
        }
        require(module.isNotBlank()) { "Module must be nonblank" }
        require(declarations.map { it.identity }.toSet().size == declarations.size) { "Duplicate declaration identities" }
        require(availableTargets == null || target in availableTargets) { "Snapshot target must be included in known artifact targets" }
    }

    fun normalized(): ApiSnapshot = copy(
        declarations = declarations.map { it.normalized() }.sortedBy { it.identity },
        extraction = extraction.copy(limitations = extraction.limitations.distinct().sorted()),
        evidence = evidence?.normalized(),
    )
}
