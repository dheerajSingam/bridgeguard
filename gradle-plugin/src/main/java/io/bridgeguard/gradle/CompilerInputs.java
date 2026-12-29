package io.bridgeguard.gradle;

import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Compiler dependency inputs for one framework version. */
public abstract class CompilerInputs {
    @InputFiles @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getFrameworkSearchPaths();

    @InputFiles @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getModuleSearchPaths();

    @InputFiles @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getIncludePaths();

    @InputFiles @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getDependencyArtifacts();

    @Input
    public abstract ListProperty<String> getCompilerArguments();

    void appendArguments(List<String> args, String side) {
        String prefix = side.isEmpty() ? "--" : "--" + side + "-";
        appendPaths(args, prefix + (side.isEmpty() ? "framework-search-path" : "framework-path"), getFrameworkSearchPaths());
        appendPaths(args, prefix + (side.isEmpty() ? "module-search-path" : "module-path"), getModuleSearchPaths());
        appendPaths(args, prefix + "include-path", getIncludePaths());
        appendPaths(args, prefix + "dependency-artifact", getDependencyArtifacts());
        for (String argument : getCompilerArguments().getOrElse(List.of())) {
            args.add(prefix + "compiler-arg");
            args.add(argument);
        }
    }

    List<Path> protectedPaths() {
        List<Path> paths = new ArrayList<>();
        // A search directory can legitimately contain the project's build directory.
        // Protect explicitly selected artifacts without treating an entire search root as an artifact.
        for (File file : getDependencyArtifacts()) paths.add(file.toPath());
        return paths;
    }

    private static void appendPaths(List<String> args, String flag, ConfigurableFileCollection files) {
        for (File file : files) {
            args.add(flag);
            args.add(file.getAbsolutePath());
        }
    }
}
