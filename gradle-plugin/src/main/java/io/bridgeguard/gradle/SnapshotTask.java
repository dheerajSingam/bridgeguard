package io.bridgeguard.gradle;

import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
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
        List<Path> protectedPaths = new ArrayList<>(getCandidateCompiler().protectedPaths());
        protectedPaths.add(framework);
        protectedPaths.add(getProtectedBaseline().get().getAsFile().toPath());
        TaskSupport.safeOutput(snapshot, protectedPaths.toArray(Path[]::new));
        List<String> args = new ArrayList<>(List.of("snapshot", "--framework", framework.toString(),
                "--target", getTarget().get(), "--deployment-target", getDeploymentTarget().get(),
                "--output", snapshot.toString()));
        getCandidateCompiler().appendArguments(args, "");
        if (getKotlinCompilerVersion().isPresent()) {
            args.add("--kotlin-compiler-version");
            args.add(getKotlinCompilerVersion().get());
        }
        TaskSupport.invoke(args, snapshot, TaskSupport.Mode.CHECK, true, getLogger());
    }
}
