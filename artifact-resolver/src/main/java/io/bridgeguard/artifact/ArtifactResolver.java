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
     * metadata establishes its availability. It does not verify Mach-O contents.
     */
    public record ResolvedFramework(
            Path artifact,
            Path framework,
            String moduleName,
            Path moduleMap,
            List<Path> publicHeaders,
            Target target,
            TargetEvidence targetEvidence) {
        public ResolvedFramework {
            publicHeaders = List.copyOf(publicHeaders);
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
                return resolveFramework(root, root, target, false);
            }
            if (fileName.endsWith(".xcframework")) {
                Path slice = selectSlice(root, target);
                return resolveFramework(root, slice, target, true);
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

    private Path selectSlice(Path root, Target target) throws IOException {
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
        return containedDirectory(slice, libraryPath, Failure.INVALID_ARTIFACT);
    }

    private ResolvedFramework resolveFramework(
            Path artifact, Path framework, Target target, boolean xcframework) throws IOException {
        TargetEvidence evidence = xcframework ? TargetEvidence.XCFRAMEWORK_METADATA : TargetEvidence.UNVERIFIED;
        if (Files.exists(framework.resolve("Info.plist"), LinkOption.NOFOLLOW_LINKS)) {
            Path metadata = containedFile(framework, "Info.plist", Failure.MALFORMED_METADATA);
            Map<String, Object> plist = XmlPlist.read(metadata);
            if (plist.containsKey("CFBundleSupportedPlatforms")) {
                if (!(plist.get("CFBundleSupportedPlatforms") instanceof List<?> platforms)
                        || platforms.isEmpty()
                        || platforms.stream().anyMatch(value -> !(value instanceof String))) {
                    throw malformed(metadata, "CFBundleSupportedPlatforms must be a nonempty string array");
                }
                if (!platforms.contains("iPhoneSimulator")) {
                    throw new ResolutionException(xcframework ? Failure.MALFORMED_METADATA : Failure.MISSING_SLICE,
                            "Framework metadata does not support iPhoneSimulator: " + metadata);
                }
                if (!xcframework) {
                    evidence = TargetEvidence.FRAMEWORK_PLATFORM_METADATA;
                }
            }
            if (plist.containsKey("DTPlatformName")) {
                String platform = requiredString(plist, "DTPlatformName", metadata);
                if (!platform.equals("iphonesimulator")) {
                    throw new ResolutionException(xcframework ? Failure.MALFORMED_METADATA : Failure.MISSING_SLICE,
                            "Framework DTPlatformName does not indicate an iOS simulator: " + metadata);
                }
                if (!xcframework) {
                    evidence = TargetEvidence.FRAMEWORK_PLATFORM_METADATA;
                }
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
        return new ResolvedFramework(artifact, framework, module.name(), moduleMap, headers, target, evidence);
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
