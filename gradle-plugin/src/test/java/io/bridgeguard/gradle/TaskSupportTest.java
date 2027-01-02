package io.bridgeguard.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.logging.Logging;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.Assert.*;

public class TaskSupportTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    static final String KINDS = "\"CLASS\",\"PROTOCOL\",\"ENUM\",\"ENUM_CASE\",\"FUNCTION\",\"METHOD\",\"INITIALIZER\",\"PROPERTY\",\"STRUCT\",\"TYPE_ALIAS\"";

    static String declaration(String identity, String name) {
        return """
                {"identity":"%s","kind":"CLASS","name":"%s","open":false,
                 "availability":{"introduced":"15.0","unavailable":false}}
                """.formatted(identity, name);
    }

    static String snapshot(String completeKinds, String... declarations) {
        return """
                {"schemaVersion":1,"module":"Sample",
                 "target":{"platform":"ios","variant":"simulator","architecture":"arm64"},
                 "extraction":{"method":"test","identityScheme":"test","completeKinds":[%s],"toolchain":{}},
                 "declarations":[%s]}
                """.formatted(completeKinds, String.join(",", declarations));
    }

    private Path compare(String baseline, String candidate, TaskSupport.Mode mode, boolean failOnInconclusive,
                         boolean shouldFail) throws Exception {
        Path project = temp.newFolder().toPath();
        Path oldSnapshot = project.resolve("baseline.json");
        Path newSnapshot = project.resolve("candidate.json");
        Path report = project.resolve("report.json");
        Files.writeString(oldSnapshot, baseline);
        Files.writeString(newSnapshot, candidate);
        List<String> args = List.of("compare", "--baseline", oldSnapshot.toString(), "--candidate", newSnapshot.toString(),
                "--coverage", "strict", "--report", report.toString(), "--format", "json");
        if (shouldFail) {
            assertThrows(GradleException.class, () -> TaskSupport.invoke(args, report, mode, failOnInconclusive, Logging.getLogger(getClass())));
        } else {
            TaskSupport.invoke(args, report, mode, failOnInconclusive, Logging.getLogger(getClass()));
        }
        assertTrue("Comparison must leave its report even if verification fails", Files.isRegularFile(report));
        return report;
    }

    @Test public void verificationAlwaysRejectsConfirmedBreakEvenWithInconclusiveObservations() throws Exception {
        String baseline = snapshot("", declaration("1", "Before"), declaration("2", "UnknownRemoval"));
        String candidate = snapshot("", declaration("1", "After"));
        for (boolean failOnInconclusive : new boolean[]{false, true}) {
            Path report = compare(baseline, candidate, TaskSupport.Mode.CHECK, failOnInconclusive, true);
            String findings = Files.readString(report);
            assertTrue(findings.contains("\"structuralStatus\": \"BREAKING\""));
            assertTrue(findings.contains("\"severity\": \"UNKNOWN\""));
        }
    }

    @Test public void neitherPolicyAllowsUnresolvedRemoval() throws Exception {
        String baseline = snapshot("", declaration("1", "Before"));
        String candidate = snapshot("");
        for (boolean failOnInconclusive : new boolean[]{false, true}) {
            String report = Files.readString(compare(baseline, candidate, TaskSupport.Mode.CHECK,
                    failOnInconclusive, true));
            assertTrue(report.contains("\"structuralStatus\": \"INCONCLUSIVE\""));
            assertTrue(report.contains("\"acceptedUnchangedObservations\": false"));
            assertTrue(report.contains("\"policyVerdict\": \"REVIEW\""));
            assertTrue(report.contains("\"coverageOnly\": false"));
        }
    }

    @Test public void equalIncompleteCoverageRequiresReviewUnderBothPolicies() throws Exception {
        String unchanged = snapshot("", declaration("1", "Before"));
        for (boolean failOnInconclusive : new boolean[]{false, true}) {
            String report = Files.readString(compare(unchanged, unchanged, TaskSupport.Mode.CHECK,
                    failOnInconclusive, true));
            assertTrue(report.contains("\"structuralStatus\": \"INCONCLUSIVE\""));
            assertTrue(report.contains("\"coverageOnly\": false"));
            assertTrue(report.contains("\"policyVerdict\": \"REVIEW\""));
        }
    }

    @Test public void compatibleResultPassesEveryPolicy() throws Exception {
        String unchanged = snapshot(KINDS, declaration("1", "Before"));
        for (boolean failOnInconclusive : new boolean[]{false, true}) {
            String report = Files.readString(compare(unchanged, unchanged, TaskSupport.Mode.CHECK, failOnInconclusive, false));
            assertTrue(report.contains("\"structuralStatus\": \"COMPATIBLE\""));
        }
    }

    @Test public void reportPathAliasesAreRejectedBeforeWriting() throws Exception {
        Path approved = temp.newFile("approved.json").toPath();
        Files.writeString(approved, "approved");
        Path alias = approved.resolveSibling("hardlink.json");
        Files.createLink(alias, approved);
        assertThrows(GradleException.class, () -> TaskSupport.safeOutput(alias, approved));
        assertEquals("approved", Files.readString(approved));
        Path symlink = approved.resolveSibling("symlink.json");
        Files.createSymbolicLink(symlink, approved);
        assertThrows(GradleException.class, () -> TaskSupport.safeOutput(symlink, approved));
    }

    @Test public void reportOnlyAllowsStructuralFindingsButStillRejectsExecutionFailure() throws Exception {
        String baseline = snapshot("", declaration("1", "Before"));
        String renamed = snapshot("", declaration("1", "After"));
        String missing = snapshot("");
        for (boolean failOnInconclusive : new boolean[]{false, true}) {
            compare(baseline, renamed, TaskSupport.Mode.REPORT_ONLY, failOnInconclusive, false);
            compare(baseline, missing, TaskSupport.Mode.REPORT_ONLY, failOnInconclusive, false);
            String unchanged = Files.readString(compare(baseline, baseline, TaskSupport.Mode.REPORT_ONLY, failOnInconclusive, false));
            assertTrue(unchanged.contains("\"policyVerdict\": \"REVIEW\""));
        }
        Path stale = temp.newFile("stale.json").toPath();
        for (TaskSupport.Mode mode : TaskSupport.Mode.values()) {
            for (boolean failOnInconclusive : new boolean[]{false, true}) {
                Files.writeString(stale, "old report");
                assertThrows(GradleException.class, () -> TaskSupport.invoke(List.of("invalid-command"), stale,
                        mode, failOnInconclusive, Logging.getLogger(getClass())));
                assertFalse("Execution failure must not leave stale output", Files.exists(stale));
            }
        }
    }
}
