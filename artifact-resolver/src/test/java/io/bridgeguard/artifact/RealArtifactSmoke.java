package io.bridgeguard.artifact;

import java.nio.file.Path;

/** Checks that a compiler-built probe framework is resolvable using its actual metadata. */
public final class RealArtifactSmoke {
    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2) {
            throw new IllegalArgumentException("Expected a framework or XCFramework path and optional module name");
        }
        String module = args.length == 2 ? args[1] : "BridgeSample";
        var resolved = new ArtifactResolver().resolve(
                Path.of(args[0]), ArtifactResolver.Target.IOS_SIMULATOR_ARM64);
        if (!resolved.moduleName().equals(module) || resolved.publicHeaders().size() != 1
                || !resolved.publicHeaders().get(0).getFileName().toString().equals(module + ".h")) {
            throw new AssertionError("Unexpected probe module: " + resolved);
        }
        System.out.println("Resolved actual artifact: " + resolved.moduleName());
        System.out.println("Framework: " + resolved.framework());
        System.out.println("Header: " + resolved.publicHeaders().get(0));
        System.out.println("Target evidence: " + resolved.targetEvidence());
        for (String warning : resolved.warnings()) System.out.println("Warning: " + warning);
    }
}
