package io.bridgeguard.gradle;

import io.bridgeguard.artifact.ArtifactResolver;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Nested;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;

import java.io.IOException;
import java.nio.file.Path;

/** Shared validation for operations that depend on an actual linked Apple artifact. */
public abstract class ArtifactTask extends DefaultTask {
    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getFramework();

    @Input @Optional
    public abstract Property<String> getModuleName();

    @Input
    public abstract Property<String> getTarget();

    @Input
    public abstract Property<String> getDeploymentTarget();

    @Input @Optional
    public abstract Property<String> getKotlinCompilerVersion();

    @Nested
    public abstract CompilerInputs getCandidateCompiler();

    @Input
    public abstract Property<String> getFrameworkBuildTask();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getProducerOutputs();

    final Path checkedFramework() throws IOException {
        if (!System.getProperty("os.name").startsWith("Mac")) {
            throw new GradleException("BridgeGuard compiler-backed framework tasks require macOS and an Apple Swift SDK.");
        }
        boolean requiresProducer = !getFrameworkBuildTask().get().isBlank();
        if (requiresProducer && getProducerOutputs().isEmpty()) {
            throw new GradleException("Framework build task '" + getFrameworkBuildTask().get()
                    + "' is missing or declares no outputs. Configure bridgeGuard.frameworkBuildTask to a producer task.");
        }
        Path configured = getFramework().get().getAsFile().toPath();
        if (!java.nio.file.Files.isDirectory(configured)) {
            throw new GradleException("Framework directory missing: " + configured
                    + ". Configure bridgeGuard.framework and frameworkBuildTask to the linked framework output.");
        }
        Path artifact = configured.toRealPath();
        boolean declaredOutput = getProducerOutputs().getFiles().stream()
                .map(file -> file.toPath().toAbsolutePath().normalize())
                .anyMatch(path -> artifact.startsWith(path));
        if (requiresProducer && !declaredOutput) {
            throw new GradleException("Framework is not under a declared output of '" + getFrameworkBuildTask().get()
                    + "': " + artifact + ". Select the output of the framework build task.");
        }
        if (getModuleName().isPresent()) {
            var resolved = new ArtifactResolver().resolve(artifact, ArtifactResolver.Target.IOS_SIMULATOR_ARM64);
            if (!getModuleName().get().equals(resolved.moduleName())) {
                throw new GradleException("Expected module '" + getModuleName().get() + "', but framework exports '"
                        + resolved.moduleName() + "'. Set bridgeGuard.moduleName to the framework's exported Swift module name.");
            }
        }
        return artifact;
    }
}
