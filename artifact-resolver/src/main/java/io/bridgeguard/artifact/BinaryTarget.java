package io.bridgeguard.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static io.bridgeguard.artifact.ArtifactResolver.Failure.INVALID_ARTIFACT;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.UNSUPPORTED_ARTIFACT;
import static io.bridgeguard.artifact.ArtifactResolver.ResolutionException;

/** Uses the selected Xcode tools for actual Mach-O (including static archives) target evidence. */
final class BinaryTarget {
    private BinaryTarget() {}

    private static final Map<String, Set<String>> PLATFORMS = Map.ofEntries(
            Map.entry("macos/", Set.of("1", "MACOS")),
            Map.entry("ios/", Set.of("2", "IOS")),
            Map.entry("tvos/", Set.of("3", "TVOS")),
            Map.entry("watchos/", Set.of("4", "WATCHOS")),
            Map.entry("ios/maccatalyst", Set.of("6", "MACCATALYST")),
            Map.entry("ios/simulator", Set.of("7", "IOSSIMULATOR")),
            Map.entry("tvos/simulator", Set.of("8", "TVOSSIMULATOR")),
            Map.entry("watchos/simulator", Set.of("9", "WATCHOSSIMULATOR")),
            Map.entry("xros/", Set.of("11", "XROS", "VISIONOS")),
            Map.entry("xros/simulator", Set.of("12", "XROSSIMULATOR", "VISIONOSSIMULATOR")));

    static boolean supportsPlatform(String platform, String variant) {
        return PLATFORMS.containsKey(platform + "/" + variant);
    }

    static Set<String> verify(Path binary, Set<String> advertised, String requiredArchitecture,
                              String platform, String variant) throws IOException {
        Set<String> platformIds = PLATFORMS.get(platform + "/" + variant);
        if (platformIds == null) {
            throw new ResolutionException(UNSUPPORTED_ARTIFACT,
                    "Unsupported binary platform evidence for " + platform + "/" + variant + ": " + binary);
        }
        String platformDescription = platform.equals("ios") && variant.equals("simulator")
                ? "iOS simulator" : platform + (variant.isEmpty() ? "" : " " + variant);
        if (!System.getProperty("os.name").equals("Mac OS X") || !Files.isExecutable(Path.of("/usr/bin/xcrun"))) {
            throw new ResolutionException(UNSUPPORTED_ARTIFACT,
                    "Verifying framework binary architectures and platforms requires macOS with Xcode: " + binary);
        }
        Set<String> architectures = new HashSet<>(List.of(run(binary, "lipo", "-archs", binary.toString()).strip().split("\\s+")));
        if (requiredArchitecture != null && !architectures.contains(requiredArchitecture)) {
            throw invalid(binary, "Framework binary does not contain required architecture " + requiredArchitecture + "; found " + architectures);
        }
        if (!advertised.isEmpty() && !advertised.equals(architectures)) {
            throw invalid(binary, "XCFramework SupportedArchitectures " + advertised + " differ from binary architectures " + architectures);
        }
        for (String architecture : architectures) {
            if (platformIds.contains("IOSSIMULATOR") && !Set.of("arm64", "x86_64").contains(architecture)) {
                throw invalid(binary, "Unsupported architecture in iOS simulator framework: " + architecture);
            }
            String output = run(binary, "otool", "-arch", architecture, "-l", binary.toString());
            int objects = 0;
            int verifiedObjects = 0;
            boolean buildVersion = false;
            for (String line : output.lines().map(String::strip).toList()) {
                if (line.equals("Load command 0")) objects++;
                if (line.startsWith("cmd ")) buildVersion = line.equals("cmd LC_BUILD_VERSION");
                if (buildVersion && line.startsWith("platform ")) {
                    String observedPlatform = line.substring("platform ".length()).strip();
                    if (!platformIds.contains(observedPlatform)) {
                        throw invalid(binary, "Binary architecture " + architecture + " is not built for " + platformDescription + " (LC_BUILD_VERSION platform " + observedPlatform + ")");
                    }
                    verifiedObjects++;
                    buildVersion = false;
                }
            }
            if (objects == 0 || objects != verifiedObjects) {
                throw invalid(binary, "Could not establish " + platformDescription + " platform for every Mach-O object in architecture " + architecture
                        + ". Rebuild with a current Xcode toolchain.");
            }
        }
        return Set.copyOf(architectures);
    }

    private static String run(Path binary, String... args) throws IOException {
        Path output = Files.createTempFile("bridgeguard-binary-", ".txt");
        try {
            var command = new java.util.ArrayList<String>();
            command.add("/usr/bin/xcrun");
            command.addAll(List.of(args));
            ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile());
            builder.environment().put("LC_ALL", "C");
            Process process = builder.start();
            try {
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw invalid(binary, args[0] + " binary inspection timed out. Check the selected Xcode toolchain.");
                }
            } catch (InterruptedException interrupted) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted during framework binary inspection", interrupted);
            }
            String text = Files.readString(output);
            if (process.exitValue() != 0) {
                throw invalid(binary, args[0] + " binary inspection failed: " + text.strip());
            }
            return text;
        } finally {
            Files.deleteIfExists(output);
        }
    }

    private static ResolutionException invalid(Path binary, String message) {
        return new ResolutionException(INVALID_ARTIFACT, message + ": " + binary);
    }
}
