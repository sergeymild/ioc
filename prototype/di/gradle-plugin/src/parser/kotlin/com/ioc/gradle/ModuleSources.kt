package com.ioc.gradle

import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtAnnotated
import org.jetbrains.kotlin.psi.KtAnnotationEntry
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtEnumEntry
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFunctionType
import org.jetbrains.kotlin.psi.KtImportDirective
import org.jetbrains.kotlin.psi.KtModifierListOwner
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtNullableType
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.kotlin.psi.KtTypeElement
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.KtUserType
import org.jetbrains.kotlin.name.render

private val VIEW_MODELS = setOf("androidx.lifecycle.ViewModel", "androidx.lifecycle.AndroidViewModel")
private val ROUTES = setOf("com.ioc.Route")
private const val DEPENDENCY = "com.ioc.Dependency"
private const val FUNCTION = "kotlin.Function"
private const val SINGLETON = "com.ioc.Singleton"
private const val QUALIFIER = "com.ioc.Qualifier"
private val EMPTY_COLLECTIONS = setOf("emptyList", "emptySet", "emptyMap", "emptyArray")

internal class GeneratedFunction(val packageName: FqName, val name: String, val model: String, val content: String)

private class Argument(
    val name: String,
    val declared: String,
    val reference: KtTypeReference,
    val default: String?
)

private fun KtTypeReference.unwrapped(): KtTypeElement? {
    var element = typeElement
    while (element is KtNullableType) {
        element = element.innerType
    }
    return element
}

internal class ModuleSources(files: List<KtFile>) {
    private val declarations = files.flatMap { nested(it.declarations) }
        .filter { it is KtClassOrObject || it is KtTypeAlias }
        .associateBy { (it as KtNamedDeclaration).fqName?.asString() }

    private val functions = files.flatMap { it.declarations }
        .filterIsInstance<KtNamedFunction>()
        .mapNotNull { it.fqName?.asString() }
        .toSet()

    private val provided = files.flatMap { it.declarations }
        .filterIsInstance<KtCallableDeclaration>()
        .filter { isAnnotated(it, DEPENDENCY) && !isQualified(it) }
        .mapNotNull { it.typeReference?.let(::className) ?: constructed(it) }
        .toSet() - DATA_TYPES

    fun functions(file: KtFile): List<GeneratedFunction> {
        return nested(file.declarations).filterIsInstance<KtClass>().mapNotNull { function(file, it) }
    }

    private fun function(file: KtFile, type: KtClass): GeneratedFunction? {
        val parameters = type.primaryConstructorParameters
        if (!isSubtype(type, VIEW_MODELS) || !isBuildable(type) || parameters.any { it.isVarArg }) {
            return null
        }
        val arguments = parameters.mapNotNull { argument(it) }
        if (arguments.all { it.default != null }) {
            return null
        }
        val name = scopes(type).reversed().joinToString("") { it.name.orEmpty() }
        if (file.packageFqName.child(Name.identifier("inject$name")).asString() in functions) {
            return null
        }
        val mentioned = arguments.flatMap { mentioned(it.reference) }
        val owners: List<KtModifierListOwner> = scopes(type) + listOfNotNull(type.primaryConstructor) +
            mentioned.flatMap { listOf(it as KtModifierListOwner) + scopes(it) }
        val visibility = visibility(owners) ?: return null
        val header = listOf(
            "@file:Suppress(\"DEPRECATION\", \"DEPRECATION_ERROR\", \"OPT_IN_USAGE\", \"OPT_IN_USAGE_ERROR\")",
            file.packageDirective?.text.orEmpty(),
            file.importDirectives.filter { it.isAllUnder }.joinToString("\n") { it.text }
        )
        val content = header.filter { it.isNotEmpty() }.joinToString("\n\n") + "\n\n" +
            signature(name, visibility, type, arguments)
        return GeneratedFunction(file.packageFqName, "inject$name", rendered(type), content)
    }

    private fun argument(parameter: KtParameter): Argument? {
        val reference = parameter.typeReference ?: return null
        if (isQualified(parameter) || !isData(reference, mutableSetOf()) || className(reference) in provided) {
            return null
        }
        val default = parameter.defaultValue
        val copied = default?.let { copied(it) }
        if (default != null && copied == null) {
            return null
        }
        return Argument(parameter.name.orEmpty(), parameter.nameIdentifier?.text.orEmpty(), reference, copied)
    }

    private fun copied(value: KtExpression): String? {
        return when (value) {
            is KtConstantExpression -> value.text
            is KtPrefixExpression -> value.text.takeIf {
                value.operationToken == KtTokens.MINUS && value.baseExpression is KtConstantExpression
            }
            is KtStringTemplateExpression -> value.text.takeUnless { value.hasInterpolation() }
            is KtDotQualifiedExpression -> constant(value)
            is KtCallExpression -> qualified(value).takeIf { isEmptyCollection(value) }
            else -> null
        }
    }

    private fun constant(value: KtDotQualifiedExpression): String? {
        val name = (value.selectorExpression as? KtNameReferenceExpression)?.getReferencedName() ?: return null
        val owner = declared(candidates(value.receiverExpression.text.split("."), value)) as? KtClassOrObject
        val member = owner?.let { members(it) }.orEmpty().filterIsInstance<KtNamedDeclaration>()
            .find { it.name == name && (it is KtEnumEntry || it is KtProperty && it.hasModifier(KtTokens.CONST_KEYWORD)) }
        if (member == null || visibility(scopes(member) + member as KtModifierListOwner) == null) {
            return null
        }
        return "${rendered(checkNotNull(owner))}.${value.selectorExpression?.text}"
    }

    private fun isEmptyCollection(call: KtCallExpression): Boolean {
        val name = call.calleeExpression?.text
        val file = call.containingKtFile
        return name in EMPTY_COLLECTIONS && call.valueArguments.isEmpty() &&
            functions.none { it.substringAfterLast('.') == name } &&
            file.importDirectives.none { it.importedFqName?.shortName()?.asString() == name }
    }

    private fun constructed(declaration: KtCallableDeclaration): String? {
        val body = (declaration as? KtNamedFunction)?.bodyExpression ?: (declaration as? KtProperty)?.initializer
        val name = (body as? KtCallExpression)?.calleeExpression?.text ?: return null
        return (declared(candidates(listOf(name), body)) as? KtClass)?.fqName?.asString()
    }

    private fun signature(name: String, visibility: String, type: KtClass, arguments: List<Argument>): String {
        val model = rendered(type)
        val names = arguments.map { it.name }
        val key = generateSequence("key") { if (it == "key") "viewModelKey" else "${it}_" }.first { it !in names }
        val values = arguments.joinToString("") { "${it.declared}, " }
        return buildString {
            appendLine("@kotlin.OptIn(com.ioc.GeneratedInjectApi::class)")
            appendLine("@androidx.compose.runtime.Composable")
            appendLine("@com.ioc.PassedArguments(${names.joinToString { "\"$it\"" }})")
            appendLine("$visibility fun inject$name(")
            arguments.forEach {
                val default = it.default?.let { value -> " = $value" }.orEmpty()
                appendLine("    ${it.declared}: ${qualified(it.reference)}$default,")
            }
            appendLine("    $key: String? = null")
            appendLine("): $model {")
            appendLine("    return com.ioc.injectGenerated<$model>(${values}key = $key)")
            appendLine("}")
        }
    }

    private fun qualified(element: PsiElement): String {
        val type = element.parent as? KtUserType
        if (type != null && type.qualifier == null && type.referenceExpression == element) {
            return fullName(listOf(element.text.removeSurrounding("`")), type) ?: element.text
        }
        if (element.firstChild == null) {
            return element.text
        }
        return generateSequence(element.firstChild) { it.nextSibling }.joinToString("") { qualified(it) }
    }

    private fun fullName(name: List<String>, element: KtElement): String? {
        val names = candidates(name, element)
        val declared = declared(names) as? KtNamedDeclaration
        if (declared != null) {
            return rendered(declared)
        }
        val imported = imported(name.first(), element.containingKtFile)?.importedFqName ?: return null
        return (imported.pathSegments() + name.drop(1).map(Name::identifier)).joinToString(".") { it.render() }
    }

    private fun mentioned(element: PsiElement): List<KtNamedDeclaration> {
        val found = (element as? KtUserType)?.let { declared(candidates(it)) as? KtNamedDeclaration }
        return listOfNotNull(found) + element.children.flatMap { mentioned(it) }
    }

    private fun isData(reference: KtTypeReference, seen: MutableSet<KtTypeAlias>): Boolean {
        val element = reference.unwrapped()
        if (element is KtFunctionType) {
            return true
        }
        if (element !is KtUserType) {
            return false
        }
        val names = candidates(element)
        return when (val declared = declared(names)) {
            null -> names.any { it in DATA_TYPES }
            is KtTypeAlias -> seen.add(declared) && declared.getTypeReference()?.let { isData(it, seen) } == true
            is KtClass -> (declared.isEnum() || declared.isData() || declared.hasModifier(KtTokens.VALUE_KEYWORD)) &&
                !isSubtype(declared, ROUTES) &&
                !isAnnotated(declared, SINGLETON)
            else -> false
        }
    }

    private fun className(reference: KtTypeReference): String? {
        val element = reference.unwrapped()
        if (element is KtFunctionType) {
            val receiver = if (element.receiverTypeReference == null) 0 else 1
            return "$FUNCTION${element.parameters.size + receiver}"
        }
        if (element !is KtUserType) {
            return null
        }
        val names = candidates(element)
        val declared = declared(names)
        if (declared is KtTypeAlias) {
            return declared.getTypeReference()?.let(::className)
        }
        return (declared as? KtClassOrObject)?.fqName?.asString()
            ?: names.find { it in DATA_TYPES }
            ?: names.first()
    }

    private fun isSubtype(type: KtClassOrObject, targets: Set<String>): Boolean {
        return (ancestors(type) + type).flatMap { parents(it) }
            .any { names -> declared(names) !is KtClassOrObject && names.any { it in targets } }
    }

    private fun ancestors(
        type: KtClassOrObject,
        seen: MutableSet<KtClassOrObject> = mutableSetOf()
    ): Set<KtClassOrObject> {
        for (parent in parents(type).mapNotNull { declared(it) as? KtClassOrObject }) {
            if (seen.add(parent)) {
                ancestors(parent, seen)
            }
        }
        return seen
    }

    private fun parents(type: KtClassOrObject): List<List<String>> {
        return type.superTypeListEntries
            .mapNotNull { it.typeReference?.typeElement as? KtUserType }
            .map { parent(it, mutableSetOf()) }
    }

    private fun parent(type: KtUserType, seen: MutableSet<KtTypeAlias>): List<String> {
        val names = candidates(type, false)
        val alias = declared(names) as? KtTypeAlias ?: return names
        val target = alias.getTypeReference()?.typeElement as? KtUserType
        return if (target != null && seen.add(alias)) parent(target, seen) else names
    }

    private fun isAnnotated(declaration: KtAnnotated, name: String): Boolean {
        return declaration.annotationEntries.any { name in candidates(it) }
    }

    private fun isQualified(declaration: KtAnnotated): Boolean {
        return declaration.annotationEntries.any { annotation ->
            val declared = declared(candidates(annotation)) as? KtClass
            return@any declared != null && isAnnotated(declared, QUALIFIER)
        }
    }

    private fun declared(names: List<String>): KtDeclaration? {
        return names.firstNotNullOfOrNull { declarations[it] }
    }

    private fun candidates(annotation: KtAnnotationEntry): List<String> {
        val type = annotation.typeReference?.typeElement as? KtUserType
        return type?.let { candidates(it, false) }.orEmpty()
    }

    private fun candidates(type: KtUserType, inherited: Boolean = true): List<String> {
        val name = generateSequence(type) { it.qualifier }.map { it.referencedName.orEmpty() }.toList().reversed()
        return candidates(name, type, inherited)
    }

    private fun candidates(name: List<String>, element: KtElement, inherited: Boolean = true): List<String> {
        val written = name.joinToString(".")
        val rest = written.removePrefix(name.first())
        val file = element.containingKtFile
        val scopes = scopes(element).flatMap { scope ->
            val ancestors = if (inherited) ancestors(scope) else emptySet()
            return@flatMap (listOf(scope) + ancestors).map { it.fqName.toString() }
        }
        val nested = scopes.map { "$it.$written" }
        val imported = imported(name.first(), file)
        if (imported != null) {
            return nested + "${imported.importedFqName}$rest"
        }
        val stars = file.importDirectives.filter { it.isAllUnder }.map { it.importedFqName?.asString().orEmpty() }
        val defaults = listOf("", "kotlin", "kotlin.collections", "kotlin.ranges")
        val packages = listOf(file.packageFqName.asString()) + stars + defaults
        return nested + packages.map { if (it.isEmpty()) written else "$it.$written" }
    }

    private fun imported(name: String, file: KtFile): KtImportDirective? {
        return file.importDirectives.find {
            val shown = it.aliasName ?: it.importedFqName?.shortName()?.asString()
            return@find !it.isAllUnder && shown == name
        }
    }
}

private fun rendered(declaration: KtNamedDeclaration): String {
    return checkNotNull(declaration.fqName).pathSegments().joinToString(".") { it.render() }
}

private fun scopes(element: PsiElement): List<KtClassOrObject> {
    return generateSequence(element) { it.parent }.filterIsInstance<KtClassOrObject>().toList()
}

private fun nested(declarations: List<KtDeclaration>): List<KtDeclaration> {
    return declarations.flatMap {
        return@flatMap listOf(it) + nested((it as? KtClassOrObject)?.declarations.orEmpty())
    }
}

private fun members(type: KtClassOrObject): List<KtDeclaration> {
    return type.declarations + type.companionObjects.flatMap { it.declarations }
}

private fun visibility(owners: List<KtModifierListOwner>): String? {
    if (owners.any { it.hasModifier(KtTokens.PRIVATE_KEYWORD) || it.hasModifier(KtTokens.PROTECTED_KEYWORD) }) {
        return null
    }
    return if (owners.any { it.hasModifier(KtTokens.INTERNAL_KEYWORD) }) "internal" else "public"
}

private fun isBuildable(type: KtClass): Boolean {
    val unbuildable = listOf(
        KtTokens.ABSTRACT_KEYWORD,
        KtTokens.SEALED_KEYWORD,
        KtTokens.INNER_KEYWORD,
        KtTokens.EXPECT_KEYWORD,
        KtTokens.ACTUAL_KEYWORD
    )
    return !type.isInterface() && unbuildable.none { type.hasModifier(it) } && type.typeParameters.isEmpty()
}
