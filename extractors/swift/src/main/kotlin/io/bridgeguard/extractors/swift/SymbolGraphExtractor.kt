package io.bridgeguard.extractors.swift

import io.bridgeguard.core.ApiSnapshot
import io.bridgeguard.core.ApiTarget
import io.bridgeguard.core.ApiType
import io.bridgeguard.core.Availability
import io.bridgeguard.core.Declaration
import io.bridgeguard.core.DeclarationKind
import io.bridgeguard.core.ExtractionMetadata
import io.bridgeguard.core.InventoryScope
import io.bridgeguard.core.Nullability
import io.bridgeguard.core.Parameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.nio.file.Files
import java.nio.file.Path

class SymbolGraphException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

/** Normalizes compiler-emitted Swift symbol graph 0.6 data. Never guesses identities from names. */
class SymbolGraphExtractor {
    /** Corroborate the supported direct Objective-C inventory with a second compiler output.
     * A successful digester dump is required from the same live compiler invocation environment.
     * Saved graphs cannot establish this coverage by themselves.
     */
    fun corroborateLiveInventory(snapshot: ApiSnapshot, digesterFile: Path, publicHeaders: List<Path>): ApiSnapshot {
        try {
            val root = (Json.parseToJsonElement(Files.readString(digesterFile)) as JsonObject).obj("ABIRoot")
            if (root.integer("json_format_version") != 8) return limitedInventory(snapshot, "Unsupported Swift API Digester inventory format.")
            val headerPaths = publicHeaders.map { it.toRealPath() }.toSet()
            val inventory = mutableMapOf<InventoryScope, MutableSet<InventoryEntry>>()
            val uncertain = mutableSetOf<InventoryScope>()
            val nodes = mutableMapOf<InventoryEntry, JsonObject>()
            val ambiguousEntries = mutableSetOf<InventoryEntry>()
            val ownerPaths = mutableMapOf<String, List<String>>()
            fun visit(node: JsonObject, owner: String?, path: List<String>) {
                val nodeKind = node.text("kind")
                val declKind = node.textOrNull("declKind")
                val identity = node.textOrNull("usr")
                val module = node.textOrNull("moduleName")
                val printedName = node.textOrNull("printedName")
                if (module == snapshot.module && nodeKind != "Import") {
                    val kind = when (declKind) {
                        "Class" -> DeclarationKind.CLASS
                        "Protocol" -> DeclarationKind.PROTOCOL
                        "Func" -> if (owner == null) DeclarationKind.FUNCTION else DeclarationKind.METHOD
                        "Constructor" -> DeclarationKind.INITIALIZER
                        "Var" -> DeclarationKind.PROPERTY
                        "TypeAlias", "Enum", "EnumElement", "Struct", "AssociatedType", "Subscript" -> null
                        else -> throw SymbolGraphException("Unrecognized digester declaration shape")
                    }
                    if (kind in corroboratableKinds && kind != null) {
                        val scope = InventoryScope(kind, owner)
                        // Digester repeats inherited constructors under subclasses. Their USR refers to
                        // the declaring type, so they do not represent direct additions to that subclass.
                        val inheritedConstructor = kind == DeclarationKind.INITIALIZER && owner != null &&
                            identity?.startsWith("c:objc(cs)") == true && !identity.startsWith("$owner(") &&
                            node.boolOrNull("overriding") == true && node.boolOrNull("isFromExtension") != true
                        if (inheritedConstructor) {
                            uncertain += scope
                        } else {
                            val location = node.textOrNull("location")?.let { sourceLocation.matchEntire(it)?.groupValues?.get(1) }
                            val ownHeader = location?.let { runCatching { Path.of(it).toRealPath() }.getOrNull() in headerPaths } == true
                            if (!ownHeader || identity == null || !identity.startsWith("c:objc(") || printedName.isNullOrBlank()) {
                                uncertain += scope
                            } else {
                                // Graph type titles are fully qualified. Digester gives the short title
                                // beneath its lexical container. Preserve the complete path on both sides.
                                val title = if (kind in nominalKinds) (path + printedName).joinToString(".") else printedName
                                val entry = InventoryEntry(identity, owner, title)
                                if (!inventory.getOrPut(scope) { mutableSetOf() }.add(entry)) {
                                    uncertain += scope
                                    ambiguousEntries += entry
                                }
                                nodes[entry] = node
                            }
                        }
                    }
                }
                // External type containers are included for module-owned extension members.
                if (nodeKind == "TypeDecl") {
                    if (identity == null || printedName.isNullOrBlank()) throw SymbolGraphException("Invalid digester type container")
                    val qualified = path + printedName
                    ownerPaths[identity] = qualified
                    node.arrayOrNull("children")?.forEach { visit(it as JsonObject, identity, qualified) }
                }
            }
            root.array("children").forEach { visit(it as JsonObject, null, emptyList()) }
            val graph = snapshot.declarations.filter { it.kind in corroboratableKinds }
                .groupBy { InventoryScope(it.kind, it.owner) }
            val graphIdentities = snapshot.declarations.map { baseIdentity(it.identity) }.toSet()
            val supplements = mutableListOf<Declaration>()
            val exactScopes = mutableSetOf<InventoryScope>()
            val coveredScopes = mutableSetOf<InventoryScope>()
            val matchedOwners = mutableSetOf<String?>()
            val allScopes = graph.keys + inventory.keys + uncertain
            for (scope in allScopes) {
                val declarations = graph[scope].orEmpty()
                val observed = declarations.mapNotNull { declaration ->
                    val title = exportedTitle(declaration) ?: return@mapNotNull null
                    if (!declaration.identity.startsWith("c:objc(")) return@mapNotNull null
                    InventoryEntry(baseIdentity(declaration.identity), declaration.owner, title)
                }
                val expected = inventory[scope].orEmpty()
                val consistent = scope !in uncertain && observed.size == declarations.size && observed.toSet().size == observed.size && expected.containsAll(observed)
                if (consistent && observed.toSet() == expected) {
                    exactScopes += scope
                    coveredScopes += scope
                } else {
                    // Clang's symbol graph omits public underscore-prefixed declarations even when
                    // its digester and generated header expose them. Record these as partial observations
                    // rather than ignoring the discrepancy. Other graph omissions remain uncovered.
                    val absent = expected - observed.toSet()
                    val groups = absent.groupBy { it.identity }
                    val partial = absent.mapNotNull { entry ->
                        val node = nodes.getValue(entry)
                        val name = node.text("name")
                        val hiddenName = name.startsWith('_') || ownerPaths[entry.owner].orEmpty().any { it.startsWith('_') }
                        if (!hiddenName || entry.identity in graphIdentities || entry in ambiguousEntries) return@mapNotNull null
                        val distinctProjection = groups.getValue(entry.identity).size > 1
                        val identity = if (distinctProjection) "${entry.identity}#swift-projection:digester:${entry.name}" else entry.identity
                        val parameters = if (scope.kind in callableKinds) {
                            entry.name.substringAfter('(', "").removeSuffix(")").split(':').dropLast(1).map { Parameter(it, null) }
                        } else null
                        Declaration(identity = identity, kind = scope.kind,
                            name = if (scope.kind in nominalKinds) entry.name else name,
                            owner = entry.owner, parameters = parameters)
                    }
                    supplements += partial
                    if (consistent && partial.size == absent.size) coveredScopes += scope
                }
                if (scope in coveredScopes && scope.kind in nominalKinds && observed.isNotEmpty()) matchedOwners += observed.map { it.identity }
            }
            // Empty member inventories are meaningful for an independently matched owner. Do not
            // manufacture coverage for owners missing from both outputs or an empty module.
            val hasIndependentMatch = exactScopes.any { graph[it].orEmpty().isNotEmpty() }
            if (hasIndependentMatch) {
                matchedOwners += null
                matchedOwners += exactScopes.filter { graph[it].orEmpty().isNotEmpty() }.mapNotNull { it.owner }
                for (owner in matchedOwners) {
                    for (kind in corroboratableKinds) {
                        val scope = InventoryScope(kind, owner)
                        if (scope !in allScopes) coveredScopes += scope
                    }
                }
            } else {
                coveredScopes.clear()
                if (supplements.isEmpty()) return limitedInventory(snapshot, "Swift API Digester and the symbol graph did not establish a matching supported declaration inventory.")
            }
            // A compiler identifier repeated under distinct containers is ambiguous; keep those
            // scopes uncovered and avoid constructing a snapshot with duplicate observations.
            val duplicateSupplements = supplements.groupBy { it.identity }.filterValues { it.size > 1 }.keys
            val validSupplements = supplements.filterNot { it.identity in duplicateSupplements }
            supplements.filter { it.identity in duplicateSupplements }.forEach {
                coveredScopes -= InventoryScope(it.kind, it.owner)
            }
            val limitations = snapshot.extraction.limitations - incompleteInventory +
                "Swift API Digester corroborates direct Objective-C declaration inventories by kind and owner. Inherited initializer and unsupported Swift API inventories remain incomplete." +
                if (validSupplements.isNotEmpty()) listOf("Swift API Digester exposed ${validSupplements.size} underscore-prefixed declaration observations absent from the symbol graph. Their source signatures are incomplete; disappearance is checked against the candidate inventory.") else emptyList()
            return snapshot.copy(
                declarations = snapshot.declarations + validSupplements,
                extraction = snapshot.extraction.copy(
                    completeKinds = emptySet(),
                    completeScopes = coveredScopes,
                    toolchain = snapshot.extraction.toolchain + mapOf("inventoryMechanism" to "swift-symbolgraph-extract+swift-api-digester", "digesterFormat" to "8"),
                    limitations = limitations
                )
            ).normalized()
        } catch (_: Exception) {
            return limitedInventory(snapshot, "Swift API Digester returned an unsupported or malformed declaration inventory.")
        }
    }

    private fun baseIdentity(identity: String): String = identity.substringBefore("#swift-projection:")

    private fun limitedInventory(snapshot: ApiSnapshot, message: String): ApiSnapshot = snapshot.copy(
        extraction = snapshot.extraction.copy(completeKinds = emptySet(), completeScopes = emptySet(),
            limitations = snapshot.extraction.limitations + message)
    ).normalized()

    private fun exportedTitle(declaration: Declaration): String? = when (declaration.kind) {
        DeclarationKind.FUNCTION, DeclarationKind.METHOD, DeclarationKind.INITIALIZER -> declaration.parameters?.let { parameters ->
            if (parameters.any { it.label == null }) null
            else declaration.name + parameters.joinToString("", "(", ")") { "${it.label}:" }
        }
        else -> declaration.name
    }

    private data class InventoryEntry(val identity: String, val owner: String?, val name: String)

    fun extract(directory: Path, expectedModule: String, expectedTarget: ApiTarget): ApiSnapshot {
        if (!Files.isDirectory(directory)) throw SymbolGraphException("Symbol graph directory does not exist: $directory")
        val files = Files.list(directory).use { paths ->
            paths.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".symbols.json") }
                .sorted().toList()
        }
        return extractFiles(files, expectedModule, expectedTarget)
    }

    fun extractFiles(files: List<Path>, expectedModule: String, expectedTarget: ApiTarget): ApiSnapshot {
        if (files.isEmpty()) throw SymbolGraphException("No .symbols.json files found; extraction is inconclusive")
        val graphs = files.map { file -> readGraph(file, expectedModule, expectedTarget) }
        val metadata = graphs.map { it.metadata }.distinct().singleOrNull()
            ?: throw SymbolGraphException("Symbol graphs have inconsistent compiler or deployment metadata")
        val relationships = graphs.flatMap { it.relationships }.distinct().groupBy { it.source }
        val skipped = sortedSetOf<String>()
        val declarations = sortedMapOf<String, Declaration>()
        for (symbol in graphs.flatMap { it.symbols }) {
            val kindIdentifier = symbol.obj("kind").text("identifier")
            val kind = supportedKinds[kindIdentifier]
            val access = symbol.textOrNull("accessLevel")
            if (kind == null || access !in setOf("public", "open")) {
                skipped += if (kind == null) kindIdentifier else "access:${access ?: "unknown"}"
                continue
            }
            val identity = symbol.obj("identifier").text("precise")
            if (identity.isBlank()) throw SymbolGraphException("Blank precise identifier in $kindIdentifier")
            val declaration = try {
                val imported = declaration(symbol, identity, kind, relationships[identity].orEmpty(), expectedTarget)
                // Swift's Clang importer emits the completion-handler method and its async projection
                // with the same Objective-C precise identifier. Preserve the original owner and selector,
                // and distinguish the explicit async projection even if only one projection was emitted.
                val asyncProjection = kind == DeclarationKind.METHOD && identity.startsWith("c:objc(") &&
                    imported.isAsync == true
                (if (asyncProjection) imported.copy(identity = "$identity#swift-projection:async") else imported).normalized()
            } catch (error: IllegalArgumentException) {
                throw SymbolGraphException("Invalid symbol $identity: ${error.message}", error)
            }
            val previous = declarations.putIfAbsent(declaration.identity, declaration)
            if (previous != null && previous != declaration) {
                throw SymbolGraphException("Conflicting declarations for precise identifier ${declaration.identity}")
            }
        }
        if (declarations.isEmpty()) throw SymbolGraphException("No supported public symbols found; extraction is inconclusive")
        val limitations = mutableListOf(
            incompleteInventory,
            "Type spellings and optionality are derived from structured Swift fragments; aliases and semantic generic constraints are unresolved.",
            "Apple availability, callable effects, Objective-C selectors, and class extensibility are populated only where explicit evidence exists.",
            "Framework dependencies, binary compatibility, direct Swift export, and consumer behavior are outside this extractor's verified scope.",
            "Generic bounds, static/instance distinctions, and accessor-specific availability are not modeled."
        )
        if (skipped.isNotEmpty()) limitations += "Skipped symbol categories: ${skipped.joinToString(", ")}."
        return ApiSnapshot(
            module = expectedModule,
            target = expectedTarget,
            extraction = ExtractionMetadata(
                method = "swift-symbolgraph-extract",
                identityScheme = "swift-symbol-graph-precise",
                completeKinds = emptySet(),
                toolchain = metadata + ("symbolGraphParserVersion" to "3"),
                limitations = limitations
            ),
            declarations = declarations.values.toList()
        ).normalized()
    }

    private fun readGraph(file: Path, expectedModule: String, expectedTarget: ApiTarget): Graph {
        try {
            val root = Json.parseToJsonElement(Files.readString(file)) as? JsonObject
                ?: throw SymbolGraphException("Root must be a JSON object")
            val meta = root.obj("metadata")
            val format = meta.obj("formatVersion")
            val major = format.integer("major")
            val minor = format.integer("minor")
            val patch = format.integer("patch")
            if (major != 0 || minor != 6 || patch < 0) {
                throw SymbolGraphException("Unsupported symbol graph format $major.$minor.$patch (expected 0.6.x)")
            }
            val module = root.obj("module")
            val moduleName = module.text("name")
            if (moduleName != expectedModule) throw SymbolGraphException("Expected module $expectedModule, got $moduleName")
            val platform = module.obj("platform")
            if (platform.text("vendor") != "apple") throw SymbolGraphException("Only Apple symbol graphs are supported")
            val system = platform.obj("operatingSystem")
            val operatingSystem = system.text("name").let { if (it == "macosx") "macos" else it }
            val target = ApiTarget(operatingSystem, platform.textOrNull("environment"), platform.text("architecture"))
            if (target != expectedTarget) throw SymbolGraphException("Expected target $expectedTarget, got $target")
            val toolchain = sortedMapOf("swift" to meta.text("generator"), "symbolGraphFormat" to "$major.$minor.$patch")
            system.objOrNull("minimumVersion")?.let { toolchain["deploymentTarget"] = version(it) }
            val symbols = root.array("symbols").map { it as? JsonObject ?: throw SymbolGraphException("Invalid symbol entry") }
            val relationships = root.array("relationships").map {
                val item = it as? JsonObject ?: throw SymbolGraphException("Invalid relationship entry")
                Relationship(item.text("kind"), item.text("source"), item.text("target"))
            }
            return Graph(toolchain, symbols, relationships)
        } catch (error: Exception) {
            throw SymbolGraphException("Invalid symbol graph $file: ${error.message}", error)
        }
    }

    private fun declaration(
        symbol: JsonObject,
        identity: String,
        kind: DeclarationKind,
        relationships: List<Relationship>,
        target: ApiTarget
    ): Declaration {
        val title = symbol.obj("names").text("title")
        val callable = kind in setOf(DeclarationKind.FUNCTION, DeclarationKind.METHOD, DeclarationKind.INITIALIZER, DeclarationKind.ENUM_CASE)
        val name = if (callable) title.substringBefore('(') else title
        val ownerCandidates = relationships.filter { it.kind in setOf("memberOf", "requirementOf", "optionalRequirementOf") }
            .map { it.target }.distinct()
        if (ownerCandidates.size > 1) throw SymbolGraphException("Conflicting owners for $identity")
        val required = when {
            relationships.any { it.kind == "requirementOf" } && relationships.any { it.kind == "optionalRequirementOf" } ->
                throw SymbolGraphException("Conflicting protocol requirement for $identity")
            relationships.any { it.kind == "requirementOf" } -> true
            relationships.any { it.kind == "optionalRequirementOf" } -> false
            else -> null
        }
        val signature = symbol.objOrNull("functionSignature")
        val fragments = fragments(symbol.arrayOrNull("declarationFragments"))
        val externalLabels = title.substringAfter('(', "").removeSuffix(")").split(':').dropLast(1)
        val parameterEntries = signature?.arrayOrNull("parameters")
        val parameters = parameterEntries?.mapIndexed { index, entry ->
            val parameter = entry as? JsonObject ?: throw SymbolGraphException("Invalid function parameter for $identity")
            val type = afterColon(fragments(parameter.arrayOrNull("declarationFragments")))
            val label = externalLabels.takeIf { it.size == parameterEntries.size }?.get(index)?.takeIf { it.isNotBlank() }
            Parameter(label, parseType(type))
        } ?: if (signature != null && title.endsWith("()")) emptyList() else null
        val returnType = signature?.arrayOrNull("returns")?.let { parseType(fragments(it)) }
        val propertyType = if (kind == DeclarationKind.PROPERTY) parseType(propertyTypeFragments(fragments)) else null
        val writable = if (kind == DeclarationKind.PROPERTY) propertyWritable(fragments) else null
        val open = if (kind == DeclarationKind.CLASS) when (symbol.text("accessLevel")) {
            "open" -> true
            "public" -> false
            else -> null
        } else null
        val selector = if (kind in setOf(DeclarationKind.METHOD, DeclarationKind.INITIALIZER) && identity.startsWith("c:objc(")) {
            objcSelector.find(identity)?.groupValues?.get(1)
        } else null
        val genericParameters = symbol.objOrNull("swiftGenerics")?.arrayOrNull("parameters")?.map {
            (it as? JsonObject ?: throw SymbolGraphException("Invalid generic parameter for $identity")).text("name")
        }
        return Declaration(
            identity = identity,
            kind = kind,
            name = name,
            owner = ownerCandidates.singleOrNull(),
            parameters = parameters,
            returnType = returnType,
            propertyType = propertyType,
            writable = writable,
            required = required,
            open = open,
            availability = availability(symbol, target),
            selector = selector,
            genericParameters = genericParameters,
            inheritance = relationships.targets("inheritsFrom"),
            conformances = relationships.targets("conformsTo"),
            isThrowing = if (kind in callableKinds) callableEffects(fragments)?.any { it == "throws" || it == "rethrows" } else null,
            isAsync = if (kind in callableKinds) callableEffects(fragments)?.contains("async") else null
        )
    }

    private fun availability(symbol: JsonObject, target: ApiTarget): Availability? {
        val domain = when (target.platform) { "macos" -> "macOS"; "ios" -> "iOS"; else -> return null }
        val values = symbol.arrayOrNull("availability")?.map { it as? JsonObject ?: throw SymbolGraphException("Invalid availability entry") }
            ?.filter { it.textOrNull("domain") in setOf(domain, "*") || it.textOrNull("domain") == null }.orEmpty()
        if (values.isEmpty()) return null
        val introduced = values.mapNotNull { it.objOrNull("introduced")?.let(::version) }.distinct()
        val unavailable = values.mapNotNull { it.boolOrNull("isUnconditionallyUnavailable") }.distinct()
        val deprecated = values.mapNotNull { value ->
            if (value.objOrNull("deprecated") != null) true else value.boolOrNull("isUnconditionallyDeprecated")
        }.distinct()
        val obsoleted = values.mapNotNull { it.objOrNull("obsoleted")?.let(::version) }.distinct()
        if (introduced.size > 1 || unavailable.size > 1 || deprecated.size > 1 || obsoleted.size > 1) return null
        return Availability(introduced.singleOrNull(), unavailable.singleOrNull(), deprecated.singleOrNull(), obsoleted.singleOrNull())
    }

    private fun version(version: JsonObject): String {
        val major = version.integer("major")
        val minor = version.intOrNull("minor") ?: 0
        val patch = version.intOrNull("patch") ?: 0
        if (major < 0 || minor < 0 || patch < 0) throw SymbolGraphException("Invalid negative version component")
        return "$major.$minor.$patch"
    }

    private fun fragments(array: JsonArray?): List<Fragment> = array?.map {
        val item = it as? JsonObject ?: throw SymbolGraphException("Invalid declaration fragment")
        Fragment(item.text("kind"), item.text("spelling"), item.textOrNull("preciseIdentifier"))
    }.orEmpty()

    /** Collect only the callable's own effects after its parameter list. A nested closure
     * in its parameters or return type can independently be async or throwing.
     */
    private fun callableEffects(fragments: List<Fragment>): Set<String>? {
        var callable = false
        var parameters = false
        var depth = 0
        val effects = mutableSetOf<String>()
        for (fragment in fragments) {
            if (fragment.kind == "keyword" && fragment.spelling in setOf("func", "init")) callable = true
            if (!callable) continue
            if (fragment.kind == "keyword" && fragment.spelling in setOf("async", "throws", "rethrows") && parameters && depth == 0) {
                effects += fragment.spelling
            }
            if (fragment.kind != "text") continue
            for ((index, character) in fragment.spelling.withIndex()) {
                when (character) {
                    '(' -> { parameters = true; depth++ }
                    ')' -> depth--
                    '-' -> if (parameters && depth == 0 && fragment.spelling.getOrNull(index + 1) == '>') return effects
                }
            }
        }
        return effects.takeIf { parameters && depth == 0 }
    }

    private fun afterColon(fragments: List<Fragment>): List<Fragment> {
        val index = fragments.indexOfFirst { it.kind == "text" && it.spelling.trimStart().startsWith(":") }
        if (index == -1) return emptyList()
        val text = fragments[index].spelling.trimStart().removePrefix(":")
        return listOf(Fragment("text", text, null)) + fragments.drop(index + 1)
    }

    private fun propertyTypeFragments(fragments: List<Fragment>): List<Fragment> {
        val result = mutableListOf<Fragment>()
        for (fragment in afterColon(fragments)) {
            if (fragment.kind == "text" && '{' in fragment.spelling) {
                result += fragment.copy(spelling = fragment.spelling.substringBefore('{'))
                break
            }
            result += fragment
        }
        return result
    }

    private fun propertyWritable(fragments: List<Fragment>): Boolean? {
        val keywords = fragments.filter { it.kind == "keyword" }.map { it.spelling }.toSet()
        return when {
            "let" in keywords -> false
            "get" in keywords && "set" in keywords -> true
            "get" in keywords -> false
            else -> null
        }
    }

    private fun parseType(fragments: List<Fragment>): ApiType? {
        val spelling = fragments.joinToString("") { it.spelling }.trim().replace(Regex("\\s+"), " ")
        if (spelling.isEmpty() || '=' in spelling) return null
        // Arrow types can have optional return types; do not mistake their suffix for outer optionality.
        if ("->" in spelling) return ApiType(spelling, Nullability.UNKNOWN)
        if (spelling.endsWith('?')) return ApiType(spelling.dropLast(1).trimEnd(), Nullability.NULLABLE)
        if (spelling.endsWith('!')) return ApiType(spelling, Nullability.UNKNOWN)
        val identifiers = fragments.filter { it.kind == "typeIdentifier" }
        val identifier = identifiers.singleOrNull()?.identity
        val firstIdentifier = identifiers.firstOrNull()
        val concrete = spelling == "()" || (identifier != null && knownSwiftTypes[spelling] == identifier) ||
            (identifier?.startsWith("c:objc(cs)") == true && identifiers.single().spelling == spelling) ||
            (firstIdentifier?.identity?.startsWith("c:objc(cs)") == true && spelling.startsWith("${firstIdentifier.spelling}<") && spelling.endsWith('>')) ||
            (spelling.startsWith("[") && spelling.endsWith("]") && identifiers.isNotEmpty())
        return ApiType(spelling, if (concrete) Nullability.NON_NULL else Nullability.UNKNOWN)
    }

    private data class Fragment(val kind: String, val spelling: String, val identity: String?)
    private data class Relationship(val kind: String, val source: String, val target: String)
    private data class Graph(val metadata: Map<String, String>, val symbols: List<JsonObject>, val relationships: List<Relationship>)
    private fun List<Relationship>.targets(kind: String): List<String>? = filter { it.kind == kind }
        .map { it.target }.distinct().sorted().takeIf { it.isNotEmpty() }

    private companion object {
        const val incompleteInventory = "Complete symbol graph inventory coverage is not established for generated KMP artifacts; absent declarations are inconclusive."
        val sourceLocation = Regex("(.+):[0-9]+:[0-9]+")
        val nominalKinds = setOf(DeclarationKind.CLASS, DeclarationKind.PROTOCOL)
        val callableKinds = setOf(DeclarationKind.FUNCTION, DeclarationKind.METHOD, DeclarationKind.INITIALIZER)
        val corroboratableKinds = setOf(DeclarationKind.CLASS, DeclarationKind.PROTOCOL, DeclarationKind.METHOD, DeclarationKind.INITIALIZER, DeclarationKind.PROPERTY)
        val supportedKinds = mapOf(
            "swift.class" to DeclarationKind.CLASS,
            "swift.protocol" to DeclarationKind.PROTOCOL,
            "swift.enum" to DeclarationKind.ENUM,
            "swift.enum.case" to DeclarationKind.ENUM_CASE,
            "swift.func" to DeclarationKind.FUNCTION,
            "swift.method" to DeclarationKind.METHOD,
            "swift.type.method" to DeclarationKind.METHOD,
            "swift.init" to DeclarationKind.INITIALIZER,
            "swift.property" to DeclarationKind.PROPERTY,
            "swift.type.property" to DeclarationKind.PROPERTY,
            "swift.struct" to DeclarationKind.STRUCT,
            "swift.typealias" to DeclarationKind.TYPE_ALIAS
        )
        val objcSelector = Regex("\\((?:im|cm)\\)(.+)$")
        val knownSwiftTypes = mapOf("String" to "s:SS", "Bool" to "s:Sb", "Int" to "s:Si", "UInt" to "s:Su", "Double" to "s:Sd", "Float" to "s:Sf",
            "Int8" to "s:s4Int8V", "Int16" to "s:s5Int16V", "Int32" to "s:s5Int32V", "Int64" to "s:s5Int64V", "UInt8" to "s:s5UInt8V", "UInt16" to "s:s6UInt16V", "UInt32" to "s:s6UInt32V", "UInt64" to "s:s6UInt64V")
    }
}

private fun JsonObject.obj(key: String): JsonObject = objOrNull(key) ?: throw SymbolGraphException("Missing object '$key'")
private fun JsonObject.array(key: String): JsonArray = arrayOrNull(key) ?: throw SymbolGraphException("Missing array '$key'")
private fun JsonObject.text(key: String): String = textOrNull(key) ?: throw SymbolGraphException("Missing text '$key'")
private fun JsonObject.integer(key: String): Int = intOrNull(key) ?: throw SymbolGraphException("Missing integer '$key'")
private fun JsonObject.objOrNull(key: String): JsonObject? = get(key)?.let { it as? JsonObject ?: throw SymbolGraphException("Expected object '$key'") }
private fun JsonObject.arrayOrNull(key: String): JsonArray? = get(key)?.let { it as? JsonArray ?: throw SymbolGraphException("Expected array '$key'") }
private fun JsonObject.textOrNull(key: String): String? = get(key)?.let {
    (it as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.content ?: throw SymbolGraphException("Expected text '$key'")
}
private fun JsonObject.intOrNull(key: String): Int? = get(key)?.let {
    (it as? JsonPrimitive)?.takeUnless { primitive -> primitive.isString }?.content?.toIntOrNull() ?: throw SymbolGraphException("Expected integer '$key'")
}
private fun JsonObject.boolOrNull(key: String): Boolean? = get(key)?.let {
    (it as? JsonPrimitive)?.takeUnless { primitive -> primitive.isString }?.booleanOrNull ?: throw SymbolGraphException("Expected boolean '$key'")
}
