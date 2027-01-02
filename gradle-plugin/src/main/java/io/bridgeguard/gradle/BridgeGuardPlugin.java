package io.bridgeguard.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.ProjectLayout;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskProvider;

import java.util.List;

/** Registers tasks lazily and wires the configured KMP producer's declared outputs. */
public final class BridgeGuardPlugin implements Plugin<Project> {
    @Override public void apply(Project project) {
        ProjectLayout layout = project.getLayout();
        var extension = project.getExtensions().create("bridgeGuard", BridgeGuardExtension.class);
        // Kotlin/Native framework base names use identifier-safe module spelling.
        extension.getModuleName().convention(project.getName().replace('-', '_'));
        extension.getFrameworkBuildTask().convention("linkReleaseFrameworkIosSimulatorArm64");
        extension.getFramework().convention(layout.getBuildDirectory().dir(extension.getModuleName().map(name ->
                "bin/iosSimulatorArm64/releaseFramework/" + name + ".framework")));
        extension.getBaseline().convention(layout.getProjectDirectory().file("api/baseline.json"));
        extension.getDeploymentTarget().convention("15.0");
        extension.getFailOnBreakingChanges().convention(true);
        extension.getFailOnInconclusive().convention(true);
        extension.getStrictCoverage().convention(false);
        extension.getReport().convention(layout.getBuildDirectory().file("reports/bridgeguard/check.json"));
        extension.getCandidateCompilerArguments().convention(List.of());
        extension.getBaselineCompilerArguments().convention(List.of());

        TaskProvider<SnapshotTask> dump = project.getTasks().register("bridgeGuardDump", SnapshotTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Extract a candidate API snapshot; the approved baseline is not modified.");
            configureArtifactTask(task, extension);
            task.getSnapshot().set(layout.getBuildDirectory().file("bridgeguard/candidate.json"));
            task.getProtectedBaseline().set(extension.getBaseline());
        });
        var prepareCheck = prepareVerification(project, extension, "bridgeGuardPrepareCheck", extension.getReport());
        var prepareReport = prepareVerification(project, extension, "bridgeGuardPrepareReport",
                layout.getBuildDirectory().file("reports/bridgeguard/report.json"));
        var prepareConsumer = prepareVerification(project, extension, "bridgeGuardPrepareConsumerCheck",
                layout.getBuildDirectory().file("reports/bridgeguard/consumer.json"));
        // Ordering constraints do not schedule preparation on unrelated builds.
        // When verification is scheduled, invalidate its old report before any
        // same-project work, including transitive Kotlin compilation tasks.
        project.getTasks().configureEach(task -> {
            if (!(task instanceof PrepareVerificationTask)) {
                task.mustRunAfter(prepareCheck, prepareReport, prepareConsumer);
            }
        });
        var check = project.getTasks().register("bridgeGuardCheck", CompareTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Compare the current framework API with the approved baseline and verify configured Swift fixtures.");
            task.dependsOn(prepareCheck);
            task.getBaseline().set(extension.getBaseline());
            task.getCandidate().set(dump.flatMap(SnapshotTask::getSnapshot));
            configureComparisonInputs(task, extension);
            task.getFixtures().set(extension.getConsumerFixtures());
            task.getFailOnBreakingChanges().set(extension.getFailOnBreakingChanges());
            task.getFailOnInconclusive().set(extension.getFailOnInconclusive());
            task.getStrictCoverage().set(extension.getStrictCoverage());
            task.getFormat().set("json");
            task.getReport().set(extension.getReport());
            // Contracts use an external Swift compiler and SDK; do not reuse their results after a toolchain change.
            task.getOutputs().upToDateWhen(ignored -> false);
        });
        var report = project.getTasks().register("bridgeGuardReport", ReportTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Generate a report without failing on breaking or inconclusive findings.");
            task.dependsOn(prepareReport);
            task.getOutputs().upToDateWhen(ignored -> false);
            task.getBaseline().set(extension.getBaseline());
            task.getCandidate().set(dump.flatMap(SnapshotTask::getSnapshot));
            configureComparisonInputs(task, extension);
            task.getFailOnBreakingChanges().set(true);
            task.getFailOnInconclusive().set(false);
            task.getStrictCoverage().set(extension.getStrictCoverage());
            task.getFormat().set("json");
            task.getReport().set(layout.getBuildDirectory().file("reports/bridgeguard/report.json"));
        });
        TaskProvider<ConsumerCheckTask> consumer = project.getTasks().register("bridgeGuardConsumerCheck", ConsumerCheckTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Type-check unchanged Swift fixtures against baseline and candidate frameworks.");
            task.dependsOn(prepareConsumer);
            configureArtifactTask(task, extension);
            task.getBaselineFramework().set(extension.getBaselineFramework());
            task.getBaselineKotlinCompilerVersion().set(extension.getBaselineKotlinCompilerVersion());
            configureBaselineCompiler(task.getBaselineCompiler(), extension);
            task.getFixtures().set(extension.getConsumerFixtures());
            task.getProtectedBaseline().set(extension.getBaseline());
            task.getFailOnBreakingChanges().set(extension.getFailOnBreakingChanges());
            task.getFailOnInconclusive().set(extension.getFailOnInconclusive());
            task.getStrictCoverage().set(extension.getStrictCoverage());
            task.getReport().set(layout.getBuildDirectory().file("reports/bridgeguard/consumer.json"));
        });
        project.getTasks().register("bridgeGuardUpdateBaseline", UpdateBaselineTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Explicitly replace the approved API baseline with the current candidate snapshot.");
            task.getCandidate().set(dump.flatMap(SnapshotTask::getSnapshot));
            task.getBaseline().set(extension.getBaseline());
            configureProtectedPaths(task.getProtectedPaths(), extension);
            task.getProtectedPaths().from(extension.getReport(),
                    layout.getBuildDirectory().file("reports/bridgeguard/report.json"),
                    layout.getBuildDirectory().file("reports/bridgeguard/consumer.json"));
        });

        // KMP creates its link tasks after the plugin is applied. Resolve the configured producer
        // after configuration and retain the lazy task provider rather than a guessed artifact.
        project.afterEvaluate(ignored -> {
            // Resolve only the configured file locations, with no dependency on
            // executing the candidate-producing task. This also captures explicit
            // task-level overrides before configuration-cache serialization.
            configurePreparation(prepareCheck, check.get());
            configurePreparation(prepareReport, report.get());
            var consumerTask = consumer.get();
            var consumerReport = consumerTask.getReport().getLocationOnly().get();
            var protectedBaseline = consumerTask.getProtectedBaseline().getLocationOnly().get();
            prepareConsumer.configure(task -> {
                task.getReport().set(consumerReport);
                task.getProtectedPaths().from(protectedBaseline.getAsFile());
                protectDirectory(task.getProtectedPaths(), consumerTask.getFramework());
                protectDirectory(task.getProtectedPaths(), consumerTask.getBaselineFramework());
                protectDirectory(task.getProtectedPaths(), consumerTask.getFixtures());
                protectCompilerInputs(task.getProtectedPaths(), consumerTask.getCandidateCompiler());
                protectCompilerInputs(task.getProtectedPaths(), consumerTask.getBaselineCompiler());
            });
            String name = extension.getFrameworkBuildTask().get();
            if (!name.isBlank() && project.getTasks().getNames().contains(name)) {
                var producer = project.getTasks().named(name);
                dump.configure(task -> {
                    task.dependsOn(producer);
                    task.getProducerOutputs().from(producer);
                });
                consumer.configure(task -> {
                    task.dependsOn(producer);
                    task.getProducerOutputs().from(producer);
                });
            }
        });
    }

    private static TaskProvider<PrepareVerificationTask> prepareVerification(Project project,
            BridgeGuardExtension extension, String name, Provider<RegularFile> report) {
        return project.getTasks().register(name, PrepareVerificationTask.class, task -> {
            task.getReport().set(report);
            configureProtectedPaths(task.getProtectedPaths(), extension);
            task.getProtectedPaths().from(extension.getBaseline(),
                    project.getLayout().getBuildDirectory().file("bridgeguard/candidate.json"));
            task.getOutputs().upToDateWhen(ignored -> false);
        });
    }

    private static void configurePreparation(TaskProvider<PrepareVerificationTask> preparation,
            CompareTask comparison) {
        var report = comparison.getReport().getLocationOnly().get();
        var baseline = comparison.getBaseline().getLocationOnly().get().getAsFile();
        var candidate = comparison.getCandidate().getLocationOnly().get().getAsFile();
        preparation.configure(task -> {
            task.getReport().set(report);
            task.getProtectedPaths().from(baseline, candidate);
            protectDirectory(task.getProtectedPaths(), comparison.getFramework());
            protectDirectory(task.getProtectedPaths(), comparison.getBaselineFramework());
            protectDirectory(task.getProtectedPaths(), comparison.getFixtures());
            protectCompilerInputs(task.getProtectedPaths(), comparison.getCandidateCompiler());
            protectCompilerInputs(task.getProtectedPaths(), comparison.getBaselineCompiler());
        });
    }

    private static void protectDirectory(ConfigurableFileCollection paths, DirectoryProperty directory) {
        var location = directory.getLocationOnly().getOrNull();
        if (location != null) paths.from(location.getAsFile());
    }

    private static void protectCompilerInputs(ConfigurableFileCollection paths, CompilerInputs inputs) {
        paths.from(inputs.getFrameworkSearchPaths(), inputs.getModuleSearchPaths(),
                inputs.getIncludePaths(), inputs.getDependencyArtifacts());
    }

    private static void configureProtectedPaths(ConfigurableFileCollection paths, BridgeGuardExtension extension) {
        paths.from(extension.getFramework(),
                extension.getBaselineFramework().map(value -> List.of(value.getAsFile())).orElse(List.of()),
                extension.getConsumerFixtures().map(value -> List.of(value.getAsFile())).orElse(List.of()),
                extension.getCandidateFrameworkSearchPaths(), extension.getCandidateModuleSearchPaths(),
                extension.getCandidateIncludePaths(), extension.getCandidateDependencyArtifacts(),
                extension.getBaselineFrameworkSearchPaths(), extension.getBaselineModuleSearchPaths(),
                extension.getBaselineIncludePaths(), extension.getBaselineDependencyArtifacts());
    }

    private static void configureArtifactTask(ArtifactTask task, BridgeGuardExtension extension) {
        task.getFramework().set(extension.getFramework());
        task.getModuleName().set(extension.getModuleName());
        task.getFrameworkBuildTask().set(extension.getFrameworkBuildTask());
        task.getTarget().set("ios-simulator-arm64");
        task.getDeploymentTarget().set(extension.getDeploymentTarget());
        task.getKotlinCompilerVersion().set(extension.getKotlinCompilerVersion());
        configureCandidateCompiler(task.getCandidateCompiler(), extension);
        task.getOutputs().upToDateWhen(ignored -> false);
    }

    private static void configureComparisonInputs(CompareTask task, BridgeGuardExtension extension) {
        task.getFramework().set(extension.getFramework());
        task.getBaselineFramework().set(extension.getBaselineFramework());
        task.getDeploymentTarget().set(extension.getDeploymentTarget());
        configureCandidateCompiler(task.getCandidateCompiler(), extension);
        configureBaselineCompiler(task.getBaselineCompiler(), extension);
    }

    private static void configureCandidateCompiler(CompilerInputs inputs, BridgeGuardExtension extension) {
        inputs.getFrameworkSearchPaths().from(extension.getCandidateFrameworkSearchPaths());
        inputs.getModuleSearchPaths().from(extension.getCandidateModuleSearchPaths());
        inputs.getIncludePaths().from(extension.getCandidateIncludePaths());
        inputs.getDependencyArtifacts().from(extension.getCandidateDependencyArtifacts());
        inputs.getCompilerArguments().set(extension.getCandidateCompilerArguments());
    }

    private static void configureBaselineCompiler(CompilerInputs inputs, BridgeGuardExtension extension) {
        inputs.getFrameworkSearchPaths().from(extension.getBaselineFrameworkSearchPaths());
        inputs.getModuleSearchPaths().from(extension.getBaselineModuleSearchPaths());
        inputs.getIncludePaths().from(extension.getBaselineIncludePaths());
        inputs.getDependencyArtifacts().from(extension.getBaselineDependencyArtifacts());
        inputs.getCompilerArguments().set(extension.getBaselineCompilerArguments());
    }
}
