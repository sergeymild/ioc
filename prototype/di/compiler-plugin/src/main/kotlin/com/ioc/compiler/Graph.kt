package com.ioc.compiler

import java.io.File
import org.jetbrains.kotlin.backend.common.extensions.DeclarationFinder
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.DescriptorVisibility
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrAnnotationContainer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.getAllSuperclasses
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.platform.konan.isNative
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrTypeAlias
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.getPackageFragment

private class Entry(
    val type: IrClass,
    val fields: List<Field>
)

private const val CREATED = "is created by Android"

private class Found(val type: IrClass, val fake: Boolean)

private class Skipped(val type: IrClass, val reason: String, val fake: Boolean)

private class Field(
    val name: String,
    val type: IrClass,
    val qualifier: String?,
    val lazy: Boolean
)

internal class Request(
    val owner: Named,
    val member: String,
    val type: IrType,
    val qualifier: String?,
    val parameter: Boolean = false,
    val lazy: Boolean = isLazy(type),
    val route: IrClass? = null,
    val values: List<String> = emptyList(),
    val position: Int? = null,
    val model: IrClass? = null,
    val data: Boolean = false,
    val withoutScreen: Boolean = false
) {
    val target = requestedClass(type)

    val passed: Boolean
        get() = position != null

    var default = false

    val handle: Boolean
        get() = ofViewModel && target?.kotlinFqName == SAVED_STATE_HANDLE

    val screen: Boolean
        get() = ofViewModel && target != null && (target.kotlinFqName == NAVIGATOR || isRoute(target))

    private val ofViewModel: Boolean
        get() = parameter && !passed && !lazy && qualifier == null &&
            (owner.declaration as? IrClass)?.let(::isViewModel) == true

    val name: String
        get() = "${owner.shortName}.$member"

    val key: Key
        get() = Key(checkNotNull(target).id, qualifier, values)
}

internal class Failure(
    private val reason: String,
    private val hint: String,
    private val path: List<String>
) {
    val message: String
        get() {
            val requestedBy = if (path.isEmpty()) "" else " Requested by ${path.joinToString(" -> ")}."
            return reason + requestedBy + hint
        }

    fun below(name: String): Failure {
        return Failure(reason, hint, listOf(name) + path)
    }
}

internal class Node(
    val source: Source,
    val parameters: List<Request>,
    val fields: List<Request>,
    val fromScreen: Boolean = false
)

private val CREATED_BY_ANDROID = listOf(
    "android.content.Context",
    "android.content.BroadcastReceiver",
    "android.content.ContentProvider",
    "android.view.View",
    "androidx.fragment.app.Fragment"
).map(::FqName)

private val COMPONENTS = listOf(
    "android.app.Application",
    "android.app.Activity",
    "android.app.Service",
    "android.content.BroadcastReceiver",
    "android.content.ContentProvider"
).map(::FqName)

@OptIn(UnsafeDuringIrConstructionAPI::class)
class Graph(
    private val moduleFragment: IrModuleFragment,
    private val context: IrPluginContext,
    private val test: Boolean,
    private val error: (String) -> Unit,
    private val discovery: Discovery
) {
    private val nodes = mutableMapOf<Pair<Any, List<String>>, Node>()
    private val resolved = mutableMapOf<Key, Pair<IrClass, Node>>()
    private val broken = mutableMapOf<Key, Pair<IrClass, Failure>>()
    private val requesters = mutableMapOf<Key, MutableList<Request>>()
    private val lazies = mutableSetOf<Key>()
    private val deferred = ArrayDeque<Pair<Request, List<String>>>()
    private val queued = mutableSetOf<Pair<Any, List<String>>>()
    private var errors = false
    private val searched = mutableSetOf<ClassId>()
    private val implementations = mutableMapOf<Key, List<Source>>()
    private val skipped = mutableMapOf<Key, MutableList<Skipped>>()
    private val android = mutableSetOf<Source>()
    private var fields = emptyMap<ClassId, List<Field>>()
    private lateinit var finder: DeclarationFinder
    private val hierarchy by lazy { discovery.hierarchy(moduleFragment, ::supertypes) }

    fun generate(report: String) {
        val file = moduleFragment.files.firstOrNull { graphClass(it) != null } ?: return
        finder = context.finderForSource(file)
        val symbols = finder.findFunctions(ENTRY)
        val entries = entries(symbols)
        fields = entries.associate { it.type.id to it.fields }
        val providers = providers(symbols)
        implementations.putAll(providers.groupBy { Key(it.type.id, it.qualifier) })
        addAndroidSources()
        val fieldRequests = entries.flatMap { entry ->
            return@flatMap entry.fields.map {
                return@map request(entry.type, it)
            }
        }
        val screens = screens(symbols, entries.map { it.type })
        val sites = (fieldRequests + calls(symbols)).sortedBy { it.name }
        sites.forEach { resolve(it, emptyList(), emptyList()) }
        while (deferred.isNotEmpty()) {
            val (request, chain) = deferred.removeFirst()
            resolve(request, chain, emptyList())
        }
        if (test && context.callsGraph) {
            rejectHiddenFiles()
        }
        val fragmentActivity = finder.findClass(FRAGMENT_ACTIVITY)?.owner
        val binding = ScreenBinding(nodes.values, resolved, fragmentActivity, test, ::reject)
        binding.check(sites)
        if (errors) {
            return
        }
        val failures = broken.mapValues { it.value.first to it.value.second.message }
        val graph = checkNotNull(graphClass(file))
        val writer = GraphWriter(context, file, graph, binding, resolved, failures, lazies, test)
        writer.write(nodes.values, screens)
        val injected = (sites + nodes.values.flatMap { it.fields }).distinctBy { Triple(it.owner, it.member, it.target) }
        val requests = injected + nodes.values.flatMap { it.parameters }
        val types = resolved.values.map { it.first } + broken.values.map { it.first }
        val name = names(
            requests.map { it.owner } + nodes.values.map { it.source.named } +
                (types + screens.map { it.route }).map { named(it) }
        )
        val injections = requests.count { !it.default && !it.passed && it.key !in broken }
        val listed = screens.map {
            val function = titled(it.function.name.asString(), it.function)
            return@map "screen ${name(it.route.fullName)} -> $function (${it.function.getPackageFragment().packageFqName})"
        }
        File(report).writeText((report(providers, requests, name) + listed).sorted().joinToString("\n"))
        val counted = if (screens.isEmpty()) "" else ", ${screens.size} screens"
        File(report).resolveSibling("summary.txt").writeText("$injections injections, ${nodes.size} objects$counted")
        val readable = ReadableGraph(
            nodes.values,
            binding,
            resolved,
            failures,
            requesters,
            name
        )
        File(report).resolveSibling("Graph.kt").writeText(readable.text() + readable.screens(screens))
    }

    private fun isGivenByPlace(type: IrClass, qualifier: String?): Boolean {
        if (qualifier == SCREEN_CONTEXT.asString()) {
            return type.id == CONTEXT
        }
        val root = type.id.packageFqName.asString().substringBefore('.')
        return qualifier == null && (root == "android" || root == "androidx") && isSubclass(type, ACTIVITY)
    }

    private fun screenNode(type: IrClass, qualifier: String?): Node {
        return nodes.getOrPut(type to emptyList()) {
            val id = if (qualifier == null) GIVE_SCREEN_ACTIVITY else GIVE_SCREEN_CONTEXT
            val function = finder.findFunctions(id).single().owner
            val named = Named(function, function.name.asString(), id.asSingleFqName().asString())
            val source = Source(function, type, named, id.packageName, qualifier, false)
            return@getOrPut Node(source, emptyList(), emptyList(), fromScreen = true)
        }
    }

    private fun addAndroidSources() {
        for ((id, function) in ANDROID_TYPES) {
            val type = finder.findClass(id)?.owner ?: continue
            val source = provider(function.asSingleFqName(), finder.findFunctions(function).single().owner)
            android.add(source)
            implementations.putIfAbsent(Key(type.id, null), listOf(source))
        }
    }

    private fun screens(symbols: Collection<IrSimpleFunctionSymbol>, types: List<IrClass>): List<AppScreen> {
        val declared = indexed(symbols)
            .filterIsInstance<IrSimpleFunction>()
            .filter { it.hasAnnotation(SCREEN) }
            .mapNotNull { function ->
                val route = screenRouteClass(function) ?: return@mapNotNull null
                return@mapNotNull AppScreen(function, route, routeParameter(function, route), isTestCode(function))
            }
        val screens = declared.groupBy { it.route.id }
            .map { (_, found) ->
                val candidates = found.filter { it.fake }.ifEmpty { found }
                if (candidates.size > 1) {
                    val listed = candidates.map { it.title }.sorted().joinToString()
                    reject("Several screens for the route ${found.first().route.fullName}: $listed.")
                }
                return@map candidates.first()
            }
            .sortedBy { it.route.id.asString() }
        screens.filter { serializerFunction(it.route) == null }
            .forEach { reject(noSerializer(it.route.fullName)) }
        if (!test) {
            val opened = screens.map { it.route.id }.toSet()
            types.filter { isScreenRoute(it) && it.id !in opened }
                .forEach { reject("No screen for the route ${it.fullName}. Add a @Screen function for it.") }
        }
        return screens
    }

    private fun rejectHiddenFiles() {
        val own = moduleFragment.files
            .filter { file -> file.declarations.any { it is IrSimpleFunction || it is IrProperty || it is IrTypeAlias } }
            .associateBy { fileClass(it) }
        nodes.values.map { it.source }
            .filter { it.provided && it.function.parent !is IrFile }
            .groupBy { fileClass(it.function) }
            .forEach { (name, sources) ->
                val file = own[name] ?: return@forEach
                val hidden = sources.map { it.title }.sorted().joinToString()
                val fix = if (file.hasAnnotation(JVM_NAME)) "Change its @file:JvmName." else "Rename the test file."
                reject(
                    "The test file ${File(file.fileEntry.name).name} hides the file of $hidden, " +
                        "both are the class $name. $fix"
                )
            }
    }

    private fun names(items: List<Named>): (String) -> String {
        val distinct = items.distinctBy { it.fullName }
        val ambiguous = distinct.groupBy { it.shortName }.filterValues { it.size > 1 }.keys
        val shortened = distinct.filterNot { it.shortName in ambiguous }.associate { it.fullName to it.shortName }
        return { shortened[it] ?: it }
    }

    private fun request(owner: IrClass, field: Field): Request {
        return Request(named(owner), field.name, field.type.defaultType, field.qualifier, lazy = field.lazy)
    }

    private fun graphClass(file: IrFile): IrClass? {
        if (file.packageFqName != GRAPH.packageFqName) {
            return null
        }
        return file.declarations.filterIsInstance<IrClass>().find { it.name == GRAPH.shortClassName }
    }

    private fun entries(symbols: Collection<IrSimpleFunctionSymbol>): List<Entry> {
        return symbols.mapNotNull { symbol ->
            val annotation = symbol.owner.getAnnotation(INDEX_ENTRY.asSingleFqName()) ?: return@mapNotNull null
            val arguments = annotation.arguments
            val fieldTypes = texts(arguments[2])
            val fieldQualifiers = texts(arguments[3])
            val lazyFields = texts(arguments[4])
            val fields = texts(arguments[1]).mapIndexed { index, name ->
                return@mapIndexed Field(
                    name,
                    findClass(fieldTypes[index]),
                    fieldQualifiers[index].ifEmpty { null },
                    name in lazyFields
                )
            }
            return@mapNotNull Entry(findClass(text(arguments[0])), fields)
        }.sortedBy { it.type.id.asString() }
    }

    private fun calls(symbols: Collection<IrSimpleFunctionSymbol>): List<Request> {
        return symbols.flatMap { symbol ->
            val annotation = symbol.owner.getAnnotation(INDEX_CALLS.asSingleFqName()) ?: return@flatMap emptyList()
            val (owners, members, types, qualifiers, lazy) = (1..5).map { texts(annotation.arguments[it]) }
            val routes = texts(annotation.arguments[6])
            val values = texts(annotation.arguments[7])
            val withoutScreen = annotation.arguments[8]?.let(::texts) ?: owners.map { "withoutScreen" }
            val packageName = FqName(text(annotation.arguments[0]))
            return@flatMap owners.mapIndexed { index, owner ->
                val full = packageName.child(Name.identifier(owner)).asString()
                return@mapIndexed Request(
                    Named(symbol.owner, owner, full),
                    members[index],
                    findClass(types[index]).defaultType,
                    qualifiers[index].ifEmpty { null },
                    lazy = lazy[index].isNotEmpty(),
                    route = routes[index].ifEmpty { null }?.let { findClass(it) },
                    values = values[index].split(',').filter { it.isNotEmpty() },
                    withoutScreen = withoutScreen[index].isNotEmpty()
                )
            }
        }
    }

    private fun providers(symbols: Collection<IrSimpleFunctionSymbol>): List<Source> {
        return indexed(symbols)
            .filter { it.hasAnnotation(DEPENDENCY) }
            .map { provider(checkNotNull(it.fqNameWhenAvailable), it) }
    }

    private fun indexed(symbols: Collection<IrSimpleFunctionSymbol>): List<IrDeclarationWithName> {
        val names = symbols.mapNotNull { symbol ->
            val annotation = symbol.owner.getAnnotation(INDEX_PROVIDER.asSingleFqName())
            return@mapNotNull annotation?.let { text(it.arguments[0]) }
        }
        return names.distinct().sorted().flatMap { name ->
            val full = FqName(name)
            val id = CallableId(full.parent(), full.shortName())
            val declarations: List<IrDeclarationWithName> =
                finder.findFunctions(id).map { it.owner } + finder.findProperties(id).map { it.owner }
            return@flatMap declarations.sortedBy { it.render() }
        }
    }

    private fun provider(name: FqName, declaration: IrDeclarationWithName): Source {
        val function = providerFunction(declaration)
        return Source(
            function,
            checkNotNull(plainClass(function.returnType)),
            Named(declaration, name.shortName().asString(), name.asString()),
            name.parent(),
            providerQualifiers(declaration).firstOrNull(),
            isTestCode(declaration)
        )
    }

    private fun isTestCode(declaration: IrDeclarationWithName): Boolean {
        if (!test) {
            return false
        }
        if (declaration is IrClass) {
            return hierarchy.isTest(declaration.id)
        }
        return declaration.parent is IrFile || declaration.hasAnnotation(TEST_CODE.asSingleFqName())
    }

    private fun findClass(id: String): IrClass {
        val symbol = finder.findClass(ClassId.fromString(id))
        return checkNotNull(symbol) { "Class $id is not on the classpath of the graph module" }.owner
    }

    private fun text(expression: IrElement?): String {
        return (expression as IrConst).value as String
    }

    private fun texts(expression: IrElement?): List<String> {
        return (expression as IrVararg).elements.map { text(it) }
    }

    private fun resolve(
        request: Request,
        chain: List<String>,
        path: List<Source>
    ): Failure? {
        val names = chain + request.name
        val wanted = prefix(request.qualifier)
        val type = request.target
        if (type == null) {
            val rendered = request.type.render()
            if (request.lazy) {
                return fail(null, unsupportedLazy(rendered), names, fatal = true)
            }
            return fail(null, "Cannot build $wanted$rendered.", names, passHint(request))
        }
        if (type.kotlinFqName == SAVED_STATE_HANDLE && request.lazy) {
            val reason = "Lazy<T> does not support SavedStateHandle."
            return fail(null, reason, names, " Take it in a ViewModel constructor.", true)
        }
        if (type.kotlinFqName == SAVED_STATE_HANDLE && request.qualifier == null) {
            val reason = "SavedStateHandle is only available in a ViewModel constructor."
            return fail(null, reason, names, fatal = true)
        }
        if (request.lazy && isViewModel(type)) {
            return failLazyViewModel(type, names)
        }
        if (isRoute(type)) {
            val reason = "The route ${type.fullName} is only available in a ViewModel constructor of its screen."
            return fail(null, reason, names, fatal = true)
        }
        if (type.kotlinFqName == NAVIGATOR && request.lazy) {
            val reason = "Lazy<T> does not support Navigator."
            return fail(null, reason, names, " Take it without Lazy.", true)
        }
        if (type.kotlinFqName == NAVIGATOR) {
            val reason = "Navigator is only available in a composable and in a ViewModel constructor."
            return fail(null, reason, names, fatal = true)
        }
        val key = request.key
        val declared = key.copy(values = emptyList())
        requesters.getOrPut(key) { mutableListOf() }.add(request)
        val screenContext = request.qualifier == SCREEN_CONTEXT.asString()
        if (screenContext && type.id != CONTEXT) {
            val reason = "@ScreenContext needs the type ${CONTEXT.asFqNameString()}, not ${type.fullName}."
            return fail(null, reason, names, fatal = true)
        }
        if (isGivenByPlace(type, request.qualifier) && declared !in implementations) {
            if (request.lazy) {
                lazies.add(key)
            }
            resolved[key] = type to screenNode(type, request.qualifier)
            return null
        }
        discover(type)
        val kind = dataKind(type)
        if (request.data && kind != null && request.qualifier == null && declared !in implementations) {
            val reason = "${request.name} is the $kind ${type.fullName}, the generated function cannot take it."
            val hint = " It takes an enum, data or value class only from Kotlin sources of the project's modules " +
                "with the com.ioc.di plugin. Declare it there, or return it from a @Dependency function or property."
            return fail(null, reason, names, hint)
        }
        if (request.lazy) {
            val complete = isConcrete(type) || type.kind == ClassKind.ENUM_CLASS
            if (isPlatform(type) && complete && request.qualifier == null && declared !in implementations) {
                return fail(null, unsupportedLazy("kotlin.Lazy<${type.fullName}>"), names, fatal = true)
            }
            lazies.add(key)
        }
        broken[key]?.let { return it.second }
        val rejected = skipped[declared].orEmpty()
        val ignored = ignoredFake(type, declared)
        if (ignored != null) {
            val reason = "${ignored.type.fullName} ${ignored.reason}, " +
                "it is not taken as an implementation of $wanted${type.fullName}."
            return fail(key to type, reason, names, provide(type, wanted, ignored), true)
        }
        val only = onlyClass(type, declared)
        if (only != null) {
            return resolveAs(only, request, type, chain, path)
        }
        val candidates = candidates(declared)
        if (candidates.size > 1) {
            val listed = listed(candidates)
            val another = if (request.qualifier == null) "a" else "another"
            val fakes = candidates.all { it.fake && !it.provided }
            val advice = if (fakes) {
                " These classes of the test sources compete to be the fake. " +
                    "Make the helpers private or anonymous, or give all but one $another qualifier."
            } else {
                " Give all but one $another qualifier."
            }
            return fail(
                key to type,
                "Several implementations of $wanted${type.fullName}: $listed.",
                names,
                advice,
                candidates.first().fake
            )
        }
        val abstract = type.kind != ClassKind.OBJECT && !isConcrete(type)
        if (candidates.isEmpty() && (abstract || request.qualifier != null || classQualifiers(type).isNotEmpty())) {
            val others = implementations.filterKeys { it.type == type.id && it != declared }
            val shown = others.keys.map { it.qualifier } + request.qualifier
            val named = prefix(request.qualifier, shown)
            val listed = others
                .flatMap { (other, sources) -> (sources - android).map { prefix(other.qualifier, shown) + it.title } }
                .sorted()
            val closest = rejected.minByOrNull { !isAccessible(it.type) }
            val hint = when {
                listed.isNotEmpty() -> " Implementations with other qualifiers: ${listed.joinToString()}."
                closest != null -> " ${closest.type.fullName} ${closest.reason}." + provide(type, wanted, closest)
                type.id in ANDROID_TYPES || isPlatform(type) && type.modality == Modality.FINAL ->
                    " Add a @Dependency ${named}function or property that returns it."
                else -> " Add a ${named}class that implements it in a module with the com.ioc.di plugin."
            }
            val value = type.kind == ClassKind.ENUM_CLASS || type.modality == Modality.SEALED || isPlatform(type)
            val passed = if (value) passHint(request, hint) else ""
            return fail(key to type, "No implementation of $named${type.fullName}.", names, hint + passed)
        }
        val produced = candidates.singleOrNull()?.type ?: type
        if (isViewModel(produced)) {
            val model = produced.fullName
            if (request.lazy) {
                return failLazyViewModel(produced, names)
            }
            if (!isViewModel(type)) {
                val reason = "${type.fullName} is implemented by the ViewModel $model."
                return fail(null, reason, names, " Inject the ViewModel by its class.", true)
            }
            if (request.parameter) {
                val reason = "A ViewModel cannot be a constructor parameter: $model."
                val hint = " Inject it into a field of a ViewModelStoreOwner or a View."
                return fail(null, reason, names, hint, true)
            }
            val owner = request.owner.declaration as? IrClass
            if (path.isNotEmpty() && (owner == null || !isSubclass(owner, VIEW_MODEL_STORE_OWNER))) {
                val reason = "A ViewModel needs a ViewModelStoreOwner: $model."
                return fail(null, reason, names, fatal = true)
            }
        }
        val source = candidates.singleOrNull() ?: implementation(type) ?: run {
            val hint = createdHint(type, wanted)
            val reason = "Cannot build $wanted${type.fullName}${cause(type)}."
            return fail(key to type, reason, names, hint + passHint(request, hint))
        }
        val cycle = path.indexOfFirst { it.function == source.function }
        if (cycle >= 0) {
            val loop = (path.drop(cycle) + source).joinToString(" -> ") { it.title }
            val hint = " Use Lazy<...> on one of these dependencies to break the cycle."
            return fail(key to type, "Dependency cycle: $loop.", names, hint)
        }
        if (request.values.isNotEmpty() && source.type != type && !takesSameValues(type, source, request.values)) {
            val reason = "${source.type.fullName} replaces ${type.fullName} " +
                "and does not take the values of ${generatedName(type.id)}()."
            val hint = " Give it the same parameters: ${request.values.joinToString()}."
            return fail(key to type, reason, names, hint, true)
        }
        val unknown = request.values - type.primaryConstructor?.parameters.orEmpty().map { it.name.asString() }.toSet()
        if (unknown.isNotEmpty()) {
            val reason = "${generatedName(type.id)}() passes ${unknown.joinToString()}, " +
                "but ${type.fullName} has no constructor parameter with this name."
            return fail(key to type, reason, names, " Build the project again.", true)
        }
        checkTypes(key, type, request.values, names)?.let { return it }
        for (parameter in taken(request.values, source.function.parameters)) {
            checkPassed(key, type, source, parameter, names)?.let { return it }
        }
        val built = source.function to request.values
        if (built !in nodes) {
            val called = request.owner.declaration !is IrClass
            val regular = source.function.parameters.filter { it.kind == IrParameterKind.Regular }
            val taken = taken(request.values, regular)
            val parameters = regular
                .map { parameter ->
                    val found = stored(parameter) ?: qualifiers(parameter)
                    val member = parameter.name.asString()
                    val qualifier = qualifier("${source.named.shortName}.$member", ::reject, found)
                    val position = taken.indexOf(parameter).takeIf { it >= 0 }
                    val passed = position != null
                    val model = source.type.takeIf { called && !passed && isViewModel(it) }
                    val dependency = Request(
                        source.named,
                        member,
                        parameter.type,
                        qualifier,
                        true,
                        position = position,
                        model = model,
                        data = request.values.isNotEmpty() && !passed
                    )
                    dependency.default = !passed && parameter.defaultValue != null &&
                        isMissing(dependency, isViewModel(source.type))
                    return@map dependency
                }
            val injected = (listOf(source.type) + source.type.getAllSuperclasses())
                .flatMap { fields[it.id].orEmpty() }
                .map { request(source.type, it) }
            val graphed = parameters.filterNot { it.handle || it.screen || it.default || it.passed }
            val (later, now) = (graphed + injected).partition { it.lazy }
            if (queued.add(built)) {
                later.forEach { deferred.add(it to names) }
            }
            val failures = now.mapNotNull {
                return@mapNotNull resolve(it, names, path + source)?.below(it.name)
            }
            if (failures.isNotEmpty()) {
                broken[key] = type to failures.first()
                return failures.first()
            }
            val constructed = injected.filterNot { field -> field.target?.let(::isViewModel) == true }
            nodes[built] = Node(source, parameters, constructed)
        }
        val node = nodes.getValue(built)
        val handle = node.parameters.find { it.handle }
        val view = (request.owner.declaration as? IrClass)?.let(::isViewWithoutStore) == true
        if (handle != null && view) {
            val reason = "SavedStateHandle is not available in the ViewModel of a View: ${produced.fullName}."
            val hint = " Pass the data from the View or move the ViewModel to an activity or a fragment."
            return fail(null, reason, names + handle.name, hint, true)
        }
        for (opened in node.parameters.filter { it.screen }) {
            checkScreenViewModel(request, produced, opened, names)?.let { return it }
        }
        resolved[key] = type to node
        return null
    }

    private fun candidates(key: Key): List<Source> {
        val found = implementations[key].orEmpty()
        return found.filter { it.fake }.ifEmpty { found }
    }

    private fun onlyClass(type: IrClass, key: Key): IrClass? {
        val candidates = candidates(key)
        if (candidates.isEmpty()) {
            return skipped[key].orEmpty().map { it.type }.singleOrNull { isProvided(it, key.qualifier) }
        }
        val only = candidates.singleOrNull()?.takeIf { !it.provided }?.type
        return only?.takeIf { it != type && isProvided(it, key.qualifier) }
    }

    private fun isProvided(type: IrClass, qualifier: String?): Boolean {
        return implementations[Key(type.id, qualifier)].orEmpty().any { it.provided }
    }

    private fun resolveAs(
        only: IrClass,
        request: Request,
        type: IrClass,
        chain: List<String>,
        path: List<Source>
    ): Failure? {
        val same = Request(
            request.owner,
            request.member,
            only.defaultType,
            request.qualifier,
            request.parameter,
            model = request.model
        )
        val failure = resolve(same, chain, path)
        if (failure != null) {
            broken[request.key] = type to failure
            return failure
        }
        resolved[request.key] = type to resolved.getValue(same.key).second
        return null
    }

    private fun isMissing(request: Request, model: Boolean): Boolean {
        val type = request.target ?: return true
        if (isGivenByScreen(type) || isGivenByPlace(type, request.qualifier)) {
            return false
        }
        discover(type)
        val key = request.key
        if (key in implementations || ignoredFake(type, key) != null || onlyClass(type, key) != null) {
            return false
        }
        if (model && request.qualifier == null && dataKind(type) != null) {
            return true
        }
        return request.qualifier != null || classQualifiers(type).isNotEmpty() || implementation(type) == null
    }

    private fun checkTypes(key: Key, type: IrClass, values: List<String>, names: List<String>): Failure? {
        val declared = generated(type).flatMap { it.parameters }
        for (parameter in taken(values, type.primaryConstructor?.parameters.orEmpty())) {
            val other = declared.find { it.name == parameter.name && it.type != parameter.type } ?: continue
            val name = parameter.name.asString()
            val reason = "${generatedName(type.id)}() takes ${other.type.render()} for $name, " +
                "but ${type.fullName} takes ${parameter.type.render()}."
            return fail(key to type, reason, names, " Write the type with its full name in the constructor.", true)
        }
        return null
    }

    private fun checkPassed(
        key: Key,
        type: IrClass,
        source: Source,
        parameter: IrValueParameter,
        names: List<String>
    ): Failure? {
        val place = "${source.named.shortName}.${parameter.name.asString()}"
        val qualifier = (stored(parameter) ?: qualifiers(parameter)).firstOrNull()
        if (qualifier != null) {
            val reason = "$place has the qualifier ${label(qualifier)}, the generated function cannot pass it."
            val hint = " Declare the qualifier in a Kotlin file of a module of the project that has " +
                "the com.ioc.di plugin, so that the function leaves the parameter to the graph."
            return fail(key to type, reason, names, hint, true)
        }
        val given = plainClass(parameter.type) ?: return null
        val provider = implementations[Key(checkNotNull(given.classId), null)].orEmpty()
            .find { it.provided } ?: return null
        val reason = "$place is passed by ${generatedName(type.id)}(), " +
            "but ${provider.named.fullName} returns ${given.fullName} too."
        val hint = " Write the return type of the @Dependency in a module that the module of " +
            "${source.type.fullName} depends on, or give it a qualifier."
        return fail(key to type, reason, names, hint, true)
    }

    private fun dataKind(type: IrClass): String? {
        return when {
            type.hasAnnotation(SINGLETON) || classQualifiers(type).isNotEmpty() -> null
            type.kind == ClassKind.ENUM_CLASS -> "enum"
            type.kind != ClassKind.CLASS -> null
            type.isData -> "data class"
            type.isValue -> "value class"
            else -> null
        }
    }

    private fun isGivenByScreen(type: IrClass): Boolean {
        return type.kotlinFqName == SAVED_STATE_HANDLE || type.kotlinFqName == NAVIGATOR || isRoute(type)
    }

    private fun ignoredFake(type: IrClass, key: Key): Skipped? {
        if (implementations[key].orEmpty().any { it.provided && it.fake }) {
            return null
        }
        return skipped[key].orEmpty().firstOrNull {
            it.fake && it.type != type && it.reason != CREATED && isAccessible(it.type)
        }
    }

    private fun createdHint(type: IrClass, wanted: String): String {
        if (COMPONENTS.none { isSubclass(type, it) }) {
            return ""
        }
        val provide = "add a @Dependency ${wanted}function or property that returns ${type.fullName}."
        if (isSubclass(type, APPLICATION)) {
            return " Request android.app.Application or $provide"
        }
        return " ${provide.replaceFirstChar(Char::uppercase)}"
    }

    private fun passHint(request: Request, hint: String = ""): String {
        val model = request.model ?: return ""
        val name = generatedName(model.id)
        val functions = generated(model)
        if (functions.any { request.member in passedNames(it).orEmpty() }) {
            return if (hint.isEmpty()) " Pass the value to $name(...)." else " Or pass the value to $name(...)."
        }
        val data = request.target?.let(::dataKind) != null ||
            request.type.classFqName?.asString()?.startsWith("kotlin.") == true
        if (functions.isNotEmpty() || !data) {
            return ""
        }
        return " No $name(...) passes it. The function is generated if the module of ${model.fullName} uses " +
            "Compose, for a Kotlin primitive, String, collection, range, Duration or function, and for an enum, " +
            "data or value class of a module of the project with the com.ioc.di plugin."
    }

    private fun generated(model: IrClass): List<IrSimpleFunction> {
        val id = CallableId(model.id.packageFqName, Name.identifier(generatedName(model.id)))
        return finder.findFunctions(id).map { it.owner }
            .filter { it.hasAnnotation(PASSED_ARGUMENTS) && it.returnType.classOrNull?.owner == model }
    }

    private fun takesSameValues(type: IrClass, source: Source, values: List<String>): Boolean {
        val expected = taken(values, checkNotNull(type.primaryConstructor).parameters)
        val actual = taken(values, source.function.parameters)
        return actual.map { it.type } == expected.map { it.type }
    }

    private fun discover(type: IrClass) {
        val concrete = isConcrete(type)
        if (concrete && isPlatform(type) || !searched.add(type.id)) {
            return
        }
        val below = hierarchy.subclasses(type.id).mapNotNull { id ->
            val found = finder.findClass(id)?.owner ?: return@mapNotNull null
            val fake = isTestCode(found)
            return@mapNotNull Found(found, fake).takeIf { !concrete || fake || classQualifiers(found).isNotEmpty() }
        }
        val itself = Found(type, isTestCode(type))
            .takeIf { concrete && (below.isNotEmpty() || classQualifiers(type).isNotEmpty()) }
        val classes = listOfNotNull(itself) + below.filter { isCandidate(it.type) }
        val sources = mutableListOf<Source>()
        for (found in classes) {
            val requested = found.type == type
            val created = !requested && CREATED_BY_ANDROID.any { isSubclass(found.type, it) }
            val reason = if (created) CREATED else obstacle(found.type, requested)
            val qualifier = classQualifiers(found.type).firstOrNull()
            if (reason == null || found.fake && isProvided(found.type, qualifier)) {
                sources.add(source(found.type, found.fake))
            } else {
                val key = Key(type.id, qualifier)
                skipped.getOrPut(key) { mutableListOf() }.add(Skipped(found.type, reason, found.fake))
            }
        }
        sources.groupBy { Key(type.id, it.qualifier) }.forEach { (key, found) ->
            val provided = implementations[key].orEmpty()
            implementations[key] = provided + found.filter { source -> provided.none { it.fake == source.fake } }
        }
    }

    private fun isCandidate(type: IrClass): Boolean {
        return type.kind != ClassKind.ANNOTATION_CLASS &&
            type.modality != Modality.ABSTRACT &&
            type.modality != Modality.SEALED
    }

    private fun supertypes(id: ClassId): List<ClassId> {
        val type = finder.findClass(id)?.owner ?: return emptyList()
        return type.superTypes.mapNotNull { it.classOrNull?.owner?.classId }
    }

    private fun implementation(type: IrClass): Source? {
        if (isPlatform(type) || !isConcrete(type) || obstacle(type, true) != null) {
            return null
        }
        return source(type, false)
    }

    private fun source(type: IrClass, fake: Boolean): Source {
        val constructor = type.primaryConstructor ?: type.constructors.first()
        val qualifier = classQualifiers(type).firstOrNull()
        return Source(constructor, type, named(type), type.id.packageFqName, qualifier, fake)
    }

    private fun cause(type: IrClass): String {
        if (isPlatform(type)) {
            return ""
        }
        return obstacle(type, true)?.let { ", it $it" }.orEmpty()
    }

    private fun obstacle(type: IrClass, requested: Boolean): String? {
        val constructor = type.primaryConstructor
        return when {
            type.kind == ClassKind.OBJECT -> "is an object"
            type.kind == ClassKind.ENUM_CLASS -> "is an enum"
            type.isInner -> "is an inner class"
            type.isValue -> "is a value class"
            type.typeParameters.isNotEmpty() -> "is generic"
            COMPONENTS.any { isSubclass(type, it) } -> CREATED
            !isReachable(type, requested) -> "is not public or internal"
            constructor == null || !isVisible(constructor.visibility) -> "has no public or internal primary constructor"
            else -> null
        }
    }

    private fun isReachable(type: IrClass, requested: Boolean): Boolean {
        val byType = requested && context.platform?.isNative() != true
        return if (byType) type.visibility != DescriptorVisibilities.PRIVATE else isAccessible(type)
    }

    private fun isAccessible(type: IrClass): Boolean {
        return generateSequence(type) { it.parentClassOrNull }.all { isVisible(it.visibility) }
    }

    private fun isVisible(visibility: DescriptorVisibility): Boolean {
        return visibility == DescriptorVisibilities.PUBLIC || visibility == DescriptorVisibilities.INTERNAL
    }

    private fun classQualifiers(type: IrClass): List<String> {
        return stored(type) ?: qualifiers(type)
    }

    private fun stored(declaration: IrAnnotationContainer): List<String>? {
        val annotation = declaration.getAnnotation(STORED_QUALIFIERS.asSingleFqName())
        return annotation?.let { texts(it.arguments[0]) }
    }

    private fun provide(type: IrClass, wanted: String, rejected: Skipped): String {
        val fix = when {
            rejected.type.kind == ClassKind.OBJECT -> "Make it a class or return it from"
            rejected.reason == CREATED -> "Return an implementation from"
            else -> "Change it or return an implementation from"
        }
        return " $fix a @Dependency ${wanted}property or function of type ${type.fullName}."
    }

    private fun checkScreenViewModel(
        request: Request,
        model: IrClass,
        parameter: Request,
        names: List<String>
    ): Failure? {
        val wanted = checkNotNull(parameter.target)
        val asked = if (isRoute(wanted)) "the route ${wanted.fullName}" else "a Navigator"
        val reason = "The ViewModel ${model.fullName} asks for $asked"
        if (request.owner.declaration is IrClass) {
            val hint = " Get it with inject() in a screen."
            return fail(null, "$reason, only a screen has it.", names + parameter.name, hint, true)
        }
        val screen = request.route ?: return null
        if (!isRoute(wanted) || isSubclass(screen, checkNotNull(wanted.fqNameWhenAvailable))) {
            return null
        }
        val owner = request.owner
        val function = owner.fullName.dropLast(owner.shortName.length) + owner.shortName.substringBefore('.')
        val opened = "$reason, but the screen $function() opens ${screen.fullName}."
        return fail(null, opened, names + parameter.name, fatal = true)
    }

    private fun listed(candidates: List<Source>): String {
        val repeated = candidates.groupBy { it.title }.filterValues { it.size > 1 }.keys
        return candidates
            .map {
                if (it.title !in repeated) {
                    return@map it.title
                }
                return@map "${it.title} in ${fileClass(it.function)?.shortName()}"
            }
            .sorted()
            .joinToString()
    }

    private fun fail(
        failed: Pair<Key, IrClass>?,
        reason: String,
        names: List<String>,
        hint: String = "",
        fatal: Boolean = false
    ): Failure {
        val failure = Failure(reason, hint, emptyList())
        failed?.let { (key, type) -> broken[key] = type to failure }
        if (!test || fatal) {
            reject(Failure(reason, hint, names).message)
        }
        return failure
    }

    private fun failLazyViewModel(model: IrClass, names: List<String>): Failure {
        val reason = "Lazy<T> does not support the ViewModel ${model.fullName}."
        val hint = " A ViewModel field is already filled on first access."
        return fail(null, reason, names, hint, true)
    }

    private fun reject(message: String) {
        errors = true
        error(message)
    }

    private fun report(declared: List<Source>, requests: List<Request>, name: (String) -> String): List<String> {
        val edges = requests.map { request ->
            val from = "${name(request.owner.fullName)}.${request.member}"
            if (request.default) {
                return@map "$from -> default"
            }
            if (request.passed) {
                return@map "$from -> value of the screen"
            }
            val type = checkNotNull(request.target)
            val lazy = if (request.lazy) "lazy " else ""
            if (request.handle) {
                return@map "$from -> SavedStateHandle of the screen"
            }
            if (request.screen) {
                val given = if (isRoute(type)) "route ${name(type.fullName)}" else "Navigator"
                return@map "$from -> $given of the screen"
            }
            broken[request.key]?.let { return@map "$from -> $lazy${it.second.message}" }
            val source = resolved.getValue(request.key).second.source
            val mark = if (isViewModel(source.type)) ", ViewModel" else ""
            val edge = "$from -> $lazy${prefix(request.qualifier)}${source.shortTitle} " +
                "(${source.packageName})$mark"
            val replaced = implementations[request.key.copy(values = emptyList())].orEmpty().filter { !it.fake }
            if (!source.fake || replaced.isEmpty()) {
                return@map edge
            }
            return@map "$edge, replaces ${replaced.joinToString { it.shortTitle }}"
        }
        val used = nodes.values.map { it.source.function }.toSet()
        val unused = declared.filter { it.function !in used }.map { source ->
            val parameters = if (source.named.declaration is IrProperty) {
                ""
            } else {
                source.function.parameters.joinToString(prefix = "(", postfix = ")") { it.type.render() }
            }
            return@map "unused: ${prefix(source.qualifier)}${source.named.shortName}$parameters " +
                "(${source.packageName})"
        }
        return (edges + unused).distinct().sorted()
    }
}

internal val IrClass.id: ClassId
    get() = checkNotNull(classId)

internal val IrClass.shortName: String
    get() = id.relativeClassName.asString()

internal val IrClass.fullName: String
    get() = id.asSingleFqName().asString()
