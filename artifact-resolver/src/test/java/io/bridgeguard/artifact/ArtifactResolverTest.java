package io.bridgeguard.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import static io.bridgeguard.artifact.ArtifactResolver.Failure.INVALID_ARTIFACT;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.MALFORMED_METADATA;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.MISSING_DECLARATIONS;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.MISSING_SLICE;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.UNSUPPORTED_ARTIFACT;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.UNSUPPORTED_METADATA;
import static io.bridgeguard.artifact.ArtifactResolver.Target.IOS_SIMULATOR_ARM64;
import static io.bridgeguard.artifact.ArtifactResolver.TargetEvidence.FRAMEWORK_PLATFORM_METADATA;
import static io.bridgeguard.artifact.ArtifactResolver.TargetEvidence.UNVERIFIED;
import static io.bridgeguard.artifact.ArtifactResolver.TargetEvidence.XCFRAMEWORK_METADATA;

public final class ArtifactResolverTest {
    private static final String MODULE_MAP = """
            // The exported module name is authoritative.
            framework module Shared {
                umbrella header "Shared.h"
                export *
                module * { export * }
            }
            """;

    private final ArtifactResolver resolver = new ArtifactResolver();
    private final Path root;
    private int passed;

    private ArtifactResolverTest(Path root) {
        this.root = root;
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("bridgeguard resolver tests ");
        try {
            new ArtifactResolverTest(root).run();
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private void run() throws Exception {
        Path standalone = framework(root.resolve("standalone/.frameworks/Shared.framework"));
        var resolved = resolver.resolve(standalone, IOS_SIMULATOR_ARM64);
        equal("Shared", resolved.moduleName());
        equal(standalone.toRealPath().getParent(), resolved.frameworkSearchPath());
        equal(List.of(standalone.resolve("Headers/Shared.h").toRealPath()), resolved.publicHeaders());
        equal(UNVERIFIED, resolved.targetEvidence());
        pass("standalone framework with unknown target evidence");

        write(standalone.resolve("Info.plist"), plist("""
                <key>CFBundleSupportedPlatforms</key><array><string>iPhoneSimulator</string></array>
                <key>DTPlatformName</key><string>iphonesimulator</string>
                """));
        equal(FRAMEWORK_PLATFORM_METADATA, resolver.resolve(standalone, IOS_SIMULATOR_ARM64).targetEvidence());
        pass("simulator platform metadata");

        Path device = framework(root.resolve("device/Shared.framework"));
        write(device.resolve("Info.plist"), plist("""
                <key>CFBundleSupportedPlatforms</key><array><string>iPhoneOS</string></array>
                """));
        failure(MISSING_SLICE, device);
        pass("device standalone rejected");

        Path xc = root.resolve("with spaces/Shared.xcframework");
        Path simulator = framework(xc.resolve("ios-arm64-simulator/Shared.framework"));
        framework(xc.resolve("ios-arm64/Shared.framework"));
        write(xc.resolve("Info.plist"), xcMetadata(
                library("ios-arm64", "Shared.framework", "ios", "", "arm64"),
                library("ios-arm64-simulator", "Shared.framework", "ios", "simulator", "arm64")));
        resolved = resolver.resolve(xc, IOS_SIMULATOR_ARM64);
        equal(simulator.toRealPath(), resolved.framework());
        equal(XCFRAMEWORK_METADATA, resolved.targetEvidence());
        equal(null, resolved.availableTargets());
        pass("select simulator ARM64 slice from metadata");

        Path stale = framework(root.resolve("stale.xcframework/ios-arm64_x86_64-simulator/Shared.framework"));
        write(root.resolve("stale.xcframework/Info.plist"), xcMetadata(
                library("ios-arm64_x86_64-simulator", "Shared.framework", "ios", "simulator", "arm64", "x86_64")));
        failure(INVALID_ARTIFACT, root.resolve("stale.xcframework"));
        pass("universal metadata without an actual binary rejected");
        write(stale.resolve("Info.plist"), plist("<key>CFBundleSupportedPlatforms</key><array><string>iPhoneOS</string></array>"));
        failure(INVALID_ARTIFACT, root.resolve("stale.xcframework"));
        pass("conflicting universal metadata rejected without binary evidence");

        Path missingExecutable = framework(root.resolve("missing-executable/Shared.framework"));
        write(missingExecutable.resolve("Info.plist"), plist("<key>CFBundleExecutable</key><string>Shared</string>"));
        failure(INVALID_ARTIFACT, missingExecutable);
        pass("declared executable may not be missing");

        Path unnamedExecutable = framework(root.resolve("unnamed-executable/Shared.framework"));
        Path archive = unnamedExecutable.resolve("CustomBinary");
        Files.write(archive, "!<arch>\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        failure(INVALID_ARTIFACT, unnamedExecutable);
        Files.delete(archive);
        Path machO = unnamedExecutable.resolve("OtherBinary");
        Files.write(machO, new byte[]{(byte) 0xcf, (byte) 0xfa, (byte) 0xed, (byte) 0xfe});
        failure(INVALID_ARTIFACT, unnamedExecutable);
        Files.delete(machO);
        write(unnamedExecutable.resolve("notes.txt"), "This framework is header-only.");
        equal(null, resolver.resolve(unnamedExecutable, IOS_SIMULATOR_ARM64).binary());
        pass("unidentified archive and Mach-O prevent header-only classification; ordinary text resources remain supported");

        Path badBinaryPath = root.resolve("binary-path.xcframework");
        framework(badBinaryPath.resolve("slice/Shared.framework"));
        String entry = library("slice", "Shared.framework", "ios", "simulator", "arm64");
        write(badBinaryPath.resolve("Info.plist"), xcMetadata(entry.replace("<dict>",
                "<dict><key>BinaryPath</key><string>Shared.framework/Shared</string>")));
        failure(INVALID_ARTIFACT, badBinaryPath);
        pass("XCFramework declared BinaryPath may not be missing");

        Path onlyDevice = root.resolve("device-only.xcframework");
        write(onlyDevice.resolve("Info.plist"), xcMetadata(library("ios-arm64", "Shared.framework", "ios", "", "arm64")));
        failure(MISSING_SLICE, onlyDevice);
        pass("missing simulator slice");

        Path wrongArch = root.resolve("x86-only.xcframework");
        write(wrongArch.resolve("Info.plist"),
                xcMetadata(library("ios-x86_64-simulator", "Shared.framework", "ios", "simulator", "x86_64")));
        failure(MISSING_SLICE, wrongArch);
        pass("missing ARM64 architecture");

        Path duplicate = root.resolve("duplicate.xcframework");
        write(duplicate.resolve("Info.plist"), xcMetadata(
                library("slice-a", "Shared.framework", "ios", "simulator", "arm64"),
                library("slice-b", "Shared.framework", "ios", "simulator", "arm64")));
        failure(MALFORMED_METADATA, duplicate);
        pass("ambiguous matching slices");

        Path duplicateId = root.resolve("duplicate-id.xcframework");
        write(duplicateId.resolve("Info.plist"), xcMetadata(
                library("slice-a", "Shared.framework", "ios", "simulator", "arm64"),
                library("slice-a", "Shared.framework", "ios", "", "arm64")));
        failure(MALFORMED_METADATA, duplicateId);
        pass("duplicate slice identifiers");

        Path missing = root.resolve("missing.xcframework");
        write(missing.resolve("Info.plist"), xcMetadata(library("slice", "Shared.framework", "ios", "simulator", "arm64")));
        failure(INVALID_ARTIFACT, missing);
        pass("selected slice directory missing");

        Path staticLibrary = root.resolve("static.xcframework");
        Files.createDirectories(staticLibrary.resolve("slice"));
        write(staticLibrary.resolve("Info.plist"), xcMetadata(library("slice", "libShared.a", "ios", "simulator", "arm64")));
        failure(UNSUPPORTED_ARTIFACT, staticLibrary);
        pass("unsupported static library slice");

        Path malformed = root.resolve("malformed.xcframework");
        write(malformed.resolve("Info.plist"), "<plist>");
        failure(MALFORMED_METADATA, malformed);
        pass("malformed plist");

        Path duplicateKey = root.resolve("duplicate-key.xcframework");
        write(duplicateKey.resolve("Info.plist"), plist("<key>AvailableLibraries</key><array/>"
                + "<key>AvailableLibraries</key><array/>"));
        failure(MALFORMED_METADATA, duplicateKey);
        pass("duplicate plist dictionary key");

        Path hostile = root.resolve("hostile.xcframework");
        write(hostile.resolve("Info.plist"), """
                <?xml version="1.0"?>
                <!DOCTYPE plist [<!ENTITY external SYSTEM "file:///etc/passwd">]>
                <plist version="1.0"><dict><key>AvailableLibraries</key><string>&external;</string></dict></plist>
                """);
        failure(MALFORMED_METADATA, hostile);
        pass("external entity attempt rejected");

        Path pathTraversal = root.resolve("traversal.xcframework");
        Files.createDirectories(pathTraversal.resolve("slice"));
        write(pathTraversal.resolve("Info.plist"), xcMetadata(
                library("slice", "../outside.framework", "ios", "simulator", "arm64")));
        failure(INVALID_ARTIFACT, pathTraversal);
        pass("traversal path rejected");

        Path outside = framework(root.resolve("outside.framework"));
        Path symlink = root.resolve("symlink.xcframework");
        Files.createDirectories(symlink.resolve("slice"));
        Files.createSymbolicLink(symlink.resolve("slice/Shared.framework"), outside);
        write(symlink.resolve("Info.plist"), xcMetadata(
                library("slice", "Shared.framework", "ios", "simulator", "arm64")));
        failure(INVALID_ARTIFACT, symlink);
        pass("out-of-bundle symlink rejected");

        Path noModule = root.resolve("no-module.framework");
        Files.createDirectories(noModule);
        failure(MISSING_DECLARATIONS, noModule);
        pass("framework without module map");

        Path noHeader = framework(root.resolve("no-header.framework"));
        Files.delete(noHeader.resolve("Headers/Shared.h"));
        failure(MISSING_DECLARATIONS, noHeader);
        pass("module map referencing missing header");

        Path multi = framework(root.resolve("multi.framework"));
        write(multi.resolve("Modules/module.modulemap"), MODULE_MAP + "module Other { header \"Other.h\" }");
        failure(UNSUPPORTED_METADATA, multi);
        pass("multiple top-level modules explicitly unsupported");

        Path swiftModule = framework(root.resolve("swift-wrapper/Shared.framework"));
        write(swiftModule.resolve("Modules/Shared.swiftmodule/arm64-apple-ios-simulator.swiftinterface"),
                "// simulated generated Swift interface");
        failure(UNSUPPORTED_METADATA, swiftModule);
        pass("native Swift module artifacts explicitly unsupported");

        Path partial = framework(root.resolve("unclosed.framework"));
        write(partial.resolve("Modules/module.modulemap"), "framework module Shared { umbrella header \"Shared.h\"");
        failure(MALFORMED_METADATA, partial);
        pass("unclosed module map");

        Path explicit = framework(root.resolve("custom name.framework"));
        write(explicit.resolve("Modules/module.modulemap"), """
                framework module Different_Name [system] {
                    /* header "missing.h" */
                    header "Shared.h"
                    header "With spaces.h"
                    private header "Private.h"
                    export *
                }
                """);
        write(explicit.resolve("Headers/With spaces.h"), "/* public header */");
        resolved = resolver.resolve(explicit, IOS_SIMULATOR_ARM64);
        equal("Different_Name", resolved.moduleName());
        equal(2, resolved.publicHeaders().size());
        pass("declared module name, comments, public and private headers, spaces");

        Path quotedModule = framework(root.resolve("quoted-module/Shared.framework"));
        // Exact module-map shape emitted by the verified Kotlin/Native 2.3.21 framework.
        write(quotedModule.resolve("Modules/module.modulemap"), """
                framework module "Shared" {
                    umbrella header "Shared.h"
                    export *
                    module * { export * }
                    use Foundation
                }
                """);
        equal("Shared", resolver.resolve(quotedModule, IOS_SIMULATOR_ARM64).moduleName());
        pass("quoted Kotlin/Native module name and Foundation use directive");
        write(quotedModule.resolve("Modules/module.modulemap"), "framework module \"Shared;import Other\" { umbrella header \"Shared.h\" }");
        failure(MALFORMED_METADATA, quotedModule);
        pass("invalid quoted Swift module identifier rejected");

        failure(INVALID_ARTIFACT, root.resolve("absent.framework"));
        failure(UNSUPPORTED_ARTIFACT, root);
        try {
            resolver.resolve(standalone, new ArtifactResolver.Target("macos", "", "arm64"));
            throw new AssertionError("Expected unsupported target");
        } catch (ArtifactResolver.ResolutionException error) {
            equal(UNSUPPORTED_ARTIFACT, error.failure());
        }
        pass("invalid directory, unsupported extension and unsupported target");

        if (System.getProperty("os.name").equals("Mac OS X") && Files.isExecutable(Path.of("/usr/bin/plutil"))) {
            Process process = new ProcessBuilder("/usr/bin/plutil", "-convert", "binary1", "--",
                    xc.resolve("Info.plist").toString()).inheritIO().start();
            equal(0, process.waitFor());
            equal(simulator.toRealPath(), resolver.resolve(xc, IOS_SIMULATOR_ARM64).framework());
            pass("actual binary plist converted by macOS plutil");
        } else {
            Path binary = root.resolve("binary.xcframework");
            write(binary.resolve("Info.plist"), "bplist00");
            failure(UNSUPPORTED_METADATA, binary);
            pass("binary plist explicitly unsupported without macOS plutil");
        }
        System.out.println(passed + " artifact resolver scenarios passed");
    }

    private void failure(ArtifactResolver.Failure expected, Path artifact) throws Exception {
        try {
            resolver.resolve(artifact, IOS_SIMULATOR_ARM64);
            throw new AssertionError("Expected " + expected + " for " + artifact);
        } catch (ArtifactResolver.ResolutionException error) {
            equal(expected, error.failure());
        }
    }

    private void pass(String name) {
        passed++;
        System.out.println("PASS " + name);
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + "; got " + actual);
        }
    }

    private static Path framework(Path path) throws IOException {
        write(path.resolve("Modules/module.modulemap"), MODULE_MAP);
        write(path.resolve("Headers/Shared.h"), "/* Objective-C test entry point */");
        return path;
    }

    private static void write(Path path, String text) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }

    private static String plist(String body) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0"><dict>
                """ + body + "</dict></plist>";
    }

    private static String xcMetadata(String... libraries) {
        return plist("<key>AvailableLibraries</key><array>" + String.join("", libraries) + "</array>");
    }

    private static String library(String id, String path, String platform, String variant, String... architectures) {
        StringBuilder result = new StringBuilder("<dict><key>LibraryIdentifier</key><string>")
                .append(id).append("</string><key>LibraryPath</key><string>").append(path)
                .append("</string><key>SupportedPlatform</key><string>").append(platform).append("</string>");
        if (!variant.isEmpty()) {
            result.append("<key>SupportedPlatformVariant</key><string>").append(variant).append("</string>");
        }
        result.append("<key>SupportedArchitectures</key><array>");
        for (String architecture : architectures) {
            result.append("<string>").append(architecture).append("</string>");
        }
        return result.append("</array></dict>").toString();
    }
}
