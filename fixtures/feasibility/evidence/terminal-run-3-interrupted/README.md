# Interrupted run

The developer interrupted the baseline Gradle build while Kotlin/Native was downloading its first-run LLVM dependency. The corrected ABI DSL passed script configuration and the build reached the Kotlin Native distribution task. The process was interrupted before any framework was linked. The original runner did not record the interrupted command exit; the actual stdout/stderr and partial report are preserved. The runner now streams Gradle output, reports ongoing progress, and records interruptions.
