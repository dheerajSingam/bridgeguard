pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { mavenCentral() }
}

rootProject.name = "bridgeguard"
include("artifact-resolver", "core", "extractors:swift", "extractors:compiler", "consumer-testing", "cli", "gradle-plugin", "benchmarks")
