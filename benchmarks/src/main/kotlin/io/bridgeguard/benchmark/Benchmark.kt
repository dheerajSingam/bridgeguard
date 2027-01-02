package io.bridgeguard.benchmark

import io.bridgeguard.core.*
import io.bridgeguard.extractors.swift.SymbolGraphExtractor
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.measureNanoTime

private val target = ApiTarget("ios", "simulator", "arm64")
private val device = ApiTarget("ios", null, "arm64")
private val complete = ExtractionMetadata("authored-model", "fixture-precise-id", DeclarationKind.entries.toSet())
private val availability = Availability("15.0", false)
private val text = ApiType("String", Nullability.NON_NULL)
private val number = ApiType("Int", Nullability.NON_NULL)
private val service = Declaration("service", DeclarationKind.CLASS, "Service", open = true, availability = availability)
private val user = Declaration("user", DeclarationKind.CLASS, "User", open = false, availability = availability)
private val method = Declaration("method", DeclarationKind.METHOD, "lookup", "service", listOf(Parameter("id", text)), text, availability = availability)
private val property = Declaration("property", DeclarationKind.PROPERTY, "name", "service", propertyType = text, writable = true, availability = availability)
private val initializer = Declaration("init", DeclarationKind.INITIALIZER, "init", "service", parameters = emptyList(), availability = availability)
private val protocol = Declaration("protocol", DeclarationKind.PROTOCOL, "Repository", availability = availability)
private val requirement = method.copy(identity = "requirement", owner = protocol.identity, required = true)
private val enumeration = Declaration("enum", DeclarationKind.ENUM, "Region", availability = availability)
private val enumCase = Declaration("case", DeclarationKind.ENUM_CASE, "north", enumeration.identity, availability = availability)

private fun api(vararg declarations: Declaration): ApiSnapshot {
    // The isolated method/property scenarios model members of Service, not dangling
    // declarations. Keep that unchanged owner in the complete authored inventory.
    val values = declarations.toList()
    val inventory = if (values.any { it.owner == service.identity } && values.none { it.identity == service.identity }) {
        listOf(service) + values
    } else values
    return ApiSnapshot("Shared", target, complete, inventory, availableTargets = setOf(target))
}

private data class Scenario(val id: String, val description: String, val source: String, val expected: ComparisonStatus,
                            val expectedRule: String?, val rationale: String, val old: ApiSnapshot, val new: ApiSnapshot)

private fun scenarios(root: Path): List<Scenario> {
    val list = mutableListOf<Scenario>()
    fun case(id: String, description: String, expected: ComparisonStatus, rule: String?, rationale: String, old: ApiSnapshot, new: ApiSnapshot) {
        list += Scenario(id, description, "authored-model", expected, rule, rationale, old, new)
    }
    val breaking = ComparisonStatus.BREAKING
    val potential = ComparisonStatus.POTENTIAL_BREAKING
    val compatible = ComparisonStatus.COMPATIBLE
    val unknown = ComparisonStatus.INCONCLUSIVE
    case("removed-class", "Remove exported User", breaking, "BG001", "Existing references to User no longer resolve", api(service, user), api(service))
    case("removed-method", "Remove lookup method", breaking, "BG001", "Existing calls cannot resolve the method", api(service, method), api(service))
    case("removed-property", "Remove property", breaking, "BG001", "Existing property accesses cease to resolve", api(service, property), api(service))
    case("stable-id-rename", "Swift name changes under same compiler identity", breaking, "BG002", "Previous name is absent for the identified declaration", api(service, method), api(service, method.copy(name = "find")))
    case("argument-label", "Rename argument label", breaking, "BG003", "Existing labeled call is invalid", api(method), api(method.copy(parameters = listOf(Parameter("userId", text)))))
    case("argument-unlabeled", "Remove required Swift label", breaking, "BG003", "Old labeled call cannot resolve identical declaration", api(method), api(method.copy(parameters = listOf(Parameter("_", text)))))
    case("return-type", "Change String result to Int", potential, "BG004", "Type conversion and consumer context require compiler evidence", api(method), api(method.copy(returnType = number)))
    case("parameter-type", "Change String parameter to Int", potential, "BG004", "Type aliases and overload resolution require compiler evidence", api(method), api(method.copy(parameters = listOf(Parameter("id", number)))))
    case("parameter-count", "Add parameter", potential, "BG004", "Default arguments may preserve previous calls", api(method), api(method.copy(parameters = method.parameters!! + Parameter("region", text))))
    case("nullable-result", "Return becomes nullable", breaking, "BG005", "Existing explicitly non-optional consumers require unwrapping", api(method), api(method.copy(returnType = text.copy(nullability = Nullability.NULLABLE))))
    case("nonnull-result", "Return becomes non-null", potential, "BG005", "Optional-aware syntax may become invalid", api(method.copy(returnType = text.copy(nullability = Nullability.NULLABLE))), api(method))
    case("unknown-nullability", "Nullability evidence unavailable", unknown, "BG005", "Missing optionality cannot establish compatibility", api(method), api(method.copy(returnType = text.copy(nullability = Nullability.UNKNOWN))))
    case("read-only", "Writable property becomes read-only", breaking, "BG006", "Existing assignment loses setter", api(property), api(property.copy(writable = false)))
    case("setter-added", "Read-only property becomes writable", compatible, null, "Previous reads remain valid", api(property.copy(writable = false)), api(property))
    case("required-protocol", "Required protocol member added", breaking, "BG007", "Existing conforming types need a new implementation", api(protocol), api(protocol, requirement))
    case("optional-protocol", "Optional protocol member added", compatible, "BG015", "Existing conformers need not implement optional requirement", api(protocol), api(protocol, requirement.copy(required = false)))
    case("unknown-protocol", "Protocol member required status missing", unknown, "BG007", "Cannot establish conformity obligation", api(protocol), api(protocol, requirement.copy(required = null)))
    case("initializer-removed", "Public initializer removed", breaking, "BG008", "Existing construction calls cease to resolve", api(service, initializer), api(service))
    case("class-final", "Open class becomes final", breaking, "BG009", "External subclasses cannot compile", api(service), api(service.copy(open = false)))
    case("class-open", "Final class becomes open", compatible, null, "Existing non-subclassing clients still compile", api(service.copy(open = false)), api(service))
    case("overload-added", "Additional overload", potential, "BG010", "Overload choice may change or become ambiguous", api(method), api(method, method.copy(identity = "other-overload", parameters = listOf(Parameter("id", number)))))
    case("enum-case-removed", "Remove enum case", breaking, "BG011", "Previous case references become invalid", api(enumeration, enumCase), api(enumeration))
    case("enum-case-added", "Add enum case", potential, "BG011", "Exhaustive switches may require changes", api(enumeration, enumCase), api(enumeration, enumCase, enumCase.copy(identity = "south", name = "south")))
    case("higher-minimum-ios", "Availability increases", potential, "BG012", "Consumers on previous deployment versions may fail", api(method), api(method.copy(availability = Availability("16.0", false))))
    case("unavailable", "Declaration becomes unavailable", breaking, "BG012", "Existing use is no longer available", api(method), api(method.copy(availability = Availability("15.0", true))))
    case("lower-minimum-ios", "Availability expands", compatible, null, "Old deployment targets remain supported", api(method.copy(availability = Availability("16.0", false))), api(method))
    case("module-rename", "Module name changes", breaking, "BG013", "Previous import fails", api(method), api(method).copy(module = "Renamed"))
    case("slice-removed", "Simulator slice removed", breaking, "BG014", "Candidate explicitly supports only device target", api(method), api(method).copy(target = device, availableTargets = setOf(device)))
    case("target-uncertain", "Target differs with unknown inventory", unknown, null, "Candidate may still ship baseline target", api(method), api(method).copy(target = device, availableTargets = null))
    case("new-class", "Add non-overlapping class", compatible, "BG015", "Existing declarations stay available", api(service), api(service, user))
    case("new-method", "Add non-overlapping method", compatible, "BG015", "Existing calls stay valid", api(service), api(service, method))
    case("same-declarations", "Unchanged API", compatible, null, "Equal complete known observations", api(service, method, property), api(service, method, property))
    case("reordered", "Reorder API declarations", compatible, null, "Ordering has no source semantics", api(service, method), api(method, service))
    case("formatting", "Whitespace around type punctuation", compatible, null, "Formatting does not change known type spelling", api(method.copy(returnType = ApiType("Array < String >", Nullability.NON_NULL))), api(method.copy(returnType = ApiType("Array<String>", Nullability.NON_NULL))))
    case("disjoint-ids", "Remove one method and add another", breaking, "BG001", "Removal breaks previous callers; identities cannot prove rename", api(method), api(method.copy(identity = "different", name = "find")))
    case("incomplete-removal", "Method absent from incomplete graph", unknown, "BG001", "Unknown inventory cannot certify removal", api(method), api().copy(extraction = complete.copy(completeKinds = emptySet())))
    case("unknown-inheritance", "Change observed parent class", potential, "BG004", "Different observed superclass can invalidate subtype conversions and inherited members; compiler evidence establishes affected usage", api(service.copy(inheritance = listOf("Base"))), api(service.copy(inheritance = listOf("Other"))))
    case("compiler-identity-change", "Different identity schemes after compiler change", unknown, null, "Identity scheme change makes matching unreliable", api(method), api(method).copy(extraction = complete.copy(identityScheme = "different")))
    case("dependency-type-unknown", "Dependency resolution leaves unresolved return type", unknown, "BG004", "Missing type evidence cannot prove compatibility", api(method), api(method.copy(returnType = null)))
    case("unknown-availability", "Availability unobserved", unknown, "BG012", "Missing availability cannot establish previous guarantee", api(method), api(method.copy(availability = null)))
    val graphRoot = root.resolve("fixtures/importer-probe/evidence/ios-simulator")
    val extractor = SymbolGraphExtractor()
    list += Scenario("compiler-imported-rename", "Actual compiler-imported Objective-C method rename", "real-swift-importer", breaking, "BG002",
        "Actual Swift 6.2.4 baseline type-check succeeds; candidate missing member diagnostic confirms failure",
        extractor.extract(graphRoot.resolve("baseline/graphs"), "BridgeSample", target), extractor.extract(graphRoot.resolve("candidate/graphs"), "BridgeSample", target))
    val kmp = root.resolve("fixtures/feasibility/evidence/kmp-exported-name/extraction")
    list += Scenario("kmp-exported-name", "Actual Kotlin/Native ObjCName Swift-only rename", "real-kmp-artifact", breaking, "BG002",
        "Actual Kotlin 2.3.21 frameworks and identical ABI dumps; unchanged Swift consumer passed baseline and failed candidate",
        extractor.extract(kmp.resolve("baseline/symbolgraph"), "Shared", target), extractor.extract(kmp.resolve("exported-name/symbolgraph"), "Shared", target))
    return list
}

fun main(args: Array<String>) {
    val root = Path.of(args[0]); val output = Path.of(args[1])
    val cases = scenarios(root)
    var matches = 0
    var tp = 0; var fp = 0; var fn = 0; var tn = 0
    var inconclusive = 0; var potential = 0; var abstainedBinary = 0
    val results = cases.map { scenario ->
        lateinit var report: ComparisonReport
        val elapsed = measureNanoTime { report = CompatibilityEngine.compare(scenario.old, scenario.new) }
        val correct = report.status == scenario.expected && (scenario.expectedRule == null || report.findings.any { it.ruleId == scenario.expectedRule })
        if (correct) matches++
        if (report.status == ComparisonStatus.INCONCLUSIVE) inconclusive++
        if (report.status == ComparisonStatus.POTENTIAL_BREAKING) potential++
        if (scenario.expected in setOf(ComparisonStatus.BREAKING, ComparisonStatus.COMPATIBLE)) {
            when (report.status) {
                ComparisonStatus.BREAKING -> if (scenario.expected == ComparisonStatus.BREAKING) tp++ else fp++
                ComparisonStatus.COMPATIBLE -> if (scenario.expected == ComparisonStatus.BREAKING) fn++ else tn++
                else -> abstainedBinary++
            }
        }
        println("${if (correct) "PASS" else "MISMATCH"} ${scenario.id} expected=${scenario.expected} actual=${report.status}")
        buildJsonObject {
            put("id", scenario.id); put("description", scenario.description); put("source", scenario.source)
            put("rationale", scenario.rationale); put("expected", scenario.expected.name)
            put("expectedRule", scenario.expectedRule?.let(::JsonPrimitive) ?: JsonNull)
            put("actual", report.status.name); put("matched", correct); put("elapsedNanos", elapsed)
            put("findings", JsonArray(report.findings.map { buildJsonObject { put("ruleId", it.ruleId); put("severity", it.severity.name) } }))
        }
    }
    fun ratio(num: Int, den: Int): JsonElement = if (den == 0) JsonNull else JsonPrimitive(num.toDouble() / den)
    val data = buildJsonObject {
        put("schemaVersion", 1); put("scope", "40 authored normalized API scenarios, one real Swift importer fixture, and one real KMP artifact scenario")
        put("javaVersion", System.getProperty("java.version")); put("os", System.getProperty("os.name")); put("architecture", System.getProperty("os.arch"))
        put("count", cases.size); put("matched", matches); put("inconclusive", inconclusive); put("potential", potential)
        put("inconclusiveRate", ratio(inconclusive, cases.size)); put("exactLabelAgreement", ratio(matches, cases.size))
        put("confirmedBinarySubset", buildJsonObject {
            put("truePositive", tp); put("falsePositive", fp); put("falseNegative", fn); put("trueNegative", tn)
            put("abstained", abstainedBinary); put("precision", ratio(tp,tp+fp)); put("recall",ratio(tp,tp+fn))
        })
        put("scenarios", JsonArray(results))
    }
    Files.createDirectories(output.toAbsolutePath().parent)
    Files.writeString(output, Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), data) + "\n")
    println("$matches/${cases.size} label agreements; $inconclusive inconclusive, $potential potential; report $output")
    check(matches == cases.size) { "Benchmark disagreements; inspect report" }
}
