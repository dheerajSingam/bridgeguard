package io.bridgeguard.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Nested;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@DisableCachingByDefault(because = "Reports are verification results, not build outputs intended for remote cache reuse")
public abstract class CompareTask extends DefaultTask {
    @InputFiles @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getBaseline();

    @InputFile @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getCandidate();

    // Missing historical artifacts are legitimate for a structural snapshot check.
    // Use InputFiles so the task can report their absence alongside compiler evidence.
    @InputFiles @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getBaselineFramework();

    @InputFiles @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getFramework();

    @InputFiles @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getFixtures();

    @Input @Optional
    public abstract Property<String> getDeploymentTarget();

    @Nested
    public abstract CompilerInputs getCandidateCompiler();

    @Nested
    public abstract CompilerInputs getBaselineCompiler();

    /** Retained for compatibility with existing builds. Verification always rejects confirmed breaks. */
    @Deprecated
    @Input
    public abstract Property<Boolean> getFailOnBreakingChanges();

    @Input
    public abstract Property<Boolean> getFailOnInconclusive();

    @Input
    public abstract Property<Boolean> getStrictCoverage();

    @Input
    public abstract Property<String> getFormat();

    @OutputFile
    public abstract RegularFileProperty getReport();

    protected TaskSupport.Mode mode() { return TaskSupport.Mode.CHECK; }

    @TaskAction
    public void compare() throws IOException {
        Path baseline = getBaseline().get().getAsFile().toPath();
        Path candidate = getCandidate().get().getAsFile().toPath();
        Path report = getReport().get().getAsFile().toPath();
        List<Path> protectedPaths = new ArrayList<>(List.of(baseline, candidate));
        for (DirectoryProperty directory : List.of(getFramework(), getBaselineFramework(), getFixtures())) {
            if (directory.isPresent()) protectedPaths.add(directory.get().getAsFile().toPath());
        }
        protectedPaths.addAll(getCandidateCompiler().protectedPaths());
        protectedPaths.addAll(getBaselineCompiler().protectedPaths());
        TaskSupport.safeOutput(report, protectedPaths.toArray(Path[]::new));
        if (mode() == TaskSupport.Mode.CHECK) {
            TaskSupport.warnLegacyPolicy(getFailOnBreakingChanges().get(), getLogger());
        }
        List<String> args = new ArrayList<>(List.of("compare", "--baseline", baseline.toString(), "--candidate", candidate.toString(),
                "--coverage", getStrictCoverage().get() ? "strict" : "observed",
                "--format", getFormat().get(), "--report", report.toString()));
        if (getFramework().isPresent()) {
            args.addAll(List.of("--new", getFramework().get().getAsFile().getAbsolutePath(),
                    "--deployment-target", getDeploymentTarget().get()));
            getCandidateCompiler().appendArguments(args, "new");
        }
        if (getBaselineFramework().isPresent() && Files.exists(getBaselineFramework().get().getAsFile().toPath())) {
            args.addAll(List.of("--old", getBaselineFramework().get().getAsFile().getAbsolutePath()));
            getBaselineCompiler().appendArguments(args, "old");
        } else if (getFixtures().isPresent()) {
            getLogger().warn("BridgeGuard historical framework is unavailable; configured Swift fixtures will be checked against the candidate only and cannot establish a regression.");
        }
        if (getFixtures().isPresent()) {
            args.addAll(List.of("--fixtures", getFixtures().get().getAsFile().getAbsolutePath()));
        }
        TaskSupport.invoke(args, report, mode(), getFailOnInconclusive().get(), getLogger());
    }
}
