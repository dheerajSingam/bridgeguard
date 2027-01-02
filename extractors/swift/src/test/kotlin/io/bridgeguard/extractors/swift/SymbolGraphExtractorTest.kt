package io.bridgeguard.extractors.swift

import io.bridgeguard.core.ApiTarget
import io.bridgeguard.core.ApiType
import io.bridgeguard.core.CompatibilityEngine
import io.bridgeguard.core.ComparisonStatus
import io.bridgeguard.core.Severity
import io.bridgeguard.core.DeclarationKind
import io.bridgeguard.core.EvidenceState
import io.bridgeguard.core.InventoryScope
import io.bridgeguard.core.Nullability
import io.bridgeguard.core.SnapshotJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path

fun main(args: Array<String>) {
    val root = Path.of(args.single())
    val evidence = root.resolve("fixtures/importer-probe/evidence")
    val extractor = SymbolGraphExtractor()
    val ios = ApiTarget("ios", "simulator", "arm64")
    val mac = ApiTarget("macos", null, "arm64")
    val iosBaseline = evidence.resolve("ios-simulator/baseline/graphs")
    val iosCandidate = evidence.resolve("ios-simulator/candidate/graphs")
    val baseline = extractor.extract(iosBaseline, "BridgeSample", ios)
    val candidate = extractor.extract(iosCandidate, "BridgeSample", ios)
    check(baseline.declarations.size == 5 && candidate.declarations.size == 5)
    check(baseline.extraction.completeKinds.isEmpty())
    check(baseline.extraction.identityScheme == "swift-symbol-graph-precise")
    val service = baseline.declarations.single { it.kind == DeclarationKind.CLASS }
    check(service.name == "UserService" && service.open == true)
    check(service.inheritance == listOf("c:objc(cs)NSObject"))
    check(service.conformances?.contains("s:SQ") == true)
    val method = baseline.declarations.single { it.kind == DeclarationKind.METHOD }
    val renamed = candidate.declarations.single { it.kind == DeclarationKind.METHOD }
    check(method.owner == service.identity && method.identity == renamed.identity)
    check(method.name == "lookup" && renamed.name == "find")
    check(method.selector == "lookupId:" && renamed.selector == "lookupId:")
    val report = CompatibilityEngine.compare(baseline, candidate)
    check(report.status == ComparisonStatus.BREAKING)
    val finding = report.findings.single()
    check(finding.ruleId == "BG002" && finding.severity == Severity.BREAKING && finding.identity == method.identity)
    check(CompatibilityEngine.compare(baseline, baseline).status == ComparisonStatus.INCONCLUSIVE)
    check(method.parameters?.single()?.label == "id")
    check(method.parameters?.single()?.type == ApiType("String", Nullability.NON_NULL))
    check(method.returnType == ApiType("String", Nullability.NON_NULL))
    val properties = baseline.declarations.filter { it.kind == DeclarationKind.PROPERTY }.associateBy { it.name }
    check(properties.getValue("name").writable == false)
    check(properties.getValue("name").propertyType == ApiType("String", Nullability.NON_NULL))
    check(properties.getValue("nickname").writable == true)
    check(properties.getValue("nickname").propertyType == ApiType("String", Nullability.NULLABLE))
    val initializer = baseline.declarations.single { it.kind == DeclarationKind.INITIALIZER }
    check(initializer.parameters == emptyList<Any>() && initializer.selector == "init")
    check(initializer.returnType == null && initializer.availability == null)
    check(SnapshotJson.decode(SnapshotJson.encode(baseline)) == baseline)
    val kmp = root.resolve("fixtures/feasibility/evidence/kmp-exported-name/extraction")
    val kmpBaseline = extractor.extract(kmp.resolve("baseline/symbolgraph"), "Shared", ios)
    val kmpCandidate = extractor.extract(kmp.resolve("exported-name/symbolgraph"), "Shared", ios)
    check(kmpBaseline.declarations.size == 83 && kmpCandidate.declarations.size == 83)
    val realFinding = CompatibilityEngine.compare(kmpBaseline, kmpCandidate).findings.single()
    check(realFinding.ruleId == "BG002" && realFinding.severity == Severity.BREAKING)
    check(realFinding.before?.name == "getUser" && realFinding.after?.name == "lookupUser")
    check(realFinding.identity == "c:objc(cs)SharedUserService(im)getUserId:")
    val declarations = kmpBaseline.declarations.associateBy { it.identity }
    check(declarations.getValue("c:objc(cs)SharedUser(py)displayName").propertyType?.nullability == Nullability.NULLABLE)
    check(declarations.getValue("c:objc(cs)SharedUser(py)displayName").writable == true)
    check(declarations.getValue("c:objc(cs)SharedUserService(im)optionalUserId:").returnType?.nullability == Nullability.NULLABLE)
    check(declarations.getValue("c:objc(pl)SharedUserRepository(im)findId:").required == true)
    check(declarations.getValue("c:objc(cs)SharedRegion").kind == DeclarationKind.CLASS)
    check(kmpBaseline.declarations.count { it.owner == "c:objc(cs)SharedUserService" && it.name == "describe" } == 2)
    check(declarations.getValue("c:objc(cs)SharedKotlinEnum(im)isEqual:").parameters?.single()?.label == "_")
    check(declarations.getValue("c:objc(cs)SharedUserService(im)describeNumber:").parameters?.single()?.type == ApiType("Int32", Nullability.NON_NULL))
    println("PASS real Kotlin/Native 2.3.21 symbol graphs, 83 supported symbols and exact BG002 rename")
    val additional = root.resolve("fixtures/feasibility/evidence/kmp-additional-variants/extraction")
    val additionalBaseline = extractor.extract(additional.resolve("baseline/symbolgraph"), "Shared", ios)
    fun comparison(variant: String) = CompatibilityEngine.compare(additionalBaseline,
        extractor.extract(additional.resolve("$variant/symbolgraph"), "Shared", ios))
    val labelReport = comparison("argument-label")
    check(labelReport.status == ComparisonStatus.INCONCLUSIVE)
    check(labelReport.findings.any { it.ruleId == "BG001" && it.severity == Severity.UNKNOWN })
    check(labelReport.findings.none { it.ruleId == "BG002" || it.ruleId == "BG003" }) // selector identity changed
    val hiddenReport = comparison("hidden-export")
    check(hiddenReport.status == ComparisonStatus.INCONCLUSIVE)
    check(hiddenReport.findings.single().identity == "c:objc(cs)SharedUserService(im)visibleFeature")
    check(hiddenReport.findings.single().severity == Severity.UNKNOWN)
    val nullableReport = comparison("nullability")
    check(nullableReport.status == ComparisonStatus.BREAKING)
    check(nullableReport.findings.single().ruleId == "BG005")
    val collisionReport = comparison("name-collision")
    check(collisionReport.status == ComparisonStatus.POTENTIAL_BREAKING)
    check(collisionReport.findings.any { it.ruleId == "BG004" && it.severity == Severity.POTENTIAL_BREAKING })
    check(collisionReport.findings.none { it.ruleId == "BG002" && it.severity == Severity.BREAKING })
    println("PASS real KMP argument label, hidden export, nullable return, and compiler name collision classifications")
    val suspendGraphs = root.resolve("benchmarks/real-world/evidence/suspend-projection")
    val suspendBaseline = extractor.extract(suspendGraphs.resolve("baseline"), "Shared", ios)
    val suspendCandidate = extractor.extract(suspendGraphs.resolve("candidate"), "Shared", ios)
    val selectorId = "c:objc(cs)SharedTransaction(im)commitCommand:completionHandler:"
    val asyncId = "$selectorId#swift-projection:async"
    val callback = suspendBaseline.declarations.single { it.identity == selectorId }
    val async = suspendBaseline.declarations.single { it.identity == asyncId }
    check(callback.owner == "c:objc(cs)SharedTransaction" && async.owner == callback.owner)
    check(callback.selector == "commitCommand:completionHandler:" && async.selector == callback.selector)
    check(callback.parameters?.map { it.label } == listOf("command", "completionHandler"))
    check(async.parameters?.map { it.label } == listOf("command"))
    check(async.returnType == ApiType("String", Nullability.NON_NULL))
    check(suspendCandidate.declarations.single { it.name == "commit" }.identity == "c:objc(cs)SharedTransaction(im)commitCommand:")
    val suspendReport = CompatibilityEngine.compare(suspendBaseline, suspendCandidate)
    check(suspendReport.findings.any { it.identity == selectorId && it.ruleId == "BG001" })
    check(suspendReport.findings.any { it.identity == asyncId && it.ruleId == "BG001" })
    check(SnapshotJson.decode(SnapshotJson.encode(suspendBaseline)) == suspendBaseline)
    println("PASS real Swift async and completion projections sharing an Objective-C precise identity")
    val macBaseline = extractor.extract(evidence.resolve("macos-clt/baseline/graphs"), "BridgeSample", mac)
    val macCandidate = extractor.extract(evidence.resolve("macos-clt/candidate/graphs"), "BridgeSample", mac)
    check(macBaseline.declarations.size == 5 && macCandidate.declarations.size == 5)
    check(macBaseline.declarations.single { it.kind == DeclarationKind.METHOD }.identity == method.identity)
    check(macCandidate.declarations.single { it.kind == DeclarationKind.METHOD }.name == "find")
    println("PASS real iOS and macOS Swift symbol graphs, stable rename identity, typed signatures and properties, deterministic serialization")

    val source = iosBaseline.resolve("BridgeSample.symbols.json")
    val original = Json.parseToJsonElement(Files.readString(source)).jsonObject
    val temp = Files.createTempDirectory("bridgeguard-graph-tests")
    try {
        // Reuse genuine Kotlin/Native compiler outputs. Remap captured absolute header locations
        // to the checked-in public header so the test can run from any checkout.
        val header = kmp.resolve("baseline/Shared.h").toRealPath()
        val capturedDigester = Json.parseToJsonElement(Files.readString(kmp.resolve("baseline/digester.json"))).toString()
        val remapped = Regex("[^\"\n]+/Shared\\.framework/Headers/Shared\\.h(?=:[0-9]+:[0-9]+\")")
            .replace(capturedDigester) { header.toString() }
        val digestFile = temp.resolve("digester.json").also { Files.writeString(it, remapped) }
        val corroborated = extractor.corroborateLiveInventory(kmpBaseline, digestFile, listOf(header))
        val userServiceScope = InventoryScope(DeclarationKind.METHOD, "c:objc(cs)SharedUserService")
        check(corroborated.extraction.completeKinds.isEmpty())
        check(InventoryScope(DeclarationKind.CLASS, null) in corroborated.extraction.completeScopes)
        check(InventoryScope(DeclarationKind.PROTOCOL, null) in corroborated.extraction.completeScopes)
        check(userServiceScope in corroborated.extraction.completeScopes) { "Corroborated scopes: ${corroborated.extraction.completeScopes}; ${corroborated.extraction.limitations}" }
        check(InventoryScope(DeclarationKind.INITIALIZER, "c:objc(cs)SharedBoolean") !in corroborated.extraction.completeScopes)
        check(InventoryScope(DeclarationKind.METHOD, "c:objc(cs)UnobservedType") !in corroborated.extraction.completeScopes)
        check(corroborated.extraction.toolchain["digesterFormat"] == "8")
        val independent = checkNotNull(corroborated.evidence)
        check(independent.complete)
        val getUserEvidence = independent.declarations.single { it.identity == "c:objc(cs)SharedUserService(im)getUserId:" }
        check(getUserEvidence.state == EvidenceState.CONFIRMED)
        check(getUserEvidence.sources == setOf("swift-symbolgraph-extract", "swift-api-digester", "objc-header"))
        check(getUserEvidence.signature?.contains("Swift.String") == true)
        check(getUserEvidence.signature?.contains("swift_name") == true)
        check(!checkNotNull(independent.digesterDump).contains("tool_arguments"))
        check(!checkNotNull(independent.digesterDump).contains(header.toString()))
        check(SnapshotJson.decode(SnapshotJson.encode(corroborated)) == corroborated)
        // Preserve compiler evidence from a header reached through a quoted relative import.
        // The actual captured declaration and digester locations remain the same, but the
        // umbrella header now imports a nested file instead of containing the declarations.
        val importedDirectory = Files.createDirectory(temp.resolve("nested"))
        val importedHeader = importedDirectory.resolve("Shared.h")
        Files.copy(header, importedHeader)
        val umbrella = temp.resolve("Umbrella.h")
        Files.writeString(umbrella, "#import \"nested/Shared.h\"\n")
        val importedDigest = temp.resolve("imported-digester.json").also {
            Files.writeString(it, remapped.replace(header.toString(), importedHeader.toString()))
        }
        val importedSnapshot = extractor.corroborateLiveInventory(kmpBaseline, importedDigest, listOf(umbrella), temp)
        check(importedSnapshot.evidence?.declarations?.single { it.identity == getUserEvidence.identity }?.sources == getUserEvidence.sources)
        Files.delete(importedHeader)
        val missingImport = extractor.corroborateLiveInventory(kmpBaseline, importedDigest, listOf(umbrella), temp)
        check(missingImport.evidence?.complete == false && missingImport.extraction.completeScopes.isEmpty())
        check(missingImport.evidence?.limitations?.any { "Cannot inspect quoted header import" in it } == true)
        println("PASS quoted relative imports participate in declaration evidence; missing imports remain unresolved")

        // Exercise a missing graph declaration with a leading underscore in its parameter label,
        // rather than the method name. Start from real compiler type nodes; the changed label is authored.
        val hiddenLabelId = "c:objc(cs)SharedUserService(im)getUserId:"
        fun hiddenLabel(node: JsonObject): JsonObject {
            val renamed = if (node["usr"]?.jsonPrimitive?.content == hiddenLabelId)
                node.replacing("printedName", JsonPrimitive("getUser(_id:)")) else node
            return if (renamed["kind"]?.jsonPrimitive?.content == "TypeDecl" || renamed["kind"]?.jsonPrimitive?.content == "Root") {
                renamed["children"]?.jsonArray?.let { children ->
                    renamed.replacing("children", JsonArray(children.map { hiddenLabel(it.jsonObject) }))
                } ?: renamed
            } else renamed
        }
        val labelDump = Json.parseToJsonElement(remapped).jsonObject
        val alteredDigest = temp.resolve("hidden-label.json").also { path ->
            Files.writeString(path, labelDump.replacing("ABIRoot", hiddenLabel(labelDump.getValue("ABIRoot").jsonObject)).toString())
        }
        val alteredGraph = kmpBaseline.copy(declarations = kmpBaseline.declarations.filterNot { it.identity == hiddenLabelId })
        val labelObservation = extractor.corroborateLiveInventory(alteredGraph, alteredDigest, listOf(header))
        val recovered = labelObservation.declarations.single { it.identity == hiddenLabelId }
        check(recovered.parameters?.single()?.label == "_id")
        check(recovered.parameters?.single()?.type == ApiType("String", Nullability.NON_NULL))
        check(recovered.returnType == ApiType("Shared.User", Nullability.NON_NULL))
        check(labelObservation.evidence?.declarations?.single { it.identity == hiddenLabelId }?.state == EvidenceState.CONFLICTING)
        val labelHeader = temp.resolve("SharedLabel.h")
        Files.writeString(labelHeader, Files.readString(header).replace("swift_name(\"getUser(id:)\")", "swift_name(\"getUser(_id:)\")"))
        Files.writeString(alteredDigest, Files.readString(alteredDigest).replace(header.toString(), labelHeader.toString()))
        val matchingLabel = extractor.corroborateLiveInventory(alteredGraph, alteredDigest, listOf(labelHeader))
        check(matchingLabel.evidence?.declarations?.single { it.identity == hiddenLabelId }?.state == EvidenceState.CONFIRMED)

        // Some dependency-facing methods are omitted by Digester even though the graph
        // contains a typed signature and the generated header preserves the exact callable.
        fun withoutCallable(node: JsonObject): JsonObject {
            if (node["kind"]?.jsonPrimitive?.content !in setOf("TypeDecl", "Root")) return node
            val children = node["children"]?.jsonArray ?: return node
            return node.replacing("children", JsonArray(children.map { it.jsonObject }
                .filterNot { it["usr"]?.jsonPrimitive?.content == hiddenLabelId }
                .map(::withoutCallable)))
        }
        val omittedDigest = temp.resolve("omitted-callable.json").also { path ->
            Files.writeString(path, labelDump.replacing("ABIRoot", withoutCallable(labelDump.getValue("ABIRoot").jsonObject)).toString())
        }
        val graphAndHeader = extractor.corroborateLiveInventory(kmpBaseline, omittedDigest, listOf(header))
        val fallback = graphAndHeader.evidence!!.declarations.single { it.identity == hiddenLabelId }
        check(fallback.state == EvidenceState.PARTIAL && fallback.signatureComplete)
        check(fallback.sources == setOf("swift-symbolgraph-extract", "objc-header"))
        check(fallback.signature!!.contains("getUserId:"))
        check(userServiceScope !in graphAndHeader.extraction.completeScopes)
        val wrongSelector = temp.resolve("WrongSelector.h")
        Files.writeString(wrongSelector, Files.readString(header).replace("getUserId:", "differentId:"))
        val conflictingGraphAndHeader = extractor.corroborateLiveInventory(kmpBaseline, omittedDigest, listOf(wrongSelector))
        check(!conflictingGraphAndHeader.evidence!!.declarations.single { it.identity == hiddenLabelId }.signatureComplete)
        check(!CompatibilityEngine.compare(graphAndHeader, conflictingGraphAndHeader).coverageOnly)
        val wrongMethodKind = temp.resolve("WrongMethodKind.h")
        Files.writeString(wrongMethodKind, Files.readString(header).lineSequence().joinToString("\n") { line ->
            if ("getUserId:" in line) line.replaceFirst("- (", "+ (") else line
        })
        val conflictingMethodKind = extractor.corroborateLiveInventory(kmpBaseline, omittedDigest, listOf(wrongMethodKind))
        check(!conflictingMethodKind.evidence!!.declarations.single { it.identity == hiddenLabelId }.signatureComplete)
        val removedHeader = temp.resolve("RemovedCallable.h")
        Files.writeString(removedHeader, Files.readString(header).lineSequence().filterNot { "getUserId:" in it }.joinToString("\n"))
        val removedFallback = extractor.corroborateLiveInventory(alteredGraph, omittedDigest, listOf(removedHeader))
        val removalReport = CompatibilityEngine.compare(graphAndHeader, removedFallback)
        check(removalReport.status != ComparisonStatus.COMPATIBLE && !removalReport.coverageOnly)
        check(removalReport.findings.any { it.identity == hiddenLabelId && it.severity in setOf(Severity.BREAKING, Severity.UNKNOWN) })

        // A refined declaration may be omitted by both Swift outputs. Its generated header is
        // retained even when the digester cannot run. Type/attribute changes alter the evidence.
        val refinedHeader = temp.resolve("Refined.h")
        fun refined(type: String): io.bridgeguard.core.DeclarationEvidence {
            Files.writeString(refinedHeader, """@interface SharedUserService : NSObject
- ($type)refinedId:(NSString *)identifier __attribute__((swift_private));
@end
""")
            val snapshot = extractor.corroborateLiveInventory(kmpBaseline, null, listOf(refinedHeader))
            check(snapshot.evidence?.complete == false)
            return checkNotNull(snapshot.evidence).declarations.single { it.detail?.startsWith("Refined Swift declaration") == true }
        }
        val refinedString = refined("NSString *")
        val refinedInteger = refined("int32_t")
        check(refinedString.state == EvidenceState.PARTIAL && refinedString.signature?.contains("refinedId:") == true)
        check(refinedString.identity != refinedInteger.identity && refinedString.signature != refinedInteger.signature)
        println("PASS retained typed digester evidence, underscore argument labels, canonical saved dumps and refined header-only signatures")

        val incompleteGraph = kmpBaseline.copy(declarations = kmpBaseline.declarations.filterNot { it.identity == "c:objc(cs)SharedUserService(im)visibleFeature" })
        val incomplete = extractor.corroborateLiveInventory(incompleteGraph, digestFile, listOf(header))
        check(userServiceScope !in incomplete.extraction.completeScopes)
        check(InventoryScope(DeclarationKind.CLASS, null) in incomplete.extraction.completeScopes)
        val malformedDigest = temp.resolve("malformed-digester.json").also { Files.writeString(it, "{}") }
        check(extractor.corroborateLiveInventory(kmpBaseline, malformedDigest, listOf(header)).extraction.completeScopes.isEmpty())
        val emptyDigest = temp.resolve("empty-digester.json").also { Files.writeString(it, """{"ABIRoot":{"json_format_version":8,"children":[]}}""") }
        check(extractor.corroborateLiveInventory(kmpBaseline, emptyDigest, listOf(header)).extraction.completeScopes.isEmpty())
        check(extractor.corroborateLiveInventory(kmpBaseline, digestFile, listOf(source)).extraction.completeScopes.isEmpty())
        println("PASS captured Kotlin/Native digester corroboration; missing method and malformed digest retain incomplete coverage")
        val mixedCapture = evidence.resolve("mixed-inventory")
        val mixedHeader = mixedCapture.resolve("Shared.h").toRealPath()
        val mixedRaw = extractor.extract(mixedCapture, "Shared", ios)
        val mixedDigest = temp.resolve("mixed-digester.json").also { path ->
            Files.writeString(path, Files.readString(mixedCapture.resolve("digester.json"))
                .replace("CAPTURED/Shared.framework/Headers/Shared.h", mixedHeader.toString()))
        }
        val mixed = extractor.corroborateLiveInventory(mixedRaw, mixedDigest, listOf(mixedHeader))
        val serviceId = "c:objc(cs)SharedService"
        val methodScope = InventoryScope(DeclarationKind.METHOD, serviceId)
        check(methodScope in mixed.extraction.completeScopes)
        check(mixed.extraction.completeKinds.isEmpty()) // Live coverage is deliberately scoped.
        check(mixed.declarations.single { it.identity == "c:objc(cs)SharedFirstEntry" }.name == "First.Entry")
        check(mixed.declarations.single { it.identity == "c:objc(cs)SharedSecondEntry" }.name == "Second.Entry")
        check(mixed.declarations.single { it.identity == "c:objc(cs)SharedServiceCompanion" }.name == "Service.Companion")
        check(mixed.declarations.single { it.identity == "c:objc(cs)SharedStateReady" }.name == "State.Ready")
        val fetch = "$serviceId(im)fetchId:completionHandler:"
        check(mixed.declarations.single { it.identity == fetch }.isAsync == false)
        check(mixed.declarations.single { it.identity == "$fetch#swift-projection:async" }.isAsync == true)
        check(mixed.declarations.single { it.identity == "$fetch#swift-projection:async" }.isThrowing == true)
        check(mixed.declarations.single { it.identity == "$serviceId(im)throwsMeAndReturnError:" }.isThrowing == true)
        val hidden = mixed.declarations.filter { it.name == "_hiddenLooking" }
        check(hidden.size == 2 && hidden.map { it.identity }.distinct().size == 2)
        check(hidden.map { it.parameters?.map { parameter -> parameter.label } }.toSet() == setOf(listOf("id"), listOf("id", "completionHandler")))
        check(mixed.declarations.single { it.name == "_internalSpelling" }.identity == "$serviceId(im)_internalSpelling")
        // An unrelated omission from one owner does not invalidate a different owner's matching inventory.
        val incompleteMixed = extractor.corroborateLiveInventory(mixedRaw.copy(declarations = mixedRaw.declarations.filterNot {
            it.identity == "c:objc(cs)SharedFirstEntry(im)detail"
        }), mixedDigest, listOf(mixedHeader))
        check(InventoryScope(DeclarationKind.METHOD, "c:objc(cs)SharedFirstEntry") !in incompleteMixed.extraction.completeScopes)
        check(InventoryScope(DeclarationKind.METHOD, "c:objc(cs)SharedSecondEntry") in incompleteMixed.extraction.completeScopes)
        check(methodScope in incompleteMixed.extraction.completeScopes)
        // Missing visible projections cannot be recovered by the underscore-specific supplemental path.
        // Kotlin's zero-argument suspend export uses the Objective-C selector suffix
        // WithCompletionHandler: (uppercase C). Its async Swift projection legitimately
        // removes the completion-handler label. Reconcile both projections independently.
        val zeroArgFetch = "$serviceId(im)fetchWithCompletionHandler:"
        val zeroHeader = temp.resolve("ZeroArgument.h")
        Files.writeString(zeroHeader, Files.readString(mixedHeader)
            .replace("fetchId:(NSString *)id completionHandler:", "fetchWithCompletionHandler:")
            .replace("fetch(id:completionHandler:)", "fetch(completionHandler:)"))
        val zeroDigest = temp.resolve("zero-argument.json")
        Files.writeString(zeroDigest, Files.readString(mixedDigest)
            .replace(mixedHeader.toString(), zeroHeader.toString())
            .replace(fetch, zeroArgFetch)
            .replace("fetch(id:completionHandler:)", "fetch(completionHandler:)")
            .replace("fetch(id:)", "fetch()"))
        val zeroGraph = mixedRaw.copy(declarations = mixedRaw.declarations.map { declaration ->
            if (declaration.identity == fetch || declaration.identity == "$fetch#swift-projection:async") {
                declaration.copy(identity = declaration.identity.replace(fetch, zeroArgFetch),
                    selector = "fetchWithCompletionHandler:", parameters = declaration.parameters?.drop(1))
            } else declaration
        })
        val zeroArgument = extractor.corroborateLiveInventory(zeroGraph, zeroDigest, listOf(zeroHeader))
        check(methodScope in zeroArgument.extraction.completeScopes)
        val zeroObservations = checkNotNull(zeroArgument.evidence).declarations.filter {
            it.identity == zeroArgFetch || it.identity == "$zeroArgFetch#swift-projection:async"
        }
        check(zeroObservations.size == 2 && zeroObservations.none { it.state == EvidenceState.CONFLICTING })
        check(zeroArgument.declarations.single { it.identity == "$zeroArgFetch#swift-projection:async" }.parameters == emptyList<Any>())
        val missingProjection = extractor.corroborateLiveInventory(mixedRaw.copy(declarations = mixedRaw.declarations.filterNot {
            it.identity == "$fetch#swift-projection:async"
        }), mixedDigest, listOf(mixedHeader))
        check(methodScope !in missingProjection.extraction.completeScopes)
        val digestWithoutUnderscore = temp.resolve("removed-underscore.json").also { path ->
            val inventoryRoot = Json.parseToJsonElement(Files.readString(mixedDigest)).jsonObject
            val abiRoot = inventoryRoot.getValue("ABIRoot").jsonObject
            val inventoryChildren = abiRoot.getValue("children").jsonArray.map { item ->
                val type = item.jsonObject
                if (type["usr"]?.jsonPrimitive?.content == serviceId) {
                    type.replacing("children", JsonArray(type.getValue("children").jsonArray.filterNot { child ->
                        child.jsonObject["usr"]?.jsonPrimitive?.content == "$serviceId(im)_internalSpelling"
                    }))
                } else type
            }
            Files.writeString(path, inventoryRoot.replacing("ABIRoot", abiRoot.replacing("children", JsonArray(inventoryChildren))).toString())
        }
        val removedUnderscore = extractor.corroborateLiveInventory(mixedRaw, digestWithoutUnderscore, listOf(mixedHeader))
        // The digest was edited but the generated header still declares this method. Preserve
        // the conflicting header evidence, and do not claim complete method inventory coverage.
        check(methodScope !in removedUnderscore.extraction.completeScopes)
        check(removedUnderscore.evidence?.declarations?.any { it.signature?.contains("_internalSpelling") == true } == true)
        check(CompatibilityEngine.compare(mixed, removedUnderscore).status != ComparisonStatus.COMPATIBLE)
        check(SnapshotJson.decode(SnapshotJson.encode(mixed)) == mixed)
        println("PASS captured mixed K/N inventory: qualified nested identities, scoped coverage, suspend projections, public underscore observations and callable effects")
        fun write(name: String, graph: JsonObject) = temp.resolve(name).also { Files.writeString(it, graph.toString()) }
        val reordered = original.replacing("symbols", JsonArray(original.getValue("symbols").jsonArray.reversed()))
            .replacing("relationships", JsonArray(original.getValue("relationships").jsonArray.reversed()))
        val reorderedFile = write("reordered.symbols.json", reordered)
        check(SnapshotJson.encode(extractor.extractFiles(listOf(reorderedFile), "BridgeSample", ios)) == SnapshotJson.encode(baseline))
        check(extractor.extractFiles(listOf(source, reorderedFile), "BridgeSample", ios) == baseline)
        expectError("Conflicting declarations") { extractor.extractFiles(listOf(source, iosCandidate.resolve("BridgeSample.symbols.json")), "BridgeSample", ios) }
        expectError("Expected module") { extractor.extract(iosBaseline, "WrongModule", ios) }
        expectError("Expected target") { extractor.extract(iosBaseline, "BridgeSample", mac) }
        expectError("No .symbols.json") { extractor.extractFiles(emptyList(), "BridgeSample", ios) }
        val empty = write("empty.symbols.json", original.replacing("symbols", JsonArray(emptyList())))
        expectError("No supported public symbols") { extractor.extractFiles(listOf(empty), "BridgeSample", ios) }
        val metadata = original.getValue("metadata").jsonObject
        val invalidFormat = write("format.symbols.json", original.replacing("metadata", metadata.replacing("formatVersion", JsonObject(mapOf("major" to JsonPrimitive(1), "minor" to JsonPrimitive(0), "patch" to JsonPrimitive(0))))))
        expectError("Unsupported symbol graph format") { extractor.extractFiles(listOf(invalidFormat), "BridgeSample", ios) }
        val malformedFile = temp.resolve("malformed.symbols.json")
        Files.writeString(malformedFile, "{broken")
        expectError("Invalid symbol graph") { extractor.extractFiles(listOf(malformedFile), "BridgeSample", ios) }
        val symbols = original.getValue("symbols").jsonArray
        val unknownProperty = symbols.map { item ->
            val symbol = item.jsonObject
            if (symbol.getValue("names").jsonObject.getValue("title").jsonPrimitive.content == "nickname") {
                JsonObject(symbol - "declarationFragments")
            } else symbol
        }
        val unknown = write("unknown.symbols.json", original.replacing("symbols", JsonArray(unknownProperty)))
        val unknownSnapshot = extractor.extractFiles(listOf(unknown), "BridgeSample", ios)
        val suspendFile = suspendGraphs.resolve("baseline/Shared.symbols.json")
        val suspendGraph = Json.parseToJsonElement(Files.readString(suspendFile)).jsonObject
        val suspendSymbols = suspendGraph.getValue("symbols").jsonArray
        val asyncOnly = suspendSymbols.filterNot { item ->
            val symbol = item.jsonObject
            symbol.getValue("identifier").jsonObject.getValue("precise").jsonPrimitive.content == selectorId &&
                symbol.getValue("pathComponents").jsonArray.last().jsonPrimitive.content == "commit(command:completionHandler:)"
        }
        val asyncOnlyFile = write("async-only.symbols.json", suspendGraph.replacing("symbols", JsonArray(asyncOnly)))
        val asyncOnlySnapshot = extractor.extractFiles(listOf(asyncOnlyFile), "Shared", ios)
        check(asyncOnlySnapshot.declarations.single { it.identity == asyncId } == async)
        check(asyncOnlySnapshot.declarations.none { it.identity == selectorId })
        // A keyword inside a nested closure type is not the callable's own async modifier.
        val nestedSymbols = suspendSymbols.map { item ->
            val symbol = item.jsonObject
            if (symbol.getValue("identifier").jsonObject.getValue("precise").jsonPrimitive.content == selectorId &&
                symbol.getValue("pathComponents").jsonArray.last().jsonPrimitive.content == "commit(command:completionHandler:)") {
                val originalFragments = symbol.getValue("declarationFragments").jsonArray
                val closureArrow = originalFragments.indexOfFirst { it.jsonObject["spelling"]?.jsonPrimitive?.content == ")?) -> " }
                check(closureArrow >= 0)
                val prefix = JsonObject(mapOf("kind" to JsonPrimitive("text"), "spelling" to JsonPrimitive(")?) ")))
                val keyword = JsonObject(mapOf("kind" to JsonPrimitive("keyword"), "spelling" to JsonPrimitive("async")))
                val arrow = JsonObject(mapOf("kind" to JsonPrimitive("text"), "spelling" to JsonPrimitive(" -> ")))
                symbol.replacing("declarationFragments", JsonArray(originalFragments.take(closureArrow) +
                    listOf(prefix, keyword, arrow) + originalFragments.drop(closureArrow + 1)))
            } else item
        }
        val nestedFile = write("nested-async.symbols.json", suspendGraph.replacing("symbols", JsonArray(nestedSymbols)))
        val nestedSnapshot = extractor.extractFiles(listOf(nestedFile), "Shared", ios)
        check(nestedSnapshot.declarations.single { it.identity == selectorId } == callback)
        check(nestedSnapshot.declarations.single { it.identity == asyncId } == async)

        val unknownNickname = unknownSnapshot.declarations.single { it.name == "nickname" }
        check(unknownNickname.writable == null && unknownNickname.propertyType == null)
        println("PASS ordering, duplicate reconciliation and conflicts, validation of format/module/target/empty/malformed graphs, unknown property metadata")
    } finally {
        temp.toFile().deleteRecursively()
    }
}

private fun JsonObject.replacing(key: String, value: kotlinx.serialization.json.JsonElement): JsonObject = JsonObject(this + (key to value))
private fun expectError(message: String, action: () -> Unit) {
    val error = runCatching(action).exceptionOrNull()
    check(error is SymbolGraphException && error.message.orEmpty().contains(message)) { "Expected '$message', got $error" }
}
