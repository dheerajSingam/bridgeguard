package io.bridgeguard.gradle;

import io.bridgeguard.cli.BridgeGuardCli;
import org.gradle.api.GradleException;
import org.gradle.api.logging.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class TaskSupport {
    private TaskSupport() { }

    enum Mode { CHECK, REPORT_ONLY }

    static void safeOutput(Path output, Path... protectedPaths) throws IOException {
        Path resolved = output.toFile().getCanonicalFile().toPath();
        for (Path path : protectedPaths) {
            Path protectedPath = path.toFile().getCanonicalFile().toPath();
            if (resolved.startsWith(protectedPath) || protectedPath.startsWith(resolved)) {
                throw new GradleException("BridgeGuard output overlaps a protected input: " + output + " and " + path);
            }
        }
    }

    static void warnLegacyPolicy(boolean failOnBreakingChanges, Logger logger) {
        if (!failOnBreakingChanges) {
            logger.warn("BridgeGuard ignores failOnBreakingChanges=false for verification tasks. Confirmed breaking changes always fail. Use bridgeGuardReport to inspect structural findings without failing verification.");
        }
    }

    static void invoke(List<String> arguments, Path output, Mode mode,
                       boolean failOnInconclusive, Logger logger) throws IOException {
        // A failed invocation cannot accidentally leave a previous generated report or candidate as evidence.
        Files.deleteIfExists(output);
        int result = new BridgeGuardCli().run(arguments);
        if (result == 0 && Files.isRegularFile(output)) {
            return;
        }
        if (result == 1 && mode == Mode.REPORT_ONLY && Files.isRegularFile(output)) {
            logger.warn("BridgeGuard detected breaking changes; inspect {}.", output);
            return;
        }
        if (result == 3 && (mode == Mode.REPORT_ONLY || !failOnInconclusive) && Files.isRegularFile(output)) {
            logger.warn("BridgeGuard analysis is inconclusive; the configured policy allows this result. Inspect {}.", output);
            return;
        }
        String reason = switch (result) {
            case 1 -> "breaking changes";
            case 2 -> "an execution or configuration failure";
            case 3 -> "potential breaking changes or inconclusive coverage";
            default -> "missing output or unexpected exit status " + result;
        };
        throw new GradleException("BridgeGuard reported " + reason + ". Expected output: " + output);
    }
}
