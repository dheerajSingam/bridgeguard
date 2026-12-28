package io.bridgeguard.cli

import io.bridgeguard.consumer.CompilerEvidence
import io.bridgeguard.consumer.ContractResult
import io.bridgeguard.consumer.ContractStatus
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

internal fun overallStatus(comparison: ComparisonReport?, contracts: ContractResult?, error: String?, artifactFinding: ArtifactFinding?): String = when {
    comparison?.status == ComparisonStatus.BREAKING || contracts?.status == ContractStatus.CONFIRMED_INCOMPATIBILITY ||
        artifactFinding?.severity == Severity.BREAKING -> "BREAKING"
    error != null || contracts?.status in setOf(ContractStatus.INVALID_CONFIGURATION, ContractStatus.TOOLCHAIN_FAILURE,
        ContractStatus.MISSING_DEPENDENCIES, ContractStatus.MODULE_IMPORT_FAILED) -> "EXECUTION_ERROR"
    comparison?.status == ComparisonStatus.POTENTIAL_BREAKING -> "POTENTIAL_BREAKING"
    comparison?.status == ComparisonStatus.COMPATIBLE && (contracts == null || contracts.status == ContractStatus.PASSED) -> "COMPATIBLE"
    else -> "INCONCLUSIVE"
}

internal fun humanReport(comparison: ComparisonReport?, contracts: ContractResult?, error: String?, artifactFinding: ArtifactFinding?, recommendation: VersionRecommendation?, markdown: Boolean, acceptedUnchanged: Boolean = false, acceptedAdditions: Boolean = false): String = buildString {
    val heading = if (markdown) "# " else ""
    appendLine("${heading}BridgeGuard — Compatibility Check")
    appendLine("Overall result: ${overallStatus(comparison, contracts, error, artifactFinding)}")
    if (comparison != null) {
        appendLine("Module: ${comparison.baseline.module}")
        appendLine("Target: ${comparison.baseline.target}")
        appendLine("Structural result: ${comparison.status}")
        if (acceptedUnchanged) {
            appendLine("Decision: PASS — normalized observations unchanged; incomplete coverage remains.")
        }
        if (acceptedAdditions) {
            appendLine("Decision: PASS — corroborated compatible additions with previous observations preserved; incomplete coverage remains.")
        }
        for (finding in comparison.findings) {
            appendLine()
            appendLine("${if (markdown) "## " else ""}${finding.ruleId} [${finding.severity}] ${finding.message}")
            finding.identity?.let { appendLine("Identity: $it") }
            finding.before?.let { appendLine("Before: ${description(it)}") }
            finding.after?.let { appendLine("After: ${description(it)}") }
            finding.evidence.forEach { appendLine("Evidence: $it") }
            finding.remediation?.let { appendLine("Remediation: $it") }
        }
        if (comparison.coverageWarnings.isNotEmpty()) {
            appendLine(); appendLine("${if (markdown) "## " else ""}Coverage limitations")
            comparison.coverageWarnings.forEach { appendLine("- $it") }
        }
    }
    if (artifactFinding != null) {
        appendLine("${artifactFinding.ruleId} [${artifactFinding.severity}] ${artifactFinding.message}")
        appendLine("Evidence: ${artifactFinding.evidence}")
        appendLine("Baseline target evidence: ${artifactFinding.baselineTargetEvidence}")
    }
    if (error != null) appendLine("Extraction failed: $error")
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
                if (it.stderr.isNotBlank()) appendLine(if (markdown) "```text\n${it.stderr.trim()}\n```" else it.stderr.trim())
                it.executionError?.let(::appendLine)
            }
        }
    }
}

internal fun jsonReport(comparison: ComparisonReport?, contracts: ContractResult?, error: String?, artifactFinding: ArtifactFinding?, recommendation: VersionRecommendation?, acceptedUnchanged: Boolean = false, acceptedAdditions: Boolean = false): String {
    val json = Json { prettyPrint = true }
    val baseline = comparison?.let { Json.parseToJsonElement(SnapshotJson.encode(it.baseline)).jsonObject }
    val candidate = comparison?.let { Json.parseToJsonElement(SnapshotJson.encode(it.candidate)).jsonObject }
    val before = baseline?.get("declarations")?.jsonArray?.associateBy { it.jsonObject.getValue("identity").jsonPrimitive.content }.orEmpty()
    val after = candidate?.get("declarations")?.jsonArray?.associateBy { it.jsonObject.getValue("identity").jsonPrimitive.content }.orEmpty()
    val data = buildJsonObject {
        put("schemaVersion", 1)
        put("overallStatus", overallStatus(comparison, contracts, error, artifactFinding))
        put("structuralStatus", (comparison?.status?.name ?: artifactFinding?.let {
            if (it.severity == Severity.BREAKING) "BREAKING" else "INCONCLUSIVE"
        })?.let(::JsonPrimitive) ?: JsonNull)
        put("observationsUnchanged", comparison?.observationsUnchanged?.let(::JsonPrimitive) ?: JsonNull)
        put("acceptedUnchangedObservations", acceptedUnchanged)
        put("acceptedConfirmedAdditions", acceptedAdditions)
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
