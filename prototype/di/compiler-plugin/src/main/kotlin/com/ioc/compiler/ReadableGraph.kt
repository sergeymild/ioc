package com.ioc.compiler

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.renderer.render
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.FqName

internal class ReadableGraph(
    private val nodes: Collection<Node>,
    private val binding: ScreenBinding,
    private val resolved: Map<Key, Pair<IrClass, Node>>,
    private val broken: Map<Key, Pair<IrClass, String>>,
    private val requesters: Map<Key, List<Request>>,
    private val name: (String) -> String
) {
    private val taken = nodes.map { it.source }
        .filter { it.provided && it.packageName.isRoot }
        .map { it.named.shortName }
        .toMutableSet()
    private val functions = nodes.associateWith { unique(identifier(name(it.source.named.fullName))) }
    private val throwing = broken.mapValues { (key, failure) ->
        return@mapValues unique(identifier("${name(failure.first.fullName)} ${prefix(key.qualifier)}"))
    }

    fun text(): String {
        val failures = broken.map { (key, failure) ->
            val (type, message) = failure
            val function = throwing.getValue(key)
            val error = literal(message).replace("$", "\\$")
            return@map "${comment(setOf(key))}fun $function(): ${name(type.fullName)} = error($error)"
        }
        return (failures + nodes.map { declaration(it) }).joinToString("\n\n", postfix = "\n")
    }

    fun screens(screens: List<AppScreen>): String {
        if (screens.isEmpty()) {
            return ""
        }
        val listed = screens.joinToString("\n") {
            val type = name(it.route.fullName)
            val argument = if (it.parameter == null) "" else "${it.parameter.name} = it"
            val call = "${checkNotNull(it.function.fqNameWhenAvailable).asString()}($argument)"
            return@joinToString "    AppScreen($type::class, $type.serializer()) { $call },"
        }
        return "\nfun screens(): List<AppScreen> = listOf(\n$listed\n)\n"
    }

    private fun declaration(node: Node): String {
        val keys = resolved.filterValues { it.second == node }
        val produced = node.source.type
        val type = keys.values.map { it.first }.distinctBy { it.id }.singleOrNull() ?: produced
        val typeName = name(type.fullName)
        val function = functions.getValue(node)
        val defaults = node.parameters.filter { it.default }.joinToString { it.member }
        val comment = comment(keys.keys) + if (defaults.isEmpty()) "" else "// default: $defaults\n"
        if (node.source.named.declaration.hasAnnotation(SINGLETON)) {
            return "$comment// singleton\nval $function: $typeName by lazy { ${construction(node)} }"
        }
        val screen = if (node in binding) "screen: Context" else ""
        if (isViewModel(produced)) {
            val parameters = node.parameters.filter { it.handle || it.screen || it.passed }.joinToString {
                if (it.passed) {
                    return@joinToString "${given(it)}: ${it.type.render()}"
                }
                val type = checkNotNull(it.target)
                val shown = if (isRoute(type)) name(type.fullName) else type.shortName
                return@joinToString "${given(it)}: $shown"
            }
            return "$comment// ViewModel\nfun $function($parameters): $typeName = ${construction(node)}"
        }
        return "${comment}fun $function($screen): $typeName = ${construction(node)}"
    }

    private fun comment(keys: Set<Key>): String {
        val names = keys.flatMap { requesters.getValue(it) }
            .map { "${name(it.owner.fullName)}.${it.member}" }
            .distinct()
            .sorted()
            .joinToString()
        return "// $names\n"
    }

    private fun construction(node: Node): String {
        val source = node.source
        if (node.fromScreen) {
            val type = if (source.qualifier == null) ", ${name(source.type.fullName)}::class" else ""
            return "${source.named.fullName}(screen$type)"
        }
        val arguments = node.parameters.filterNot { it.default }.joinToString {
            val value = if (it.handle || it.screen || it.passed) given(it) else reference(it)
            return@joinToString "${Name.identifier(it.member).render()} = $value"
        }
        val real = FqName(source.named.fullName).render()
        val construction = when {
            source.named.declaration is IrProperty -> real
            source.provided -> "$real($arguments)"
            else -> "${name(source.named.fullName)}($arguments)"
        }
        val fields = node.fields.filterNot { field -> resolved[field.key]?.second?.let { it in binding } == true }
        if (fields.isEmpty()) {
            return construction
        }
        val assignments = fields.joinToString("; ") {
            return@joinToString "it.${it.member} = ${reference(it)}"
        }
        return "$construction.also { $assignments }"
    }

    private fun given(request: Request): String {
        if (request.passed) {
            return request.member
        }
        return checkNotNull(request.target).shortName.replaceFirstChar(Char::lowercase)
    }

    private fun reference(request: Request): String {
        val value = value(request.key)
        return if (request.lazy) "lazy { $value }" else value
    }

    private fun value(key: Key): String {
        throwing[key]?.let { return "$it()" }
        val node = resolved.getValue(key).second
        val function = functions.getValue(node)
        if (node.source.named.declaration.hasAnnotation(SINGLETON)) {
            return function
        }
        return if (node in binding) "$function(screen)" else "$function()"
    }

    private fun identifier(text: String): String {
        return text.split(Regex("[^\\p{L}\\p{N}_]+"))
            .joinToString("") { it.replaceFirstChar(Char::uppercase) }
            .replaceFirstChar(Char::lowercase)
    }

    private fun unique(base: String): String {
        return generateSequence(1) { it + 1 }
            .map { if (it == 1) base else "$base$it" }
            .first { taken.add(it) }
    }
}
