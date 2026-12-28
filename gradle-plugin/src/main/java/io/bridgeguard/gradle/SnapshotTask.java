package io.bridgeguard.gradle;

import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

@DisableCachingByDefault(because = "The selected Apple compiler and SDK are external to Gradle's declared inputs")
public abstract class SnapshotTask extends ArtifactTask {
    @OutputFile
    public abstract RegularFileProperty getSnapshot();

    @Internal
    public abstract RegularFileProperty getProtectedBaseline();

    @TaskAction
    public void snapshot() throws IOException {
        Path framework = checkedFramework();
        Path snapshot = getSnapshot().get().getAsFile().toPath();
        TaskSupport.safeOutput(snapshot, framework, getProtectedBaseline().get().getAsFile().toPath());
        TaskSupport.invoke(List.of("snapshot", "--framework", framework.toString(),
                "--target", getTarget().get(), "--deployment-target", getDeploymentTarget().get(),
                "--output", snapshot.toString()), snapshot, TaskSupport.Mode.CHECK, true, getLogger());
    }
}
