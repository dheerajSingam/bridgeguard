plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":core"))
    implementation(project(":artifact-resolver"))
    implementation(project(":extractors:swift"))
    implementation(project(":extractors:compiler"))
    implementation(project(":consumer-testing"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")
}

application {
    mainClass.set("io.bridgeguard.cli.MainKt")
    applicationName = "bridgeguard"
}

distributions {
    main {
        contents {
            from(rootProject.file("LICENSE"))
            from(rootProject.file("THIRD_PARTY_NOTICES.md"))
        }
    }
}
