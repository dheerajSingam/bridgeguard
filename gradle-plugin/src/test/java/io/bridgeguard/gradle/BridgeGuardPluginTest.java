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
                    @TaskAction
                    void createFramework() {
                        def fw = frameworkDir.get().asFile
                        new File(fw, 'Headers').mkdirs()
                        new File(fw, 'Modules').mkdirs()
                        new File(fw, 'Headers/Sample.h').text = '#import <Foundation/Foundation.h>\\n@interface BGUser : NSObject\\n- (NSString *)name;\\n@end\\n'
                        new File(fw, 'Modules/module.modulemap').text = 'framework module Sample { umbrella header "Sample.h" export * }\\n'
                    }
                }
                tasks.register('linkReleaseFrameworkIosSimulatorArm64', SampleFramework) {
                    frameworkDir.set(layout.buildDirectory.dir('bin/iosSimulatorArm64/releaseFramework/Sample.framework'))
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
            assertTrue(result.getOutput().contains(task));
        }
        assertFalse(Files.exists(project.resolve("api/baseline.json")));
        assertFalse(Files.exists(project.resolve("build/bin/iosSimulatorArm64/releaseFramework/Sample.framework")));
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
        assertTrue(repeat.getOutput().contains("Reusing configuration cache"));
        assertArrayEquals(approved, Files.readAllBytes(baseline));
        var report = Files.readString(project.resolve("build/reports/bridgeguard/check.json"));
        assertTrue(report.contains("\"acceptedUnchangedObservations\": true"));
        Files.writeString(project.resolve("build.gradle"), "\nbridgeGuard.strictCoverage.set(true)\n",
                java.nio.file.StandardOpenOption.APPEND);
        var strict = runner(project, "bridgeGuardCheck", "--configuration-cache").buildAndFail();
        assertTrue(strict.getOutput().contains("inconclusive coverage"));
        assertArrayEquals(approved, Files.readAllBytes(baseline));
    }

    @Test public void missingProducerRejectsExistingArtifact() throws Exception {
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Mac"));
        Path project = setup();
        runner(project, "linkReleaseFrameworkIosSimulatorArm64").build();
        Files.writeString(project.resolve("build.gradle"), "\nbridgeGuard.frameworkBuildTask.set('missingProducer')\n",
                java.nio.file.StandardOpenOption.APPEND);
        var result = runner(project, "bridgeGuardDump").buildAndFail();
        assertTrue(result.getOutput().contains("is missing or declares no outputs"));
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
        assertTrue(failed.getOutput().contains("confirmed breaking changes always fail") ||
                failed.getOutput().contains("Confirmed breaking changes always fail"));
        assertTrue(failed.getOutput().contains("reported breaking changes"));
        assertTrue(Files.readString(project.resolve("build/reports/bridgeguard/check.json")).contains("\"structuralStatus\": \"BREAKING\""));
        runner(project, "bridgeGuardReport", "--configuration-cache").build();
        assertTrue(Files.readString(project.resolve("build/reports/bridgeguard/report.json")).contains("\"structuralStatus\": \"BREAKING\""));
    }
}
