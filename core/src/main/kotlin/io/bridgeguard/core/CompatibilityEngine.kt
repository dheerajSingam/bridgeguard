package io.bridgeguard.core

import java.math.BigInteger
import kotlinx.serialization.json.*

enum class Severity { BREAKING, POTENTIAL_BREAKING, COMPATIBLE, INFORMATIONAL, UNKNOWN }
enum class ComparisonStatus { BREAKING, POTENTIAL_BREAKING, COMPATIBLE, INCONCLUSIVE }

data class Finding(
    val ruleId: String,
    val severity: Severity,
    val identity: String?,
    val before: Declaration?,
    val after: Declaration?,
    val message: String,
    val evidence: List<String> = emptyList(),
    val remediation: String? = null,
)

data class ComparisonReport(
    val status: ComparisonStatus,
    val baseline: ApiSnapshot,
    val candidate: ApiSnapshot,
    val findings: List<Finding>,
    val coverageWarnings: List<String>,
    val comparableProvenance: Boolean = true,
    val sufficientEvidence: Boolean = false,
    val digesterComparisonClean: Boolean = false,
) {
    /**
     * Equality of the normalized, nonempty observations, including extractor provenance.
     * This is deliberately independent of whether the inventory is complete.
     */
    val observationsUnchanged: Boolean
        get() = baseline.declarations.isNotEmpty() && baseline == candidate

    /** Version-only changes can be accepted with warnings when both compilers independently corroborate observations. */
    val comparableObservationsUnchanged: Boolean
        get() = sufficientEvidence && comparableProvenance && baseline.declarations.isNotEmpty() &&
            baseline.declarations == candidate.declarations && baseline.availableTargets == candidate.availableTargets &&
            findings.none { it.severity in setOf(Severity.BREAKING, Severity.POTENTIAL_BREAKING, Severity.UNKNOWN) }

    /** A live binary-backed graph-only result can miss actual public exports, including underscores. */
    val unchangedCoverageAcceptable: Boolean
        get() = comparableObservationsUnchanged

    /** Only corroborated additions, with all previous observations preserved. */
    val onlyConfirmedAdditions: Boolean
        get() = sufficientEvidence && baseline.declarations.isNotEmpty() && comparableProvenance &&
            findings.isNotEmpty() && findings.all { it.severity == Severity.COMPATIBLE && it.ruleId in setOf("BG015", "BG014") } &&
            candidate.declarations.toSet().containsAll(baseline.declarations)

    /** Warning-only deprecation can be bounded-compatible when the independent interface
     * change is fully reconciled. Warnings-as-errors can still fail a configured contract. */
    val onlyInformationalChanges: Boolean
        get() = sufficientEvidence && comparableProvenance && findings.isNotEmpty() &&
            findings.all { it.ruleId == "BG012" && it.severity == Severity.INFORMATIONAL }

    /** Only these review outcomes have positive evidence and no unresolved API changes. */
    val coverageOnly: Boolean
        get() = status == ComparisonStatus.INCONCLUSIVE &&
            ((findings.isEmpty() && unchangedCoverageAcceptable) || onlyConfirmedAdditions || onlyInformationalChanges)
}

/** Compares structured source API observations. It never assumes unrelated IDs are a rename. */
object CompatibilityEngine {
    @JvmOverloads
    fun compare(baseline: ApiSnapshot, candidate: ApiSnapshot, independentFindings: List<Finding> = emptyList(),
                digesterComparisonClean: Boolean = false): ComparisonReport {
        val old = baseline.normalized()
        val new = candidate.normalized()
        val findings = independentFindings.toMutableList()
        val warnings = mutableListOf<String>()
        var comparableProvenance = true
        var sufficientEvidence = false
        fun result(): ComparisonReport {
            val ordered = findings.sortedWith(compareBy<Finding>({ it.ruleId }, { it.identity ?: "" }, { it.message }))
            if (!sufficientEvidence && warnings.isEmpty() && ordered.none { it.severity in setOf(Severity.BREAKING, Severity.POTENTIAL_BREAKING, Severity.UNKNOWN) }) {
                warnings += "The comparison lacks sufficient positive evidence to establish compatibility. Review the recorded observations and re-extract the historical and candidate artifacts when possible."
            }
            val status = when {
                ordered.any { it.severity == Severity.BREAKING } -> ComparisonStatus.BREAKING
                ordered.any { it.severity == Severity.POTENTIAL_BREAKING } -> ComparisonStatus.POTENTIAL_BREAKING
                !sufficientEvidence || warnings.isNotEmpty() || ordered.any { it.severity == Severity.UNKNOWN } -> ComparisonStatus.INCONCLUSIVE
                else -> ComparisonStatus.COMPATIBLE
            }
            return ComparisonReport(status, old, new, ordered, warnings.distinct(), comparableProvenance,
                sufficientEvidence, digesterComparisonClean)
        }
        if (old.module != new.module) {
            findings += Finding("BG013", Severity.BREAKING, null, null, null,
                "Replacement artifact exposes a different public module name", listOf(old.module, new.module),
                "Continue exposing the previous public module name.")
            return result()
        }
        val oldTargets = old.availableTargets
        val newTargets = new.availableTargets
        val oldVerified = old.verifiedTargets ?: oldTargets
        val newAdvertised = new.advertisedTargets ?: newTargets
        // A verified historical target absent from a completely parsed advertisement is
        // confirmed removed, even if another slice of the candidate could not be validated.
        if (oldVerified != null && newAdvertised != null) {
            for (removed in (oldVerified - newAdvertised).sortedBy { it.toString() }) {
                findings += Finding("BG014", Severity.BREAKING, null, null, null,
                    "Candidate artifact no longer supports the verified baseline target $removed", listOf(removed.toString()),
                    "Ship the required platform and architecture slice.")
            }
        }
        if (oldTargets != null && newTargets != null) {
            for (added in (newTargets - oldTargets).sortedBy { it.toString() }) {
                findings += Finding("BG014", Severity.COMPATIBLE, null, null, null,
                    "Candidate artifact supports an additional verified target $added")
            }
        }
        fun requiresCompleteTargets(snapshot: ApiSnapshot): Boolean =
            snapshot.extraction.toolchain["artifactObservation"] == "binary-backed" ||
                snapshot.extraction.toolchain["targetEvidence"] == "XCFRAMEWORK_METADATA" ||
                snapshot.extraction.toolchain["targetInventory"] == "incomplete" ||
                snapshot.verifiedTargets != null || snapshot.advertisedTargets != null
        val incompleteTargets = (oldTargets == null && requiresCompleteTargets(old)) ||
            (newTargets == null && requiresCompleteTargets(new)) || oldTargets == null && newTargets != null ||
            oldTargets != null && newTargets == null
        if (incompleteTargets) {
            findings += Finding("BG014", Severity.UNKNOWN, null, null, null,
                "Complete validated target evidence is missing from one or both artifacts; target retention cannot be established.",
                remediation = "Re-extract both artifacts with validated binary and XCFramework target metadata.")
        } else if (oldTargets == null && newTargets == null) {
            warnings += "Complete validated binary target inventories are unavailable for these snapshots."
        }
        if (old.target != new.target) {
            comparableProvenance = false
            if (oldTargets == null && newTargets != null && old.target !in newTargets) {
                // A selected target alone is insufficient proof that the old binary supported it.
                warnings += "The selected baseline target ${old.target} is absent from the candidate target inventory; validated baseline target evidence is missing."
            } else if (newTargets != null && old.target !in newTargets && oldTargets != null && findings.none { it.ruleId == "BG014" && it.severity == Severity.BREAKING }) {
                findings += Finding("BG014", Severity.BREAKING, null, null, null,
                    "Candidate artifact no longer advertises the baseline target", listOf(old.target.toString()),
                    "Ship the required platform and architecture slice.")
            } else {
                warnings += "Snapshots have different targets (${old.target}, ${new.target}); compare the same target."
            }
            return result()
        }
        if (old.extraction.identityScheme != new.extraction.identityScheme) {
            comparableProvenance = false
            warnings += "Declaration identity schemes differ; matching would be unreliable."
            return result()
        }
        val versionKeys = setOf("swift", "swiftVersion", "xcodeVersion", "sdkVersion", "kotlinVersion", "kotlinCompilerVersion", "digesterVersion")
        val provenance = old.extraction.toolchain.keys + new.extraction.toolchain.keys
        val changedKeys = provenance.filter { old.extraction.toolchain[it] != new.extraction.toolchain[it] }
        val mismatches = changedKeys.sorted().map { key ->
            val oldValue = old.extraction.toolchain[key]
            val newValue = new.extraction.toolchain[key]
            "$key: baseline=${oldValue ?: "unrecorded"}; candidate=${newValue ?: "unrecorded"}"
        }.toMutableList()
        if (old.extraction.method != new.extraction.method) {
            mismatches += "extraction method: baseline=${old.extraction.method}; candidate=${new.extraction.method}"
        }
        if (mismatches.isNotEmpty()) {
            warnings += mismatches.map { "Extraction provenance mismatch ($it)." }
            warnings += "Observed imported APIs may differ across extraction environments. These findings compare the recorded Swift interfaces; they do not identify whether Kotlin source or importer behavior caused the change. Re-extract the approved artifact using the candidate toolchain, review the differences, and explicitly approve a migrated baseline."
            comparableProvenance = old.extraction.method == new.extraction.method && changedKeys.all {
                (it in versionKeys && old.extraction.toolchain[it] != null && new.extraction.toolchain[it] != null) ||
                    (it == "targetEvidence" && oldTargets != null && newTargets != null && old.target == new.target &&
                        old.extraction.toolchain[it] != null && new.extraction.toolchain[it] != null)
            }
        }
        for (key in listOf("inventoryMechanism", "digesterFormat")) {
            val oldValue = old.extraction.toolchain[key]
            val newValue = new.extraction.toolchain[key]
            if (oldValue != newValue) {
                warnings += "Inventory corroboration differs ($key: baseline=${oldValue ?: "unrecorded"}; candidate=${newValue ?: "unrecorded"}). Coverage may differ."
            }
        }
        val completeKinds = old.extraction.completeKinds intersect new.extraction.completeKinds
        val missingKinds = DeclarationKind.entries.toSet() - completeKinds
        if (missingKinds.isNotEmpty()) {
            warnings += "Complete declaration inventories were not established for: ${missingKinds.map { it.name }.sorted().joinToString()}."
        }
        warnings += old.extraction.limitations.map { "Baseline: $it" }
        warnings += new.extraction.limitations.map { "Candidate: $it" }
        if (old.extraction.uncorroboratedLiveArtifact || new.extraction.uncorroboratedLiveArtifact) {
            warnings += "A live artifact snapshot lacks corroborated declaration inventory or verified header-only provenance. Identical graph-only observations can omit exported declarations; review is required. Re-extract with Digester-compatible compiler inputs when possible."
        }
        val before = old.declarations.associateBy { it.identity }
        val after = new.declarations.associateBy { it.identity }
        val coverageShrank = (old.extraction.completeKinds - new.extraction.completeKinds).isNotEmpty() ||
            old.extraction.completeScopes.any { scope -> scope.kind !in new.extraction.completeKinds &&
                (scope.owner == null || scope.owner in after) && scope !in new.extraction.completeScopes }
        if (coverageShrank) {
            warnings += "Candidate declaration inventory coverage shrank; review the extraction differences before approving a new baseline."
        }
        // A changed Objective-C identity can still expose the same Swift source signature.
        // An exact alternate signature is evidence against declaring the old Swift entry point removed.
        fun swiftShape(declaration: Declaration, inventory: Map<String, Declaration>): SwiftShape {
            val owners = mutableListOf<String>()
            val visited = mutableSetOf(declaration.identity)
            var owner = declaration.owner
            while (owner != null && visited.add(owner)) {
                val parent = inventory[owner]
                owners += parent?.let { "${it.kind}:${it.name}" } ?: owner
                owner = parent?.owner
            }
            // A changed @Throws export can replace the Objective-C selector while keeping the
            // Swift name and argument shape. Effects are compared separately; async projections
            // remain distinct. Metadata about availability is not part of overload identity.
            return SwiftShape(owners, declaration.copy(identity = "swift-shape", owner = null, selector = null,
                isThrowing = null, availability = null))
        }
        val removedShapes = before.values.filter { it.identity !in after }.map { swiftShape(it, before) }.toSet()
        val addedByShape = after.values.filter { it.identity !in before }.groupBy { swiftShape(it, after) }
        val addedShapes = addedByShape.keys
        val independence = independentAbsences(old, new)
        // A removed owner also establishes the absence of its previously exported members,
        // provided the owner's own absence is corroborated and no equivalent Swift shape remains.
        fun removedWithCoverage(declaration: Declaration, visited: MutableSet<String>): Boolean {
            if (!visited.add(declaration.identity) || declaration.identity in after || swiftShape(declaration, before) in addedShapes) return false
            if (declaration.identity in independence.retained) return false
            if (new.extraction.covers(declaration) || declaration.identity in independence.confirmed) return true
            return declaration.owner?.let(before::get)?.let { removedWithCoverage(it, visited) } ?: false
        }
        val validOldOwnership = validateOwnership(old, "Baseline", warnings)
        val validNewOwnership = validateOwnership(new, "Candidate", warnings)
        val validOwnership = validOldOwnership && validNewOwnership
        val unobservedFields = mutableSetOf<String>()
        for ((snapshot, inventory) in listOf(old to before, new to after)) {
            for (declaration in snapshot.declarations) {
                val isProtocolMember = declaration.owner?.let { inventory[it]?.kind } == DeclarationKind.PROTOCOL
                unobservedFields += unknownFields(declaration, isProtocolMember)
            }
        }
        for ((identity, declaration) in before) {
            val replacement = after[identity]
            if (replacement == null) {
                val rule = when (declaration.kind) {
                    DeclarationKind.INITIALIZER -> "BG008"
                    DeclarationKind.ENUM_CASE -> "BG011"
                    else -> "BG001"
                }
                val equivalent = swiftShape(declaration, before) in addedShapes
                val alternate = addedByShape[swiftShape(declaration, before)]?.singleOrNull()
                if (alternate != null && declaration.isThrowing != null && alternate.isThrowing != null &&
                    declaration.isThrowing != alternate.isThrowing && new.extraction.covers(declaration) &&
                    old.extraction.method == new.extraction.method) {
                    findings += Finding("BG004", if (alternate.isThrowing) Severity.BREAKING else Severity.POTENTIAL_BREAKING,
                        identity, declaration, alternate,
                        if (alternate.isThrowing) "Observed replacement Swift callable now throws; previous calls may require try and error handling"
                        else "Observed replacement Swift callable no longer throws; error-handling and protocol signatures may be affected",
                        remediation = "Compile unchanged Swift usages of the callable and verify the exported error contract.")
                    continue
                }
                val confirmed = removedWithCoverage(declaration, mutableSetOf()) && old.extraction.method == new.extraction.method
                findings += Finding(rule,
                    if (confirmed) Severity.BREAKING else Severity.UNKNOWN,
                    identity, declaration, null,
                    when {
                        equivalent -> "Previous compiler identity absent, but an added declaration exposes the same observed Swift signature; verify source compatibility."
                        identity in independence.retained -> "Declaration absent from the symbol graph, but independent compiler or header evidence retains the previous observation; review the conflicting evidence."
                        confirmed -> "Public declaration removed"
                        else -> "Declaration absent from a potentially incomplete candidate inventory"
                    },
                    remediation = "Preserve the previous exported declaration or provide an equivalent compatible entry point.")
            } else {
                findings += compareDeclaration(declaration, replacement)
            }
        }
        if (unobservedFields.isNotEmpty()) {
            warnings += "Some declarations (including additions or removals) have unknown fields: ${unobservedFields.sorted().joinToString()}."
        }
        for ((identity, declaration) in after) {
            if (identity in before) continue
            val equivalent = swiftShape(declaration, after) in removedShapes
            val owner = declaration.owner?.let(after::get)
            val newOwner = owner != null && owner.identity !in before && old.extraction.covers(owner) &&
                swiftShape(owner, after) !in removedShapes
            val established = old.extraction.covers(declaration) || newOwner
            val protocolMember = declaration.owner?.let { before[it]?.kind } == DeclarationKind.PROTOCOL
            val overload = declaration.kind in setOf(DeclarationKind.FUNCTION, DeclarationKind.METHOD, DeclarationKind.INITIALIZER) &&
                before.values.any { it.owner == declaration.owner && it.kind == declaration.kind && it.name == declaration.name }
            val rule = when {
                declaration.kind == DeclarationKind.ENUM_CASE -> "BG011"
                protocolMember && declaration.required != false -> "BG007"
                overload -> "BG010"
                else -> "BG015"
            }
            val severity = when {
                equivalent || !established || !comparableProvenance -> Severity.UNKNOWN
                protocolMember && declaration.required == true -> Severity.BREAKING
                protocolMember && declaration.required == null -> Severity.UNKNOWN
                declaration.kind == DeclarationKind.ENUM_CASE || overload -> Severity.POTENTIAL_BREAKING
                else -> Severity.COMPATIBLE
            }
            val message = when {
                equivalent -> "New compiler identity exposes the same observed Swift signature as an absent declaration; verify source compatibility."
                !established -> "Newly observed declaration; baseline inventory may be incomplete"
                rule == "BG007" -> if (declaration.required == true) "New required protocol member" else "New protocol member has unknown requirement status"
                rule == "BG010" -> "Additional overload may affect resolution of existing calls"
                rule == "BG011" -> "Additional enum case may affect exhaustive switches"
                else -> "Public declaration added"
            }
            findings += Finding(rule, severity, identity, null, declaration, message)
        }
        sufficientEvidence = reconcileEvidence(old, new, findings, warnings, unobservedFields, coverageShrank,
            digesterComparisonClean) && validOwnership && !incompleteTargets
        return result()
    }

    /** A direct compiler declaration and its generated header text provide corroboration
     * for absence even when unrelated inherited declarations leave the owner scope incomplete.
     * Retained compiler identities, alternative same-owner spellings, and retained header
     * declarations prevent classifying a graph disappearance as independently confirmed. */
    private fun independentAbsences(old: ApiSnapshot, new: ApiSnapshot): IndependentAbsences {
        val oldEvidence = old.evidence ?: return IndependentAbsences()
        val newEvidence = new.evidence ?: return IndependentAbsences()
        if (oldEvidence.digesterDump == null || newEvidence.digesterDump == null) return IndependentAbsences()
        fun declarations(dump: String): List<RawDeclaration> {
            val nodes = mutableListOf<RawDeclaration>()
            fun visit(node: JsonObject, owner: String?) {
                val identity = node["usr"]?.jsonPrimitive?.contentOrNull
                val name = node["printedName"]?.jsonPrimitive?.contentOrNull
                val kind = node["declKind"]?.jsonPrimitive?.contentOrNull
                if (identity != null && name != null && kind != null) nodes += RawDeclaration(owner, identity, name, kind)
                if (owner == null && kind == null || node["kind"]?.jsonPrimitive?.contentOrNull == "TypeDecl") {
                    node["children"]?.jsonArray?.forEach { visit(it.jsonObject, identity) }
                }
            }
            visit(digesterRoot(dump), null)
            return nodes
        }
        fun header(record: DeclarationEvidence): String? = if (record.identity.startsWith("header:")) record.signature else
            runCatching { Json.parseToJsonElement(record.signature ?: "").jsonObject["header"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        return try {
            val previous = declarations(oldEvidence.digesterDump).groupBy { it.identity }
            val replacement = declarations(newEvidence.digesterDump)
            val currentDeclarations = new.declarations.associateBy { it.identity }
            val currentHeaders = newEvidence.declarations.mapNotNull { record -> header(record)?.let { record.identity to it } }
            val confirmed = mutableSetOf<String>()
            val retained = mutableSetOf<String>()
            for (record in oldEvidence.declarations) {
                if (record.identity in currentDeclarations || record.state != EvidenceState.CONFIRMED ||
                    "swift-api-digester" !in record.sources) continue
                val usr = record.identity.substringBefore("#swift-projection:")
                val declaration = previous[usr]?.singleOrNull() ?: continue
                val oldHeader = header(record)
                val sameHeader = oldHeader != null && currentHeaders.any { (identity, text) ->
                    text == oldHeader && (declaration.owner == null || identity == record.identity ||
                        currentDeclarations[identity]?.owner == declaration.owner || ":${declaration.owner}:" in identity)
                }
                val sameCompilerDeclaration = replacement.any { it == declaration }
                val alternativeSpelling = replacement.any { it.owner == declaration.owner && it.name == declaration.name && it.kind == declaration.kind }
                if (sameHeader || sameCompilerDeclaration) {
                    retained += record.identity
                } else if (newEvidence.complete && "objc-header" in record.sources && oldHeader != null &&
                    !alternativeSpelling && replacement.none { it.identity == usr }) {
                    confirmed += record.identity
                }
            }
            IndependentAbsences(confirmed, retained)
        } catch (_: IllegalArgumentException) {
            IndependentAbsences()
        } catch (_: NoSuchElementException) {
            IndependentAbsences()
        }
    }

    private data class RawDeclaration(val owner: String?, val identity: String, val name: String, val kind: String)
    private data class IndependentAbsences(val confirmed: Set<String> = emptySet(), val retained: Set<String> = emptySet())

    private fun digesterRoot(text: String): JsonObject {
        val document = Json.parseToJsonElement(text).jsonObject
        require(document.keys == setOf("ABIRoot")) { "Unsupported Swift API Digester document" }
        val root = document.getValue("ABIRoot").jsonObject
        require(root["json_format_version"]?.jsonPrimitive?.intOrNull == 8 && root["children"] is JsonArray) {
            "Missing or unsupported Swift API Digester declaration inventory"
        }
        return root
    }

    /** Independently observed signatures must be retained and reconciled even where the
     * symbol graph has no corresponding declaration. A clean Digester invocation alone
     * cannot establish the integrity of omitted or conflicting observations. */
    private fun reconcileEvidence(old: ApiSnapshot, new: ApiSnapshot, findings: MutableList<Finding>,
                                  warnings: MutableList<String>, unobservedFields: Set<String>, coverageShrank: Boolean,
                                  digesterComparisonClean: Boolean): Boolean {
        val oldEvidence = old.evidence
        val newEvidence = new.evidence
        val evidenceRequired = listOf(old, new).any {
            "artifactObservation" in it.extraction.toolchain ||
                "targetEvidence" in it.extraction.toolchain || it.evidence != null
        }
        val migration = "Re-extract the approved historical framework and candidate using the same supported toolchain, review the differences, and explicitly approve a migrated baseline."
        if (oldEvidence == null || newEvidence == null) {
            if (evidenceRequired) {
                findings += Finding("BG016", Severity.UNKNOWN, null, null, null,
                    "Independent declaration evidence is missing from ${if (oldEvidence == null && newEvidence == null) "both snapshots" else if (oldEvidence == null) "the baseline" else "the candidate"}.",
                    remediation = migration)
                return false
            }
            if (listOf(old, new).any { it.extraction.method == "swift-symbolgraph-extract" }) {
                warnings += "Saved symbol graphs alone do not establish a complete declaration inventory; independent evidence is required to accept unchanged or additive observations."
                return false
            }
            // Authored, complete saved inventories can establish compatibility without an Apple tool.
            return !coverageShrank && unobservedFields.isEmpty() &&
                listOf(old, new).all { it.extraction.completeKinds.containsAll(DeclarationKind.entries) }
        }
        val before = oldEvidence.declarations.associateBy { it.identity }
        val after = newEvidence.declarations.associateBy { it.identity }
        val oldDeclarations = old.declarations.associateBy { it.identity }
        val newDeclarations = new.declarations.associateBy { it.identity }
        warnings += oldEvidence.limitations.map { "Baseline evidence: $it" }
        warnings += newEvidence.limitations.map { "Candidate evidence: $it" }
        val incomplete = !oldEvidence.complete || !newEvidence.complete || oldEvidence.digesterDump == null || newEvidence.digesterDump == null
        if (incomplete) {
            warnings += "Independent declaration evidence is incomplete; compatibility cannot be established solely from the observed inventories."
        }
        val irrelevantTargetMetadata = if (old.availableTargets != null && new.availableTargets != null && old.target == new.target) setOf("targetEvidence") else emptySet()
        val changedToolchain = old.extraction.toolchain.filterKeys { it !in irrelevantTargetMetadata } !=
            new.extraction.toolchain.filterKeys { it !in irrelevantTargetMetadata }
        val confirmedNewOwners = findings.filter { it.ruleId == "BG015" && it.severity == Severity.COMPATIBLE &&
            it.after?.kind in setOf(DeclarationKind.CLASS, DeclarationKind.PROTOCOL, DeclarationKind.STRUCT, DeclarationKind.ENUM) }
            .mapNotNull { it.identity }.toSet()
        var fullyObserved = !incomplete && !coverageShrank
        for ((role, evidence) in listOf("Baseline" to oldEvidence, "Candidate" to newEvidence)) {
            val disagreements = inconsistentDigesterRecords(evidence)
            for (identity in disagreements.sorted()) {
                fullyObserved = false
                findings += Finding("BG016", Severity.UNKNOWN, identity, oldDeclarations[identity], newDeclarations[identity],
                    "$role confirmed independent signature does not match its saved API Digester declaration.",
                    remediation = migration)
            }
        }
        fun explicitlyUnavailable(record: DeclarationEvidence): Boolean = record.detail == "Explicitly unavailable Objective-C declaration"
        fun stableHeaderContext(record: DeclarationEvidence): Boolean = explicitlyUnavailable(record) ||
            record.detail == "Generated header context (directive or forward declaration)"
        fun knownNewOwner(record: DeclarationEvidence): Boolean = confirmedNewOwners.any { owner ->
            ((record.identity.startsWith("header:") && explicitlyUnavailable(record)) ||
                record.identity.startsWith("digester-inherited:")) && ":$owner:" in record.identity
        }
        fun unresolved(record: DeclarationEvidence): Boolean = record.signature == null ||
            record.state !in setOf(EvidenceState.CONFIRMED, EvidenceState.PARTIAL) ||
            (record.state == EvidenceState.PARTIAL && (!record.signatureComplete || "objc-header" !in record.sources)) ||
            (record.state == EvidenceState.PARTIAL && changedToolchain && !stableHeaderContext(record))
        for (identity in (oldDeclarations.keys - before.keys) + (newDeclarations.keys - after.keys)) {
            fullyObserved = false
            findings += Finding("BG016", Severity.UNKNOWN, identity, oldDeclarations[identity], newDeclarations[identity],
                "Independent signature evidence is missing for the observed declaration", remediation = migration)
        }
        for (identity in (before.keys + after.keys).sorted()) {
            val previous = before[identity]
            val replacement = after[identity]
            val declarationFindings = findings.filter { it.identity == identity }
            val alreadyUnsafe = declarationFindings.any { it.severity in setOf(Severity.BREAKING, Severity.POTENTIAL_BREAKING, Severity.UNKNOWN) }
            val warningOnly = previous != null && replacement != null && declarationFindings.isNotEmpty() &&
                declarationFindings.all { it.ruleId == "BG012" && it.severity == Severity.INFORMATIONAL } &&
                warningOnlyDeprecationSignature(previous.signature, replacement.signature)
            val problem = when {
                previous != null && unresolved(previous) -> "Baseline independent observation is ${previous.state.name.lowercase()} or lacks sufficient signature information"
                replacement != null && unresolved(replacement) -> "Candidate independent observation is ${replacement.state.name.lowercase()} or lacks sufficient signature information"
                previous != null && replacement == null -> "Previously observed independent declaration is absent"
                previous != null && replacement != null && !replacement.sources.containsAll(previous.sources) -> "Independent declaration evidence sources were lost"
                previous != null && replacement != null && previous.state == EvidenceState.CONFIRMED && replacement.state != EvidenceState.CONFIRMED -> "Previously confirmed independent observation became partial"
                previous != null && replacement != null && previous.signature != replacement.signature && !warningOnly -> "Independent compiler/header signature changed"
                previous == null && replacement != null && !knownNewOwner(replacement) &&
                    declarationFindings.none { it.ruleId == "BG015" && it.severity == Severity.COMPATIBLE } -> "New independent declaration lacks a corroborated compatible structural addition"
                else -> null
            }
            if (problem != null) {
                fullyObserved = false
                if (!alreadyUnsafe) findings += Finding("BG016", Severity.UNKNOWN, identity,
                    oldDeclarations[identity], newDeclarations[identity], problem,
                    listOfNotNull(previous?.detail, replacement?.detail,
                        previous?.signature?.takeIf { identity.startsWith("header:") },
                        replacement?.signature?.takeIf { identity.startsWith("header:") }).distinct(), migration)
            }
        }
        val alreadyUnsafe = findings.any { it.severity in setOf(Severity.BREAKING, Severity.POTENTIAL_BREAKING, Severity.UNKNOWN) }
        if (oldEvidence.digesterDump != null && newEvidence.digesterDump != null && (!digesterComparisonClean || !alreadyUnsafe) &&
            !portableDumpComparison(oldEvidence.digesterDump, newEvidence.digesterDump, findings)) {
            fullyObserved = false
            findings += Finding("BG017", Severity.UNKNOWN, null, null, null,
                "Saved API Digester dumps contain unexplained differences or unsupported evidence.",
                remediation = if (digesterComparisonClean) "Review the changed compiler observations and re-extract both artifacts using the same supported toolchain; compile affected unchanged Swift usages."
                else "Run the comparison on macOS with a supported Xcode so swift-api-digester can diagnose the saved dumps.")
        }
        return fullyObserved
    }

    /** A claimed compiler-confirmed signature must be present in the same saved dump.
     * Replaying two identical inconsistent snapshots must not certify compatibility. */
    private fun inconsistentDigesterRecords(evidence: ArtifactEvidence): Set<String> {
        val records = evidence.declarations.filter {
            it.state == EvidenceState.CONFIRMED && "swift-api-digester" in it.sources
        }
        if (records.isEmpty()) return emptySet()
        fun stripInvocation(value: JsonElement): JsonElement = when (value) {
            is JsonObject -> JsonObject(value.filterKeys { it !in setOf("location", "tool_arguments") }
                .mapValues { stripInvocation(it.value) })
            is JsonArray -> JsonArray(value.map(::stripInvocation))
            else -> value
        }
        val signatures = runCatching {
            val nodes = mutableSetOf<JsonElement>()
            fun visit(node: JsonObject) {
                val nominal = node["kind"]?.jsonPrimitive?.contentOrNull == "TypeDecl"
                nodes += stripInvocation(if (nominal) JsonObject(node - "children") else node)
                if (nominal) node["children"]?.jsonArray?.forEach { visit(it.jsonObject) }
            }
            digesterRoot(requireNotNull(evidence.digesterDump))["children"]?.jsonArray?.forEach { visit(it.jsonObject) }
            nodes
        }.getOrElse { emptySet() }
        return records.filter { record ->
            val signature = runCatching {
                Json.parseToJsonElement(requireNotNull(record.signature)).jsonObject.getValue("digester")
            }.getOrNull()
            signature == null || stripInvocation(signature) !in signatures
        }.map { it.identity }.toSet()
    }

    /** A member can belong to a type imported from a different module. Require saved
     * compiler evidence of that external container instead of assuming every missing owner
     * is an extension. Cyclic and non-nominal ownership claims are never adequate evidence. */
    private fun validateOwnership(snapshot: ApiSnapshot, role: String, warnings: MutableList<String>): Boolean {
        val inventory = snapshot.declarations.associateBy { it.identity }
        val externalOwners = mutableSetOf<String>()
        snapshot.evidence?.digesterDump?.let { dump ->
            runCatching {
                fun visit(node: JsonObject) {
                    if (node["kind"]?.jsonPrimitive?.contentOrNull != "TypeDecl") return
                    val module = node["moduleName"]?.jsonPrimitive?.contentOrNull
                    val usr = node["usr"]?.jsonPrimitive?.contentOrNull
                    if (usr != null && !module.isNullOrBlank() && module != snapshot.module &&
                        node["isExternal"]?.jsonPrimitive?.booleanOrNull == true) externalOwners += usr
                    node["children"]?.jsonArray?.forEach { visit(it.jsonObject) }
                }
                digesterRoot(dump)["children"]?.jsonArray?.forEach { visit(it.jsonObject) }
            }.onFailure { externalOwners.clear() }
        }
        val ownerKinds = setOf(DeclarationKind.CLASS, DeclarationKind.STRUCT, DeclarationKind.ENUM, DeclarationKind.PROTOCOL)
        val problems = mutableSetOf<String>()
        for (declaration in snapshot.declarations) {
            val visited = mutableSetOf(declaration.identity)
            var owner = declaration.owner
            while (owner != null) {
                if (!visited.add(owner)) {
                    problems += "${declaration.identity}: owner cycle involving $owner"
                    break
                }
                val parent = inventory[owner]
                if (parent == null) {
                    if (owner !in externalOwners) problems += "${declaration.identity}: unresolved owner $owner"
                    break
                }
                if (parent.kind !in ownerKinds) {
                    problems += "${declaration.identity}: owner $owner is not a nominal declaration"
                    break
                }
                owner = parent.owner
            }
        }
        if (problems.isNotEmpty()) {
            warnings += "$role contains unresolved declaration ownership: ${problems.sorted().joinToString("; ")}. " +
                "Re-extract the complete compiler inventory and review ownership before approving a baseline."
        }
        return problems.isEmpty()
    }

    private fun withoutWarningDeprecation(node: JsonObject): JsonObject {
        if (node["deprecated"]?.jsonPrimitive?.booleanOrNull != true) return node
        return JsonObject(node.filterKeys { it != "deprecated" }.mapValues { (key, value) ->
            if (key == "declAttributes") JsonArray(value.jsonArray.filter { it.jsonPrimitive.content != "Available" }) else value
        })
    }

    private fun warningOnlyDeprecationSignature(old: String?, new: String?): Boolean {
        if (old == null || new == null) return false
        // Kotlin/Native's warning-only annotation is emitted as an Objective-C deprecated
        // attribute. A different attribute (unavailable, availability etc.) is not erased.
        val attribute = Regex("\\s+__attribute__\\(\\(deprecated(?:\\(\"(?:\\\\.|[^\"\\\\])*\"\\))?\\)\\)")
        fun normalize(signature: String): JsonObject {
            val node = Json.parseToJsonElement(signature).jsonObject
            val digester = node["digester"]?.jsonObject ?: return withoutWarningDeprecation(node)
            val header = node["header"]?.jsonPrimitive?.contentOrNull ?: return node
            return JsonObject(node + mapOf("digester" to withoutWarningDeprecation(digester),
                "header" to JsonPrimitive(header.replace(attribute, ""))))
        }
        return try { normalize(old) == normalize(new) } catch (_: IllegalArgumentException) { false }
    }

    /** Compare complete saved dumps conservatively without an Apple executable. Preserve every
     * field except diagnostic source locations and invocation arguments. Only the order of
     * declarations in the root or a nominal type is ignored; type arguments remain ordered. */
    private fun portableDumpComparison(old: String, new: String, findings: List<Finding>): Boolean {
        val warningOnlyIds = findings.filter { it.ruleId == "BG012" && it.severity == Severity.INFORMATIONAL }
            .mapNotNull { it.identity?.substringBefore("#swift-projection:") }.toSet()
        fun stripLocations(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.filterKeys { it != "location" }.mapValues { stripLocations(it.value) })
            is JsonArray -> JsonArray(element.map(::stripLocations))
            else -> element
        }
        fun parse(text: String): List<DumpNode> {
            val root = digesterRoot(text)
            val result = mutableListOf<DumpNode>()
            fun visit(node: JsonObject, owners: List<String>, declarationContainer: Boolean) {
                val usr = node["usr"]?.jsonPrimitive?.contentOrNull
                val original = if (usr in warningOnlyIds) withoutWarningDeprecation(node) else node
                val normalized = stripLocations(JsonObject(original.filterKeys {
                    (!declarationContainer || it != "children") && (owners.isNotEmpty() || it != "tool_arguments")
                })).jsonObject
                result += DumpNode(owners, usr, normalized)
                if (declarationContainer) {
                    val identity = usr ?: node["printedName"]?.jsonPrimitive?.contentOrNull ?: "ABIRoot"
                    node["children"]?.jsonArray?.forEach { child ->
                        visit(child.jsonObject, owners + identity, child.jsonObject["kind"]?.jsonPrimitive?.contentOrNull == "TypeDecl")
                    }
                }
            }
            visit(root, emptyList(), true)
            return result
        }
        return try {
            val oldNodes = parse(old).groupingBy { it }.eachCount()
            val newNodes = parse(new).groupingBy { it }.eachCount()
            val safeAdditionIds = findings.filter { it.ruleId == "BG015" && it.severity == Severity.COMPATIBLE }
                .mapNotNull { it.identity?.substringBefore("#swift-projection:") }.toSet()
            oldNodes.all { (node, count) -> newNodes.getOrDefault(node, 0) >= count } &&
                newNodes.all { (node, count) -> oldNodes.getOrDefault(node, 0) >= count || node.usr in safeAdditionIds }
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: NoSuchElementException) {
            false
        }
    }

    private data class DumpNode(val owners: List<String>, val usr: String?, val observation: JsonObject)

    private fun compareDeclaration(before: Declaration, after: Declaration): List<Finding> {
        val findings = mutableListOf<Finding>()
        fun finding(rule: String, severity: Severity, message: String, vararg evidence: String) {
            findings += Finding(rule, severity, before.identity, before, after, message, evidence.toList())
        }
        fun uncertainty(rule: String, field: String) = finding(rule, Severity.UNKNOWN, "$field cannot be compared because one observation is unknown")
        fun typeChange(field: String, old: ApiType?, new: ApiType?, input: Boolean = false, writable: Boolean = false) {
            if (old == new) return
            if (old == null || new == null) {
                uncertainty("BG004", field)
                return
            }
            if (old.spelling != new.spelling) finding("BG004", Severity.POTENTIAL_BREAKING, "$field spelling changed; compiler evidence is needed for type equivalence or conversion", old.spelling, new.spelling)
            if (old.nullability != new.nullability) {
                if (old.nullability == Nullability.UNKNOWN || new.nullability == Nullability.UNKNOWN) uncertainty("BG005", "$field nullability")
                else {
                    val widened = new.nullability == Nullability.NULLABLE
                    val (severity, consequence) = when {
                        before.required == true -> Severity.BREAKING to "Existing Swift conformers may no longer satisfy the required signature"
                        input && widened -> Severity.POTENTIAL_BREAKING to "Direct non-optional arguments remain valid; overrides, overload resolution and function references may change"
                        input -> Severity.BREAKING to "Existing calls passing nil or an optional value no longer compile"
                        widened -> Severity.BREAKING to "Existing consumers expecting a non-optional value now require unwrapping"
                        writable -> Severity.BREAKING to "Existing assignments of nil or an optional value no longer compile"
                        else -> Severity.POTENTIAL_BREAKING to "Direct reads can use the non-optional result; optional binding and other optional-specific usages may no longer compile"
                    }
                    // If the underlying type also changed, type equivalence remains unproven.
                    val classified = if (old.spelling == new.spelling) severity else Severity.POTENTIAL_BREAKING
                    finding("BG005", classified, "$field nullability changed. $consequence", old.nullability.name, new.nullability.name)
                }
            }
        }
        if (before.kind != after.kind) {
            finding("BG004", Severity.BREAKING, "Public declaration kind changed", before.kind.name, after.kind.name)
            return findings
        }
        if (before.name != after.name) finding("BG002", Severity.BREAKING, "Exported name changed for the same stable identity", before.name, after.name)
        if (before.owner != after.owner) {
            if (before.owner == null || after.owner == null) uncertainty("BG002", "Declaration ownership")
            else finding("BG002", Severity.BREAKING, "Exported declaration moved to another owner", before.owner, after.owner)
        }
        val oldParameters = before.parameters
        val newParameters = after.parameters
        if (oldParameters != newParameters) {
            if (oldParameters == null || newParameters == null) uncertainty("BG004", "Parameters")
            else {
                if (oldParameters.size != newParameters.size) finding("BG004", Severity.POTENTIAL_BREAKING, "Parameter count changed; defaults may affect source compatibility", oldParameters.size.toString(), newParameters.size.toString())
                oldParameters.zip(newParameters).forEachIndexed { index, (old, new) ->
                    if (old.label != new.label) {
                        if (old.label == null || new.label == null) uncertainty("BG003", "Parameter ${index + 1} label")
                        else finding("BG003", Severity.BREAKING, "Parameter ${index + 1} label changed", old.label, new.label)
                    }
                    typeChange("Parameter ${index + 1} type", old.type, new.type, input = true)
                }
            }
        }
        typeChange("Return type", before.returnType, after.returnType)
        typeChange("Property type", before.propertyType, after.propertyType, writable = before.writable == true)
        if (before.writable == true && after.writable == false) finding("BG006", Severity.BREAKING, "Writable property became read-only")
        else if (before.writable != after.writable && (before.writable == null || after.writable == null)) uncertainty("BG006", "Property mutability")
        if (before.required == false && after.required == true) finding("BG007", Severity.BREAKING, "Protocol member became required")
        else if (before.required != after.required && (before.required == null || after.required == null)) uncertainty("BG007", "Protocol requirement status")
        if (before.open == true && after.open == false) finding("BG009", Severity.BREAKING, "Class is no longer subclassable by external clients")
        else if (before.open != after.open && (before.open == null || after.open == null)) uncertainty("BG009", "Subclassability")
        if (before.availability != after.availability) {
            val old = before.availability
            val new = after.availability
            if (old == null && new?.deprecated == true && new.introduced == null && new.obsoleted == null && new.unavailable != true) {
                finding("BG012", Severity.INFORMATIONAL, "Declaration is now marked deprecated; warnings-as-errors consumers may be affected")
            } else if (old == null || new == null) uncertainty("BG012", "Availability")
            else {
                if (old.unavailable == false && new.unavailable == true) finding("BG012", Severity.BREAKING, "Declaration became unavailable on the target")
                else if (old.unavailable != new.unavailable && (old.unavailable == null || new.unavailable == null)) uncertainty("BG012", "Availability status")
                if (old.introduced != new.introduced) {
                    if (old.introduced == null || new.introduced == null) uncertainty("BG012", "Introduced version")
                    else if (compareVersion(old.introduced, new.introduced) < 0) {
                        finding("BG012", Severity.POTENTIAL_BREAKING, "Minimum supported platform version increased", old.introduced, new.introduced)
                    }
                }
                if (old.deprecated != new.deprecated && new.deprecated == true) {
                    finding("BG012", Severity.INFORMATIONAL, "Declaration became deprecated; warnings-as-errors consumers may be affected")
                }
                if (old.obsoleted != new.obsoleted && new.obsoleted != null) {
                    finding("BG012", Severity.POTENTIAL_BREAKING, "Declaration is obsolete from platform version ${new.obsoleted}")
                }
            }
        }
        if (before.isThrowing != after.isThrowing) {
            when {
                before.isThrowing == false && after.isThrowing == true -> finding("BG004", Severity.BREAKING, "Callable now throws; existing calls may require try and error handling")
                before.isThrowing == true && after.isThrowing == false -> finding("BG004", Severity.POTENTIAL_BREAKING, "Callable no longer throws; existing error-handling and protocol signatures may be affected")
                else -> uncertainty("BG004", "Throwing effect")
            }
        }
        if (before.isAsync != after.isAsync) {
            when {
                before.isAsync == false && after.isAsync == true -> finding("BG004", Severity.BREAKING, "Callable now requires an asynchronous context and await")
                before.isAsync == true && after.isAsync == false -> finding("BG004", Severity.POTENTIAL_BREAKING, "Callable no longer requires await; existing asynchronous signatures may be affected")
                else -> uncertainty("BG004", "Async effect")
            }
        }
        if (before.genericParameters != after.genericParameters) {
            if (before.genericParameters == null || after.genericParameters == null) uncertainty("BG004", "Generic parameters")
            else finding("BG004", Severity.POTENTIAL_BREAKING, "Generic parameters changed")
        }
        if (before.inheritance != after.inheritance) {
            if (before.inheritance == null || after.inheritance == null) uncertainty("BG004", "Inheritance")
            else finding("BG004", Severity.POTENTIAL_BREAKING, "Superclass or inherited protocol changed; inherited conversions and members may be affected", before.inheritance.joinToString(), after.inheritance.joinToString())
        }
        if (before.conformances != after.conformances) {
            if (before.conformances == null || after.conformances == null) uncertainty("BG004", "Protocol conformance")
            else if ((before.conformances - after.conformances.toSet()).isNotEmpty()) {
                finding("BG004", Severity.POTENTIAL_BREAKING, "Observed protocol conformance removed; verify inherited conformances and generic constraints", before.conformances.joinToString(), after.conformances.joinToString())
            } else finding("BG004", Severity.POTENTIAL_BREAKING, "New protocol conformance may affect overload resolution", before.conformances.joinToString(), after.conformances.joinToString())
        }
        if (before.selector != after.selector) {
            finding("BG002", Severity.UNKNOWN, "Objective-C selector changed or is unknown; Swift export compatibility requires compiler evidence")
        }
        return findings
    }

    private data class SwiftShape(val owners: List<String>, val declaration: Declaration)

    private fun unknownFields(value: Declaration, isProtocolMember: Boolean): Set<String> = buildSet {
        fun unknownType(type: ApiType?): Boolean = type == null || type.nullability == Nullability.UNKNOWN
        if (value.kind in setOf(DeclarationKind.FUNCTION, DeclarationKind.METHOD, DeclarationKind.INITIALIZER)) {
            if (value.parameters == null || value.parameters.any { it.label == null || unknownType(it.type) }) add("parameters")
        }
        if (value.kind in setOf(DeclarationKind.FUNCTION, DeclarationKind.METHOD) && unknownType(value.returnType)) add("return type")
        if (value.kind == DeclarationKind.PROPERTY) {
            if (unknownType(value.propertyType)) add("property type")
            if (value.writable == null) add("mutability")
        }
        if (value.kind == DeclarationKind.CLASS && value.open == null) add("subclassability")
        if (isProtocolMember && value.required == null) add("protocol requirement")
        if (value.availability?.introduced == null || value.availability.unavailable == null) add("availability")
    }

    private fun compareVersion(first: String, second: String): Int {
        val a = first.split('.').map(::BigInteger)
        val b = second.split('.').map(::BigInteger)
        for (index in 0 until maxOf(a.size, b.size)) {
            val order = a.getOrElse(index) { BigInteger.ZERO }.compareTo(b.getOrElse(index) { BigInteger.ZERO })
            if (order != 0) return order
        }
        return 0
    }
}
