package io.bridgeguard.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.ProjectLayout;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.tasks.TaskProvider;

import java.io.File;
import java.util.ArrayList;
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
        var prepareCheck = prepareVerification(project, "bridgeGuardPrepareCheck");
        var prepareReport = prepareVerification(project, "bridgeGuardPrepareReport");
        var prepareConsumer = prepareVerification(project, "bridgeGuardPrepareConsumerCheck");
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
        var update = project.getTasks().register("bridgeGuardUpdateBaseline", UpdateBaselineTask.class, task -> {
            task.setGroup("verification");
            task.setDescription("Explicitly replace the approved API baseline with the current candidate snapshot.");
            task.getCandidate().set(dump.flatMap(SnapshotTask::getSnapshot));
            task.getBaseline().set(extension.getBaseline());
        });

        // KMP creates its link tasks after the plugin is applied. Resolve the configured producer
        // after configuration and retain the lazy task provider rather than a guessed artifact.
        project.afterEvaluate(ignored -> {
            // Resolve only the configured file locations, with no dependency on
            // executing the candidate-producing task. This also captures explicit
            // task-level overrides before configuration-cache serialization.
            // Cache the configured locations themselves rather than provider-backed
            // collections. Optional directory provider transforms cannot reliably
            // be restored by Gradle's configuration cache (even on the first build).
            List<File> sharedInputs = protectedLocations(extension);
            var dumpTask = dump.get();
            protectDirectory(sharedInputs, dumpTask.getFramework());
            protectCompilerInputs(sharedInputs, dumpTask.getCandidateCompiler());
            var snapshot = dumpTask.getSnapshot().getLocationOnly().get().getAsFile();
            List<File> verificationInputs = new ArrayList<>(sharedInputs);
            verificationInputs.add(extension.getBaseline().getLocationOnly().get().getAsFile());
            verificationInputs.add(dumpTask.getProtectedBaseline().getLocationOnly().get().getAsFile());
            verificationInputs.add(snapshot);
            configurePreparation(prepareCheck, check.get(), verificationInputs);
            configurePreparation(prepareReport, report.get(), verificationInputs);
            var consumerTask = consumer.get();
            var consumerReport = consumerTask.getReport().getLocationOnly().get();
            List<File> consumerInputs = new ArrayList<>(verificationInputs);
            consumerInputs.add(consumerTask.getProtectedBaseline().getLocationOnly().get().getAsFile());
            protectDirectory(consumerInputs, consumerTask.getFramework());
            protectDirectory(consumerInputs, consumerTask.getBaselineFramework());
            protectDirectory(consumerInputs, consumerTask.getFixtures());
            protectCompilerInputs(consumerInputs, consumerTask.getCandidateCompiler());
            protectCompilerInputs(consumerInputs, consumerTask.getBaselineCompiler());
            prepareConsumer.configure(task -> {
                task.getReport().set(consumerReport);
                task.getProtectedPaths().setFrom(consumerInputs);
            });
            List<File> updateInputs = new ArrayList<>(sharedInputs);
            updateInputs.add(snapshot);
            updateInputs.add(extension.getReport().getLocationOnly().get().getAsFile());
            updateInputs.add(check.get().getReport().getLocationOnly().get().getAsFile());
            updateInputs.add(report.get().getReport().getLocationOnly().get().getAsFile());
            updateInputs.add(consumerReport.getAsFile());
            update.configure(task -> task.getProtectedPaths().setFrom(updateInputs));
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

    private static TaskProvider<PrepareVerificationTask> prepareVerification(Project project, String name) {
        return project.getTasks().register(name, PrepareVerificationTask.class, task ->
                task.getOutputs().upToDateWhen(ignored -> false));
    }

    private static void configurePreparation(TaskProvider<PrepareVerificationTask> preparation,
            CompareTask comparison, List<File> sharedInputs) {
        var report = comparison.getReport().getLocationOnly().get();
        List<File> protectedPaths = new ArrayList<>(sharedInputs);
        protectedPaths.add(comparison.getBaseline().getLocationOnly().get().getAsFile());
        protectedPaths.add(comparison.getCandidate().getLocationOnly().get().getAsFile());
        protectDirectory(protectedPaths, comparison.getFramework());
        protectDirectory(protectedPaths, comparison.getBaselineFramework());
        protectDirectory(protectedPaths, comparison.getFixtures());
        protectCompilerInputs(protectedPaths, comparison.getCandidateCompiler());
        protectCompilerInputs(protectedPaths, comparison.getBaselineCompiler());
        preparation.configure(task -> {
            task.getReport().set(report);
            task.getProtectedPaths().setFrom(protectedPaths);
        });
    }

    private static void protectDirectory(List<File> paths, DirectoryProperty directory) {
        var location = directory.getLocationOnly().getOrNull();
        if (location != null) paths.add(location.getAsFile());
    }

    private static void protectCompilerInputs(List<File> paths, CompilerInputs inputs) {
        paths.addAll(inputs.getFrameworkSearchPaths().getFiles());
        paths.addAll(inputs.getModuleSearchPaths().getFiles());
        paths.addAll(inputs.getIncludePaths().getFiles());
        paths.addAll(inputs.getDependencyArtifacts().getFiles());
    }

    private static List<File> protectedLocations(BridgeGuardExtension extension) {
        List<File> paths = new ArrayList<>();
        protectDirectory(paths, extension.getFramework());
        protectDirectory(paths, extension.getBaselineFramework());
        protectDirectory(paths, extension.getConsumerFixtures());
        paths.addAll(extension.getCandidateFrameworkSearchPaths().getFiles());
        paths.addAll(extension.getCandidateModuleSearchPaths().getFiles());
        paths.addAll(extension.getCandidateIncludePaths().getFiles());
        paths.addAll(extension.getCandidateDependencyArtifacts().getFiles());
        paths.addAll(extension.getBaselineFrameworkSearchPaths().getFiles());
        paths.addAll(extension.getBaselineModuleSearchPaths().getFiles());
        paths.addAll(extension.getBaselineIncludePaths().getFiles());
        paths.addAll(extension.getBaselineDependencyArtifacts().getFiles());
        return paths;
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
