package io.bridgeguard.artifact;

import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Restrict passthrough arguments to compiler settings that do not write caller-selected files. */
public final class CompilerArguments {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern CLANG_DEFINE = Pattern.compile("-D[A-Za-z_][A-Za-z0-9_]*(=[^\\r\\n]*)?");
    private static final Pattern CLANG_UNDEFINE = Pattern.compile("-U[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern CLANG_WARNING = Pattern.compile("-W(?:[A-Za-z0-9-]+)(?:=[A-Za-z0-9-]+)?");
    private static final Pattern LANGUAGE_VERSION = Pattern.compile("[0-9]+(?:\\.[0-9]+)?");
    private static final Set<String> SWIFT_WARNINGS = Set.of(
            "-warnings-as-errors", "-no-warnings-as-errors", "-suppress-warnings", "-warn-concurrency");

    private CompilerArguments() {}

    /**
     * BridgeGuard owns output paths, target and toolchain setup. Custom compiler arguments are
     * limited to macro definitions, diagnostics and language-version settings; use the explicit
     * framework/module/include search-path options for dependencies.
     */
    public static void validate(List<String> arguments) {
        Iterator<String> remaining = arguments.iterator();
        while (remaining.hasNext()) {
            String argument = remaining.next();
            if (SWIFT_WARNINGS.contains(argument)) continue;
            if (argument.equals("-D")) {
                if (IDENTIFIER.matcher(value(remaining, argument)).matches()) continue;
            } else if (argument.startsWith("-D")) {
                if (IDENTIFIER.matcher(argument.substring(2)).matches()) continue;
            } else if (argument.equals("-swift-version")) {
                if (LANGUAGE_VERSION.matcher(value(remaining, argument)).matches()) continue;
            } else if (argument.equals("-Xcc")) {
                String clang = value(remaining, argument);
                if (CLANG_DEFINE.matcher(clang).matches() || CLANG_UNDEFINE.matcher(clang).matches()
                        || CLANG_WARNING.matcher(clang).matches()) continue;
                throw unsupported(clang);
            }
            throw unsupported(argument);
        }
    }

    private static String value(Iterator<String> remaining, String argument) {
        if (remaining.hasNext()) return remaining.next();
        throw unsupported(argument);
    }

    private static IllegalArgumentException unsupported(String argument) {
        return new IllegalArgumentException("Unsupported custom compiler argument: " + argument +
                ". BridgeGuard accepts Swift definitions (-D), Clang definitions (-Xcc -DNAME=VALUE), " +
                "warning flags and -swift-version. Use the framework/module/include search-path options for dependencies. " +
                "Output-writing flags, response files and arbitrary frontend arguments are unsupported.");
    }
}
