package com.ioc.gradle

private val TOKEN = Regex("`[^`\\n]+`|[\\p{L}\\p{N}_]+|->|::|\\S")
private val DECLARING = setOf("class", "interface", "object", "typealias")
private val ENDING = DECLARING + listOf("fun", "val", "var", "import")
private val OPENING = setOf("(", "[", "{")
private val CLOSING = setOf(")", "]", "}")
private val VIEW_MODEL_NAMES = setOf("ViewModel", "AndroidViewModel")
private val DATA_MODIFIERS = setOf("data", "enum", "value")
private val DATA_NAMES = DATA_TYPES.map { it.substringAfterLast('.') }.toSet() + "->"

internal class Declaration(
    val name: String,
    val data: Boolean,
    val header: List<String>,
    val supertypes: List<String>,
    val parameters: List<String>
)

internal class ScannedSource(val content: String) {
    private val tokens = TOKEN.findAll(withoutLiterals(content)).map { it.value.removeSurrounding("`") }.toList()
    val words = tokens.toSet()
    val declarations = tokens.indices.filter { declares(it) }.map { declaration(it) }
    val aliases = tokens.indices.filter { tokens[it] == "as" && it > 0 && it + 1 < tokens.size }
        .map { tokens[it + 1] to tokens[it - 1] }
    val shadows = tokens.indices.filter { tokens[it] == "fun" }
        .map { functionName(it) }
        .any { it.startsWith("inject") || it.startsWith("empty") }

    private fun functionName(start: Int): String {
        val parameters = (start + 1 until tokens.size).firstOrNull { tokens[it] == "(" } ?: return ""
        return tokens[parameters - 1]
    }

    private fun declares(index: Int): Boolean {
        return tokens[index] in DECLARING && tokens.getOrNull(index - 1) != "::"
    }

    private fun modified(start: Int): Boolean {
        return (start - 1 downTo 0).asSequence()
            .takeWhile { tokens[it] != "}" && (tokens[it] !in ENDING || tokens.getOrNull(it - 1) == "::") }
            .any { tokens[it] in DATA_MODIFIERS }
    }

    private fun declaration(start: Int): Declaration {
        var depth = 0
        var end = start + 1
        var supertypes: Int? = null
        var delegated = false
        while (end < tokens.size) {
            val token = tokens[end]
            val body = token == "{" && !delegated
            if (depth == 0 && (body || end > start + 1 && token in ENDING && tokens[end - 1] != "by")) {
                break
            }
            delegated = delegated || depth == 0 && token == "by"
            if (token in OPENING) {
                depth++
            } else if (token in CLOSING && --depth < 0) {
                break
            } else if (depth == 0 && supertypes == null && (token == ":" || token == "=")) {
                supertypes = end
            }
            end++
        }
        val header = tokens.subList(start + 1, end)
        return Declaration(
            header.firstOrNull().orEmpty(),
            tokens[start] == "typealias" || modified(start),
            header.drop(1),
            tokens.subList(supertypes ?: end, end),
            tokens.subList(start + 1, supertypes ?: end)
        )
    }
}

internal fun selectSources(own: List<ScannedSource>, visible: List<ScannedSource>): Set<ScannedSource> {
    val all = own + visible
    val declarations = all.flatMap { source -> source.declarations.map { it to source } }.toMap()
    val aliases = all.flatMap { it.aliases }
    val viewModels = spread(VIEW_MODEL_NAMES, declarations.keys, aliases)
    val declaredData = declarations.keys.filter { it.data }.map { it.name }.toSet()
    val data = DATA_NAMES + declaredData
    val dataNames = data + aliases.filter { it.second in data }.map { it.first }
    val candidates = own.filter { source ->
        return@filter source.declarations.any { declaration ->
            return@any declaration.name in viewModels && "(" in declaration.parameters &&
                declaration.parameters.any { it in dataNames }
        }
    }
    if (candidates.isEmpty()) {
        return emptySet()
    }
    val providers = all.filter { "Dependency" in it.words && it.words.any(declaredData::contains) }
    val needed = all.filter { it.shadows || "Qualifier" in it.words }
    val byName = declarations.keys.groupBy { it.name }
    val targets = aliases.groupBy({ it.first }, { it.second })
    val followed = candidates.flatMap { it.declarations }.toMutableSet()
    val queue = ArrayDeque(followed)
    fun follow(words: Iterable<String>) {
        for (word in words) {
            for (name in listOf(word) + targets[word].orEmpty()) {
                byName[name].orEmpty().filter { followed.add(it) }.forEach { queue.add(it) }
            }
        }
    }
    providers.forEach { follow(it.words.filter(declaredData::contains)) }
    while (queue.isNotEmpty()) {
        val declaration = queue.removeFirst()
        val whole = declaration.data || declaration.name in viewModels
        follow(if (whole) declaration.header else declaration.supertypes)
    }
    return (candidates + providers + needed + followed.map { declarations.getValue(it) }).toSet()
}

private fun spread(
    names: Set<String>,
    declarations: Set<Declaration>,
    aliases: List<Pair<String, String>>
): Set<String> {
    val found = names + declarations.filter { declaration -> declaration.supertypes.any { it in names } }
        .map { it.name } + aliases.filter { it.second in names }.map { it.first }
    return if (found.size == names.size) names else spread(found, declarations, aliases)
}
