plugins { `java-gradle-plugin` }

dependencies {
    implementation(project(":cli"))
    implementation(project(":artifact-resolver"))
    testImplementation(gradleTestKit())
    testImplementation("junit:junit:4.13.2")
}

gradlePlugin {
    plugins {
        create("bridgeGuard") {
            id = "io.bridgeguard"
            implementationClass = "io.bridgeguard.gradle.BridgeGuardPlugin"
            displayName = "BridgeGuard"
            description = "Validate the Swift-facing API of Kotlin Multiplatform frameworks."
        }
    }
}
