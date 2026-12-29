plugins {
    kotlin("multiplatform") version "2.3.21"
    id("io.github.dheerajsingam.bridgeguard") version "0.2.0-dev"
}

kotlin {
    iosSimulatorArm64 {
        binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
}

bridgeGuard {
    moduleName.set("Shared")
    kotlinCompilerVersion.set("2.3.21")
    baselineKotlinCompilerVersion.set("2.3.21")
    failOnInconclusive.set(!providers.gradleProperty("allowInconclusive").isPresent)
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
    consumerFixtures.set(layout.projectDirectory.dir("swift-contract-tests"))
    // Retain the framework used to create the approved snapshot for bridgeGuardCheck's Swift fixtures.
    baselineFramework.set(layout.projectDirectory.dir("approved/Shared.framework"))
}
