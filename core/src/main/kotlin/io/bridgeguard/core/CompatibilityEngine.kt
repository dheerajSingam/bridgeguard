package io.bridgeguard.core

import java.math.BigInteger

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
) {
    /**
     * Equality of the normalized, nonempty observations, including extractor provenance.
     * This is deliberately independent of whether the inventory is complete.
     */
    val observationsUnchanged: Boolean
        get() = baseline.declarations.isNotEmpty() && baseline == candidate

    /** Version-only changes can be accepted with warnings when both compilers independently corroborate observations. */
    val comparableObservationsUnchanged: Boolean
        get() = comparableProvenance && baseline.declarations.isNotEmpty() &&
            baseline.declarations == candidate.declarations && baseline.availableTargets == candidate.availableTargets &&
            baseline.declarations.all { baseline.extraction.covers(it) && candidate.extraction.covers(it) }

    /** A live binary-backed graph-only result can miss actual public exports, including underscores. */
    val unchangedCoverageAcceptable: Boolean
        get() = comparableObservationsUnchanged || (observationsUnchanged &&
            !candidate.extraction.uncorroboratedLiveArtifact)

    /** Only corroborated additions, with all previous observations preserved. */
    val onlyConfirmedAdditions: Boolean
        get() = baseline.declarations.isNotEmpty() && comparableProvenance &&
            baseline.extraction.toolchain == candidate.extraction.toolchain &&
            baseline.extraction.method == candidate.extraction.method &&
            baseline.availableTargets == candidate.availableTargets &&
            findings.isNotEmpty() && findings.all { it.ruleId == "BG015" && it.severity == Severity.COMPATIBLE } &&
            candidate.declarations.toSet().containsAll(baseline.declarations)

    /** Only these review outcomes have positive evidence and no unresolved API changes. */
    val coverageOnly: Boolean
        get() = status == ComparisonStatus.INCONCLUSIVE &&
            ((findings.isEmpty() && unchangedCoverageAcceptable) || onlyConfirmedAdditions)
}

/** Compares structured source API observations. It never assumes unrelated IDs are a rename. */
object CompatibilityEngine {
    fun compare(baseline: ApiSnapshot, candidate: ApiSnapshot): ComparisonReport {
        val old = baseline.normalized()
        val new = candidate.normalized()
        val findings = mutableListOf<Finding>()
        val warnings = mutableListOf<String>()
        var comparableProvenance = true
        fun result(): ComparisonReport {
            val ordered = findings.sortedWith(compareBy<Finding>({ it.ruleId }, { it.identity ?: "" }, { it.message }))
            val status = when {
                ordered.any { it.severity == Severity.BREAKING } -> ComparisonStatus.BREAKING
                ordered.any { it.severity == Severity.POTENTIAL_BREAKING } -> ComparisonStatus.POTENTIAL_BREAKING
                warnings.isNotEmpty() || ordered.any { it.severity == Severity.UNKNOWN } -> ComparisonStatus.INCONCLUSIVE
                else -> ComparisonStatus.COMPATIBLE
            }
            return ComparisonReport(status, old, new, ordered, warnings.distinct().sorted(), comparableProvenance)
        }
        if (old.module != new.module) {
            findings += Finding("BG013", Severity.BREAKING, null, null, null,
                "Replacement artifact exposes a different public module name", listOf(old.module, new.module),
                "Continue exposing the previous public module name.")
            return result()
        }
        if (old.target != new.target) {
            comparableProvenance = false
            if (new.availableTargets != null && old.target !in new.availableTargets) {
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
        val versionKeys = setOf("swift", "swiftVersion", "xcodeVersion", "sdkVersion", "kotlinVersion", "kotlinCompilerVersion")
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
                it in versionKeys && old.extraction.toolchain[it] != null && new.extraction.toolchain[it] != null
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
        // A removed owner also establishes the absence of its previously exported members,
        // provided the owner's own absence is corroborated and no equivalent Swift shape remains.
        fun removedWithCoverage(declaration: Declaration, visited: MutableSet<String>): Boolean {
            if (!visited.add(declaration.identity) || declaration.identity in after || swiftShape(declaration, before) in addedShapes) return false
            if (new.extraction.covers(declaration)) return true
            return declaration.owner?.let(before::get)?.let { removedWithCoverage(it, visited) } ?: false
        }
        val unobservedFields = mutableSetOf<String>()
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
                        confirmed -> "Public declaration removed"
                        else -> "Declaration absent from a potentially incomplete candidate inventory"
                    },
                    remediation = "Preserve the previous exported declaration or provide an equivalent compatible entry point.")
            } else {
                findings += compareDeclaration(declaration, replacement)
                val isProtocolMember = declaration.owner?.let { before[it]?.kind } == DeclarationKind.PROTOCOL
                unobservedFields += unknownFields(declaration, isProtocolMember)
                unobservedFields += unknownFields(replacement, isProtocolMember)
            }
        }
        if (unobservedFields.isNotEmpty()) {
            warnings += "Some matched declarations have unknown fields: ${unobservedFields.sorted().joinToString()}."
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
        return result()
    }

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
                finding("BG012", Severity.POTENTIAL_BREAKING, "Declaration is now marked deprecated; warnings-as-errors consumers may be affected")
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
