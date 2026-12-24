plugins { kotlin("jvm") }

dependencies {
    implementation(project(":core"))
    implementation(project(":extractors:swift"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")
}

tasks.register<JavaExec>("runBenchmark") {
    group = "verification"
    description = "Run the labeled model benchmark and actual saved Swift importer scenario."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("io.bridgeguard.benchmark.BenchmarkKt")
    args(rootProject.projectDir.absolutePath, layout.buildDirectory.file("reports/model-benchmark.json").get().asFile.absolutePath)
}
