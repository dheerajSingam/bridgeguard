package io.bridgeguard.gradle;

import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class BridgeGuardPluginTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private Path setup() throws Exception {
        Path project = temp.newFolder("fixture").toPath();
        Files.writeString(project.resolve("settings.gradle"), "rootProject.name = 'Sample'\n");
        Files.writeString(project.resolve("build.gradle"), """
                plugins { id 'io.github.dheerajsingam.bridgeguard' }
                bridgeGuard {
                    moduleName.set('Sample')
                }
                abstract class SampleFramework extends DefaultTask {
                    @OutputDirectory
                    abstract DirectoryProperty getFrameworkDir()
                    @Input
                    abstract Property<String> getMethodName()
                    @Input
                    abstract Property<Boolean> getExposeDependency()
                    @TaskAction
                    void createFramework() {
                        def fw = frameworkDir.get().asFile
                        new File(fw, 'Headers').mkdirs()
                        new File(fw, 'Modules').mkdirs()
                        def imports = getExposeDependency().get() ? '#import <Dependency/Dependency.h>\\n' : ''
                        def extraMethod = getExposeDependency().get() ? '- (BGDependency *)dependency;\\n' : ''
                        new File(fw, 'Headers/Sample.h').text = '#import <Foundation/Foundation.h>\\n' + imports + '@interface BGUser : NSObject\\n- (NSString *)' + methodName.get() + ';\\n' + extraMethod + '@end\\n'
                        new File(fw, 'Modules/module.modulemap').text = 'framework module Sample { umbrella header "Sample.h" export * }\\n'
                    }
                }
                tasks.register('linkReleaseFrameworkIosSimulatorArm64', SampleFramework) {
                    frameworkDir.set(layout.buildDirectory.dir('bin/iosSimulatorArm64/releaseFramework/Sample.framework'))
                    methodName.set('name')
                    exposeDependency.set(false)
                }
                """);
        return project;
    }

    private GradleRunner runner(Path project, String... args) {
        return GradleRunner.create().withProjectDir(project.toFile()).withPluginClasspath().withArguments(args);
    }

    @Test public void registersTasksWithoutRunningAppleTools() throws Exception {
        Path project = setup();
        var result = runner(project, "tasks", "--all", "--configuration-cache").build();
        for (String task : new String[]{"bridgeGuardDump", "bridgeGuardCheck", "bridgeGuardConsumerCheck", "bridgeGuardReport", "bridgeGuardUpdateBaseline"}) {
            assertTrue(result.getOutput(), result.getOutput().contains(task));
        }
        assertFalse(Files.exists(project.resolve("api/baseline.json")));
        assertFalse(Files.exists(project.resolve("build/bin/iosSimulatorArm64/releaseFramework/Sample.framework")));
    }

    @Test public void defaultModuleNameUsesKotlinFrameworkIdentifierSpelling() throws Exception {
        Path project = temp.newFolder("hyphenated").toPath();
        Files.writeString(project.resolve("settings.gradle"), "rootProject.name = 'shared-api'\n");
        Files.writeString(project.resolve("build.gradle"), """
                plugins { id 'io.github.dheerajsingam.bridgeguard' }
                assert bridgeGuard.moduleName.get() == 'shared_api'
                assert bridgeGuard.framework.get().asFile.name == 'shared_api.framework'
                """);
        runner(project, "tasks", "--all", "--configuration-cache").build();
    }

    @Test public void producerRunsAndOnlyExplicitUpdateWritesBaseline() throws Exception {
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Mac"));
        Path project = setup();
        var dump = runner(project, "bridgeGuardDump", "--configuration-cache").build();
        assertEquals(TaskOutcome.SUCCESS, dump.task(":linkReleaseFrameworkIosSimulatorArm64").getOutcome());
        assertTrue(Files.exists(project.resolve("build/bridgeguard/candidate.json")));
        Path baseline = project.resolve("api/baseline.json");
        assertFalse(Files.exists(baseline));
        runner(project, "bridgeGuardUpdateBaseline", "--configuration-cache").build();
        byte[] approved = Files.readAllBytes(baseline);
        runner(project, "bridgeGuardCheck", "--configuration-cache").build();
        assertArrayEquals(approved, Files.readAllBytes(baseline));
        assertTrue(Files.exists(project.resolve("build/reports/bridgeguard/check.json")));
        var repeat = runner(project, "bridgeGuardCheck", "--configuration-cache").build();
        assertTrue(repeat.getOutput(), repeat.getOutput().contains("Reusing configuration cache"));
        assertArrayEquals(approved, Files.readAllBytes(baseline));
        var report = Files.readString(project.resolve("build/reports/bridgeguard/check.json"));
        assertTrue(report.contains("\"acceptedUnchangedObservations\": true"));
        Files.writeString(project.resolve("build.gradle"), "\nbridgeGuard.strictCoverage.set(true)\n",
                java.nio.file.StandardOpenOption.APPEND);
        var strict = runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
        assertTrue(strict.getOutput(), strict.getOutput().contains("inconclusive coverage"));
        assertArrayEquals(approved, Files.readAllBytes(baseline));
    }

    @Test public void missingProducerRejectsExistingArtifact() throws Exception {
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Mac"));
        Path project = setup();
        runner(project, "linkReleaseFrameworkIosSimulatorArm64").build();
        Files.writeString(project.resolve("build.gradle"), "\nbridgeGuard.frameworkBuildTask.set('missingProducer')\n",
                java.nio.file.StandardOpenOption.APPEND);
        var result = runner(project, "bridgeGuardDump").buildAndFail();
        assertTrue(result.getOutput(), result.getOutput().contains("is missing or declares no outputs"));
        assertFalse(Files.exists(project.resolve("build/bridgeguard/candidate.json")));
    }

    @Test public void breakingCheckCannotBeDisabledButReportRemainsAvailable() throws Exception {
        Path project = setup();
        Files.createDirectories(project.resolve("api"));
        Files.writeString(project.resolve("api/baseline.json"),
                TaskSupportTest.snapshot("", TaskSupportTest.declaration("1", "Before")));
        Files.writeString(project.resolve("candidate.json"),
                TaskSupportTest.snapshot("", TaskSupportTest.declaration("1", "After")));
        Files.writeString(project.resolve("build.gradle"), """
                bridgeGuard {
                    failOnBreakingChanges.set(false)
                    failOnInconclusive.set(false)
                }
                tasks.named('bridgeGuardCheck') { candidate.set(layout.projectDirectory.file('candidate.json')) }
                tasks.named('bridgeGuardReport') { candidate.set(layout.projectDirectory.file('candidate.json')) }
                """, java.nio.file.StandardOpenOption.APPEND);
        var failed = runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
        assertTrue(failed.getOutput(), failed.getOutput().contains("confirmed breaking changes always fail") ||
                failed.getOutput().contains("Confirmed breaking changes always fail"));
        assertTrue(failed.getOutput(), failed.getOutput().contains("reported breaking changes"));
        assertTrue(Files.readString(project.resolve("build/reports/bridgeguard/check.json")).contains("\"structuralStatus\": \"BREAKING\""));
        runner(project, "bridgeGuardReport", "--configuration-cache").build();
        assertTrue(Files.readString(project.resolve("build/reports/bridgeguard/report.json")).contains("\"structuralStatus\": \"BREAKING\""));
    }

    @Test public void missingApprovedBaselineExplainsHowToMigrate() throws Exception {
        Path project = setup();
        Files.writeString(project.resolve("candidate.json"),
                TaskSupportTest.snapshot("", TaskSupportTest.declaration("1", "Candidate")));
        Files.writeString(project.resolve("build.gradle"), """
                tasks.named('bridgeGuardCheck') { candidate.set(layout.projectDirectory.file('candidate.json')) }
                """, java.nio.file.StandardOpenOption.APPEND);
        var result = runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
        assertTrue(result.getOutput(), result.getOutput().contains("Approved baseline is missing or unreadable"));
        assertTrue(result.getOutput(), result.getOutput().contains("approved historical framework"));
        assertFalse(Files.exists(project.resolve("api/baseline.json")));
    }

    @Test public void configuredContractsParticipateInCheckWithOrWithoutHistoricalFramework() throws Exception {
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Mac"));
        Path project = setup();
        Path fixtures = Files.createDirectories(project.resolve("swift-contract-tests"));
        Files.writeString(fixtures.resolve("Consumer.swift"), "import Sample\nfunc use(_ user: BGUser) { _ = user.name() }\n");
        Files.writeString(project.resolve("build.gradle"), """
                bridgeGuard {
                    consumerFixtures.set(layout.projectDirectory.dir('swift-contract-tests'))
                    baselineFramework.set(layout.projectDirectory.dir('approved/Sample.framework'))
                }
                """, java.nio.file.StandardOpenOption.APPEND);
        runner(project, "bridgeGuardUpdateBaseline", "--configuration-cache").build();
        Path baseline = project.resolve("api/baseline.json");
        byte[] approved = Files.readAllBytes(baseline);
        Path report = project.resolve("build/reports/bridgeguard/check.json");

        runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
        String missingHistory = Files.readString(report);
        assertTrue(missingHistory.contains("\"status\": \"INCONCLUSIVE\""));
        assertTrue(missingHistory.contains("\"candidateCompile\": {"));

        retainFramework(project);
        var passed = runner(project, "bridgeGuardCheck", "--configuration-cache").build();
        assertTrue(passed.getOutput(), passed.getOutput().contains("Reusing configuration cache"));
        assertTrue(Files.readString(report).contains("\"status\": \"PASSED\""));
        assertNull(passed.task(":bridgeGuardConsumerCheck"));
        assertArrayEquals(approved, Files.readAllBytes(baseline));

        Files.writeString(project.resolve("build.gradle"), """
                tasks.named('linkReleaseFrameworkIosSimulatorArm64') { methodName.set('renamed') }
                bridgeGuard.failOnInconclusive.set(false)
                """, java.nio.file.StandardOpenOption.APPEND);
        runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
        String broken = Files.readString(report);
        assertTrue(broken.contains("\"status\": \"CONFIRMED_INCOMPATIBILITY\""));
        assertTrue(broken.contains("has no member 'name'"));
        assertArrayEquals(approved, Files.readAllBytes(baseline));

        // Force graph-only coverage while verifying a stable, unrelated Swift use site.
        // The original name is still absent; relaxing inconclusive policy must not hide that risk.
        Files.writeString(fixtures.resolve("Consumer.swift"), "import Sample\nfunc use(_ user: BGUser) { _ = user.description }\n");
        Files.writeString(project.resolve("build.gradle"), """
                bridgeGuard.candidateCompilerArguments.addAll('-Xcc', '-DBRIDGEGUARD_REGRESSION=1')
                """, java.nio.file.StandardOpenOption.APPEND);
        var review = runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
        String unresolved = Files.readString(report);
        assertTrue(unresolved.contains("\"policyVerdict\": \"REVIEW\""));
        assertTrue(unresolved.contains("\"coverageOnly\": false"));
        assertTrue(unresolved.contains("\"status\": \"PASSED\""));
        assertTrue(unresolved.contains("\"ruleId\": \"BG001\""));
        assertTrue(review.getOutput(), review.getOutput().contains("Verification decision: REVIEW"));
        assertTrue(review.getOutput(), review.getOutput().contains("Detailed report:"));
        assertFalse(review.getOutput().contains("\"schemaVersion\": 1"));
        assertArrayEquals(approved, Files.readAllBytes(baseline));
    }

    @Test public void dependencyArtifactsReachExtractionAndBothSwiftCompilations() throws Exception {
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Mac"));
        Path project = setup();
        Path dependency = project.resolve("dependencies/Dependency.framework");
        Files.createDirectories(dependency.resolve("Headers"));
        Files.createDirectories(dependency.resolve("Modules"));
        Files.writeString(dependency.resolve("Headers/Dependency.h"),
                "#import <Foundation/Foundation.h>\n@interface BGDependency : NSObject\n@end\n");
        Files.writeString(dependency.resolve("Modules/module.modulemap"),
                "framework module Dependency { umbrella header \"Dependency.h\" export * }\n");
        Files.writeString(project.resolve("build.gradle"), """
                tasks.named('linkReleaseFrameworkIosSimulatorArm64') { exposeDependency.set(true) }
                """, java.nio.file.StandardOpenOption.APPEND);
        var missing = runner(project, "bridgeGuardDump").buildAndFail();
        assertTrue(missing.getOutput(), missing.getOutput().contains("Dependency/Dependency.h"));

        Path fixtures = Files.createDirectories(project.resolve("swift-contract-tests"));
        Files.writeString(fixtures.resolve("Consumer.swift"), """
                import Sample
                import Dependency
                func use(_ user: BGUser) {
                    let _: BGDependency? = user.dependency()
                }
                """);
        Files.writeString(project.resolve("build.gradle"), """
                bridgeGuard {
                    candidateDependencyArtifacts.from(layout.projectDirectory.dir('dependencies/Dependency.framework'))
                    baselineDependencyArtifacts.from(layout.projectDirectory.dir('dependencies/Dependency.framework'))
                    consumerFixtures.set(layout.projectDirectory.dir('swift-contract-tests'))
                    baselineFramework.set(layout.projectDirectory.dir('approved/Sample.framework'))
                }
                """, java.nio.file.StandardOpenOption.APPEND);
        runner(project, "bridgeGuardUpdateBaseline", "--configuration-cache").build();
        retainFramework(project);
        runner(project, "bridgeGuardCheck", "--configuration-cache").build();
        String report = Files.readString(project.resolve("build/reports/bridgeguard/check.json"));
        assertTrue(report.contains("\"status\": \"PASSED\""));
        assertTrue(report.contains("\"baselineCompile\": {"));
        assertTrue(report.contains("\"candidateCompile\": {"));
        assertTrue(report.contains(dependency.getParent().toString()));
    }

    @Test public void staleCandidateSnapshotCannotPassAgainstRebuiltFrameworkWithoutFixtures() throws Exception {
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Mac"));
        Path project = setup();
        runner(project, "bridgeGuardUpdateBaseline").build();
        Path baseline = project.resolve("api/baseline.json");
        byte[] approved = Files.readAllBytes(baseline);
        runner(project, "bridgeGuardCheck").build();
        Files.writeString(project.resolve("build.gradle"), """
                tasks.named('linkReleaseFrameworkIosSimulatorArm64') { methodName.set('renamed') }
                bridgeGuard.failOnInconclusive.set(false)
                """, java.nio.file.StandardOpenOption.APPEND);
        runner(project, "linkReleaseFrameworkIosSimulatorArm64").build();
        var result = runner(project, "bridgeGuardCheck", "-x", "bridgeGuardDump").buildAndFail();
        assertTrue(result.getOutput(), result.getOutput().contains("does not match its snapshot"));
        assertTrue(Files.readString(project.resolve("build/reports/bridgeguard/check.json"))
                .contains("\"policyVerdict\": \"ERROR\""));
        assertArrayEquals(approved, Files.readAllBytes(baseline));
    }

    @Test public void failedProducerDependencyCannotLeaveEarlierPassReport() throws Exception {
        Path project = setup();
        Path report = project.resolve("build/reports/bridgeguard/check.json");
        Files.createDirectories(report.getParent());
        Files.writeString(report, "{\"policyVerdict\":\"PASS\"}");
        Files.writeString(project.resolve("build.gradle"), """
                tasks.register('failedCompilation') {
                    doLast { throw new GradleException('simulated failed compilation') }
                }
                tasks.named('linkReleaseFrameworkIosSimulatorArm64') { dependsOn('failedCompilation') }
                """, java.nio.file.StandardOpenOption.APPEND);
        for (int attempt = 0; attempt < 2; attempt++) {
            Files.writeString(report, "{\"policyVerdict\":\"PASS\"}");
            var result = runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
            assertTrue(result.getOutput(), result.getOutput().contains("simulated failed compilation"));
            if (attempt == 1) assertTrue(result.getOutput(), result.getOutput().contains("Reusing configuration cache"));
            assertFalse("Report from a previous run survived a failed prerequisite", Files.exists(report));
        }
    }

    @Test public void reportPreparationProtectsConfiguredCandidateAndBaselineAliases() throws Exception {
        Path project = setup();
        Path candidate = project.resolve("candidate.json");
        Files.writeString(candidate, TaskSupportTest.snapshot("", TaskSupportTest.declaration("1", "Candidate")));
        byte[] original = Files.readAllBytes(candidate);
        Files.writeString(project.resolve("build.gradle"), """
                tasks.named('bridgeGuardCheck') {
                    candidate.set(layout.projectDirectory.file('candidate.json'))
                    report.set(layout.projectDirectory.file('candidate.json'))
                }
                """, java.nio.file.StandardOpenOption.APPEND);
        var result = runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
        assertTrue(result.getOutput(), result.getOutput().contains("overlaps a protected input"));
        assertArrayEquals(original, Files.readAllBytes(candidate));
    }

    private static void retainFramework(Path project) throws Exception {
        Path original = project.resolve("build/bin/iosSimulatorArm64/releaseFramework/Sample.framework");
        Path retained = project.resolve("approved/Sample.framework");
        try (var files = Files.walk(original)) {
            for (Path source : files.toList()) {
                Path target = retained.resolve(original.relativize(source));
                if (Files.isDirectory(source)) Files.createDirectories(target);
                else Files.copy(source, target);
            }
        }
    }
}
