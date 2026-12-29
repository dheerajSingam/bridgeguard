import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    base
    kotlin("jvm") version "2.3.21" apply false
}

allprojects {
    group = "io.bridgeguard"
    version = rootProject.file("VERSION").readText().trim()
}

subprojects {
    tasks.withType<AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
    plugins.withId("java") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        tasks.withType<JavaCompile>().configureEach {
            options.release.set(17)
        }
    }
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

val executableTests = mapOf(
    ":artifact-resolver" to ("io.bridgeguard.artifact.ArtifactResolverTest" to false),
    ":core" to ("io.bridgeguard.core.CoreTestKt" to false),
    ":extractors:swift" to ("io.bridgeguard.extractors.swift.SymbolGraphExtractorTestKt" to true),
    ":extractors:compiler" to ("io.bridgeguard.compiler.SwiftSymbolGraphCommandTestKt" to true),
    ":consumer-testing" to ("io.bridgeguard.consumer.ConsumerContractTestKt" to true),
)

executableTests.forEach { (path, configuration) ->
    project(path) {
        plugins.withId("java") {
            val testSource = extensions.getByType<SourceSetContainer>().named("test")
            val verify = tasks.register<JavaExec>("verifyBridgeGuard") {
                group = "verification"
                description = "Run BridgeGuard's executable verification suite."
                classpath = testSource.get().runtimeClasspath
                mainClass.set(configuration.first)
                if (configuration.second) args(rootProject.projectDir.absolutePath)
            }
            tasks.named("check").configure { dependsOn(verify) }
        }
    }
}

tasks.named("check") {
    dependsOn(executableTests.keys.map { "$it:check" })
    dependsOn(":gradle-plugin:check")
}
