package io.bridgeguard.core

import java.nio.file.Files

private val simulator = ApiTarget("ios", "simulator", "arm64")
private val device = ApiTarget("ios", null, "arm64")
private val extraction = ExtractionMetadata("fixture", "test-id-v1", DeclarationKind.entries.toSet(), mapOf("swift" to "6.2.4"))
private val string = ApiType("String", Nullability.NON_NULL)
private val availability = Availability("15.0", false)
private val service = Declaration("class", DeclarationKind.CLASS, "Service", open = true, availability = availability)
private val method = Declaration("method", DeclarationKind.METHOD, "find", owner = "class", parameters = listOf(Parameter("id", string)), returnType = string, availability = availability)
private fun snapshot(vararg declarations: Declaration) = ApiSnapshot("Shared", simulator, extraction, declarations.toList(), availableTargets = setOf(simulator))
private fun withEvidence(value: ApiSnapshot, extra: List<DeclarationEvidence> = emptyList(), complete: Boolean = true): ApiSnapshot =
    value.copy(evidence = ArtifactEvidence("""{"ABIRoot":{"children":[],"json_format_version":8}}""",
        value.declarations.map { DeclarationEvidence(it.identity, "signature:${it.identity}", setOf("digester"), EvidenceState.CONFIRMED) } + extra,
        complete))
private fun report(before: Declaration, after: Declaration): ComparisonReport {
    fun completeOwner(value: Declaration): ApiSnapshot =
        if (value.owner == service.identity) snapshot(service, value) else snapshot(value)
    return CompatibilityEngine.compare(completeOwner(before), completeOwner(after))
}
private fun assertRule(report: ComparisonReport, id: String, severity: Severity) {
    check(report.findings.any { it.ruleId == id && it.severity == severity }) { "Expected $id $severity; got ${report.findings}" }
}
private fun expectFailure(block: () -> Unit) {
    var rejected = false
    try { block() } catch (_: IllegalArgumentException) { rejected = true }
    check(rejected) { "Expected invalid input rejection" }
}

fun main() {
    val tests = listOf<Pair<String, () -> Unit>>(
        "deterministic snapshot, declaration order and type formatting" to {
            val first = snapshot(service, method.copy(returnType = ApiType("Array < String >", Nullability.NON_NULL)))
            val second = snapshot(method.copy(returnType = ApiType("Array<String>", Nullability.NON_NULL)), service)
            check(SnapshotJson.encode(first) == SnapshotJson.encode(second))
            check(SnapshotJson.decode(SnapshotJson.encode(first)) == first.normalized())
            val comparison = CompatibilityEngine.compare(first, second)
            check(comparison.status == ComparisonStatus.COMPATIBLE && comparison.observationsUnchanged)
        },
        "unknown fields survive round trip" to {
            val original = snapshot(Declaration("a", DeclarationKind.PROPERTY, "name"))
                .copy(availableTargets = null, extraction = extraction.copy(completeKinds = emptySet(), limitations = listOf("unknown coverage")))
            check(SnapshotJson.decode(SnapshotJson.encode(original)) == original)
            val comparison = CompatibilityEngine.compare(original, original)
            check(comparison.status == ComparisonStatus.INCONCLUSIVE && comparison.observationsUnchanged)
        },
        "unchanged observations require a nonempty inventory and equal provenance" to {
            val old = snapshot(service)
            check(!CompatibilityEngine.compare(snapshot(), snapshot()).observationsUnchanged)
            check(!CompatibilityEngine.compare(old, old.copy(extraction = extraction.copy(toolchain = mapOf("swift" to "6.3")))).observationsUnchanged)
            check(!CompatibilityEngine.compare(old, old.copy(extraction = extraction.copy(completeKinds = emptySet()))).observationsUnchanged)
            check(!CompatibilityEngine.compare(old, old.copy(availableTargets = null)).observationsUnchanged)
            check(!CompatibilityEngine.compare(old, snapshot(service.copy(name = "Renamed"))).observationsUnchanged)
        },
        "unsupported schema rejected" to {
            expectFailure { SnapshotJson.decode(SnapshotJson.encode(snapshot()).replace("\"schemaVersion\": $SNAPSHOT_SCHEMA_VERSION", "\"schemaVersion\": 99")) }
            expectFailure { SnapshotJson.decode(SnapshotJson.encode(snapshot()).replace("\"schemaVersion\": $SNAPSHOT_SCHEMA_VERSION", "\"schemaVersion\": \"$SNAPSHOT_SCHEMA_VERSION\"")) }
        },
        "duplicate IDs rejected" to { expectFailure { snapshot(method, method.copy(name = "other")) } },
        "removed declaration" to {
            assertRule(CompatibilityEngine.compare(snapshot(service, method), snapshot(service)), "BG001", Severity.BREAKING)
        },
        "unproven absence inconclusive" to {
            val candidate = snapshot().copy(extraction = extraction.copy(completeKinds = emptySet()))
            val comparison = CompatibilityEngine.compare(snapshot(method), candidate)
            assertRule(comparison, "BG001", Severity.UNKNOWN)
            check(comparison.status == ComparisonStatus.INCONCLUSIVE)
            check(!comparison.coverageOnly)
        },
        "scoped absence is corroborated independently of unrelated owners" to {
            val other = service.copy(identity = "other", name = "Other")
            val otherMethod = method.copy(identity = "other-method", owner = "other")
            val coverage = extraction.copy(completeKinds = emptySet(), completeScopes = setOf(InventoryScope(DeclarationKind.METHOD, "class")))
            val old = snapshot(service, method, other, otherMethod).copy(extraction = coverage)
            val candidate = snapshot(service, other).copy(extraction = coverage)
            val comparison = CompatibilityEngine.compare(old, candidate)
            check(comparison.findings.single { it.identity == method.identity }.severity == Severity.BREAKING)
            check(comparison.findings.single { it.identity == otherMethod.identity }.severity == Severity.UNKNOWN)
            check(!comparison.coverageOnly && SnapshotJson.decode(SnapshotJson.encode(old)) == old.normalized())
        },
        "scope does not conflate nested owners and removed owner proves member absence" to {
            val nested = service.copy(identity = "nested", name = "Outer.Service", owner = "outer")
            val nestedMethod = method.copy(identity = "nested-method", owner = nested.identity)
            val coverage = extraction.copy(completeKinds = emptySet(), completeScopes = setOf(InventoryScope(DeclarationKind.CLASS, "outer")))
            val old = snapshot(nested, nestedMethod, service, method).copy(extraction = coverage)
            val candidate = snapshot(service, method).copy(extraction = coverage)
            val comparison = CompatibilityEngine.compare(old, candidate)
            check(comparison.findings.size == 2 && comparison.findings.all { it.severity == Severity.BREAKING })
        },
        "rename matched by stable identity" to { assertRule(report(method, method.copy(name = "lookup")), "BG002", Severity.BREAKING) },
        "no inferred rename from disjoint IDs" to {
            val comparison = CompatibilityEngine.compare(snapshot(method), snapshot(method.copy(identity = "new", name = "lookup")))
            check(comparison.findings.none { it.ruleId == "BG002" })
            assertRule(comparison, "BG001", Severity.BREAKING)
            assertRule(comparison, "BG015", Severity.COMPATIBLE)
        },
        "argument label changes" to { assertRule(report(method, method.copy(parameters = listOf(Parameter("userId", string)))), "BG003", Severity.BREAKING) },
        "return type changes" to { assertRule(report(method, method.copy(returnType = ApiType("Int", Nullability.NON_NULL))), "BG004", Severity.POTENTIAL_BREAKING) },
        "parameter type changes" to { assertRule(report(method, method.copy(parameters = listOf(Parameter("id", ApiType("Int", Nullability.NON_NULL))))), "BG004", Severity.POTENTIAL_BREAKING) },
        "nullable return breaks nonoptional consumers" to { assertRule(report(method, method.copy(returnType = string.copy(nullability = Nullability.NULLABLE))), "BG005", Severity.BREAKING) },
        "nonnullable result may break optional binding" to { assertRule(report(method.copy(returnType = string.copy(nullability = Nullability.NULLABLE)), method), "BG005", Severity.POTENTIAL_BREAKING) },
        "narrowing parameter nullability breaks nil arguments" to {
            val nullable = method.copy(parameters = listOf(Parameter("id", string.copy(nullability = Nullability.NULLABLE))))
            assertRule(report(nullable, method), "BG005", Severity.BREAKING)
            assertRule(report(method, nullable), "BG005", Severity.POTENTIAL_BREAKING)
        },
        "writable property nullability changes affect reads and writes" to {
            val property = Declaration("property", DeclarationKind.PROPERTY, "value", writable = true, propertyType = string)
            val nullable = property.copy(propertyType = string.copy(nullability = Nullability.NULLABLE))
            assertRule(report(property, nullable), "BG005", Severity.BREAKING)
            assertRule(report(nullable, property), "BG005", Severity.BREAKING)
        },
        "identity changes with same observed Swift signature remain unresolved" to {
            val comparison = CompatibilityEngine.compare(snapshot(method), snapshot(method.copy(identity = "other")))
            check(comparison.status == ComparisonStatus.INCONCLUSIVE)
            check(comparison.findings.all { it.severity == Severity.UNKNOWN })
        },
        "corroborated ordinary addition supports observed policy with partial inventory" to {
            val scoped = extraction.copy(completeKinds = setOf(DeclarationKind.CLASS, DeclarationKind.METHOD))
            val old = withEvidence(snapshot(service).copy(extraction = scoped))
            val new = withEvidence(snapshot(service, method).copy(extraction = scoped))
            val comparison = CompatibilityEngine.compare(old, new)
            check(comparison.status == ComparisonStatus.INCONCLUSIVE && comparison.onlyConfirmedAdditions)
            val overload = method.copy(identity = "overload", parameters = listOf(Parameter("id", ApiType("Int"))))
            val ambiguous = CompatibilityEngine.compare(new, snapshot(service, method, overload).copy(extraction = scoped))
            check(!ambiguous.onlyConfirmedAdditions && ambiguous.status == ComparisonStatus.POTENTIAL_BREAKING)
        },
        "absence requires candidate inventory; addition requires baseline inventory" to {
            val partial = extraction.copy(completeKinds = setOf(DeclarationKind.METHOD))
            val old = snapshot(service, method).copy(extraction = extraction.copy(completeKinds = emptySet()))
            val new = snapshot(service).copy(extraction = partial)
            assertRule(CompatibilityEngine.compare(old, new), "BG001", Severity.BREAKING)
            assertRule(CompatibilityEngine.compare(new, old), "BG015", Severity.COMPATIBLE)
        },
        "unknown nullability inconclusive" to { assertRule(report(method, method.copy(returnType = string.copy(nullability = Nullability.UNKNOWN))), "BG005", Severity.UNKNOWN) },
        "unchanged unknown fields cannot certify compatibility" to {
            val unknown = method.copy(returnType = null)
            val comparison = report(unknown, unknown)
            check(comparison.findings.isEmpty() && comparison.status == ComparisonStatus.INCONCLUSIVE)
            check(comparison.coverageWarnings.any { "return type" in it })
        },
        "binary-backed graph-only equality requires review" to {
            val graphOnly = snapshot(service, method).copy(extraction = extraction.copy(completeKinds = emptySet(),
                toolchain = mapOf("artifactObservation" to "binary-backed")))
            val comparison = CompatibilityEngine.compare(graphOnly, graphOnly)
            check(comparison.observationsUnchanged && !comparison.unchangedCoverageAcceptable && !comparison.coverageOnly)
            val legacy = graphOnly.copy(extraction = graphOnly.extraction.copy(toolchain = mapOf("targetEvidence" to "XCFRAMEWORK_METADATA")))
            check(!CompatibilityEngine.compare(legacy, legacy).coverageOnly)
            val header = graphOnly.copy(extraction = graphOnly.extraction.copy(toolchain = mapOf("artifactObservation" to "header-only")))
            check(!CompatibilityEngine.compare(header, header).coverageOnly)
            val evidencedHeader = withEvidence(header)
            check(CompatibilityEngine.compare(evidencedHeader, evidencedHeader).coverageOnly)
        },
        "property becomes read-only" to {
            val property = Declaration("property", DeclarationKind.PROPERTY, "name", writable = true, propertyType = string)
            assertRule(report(property, property.copy(writable = false)), "BG006", Severity.BREAKING)
        },
        "new required protocol member" to {
            val protocol = Declaration("proto", DeclarationKind.PROTOCOL, "Repository")
            val requirement = method.copy(owner = "proto", required = true)
            assertRule(CompatibilityEngine.compare(snapshot(protocol), snapshot(protocol, requirement)), "BG007", Severity.BREAKING)
        },
        "initializer removal" to {
            val initializer = Declaration("init", DeclarationKind.INITIALIZER, "init", owner = "class", parameters = emptyList())
            assertRule(CompatibilityEngine.compare(snapshot(service, initializer), snapshot(service)), "BG008", Severity.BREAKING)
        },
        "class becomes final" to { assertRule(report(service, service.copy(open = false)), "BG009", Severity.BREAKING) },
        "overload addition" to {
            val overload = method.copy(identity = "overload", parameters = listOf(Parameter("id", ApiType("Int"))))
            assertRule(CompatibilityEngine.compare(snapshot(method), snapshot(method, overload)), "BG010", Severity.POTENTIAL_BREAKING)
        },
        "enum changes" to {
            val case = Declaration("case", DeclarationKind.ENUM_CASE, "north", owner = "enum")
            assertRule(CompatibilityEngine.compare(snapshot(case), snapshot()), "BG011", Severity.BREAKING)
            assertRule(CompatibilityEngine.compare(snapshot(), snapshot(case)), "BG011", Severity.POTENTIAL_BREAKING)
        },
        "availability increases numerically" to {
            val older = method.copy(availability = Availability("15.9", false))
            val newer = method.copy(availability = Availability("15.10", false))
            assertRule(report(older, newer), "BG012", Severity.POTENTIAL_BREAKING)
            check(report(newer, older).status == ComparisonStatus.COMPATIBLE)
        },
        "module mismatch" to { assertRule(CompatibilityEngine.compare(snapshot(), snapshot().copy(module = "Other")), "BG013", Severity.BREAKING) },
        "known target removed" to {
            val candidate = snapshot().copy(target = device, availableTargets = setOf(device))
            assertRule(CompatibilityEngine.compare(snapshot(), candidate), "BG014", Severity.BREAKING)
        },
        "target mismatch without complete inventory is inconclusive" to {
            val candidate = snapshot().copy(target = device, availableTargets = null)
            check(CompatibilityEngine.compare(snapshot(), candidate).status == ComparisonStatus.INCONCLUSIVE)
        },
        "compatible addition" to {
            val comparison = CompatibilityEngine.compare(snapshot(), snapshot(service))
            assertRule(comparison, "BG015", Severity.COMPATIBLE)
            check(comparison.status == ComparisonStatus.COMPATIBLE)
        },
        "identity schemes mismatch is inconclusive" to {
            val old = snapshot(service)
            val newer = old.copy(extraction = extraction.copy(identityScheme = "other"))
            check(CompatibilityEngine.compare(old, newer).status == ComparisonStatus.INCONCLUSIVE)
        },
        "toolchain mismatch supplies migration guidance and preserves observed findings" to {
            val old = snapshot(method)
            val newer = snapshot(method.copy(name = "changed")).copy(extraction = extraction.copy(toolchain = mapOf("swift" to "6.3")))
            val comparison = CompatibilityEngine.compare(old, newer)
            check(comparison.status == ComparisonStatus.BREAKING && !comparison.coverageOnly)
            assertRule(comparison, "BG002", Severity.BREAKING)
            check(comparison.coverageWarnings.any { "swift: baseline=6.2.4; candidate=6.3" in it })
            check(comparison.coverageWarnings.any { "migrated baseline" in it })
        },
        "version-only mismatch can accept independently corroborated identical observations" to {
            val old = snapshot(service, method)
            val newer = old.copy(extraction = extraction.copy(toolchain = mapOf("swift" to "6.3")))
            val comparison = CompatibilityEngine.compare(old, newer)
            check(comparison.status == ComparisonStatus.INCONCLUSIVE && comparison.coverageOnly && !comparison.observationsUnchanged)
            val removed = CompatibilityEngine.compare(old, newer.copy(declarations = listOf(service)))
            assertRule(removed, "BG001", Severity.BREAKING)
            val partial = newer.copy(extraction = newer.extraction.copy(completeKinds = emptySet()))
            check(!CompatibilityEngine.compare(old, partial).coverageOnly)
            val unproven = CompatibilityEngine.compare(old, partial.copy(declarations = listOf(service)))
            assertRule(unproven, "BG001", Severity.UNKNOWN)
            check(!unproven.coverageOnly)
            val deployment = newer.copy(extraction = newer.extraction.copy(toolchain = mapOf("swift" to "6.3", "deploymentTarget" to "16.0")))
            check(!CompatibilityEngine.compare(old, deployment).coverageOnly)
        },
        "callable effects and availability changes are explicit" to {
            assertRule(report(method.copy(isThrowing = false), method.copy(isThrowing = true)), "BG004", Severity.BREAKING)
            assertRule(report(method.copy(isAsync = false), method.copy(isAsync = true)), "BG004", Severity.BREAKING)
            assertRule(report(method.copy(isThrowing = true), method.copy(isThrowing = false)), "BG004", Severity.POTENTIAL_BREAKING)
            val throwing = method.copy(identity = "error-selector", isThrowing = true)
            val direct = method.copy(isThrowing = false)
            assertRule(report(direct, throwing), "BG004", Severity.BREAKING)
            val removedThrows = report(throwing, direct)
            check(removedThrows.status == ComparisonStatus.POTENTIAL_BREAKING)
            check(removedThrows.findings.none { it.severity == Severity.BREAKING })
            val deprecated = method.copy(availability = availability.copy(deprecated = true))
            assertRule(report(method, deprecated), "BG012", Severity.INFORMATIONAL)
            assertRule(report(service.copy(conformances = listOf("P")), service.copy(conformances = emptyList())), "BG004", Severity.POTENTIAL_BREAKING)
        },
        "stable SemVer breaking recommendation" to {
            val recommendation = SemVerPolicy.recommend(report(method, method.copy(name = "lookup")), SemVer.parse("1.4.0"), SemVer.parse("1.5.0"))
            check(recommendation.suggestedMinimum.toString() == "2.0.0" && recommendation.meetsRecommendation == false)
        },
        "zero-major and prerelease policy" to {
            val breaking = report(method, method.copy(name = "lookup"))
            check(SemVerPolicy.recommend(breaking, SemVer.parse("0.4.2"), SemVer.parse("0.5.0")).meetsRecommendation == true)
            check(SemVerPolicy.recommend(breaking, SemVer.parse("0.4.2"), SemVer.parse("0.5.0"), ZeroMajorPolicy.MAJOR).suggestedMinimum.toString() == "1.0.0")
            check(SemVerPolicy.recommend(breaking, SemVer.parse("1.0.0-alpha"), SemVer.parse("1.0.0")).suggestedMinimum == null)
            check(SemVer.parse("2.0.0-rc.1") < SemVer.parse("2.0.0"))
            check(SemVer.parse("1.0.0-rc.10") > SemVer.parse("1.0.0-rc.2"))
            check(SemVer.parse("1.0.0--1") > SemVer.parse("1.0.0-1"))
            expectFailure { SemVer.parse("1.0.0-01") }
        },
        "compatible and inconclusive SemVer recommendations" to {
            val added = CompatibilityEngine.compare(snapshot(), snapshot(service))
            check(SemVerPolicy.recommend(added, SemVer.parse("1.2.0"), SemVer.parse("1.3.0")).suggestedMinimum.toString() == "1.3.0")
            val incomplete = snapshot().copy(extraction = extraction.copy(completeKinds = emptySet()))
            check(SemVerPolicy.recommend(CompatibilityEngine.compare(incomplete, incomplete), SemVer.parse("1.2.0"), SemVer.parse("1.3.0")).suggestedMinimum == null)
        },
        "different ordering doesn't affect findings" to {
            val a = CompatibilityEngine.compare(snapshot(service, method), snapshot(method.copy(name = "lookup"), service.copy(open = false)))
            val b = CompatibilityEngine.compare(snapshot(method, service), snapshot(service.copy(open = false), method.copy(name = "lookup")))
            check(a.findings == b.findings)
        },
        "legacy live baseline requires explicit migration while portable complete fixtures stay readable" to {
            val legacy = snapshot(service, method).copy(schemaVersion = 1,
                extraction = extraction.copy(method = "swift-symbolgraph-extract", toolchain = mapOf("artifactObservation" to "binary-backed")))
            check(SnapshotJson.decode(SnapshotJson.encode(legacy)) == legacy.normalized())
            val comparison = CompatibilityEngine.compare(legacy, withEvidence(legacy.copy(schemaVersion = 2)))
            assertRule(comparison, "BG016", Severity.UNKNOWN)
            check(!comparison.coverageOnly && comparison.findings.any { "explicitly approve" in (it.remediation ?: "") })
        },
        "equal incomplete inventories and unknown independent signatures cannot be accepted" to {
            val scoped = extraction.copy(completeKinds = setOf(DeclarationKind.CLASS))
            val unknown = DeclarationEvidence("hidden", null, setOf("header"), EvidenceState.MISSING_SIGNATURE)
            val old = withEvidence(snapshot(service).copy(extraction = scoped), listOf(unknown))
            val report = CompatibilityEngine.compare(old, old)
            assertRule(report, "BG016", Severity.UNKNOWN)
            check(report.observationsUnchanged && !report.coverageOnly && !report.unchangedCoverageAcceptable)
            val partial = withEvidence(snapshot(service).copy(extraction = scoped), complete = false)
            check(!CompatibilityEngine.compare(partial, partial).coverageOnly)
            val noIndependentEvidence = snapshot(service).copy(extraction = scoped)
            check(!CompatibilityEngine.compare(noIndependentEvidence, noIndependentEvidence).coverageOnly)
        },
        "independent signature changes cannot be hidden by identical graph declarations" to {
            val hidden = DeclarationEvidence("hidden", "nullable=false", setOf("digester", "header"), EvidenceState.CONFIRMED)
            val old = withEvidence(snapshot(service, method), listOf(hidden))
            for (replacement in listOf(hidden.copy(signature = "nullable=true"), hidden.copy(state = EvidenceState.CONFLICTING),
                hidden.copy(sources = setOf("header")), hidden.copy(state = EvidenceState.PARTIAL))) {
                val candidate = withEvidence(snapshot(service, method), listOf(replacement))
                val comparison = CompatibilityEngine.compare(old, candidate, digesterComparisonClean = true)
                check(comparison.status == ComparisonStatus.INCONCLUSIVE && !comparison.coverageOnly)
                assertRule(comparison, "BG016", Severity.UNKNOWN)
            }
            val added = withEvidence(snapshot(service, method, service.copy(identity = "new-class", name = "Other")))
            check(!CompatibilityEngine.compare(old, added).onlyConfirmedAdditions)
        },
        "unrelated independent gaps cannot downgrade structural removals" to {
            val unresolved = DeclarationEvidence("hidden", null, setOf("header"), EvidenceState.PARTIAL)
            val old = withEvidence(snapshot(service, method), listOf(unresolved))
            val candidate = withEvidence(snapshot(service, service.copy(identity = "other", name = "Other")), listOf(unresolved))
            val report = CompatibilityEngine.compare(old, candidate)
            assertRule(report, "BG001", Severity.BREAKING)
            check(report.status == ComparisonStatus.BREAKING && !report.coverageOnly)
        },
        "independent compiler diagnostic remains review even when inventories match" to {
            val old = withEvidence(snapshot(service, method))
            val diagnostic = Finding("BG017", Severity.POTENTIAL_BREAKING, method.identity, method, method, "Digester: signature changed")
            val report = CompatibilityEngine.compare(old, old, listOf(diagnostic))
            check(report.status == ComparisonStatus.POTENTIAL_BREAKING && !report.coverageOnly)
        },
        "complete target sets compared with unchanged selected slice" to {
            val intel = ApiTarget("ios", "simulator", "x86_64")
            val old = snapshot(service).copy(availableTargets = setOf(simulator, device, intel))
            for (lost in listOf(device, intel)) {
                val candidate = old.copy(availableTargets = old.availableTargets!! - lost)
                assertRule(CompatibilityEngine.compare(old, candidate), "BG014", Severity.BREAKING)
            }
            val unknown = old.copy(availableTargets = null)
            val review = CompatibilityEngine.compare(old, unknown)
            assertRule(review, "BG014", Severity.UNKNOWN)
            check(!review.coverageOnly)
            val addition = CompatibilityEngine.compare(snapshot(service), old)
            assertRule(addition, "BG014", Severity.COMPATIBLE)
            check(addition.status == ComparisonStatus.COMPATIBLE)
        },
        "strict coverage validates new fields and unresolved ownership before accepting an addition" to {
            val old = snapshot(service, method)
            val incomplete = method.copy(identity = "additional", name = "additional", parameters = null,
                returnType = null, availability = null)
            val missingOwner = method.copy(identity = "additional", name = "additional", owner = "absent")
            for (invalid in listOf(incomplete, missingOwner)) {
                val candidate = old.copy(declarations = old.declarations + invalid)
                val comparison = CompatibilityEngine.compare(old, candidate)
                check(comparison.status == ComparisonStatus.INCONCLUSIVE && !comparison.coverageOnly)
                check(comparison.coverageWarnings.isNotEmpty())
            }
            val valid = method.copy(identity = "additional", name = "additional")
            check(CompatibilityEngine.compare(old, old.copy(declarations = old.declarations + valid)).status == ComparisonStatus.COMPATIBLE)
            val cycle = service.copy(owner = method.identity)
            val cyclic = snapshot(cycle, method)
            check(!CompatibilityEngine.compare(cyclic, cyclic).coverageOnly)
            check(CompatibilityEngine.compare(cyclic, cyclic).status == ComparisonStatus.INCONCLUSIVE)
            val invalidWithRemoval = snapshot(service, missingOwner)
            assertRule(CompatibilityEngine.compare(old, invalidWithRemoval), "BG001", Severity.BREAKING)
        },
        "equal inconsistent independent compiler evidence cannot certify compatibility" to {
            val node = """{"kind":"TypeDecl","declKind":"Class","usr":"class","printedName":"Service"}"""
            val original = withEvidence(snapshot(service))
            val record = DeclarationEvidence(service.identity, """{"digester":$node}""",
                setOf("swift-api-digester"), EvidenceState.CONFIRMED, signatureComplete = true)
            val consistent = original.copy(evidence = original.evidence!!.copy(declarations = listOf(record),
                digesterDump = """{"ABIRoot":{"children":[$node],"json_format_version":8}}"""))
            check(CompatibilityEngine.compare(consistent, consistent).status == ComparisonStatus.COMPATIBLE)
            val inconsistent = consistent.copy(evidence = consistent.evidence!!.copy(declarations = listOf(record.copy(
                signature = record.signature!!.replace("Service", "Conflicting")))))
            val review = CompatibilityEngine.compare(inconsistent, inconsistent)
            assertRule(review, "BG016", Severity.UNKNOWN)
            check(review.status == ComparisonStatus.INCONCLUSIVE && !review.coverageOnly)
        },
        "observed policy rejects dangling owners while compiler-proven external extensions remain comparable" to {
            val extension = method.copy(owner = "external")
            val orphan = withEvidence(snapshot(service, extension))
            val invalid = CompatibilityEngine.compare(orphan, orphan)
            check(invalid.status == ComparisonStatus.INCONCLUSIVE && !invalid.coverageOnly)
            val dump = """{"ABIRoot":{"children":[{"kind":"TypeDecl","usr":"external","moduleName":"Foundation","isExternal":true,"children":[]}],"json_format_version":8}}"""
            val proven = orphan.copy(evidence = orphan.evidence!!.copy(digesterDump = dump))
            check(CompatibilityEngine.compare(proven, proven).status == ComparisonStatus.COMPATIBLE)
        },
        "partial artifact inventories block acceptance but preserve confirmed target removals" to {
            val intel = ApiTarget("ios", "simulator", "x86_64")
            val other = ApiTarget("tvos", null, "arm64")
            val metadata = extraction.copy(toolchain = mapOf("artifactObservation" to "binary-backed", "targetInventory" to "incomplete"))
            val old = withEvidence(snapshot(service)).copy(extraction = metadata, availableTargets = null,
                verifiedTargets = setOf(simulator, device, intel), advertisedTargets = setOf(simulator, device, intel, other))
            val unchanged = CompatibilityEngine.compare(old, old)
            assertRule(unchanged, "BG014", Severity.UNKNOWN)
            check(unchanged.status == ComparisonStatus.INCONCLUSIVE && !unchanged.coverageOnly)
            for (lost in listOf(device, intel)) {
                val removed = old.copy(verifiedTargets = old.verifiedTargets!! - lost, advertisedTargets = old.advertisedTargets!! - lost)
                val comparison = CompatibilityEngine.compare(old, removed)
                assertRule(comparison, "BG014", Severity.BREAKING)
                val unverified = old.copy(verifiedTargets = old.verifiedTargets - lost)
                val review = CompatibilityEngine.compare(old, unverified)
                check(review.status == ComparisonStatus.INCONCLUSIVE && review.findings.none { it.severity == Severity.BREAKING })
            }
            check(SnapshotJson.decode(SnapshotJson.encode(old)) == old.normalized())
            expectFailure { old.copy(verifiedTargets = old.verifiedTargets!! + ApiTarget("macos", null, "arm64")) }
        },
        "artifact identity fingerprints bytes, metadata, compiler inputs and relocated roots" to {
            val temp = Files.createTempDirectory("bridgeguard-identity-test")
            try {
                val artifact = Files.createDirectories(temp.resolve("Shared.xcframework"))
                val slice = Files.createDirectories(artifact.resolve("ios-arm64-simulator/Shared.framework"))
                Files.writeString(artifact.resolve("Info.plist"), "simulator")
                val binary = Files.writeString(slice.resolve("Shared"), "old image")
                val dependencyRoot = Files.createDirectories(temp.resolve("search"))
                val dependency = Files.createDirectories(dependencyRoot.resolve("Other.framework"))
                val header = Files.writeString(dependency.resolve("Other.h"), "old header")
                fun capture(deployment: String = "15.0", arguments: List<String> = emptyList()) =
                    ArtifactIdentity.capture(artifact, deployment, listOf(dependencyRoot), compilerArguments = arguments)
                val first = capture()
                check(capture("15.0.0") == first)
                val alias = Files.createSymbolicLink(temp.resolve("alias.xcframework"), artifact)
                check(ArtifactIdentity.capture(alias, "15.0", listOf(dependencyRoot)) == first)
                val saved = snapshot(service).copy(artifactIdentity = first)
                check(SnapshotJson.decode(SnapshotJson.encode(saved)) == saved.normalized())
                check(SnapshotJson.decode(SnapshotJson.encode(saved.copy(schemaVersion = 2, artifactIdentity = null))).artifactIdentity == null)
                Files.writeString(dependencyRoot.resolve("diagnostics.json"), "unrelated report")
                check(capture() == first)
                Files.writeString(binary, "new image")
                check(capture().artifactSha256 != first.artifactSha256)
                Files.writeString(binary, "old image")
                Files.writeString(artifact.resolve("Info.plist"), "simulator and device")
                check(capture().artifactSha256 != first.artifactSha256)
                Files.writeString(artifact.resolve("Info.plist"), "simulator")
                Files.writeString(header, "new header")
                val dependencyChanged = capture()
                check(dependencyChanged.artifactSha256 == first.artifactSha256 && dependencyChanged.compilerInputsSha256 != first.compilerInputsSha256)
                Files.writeString(header, "old header")
                check(capture(arguments = listOf("-DTEST")).compilerInputsSha256 != first.compilerInputsSha256)
                val loop = Files.createSymbolicLink(slice.resolve("loop"), artifact)
                expectFailure { capture() }
                Files.delete(loop)
                check(capture() == first)
            } finally {
                Files.walk(temp).use { it.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) }
            }
        },
        "coverage shrink cannot be accepted despite a clean digester comparison" to {
            val old = withEvidence(snapshot(service, method))
            val candidate = old.copy(extraction = extraction.copy(completeKinds = setOf(DeclarationKind.CLASS)))
            val comparison = CompatibilityEngine.compare(old, candidate, digesterComparisonClean = true)
            check(!comparison.coverageOnly && comparison.coverageWarnings.any { "coverage shrank" in it })
        },
        "portable independent dump comparison notices omitted structural changes" to {
            val old = withEvidence(snapshot(service))
            val dump = """{"ABIRoot":{"children":[{"kind":"Function","name":"hidden","usr":"hidden"}],"json_format_version":8}}"""
            val changed = old.copy(evidence = old.evidence!!.copy(digesterDump = dump))
            val report = CompatibilityEngine.compare(old, changed)
            assertRule(report, "BG017", Severity.UNKNOWN)
            check(!report.coverageOnly)
            val cleanAppleTool = CompatibilityEngine.compare(old, changed, digesterComparisonClean = true)
            assertRule(cleanAppleTool, "BG017", Severity.UNKNOWN)
            check(!cleanAppleTool.coverageOnly && cleanAppleTool.status == ComparisonStatus.INCONCLUSIVE)
            val malformed = old.copy(evidence = old.evidence!!.copy(digesterDump = """{"ABIRoot":{"json_format_version":8}}"""))
            val malformedReport = CompatibilityEngine.compare(malformed, malformed, digesterComparisonClean = true)
            assertRule(malformedReport, "BG017", Severity.UNKNOWN)
            check(!malformedReport.coverageOnly)
            val relocated = changed.copy(evidence = changed.evidence!!.copy(digesterDump = dump.replace("\"kind\":\"Function\"", "\"kind\":\"Function\",\"location\":\"temporary/header.h:1:1\"")))
            check(CompatibilityEngine.compare(changed, relocated).status == ComparisonStatus.COMPATIBLE)
            check(SnapshotJson.decode(SnapshotJson.encode(changed)) == changed.normalized())
        },
        "independent evidence supports unchanged and additions across comparable toolchains" to {
            val scoped = extraction.copy(completeKinds = setOf(DeclarationKind.CLASS, DeclarationKind.METHOD))
            val old = withEvidence(snapshot(service).copy(extraction = scoped))
            val newer = old.copy(extraction = scoped.copy(toolchain = mapOf("swift" to "6.3")))
            check(CompatibilityEngine.compare(old, newer).coverageOnly)
            val added = withEvidence(snapshot(service, method).copy(extraction = newer.extraction))
            check(CompatibilityEngine.compare(old, added).onlyConfirmedAdditions)
        },
        "partial labels alone cannot pass, complete header signatures may support bounded equality" to {
            val scoped = extraction.copy(completeKinds = setOf(DeclarationKind.CLASS))
            val partial = DeclarationEvidence("hidden", "label:_id", setOf("objc-header"), EvidenceState.PARTIAL)
            val labels = withEvidence(snapshot(service).copy(extraction = scoped), listOf(partial))
            check(!CompatibilityEngine.compare(labels, labels).coverageOnly)
            val header = withEvidence(snapshot(service).copy(extraction = scoped), listOf(partial.copy(
                signature = "- (NSString *)find:(NSString *)_id;", signatureComplete = true)))
            check(CompatibilityEngine.compare(header, header).coverageOnly)
            val differentToolchain = header.copy(extraction = scoped.copy(toolchain = mapOf("swift" to "6.3")))
            check(!CompatibilityEngine.compare(header, differentToolchain).coverageOnly)
        },
        "independent header and digester prove removal in an otherwise incomplete scope" to {
            val scoped = extraction.copy(completeKinds = setOf(DeclarationKind.CLASS))
            val hidden = method.copy(identity = "c:objc(cs)Service(im)find:", owner = service.identity)
            val old = withEvidence(snapshot(service, hidden).copy(extraction = scoped))
            val record = DeclarationEvidence(hidden.identity,
                """{"digester":{"printedName":"find(_id:)"},"header":"- (NSString *)find:(NSString *)_id;"}""",
                setOf("swift-api-digester", "objc-header"), EvidenceState.CONFIRMED)
            val oldEvidence = old.evidence!!.copy(declarations = old.evidence.declarations.filterNot { it.identity == hidden.identity } + record,
                digesterDump = """{"ABIRoot":{"children":[{"kind":"TypeDecl","declKind":"Class","usr":"class","printedName":"Service","children":[{"kind":"Function","declKind":"Func","usr":"c:objc(cs)Service(im)find:","printedName":"find(_id:)"}]}],"json_format_version":8}}""")
            val candidate = withEvidence(snapshot(service).copy(extraction = scoped))
            val comparison = CompatibilityEngine.compare(old.copy(evidence = oldEvidence), candidate)
            assertRule(comparison, "BG001", Severity.BREAKING)
            val retained = candidate.copy(evidence = candidate.evidence!!.copy(digesterDump = oldEvidence.digesterDump))
            assertRule(CompatibilityEngine.compare(old.copy(evidence = oldEvidence), retained), "BG001", Severity.UNKNOWN)
            val conflictingScope = retained.copy(extraction = extraction)
            val contradictory = CompatibilityEngine.compare(old.copy(evidence = oldEvidence), conflictingScope)
            assertRule(contradictory, "BG001", Severity.UNKNOWN)
            check(contradictory.findings.any { "conflicting evidence" in it.message } && !contradictory.coverageOnly)
        },
        "warning-only deprecation independent signature change is informational" to {
            val scoped = extraction.copy(completeKinds = setOf(DeclarationKind.CLASS, DeclarationKind.METHOD))
            fun deprecationSnapshot(declaration: Declaration, signature: String): ApiSnapshot {
                val original = withEvidence(snapshot(service, declaration).copy(extraction = scoped))
                return original.copy(evidence = original.evidence!!.copy(declarations = original.evidence.declarations.map {
                    if (it.identity == declaration.identity) it.copy(signature = signature) else it
                }))
            }
            val old = deprecationSnapshot(method, """{"digester":{"declAttributes":["ObjC"],"name":"find"},"header":"- (NSString *)find;"}""")
            val deprecated = method.copy(availability = availability.copy(deprecated = true))
            val candidate = deprecationSnapshot(deprecated, """{"digester":{"declAttributes":["Available","ObjC"],"deprecated":true,"name":"find"},"header":"- (NSString *)find __attribute__((deprecated(\"use another method\")));"}""")
            val comparison = CompatibilityEngine.compare(old, candidate, digesterComparisonClean = true)
            assertRule(comparison, "BG012", Severity.INFORMATIONAL)
            check(comparison.onlyInformationalChanges && comparison.coverageOnly)
            val otherChange = deprecationSnapshot(deprecated, candidate.evidence!!.declarations.single { it.identity == method.identity }.signature!!.replace("NSString", "NSNumber"))
            check(!CompatibilityEngine.compare(old, otherChange, digesterComparisonClean = true).coverageOnly)
            val diagnostic = Finding("BG017", Severity.POTENTIAL_BREAKING, method.identity, method, deprecated, "Independent diagnostic")
            check(!CompatibilityEngine.compare(old, candidate, listOf(diagnostic)).coverageOnly)
        },
        "validated packaging target additions can pass despite a target evidence provenance change" to {
            val scoped = extraction.copy(completeKinds = setOf(DeclarationKind.CLASS), toolchain = mapOf("targetEvidence" to "BINARY"))
            val old = withEvidence(snapshot(service).copy(extraction = scoped))
            val candidate = old.copy(availableTargets = setOf(simulator, device),
                extraction = scoped.copy(toolchain = mapOf("targetEvidence" to "XCFRAMEWORK_METADATA")))
            val addition = CompatibilityEngine.compare(old, candidate)
            assertRule(addition, "BG014", Severity.COMPATIBLE)
            check(addition.comparableProvenance && addition.onlyConfirmedAdditions)
            val unverified = candidate.copy(availableTargets = null)
            check(!CompatibilityEngine.compare(old, unverified).coverageOnly)
        },
    )
    for ((name, test) in tests) {
        test()
        println("PASS $name")
    }
    println("${tests.size} core checks passed")
}
