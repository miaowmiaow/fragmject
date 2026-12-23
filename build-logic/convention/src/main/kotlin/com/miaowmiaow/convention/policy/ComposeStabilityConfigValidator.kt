package com.miaowmiaow.convention.policy

/**
 * Compose 稳定性配置校验（双向）：
 * - 配置 → 源码：`compose_stability_config.conf` 中的类必须在 `core/model` 有声明（无幽灵类）；
 * - 源码 → 配置：`core/model` 中满足“稳定数据类”条件、且未在排除清单中的类必须登记到配置。
 *
 * 稳定性判定口径（与 Compose 强跳过/稳定性配置配套）：
 * - 必须是 `data class`，主构造属性全部为 `val`，类体内无 `var` 属性；
 * - 字段类型为不可变基础类型、可空变体、只读集合（`List`/`Set`/`Map`，元素同样稳定），
 *   或同为稳定的 `data class`（允许 `Tree` 这类递归引用）；
 * - 基类若在本模块内声明且不稳定（如含 `var` 的 `Coin`），子类视为不稳定；
 * - 排除清单用于登记“有意不入配置”的类，并校验其真实存在，防止清单腐化。
 *
 * 仅基于源码文本解析（不引入 Kotlin PSI/编译器依赖），覆盖本仓库 `core/model` 的声明形态。
 */
internal object ComposeStabilityConfigValidator {

    /**
     * 有意不登记到 `compose_stability_config.conf` 的类；值为原因。
     * 新增/删除这些类时必须同步维护本表，否则任务会以“排除清单失效/冲突”失败。
     */
    val defaultExcludedTypes: Map<String, String> = linkedMapOf(
        "com.miaowmiaow.core.model.Coin" to "open class，含 var username",
        "com.miaowmiaow.core.model.MyCoin" to "继承 Coin，间接持有 var username",
        "com.miaowmiaow.core.model.CoinRankData" to "持有 List<Coin>，Coin 含 var username",
        "com.miaowmiaow.core.model.MyCoinData" to "持有 List<MyCoin>，MyCoin 继承 Coin",
        "com.miaowmiaow.core.model.ShareArticle" to "持有 Coin（含 var username）",
    )

    data class ValidationResult(
        val ghostConfiguredTypes: List<String>,
        val missingStableTypes: List<String>,
        val staleExcludedTypes: List<String>,
        val conflictingExcludedTypes: List<String>,
    ) {
        val isValid: Boolean
            get() = ghostConfiguredTypes.isEmpty() &&
                missingStableTypes.isEmpty() &&
                staleExcludedTypes.isEmpty() &&
                conflictingExcludedTypes.isEmpty()

        fun errorMessage(): String = buildString {
            if (ghostConfiguredTypes.isNotEmpty()) {
                appendLine("compose_stability_config.conf 含幽灵类（core/model 源码中无定义）：")
                ghostConfiguredTypes.forEach { appendLine("  - $it") }
            }
            if (missingStableTypes.isNotEmpty()) {
                appendLine("compose_stability_config.conf 缺少稳定数据类（core/model 中已满足稳定性条件）：")
                missingStableTypes.forEach { appendLine("  - $it") }
                appendLine("  处理：追加到 compose_stability_config.conf；若有意不登记，请在")
                appendLine("  ComposeStabilityConfigValidator.defaultExcludedTypes 中登记原因。")
            }
            if (staleExcludedTypes.isNotEmpty()) {
                appendLine("稳定性排除清单包含已不存在的类型（请显式清理）：")
                staleExcludedTypes.forEach { appendLine("  - $it") }
            }
            if (conflictingExcludedTypes.isNotEmpty()) {
                appendLine("稳定性排除清单与 compose_stability_config.conf 同时包含：")
                conflictingExcludedTypes.forEach { appendLine("  - $it") }
            }
        }.trim()
    }

    fun validate(
        sourceFiles: Map<String, String>,
        configuredTypes: List<String>,
        excludedTypes: Map<String, String> = defaultExcludedTypes,
    ): ValidationResult {
        val declarations = sourceFiles.values.flatMap(::parseDeclarations)
        val byName = declarations.associateBy { it.fullName }
        val configured = configuredTypes
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toSet()

        val ghost = configured.filter { it !in byName }.sorted()
        val evaluator = StabilityEvaluator(byName)
        val excluded = excludedTypes.keys
        val missingStable = declarations
            .filter { it.kind == DeclKind.DATA_CLASS && evaluator.isStable(it.fullName) }
            .map { it.fullName }
            .filter { it !in configured && it !in excluded }
            .sorted()
        val staleExcluded = excluded.filter { it !in byName }.sorted()
        val conflictingExcluded = excluded.filter { it in configured }.sorted()

        return ValidationResult(
            ghostConfiguredTypes = ghost,
            missingStableTypes = missingStable,
            staleExcludedTypes = staleExcluded,
            conflictingExcludedTypes = conflictingExcluded,
        )
    }

    // ---------------------------------------------------------------------
    // 源码解析
    // ---------------------------------------------------------------------

    private enum class DeclKind { DATA_CLASS, CLASS, INTERFACE, OBJECT, ENUM }

    private data class Property(val name: String, val type: String, val mutable: Boolean)

    private data class Declaration(
        val fullName: String,
        val packageName: String,
        val kind: DeclKind,
        val properties: List<Property>,
        val supertypes: List<String>,
        val hasBodyMutableProperty: Boolean,
    )

    private val packageRegex = Regex("""(?m)^\s*package\s+([A-Za-z_][A-Za-z0-9_.]*)""")
    private val topLevelTypeRegex = Regex(
        """\b(data\s+class|enum\s+class|class|interface|object)\s+([A-Za-z_][A-Za-z0-9_]*)""",
    )
    private val propertyRegex = Regex("""\b(val|var)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val varPropertyRegex = Regex("""\bvar\s+[A-Za-z_][A-Za-z0-9_]*""")
    private val identifierRegex = Regex("""[A-Za-z_][A-Za-z0-9_]*""")

    private val constructorModifiers = setOf(
        "constructor", "private", "public", "internal", "protected", "override",
    )

    private fun parseDeclarations(rawSource: String): List<Declaration> {
        val source = sanitize(rawSource)
        val packageName = packageRegex.find(source)?.groupValues?.get(1).orEmpty()
        val topLevelMatches = topLevelMatches(source)
        return topLevelMatches.mapIndexed { index, match ->
            val end = if (index + 1 < topLevelMatches.size) topLevelMatches[index + 1].range.first else source.length
            val slice = source.substring(match.range.first, end)
            parseDeclaration(slice, packageName, match.groupValues[1], match.groupValues[2])
        }
    }

    private fun topLevelMatches(source: String): List<MatchResult> {
        val result = mutableListOf<MatchResult>()
        var depth = 0
        var cursor = 0
        var match: MatchResult? = topLevelTypeRegex.find(source)
        while (match != null) {
            var index = cursor
            while (index < match.range.first) {
                when (source[index]) {
                    '{' -> depth++
                    '}' -> if (depth > 0) depth--
                }
                index++
            }
            cursor = match.range.first
            if (depth == 0) result += match
            match = match.next()
        }
        return result
    }

    private fun parseDeclaration(slice: String, packageName: String, keyword: String, name: String): Declaration {
        val kind = when {
            keyword.startsWith("data") -> DeclKind.DATA_CLASS
            keyword.startsWith("enum") -> DeclKind.ENUM
            keyword.startsWith("class") -> DeclKind.CLASS
            keyword.startsWith("interface") -> DeclKind.INTERFACE
            else -> DeclKind.OBJECT
        }
        val fullName = if (packageName.isEmpty()) name else "$packageName.$name"
        if (kind == DeclKind.INTERFACE || kind == DeclKind.OBJECT || kind == DeclKind.ENUM) {
            return Declaration(fullName, packageName, kind, emptyList(), emptyList(), false)
        }
        val keywordIndex = slice.indexOf(keyword)
        val nameIndex = slice.indexOf(name, startIndex = keywordIndex + keyword.length)
        val afterName = if (nameIndex >= 0) slice.substring(nameIndex + name.length) else ""
        val header = parseHeader(afterName)
        return Declaration(
            fullName = fullName,
            packageName = packageName,
            kind = kind,
            properties = header.properties,
            supertypes = header.supertypes,
            hasBodyMutableProperty = header.hasBodyMutableProperty,
        )
    }

    private data class Header(
        val properties: List<Property>,
        val supertypes: List<String>,
        val hasBodyMutableProperty: Boolean,
    )

    private fun parseHeader(text: String): Header {
        var cursor = skipWhitespace(text, 0)
        if (cursor < text.length && text[cursor] == '<') {
            cursor = skipBalanced(text, cursor, '<', '>')
        }
        while (cursor < text.length) {
            cursor = skipWhitespace(text, cursor)
            if (cursor >= text.length) break
            when (text[cursor]) {
                '(', ':', '{' -> break
                '@' -> cursor = skipAnnotation(text, cursor)
                else -> {
                    val word = readIdentifier(text, cursor) ?: break
                    if (word !in constructorModifiers) break
                    cursor += word.length
                }
            }
        }

        val properties = mutableListOf<Property>()
        var afterConstructor = cursor
        if (cursor < text.length && text[cursor] == '(') {
            val close = findClosing(text, cursor, '(', ')')
            if (close < 0) return Header(emptyList(), emptyList(), false)
            val params = splitTopLevel(text.substring(cursor + 1, close), ',')
            properties += params.mapNotNull(::parseProperty)
            afterConstructor = close + 1
        }

        val rest = text.substring(afterConstructor)
        val firstBrace = rest.indexOf('{')
        val headerRest = if (firstBrace >= 0) rest.substring(0, firstBrace) else rest
        val supertypes = parseSupertypes(headerRest)
        val hasBodyVar = if (firstBrace >= 0) {
            val bodyEnd = rest.lastIndexOf('}')
            val body = if (bodyEnd > firstBrace) rest.substring(firstBrace + 1, bodyEnd) else rest.substring(firstBrace + 1)
            varPropertyRegex.containsMatchIn(body)
        } else {
            false
        }
        return Header(properties, supertypes, hasBodyVar)
    }

    private fun parseProperty(raw: String): Property? {
        var segment = raw.trim()
        if (segment.isEmpty()) return null
        while (segment.startsWith("@")) {
            val end = skipAnnotation(segment, 0)
            if (end <= 0) break
            segment = segment.substring(end).trimStart()
        }
        val match = propertyRegex.find(segment) ?: return null
        val name = match.groupValues[2]
        val afterName = segment.substring(match.range.last + 1).trimStart()
        if (!afterName.startsWith(":")) return null
        val type = cutAtTopLevelEquals(afterName.substring(1)).trim()
        return Property(name = name, type = type, mutable = match.groupValues[1] == "var")
    }

    private fun parseSupertypes(headerRest: String): List<String> {
        val colon = headerRest.indexOf(':')
        if (colon < 0) return emptyList()
        return splitTopLevel(headerRest.substring(colon + 1), ',').mapNotNull { raw ->
            var part = raw.trim()
            while (part.startsWith("@")) {
                val end = skipAnnotation(part, 0)
                if (end <= 0) break
                part = part.substring(end).trimStart()
            }
            val stopIndex = part.indexOfAny(charArrayOf('(', '<', ' ', '\t', '\n', '{'))
            val rawName = (if (stopIndex >= 0) part.substring(0, stopIndex) else part).substringAfterLast('.')
            rawName.takeIf { identifierRegex.matches(it) }
        }
    }

    private fun cutAtTopLevelEquals(typeWithDefault: String): String {
        val depths = intArrayOf(0, 0, 0, 0) // (), [], {}, <>
        var previousNonWhitespace = ' '
        for ((index, char) in typeWithDefault.withIndex()) {
            when (char) {
                '(' -> depths[0]++
                ')' -> if (depths[0] > 0) depths[0]--
                '[' -> depths[1]++
                ']' -> if (depths[1] > 0) depths[1]--
                '{' -> depths[2]++
                '}' -> if (depths[2] > 0) depths[2]--
                '<' -> depths[3]++
                '>' -> if (previousNonWhitespace != '-' && depths[3] > 0) depths[3]--
                '=' -> if (depths.all { it == 0 }) return typeWithDefault.substring(0, index)
            }
            if (!char.isWhitespace()) previousNonWhitespace = char
        }
        return typeWithDefault
    }

    private fun splitTopLevel(text: String, delimiter: Char): List<String> {
        val parts = mutableListOf<String>()
        val start = StringBuilder()
        var round = 0
        var square = 0
        var curly = 0
        var angle = 0
        var previousNonWhitespace = ' '
        for (char in text) {
            when (char) {
                '(' -> round++
                ')' -> if (round > 0) round--
                '[' -> square++
                ']' -> if (square > 0) square--
                '{' -> curly++
                '}' -> if (curly > 0) curly--
                '<' -> angle++
                '>' -> if (previousNonWhitespace != '-' && angle > 0) angle--
            }
            if (char == delimiter && round == 0 && square == 0 && curly == 0 && angle == 0) {
                parts += start.toString()
                start.setLength(0)
            } else {
                start.append(char)
            }
            if (!char.isWhitespace()) previousNonWhitespace = char
        }
        parts += start.toString()
        return parts
    }

    private fun skipWhitespace(text: String, start: Int): Int {
        var index = start
        while (index < text.length && text[index].isWhitespace()) index++
        return index
    }

    private fun readIdentifier(text: String, start: Int): String? =
        identifierRegex.matchAt(text, start)?.value

    private fun skipAnnotation(text: String, start: Int): Int {
        var index = start + 1 // skip '@'
        while (index < text.length) {
            val char = text[index]
            if (char.isLetterOrDigit() || char == '_' || char == '.' || char == ':') index++ else break
        }
        val afterName = skipWhitespace(text, index)
        return if (afterName < text.length && text[afterName] == '(') {
            skipBalanced(text, afterName, '(', ')')
        } else {
            index
        }
    }

    private fun skipBalanced(text: String, start: Int, open: Char, close: Char): Int {
        val end = findClosing(text, start, open, close)
        return if (end < 0) start + 1 else end + 1
    }

    private fun findClosing(text: String, start: Int, open: Char, close: Char): Int {
        var depth = 0
        for (index in start until text.length) {
            when (text[index]) {
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) return index
                }
            }
        }
        return -1
    }

    /** 去掉注释与字符串/字符字面量内容，保留换行与结构字符，避免注释里的 class/var 干扰解析。 */
    private fun sanitize(source: String): String {
        val out = StringBuilder(source.length)
        var index = 0
        while (index < source.length) {
            when {
                source.startsWith("//", index) -> {
                    while (index < source.length && source[index] != '\n') {
                        out.append(' ')
                        index++
                    }
                }
                source.startsWith("/*", index) -> {
                    var depth = 0
                    while (index < source.length) {
                        if (source.startsWith("/*", index)) {
                            depth++
                            out.append("  ")
                            index += 2
                        } else if (source.startsWith("*/", index)) {
                            depth--
                            out.append("  ")
                            index += 2
                            if (depth == 0) break
                        } else {
                            out.append(if (source[index] == '\n') '\n' else ' ')
                            index++
                        }
                    }
                }
                source.startsWith("\"\"\"", index) -> {
                    out.append("\"\"\"")
                    index += 3
                    while (index < source.length && !source.startsWith("\"\"\"", index)) {
                        out.append(if (source[index] == '\n') '\n' else ' ')
                        index++
                    }
                    if (index < source.length) {
                        out.append("\"\"\"")
                        index += 3
                    }
                }
                source[index] == '"' || source[index] == '\'' -> {
                    val quote = source[index]
                    out.append(quote)
                    index++
                    while (index < source.length) {
                        val char = source[index]
                        if (char == '\\') {
                            out.append("  ")
                            index += 2
                            continue
                        }
                        out.append(if (char == '\n') '\n' else ' ')
                        index++
                        if (char == quote) break
                    }
                }
                else -> {
                    out.append(source[index])
                    index++
                }
            }
        }
        return out.toString()
    }

    // ---------------------------------------------------------------------
    // 稳定性判定
    // ---------------------------------------------------------------------

    private val immutableTypes = setOf(
        "String", "Boolean", "Byte", "Short", "Int", "Long", "Float", "Double", "Char",
    )

    /** 只读集合接口（值为泛型参数个数）；Mutable* 与各种 Array 均不在允许列表内。 */
    private val readOnlyCollections = mapOf("List" to 1, "Set" to 1, "Map" to 2)

    private class StabilityEvaluator(private val declarations: Map<String, Declaration>) {

        private val cache = mutableMapOf<String, Boolean>()
        private val visiting = mutableSetOf<String>()

        fun isStable(fullName: String): Boolean {
            val declaration = declarations[fullName] ?: return false
            return isStable(declaration)
        }

        private fun isStable(declaration: Declaration): Boolean {
            if (declaration.kind == DeclKind.ENUM) return true
            if (declaration.kind != DeclKind.DATA_CLASS) return false
            cache[declaration.fullName]?.let { return it }
            if (!visiting.add(declaration.fullName)) return true

            val stable = declaration.properties.isNotEmpty() &&
                !declaration.hasBodyMutableProperty &&
                declaration.properties.all { property ->
                    !property.mutable && isStableType(property.type, declaration.packageName)
                } &&
                declaration.supertypes.all { supertype ->
                    isStableSupertype(supertype, declaration.packageName)
                }

            visiting.remove(declaration.fullName)
            cache[declaration.fullName] = stable
            return stable
        }

        private fun isStableSupertype(supertype: String, packageName: String): Boolean {
            val declaration = resolveDeclaration(supertype, packageName) ?: return true
            return declaration.kind == DeclKind.INTERFACE || declaration.kind == DeclKind.ENUM || isStable(declaration)
        }

        private fun isStableType(rawType: String, packageName: String): Boolean {
            var type = rawType.trim()
            if (type.isEmpty()) return false
            while (type.endsWith("?")) type = type.dropLast(1).trimEnd()
            if (type.isEmpty()) return false

            if (type in immutableTypes || type.removePrefix("kotlin.") in immutableTypes) return true

            val genericStart = type.indexOf('<')
            if (genericStart > 0) {
                if (!type.endsWith(">")) return false
                val base = type.substring(0, genericStart).trim().substringAfterLast('.')
                val arity = readOnlyCollections[base] ?: return false
                val arguments = splitTopLevel(type.substring(genericStart + 1, type.length - 1), ',')
                return arguments.size == arity && arguments.all { isStableType(it, packageName) }
            }

            val declaration = resolveDeclaration(type, packageName) ?: return false
            return isStable(declaration)
        }

        private fun resolveDeclaration(typeName: String, packageName: String): Declaration? {
            val cleaned = typeName.trim().substringBefore('<')
            declarations[cleaned]?.let { return it }
            val simpleName = cleaned.substringAfterLast('.')
            return declarations["$packageName.$simpleName"]
        }
    }
}
