import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    kotlin("multiplatform") version "2.3.21"
}

kotlin {
    jvm()

    iosSimulatorArm64 {
        binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation {
        enabled.set(true)
        klib {
            enabled.set(true)
            keepUnsupportedTargets.set(false)
        }
        legacyDump {
            referenceDumpDir.set(layout.projectDirectory.dir("api"))
        }
    }
}
