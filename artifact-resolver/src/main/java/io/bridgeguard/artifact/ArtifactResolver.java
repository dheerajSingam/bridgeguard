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
        private final Set<Target> availableTargets;
        private final Set<Target> verifiedTargets;
        private final Set<Target> advertisedTargets;

        public ResolutionException(Failure failure, String message) {
            super(message);
            this.failure = failure;
            this.availableTargets = null;
            this.verifiedTargets = Set.of();
            this.advertisedTargets = null;
        }

        public ResolutionException(Failure failure, String message, Throwable cause) {
            super(message, cause);
            this.failure = failure;
            this.availableTargets = null;
            this.verifiedTargets = Set.of();
            this.advertisedTargets = null;
        }

        private ResolutionException(Failure failure, String message, Set<Target> availableTargets,
                                    Set<Target> verifiedTargets, Set<Target> advertisedTargets) {
            super(message);
            this.failure = failure;
            this.availableTargets = availableTargets == null ? null : Set.copyOf(availableTargets);
            this.verifiedTargets = Set.copyOf(verifiedTargets);
            this.advertisedTargets = Set.copyOf(advertisedTargets);
        }

        /** Complete verified alternate target inventory, if the requested slice is absent. */
        public Set<Target> availableTargets() {
            return availableTargets;
        }

        /** Independently verified alternate binary targets, even for a partially validated distribution. */
        public Set<Target> verifiedTargets() { return verifiedTargets; }

        /** Complete metadata inventory, if parsed; an unverified advertised entry does not prove support. */
        public Set<Target> advertisedTargets() { return advertisedTargets; }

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
     * metadata claims its availability. availableTargets is a complete set only when
     * every distributed slice has verified binary platform and architecture evidence.
     * A null set indicates incomplete or unavailable evidence.
     */
    public record ResolvedFramework(
            Path artifact,
            Path framework,
            String moduleName,
            Path moduleMap,
            List<Path> publicHeaders,
            Target target,
            TargetEvidence targetEvidence,
            List<String> warnings,
            Set<Target> availableTargets,
            Path binary,
            Set<Target> verifiedTargets,
            Set<Target> advertisedTargets) {
        public ResolvedFramework {
            publicHeaders = List.copyOf(publicHeaders);
            warnings = List.copyOf(warnings);
            availableTargets = availableTargets == null ? null : Set.copyOf(availableTargets);
            verifiedTargets = Set.copyOf(verifiedTargets);
            advertisedTargets = advertisedTargets == null ? null : Set.copyOf(advertisedTargets);
        }

        public ResolvedFramework(Path artifact, Path framework, String moduleName, Path moduleMap,
                                 List<Path> publicHeaders, Target target, TargetEvidence targetEvidence, List<String> warnings,
                                 Set<Target> availableTargets) {
            this(artifact, framework, moduleName, moduleMap, publicHeaders, target, targetEvidence, warnings,
                    availableTargets, null, availableTargets == null ? Set.of() : availableTargets, availableTargets);
        }

        public ResolvedFramework(Path artifact, Path framework, String moduleName, Path moduleMap,
                                 List<Path> publicHeaders, Target target, TargetEvidence targetEvidence) {
            this(artifact, framework, moduleName, moduleMap, publicHeaders, target, targetEvidence, List.of(), null);
        }

        public ResolvedFramework(Path artifact, Path framework, String moduleName, Path moduleMap,
                                 List<Path> publicHeaders, Target target, TargetEvidence targetEvidence, List<String> warnings) {
            this(artifact, framework, moduleName, moduleMap, publicHeaders, target, targetEvidence, warnings, null);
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
                return resolveXCFramework(root, target);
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

    private record Slice(String identifier, String platform, String variant, Set<String> architectures,
                         String libraryPath, String binaryPath) {
        Set<Target> targets() {
            var targets = new HashSet<Target>();
            for (String architecture : architectures) targets.add(new Target(platform, variant, architecture));
            return targets;
        }
    }

    private ResolvedFramework resolveXCFramework(Path root, Target target) throws IOException {
        Path metadata = containedFile(root, "Info.plist", Failure.MALFORMED_METADATA);
        Map<String, Object> plist = XmlPlist.read(metadata);
        if (!(plist.get("AvailableLibraries") instanceof List<?> libraries) || libraries.isEmpty()) {
            throw malformed(metadata, "AvailableLibraries must be a nonempty array");
        }
        List<Slice> slices = new ArrayList<>();
        var advertisedTargets = new HashSet<Target>();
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
            String libraryPath = requiredString(library, "LibraryPath", metadata);
            String platform = requiredString(library, "SupportedPlatform", metadata);
            String variant = library.containsKey("SupportedPlatformVariant")
                    ? requiredString(library, "SupportedPlatformVariant", metadata) : "";
            if (!(library.get("SupportedArchitectures") instanceof List<?> architectures)
                    || architectures.isEmpty()
                    || architectures.stream().anyMatch(value -> !(value instanceof String string) || string.isBlank())) {
                throw malformed(metadata, "SupportedArchitectures must be a nonempty string array");
            }
            Set<String> advertised = new HashSet<>();
            for (Object architecture : architectures) {
                if (!advertised.add((String) architecture)) {
                    throw malformed(metadata, "Duplicate SupportedArchitectures entry: " + architecture);
                }
            }
            Slice slice = new Slice(identifier, platform, variant, advertised, libraryPath,
                    library.containsKey("BinaryPath") ? requiredString(library, "BinaryPath", metadata) : null);
            for (Target advertisedTarget : slice.targets()) {
                if (!advertisedTargets.add(advertisedTarget)) {
                    throw malformed(metadata, "Several XCFramework slices match " + advertisedTarget);
                }
            }
            slices.add(slice);
        }
        Slice selected = slices.stream().filter(slice -> slice.targets().contains(target)).findFirst().orElse(null);
        ResolvedFramework framework = null;
        if (selected != null) {
            Path directory = sliceFramework(root, selected);
            framework = resolveFramework(root, directory, target, selected.architectures(),
                    sliceBinary(root, selected, directory), true);
        }
        Set<Target> available = new HashSet<>();
        var warnings = new ArrayList<String>();
        boolean complete = true;
        for (Slice slice : slices) {
            if (slice == selected) {
                if (framework.availableTargets() == null) {
                    complete = false;
                    warnings.add("Selected XCFramework slice has no binary target evidence; complete distribution target coverage cannot be established.");
                }
                available.addAll(framework.verifiedTargets());
                continue;
            }
            try {
                Path directory = sliceFramework(root, slice);
                Path advertisedBinary = sliceBinary(root, slice, directory);
                Path innerMetadata = directory.resolve("Info.plist");
                Map<String, Object> inner = Files.exists(innerMetadata)
                        ? XmlPlist.read(containedFile(directory, "Info.plist", Failure.MALFORMED_METADATA)) : Map.of();
                Path binary = frameworkBinary(directory, innerMetadata, inner, advertisedBinary);
                if (binary == null || !BinaryTarget.supportsPlatform(slice.platform(), slice.variant())) {
                    complete = false;
                    warnings.add("Cannot verify advertised XCFramework target inventory for slice " + slice.identifier()
                            + ": missing binary evidence or unsupported platform. Rebuild or inspect the distribution.");
                    continue;
                }
                BinaryTarget.verify(binary, slice.architectures(), null, slice.platform(), slice.variant());
                available.addAll(slice.targets());
            } catch (IOException | InvalidPathException error) {
                if (Thread.currentThread().isInterrupted()) throw error;
                complete = false;
                warnings.add("Cannot verify advertised XCFramework slice " + slice.identifier() + ": " + error.getMessage());
            }
        }
        Set<Target> completeTargets = complete ? Set.copyOf(available) : null;
        if (selected == null) {
            throw new ResolutionException(Failure.MISSING_SLICE,
                    "No XCFramework slice for ios-simulator-arm64: " + root
                            + (warnings.isEmpty() ? "" : ". " + String.join("; ", warnings)), completeTargets, available, advertisedTargets);
        }
        warnings.addAll(framework.warnings());
        return new ResolvedFramework(framework.artifact(), framework.framework(), framework.moduleName(),
                framework.moduleMap(), framework.publicHeaders(), target, framework.targetEvidence(), warnings, completeTargets,
                framework.binary(), available, advertisedTargets);
    }

    private Path sliceFramework(Path root, Slice slice) throws IOException {
        Path directory = containedDirectory(root, slice.identifier(), Failure.INVALID_ARTIFACT);
        if (!slice.libraryPath().endsWith(".framework")) {
            throw new ResolutionException(Failure.UNSUPPORTED_ARTIFACT,
                    "XCFramework slice is not a .framework: " + slice.libraryPath());
        }
        return containedDirectory(directory, slice.libraryPath(), Failure.INVALID_ARTIFACT);
    }

    private Path sliceBinary(Path root, Slice slice, Path framework) throws IOException {
        if (slice.binaryPath() == null) return null;
        Path directory = containedDirectory(root, slice.identifier(), Failure.INVALID_ARTIFACT);
        Path binary = containedFile(directory, slice.binaryPath(), Failure.INVALID_ARTIFACT);
        if (!binary.startsWith(framework)) {
            throw malformed(root.resolve("Info.plist"), "BinaryPath does not identify a binary inside the framework");
        }
        return binary;
    }

    private Path frameworkBinary(Path framework, Path metadata, Map<String, Object> plist, Path advertisedBinary) throws IOException {
        String frameworkName = framework.getFileName().toString().replaceFirst("\\.framework$", "");
        if (!plist.containsKey("CFBundleExecutable") && advertisedBinary != null) return advertisedBinary;
        String executable = plist.containsKey("CFBundleExecutable")
                ? requiredString(plist, "CFBundleExecutable", metadata) : frameworkName;
        if (!plist.containsKey("CFBundleExecutable") && advertisedBinary == null
                && !Files.exists(framework.resolve(executable), LinkOption.NOFOLLOW_LINKS)) {
            // A framework with an unidentified native binary is not a header-only probe.
            // Require authoritative executable metadata before verifying its actual target.
            rejectUnidentifiedBinaries(framework);
            return null;
        }
        Path binary = containedFile(framework, executable, Failure.INVALID_ARTIFACT);
        if (advertisedBinary != null && !binary.equals(advertisedBinary)) {
            throw malformed(metadata, "XCFramework BinaryPath and framework executable disagree");
        }
        return binary;
    }

    private static void rejectUnidentifiedBinaries(Path framework) throws IOException {
        // The fallback only applies to header-only probes. Inspect real files without
        // following directory symlinks, including native payloads in nested directories.
        try (var paths = Files.walk(framework)) {
            var files = paths.filter(Files::isRegularFile).iterator();
            while (files.hasNext()) {
                Path file = files.next();
                byte[] prefix;
                try (var input = Files.newInputStream(file)) {
                    prefix = input.readNBytes(8);
                }
                if (hasNativeBinaryMagic(prefix)) {
                    throw new ResolutionException(Failure.INVALID_ARTIFACT,
                            "Framework contains an unidentified native binary: " + file
                                    + ". Supply CFBundleExecutable or XCFramework BinaryPath metadata identifying the executable.");
                }
            }
        } catch (java.io.UncheckedIOException error) {
            throw error.getCause();
        }
    }

    private static boolean hasNativeBinaryMagic(byte[] prefix) {
        if (prefix.length >= 4) {
            // Mach-O 32/64-bit and fat binaries, in both byte orders.
            int magic = java.nio.ByteBuffer.wrap(prefix).getInt();
            if (Set.of(0xfeedface, 0xcefaedfe, 0xfeedfacf, 0xcffaedfe,
                    0xcafebabe, 0xbebafeca, 0xcafebabf, 0xbfbafeca).contains(magic)) return true;
        }
        String archiveMagic = new String(prefix, java.nio.charset.StandardCharsets.US_ASCII);
        return archiveMagic.equals("!<arch>\n") || archiveMagic.equals("!<thin>\n");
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
        // Header-only inputs are retained for structural compiler probes. A declared
        // executable must exist, and a present binary must corroborate its actual target.
        Path binary = frameworkBinary(framework, metadata, plist, advertisedBinary);
        Set<String> actual = binary == null ? Set.of() : BinaryTarget.verify(binary, advertised,
                target.architecture(), target.platform(), target.variant());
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
        Set<Target> available = null;
        if (!actual.isEmpty()) {
            available = new HashSet<>();
            for (String architecture : actual) available.add(new Target(target.platform(), target.variant(), architecture));
        }
        return new ResolvedFramework(artifact, framework, module.name(), moduleMap, headers, target, evidence, warnings, available,
                binary, available == null ? Set.of() : available, available);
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
