import io.bridgeguard.core.*
import io.bridgeguard.extractors.swift.*
import kotlinx.serialization.json.*
import java.nio.file.*

fun main(args:Array<String>) {
 val previous=Path.of(args[0]);val dest=Path.of(args[1]);val extractor=SymbolGraphExtractor()
 val priorResults=Json.parseToJsonElement(Files.readString(previous.resolve("results.json"))).jsonObject.getValue("cases").jsonArray.associate { it.jsonObject.getValue("id").jsonPrimitive.content to it.jsonObject }
 val rows=mutableListOf<JsonObject>()
 fun verdict(report:ComparisonReport,strict:Boolean) = when (report.status) {
  ComparisonStatus.BREAKING -> 1
  ComparisonStatus.COMPATIBLE -> 0
  ComparisonStatus.INCONCLUSIVE -> if (!strict && report.coverageOnly) 0 else 3
  ComparisonStatus.POTENTIAL_BREAKING -> 3
 }
 fun summarize(report:ComparisonReport):JsonObject=buildJsonObject {
  put("structuralStatus",report.status.name);put("sufficientEvidence",report.sufficientEvidence);put("observedPolicyExit",verdict(report,false));put("strictPolicyExit",verdict(report,true));put("coverageOnly",report.coverageOnly)
  put("counts",buildJsonObject { report.findings.groupingBy { it.severity.name }.eachCount().toSortedMap().forEach { (name,count)->put(name,count) } })
  put("findings",JsonArray(report.findings.map { f -> buildJsonObject {
   put("id",f.ruleId);put("severity",f.severity.name);f.identity?.let { put("identity",it) };put("message",f.message)
  } }))
  put("warnings",JsonArray(report.coverageWarnings.map(::JsonPrimitive)))
 }
 for(path in Files.list(previous).use { it.sorted().toList() }) {
  val report=path.resolve("upgrade.json");if(!Files.isRegularFile(report))continue
  val parsed=Json.parseToJsonElement(Files.readString(report)).jsonObject;val id=path.fileName.toString();val caseDest=dest.resolve(id);Files.createDirectories(caseDest)
  val snapshots=mutableMapOf<String,ApiSnapshot>()
  for(side in listOf("baseline","candidate")) {
   val legacy=SnapshotJson.decode(parsed.getValue(side).toString())
   val original=legacy.declarations.filterNot { d ->
    val hidden=d.name.startsWith('_') || "#swift-projection:digester:" in d.identity
    hidden && d.returnType==null && d.propertyType==null && d.writable==null && d.required==null && d.open==null && d.availability==null && d.selector==null && d.genericParameters==null && d.inheritance==null && d.conformances==null && d.isThrowing==null && d.isAsync==null && d.parameters.orEmpty().all { it.type==null }
   }
   val header=path.resolve("$side/build/bin/iosSimulatorArm64/releaseFramework/ExternalProbe.framework/Headers/ExternalProbe.h")
   val dump=path.resolve("$side-digest.json")
   val metadata=legacy.extraction.copy(completeScopes=emptySet(),completeKinds=emptySet(),toolchain=legacy.extraction.toolchain + mapOf("artifactObservation" to "archived-normalized-importer"), limitations=legacy.extraction.limitations.filterNot { it.contains("source signatures are incomplete") || it.contains("corroborates direct Objective-C") })
   val input=legacy.copy(schemaVersion=SNAPSHOT_SCHEMA_VERSION, declarations=original, extraction=metadata, availableTargets=null)
   val final=extractor.corroborateLiveInventory(input,dump,listOf(header));snapshots[side]=final
   Files.writeString(caseDest.resolve("$side.json"),SnapshotJson.encode(final))
   println("$id $side placeholders=${legacy.declarations.size-original.size} evidence=${final.evidence?.complete} states=${final.evidence?.declarations?.groupingBy {it.state}?.eachCount()} decls=${final.declarations.size} scopes=${final.extraction.completeScopes.size}")
  }
  val prior=priorResults.getValue(id);val digester=prior.getValue("digester").jsonObject
  val diagnostics=digester["diagnostics"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
  val findings=diagnostics.map { Finding("BG017",Severity.POTENTIAL_BREAKING,null,null,null,"Archived Apple API Digester: $it",listOf("Prior independently captured Apple diagnostic")) }
  val clean=digester["observation"]?.jsonPrimitive?.content=="OBSERVED" && diagnostics.isEmpty()
  val old=snapshots.getValue("baseline");val candidate=snapshots.getValue("candidate")
  val unchanged=CompatibilityEngine.compare(old,old)
  val upgrade=CompatibilityEngine.compare(old,candidate,findings,clean)
  val row=buildJsonObject {
   put("id",id);put("priorDigester",digester);put("priorDirectSwift",prior.getValue("independentSwift"));prior["extendedUsage"]?.let { put("priorExtendedSwift",it) }
   put("unchanged",summarize(unchanged));put("upgrade",summarize(upgrade));put("baselineEvidenceStates",buildJsonObject { old.evidence?.declarations?.groupingBy {it.state.name}?.eachCount()?.forEach { (k,v)->put(k,v) } });put("candidateEvidenceStates",buildJsonObject { candidate.evidence?.declarations?.groupingBy {it.state.name}?.eachCount()?.forEach { (k,v)->put(k,v) } })
  }
  rows+=row
  Files.writeString(caseDest.resolve("result.json"),Json { prettyPrint=true }.encodeToString(JsonObject.serializer(),row))
  Files.writeString(dest.resolve("results.json"),Json { prettyPrint=true }.encodeToString(JsonArray.serializer(),JsonArray(rows)))
  println("$id unchanged observed/strict ${verdict(unchanged,false)}/${verdict(unchanged,true)}; upgrade observed/strict ${verdict(upgrade,false)}/${verdict(upgrade,true)}; findings=${upgrade.findings.groupingBy {it.severity}.eachCount()}")
 }
}
