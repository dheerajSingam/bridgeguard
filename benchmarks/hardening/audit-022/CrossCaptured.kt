import io.bridgeguard.core.*
import io.bridgeguard.extractors.swift.*
import java.nio.file.*
fun main(args: Array<String>) {
 val root=Path.of(args[0]); val ex=SymbolGraphExtractor(); val target=ApiTarget("ios","simulator","arm64")
 for (environment in listOf("hosted","local")) for (scenario in listOf("baseline","exported-name","hidden-export")) {
  val dir=root.resolve(environment).resolve(scenario)
  val imported=ex.extract(dir.resolve("graphs"),"Shared",target)
  val observed=ex.corroborateLiveInventory(imported,dir.resolve("digest.json"),listOf(dir.resolve("Shared.h")))
  val toolchain=observed.extraction.toolchain + mapOf("artifactObservation" to "captured-importer", "xcodeVersion" to (if(environment=="hosted") "Xcode 26.0.1\nBuild version 17A400" else "Xcode 26.3\nBuild version 17C529"),"sdkVersion" to (if(environment=="hosted") "26.0" else "26.2"), "kotlinCompilerVersion" to "2.3.21")
  val snapshot=observed.copy(extraction=observed.extraction.copy(toolchain=toolchain))
  Files.writeString(dir.resolve("snapshot.json"), SnapshotJson.encode(snapshot))
  println("$environment $scenario evidence=${snapshot.evidence?.complete} states=${snapshot.evidence?.declarations?.groupingBy {it.state}?.eachCount()} decls=${snapshot.declarations.size} scopes=${snapshot.extraction.completeScopes.size}")
 }
}
