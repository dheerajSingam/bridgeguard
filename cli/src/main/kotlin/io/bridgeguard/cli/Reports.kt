package io.bridgeguard.cli

import io.bridgeguard.consumer.CompilerEvidence
import io.bridgeguard.consumer.ContractResult
import io.bridgeguard.consumer.ContractStatus
import io.bridgeguard.compiler.SwiftSymbolGraphCommand
import io.bridgeguard.core.*
import kotlinx.serialization.json.*

private fun description(declaration: Declaration): String = buildString {
    append(declaration.kind.name.lowercase()).append(' ').append(declaration.name)
    declaration.parameters?.let { parameters ->
        append(parameters.joinToString(prefix = "(", postfix = ")") { "${it.label ?: "unknown"}: ${typeName(it.type)}" })
    }
    declaration.returnType?.let { append(" -> ").append(typeName(it)) }
    declaration.propertyType?.let { append(": ").append(typeName(it)) }
    if (declaration.writable == true) append(" { get set }")
    if (declaration.writable == false) append(" { get }")
}

private fun typeName(type: ApiType?): String = if (type == null) "unknown" else type.spelling +
    if (type.nullability == Nullability.NULLABLE) "?" else ""

internal data class ArtifactFinding(val ruleId: String, val severity: Severity, val message: String, val evidence: String, val baselineTargetEvidence: String)

internal fun overallStatus(comparison: ComparisonReport?, contracts: ContractResult?, error: String?, artifactFinding: ArtifactFinding?, digest: SwiftSymbolGraphCommand.DigestComparison? = null): String = when {
    comparison?.status == ComparisonStatus.BREAKING || contracts?.status == ContractStatus.CONFIRMED_INCOMPATIBILITY ||
        artifactFinding?.severity == Severity.BREAKING -> "BREAKING"
    error != null || digest?.status == SwiftSymbolGraphCommand.DigestStatus.FAILED || contracts?.status in setOf(ContractStatus.INVALID_CONFIGURATION, ContractStatus.TOOLCHAIN_FAILURE,
        ContractStatus.MISSING_DEPENDENCIES, ContractStatus.MODULE_IMPORT_FAILED) -> "EXECUTION_ERROR"
    comparison?.status == ComparisonStatus.POTENTIAL_BREAKING -> "POTENTIAL_BREAKING"
    comparison?.status == ComparisonStatus.COMPATIBLE && (contracts == null || contracts.status == ContractStatus.PASSED) -> "COMPATIBLE"
    else -> "INCONCLUSIVE"
}

internal enum class VerificationDecision(val exitCode: Int) {
    PASS(0), FAIL(1), ERROR(2), REVIEW(3)
}

internal fun policyDecision(overall: String, acceptedUnchanged: Boolean, acceptedAdditions: Boolean, acceptedInformational: Boolean): VerificationDecision = when {
    overall == "BREAKING" -> VerificationDecision.FAIL
    overall == "EXECUTION_ERROR" -> VerificationDecision.ERROR
    overall == "COMPATIBLE" || acceptedUnchanged || acceptedAdditions || acceptedInformational -> VerificationDecision.PASS
    else -> VerificationDecision.REVIEW
}

internal fun humanReport(comparison: ComparisonReport?, contracts: ContractResult?, error: String?, artifactFinding: ArtifactFinding?, recommendation: VersionRecommendation?, markdown: Boolean, acceptedUnchanged: Boolean = false, acceptedAdditions: Boolean = false, compact: Boolean = false, digest: SwiftSymbolGraphCommand.DigestComparison? = null, acceptedInformational: Boolean = false): String = buildString {
    val heading = if (markdown) "# " else ""
    appendLine("${heading}BridgeGuard — Compatibility Check")
    val overall = overallStatus(comparison, contracts, error, artifactFinding, digest)
    val decision = policyDecision(overall, acceptedUnchanged, acceptedAdditions, acceptedInformational).name
    appendLine("Verification decision: $decision")
    if (decision != "PASS" || overall == "COMPATIBLE") appendLine("Overall result: $overall")
    if (comparison != null) {
        appendLine("Module: ${comparison.baseline.module}")
        appendLine("Target: ${comparison.baseline.target}")
        if (decision != "PASS" || comparison.status == ComparisonStatus.COMPATIBLE) appendLine("Structural result: ${comparison.status}")
        if (acceptedUnchanged) {
            appendLine("Observed-policy acceptance: sufficient evidence of unchanged API; bounded coverage or provenance warnings remain.")
        }
        if (acceptedAdditions) {
            appendLine("Observed-policy acceptance: corroborated compatible additions with previous evidence preserved.")
        }
        if (acceptedInformational) appendLine("Observed-policy acceptance: corroborated informational changes. Consumers treating warnings as errors should compile with that setting.")
        val confirmed = comparison.findings.count { it.severity == Severity.BREAKING }
        val suspected = comparison.findings.count { it.severity in setOf(Severity.POTENTIAL_BREAKING, Severity.UNKNOWN) }
        appendLine("Confirmed breaking findings: $confirmed; suspected or unresolved findings: $suspected; coverage warnings: ${comparison.coverageWarnings.size}")
        val prioritized = comparison.findings.sortedBy { when (it.severity) {
            Severity.BREAKING -> 0
            Severity.POTENTIAL_BREAKING -> 1
            Severity.UNKNOWN -> 2
            Severity.COMPATIBLE -> 3
            Severity.INFORMATIONAL -> 4
        } }
        val displayed = if (compact) prioritized.groupBy { it.severity }.values.flatMap { it.take(5) } else comparison.findings
        for (finding in displayed) {
            appendLine()
            appendLine("${if (markdown) "## " else ""}${finding.ruleId} [${finding.severity}] ${finding.message}")
            finding.identity?.let { appendLine("Identity: $it") }
            finding.before?.let { appendLine("Before: ${description(it)}") }
            finding.after?.let { appendLine("After: ${description(it)}") }
            finding.evidence.forEach { appendLine("Evidence: $it") }
            finding.remediation?.let { appendLine("Remediation: $it") }
        }
        if (displayed.size < comparison.findings.size) appendLine("${comparison.findings.size - displayed.size} additional findings omitted from summary; use --format json for full details.")
        if (comparison.coverageWarnings.isNotEmpty()) {
            appendLine(); appendLine("${if (markdown) "## " else ""}Coverage limitations")
            val orderedWarnings = comparison.coverageWarnings.sortedBy { if (it.contains("provenance", ignoreCase = true) || it.contains("migrat", ignoreCase = true)) 0 else 1 }
            val displayedWarnings = if (compact) orderedWarnings.take(if (decision == "PASS") 3 else 10) else orderedWarnings
            displayedWarnings.forEach { appendLine("- $it") }
            if (displayedWarnings.size < comparison.coverageWarnings.size) appendLine("- ${comparison.coverageWarnings.size - displayedWarnings.size} more coverage warnings in the full report.")
        }
        if (overall in setOf("POTENTIAL_BREAKING", "INCONCLUSIVE") && !acceptedUnchanged && !acceptedAdditions && !acceptedInformational) {
            appendLine("Review unresolved declarations, compare with matching toolchains, and compile unchanged Swift consumers before approving a new baseline.")
        }
    }
    if (artifactFinding != null) {
        appendLine("${artifactFinding.ruleId} [${artifactFinding.severity}] ${artifactFinding.message}")
        appendLine("Evidence: ${artifactFinding.evidence}")
        appendLine("Baseline target evidence: ${artifactFinding.baselineTargetEvidence}")
    }
    if (error != null) appendLine("Verification error: $error")
    digest?.let {
        appendLine("API Digester: ${it.status} — ${it.explanation}")
        it.invocation?.let { invocation ->
            appendLine("Digester comparison exit: ${invocation.exitCode ?: "unavailable"}")
            if (it.status == SwiftSymbolGraphCommand.DigestStatus.FAILED) {
                val lines = (invocation.stdout + "\n" + invocation.stderr).lineSequence().filter(String::isNotBlank).toList()
                (if (compact) lines.take(8) else lines).forEach(::appendLine)
            }
        }
    }
    recommendation?.let {
        appendLine(); appendLine("${if (markdown) "## " else ""}Version recommendation")
        appendLine("Current: ${it.current}"); appendLine("Proposed: ${it.proposed}")
        appendLine("Suggested minimum: ${it.suggestedMinimum ?: "inconclusive"}")
        it.meetsRecommendation?.let { meets -> appendLine("Meets recommendation: $meets") }
        appendLine(it.reason)
    }
    if (contracts != null) {
        appendLine(); appendLine("${if (markdown) "## " else ""}Swift consumer contracts")
        appendLine("${contracts.status}: ${contracts.explanation}")
        contracts.swiftVersion?.let { appendLine("Compiler: $it") }
        listOf("Baseline import" to contracts.baselineImport, "Baseline compilation" to contracts.baselineCompile,
            "Candidate import" to contracts.candidateImport, "Candidate compilation" to contracts.candidateCompile).forEach { (label, evidence) ->
            evidence?.let {
                appendLine("$label: exit ${it.exitCode ?: "unavailable"}")
                if (it.stderr.isNotBlank()) {
                    val diagnostics = if (compact) it.stderr.trim().lines().take(16).joinToString("\n") else it.stderr.trim()
                    appendLine(if (markdown) "```text\n$diagnostics\n```" else diagnostics)
                    if (compact && diagnostics != it.stderr.trim()) appendLine("Additional compiler diagnostics in the full report.")
                }
                it.executionError?.let(::appendLine)
            }
        }
    }
}

internal fun jsonReport(comparison: ComparisonReport?, contracts: ContractResult?, error: String?, artifactFinding: ArtifactFinding?, recommendation: VersionRecommendation?, acceptedUnchanged: Boolean = false, acceptedAdditions: Boolean = false, digest: SwiftSymbolGraphCommand.DigestComparison? = null, acceptedInformational: Boolean = false): String {
    val json = Json { prettyPrint = true }
    val baseline = comparison?.let { Json.parseToJsonElement(SnapshotJson.encode(it.baseline)).jsonObject }
    val candidate = comparison?.let { Json.parseToJsonElement(SnapshotJson.encode(it.candidate)).jsonObject }
    val before = baseline?.get("declarations")?.jsonArray?.associateBy { it.jsonObject.getValue("identity").jsonPrimitive.content }.orEmpty()
    val after = candidate?.get("declarations")?.jsonArray?.associateBy { it.jsonObject.getValue("identity").jsonPrimitive.content }.orEmpty()
    val data = buildJsonObject {
        put("schemaVersion", 1)
        val overall = overallStatus(comparison, contracts, error, artifactFinding, digest)
        put("overallStatus", overall)
        put("policyVerdict", policyDecision(overall, acceptedUnchanged, acceptedAdditions, acceptedInformational).name)
        put("coverageOnly", overall !in setOf("BREAKING", "EXECUTION_ERROR") && comparison?.coverageOnly == true &&
            (contracts == null || contracts.status == ContractStatus.PASSED))
        put("sufficientEvidence", if (overall == "EXECUTION_ERROR") JsonPrimitive(false)
            else comparison?.sufficientEvidence?.let(::JsonPrimitive) ?: JsonNull)
        put("structuralStatus", (comparison?.status?.name ?: artifactFinding?.let {
            if (it.severity == Severity.BREAKING) "BREAKING" else "INCONCLUSIVE"
        })?.let(::JsonPrimitive) ?: JsonNull)
        put("observationsUnchanged", comparison?.observationsUnchanged?.let(::JsonPrimitive) ?: JsonNull)
        put("acceptedUnchangedObservations", acceptedUnchanged)
        put("acceptedConfirmedAdditions", acceptedAdditions)
        put("acceptedInformationalChanges", acceptedInformational)
        put("baseline", baseline ?: JsonNull)
        put("candidate", candidate ?: JsonNull)
        val findings = comparison?.findings.orEmpty().map { finding -> buildJsonObject {
            put("ruleId", finding.ruleId)
            put("severity", finding.severity.name)
            put("identity", finding.identity?.let(::JsonPrimitive) ?: JsonNull)
            put("message", finding.message)
            put("before", finding.before?.identity?.let { before[it] } ?: JsonNull)
            put("after", finding.after?.identity?.let { after[it] } ?: JsonNull)
            put("evidence", JsonArray(finding.evidence.map(::JsonPrimitive)))
            put("remediation", finding.remediation?.let(::JsonPrimitive) ?: JsonNull)
        } }.toMutableList()
        artifactFinding?.let { finding -> findings += buildJsonObject {
            put("ruleId", finding.ruleId); put("severity", finding.severity.name); put("message", finding.message)
            put("identity", JsonNull); put("before", JsonNull); put("after", JsonNull)
            put("evidence", JsonArray(listOf(JsonPrimitive(finding.evidence), JsonPrimitive("Baseline target evidence: ${finding.baselineTargetEvidence}"))))
            put("remediation", "Ship the required platform and architecture slice.")
        } }
        put("findings", JsonArray(findings))
        put("coverageWarnings", JsonArray(comparison?.coverageWarnings.orEmpty().map(::JsonPrimitive)))
        put("extractionError", error?.let(::JsonPrimitive) ?: JsonNull)
        put("apiDigester", digest?.let { result -> buildJsonObject {
            put("status", result.status.name)
            put("explanation", result.explanation)
            put("swiftVersion", result.swiftVersion?.let(::JsonPrimitive) ?: JsonNull)
            put("xcodeVersion", result.xcodeVersion?.let(::JsonPrimitive) ?: JsonNull)
            put("invocation", result.invocation?.let { invocation -> buildJsonObject {
                put("command", JsonArray(invocation.command.map(::JsonPrimitive)))
                put("exitCode", invocation.exitCode?.let(::JsonPrimitive) ?: JsonNull)
                put("stdout", invocation.stdout)
                put("stderr", invocation.stderr)
                put("executionError", invocation.error?.let(::JsonPrimitive) ?: JsonNull)
            } } ?: JsonNull)
        } } ?: JsonNull)
        put("versionRecommendation", recommendation?.let { version -> buildJsonObject {
            put("current", version.current.toString()); put("proposed", version.proposed.toString())
            put("suggestedMinimum", version.suggestedMinimum?.toString()?.let(::JsonPrimitive) ?: JsonNull)
            put("meetsRecommendation", version.meetsRecommendation?.let(::JsonPrimitive) ?: JsonNull)
            put("reason", version.reason)
        } } ?: JsonNull)
        put("contracts", contracts?.let { contract -> buildJsonObject {
            put("status", contract.status.name)
            put("explanation", contract.explanation)
            put("sdk", contract.sdk?.let(::JsonPrimitive) ?: JsonNull)
            put("swiftVersion", contract.swiftVersion?.let(::JsonPrimitive) ?: JsonNull)
            put("sdkProbe", evidence(contract.sdkProbe))
            put("versionProbe", evidence(contract.versionProbe))
            put("baselineImport", evidence(contract.baselineImport))
            put("baselineCompile", evidence(contract.baselineCompile))
            put("candidateImport", evidence(contract.candidateImport))
            put("candidateCompile", evidence(contract.candidateCompile))
        } } ?: JsonNull)
    }
    return json.encodeToString(JsonObject.serializer(), data) + "\n"
}

private fun evidence(value: CompilerEvidence?): JsonElement = value?.let { evidence -> buildJsonObject {
    put("command", JsonArray(evidence.command.map(::JsonPrimitive)))
    put("exitCode", evidence.exitCode?.let(::JsonPrimitive) ?: JsonNull)
    put("stdout", evidence.stdout)
    put("stderr", evidence.stderr)
    put("executionError", evidence.executionError?.let(::JsonPrimitive) ?: JsonNull)
} } ?: JsonNull
