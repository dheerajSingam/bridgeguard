package io.bridgeguard.gradle;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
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
    /** Retained for compatibility with existing builds. Verification always rejects confirmed breaks. */
    @Deprecated
    public abstract Property<Boolean> getFailOnBreakingChanges();
    public abstract Property<Boolean> getFailOnInconclusive();
    public abstract Property<Boolean> getStrictCoverage();
    public abstract RegularFileProperty getReport();
}
