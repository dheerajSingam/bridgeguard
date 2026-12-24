# Roadmap

## 0.1.0 scope

The initial CLI, core comparison engine, artifact resolver, Swift importer extraction, source contracts, Gradle plugin, semantic version recommendations and benchmark are implemented and verified on the measured macOS toolchain. The release artifacts are built locally. CI workflows are configured; remote CI and registry coordinates/ownership remain to be verified.

## Next releases

- Measure complete inventory and richer Swift signatures over more representative KMP SDKs. Continue conservative unknown classifications.
- Expand real KMP benchmark scenarios to 100 or more, with actual compiler and dependency upgrade matrices and direct comparisons against additional tools.
- Support direct Kotlin Swift export, SKIE-generated Swift interfaces and additional Apple targets.
- Support dependency search configuration in the Gradle plugin and organization version policies.
- Add opt-in SARIF/JUnit output, Swift Package Manager integration, version catalogs, downstream dependency impact analysis and binary compatibility testing.
