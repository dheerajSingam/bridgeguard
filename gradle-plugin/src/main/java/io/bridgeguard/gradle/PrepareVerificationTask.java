package io.bridgeguard.gradle;

import io.bridgeguard.cli.OutputSafety;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Invalidates the previous report before framework production or snapshot extraction. */
@DisableCachingByDefault(because = "Every verification invocation must invalidate its previous result")
public abstract class PrepareVerificationTask extends DefaultTask {
    @Internal
    public abstract RegularFileProperty getReport();

    @Internal
    public abstract ConfigurableFileCollection getProtectedPaths();

    @TaskAction
    public void prepare() throws IOException {
        Path output = getReport().get().getAsFile().toPath();
        Path[] inputs = getProtectedPaths().getFiles().stream().map(file -> file.toPath()).toArray(Path[]::new);
        Path checked = TaskSupport.safeOutput(output, inputs);
        try (var lease = OutputSafety.lease(checked, inputs)) {
            Files.deleteIfExists(checked);
        }
    }
}
