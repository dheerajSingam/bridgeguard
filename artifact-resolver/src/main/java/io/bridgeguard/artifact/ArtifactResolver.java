package io.bridgeguard.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolves the public Objective-C entry points of an Apple framework. */
public final class ArtifactResolver {
    public enum Failure {
        INVALID_ARTIFACT,
        MALFORMED_METADATA,
        MISSING_SLICE,
        UNSUPPORTED_ARTIFACT,
        UNSUPPORTED_METADATA,
        MISSING_DECLARATIONS
    }

    public static final class ResolutionException extends IOException {
        private static final long serialVersionUID = 1L;
        private final Failure failure;

        public ResolutionException(Failure failure, String message) {
            super(message);
            this.failure = failure;
        }

        public ResolutionException(Failure failure, String message, Throwable cause) {
            super(message, cause);
            this.failure = failure;
        }

        public Failure failure() {
            return failure;
        }
    }

    public record Target(String platform, String variant, String architecture) {
        public static final Target IOS_SIMULATOR_ARM64 = new Target("ios", "simulator", "arm64");
    }

    public enum TargetEvidence {
        XCFRAMEWORK_METADATA,
        FRAMEWORK_PLATFORM_METADATA,
        UNVERIFIED
    }

    /**
     * The target is the requested target. TargetEvidence records whether bundle
     * metadata establishes its availability. Available framework binaries are checked
     * against the selected architecture and platform using Xcode tools.
     */
    public record ResolvedFramework(
            Path artifact,
            Path framework,
            String moduleName,
            Path moduleMap,
            List<Path> publicHeaders,
            Target target,
            TargetEvidence targetEvidence,
            List<String> warnings) {
        public ResolvedFramework {
            publicHeaders = List.copyOf(publicHeaders);
            warnings = List.copyOf(warnings);
        }

        public ResolvedFramework(Path artifact, Path framework, String moduleName, Path moduleMap,
                                 List<Path> publicHeaders, Target target, TargetEvidence targetEvidence) {
            this(artifact, framework, moduleName, moduleMap, publicHeaders, target, targetEvidence, List.of());
        }

        public Path frameworkSearchPath() {
            return framework.getParent();
        }
    }

    public ResolvedFramework resolve(Path artifact, Target target) throws ResolutionException {
        if (!Target.IOS_SIMULATOR_ARM64.equals(target)) {
            throw new ResolutionException(Failure.UNSUPPORTED_ARTIFACT, "Unsupported target: " + target);
        }
        if (artifact == null || !Files.isDirectory(artifact)) {
            throw new ResolutionException(Failure.INVALID_ARTIFACT, "Artifact directory not found: " + artifact);
        }
        try {
            Path root = artifact.toRealPath();
            String fileName = artifact.getFileName() == null ? "" : artifact.getFileName().toString();
            if (fileName.endsWith(".framework")) {
                return resolveFramework(root, root, target, Set.of(), null, false);
            }
            if (fileName.endsWith(".xcframework")) {
                Slice slice = selectSlice(root, target);
                return resolveFramework(root, slice.framework(), target, slice.architectures(), slice.binary(), true);
            }
            throw new ResolutionException(Failure.UNSUPPORTED_ARTIFACT,
                    "Expected a .framework or .xcframework directory: " + artifact);
        } catch (ResolutionException error) {
            throw error;
        } catch (IOException | InvalidPathException error) {
            throw new ResolutionException(Failure.INVALID_ARTIFACT,
                    "Cannot read artifact " + artifact + ": " + error.getMessage(), error);
        }
    }

    private record Slice(Path framework, Set<String> architectures, Path binary) {}

    private Slice selectSlice(Path root, Target target) throws IOException {
        Path metadata = containedFile(root, "Info.plist", Failure.MALFORMED_METADATA);
        Map<String, Object> plist = XmlPlist.read(metadata);
        if (!(plist.get("AvailableLibraries") instanceof List<?> libraries) || libraries.isEmpty()) {
            throw malformed(metadata, "AvailableLibraries must be a nonempty array");
        }
        List<Map<?, ?>> matching = new ArrayList<>();
        var identifiers = new HashSet<String>();
        for (Object entry : libraries) {
            if (!(entry instanceof Map<?, ?> library)) {
                throw malformed(metadata, "Each AvailableLibraries entry must be a dictionary");
            }
            String identifier = requiredString(library, "LibraryIdentifier", metadata);
            if (identifier.contains("/") || identifier.contains("\\")
                    || identifier.equals(".") || identifier.equals("..") || !identifiers.add(identifier)) {
                throw malformed(metadata, "Invalid or duplicate LibraryIdentifier: " + identifier);
            }
            requiredString(library, "LibraryPath", metadata);
            String platform = requiredString(library, "SupportedPlatform", metadata);
            String variant = library.containsKey("SupportedPlatformVariant")
                    ? requiredString(library, "SupportedPlatformVariant", metadata) : "";
            if (!(library.get("SupportedArchitectures") instanceof List<?> architectures)
                    || architectures.isEmpty()
                    || architectures.stream().anyMatch(value -> !(value instanceof String string) || string.isBlank())) {
                throw malformed(metadata, "SupportedArchitectures must be a nonempty string array");
            }
            if (target.platform().equals(platform) && target.variant().equals(variant)
                    && architectures.contains(target.architecture())) {
                matching.add(library);
            }
        }
        if (matching.isEmpty()) {
            throw new ResolutionException(Failure.MISSING_SLICE,
                    "No XCFramework slice for ios-simulator-arm64: " + root);
        }
        if (matching.size() != 1) {
            throw malformed(metadata, "Several XCFramework slices match ios-simulator-arm64");
        }
        Map<?, ?> library = matching.get(0);
        Path slice = containedDirectory(root, requiredString(library, "LibraryIdentifier", metadata),
                Failure.INVALID_ARTIFACT);
        String libraryPath = requiredString(library, "LibraryPath", metadata);
        if (!libraryPath.endsWith(".framework")) {
            throw new ResolutionException(Failure.UNSUPPORTED_ARTIFACT,
                    "XCFramework slice is not a .framework: " + libraryPath);
        }
        Set<String> architectures = new HashSet<>();
        for (Object architecture : (List<?>) library.get("SupportedArchitectures")) {
            if (!architectures.add((String) architecture)) {
                throw malformed(metadata, "Duplicate SupportedArchitectures entry: " + architecture);
            }
        }
        Path framework = containedDirectory(slice, libraryPath, Failure.INVALID_ARTIFACT);
        Path binary = library.containsKey("BinaryPath")
                ? containedFile(slice, requiredString(library, "BinaryPath", metadata), Failure.INVALID_ARTIFACT) : null;
        if (binary != null && !binary.startsWith(framework)) {
            throw malformed(metadata, "BinaryPath does not identify a binary inside the selected framework");
        }
        return new Slice(framework, architectures, binary);
    }

    private ResolvedFramework resolveFramework(
            Path artifact, Path framework, Target target, Set<String> advertised, Path advertisedBinary, boolean xcframework) throws IOException {
        TargetEvidence evidence = xcframework ? TargetEvidence.XCFRAMEWORK_METADATA : TargetEvidence.UNVERIFIED;
        var warnings = new ArrayList<String>();
        Path metadata = framework.resolve("Info.plist");
        Map<String, Object> plist = Map.of();
        if (Files.exists(metadata, LinkOption.NOFOLLOW_LINKS)) {
            metadata = containedFile(framework, "Info.plist", Failure.MALFORMED_METADATA);
            plist = XmlPlist.read(metadata);
        }
        String frameworkName = framework.getFileName().toString().replaceFirst("\\.framework$", "");
        String executable = plist.containsKey("CFBundleExecutable")
                ? requiredString(plist, "CFBundleExecutable", metadata)
                : frameworkName;
        // Header-only inputs are retained for structural compiler probes. A declared
        // executable must exist, and a present binary must corroborate its actual target.
        Set<String> actual = Set.of();
        if (plist.containsKey("CFBundleExecutable") || advertisedBinary != null
                || Files.exists(framework.resolve(executable), LinkOption.NOFOLLOW_LINKS)) {
            Path binary = containedFile(framework, executable, Failure.INVALID_ARTIFACT);
            if (advertisedBinary != null && !binary.equals(advertisedBinary)) {
                throw malformed(metadata, "XCFramework BinaryPath and framework executable disagree");
            }
            actual = BinaryTarget.verifySimulator(binary, advertised, target.architecture());
        }
        if (advertised.size() > 1 && actual.isEmpty()) {
            throw new ResolutionException(Failure.INVALID_ARTIFACT,
                    "Multi-architecture XCFramework slice requires an actual framework binary to verify architecture and platform: " + framework);
        }
        boolean platformMismatch = false;
        boolean hasPlatformMetadata = false;
        if (plist.containsKey("CFBundleSupportedPlatforms")) {
            if (!(plist.get("CFBundleSupportedPlatforms") instanceof List<?> platforms)
                    || platforms.isEmpty()
                    || platforms.stream().anyMatch(value -> !(value instanceof String))) {
                throw malformed(metadata, "CFBundleSupportedPlatforms must be a nonempty string array");
            }
            platformMismatch = !platforms.contains("iPhoneSimulator") || platforms.contains("iPhoneOS");
            hasPlatformMetadata = true;
        }
        if (plist.containsKey("DTPlatformName")) {
            String platform = requiredString(plist, "DTPlatformName", metadata);
            platformMismatch |= !platform.equals("iphonesimulator");
            hasPlatformMetadata = true;
        }
        if (platformMismatch) {
            // Merge tools can preserve the wrong thin bundle's plist. Only accept this
            // narrow case when the distributed XCFramework and every actual architecture
            // agree on iOS simulator. Do not reinterpret an unverified/device binary.
            if (xcframework && actual.equals(Set.of("arm64", "x86_64"))) {
                warnings.add("Embedded framework Info.plist has conflicting platform metadata; the XCFramework metadata and both actual binary architectures establish iOS simulator support. Correct the embedded Info.plist when distributing this framework: " + metadata);
            } else {
                throw new ResolutionException(xcframework ? Failure.MALFORMED_METADATA : Failure.MISSING_SLICE,
                        "Framework metadata does not consistently indicate an iOS simulator: " + metadata
                                + ". Verify the selected slice and rebuild or correct the bundle metadata.");
            }
        }
        if (!xcframework && hasPlatformMetadata) evidence = TargetEvidence.FRAMEWORK_PLATFORM_METADATA;
        Path modulesDirectory = containedDirectory(framework, "Modules", Failure.MISSING_DECLARATIONS);
        try (var modules = Files.walk(modulesDirectory)) {
            if (modules.anyMatch(path -> path.getFileName().toString().endsWith(".swiftmodule")
                    || path.getFileName().toString().endsWith(".swiftinterface"))) {
                throw new ResolutionException(Failure.UNSUPPORTED_METADATA,
                        "Framework contains native Swift module artifacts. SKIE-generated Swift wrappers and direct Swift export are unsupported; BridgeGuard currently verifies conventional Kotlin/Native Objective-C exports: " + modulesDirectory);
            }
        }
        Path moduleMap = containedFile(framework, "Modules/module.modulemap", Failure.MISSING_DECLARATIONS);
        ModuleMap.PublicModule module = ModuleMap.read(moduleMap);
        List<Path> headers = new ArrayList<>();
        Path headerDirectory = containedDirectory(framework, "Headers", Failure.MISSING_DECLARATIONS);
        for (String name : module.headers()) {
            Path header = containedFile(headerDirectory, name, Failure.MISSING_DECLARATIONS);
            if (!headers.contains(header)) {
                headers.add(header);
            }
        }
        headers.sort(Path::compareTo);
        return new ResolvedFramework(artifact, framework, module.name(), moduleMap, headers, target, evidence, warnings);
    }

    private static String requiredString(Map<?, ?> dictionary, String key, Path source) throws ResolutionException {
        if (!(dictionary.get(key) instanceof String value) || value.isBlank()) {
            throw malformed(source, key + " must be a nonempty string");
        }
        return value;
    }

    private static ResolutionException malformed(Path source, String message) {
        return new ResolutionException(Failure.MALFORMED_METADATA, message + ": " + source);
    }

    private static Path containedDirectory(Path root, String relative, Failure failure) throws IOException {
        Path path = contained(root, relative, failure);
        if (!Files.isDirectory(path)) {
            throw new ResolutionException(failure, "Expected directory: " + path);
        }
        return path;
    }

    private static Path containedFile(Path root, String relative, Failure failure) throws IOException {
        Path path = contained(root, relative, failure);
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new ResolutionException(failure, "Expected readable file: " + path);
        }
        return path;
    }

    private static Path contained(Path root, String relative, Failure failure) throws IOException {
        Path relativePath = Path.of(relative);
        if (relativePath.isAbsolute() || relativePath.toString().isEmpty()) {
            throw new ResolutionException(failure, "Expected relative artifact path: " + relative);
        }
        for (Path component : relativePath) {
            if (component.toString().equals("..")) {
                throw new ResolutionException(failure, "Parent traversal in artifact path: " + relative);
            }
        }
        Path path = root.resolve(relativePath).normalize();
        if (!Files.exists(path)) {
            throw new ResolutionException(failure, "Required artifact path is missing: " + path);
        }
        Path real = path.toRealPath();
        if (!real.startsWith(root)) {
            throw new ResolutionException(failure, "Artifact path escapes bundle: " + path);
        }
        return real;
    }
}
