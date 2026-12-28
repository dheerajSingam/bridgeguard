package io.bridgeguard.gradle;

import org.gradle.work.DisableCachingByDefault;

/** Reports structural findings without treating them as a failed verification. */
@DisableCachingByDefault(because = "Reports are verification results, not build outputs intended for remote cache reuse")
public abstract class ReportTask extends CompareTask {
    @Override protected TaskSupport.Mode mode() { return TaskSupport.Mode.REPORT_ONLY; }
}
