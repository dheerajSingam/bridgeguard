package io.bridgeguard.artifact;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Set;

import static io.bridgeguard.artifact.ArtifactResolver.Failure.INVALID_ARTIFACT;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.MISSING_SLICE;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.UNSUPPORTED_METADATA;
import static io.bridgeguard.artifact.ArtifactResolver.Target.IOS_SIMULATOR_ARM64;

/** Adversarial metadata and module layout tests using compiler-built native binaries. */
public final class UniversalArtifactTest {
    private static final String SLICE = "ios-arm64_x86_64-simulator/Shared.framework";
    private static final ArtifactResolver RESOLVER = new ArtifactResolver();

    public static void main(String[] args) throws Exception {
        Path universal = Path.of(args[0]);
        Path thin = Path.of(args[1]);
        Path device = Path.of(args[2]);
        Path work = Files.createTempDirectory("bridgeguard-universal-");
        try {
            var clean = RESOLVER.resolve(universal, IOS_SIMULATOR_ARM64);
            check(clean.warnings().isEmpty(), "Expected consistent compiler-built bundle");
            var intelSimulator = new ArtifactResolver.Target("ios", "simulator", "x86_64");
            var armDevice = new ArtifactResolver.Target("ios", "", "arm64");
            check(clean.availableTargets().equals(Set.of(IOS_SIMULATOR_ARM64, intelSimulator)),
                    "Universal target inventory must contain both verified architectures: " + clean.availableTargets());
            System.out.println("PASS real universal simulator framework");

            Path combined = work.resolve("combined.xcframework");
            command("xcodebuild", "-create-xcframework", "-framework", universal.resolve(SLICE).toString(),
                    "-framework", device.toString(), "-output", combined.toString());
            var all = RESOLVER.resolve(combined, IOS_SIMULATOR_ARM64);
            check(all.availableTargets().equals(Set.of(IOS_SIMULATOR_ARM64, intelSimulator, armDevice)),
                    "Device and both simulator architectures must be retained: " + all.availableTargets());
            System.out.println("PASS complete target inventory includes a verified unselected device slice");
            Path thinDistribution = work.resolve("thin.xcframework");
            command("xcodebuild", "-create-xcframework", "-framework", thin.toString(), "-output", thinDistribution.toString());
            check(RESOLVER.resolve(thinDistribution, IOS_SIMULATOR_ARM64).availableTargets().equals(Set.of(IOS_SIMULATOR_ARM64)),
                    "Thin distribution must not invent device or Intel support");
            System.out.println("PASS verified device and Intel target disappearance remains observable without changing selected target");

            Path deviceDistribution = work.resolve("device.xcframework");
            command("xcodebuild", "-create-xcframework", "-framework", device.toString(), "-output", deviceDistribution.toString());
            try {
                RESOLVER.resolve(deviceDistribution, IOS_SIMULATOR_ARM64);
                throw new AssertionError("Expected missing simulator slice");
            } catch (ArtifactResolver.ResolutionException error) {
                check(error.failure() == MISSING_SLICE && Set.of(armDevice).equals(error.availableTargets()),
                        "Expected validated alternate targets on missing slice: " + error);
            }
            System.out.println("PASS missing selected target carries independently verified alternate target inventory");

            Path invalidAlternate = work.resolve("invalid-alternate.xcframework");
            copyTree(combined, invalidAlternate);
            Files.copy(thin.resolve("Shared"), invalidAlternate.resolve("ios-arm64/Shared.framework/Shared"),
                    StandardCopyOption.REPLACE_EXISTING);
            var incomplete = RESOLVER.resolve(invalidAlternate, IOS_SIMULATOR_ARM64);
            check(incomplete.availableTargets() == null && incomplete.warnings().stream().anyMatch(w -> w.contains("ios-arm64")),
                    "Invalid alternate platform must leave coverage unresolved: " + incomplete.warnings());
            System.out.println("PASS alternate slice with invalid binary platform is not reported as validated support");
            Files.delete(invalidAlternate.resolve("ios-arm64/Shared.framework/Shared"));
            check(RESOLVER.resolve(invalidAlternate, IOS_SIMULATOR_ARM64).availableTargets() == null,
                    "Missing alternate binary must leave coverage unresolved");
            System.out.println("PASS missing alternate binary cannot prove complete target inventory");

            var missingAlternate = RESOLVER.resolve(invalidAlternate, IOS_SIMULATOR_ARM64);
            check(missingAlternate.verifiedTargets().equals(Set.of(IOS_SIMULATOR_ARM64, intelSimulator)),
                    "Unrelated invalid slice must not discard verified simulator targets");
            check(missingAlternate.advertisedTargets().equals(Set.of(IOS_SIMULATOR_ARM64, intelSimulator, armDevice)),
                    "Advertised but unverified device support must remain observable");
            System.out.println("PASS partial target evidence distinguishes advertised and verified targets");

            Path renamed = work.resolve("renamed.xcframework");
            copyTree(combined, renamed);
            Path renamedFramework = renamed.resolve(SLICE);
            Path renamedBinary = renamedFramework.resolve("SharedBinary");
            Files.move(renamedFramework.resolve("Shared"), renamedBinary);
            replacePlist(renamedFramework.resolve("Info.plist"), "CFBundleExecutable", "-string", "SharedBinary");
            Path renamedMetadata = renamed.resolve("Info.plist");
            int simulatorIndex = 0;
            // Resolve the simulator entry by identifier; xcodebuild does not promise array order.
            while (!property(renamedMetadata, "AvailableLibraries." + simulatorIndex + ".LibraryIdentifier").equals("ios-arm64_x86_64-simulator")) simulatorIndex++;
            replacePlist(renamedMetadata, "AvailableLibraries." + simulatorIndex + ".BinaryPath", "-string", "Shared.framework/SharedBinary");
            var nonstandard = RESOLVER.resolve(renamed, IOS_SIMULATOR_ARM64);
            check(nonstandard.binary().equals(renamedBinary.toRealPath()), "Selected binary must be resolved from metadata");
            check(nonstandard.availableTargets().equals(Set.of(IOS_SIMULATOR_ARM64, intelSimulator, armDevice)),
                    "Nonstandard executable retains complete validated target coverage");
            command("plutil", "-remove", "CFBundleExecutable", renamedFramework.resolve("Info.plist").toString());
            check(RESOLVER.resolve(renamed, IOS_SIMULATOR_ARM64).binary().equals(renamedBinary.toRealPath()),
                    "Explicit XCFramework BinaryPath must supply the executable when inner metadata omits its name");
            command("plutil", "-insert", "CFBundleExecutable", "-string", "Shared", renamedFramework.resolve("Info.plist").toString());
            reject(renamed, INVALID_ARTIFACT, "Required artifact path is missing");
            System.out.println("PASS nonstandard executable metadata, BinaryPath fallback and contradictory executable rejection");

            Path unnamed = work.resolve("unnamed/Shared.framework");
            copyTree(thin, unnamed);
            Files.move(unnamed.resolve("Shared"), unnamed.resolve("UnidentifiedBinary"));
            command("plutil", "-remove", "CFBundleExecutable", unnamed.resolve("Info.plist").toString());
            reject(unnamed, INVALID_ARTIFACT, "unidentified native binary");
            System.out.println("PASS actual renamed native archive without metadata cannot be treated as header-only");

            Path stale = work.resolve("stale.xcframework");
            copyTree(universal, stale);
            Path inner = stale.resolve(SLICE).resolve("Info.plist");
            replacePlist(inner, "CFBundleSupportedPlatforms", "-json", "[\"iPhoneOS\"]");
            replacePlist(inner, "DTPlatformName", "-string", "iphoneos");
            var corrected = RESOLVER.resolve(stale, IOS_SIMULATOR_ARM64);
            check(corrected.warnings().stream().anyMatch(warning -> warning.contains("both actual binary architectures")),
                    "Expected warning backed by real universal binary evidence");
            System.out.println("PASS real universal simulator framework with stale embedded platform metadata");

            Path binary = stale.resolve(SLICE).resolve("Shared");
            Files.copy(thin.resolve("Shared"), binary, StandardCopyOption.REPLACE_EXISTING);
            reject(stale, INVALID_ARTIFACT, "differ from binary architectures");
            System.out.println("PASS stale platform metadata does not excuse a thin binary falsely advertised as universal");

            Path wrongPlatform = work.resolve("wrong-platform.xcframework");
            copyTree(universal, wrongPlatform);
            Path wrongBinary = wrongPlatform.resolve(SLICE).resolve("Shared");
            // Keep both architectures but substitute an actual iOS device ARM64 object.
            Path intel = work.resolve("intel.a");
            command("xcrun", "lipo", universal.resolve(SLICE).resolve("Shared").toString(), "-thin", "x86_64", "-output", intel.toString());
            command("xcrun", "lipo", "-create", device.resolve("Shared").toString(), intel.toString(), "-output", wrongBinary.toString());
            reject(wrongPlatform, INVALID_ARTIFACT, "not built for iOS simulator");
            System.out.println("PASS actual device binary rejected despite simulator metadata and matching architectures");

            Path multi = work.resolve("multi.xcframework");
            copyTree(universal, multi);
            Path moduleMap = multi.resolve(SLICE).resolve("Modules/module.modulemap");
            Files.writeString(moduleMap, Files.readString(moduleMap) + "\nmodule SharedSwift { header \"Shared-Swift.h\" }\n");
            reject(multi, UNSUPPORTED_METADATA, "SKIE-generated Swift modules");
            System.out.println("PASS additional top-level Swift module detected in controlled module map");
        } finally {
            try (var paths = Files.walk(work)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void reject(Path path, ArtifactResolver.Failure failure, String diagnostic) throws Exception {
        try {
            RESOLVER.resolve(path, IOS_SIMULATOR_ARM64);
            throw new AssertionError("Expected rejection for " + path);
        } catch (ArtifactResolver.ResolutionException error) {
            check(error.failure() == failure && error.getMessage().contains(diagnostic), error.toString());
        }
    }

    private static String property(Path path, String key) throws Exception {
        var process = new ProcessBuilder("plutil", "-extract", key, "raw", "-o", "-", path.toString()).start();
        var value = new String(process.getInputStream().readAllBytes()).strip();
        check(process.waitFor() == 0, "Missing plist key " + key + " in " + path);
        return value;
    }

    private static void replacePlist(Path path, String key, String option, String value) throws Exception {
        command("plutil", "-replace", key, option, value, path.toString());
    }

    private static void command(String... args) throws Exception {
        check(new ProcessBuilder(args).inheritIO().start().waitFor() == 0, "Fixture command failed: " + String.join(" ", args));
    }

    private static void copyTree(Path from, Path to) throws Exception {
        try (var paths = Files.walk(from)) {
            for (Path path : paths.toList()) {
                Path destination = to.resolve(from.relativize(path));
                if (Files.isDirectory(path)) Files.createDirectories(destination);
                else Files.copy(path, destination);
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
