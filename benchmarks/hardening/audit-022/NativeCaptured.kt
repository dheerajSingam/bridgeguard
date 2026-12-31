import io.bridgeguard.core.*
import io.bridgeguard.extractors.swift.SymbolGraphExtractor
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

private val target = ApiTarget("ios", "simulator", "arm64")
private fun sha(path: Path): String = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)).joinToString("") { "%02x".format(it) }
private fun counts(values: List<String>) = buildJsonObject { values.groupingBy { it }.eachCount().toSortedMap().forEach { (k,v) -> put(k,v) } }
private fun read(path: Path) = Json.parseToJsonElement(Files.readString(path)).jsonObject
private fun extract(directory: Path): ApiSnapshot {
    val ex = SymbolGraphExtractor()
    val raw = ex.extract(directory.resolve("graphs"), "Shared", target)
    return ex.corroborateLiveInventory(raw, directory.resolve("digest.json"), listOf(directory.resolve("Shared.framework/Headers/Shared.h")))
}
private fun fingerprint(dir: Path): JsonObject = buildJsonObject {
    put("headerSHA256", sha(dir.resolve("Shared.framework/Headers/Shared.h")))
    put("digesterSHA256", sha(dir.resolve("digest.json")))
    put("symbolGraphs", buildJsonObject { Files.list(dir.resolve("graphs")).use { entries -> entries.filter { it.fileName.toString().endsWith(".symbols.json") }.sorted().forEach { put(it.fileName.toString(), sha(it)) } } })
}
private fun verdict(report: ComparisonReport, includeFindings: Boolean = true): JsonObject = buildJsonObject {
    put("structuralStatus",report.status.name)
    val strict = when (report.status) { ComparisonStatus.BREAKING -> 1; ComparisonStatus.COMPATIBLE -> 0; else -> 3 }
    put("strictPolicyDecision",strict)
    put("observedPolicyDecision",if (strict==3 && report.coverageOnly) 0 else strict)
    put("sufficientEvidence",report.sufficientEvidence)
    put("coverageOnly",report.coverageOnly)
    if (includeFindings) put("findings",JsonArray(report.findings.map { f -> buildJsonObject {
        put("ruleId",f.ruleId); put("severity",f.severity.name); f.identity?.let { put("identity",it) }; put("message",f.message)
    }}))
}
fun main(args: Array<String>) {
    val jar=Path.of(args[0]); val sourceCommit=args[1]; val matrix=Path.of(args[2]); val output=Path.of(args[3]);
    val data=read(matrix.resolve("results.json")); val baseline=extract(matrix.resolve("baseline")); val cases=mutableListOf<JsonObject>()
    val snapshotDir = args.getOrNull(4)?.let { Files.createDirectories(Path.of(it)) }
    snapshotDir?.let { Files.writeString(it.resolve("baseline.json"), SnapshotJson.encode(baseline)) }
    val baseInfo=buildJsonObject {
        put("declarations",baseline.declarations.size); put("independentObservations",counts(baseline.evidence!!.declarations.map { it.state.name })); put("complete",baseline.evidence!!.complete); put("capture",fingerprint(matrix.resolve("baseline")))
    }
    fun save() {
        val root=buildJsonObject {
            put("scope","Portable replay of captured symbol graphs, digester dumps and generated headers. No compiler, digester diagnosis, binary target validation, or consumer compilation was performed during this replay. Policy decisions derive from final packaged core reports; captured Swift results are prior independent observations.")
            put("sourceCommit",sourceCommit);put("candidateJarSHA256",sha(jar));put("captureDirectory",matrix.toString())
            for (key in listOf("target","kotlinNative","xcode","swift","sdk")) data[key]?.let { put(key,it) }
            put("baseline",baseInfo);put("caseCount",cases.size)
            put("summary",buildJsonObject {
                for (mode in listOf("portable","withCapturedDiagnostics")) put(mode,buildJsonObject {
                    val reports=cases.map { it.getValue(mode).jsonObject }; put("structuralCounts",counts(reports.map { it.getValue("structuralStatus").jsonPrimitive.content }));
                    put("observedPolicyCounts",counts(reports.map { it.getValue("observedPolicyDecision").jsonPrimitive.content }));
                    put("strictPolicyCounts",counts(reports.map { it.getValue("strictPolicyDecision").jsonPrimitive.content }));
                    put("breakingUsagePasses",cases.count { it.getValue("capturedSwiftStatus").jsonPrimitive.content=="BREAKING_USAGE" && it.getValue(mode).jsonObject.getValue("observedPolicyDecision").jsonPrimitive.int==0 })
                })
            });put("cases",JsonArray(cases))
        }
        Files.writeString(output,Json { prettyPrint=true }.encodeToString(JsonObject.serializer(),root)+"\n")
    }
    for (element in data.getValue("scenarios").jsonArray) {
        val row=element.jsonObject;val id=row.getValue("id").jsonPrimitive.content;val dir=matrix.resolve(id); val candidate=extract(dir);
        snapshotDir?.let { Files.writeString(it.resolve("$id.json"), SnapshotJson.encode(candidate)) }
        val report=CompatibilityEngine.compare(baseline,candidate)
        val diagnostics=row["digesterDiagnostics"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
        val withDiagnostics=CompatibilityEngine.compare(baseline,candidate,diagnostics.map { Finding("BG017",Severity.POTENTIAL_BREAKING,null,null,null,"Captured API Digester: $it") })
        cases+=buildJsonObject {
            put("id",id);put("capturedSwiftStatus",row.getValue("status"));put("capture",fingerprint(dir));put("declarations",candidate.declarations.size);put("independentObservations",counts(candidate.evidence!!.declarations.map { it.state.name })); put("complete",candidate.evidence!!.complete)
            put("capturedDigesterDiagnostics",JsonArray(diagnostics.map(::JsonPrimitive))); put("portable",verdict(report));put("withCapturedDiagnostics",verdict(withDiagnostics,false))
        }
        save();println("$id: ${row.getValue("status")} ${report.status} observed=${cases.last().getValue("portable").jsonObject.getValue("observedPolicyDecision")} ")
    }
}
