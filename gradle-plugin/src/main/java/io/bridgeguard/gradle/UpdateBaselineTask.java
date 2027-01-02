package io.bridgeguard.gradle;

import io.bridgeguard.core.SnapshotJson;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

@DisableCachingByDefault(because = "The approved baseline is a deliberate developer-managed file")
public abstract class UpdateBaselineTask extends DefaultTask {
    @InputFile @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getCandidate();

    @OutputFile
    public abstract RegularFileProperty getBaseline();

    @Internal
    public abstract ConfigurableFileCollection getProtectedPaths();

    @TaskAction
    public void update() throws IOException {
        Path candidate = getCandidate().get().getAsFile().toPath();
        Path baseline = getBaseline().get().getAsFile().toPath().toAbsolutePath();
        var protectedPaths = new java.util.ArrayList<Path>();
        protectedPaths.add(candidate);
        getProtectedPaths().getFiles().forEach(file -> protectedPaths.add(file.toPath()));
        baseline = TaskSupport.safeOutput(baseline, protectedPaths.toArray(Path[]::new));
        Files.createDirectories(baseline.getParent());
        Path temporary = Files.createTempFile(baseline.getParent(), ".bridgeguard-", ".tmp");
        try {
            Files.copy(candidate, temporary, StandardCopyOption.REPLACE_EXISTING);
            // A malformed or partially written candidate must never replace the approval.
            try {
                SnapshotJson.INSTANCE.decode(Files.readString(temporary));
            } catch (IllegalArgumentException invalid) {
                throw new org.gradle.api.GradleException("Candidate snapshot is invalid. Regenerate it before approving a baseline.", invalid);
            }
            try {
                Files.move(temporary, baseline, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, baseline, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        getLogger().lifecycle("Updated BridgeGuard baseline: {}", baseline);
    }
}
