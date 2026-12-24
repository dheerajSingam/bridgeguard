pluginManagement {
    includeBuild("../..")
    repositories { gradlePluginPortal(); mavenCentral() }
}

dependencyResolutionManagement {
    repositories { mavenCentral() }
}
rootProject.name = "bridgeguard-kmp-example"
