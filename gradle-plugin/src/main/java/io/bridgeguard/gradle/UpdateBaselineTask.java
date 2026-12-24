package io.bridgeguard.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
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

    @TaskAction
    public void update() throws IOException {
        Path candidate = getCandidate().get().getAsFile().toPath();
        Path baseline = getBaseline().get().getAsFile().toPath().toAbsolutePath();
        TaskSupport.safeOutput(baseline, candidate);
        Files.createDirectories(baseline.getParent());
        Path temporary = Files.createTempFile(baseline.getParent(), ".bridgeguard-", ".tmp");
        try {
            Files.copy(candidate, temporary, StandardCopyOption.REPLACE_EXISTING);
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
