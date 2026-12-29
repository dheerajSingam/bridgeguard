package io.bridgeguard.gradle;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Nested;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@DisableCachingByDefault(because = "The selected Apple compiler and SDK are external to Gradle's declared inputs")
public abstract class ConsumerCheckTask extends ArtifactTask {
    @InputDirectory @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getBaselineFramework();

    @InputDirectory @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getFixtures();

    @Nested
    public abstract CompilerInputs getBaselineCompiler();

    @Input @Optional
    public abstract Property<String> getBaselineKotlinCompilerVersion();

    @Internal
    public abstract RegularFileProperty getProtectedBaseline();

    /** Retained for compatibility with existing builds. Verification always rejects confirmed breaks. */
    @Deprecated
    @Input
    public abstract Property<Boolean> getFailOnBreakingChanges();

    @Input
    public abstract Property<Boolean> getFailOnInconclusive();

    @Input
    public abstract Property<Boolean> getStrictCoverage();

    @OutputFile
    public abstract RegularFileProperty getReport();

    @TaskAction
    public void checkConsumers() throws IOException {
        Path framework = checkedFramework();
        Path baseline = getBaselineFramework().get().getAsFile().toPath();
        Path fixtures = getFixtures().get().getAsFile().toPath();
        Path report = getReport().get().getAsFile().toPath();
        List<Path> protectedPaths = new ArrayList<>(List.of(framework, baseline, fixtures, getProtectedBaseline().get().getAsFile().toPath()));
        protectedPaths.addAll(getCandidateCompiler().protectedPaths());
        protectedPaths.addAll(getBaselineCompiler().protectedPaths());
        TaskSupport.safeOutput(report, protectedPaths.toArray(Path[]::new));
        TaskSupport.warnLegacyPolicy(getFailOnBreakingChanges().get(), getLogger());
        List<String> args = new ArrayList<>(List.of("check", "--old", baseline.toString(), "--new", framework.toString(),
                "--fixtures", fixtures.toString(), "--target", getTarget().get(),
                "--coverage", getStrictCoverage().get() ? "strict" : "observed",
                "--deployment-target", getDeploymentTarget().get(), "--format", "json", "--report", report.toString()));
        getCandidateCompiler().appendArguments(args, "new");
        getBaselineCompiler().appendArguments(args, "old");
        if (getKotlinCompilerVersion().isPresent()) {
            args.addAll(List.of("--new-kotlin-compiler-version", getKotlinCompilerVersion().get()));
        }
        if (getBaselineKotlinCompilerVersion().isPresent()) {
            args.addAll(List.of("--old-kotlin-compiler-version", getBaselineKotlinCompilerVersion().get()));
        }
        TaskSupport.invoke(args, report, TaskSupport.Mode.CHECK, getFailOnInconclusive().get(), getLogger());
    }
}
