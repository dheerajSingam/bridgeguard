plugins {
    kotlin("multiplatform") version "2.3.21"
    id("io.github.dheerajsingam.bridgeguard") version "0.1.0"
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
    consumerFixtures.set(layout.projectDirectory.dir("swift-contract-tests"))
    // Set to a previously approved framework before invoking bridgeGuardConsumerCheck.
    baselineFramework.set(layout.projectDirectory.dir("approved/Shared.framework"))
}
