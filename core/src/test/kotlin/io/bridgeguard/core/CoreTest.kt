package io.bridgeguard.core

private val simulator = ApiTarget("ios", "simulator", "arm64")
private val device = ApiTarget("ios", null, "arm64")
private val extraction = ExtractionMetadata("fixture", "test-id-v1", DeclarationKind.entries.toSet(), mapOf("swift" to "6.2.4"))
private val string = ApiType("String", Nullability.NON_NULL)
private val availability = Availability("15.0", false)
private val service = Declaration("class", DeclarationKind.CLASS, "Service", open = true, availability = availability)
private val method = Declaration("method", DeclarationKind.METHOD, "find", owner = "class", parameters = listOf(Parameter("id", string)), returnType = string, availability = availability)
private fun snapshot(vararg declarations: Declaration) = ApiSnapshot("Shared", simulator, extraction, declarations.toList(), availableTargets = setOf(simulator))
private fun report(before: Declaration, after: Declaration) = CompatibilityEngine.compare(snapshot(before), snapshot(after))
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
            expectFailure { SnapshotJson.decode(SnapshotJson.encode(snapshot()).replace("\"schemaVersion\": 1", "\"schemaVersion\": 99")) }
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
            val old = snapshot(service).copy(extraction = scoped)
            val new = snapshot(service, method).copy(extraction = scoped)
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
            check(CompatibilityEngine.compare(header, header).coverageOnly)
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
    )
    for ((name, test) in tests) {
        test()
        println("PASS $name")
    }
    println("${tests.size} core checks passed")
}
