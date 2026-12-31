package com.ioc.compiler

import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.builders.irNull
import org.jetbrains.kotlin.ir.builders.irVararg
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.backend.common.IrElementTransformerVoidWithContext
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irString
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.kotlinFqName

internal class InjectCall(
    val owner: String,
    val member: String,
    val type: String,
    val qualifier: String?,
    val lazy: Boolean,
    val route: String?,
    val values: List<String>,
    val withoutScreen: Boolean
)

internal fun passedNames(function: IrSimpleFunction): List<String>? {
    val annotation = function.getAnnotation(PASSED_ARGUMENTS) ?: return null
    return (annotation.arguments[0] as IrVararg).elements.map { (it as IrConst).value as String }
}

private const val SCREENS_TYPE = "the screens of AppNavigation"

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal class InjectCalls(
    private val context: IrPluginContext,
    private val file: IrFile,
    private val injections: Injections,
    private val indexed: Boolean,
    private val navigates: Boolean,
    private val error: (String) -> Unit
) : IrElementTransformerVoidWithContext() {
    val found = mutableListOf<InjectCall>()
    private val delegatedSetters = mutableMapOf<IrSimpleFunctionSymbol, IrLocalDelegatedProperty>()

    override fun visitValueParameterNew(declaration: IrValueParameter): IrStatement {
        val default = declaration.defaultValue ?: return super.visitValueParameterNew(declaration)
        default.expression = replaceValue(declaration, default.expression)
            ?: return checked(declaration) { super.visitValueParameterNew(declaration) }
        return declaration
    }

    override fun visitVariable(declaration: IrVariable): IrStatement {
        declaration.initializer = replaceValue(declaration, declaration.initializer)
            ?: return checked(declaration) { super.visitVariable(declaration) }
        return declaration
    }

    override fun visitLocalDelegatedProperty(declaration: IrLocalDelegatedProperty): IrStatement {
        declaration.setter?.let { delegatedSetters[it.symbol] = declaration }
        val delegate = declaration.delegate
            ?: return checked(declaration) { super.visitLocalDelegatedProperty(declaration) }
        delegate.initializer = replaceValue(declaration, delegate.initializer)
            ?: return checked(declaration) { super.visitLocalDelegatedProperty(declaration) }
        return declaration
    }

    override fun visitPropertyNew(declaration: IrProperty): IrStatement {
        return checked(declaration, owner()) { super.visitPropertyNew(declaration) }
    }

    override fun visitSetValue(expression: IrSetValue): IrExpression {
        val variable = expression.symbol.owner
        expression.value = replaceValue(variable, expression.value)
            ?: return checked(variable) { super.visitSetValue(expression) }
        return expression
    }

    override fun visitCall(expression: IrCall): IrExpression {
        passedNames(expression.symbol.owner)?.let { record(expression, it) }
        if (isInject(expression)) {
            return replace(expression, "inject()", emptyList())
        }
        if (expression.symbol.owner.kotlinFqName == APP_NAVIGATION.asSingleFqName()) {
            super.visitCall(expression)
            return navigation(expression)
        }
        val assigned = assigned(expression.symbol.owner) ?: return super.visitCall(expression)
        val value = expression.arguments.lastIndex
        replaceValue(assigned, expression.arguments[value])?.let { expression.arguments[value] = it }
        return checked(assigned) { super.visitCall(expression) }
    }

    private fun navigation(call: IrCall): IrExpression {
        if (!navigates) {
            error(
                "AppNavigation() is called in ${owner()}, but this module has no graph. " +
                    "Call it in the module that has the graph, usually the app, or set ioc { graph.set(true) }."
            )
            return call
        }
        val builder = builder(call)
        val function = context.finderForSource(file).findFunctions(SCREEN_NAVIGATION).single()
        val replaced = builder.irCall(function)
        replaced.arguments[0] = call.arguments[0]
        val screens = injections.screens()
        val parent = checkNotNull(currentDeclarationParent)
        val place = owner()
        replaced.arguments[1] = builder.lambda(context, parent, screens.returnType) {
            return@lambda with(injections) { graphValue(file, screens, screens.returnType, SCREENS_TYPE, place) }
        }
        replaced.arguments[2] = builder.irString(place)
        return replaced
    }

    private fun screenRoute(): String? {
        val screen = allScopes
            .map { it.irElement }
            .filterIsInstance<IrSimpleFunction>()
            .find { it.hasAnnotation(SCREEN) }
        return screen?.let(::screenRouteClass)?.classId?.asString()
    }

    private fun builder(call: IrCall): DeclarationIrBuilder {
        val scope = checkNotNull(currentScope).scope.scopeOwnerSymbol
        return DeclarationIrBuilder(context, scope, call.startOffset, call.endOffset)
    }

    private fun isInject(call: IrCall): Boolean {
        val name = call.symbol.owner.kotlinFqName
        return name == COMPOSE_INJECT.asSingleFqName() || name == GENERATED_INJECT.asSingleFqName()
    }

    private fun record(call: IrCall, values: List<String>) {
        val function = call.symbol.owner
        val owner = owner()
        val member = function.name.asString()
        if (!indexed) {
            error("$owner calls $member(), but the graph did not find the call. Import $member by its name.")
            return
        }
        val id = checkNotNull(requestedClass(function.returnType)?.classId).asString()
        found.add(InjectCall(owner, member, id, null, false, screenRoute(), values, localContext() == null))
    }

    private fun assigned(function: IrSimpleFunction): IrDeclarationWithName? {
        delegatedSetters[function.symbol]?.let { return it }
        return function.correspondingPropertySymbol?.owner?.takeIf { it.setter == function }
    }

    private fun replaceValue(declaration: IrDeclarationWithName, value: IrExpression?): IrExpression? {
        if (value !is IrCall || !isInject(value)) {
            return null
        }
        return replace(value, declaration.name.asString(), annotated(declaration))
    }

    private fun <T> checked(
        declaration: IrDeclarationWithName,
        place: String = "${owner()}.${declaration.name}",
        visit: () -> T
    ): T {
        val count = found.size
        val result = visit()
        val qualifier = annotated(declaration).firstOrNull()
        if (found.size > count && qualifier != null) {
            error(
                "$place has the qualifier ${label(qualifier)}, " +
                    "but inject() is not its whole value. Set a qualified variable to inject() itself."
            )
        }
        return result
    }

    private fun annotated(declaration: IrDeclarationWithName): List<String> {
        if (declaration !is IrProperty) {
            return qualifiers(declaration)
        }
        return qualifiers(declaration, declaration.backingField, declaration.getter, declaration.setter)
    }

    private fun owner(): String {
        return allScopes
            .map { it.irElement }
            .filter { it is IrClass || it is IrSimpleFunction || it is IrProperty }
            .map { (it as IrDeclarationWithName).name }
            .filterNot { it.isSpecial }
            .joinToString(".")
    }

    private fun replace(call: IrCall, member: String, annotated: List<String>): IrExpression {
        call.transformChildrenVoid()
        val owner = owner()
        if (call.symbol.owner.parameters.size > 2) {
            error(
                "inject() in $owner was already changed by the Compose compiler plugin, " +
                    "com.ioc.di has to run first. Keep " +
                    "-Xcompiler-plugin-order=com.ioc.di>androidx.compose.compiler.plugins.kotlin " +
                    "in the compiler arguments."
            )
            return call
        }
        val place = "$owner.$member"
        val type = checkNotNull(call.typeArguments[0])
        val generated = call.symbol.owner.kotlinFqName == GENERATED_INJECT.asSingleFqName()
        if (!indexed && !generated) {
            error(
                "$place calls inject() without import com.ioc.inject, " +
                    "the graph finds the call by the import."
            )
            return call
        }
        val requested = requested(type, place) ?: return call
        if (call.arguments[1] != null && (isLazy(type) || !isViewModel(requested))) {
            val target = if (isLazy(type)) type.render() else requested.fullName
            error("inject() takes a key only for a ViewModel, $target is not one. Requested by $place. Remove the key.")
            return call
        }
        val qualifier = qualifier(place, error, annotated)
        if (requested.kotlinFqName == NAVIGATOR && !isLazy(type) && qualifier == null) {
            return navigator(call, place)
        }
        val screen = localContext()
        val function = (currentFunction?.irElement as? IrSimpleFunction)?.takeIf { generated }
        val values = function?.let(::passedNames).orEmpty()
        if (!generated) {
            val id = checkNotNull(requested.classId).asString()
            found.add(InjectCall(owner, member, id, qualifier, isLazy(type), screenRoute(), values, screen == null))
        }
        return graphCall(call, place, type, requested, qualifier, values, screen)
    }

    private fun navigator(call: IrCall, place: String): IrExpression {
        val builder = builder(call)
        val function = context.finderForSource(file).findFunctions(INJECTED_NAVIGATOR).single()
        val replaced = builder.irCall(function)
        replaced.arguments[0] = builder.irString(place)
        return replaced
    }

    private fun requested(type: IrType, place: String): IrClass? {
        val parameter = type.classifierOrNull as? IrTypeParameterSymbol
        if (parameter != null) {
            error("inject() needs a known type, $place has the type parameter ${parameter.owner.name}.")
            return null
        }
        val requested = requestedClass(type)?.takeIf { it.classId != null }
        if (requested != null && !type.isMarkedNullable()) {
            return requested
        }
        error(unsupportedType(type, place, "inject()"))
        return null
    }

    private fun graphCall(
        call: IrCall,
        place: String,
        type: IrType,
        requested: IrClass,
        qualifier: String?,
        values: List<String>,
        screen: IrProperty?
    ): IrExpression {
        val function = injections.stub(type, requested, qualifier, values)
        val builder = builder(call)
        val finder = context.finderForSource(file)
        val model = !isLazy(type) && isViewModel(requested)
        if (!model && screen != null) {
            return onScreen(builder, place, type, requested, qualifier, screen)
        }
        val wrapper = if (model) COMPOSE_VIEW_MODEL else COMPOSE_INJECTED
        val parameters = if (model) listOf(context.irBuiltIns.anyType, valuesType(context)) else emptyList()
        val name = requested.kotlinFqName.asString()
        val wrapped = builder.irCall(finder.findFunctions(wrapper).single(), type)
        wrapped.typeArguments[0] = type
        wrapped.arguments[0] = builder.irString(place)
        val parent = checkNotNull(currentDeclarationParent)
        wrapped.arguments[1] = builder.lambda(context, parent, type, parameters) { given ->
            val owner = given.firstOrNull()?.let { irGet(it) }
            val passed = given.getOrNull(1)?.takeIf { values.isNotEmpty() }?.let { irGet(it) }
            return@lambda with(injections) { graphValue(file, function, type, name, place, owner, passed) }
        }
        wrapped.arguments[2] = builder.irString(name)
        if (model) {
            wrapped.arguments[3] = call.arguments[1] ?: builder.irNull()
            wrapped.arguments[4] = call.arguments[0]
                ?: builder.irVararg(context.irBuiltIns.anyNType, emptyList())
        }
        return wrapped
    }

    private fun localContext(): IrProperty? {
        if (!context.callsGraph) {
            return null
        }
        return context.finderForSource(file).findProperties(LOCAL_CONTEXT).singleOrNull()?.owner
    }

    private fun onScreen(
        builder: DeclarationIrBuilder,
        place: String,
        type: IrType,
        requested: IrClass,
        qualifier: String?,
        screen: IrProperty
    ): IrExpression {
        val function = injections.screenStub(type, requested, qualifier)
        val finder = context.finderForSource(file)
        val wrapped = builder.irCall(finder.findFunctions(COMPOSE_INJECTED_ON_SCREEN).single(), type)
        wrapped.typeArguments[0] = type
        wrapped.arguments[0] = builder.irString(place)
        wrapped.arguments[1] = builder.irCall(checkNotNull(screen.getter))
        val parent = checkNotNull(currentDeclarationParent)
        val anyNType = context.irBuiltIns.anyNType
        wrapped.arguments[2] = builder.lambda(context, parent, function.returnType, listOf(anyNType)) { given ->
            val create = irCall(function)
            create.arguments[0] = irGet(given.single())
            return@lambda create
        }
        wrapped.arguments[3] = builder.irString(requested.kotlinFqName.asString())
        return wrapped
    }
}
