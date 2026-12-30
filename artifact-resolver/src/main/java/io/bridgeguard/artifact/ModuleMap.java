package io.bridgeguard.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static io.bridgeguard.artifact.ArtifactResolver.Failure.MALFORMED_METADATA;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.MISSING_DECLARATIONS;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.UNSUPPORTED_METADATA;
import static io.bridgeguard.artifact.ArtifactResolver.ResolutionException;

/**
 * Recognizes the conventional single-module maps generated for Kotlin/Native
 * frameworks. Clang remains the authority on module map and header semantics.
 */
final class ModuleMap {
    private ModuleMap() {}

    record PublicModule(String name, List<String> headers) {}

    static PublicModule read(Path source) throws IOException {
        return new Parser(source, tokenize(Files.readString(source), source)).parse();
    }

    private record Token(String text, boolean quoted) {}

    private static final class Parser {
        private final Path source;
        private final List<Token> tokens;
        private int position;

        Parser(Path source, List<Token> tokens) {
            this.source = source;
            this.tokens = tokens;
        }

        PublicModule parse() throws ResolutionException {
            consume("explicit");
            consume("framework");
            require("module");
            String name = identifier(true);
            while (consume("[")) {
                identifier();
                require("]");
            }
            require("{");
            Set<String> headers = new LinkedHashSet<>();
            Set<String> excluded = new LinkedHashSet<>();
            while (!consume("}")) {
                if (consume("umbrella")) {
                    if (!consume("header")) {
                        throw unsupported("Umbrella directory module maps are unsupported");
                    }
                    headers.add(quoted());
                } else if (consume("header")) {
                    headers.add(quoted());
                } else if (consume("textual")) {
                    require("header");
                    headers.add(quoted());
                } else if (consume("private")) {
                    consume("textual");
                    require("header");
                    quoted();
                } else if (consume("exclude")) {
                    require("header");
                    excluded.add(quoted());
                } else if (consume("export")) {
                    moduleReference();
                } else if (consume("use")) {
                    moduleReference();
                } else if (consume("link")) {
                    consume("framework");
                    quoted();
                } else if (consume("module")) {
                    if (!consume("*")) {
                        throw unsupported("Named submodules are unsupported, including SKIE-generated Swift modules. BridgeGuard requires a conventional Kotlin/Native Objective-C module map");
                    }
                    require("{");
                    while (consume("export")) {
                        moduleReference();
                    }
                    require("}");
                } else if (position >= tokens.size()) {
                    throw malformed("Unclosed module declaration");
                } else {
                    throw unsupported("Unsupported module map directive: " + tokens.get(position).text());
                }
            }
            if (position != tokens.size()) {
                throw unsupported("Multiple top-level modules are unsupported, including SKIE-generated Swift modules. BridgeGuard requires a conventional Kotlin/Native Objective-C module map");
            }
            headers.removeAll(excluded);
            if (headers.isEmpty()) {
                throw new ResolutionException(MISSING_DECLARATIONS, "Module map has no supported public headers: " + source);
            }
            return new PublicModule(name, List.copyOf(headers));
        }

        private void moduleReference() throws ResolutionException {
            if (!consume("*")) {
                identifier(true);
                while (consume(".")) {
                    if (consume("*")) {
                        return;
                    }
                    identifier(true);
                }
            }
        }

        private String identifier() throws ResolutionException {
            return identifier(false);
        }

        private String identifier(boolean allowQuoted) throws ResolutionException {
            if (position < tokens.size()) {
                Token token = tokens.get(position);
                if ((allowQuoted || !token.quoted()) && token.text().matches("[A-Za-z_][A-Za-z0-9_]*")) {
                    position++;
                    return token.text();
                }
            }
            throw malformed("Expected module identifier");
        }

        private String quoted() throws ResolutionException {
            if (position < tokens.size()) {
                Token token = tokens.get(position);
                if (token.quoted() && !token.text().isBlank()) {
                    position++;
                    return token.text();
                }
            }
            throw malformed("Expected quoted path or library name");
        }

        private boolean consume(String text) {
            if (position < tokens.size() && !tokens.get(position).quoted()
                    && tokens.get(position).text().equals(text)) {
                position++;
                return true;
            }
            return false;
        }

        private void require(String text) throws ResolutionException {
            if (!consume(text)) {
                throw malformed("Expected " + text);
            }
        }

        private ResolutionException malformed(String reason) {
            return new ResolutionException(MALFORMED_METADATA, reason + ": " + source);
        }

        private ResolutionException unsupported(String reason) {
            return new ResolutionException(UNSUPPORTED_METADATA, reason + ": " + source);
        }
    }

    private static List<Token> tokenize(String text, Path source) throws ResolutionException {
        List<Token> tokens = new ArrayList<>();
        int offset = 0;
        while (offset < text.length()) {
            char character = text.charAt(offset);
            if (Character.isWhitespace(character)) {
                offset++;
            } else if (text.startsWith("//", offset)) {
                int end = text.indexOf('\n', offset);
                offset = end < 0 ? text.length() : end;
            } else if (text.startsWith("/*", offset)) {
                int end = text.indexOf("*/", offset + 2);
                if (end < 0) {
                    throw new ResolutionException(MALFORMED_METADATA, "Unclosed module map comment: " + source);
                }
                offset = end + 2;
            } else if (character == '"') {
                int end = offset + 1;
                StringBuilder value = new StringBuilder();
                while (end < text.length() && text.charAt(end) != '"') {
                    char current = text.charAt(end++);
                    if (current == '\\') {
                        if (end == text.length()) {
                            break;
                        }
                        current = text.charAt(end++);
                        if (current != '"' && current != '\\') {
                            throw new ResolutionException(UNSUPPORTED_METADATA, "Unsupported module map string escape: " + source);
                        }
                    }
                    if (current == '\n' || current == '\r') {
                        throw new ResolutionException(MALFORMED_METADATA, "Multiline module map string: " + source);
                    }
                    value.append(current);
                }
                if (end >= text.length()) {
                    throw new ResolutionException(MALFORMED_METADATA, "Unclosed module map string: " + source);
                }
                tokens.add(new Token(value.toString(), true));
                offset = end + 1;
            } else if (Character.isLetterOrDigit(character) || character == '_') {
                int end = offset + 1;
                while (end < text.length()
                        && (Character.isLetterOrDigit(text.charAt(end)) || text.charAt(end) == '_')) {
                    end++;
                }
                tokens.add(new Token(text.substring(offset, end), false));
                offset = end;
            } else {
                tokens.add(new Token(String.valueOf(character), false));
                offset++;
            }
        }
        return tokens;
    }
}
