package com.ioc.compiler

import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirImport
import org.jetbrains.kotlin.fir.declarations.utils.isExpect
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.lookupTracker
import org.jetbrains.kotlin.fir.resolve.providers.dependenciesSymbolProvider
import org.jetbrains.kotlin.fir.moduleData
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.extensions.ExperimentalTopLevelDeclarationsGenerationApi
import org.jetbrains.kotlin.fir.extensions.FirDeclarationGenerationExtension
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.fir.extensions.MemberGenerationContext
import org.jetbrains.kotlin.fir.extensions.predicate.LookupPredicate
import org.jetbrains.kotlin.fir.extensions.predicateBasedProvider
import org.jetbrains.kotlin.fir.plugin.createTopLevelClass
import org.jetbrains.kotlin.fir.plugin.createTopLevelFunction
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.types.constructClassLikeType
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.ClassIdBasedLocality
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.platform.jvm.isJvm
import java.security.MessageDigest

private val PROVIDERS = LookupPredicate.create { annotated(DEPENDENCY, SCREEN) }
private val SERIALIZABLES = LookupPredicate.create { annotated(SERIALIZABLE) }
private val INJECTIONS = LookupPredicate.create { annotated(INJECT) }

class IndexFirRegistrar(private val project: String, private val test: Boolean) : FirExtensionRegistrar() {
    override fun ExtensionRegistrarContext.configurePlugin() {
        +FirDeclarationGenerationExtension.Factory { IndexFirGenerator(it, project, test) }
    }
}

@OptIn(ExperimentalTopLevelDeclarationsGenerationApi::class, ClassIdBasedLocality::class)
class IndexFirGenerator(
    session: FirSession,
    private val project: String,
    private val test: Boolean
) : FirDeclarationGenerationExtension(session) {
    private val entries by lazy {
        val dependencies = declared(PROVIDERS)
        val injected = declared(INJECTIONS)
            .filterIsInstance<FirPropertySymbol>()
            .mapNotNull { it.callableId?.classId }
        val classes = (injected + routes())
            .filterNot { it.isLocal }
            .associate { marker(it.asString()) to IndexKey(it) }
        val providers = dependencies.filterIsInstance<FirCallableSymbol<*>>()
            .mapNotNull { symbol ->
                val id = symbol.callableId ?: return@mapNotNull null
                if (id.classId != null || id.isLocal) {
                    return@mapNotNull null
                }
                val file = session.firProvider.getFirCallableContainerFile(symbol)?.name
                val marker = marker("$id|$project|${session.moduleData.name}|$file")
                return@mapNotNull marker to ProviderKey(id.asSingleFqName())
            }
        return@lazy classes + providers + callFiles() + moduleMarker()
    }

    private fun moduleMarker(): Map<ClassId, ModuleKey> {
        val prefix = if (test) TEST_MODULE_PREFIX else MODULE_PREFIX
        return mapOf(marker("$project|${session.moduleData.name}", prefix) to ModuleKey)
    }

    private fun declared(predicate: LookupPredicate): List<FirBasedSymbol<*>> {
        return session.predicateBasedProvider.getSymbolsByPredicate(predicate).filterNot {
            (it is FirClassSymbol<*> && it.isExpect) || (it is FirCallableSymbol<*> && it.isExpect)
        }
    }

    private fun routes(): List<ClassId> {
        val route = ClassId.topLevel(ROUTE)
        if (session.dependenciesSymbolProvider.getClassLikeSymbolByClassId(route) == null) {
            return emptyList()
        }
        return declared(SERIALIZABLES)
            .filterIsInstance<FirRegularClassSymbol>()
            .map { it.classId }
    }

    @OptIn(DirectDeclarationsAccess::class)
    private fun callFiles(): Map<ClassId, FileKey> {
        val inject = session.dependenciesSymbolProvider.getTopLevelFunctionSymbols(
            COMPOSE_INJECT.packageName,
            COMPOSE_INJECT.callableName
        )
        if (inject.isEmpty()) {
            return emptyMap()
        }
        val names = session.firProvider.symbolProvider.symbolNamesProvider.getPackageNames().orEmpty()
        return (names + "")
            .flatMap { session.firProvider.getFirFilesByPackage(FqName(it)) }
            .filter { file -> file.imports.any { imports(it, COMPOSE_INJECT) || namesGenerated(it) } || calls(file) }
            .groupBy { "file|$project|${session.moduleData.name}|${it.packageDirective.packageFqName}|${it.name}" }
            .flatMap { (key, files) ->
                return@flatMap files.sortedBy { it.sourceFile?.path }.mapIndexedNotNull { index, file ->
                    val declaration = file.declarations.firstOrNull() ?: return@mapIndexedNotNull null
                    session.lookupTracker?.recordDirtyDeclaration(declaration.symbol)
                    val path = checkNotNull(file.sourceFile?.path)
                    return@mapIndexedNotNull marker("$key|$index") to FileKey(path)
                }
            }
            .toMap()
    }

    private fun imports(import: FirImport, id: CallableId): Boolean {
        val name = import.importedFqName ?: return false
        return if (import.isAllUnder) name == id.packageName else name == id.asSingleFqName()
    }

    private fun namesGenerated(import: FirImport): Boolean {
        return import.importedFqName?.takeUnless { it.isRoot }?.shortName()?.let(::isInjectName) == true
    }

    private fun calls(file: FirFile): Boolean {
        var found = false
        file.accept(object : FirVisitorVoid() {
            override fun visitElement(element: FirElement) {
                if (element is FirFunctionCall && isInjectName(element.calleeReference.name)) {
                    found = true
                } else if (!found) {
                    element.acceptChildren(this)
                }
            }
        })
        return found
    }

    private fun isInjectName(name: Name): Boolean {
        val inject = COMPOSE_INJECT.callableName.asString()
        return name.asString().startsWith(inject) && name != COMPOSE_INJECT.callableName &&
            name != GENERATED_INJECT.callableName
    }

    override fun FirDeclarationPredicateRegistrar.registerPredicates() {
        register(PROVIDERS, INJECTIONS, SERIALIZABLES)
    }

    override fun hasPackage(packageFqName: FqName): Boolean {
        return packageFqName == INDEX_PACKAGE
    }

    override fun getTopLevelClassIds(): Set<ClassId> {
        return entries.keys
    }

    override fun getTopLevelCallableIds(): Set<CallableId> {
        return if (entries.values.all { it == ModuleKey }) emptySet() else setOf(ENTRY)
    }

    override fun generateTopLevelClassLikeDeclaration(classId: ClassId): FirClassLikeSymbol<*>? {
        val key = entries[classId] ?: return null
        val kind = if (session.moduleData.platform.isJvm()) ClassKind.INTERFACE else ClassKind.CLASS
        return createTopLevelClass(classId, key, kind).symbol
    }

    override fun generateFunctions(
        callableId: CallableId,
        context: MemberGenerationContext?
    ): List<FirNamedFunctionSymbol> {
        if (callableId != ENTRY) {
            return emptyList()
        }
        return entries.filterValues { it != ModuleKey }.map { (marker, key) ->
            val function = createTopLevelFunction(
                key,
                callableId,
                session.builtinTypes.unitType.coneType,
                containingFileName = entryFile(marker)
            ) {
                valueParameter(Name.identifier("marker"), marker.constructClassLikeType())
            }
            return@map function.symbol
        }
    }

    private fun entryFile(marker: ClassId): String {
        val name = marker.shortClassName.asString()
        return if (session.moduleData.platform.isJvm()) name else "${name}_entry"
    }

    private fun marker(id: String, prefix: String = "E_"): ClassId {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(id.toByteArray())
            .take(8)
            .joinToString("") { "%02x".format(it) }
        return ClassId(INDEX_PACKAGE, Name.identifier("$prefix$hash"))
    }
}
