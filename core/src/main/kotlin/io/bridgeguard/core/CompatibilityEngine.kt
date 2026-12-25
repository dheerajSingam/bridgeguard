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
) {
    /**
     * Equality of the normalized, nonempty observations, including extractor provenance.
     * This is deliberately independent of whether the inventory is complete.
     */
    val observationsUnchanged: Boolean
        get() = baseline.declarations.isNotEmpty() && baseline == candidate
}

/** Compares structured source API observations. It never assumes unrelated IDs are a rename. */
object CompatibilityEngine {
    fun compare(baseline: ApiSnapshot, candidate: ApiSnapshot): ComparisonReport {
        val old = baseline.normalized()
        val new = candidate.normalized()
        val findings = mutableListOf<Finding>()
        val warnings = mutableListOf<String>()
        fun result(): ComparisonReport {
            val ordered = findings.sortedWith(compareBy<Finding>({ it.ruleId }, { it.identity ?: "" }, { it.message }))
            val status = when {
                ordered.any { it.severity == Severity.BREAKING } -> ComparisonStatus.BREAKING
                ordered.any { it.severity == Severity.POTENTIAL_BREAKING } -> ComparisonStatus.POTENTIAL_BREAKING
                warnings.isNotEmpty() || ordered.any { it.severity == Severity.UNKNOWN } -> ComparisonStatus.INCONCLUSIVE
                else -> ComparisonStatus.COMPATIBLE
            }
            return ComparisonReport(status, old, new, ordered, warnings.distinct().sorted())
        }
        if (old.module != new.module) {
            findings += Finding("BG013", Severity.BREAKING, null, null, null,
                "Replacement artifact exposes a different public module name", listOf(old.module, new.module),
                "Continue exposing the previous public module name.")
            return result()
        }
        if (old.target != new.target) {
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
            warnings += "Declaration identity schemes differ; matching would be unreliable."
            return result()
        }
        val completeKinds = old.extraction.completeKinds intersect new.extraction.completeKinds
        val missingKinds = DeclarationKind.entries.toSet() - completeKinds
        if (missingKinds.isNotEmpty()) {
            warnings += "Complete declaration inventories were not established for: ${missingKinds.map { it.name }.sorted().joinToString()}."
        }
        warnings += old.extraction.limitations.map { "Baseline: $it" }
        warnings += new.extraction.limitations.map { "Candidate: $it" }
        val before = old.declarations.associateBy { it.identity }
        val after = new.declarations.associateBy { it.identity }
        val unobservedFields = mutableSetOf<String>()
        for ((identity, declaration) in before) {
            val replacement = after[identity]
            if (replacement == null) {
                val rule = when (declaration.kind) {
                    DeclarationKind.INITIALIZER -> "BG008"
                    DeclarationKind.ENUM_CASE -> "BG011"
                    else -> "BG001"
                }
                findings += Finding(rule,
                    if (declaration.kind in completeKinds) Severity.BREAKING else Severity.UNKNOWN,
                    identity, declaration, null,
                    if (declaration.kind in completeKinds) "Public declaration removed" else "Declaration absent from a potentially incomplete candidate inventory",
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
                declaration.kind !in completeKinds -> Severity.UNKNOWN
                protocolMember && declaration.required == true -> Severity.BREAKING
                protocolMember && declaration.required == null -> Severity.UNKNOWN
                declaration.kind == DeclarationKind.ENUM_CASE || overload -> Severity.POTENTIAL_BREAKING
                else -> Severity.COMPATIBLE
            }
            val message = when {
                declaration.kind !in completeKinds -> "Newly observed declaration; baseline inventory may be incomplete"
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
        fun typeChange(field: String, old: ApiType?, new: ApiType?) {
            if (old == new) return
            if (old == null || new == null) {
                uncertainty("BG004", field)
                return
            }
            if (old.spelling != new.spelling) finding("BG004", Severity.POTENTIAL_BREAKING, "$field spelling changed; compiler evidence is needed for type equivalence or conversion", old.spelling, new.spelling)
            if (old.nullability != new.nullability) {
                if (old.nullability == Nullability.UNKNOWN || new.nullability == Nullability.UNKNOWN) uncertainty("BG005", "$field nullability")
                else finding("BG005", Severity.POTENTIAL_BREAKING, "$field nullability changed", old.nullability.name, new.nullability.name)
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
                    typeChange("Parameter ${index + 1} type", old.type, new.type)
                }
            }
        }
        typeChange("Return type", before.returnType, after.returnType)
        typeChange("Property type", before.propertyType, after.propertyType)
        if (before.writable == true && after.writable == false) finding("BG006", Severity.BREAKING, "Writable property became read-only")
        else if (before.writable != after.writable && (before.writable == null || after.writable == null)) uncertainty("BG006", "Property mutability")
        if (before.required == false && after.required == true) finding("BG007", Severity.BREAKING, "Protocol member became required")
        else if (before.required != after.required && (before.required == null || after.required == null)) uncertainty("BG007", "Protocol requirement status")
        if (before.open == true && after.open == false) finding("BG009", Severity.BREAKING, "Class is no longer subclassable by external clients")
        else if (before.open != after.open && (before.open == null || after.open == null)) uncertainty("BG009", "Subclassability")
        if (before.availability != after.availability) {
            val old = before.availability
            val new = after.availability
            if (old == null || new == null) uncertainty("BG012", "Availability")
            else {
                if (old.unavailable == false && new.unavailable == true) finding("BG012", Severity.BREAKING, "Declaration became unavailable on the target")
                else if (old.unavailable != new.unavailable && (old.unavailable == null || new.unavailable == null)) uncertainty("BG012", "Availability status")
                if (old.introduced != new.introduced) {
                    if (old.introduced == null || new.introduced == null) uncertainty("BG012", "Introduced version")
                    else if (compareVersion(old.introduced, new.introduced) < 0) {
                        finding("BG012", Severity.POTENTIAL_BREAKING, "Minimum supported platform version increased", old.introduced, new.introduced)
                    }
                }
            }
        }
        if (before.genericParameters != after.genericParameters) {
            if (before.genericParameters == null || after.genericParameters == null) uncertainty("BG004", "Generic parameters")
            else finding("BG004", Severity.POTENTIAL_BREAKING, "Generic parameters changed")
        }
        if (before.inheritance != after.inheritance || before.conformances != after.conformances) {
            finding("BG004", Severity.UNKNOWN, "Inheritance or conformance changed; compatibility is not yet classified")
        }
        if (before.selector != after.selector) {
            finding("BG002", Severity.UNKNOWN, "Objective-C selector changed or is unknown; Swift export compatibility requires compiler evidence")
        }
        return findings
    }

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
