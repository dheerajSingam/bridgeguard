package io.bridgeguard.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

@DisableCachingByDefault(because = "Reports are verification results, not build outputs intended for remote cache reuse")
public abstract class CompareTask extends DefaultTask {
    @InputFile @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getBaseline();

    @InputFile @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getCandidate();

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
        TaskSupport.safeOutput(report, baseline, candidate);
        if (mode() == TaskSupport.Mode.CHECK) {
            TaskSupport.warnLegacyPolicy(getFailOnBreakingChanges().get(), getLogger());
        }
        TaskSupport.invoke(List.of("compare", "--baseline", baseline.toString(), "--candidate", candidate.toString(),
                "--coverage", getStrictCoverage().get() ? "strict" : "observed",
                "--format", getFormat().get(), "--report", report.toString()), report,
                mode(), getFailOnInconclusive().get(), getLogger());
    }
}
