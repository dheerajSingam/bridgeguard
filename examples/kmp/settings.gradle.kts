pluginManagement {
    repositories {
        val localRepository = providers.environmentVariable("BRIDGEGUARD_LOCAL_REPOSITORY").orNull
        if (localRepository != null) {
            exclusiveContent {
                forRepository { maven { url = uri(localRepository) } }
                filter { includeGroup("io.github.dheerajsingam.bridgeguard") }
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories { mavenCentral() }
}
rootProject.name = "bridgeguard-kmp-example"
