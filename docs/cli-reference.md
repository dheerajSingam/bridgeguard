# CLI reference

BridgeGuard's CLI can build deterministic snapshots from saved Swift symbol graphs or actual iOS simulator framework artifacts, compare snapshots and type-check consumer fixtures against two framework versions. The actual KMP annotation-only rename experiment is verified end-to-end; complete declaration inventory coverage remains under investigation. The launcher reports version `0.1.0`.

## Build locally

Use JDK 17 or newer, Python 3, and extract Gradle 8.14.3 into the repository root. The offline verification build invokes only the distribution's embedded Kotlin compiler and copies its pinned runtime dependencies. It does not start Gradle services.

```sh
./cli/build.sh
./bridgeguard --version
./bridgeguard --help
```

The conventional Gradle multi-module build and distribution were also verified on macOS ARM64. Run `./gradlew :cli:installDist :cli:distZip` on a normal host. The installed launcher is `cli/build/install/bridgeguard/bin/bridgeguard`.

## Commands

```sh
./bridgeguard doctor
./bridgeguard snapshot --framework ./Shared.framework --output ./baseline.json
./bridgeguard snapshot --header ./Shared.h --module Shared --output ./baseline.json
./bridgeguard snapshot --graphs ./saved-symbolgraphs --module Shared --output ./baseline.json
./bridgeguard compare --baseline ./baseline.json --candidate ./candidate.json
./bridgeguard check --old ./old/Shared.xcframework --new ./new/Shared.xcframework --fixtures ./swift-contract-tests
```

- Artifact snapshots and full checks currently support `--target ios-simulator-arm64` and an optional `--deployment-target` (default `15.0`). The artifact may be a `.framework` or `.xcframework`. The resolver supports public modules with Objective-C headers. Saved symbol graph snapshots require the matching module name and target.
- `compare` and `check` accept `--format console|json|markdown` and optional `--report FILE`. The report is also printed to stdout. Console colors may be enabled with `--color always` or `--color auto`; the default is `never` and saved reports remain plain text. JSON includes finding evidence, before/after declarations, snapshots and compiler diagnostics when present. Markdown can be written to a GitHub Actions job summary.
- `check` optionally accepts `--fixtures DIRECTORY`, reading all Swift source files under it. Tests use the same temporary source copy and different module caches. `--verbose` prints exception details.
- Paths can contain spaces. The CLI does not update a baseline implicitly. Snapshot writes only to the requested output path.

## Semantic version recommendation

Pass `--current-version` and `--proposed-version` to `compare` or `check` to include a version recommendation in the report. For example, a confirmed break from 1.4.0 suggests 2.0.0 and indicates whether proposed 1.5.0 meets that minimum. `--zero-major-policy minor|major` sets the breaking-change policy for 0.x versions (default minor). Confirmed compatible additions suggest a minor increase; known unchanged structural API suggests a patch minimum, subject to behavior changes. Potential/inconclusive analysis and existing prerelease versions do not produce a forced version recommendation. Recommendations are informational and do not alter comparison exit codes.

## Exit codes

| Code | Meaning |
| ---- | ------- |
| 0 | Successful command, compatible comparison within established coverage, or unchanged observations accepted under the default policy |
| 1 | Confirmed structural breaking change or confirmed consumer incompatibility |
| 2 | Execution/configuration failure, including failed artifact resolution or extraction |
| 3 | Potential breaking changes or inconclusive analysis |

The default `--coverage observed` policy returns exit 0 when nonempty normalized observations, target inventory and extraction metadata are identical, no findings are present, and any requested consumer fixtures pass. Structural status remains `INCONCLUSIVE` when inventory coverage is incomplete. JSON then contains `observationsUnchanged: true` and `acceptedUnchangedObservations: true`, and retains the coverage warnings. A changed toolchain, incomplete changed inventory, missing dependency or baseline fixture failure cannot pass this shortcut. Use `--coverage strict` to keep exit 3 for identical snapshots with incomplete coverage. A matched compiler identity can establish a rename even with incomplete coverage. If extraction fails during a full check, the CLI still includes consumer contract findings where available and reports the extraction failure.

## Limitations

The actual Kotlin/Native 2.3.21 fixture yielded 83 supported declarations. General KMP declaration inventory completeness has not yet been established. The CLI currently supports one target, header-only import with no binary evidence, no Swift-only interface import, no direct Swift export, and explicit repeatable framework and module dependency search paths via `--framework-search-path`, `--module-search-path` for snapshot and `--old-framework-path`, `--new-framework-path`, `--old-module-path`, `--new-module-path` for check. A source type-check does not establish binary or runtime compatibility. If the baseline XCFramework metadata establishes the requested target and the candidate has no matching slice, check reports BG014 and exit 1. A baseline with unverified target evidence yields an inconclusive result. The 0.1.0 distribution is prepared locally; public package registry publication is pending.
