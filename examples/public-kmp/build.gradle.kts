plugins {
    kotlin("multiplatform") version "2.3.21"
    id("io.github.dheerajsingam.bridgeguard") version "0.2.2"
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
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
    baselineFramework.set(layout.projectDirectory.dir("approved/Shared.framework"))
    consumerFixtures.set(layout.projectDirectory.dir("swift-contract-tests"))
    failOnInconclusive.set(!providers.gradleProperty("allowInconclusive").isPresent)
}
