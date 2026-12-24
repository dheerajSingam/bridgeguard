package io.bridgeguard.artifact;

import java.nio.file.Path;

/** Checks that a compiler-built probe framework is resolvable using its actual metadata. */
public final class RealArtifactSmoke {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("Expected one framework or XCFramework path");
        }
        var resolved = new ArtifactResolver().resolve(
                Path.of(args[0]), ArtifactResolver.Target.IOS_SIMULATOR_ARM64);
        if (!resolved.moduleName().equals("BridgeSample") || resolved.publicHeaders().size() != 1
                || !resolved.publicHeaders().get(0).getFileName().toString().equals("BridgeSample.h")) {
            throw new AssertionError("Unexpected probe module: " + resolved);
        }
        System.out.println("Resolved actual artifact: " + resolved.moduleName());
        System.out.println("Framework: " + resolved.framework());
        System.out.println("Header: " + resolved.publicHeaders().get(0));
        System.out.println("Target evidence: " + resolved.targetEvidence());
    }
}
