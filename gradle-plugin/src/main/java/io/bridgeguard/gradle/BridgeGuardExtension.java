package io.bridgeguard.gradle;

import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

/** Lazy configuration for a single framework target. */
public abstract class BridgeGuardExtension {
    public abstract Property<String> getModuleName();
    public abstract DirectoryProperty getFramework();
    public abstract Property<String> getFrameworkBuildTask();
    public abstract RegularFileProperty getBaseline();
    public abstract DirectoryProperty getBaselineFramework();
    public abstract DirectoryProperty getConsumerFixtures();
    public abstract Property<String> getDeploymentTarget();
    public abstract Property<String> getKotlinCompilerVersion();
    public abstract Property<String> getBaselineKotlinCompilerVersion();
    public abstract ConfigurableFileCollection getCandidateFrameworkSearchPaths();
    public abstract ConfigurableFileCollection getCandidateModuleSearchPaths();
    public abstract ConfigurableFileCollection getCandidateIncludePaths();
    public abstract ConfigurableFileCollection getCandidateDependencyArtifacts();
    public abstract ListProperty<String> getCandidateCompilerArguments();
    public abstract ConfigurableFileCollection getBaselineFrameworkSearchPaths();
    public abstract ConfigurableFileCollection getBaselineModuleSearchPaths();
    public abstract ConfigurableFileCollection getBaselineIncludePaths();
    public abstract ConfigurableFileCollection getBaselineDependencyArtifacts();
    public abstract ListProperty<String> getBaselineCompilerArguments();
    /** Retained for compatibility with existing builds. Verification always rejects confirmed breaks. */
    @Deprecated
    public abstract Property<Boolean> getFailOnBreakingChanges();
    public abstract Property<Boolean> getFailOnInconclusive();
    public abstract Property<Boolean> getStrictCoverage();
    public abstract RegularFileProperty getReport();
}
