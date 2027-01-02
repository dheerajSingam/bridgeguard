package io.bridgeguard.artifact;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Own the lifetime of a compiler invocation, including JVM cancellation and compiler child processes. */
public final class ProcessLifecycle {
    private ProcessLifecycle() {}

    /**
     * Wait for a compiler, terminating it and its descendants on timeout or interruption.
     * A shutdown hook also covers orderly JVM shutdown (for example, SIGTERM).
     */
    public static boolean waitFor(Process process, long timeoutSeconds) throws InterruptedException {
        Thread cleanup = new Thread(() -> terminate(process), "bridgeguard-compiler-cleanup");
        Runtime runtime = Runtime.getRuntime();
        try {
            runtime.addShutdownHook(cleanup);
        } catch (IllegalStateException shuttingDown) {
            terminate(process);
            throw new InterruptedException("JVM is shutting down");
        }
        try {
            if (process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                return true;
            }
            terminate(process);
            return false;
        } catch (InterruptedException interrupted) {
            terminate(process);
            throw interrupted;
        } finally {
            try {
                runtime.removeShutdownHook(cleanup);
            } catch (IllegalStateException shuttingDown) {
                // The shutdown hook owns cleanup once shutdown has begun.
            }
        }
    }

    private static void terminate(Process process) {
        // Capture descendants before terminating the parent, otherwise they may already be reparented.
        List<ProcessHandle> descendants = List.of();
        try (var handles = process.descendants()) {
            descendants = handles.toList();
        } catch (RuntimeException unavailable) {
            // Some managed environments prohibit enumerating processes. The direct child must still be stopped.
        }
        try {
            // Signal the tree from its leaves so a parent waiting for a child can reap it.
            for (int i = descendants.size() - 1; i >= 0; i--) {
                try {
                    descendants.get(i).destroyForcibly();
                } catch (RuntimeException unavailable) {
                    // Continue terminating the remaining processes even if an individual child cannot be signalled.
                }
            }
            // Allow a waiting parent to reap terminated children before forcibly stopping it.
            if (!descendants.isEmpty()) {
                process.waitFor(250, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException repeatedInterrupt) {
            Thread.currentThread().interrupt();
        } finally {
            process.destroyForcibly();
        }
        try {
            process.waitFor(2, TimeUnit.SECONDS);
        } catch (InterruptedException repeatedInterrupt) {
            Thread.currentThread().interrupt();
        }
    }
}
