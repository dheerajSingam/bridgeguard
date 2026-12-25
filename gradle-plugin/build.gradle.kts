import org.gradle.api.attributes.Category
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.jvm.tasks.Jar

// Keep ordinary development builds independent of the Portal publishing client.
buildscript {
    if (project.providers.gradleProperty("bridgeguardPublishPortal").orNull == "true") {
        repositories { gradlePluginPortal() }
        dependencies { classpath("com.gradle.publish:plugin-publish-plugin:2.2.1") }
    }
}

plugins {
    `java-gradle-plugin`
    `maven-publish`
}

if (providers.gradleProperty("bridgeguardPublishPortal").orNull == "true") {
    apply(plugin = "com.gradle.plugin-publish")
}

group = "io.github.dheerajsingam.bridgeguard"

val internalModules = listOf(
    ":artifact-resolver",
    ":core",
    ":extractors:swift",
    ":extractors:compiler",
    ":consumer-testing",
    ":cli"
)

// Bundle only BridgeGuard's own non-published modules. Kotlin and serialization
// remain ordinary Maven dependencies so the Portal publication needs no private
// coordinates and does not redistribute a copy of the Gradle runtime.
val embeddedBridgeGuard by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

dependencies {
    internalModules.forEach { add(embeddedBridgeGuard.name, project(it)) }
    // File dependencies support TestKit/included builds; the artifact JAR below
    // contains these classes, so no unpublished project dependency enters its POM.
    implementation(files(embeddedBridgeGuard))
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.3.21")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")
    testImplementation(gradleTestKit())
    testImplementation("junit:junit:4.13.2")
}

java {
    withSourcesJar()
    withJavadocJar()
}

tasks.named<Jar>("jar") {
    dependsOn(embeddedBridgeGuard)
    from({ embeddedBridgeGuard.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF")
    }
    from(listOf(rootProject.file("LICENSE"), rootProject.file("THIRD_PARTY_NOTICES.md"))) {
        into("META-INF")
    }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

tasks.named<Jar>("sourcesJar") {
    internalModules.forEach { module ->
        from(project(module).file("src/main/kotlin"))
        from(project(module).file("src/main/java"))
    }
    from(listOf(rootProject.file("LICENSE"), rootProject.file("THIRD_PARTY_NOTICES.md"))) {
        into("META-INF")
    }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

gradlePlugin {
    website = "https://github.com/dheerajSingam/bridgeguard"
    vcsUrl = "https://github.com/dheerajSingam/bridgeguard.git"
    plugins {
        create("bridgeGuard") {
            id = "io.github.dheerajsingam.bridgeguard"
            implementationClass = "io.bridgeguard.gradle.BridgeGuardPlugin"
            displayName = "BridgeGuard"
            description = "Validate the Swift-facing API of Kotlin Multiplatform frameworks."
            tags.set(listOf("kotlin", "multiplatform", "swift", "api", "compatibility"))
        }
    }
}

publishing {
    repositories {
        maven {
            name = "localVerification"
            val repositoryPath = providers.gradleProperty("bridgeguardVerificationRepository").orNull
            url = (repositoryPath?.let { file(it) }
                ?: layout.buildDirectory.dir("verification-repository").get().asFile).toURI()
        }
    }
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("BridgeGuard")
            description.set("Validate the Swift-facing API of Kotlin Multiplatform frameworks.")
            url.set("https://github.com/dheerajSingam/bridgeguard")
            licenses {
                license {
                    name.set("Apache License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0")
                }
            }
            developers {
                developer {
                    id.set("dheerajSingam")
                    url.set("https://github.com/dheerajSingam")
                }
            }
            scm {
                connection.set("scm:git:https://github.com/dheerajSingam/bridgeguard.git")
                url.set("https://github.com/dheerajSingam/bridgeguard")
            }
        }
    }
}
