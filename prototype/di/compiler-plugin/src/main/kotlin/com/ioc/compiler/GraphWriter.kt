package com.ioc.compiler

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.extensions.DeclarationFinder
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.IrBuilderWithScope
import org.jetbrains.kotlin.ir.builders.declarations.addField
import org.jetbrains.kotlin.ir.builders.declarations.addFunction
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irCallConstructor
import org.jetbrains.kotlin.ir.builders.irEqualsNull
import org.jetbrains.kotlin.ir.builders.irIfThen
import org.jetbrains.kotlin.ir.builders.irNull
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irGetField
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.builders.irString
import org.jetbrains.kotlin.ir.builders.irVararg
import org.jetbrains.kotlin.ir.builders.irGetObject
import org.jetbrains.kotlin.ir.builders.irImplicitCast
import org.jetbrains.kotlin.ir.builders.irAs
import org.jetbrains.kotlin.ir.builders.irInt
import org.jetbrains.kotlin.ir.builders.irBlock
import org.jetbrains.kotlin.ir.builders.irBoolean
import org.jetbrains.kotlin.ir.builders.IrBlockBodyBuilder
import org.jetbrains.kotlin.ir.builders.irNotEquals
import org.jetbrains.kotlin.ir.builders.irSetField
import org.jetbrains.kotlin.ir.builders.irTemporary
import org.jetbrains.kotlin.ir.expressions.impl.IrTryImpl
import org.jetbrains.kotlin.ir.builders.declarations.addBackingField
import org.jetbrains.kotlin.ir.builders.declarations.buildProperty
import org.jetbrains.kotlin.ir.util.addChild
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.addAnnotations
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrClassReferenceImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.typeOrFail
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.getPropertyGetter
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal class GraphWriter(
    private val context: IrPluginContext,
    private val file: IrFile,
    private val graph: IrClass,
    private val binding: ScreenBinding,
    private val resolved: Map<Key, Pair<IrClass, Node>>,
    private val broken: Map<Key, Pair<IrClass, String>>,
    private val lazies: Set<Key>,
    private val test: Boolean
) {
    private val finder = context.finderForSource(file)
    private val lazyClass = checkNotNull(finder.findClass(ClassId.topLevel(LAZY)))
    private val types = resolved.mapValues { it.value.first } + broken.mapValues { it.value.first }
    private val functions = types.mapValues { (key, type) ->
        val function = graph.addFunction {
            name = graphFunction(key)
            returnType = type.defaultType
        }
        if (isViewModel(type)) {
            function.addValueParameter("owner", context.irBuiltIns.anyType)
        }
        if (key.values.isNotEmpty()) {
            function.addValueParameter("values", valuesType(context))
        }
        if (isBound(key)) {
            function.addValueParameter("screen", context.irBuiltIns.anyType)
        }
        return@mapValues function
    }
    private val lazyFunctions = lazies.associateWith { key ->
        val function = graph.addFunction {
            name = lazyGraphFunction(key)
            returnType = lazyClass.typeWith(types.getValue(key).defaultType)
        }
        if (isBound(key)) {
            function.addValueParameter("screen", context.irBuiltIns.anyType)
        }
        return@associateWith function
    }

    private fun isBound(key: Key): Boolean {
        return resolved[key]?.let { it.second in binding } == true
    }

    fun write(nodes: Collection<Node>, screens: List<AppScreen>) {
        for ((key, function) in lazyFunctions) {
            val builder = DeclarationIrBuilder(context, function.symbol)
            function.body = builder.irBlockBody {
                +irReturn(
                    lazyOf(this@GraphWriter.context, finder, function, types.getValue(key).defaultType) {
                        call(functions.getValue(key), function.parameters.firstOrNull())
                    }
                )
            }
        }
        val instances = nodes
            .filter { it.source.named.declaration.hasAnnotation(SINGLETON) && !isViewModel(it.source.type) }
            .withIndex()
            .associate { (index, node) -> node to IndexedValue(index, holder(index, node)) }
        val locks = if (context.callsGraph && instances.isNotEmpty()) locksField() else null
        val throwing = function(ERROR)
        for ((requested, function) in functions) {
            val builder = DeclarationIrBuilder(context, function.symbol)
            function.body = builder.irBlockBody {
                val failure = broken[requested]
                if (failure != null) {
                    val call = irCall(throwing)
                    call.arguments[0] = irString(failure.second)
                    +call
                    return@irBlockBody
                }
                val node = resolved.getValue(requested).second
                val instance = instances[node]
                if (instance != null && locks != null) {
                    singleton(instance, node, locks)
                    return@irBlockBody
                }
                +irReturn(
                    when {
                        instance != null -> lazyValue(irGetField(null, instance.value), node.source.type.defaultType)
                        isViewModel(node.source.type) -> viewModel(node, function)
                        else -> construct(node, screen = function.parameters.find { it.name.asString() == "screen" })
                    }
                )
            }
        }
        if (context.callsGraph && finder.findClass(CONTEXT) != null) {
            val plain = functions.keys.filterNot { isViewModel(types.getValue(it)) }.map { it to false }
            (plain + lazyFunctions.keys.map { it to true }).forEach { (key, lazy) -> writeScreenEntry(key, lazy) }
        }
        val list = writeScreens(screens)
        if (!context.callsGraph) {
            register(list)
        }
    }

    private fun writeScreenEntry(key: Key, lazy: Boolean) {
        val target = if (lazy) lazyFunctions.getValue(key) else functions.getValue(key)
        val entry = graph.addFunction {
            name = screenGraphFunction(key, lazy)
            returnType = target.returnType.makeNullable()
        }
        val screen = entry.addValueParameter("screen", context.irBuiltIns.anyNType)
        val builder = DeclarationIrBuilder(context, entry.symbol)
        entry.body = builder.irBlockBody {
            if (isBound(key)) {
                +irIfThen(context.irBuiltIns.unitType, irEqualsNull(irGet(screen)), irReturn(irNull()))
            }
            +irReturn(call(target, screen))
        }
    }

    private fun IrBuilderWithScope.call(function: IrSimpleFunction, screen: IrValueParameter?): IrExpression {
        val call = irCall(function)
        function.parameters.find { it.name.asString() == "screen" }?.let {
            call.arguments[it.indexInParameters] = irImplicitCast(irGet(checkNotNull(screen)), it.type)
        }
        return call
    }

    private fun holder(index: Int, node: Node): IrField {
        val title = "Singleton$$index$${graphFunction(Key(node.source.type.id, null))}"
        val type = node.source.type.defaultType
        if (!context.callsGraph) {
            return eagerField(title, lazyClass.typeWith(type)) { singletonOf(node) }
        }
        val field = staticField(title, type.makeNullable())
        field.makeVolatile(finder)
        return field
    }

    private fun locksField(): IrField {
        val locks = checkNotNull(finder.findClass(SINGLETON_LOCKS)).owner
        val field = staticField("locks", locks.defaultType)
        field.initialize { irCallConstructor(locks.constructors.single().symbol, emptyList()) }
        return field
    }

    private fun staticField(title: String, type: IrType): IrField {
        return graph.addField {
            name = Name.identifier(title)
            this.type = type
            isStatic = true
            visibility = DescriptorVisibilities.PRIVATE
        }
    }

    private fun IrBlockBodyBuilder.singleton(instance: IndexedValue<IrField>, node: Node, locks: IrField) {
        val lock = checkNotNull(locks.type.classOrNull).owner.functions.single { it.name.asString() == "lock" }
        val locked: IrBuilderWithScope.() -> IrExpression = locked@{
            val call = irCall(lock)
            call.arguments[0] = irGetField(null, locks)
            call.arguments[1] = irInt(instance.index)
            call.arguments[2] = irString(node.source.title)
            return@locked call
        }
        fillOnce(finder, instance.value, null, locked) { construct(node) }
    }

    private fun register(screens: IrSimpleFunction?) {
        val registry = checkNotNull(finder.findClass(REGISTRY))
        val register = registry.owner.functions.single { it.name.asString() == "register" }
        val publish = registry.owner.functions.single { it.name.asString() == "publish" }
        val registered = functions.values + lazyFunctions.values + listOfNotNull(screens)
        eagerField("iocRegistration", context.irBuiltIns.unitType) {
            irBlock(resultType = this@GraphWriter.context.irBuiltIns.unitType) {
                for (function in registered) {
                    val call = irCall(register)
                    call.arguments[0] = irGetObject(registry)
                    call.arguments[1] = irString(function.name.asString())
                    val anyType = this@GraphWriter.context.irBuiltIns.anyType
                    val anyNType = this@GraphWriter.context.irBuiltIns.anyNType
                    val given = listOf(anyNType, anyNType)
                    call.arguments[2] = lambda(this@GraphWriter.context, file, anyType, given) { parameters ->
                        val value = irCall(function)
                        function.parameters.forEachIndexed { index, parameter ->
                            value.arguments[index] = irImplicitCast(irGet(parameters[index]), parameter.type)
                        }
                        return@lambda value
                    }
                    +call
                }
                val call = irCall(publish)
                call.arguments[0] = irGetObject(registry)
                call.arguments[1] = irBoolean(test)
                +call
            }
        }
    }

    private fun eagerField(title: String, type: IrType, value: IrBuilderWithScope.() -> IrExpression): IrField {
        val property = context.irFactory.buildProperty {
            name = Name.identifier(title)
            visibility = DescriptorVisibilities.PRIVATE
        }
        file.addChild(property)
        val eager = checkNotNull(finder.findClass(EAGER_INITIALIZATION)).owner
        property.annotations += IrAnnotationImpl.fromSymbolOwner(eager.defaultType, eager.constructors.single().symbol)
        val field = property.addBackingField {
            this.type = type
            isStatic = true
            isFinal = true
            visibility = DescriptorVisibilities.PRIVATE
        }
        field.initialize(value)
        return field
    }

    private fun IrField.initialize(value: IrBuilderWithScope.() -> IrExpression) {
        val builder = DeclarationIrBuilder(context, symbol)
        initializer = context.irFactory.createExpressionBody(startOffset, endOffset, builder.value())
    }

    private fun function(id: CallableId): IrSimpleFunctionSymbol {
        return finder.findFunctions(id).single()
    }

    private fun IrBuilderWithScope.construct(
        node: Node,
        extras: IrValueParameter? = null,
        values: IrValueParameter? = null,
        screen: IrValueParameter? = null
    ): IrExpression {
        if (node.fromScreen) {
            return screenValueOfPlace(node, checkNotNull(screen))
        }
        val function = node.source.function
        val call = if (function is IrConstructor) {
            irCallConstructor(function.symbol, emptyList())
        } else {
            irCall(function as IrSimpleFunction)
        }
        node.parameters.forEachIndexed { index, dependency ->
            if (dependency.default) {
                return@forEachIndexed
            }
            call.arguments[index] = when {
                dependency.position != null -> passedValue(checkNotNull(values), dependency.position, dependency.type)
                dependency.handle -> irCall(function(CREATE_SAVED_STATE_HANDLE)).apply {
                    arguments[0] = irGet(checkNotNull(extras))
                }
                dependency.screen -> screenValue(checkNotNull(dependency.target), checkNotNull(extras))
                dependency.lazy -> call(lazyFunctions.getValue(dependency.key), screen)
                else -> call(functions.getValue(dependency.key), screen)
            }
        }
        return call
    }

    private fun IrBuilderWithScope.screenValueOfPlace(node: Node, screen: IrValueParameter): IrExpression {
        val type = node.source.type
        val call = irCall((node.source.function as IrSimpleFunction).symbol, type.defaultType)
        call.arguments[0] = irGet(screen)
        if (node.source.qualifier == null) {
            call.typeArguments[0] = type.defaultType
            call.arguments[1] = classReference(type)
        }
        return call
    }

    private fun IrBuilderWithScope.passedValue(values: IrValueParameter, index: Int, type: IrType): IrExpression {
        val get = this@GraphWriter.context.irBuiltIns.arrayClass.owner.functions.single { it.name.asString() == "get" }
        val call = irCall(get.symbol, this@GraphWriter.context.irBuiltIns.anyNType)
        call.arguments[0] = irGet(values)
        call.arguments[1] = irInt(index)
        return irAs(call, type)
    }

    private fun IrBuilderWithScope.screenValue(type: IrClass, extras: IrValueParameter): IrExpression {
        if (type.kotlinFqName == NAVIGATOR) {
            val call = irCall(function(SCREEN_NAVIGATOR))
            call.arguments[0] = irGet(extras)
            return call
        }
        val call = irCall(function(SCREEN_ROUTE), type.defaultType)
        call.typeArguments[0] = type.defaultType
        call.arguments[0] = irGet(extras)
        call.arguments[1] = classReference(type)
        return call
    }

    private fun IrBuilderWithScope.classReference(type: IrClass): IrExpression {
        return IrClassReferenceImpl(
            startOffset,
            endOffset,
            this@GraphWriter.context.irBuiltIns.kClassClass.typeWith(type.defaultType),
            type.symbol,
            type.defaultType
        )
    }

    private fun writeScreens(screens: List<AppScreen>): IrSimpleFunction? {
        val appScreen = finder.findClass(APP_SCREEN)?.owner ?: return null
        val list = screenList(context, file)
        val function = graph.addFunction {
            name = SCREENS
            returnType = list
        }
        val builder = DeclarationIrBuilder(context, function.symbol)
        function.body = builder.irBlockBody {
            val listOf = finder.findFunctions(LIST_OF).single { it.owner.parameters.singleOrNull()?.varargElementType != null }
            val call = irCall(listOf, list)
            call.typeArguments[0] = appScreen.defaultType
            call.arguments[0] = irVararg(appScreen.defaultType, screens.map { appScreen(appScreen, it, function) })
            +irReturn(call)
        }
        return function
    }

    private fun IrBuilderWithScope.appScreen(
        appScreen: IrClass,
        screen: AppScreen,
        parent: IrDeclarationParent
    ): IrExpression {
        val constructor = appScreen.constructors.single()
        val call = irCallConstructor(constructor.symbol, emptyList())
        val serializer = checkNotNull(serializerFunction(screen.route))
        val serializerCall = irCall(serializer)
        serializer.dispatchReceiverParameter?.let {
            serializerCall.arguments[0] = irGetObject(checkNotNull(it.type.classOrNull))
        }
        call.arguments[0] = classReference(screen.route)
        call.arguments[1] = serializerCall
        call.arguments[2] = content(screen, constructor.parameters[2].type, parent)
        return call
    }

    private fun IrBuilderWithScope.content(screen: AppScreen, type: IrType, parent: IrDeclarationParent): IrExpression {
        val routeType = (type as IrSimpleType).arguments.first().typeOrFail
        val lambda = lambda(this@GraphWriter.context, parent, context.irBuiltIns.unitType, listOf(routeType)) {
            val call = irCall(screen.function)
            screen.parameter?.let { parameter ->
                call.arguments[parameter.indexInParameters] = irImplicitCast(irGet(it.single()), parameter.type)
            }
            return@lambda call
        } as IrFunctionExpressionImpl
        val composable = checkNotNull(finder.findClass(ClassId.topLevel(COMPOSABLE))).owner
        val annotation = IrAnnotationImpl.fromSymbolOwner(composable.defaultType, composable.constructors.single().symbol)
        lambda.function.annotations += annotation
        lambda.type = lambda.type.addAnnotations(listOf(annotation))
        return lambda
    }

    private fun IrBuilderWithScope.viewModel(node: Node, function: IrSimpleFunction): IrExpression {
        val type = node.source.type.defaultType
        val helper = function(CREATE_VIEW_MODEL)
        val creatorType = helper.owner.parameters[2].type as IrSimpleType
        val extrasType = creatorType.arguments[0].typeOrFail
        val call = irCall(helper, type)
        call.typeArguments[0] = type
        call.arguments[0] = irGet(function.parameters.first())
        call.arguments[1] = classReference(node.source.type)
        call.arguments[2] = lambda(this@GraphWriter.context, function, type, listOf(extrasType)) { parameters ->
            return@lambda construct(node, parameters.single(), function.parameters.getOrNull(1))
        }
        return call
    }

    private fun IrBuilderWithScope.singletonOf(node: Node): IrExpression {
        val type = node.source.type.defaultType
        val call = irCall(function(CREATE_SINGLETON), lazyClass.typeWith(type))
        call.typeArguments[0] = type
        call.arguments[0] = irString(node.source.title)
        call.arguments[1] = lambda(this@GraphWriter.context, file, type) { construct(node) }
        return call
    }
}

internal fun IrField.makeVolatile(finder: DeclarationFinder) {
    val volatile = checkNotNull(finder.findClass(VOLATILE)).owner
    annotations += IrAnnotationImpl.fromSymbolOwner(volatile.defaultType, volatile.constructors.single().symbol)
}

internal fun IrBlockBodyBuilder.fillOnce(
    finder: DeclarationFinder,
    field: IrField,
    owner: IrValueParameter?,
    lock: IrBuilderWithScope.() -> IrExpression,
    value: IrBuilderWithScope.() -> IrExpression
) {
    val unit = context.irBuiltIns.unitType
    val receiver = { owner?.let { irGet(it) } }
    val found = irTemporary(irGetField(receiver(), field))
    +irIfThen(unit, irNotEquals(irGet(found), irNull()), irReturn(irGet(found)))
    val locked = irTemporary(lock())
    val lockClass = checkNotNull(finder.findClass(REENTRANT_LOCK)).owner
    val release = irCall(lockClass.functions.single { it.name.asString() == "unlock" })
    release.arguments[0] = irGet(locked)
    val filled = IrTryImpl(startOffset, endOffset, unit)
    val empty = irEqualsNull(irGetField(receiver(), field))
    filled.tryResult = irIfThen(unit, empty, irSetField(receiver(), field, value()))
    filled.finallyExpression = release
    +filled
    +irReturn(irGetField(receiver(), field))
}

internal fun IrBuilderWithScope.lazyOf(
    context: IrPluginContext,
    finder: DeclarationFinder,
    parent: IrDeclarationParent,
    type: IrType,
    value: IrBuilderWithScope.() -> IrExpression
): IrExpression {
    val function = finder.findFunctions(LAZY_FUNCTION).single { it.owner.parameters.size == 1 }
    val lazyClass = checkNotNull(function.owner.returnType.classOrNull)
    val call = irCall(function, lazyClass.typeWith(type))
    call.typeArguments[0] = type
    call.arguments[0] = lambda(context, parent, type) { value() }
    return call
}

internal fun IrBuilderWithScope.lazyValue(lazy: IrExpression, type: IrType): IrExpression {
    val getter = checkNotNull(lazy.type.classOrNull?.getPropertyGetter("value"))
    val call = irCall(getter, type)
    call.arguments[0] = lazy
    return call
}

internal fun valuesType(context: IrPluginContext): IrType {
    return context.irBuiltIns.arrayClass.typeWith(context.irBuiltIns.anyNType)
}

internal fun IrBuilderWithScope.lambda(
    context: IrPluginContext,
    parent: IrDeclarationParent,
    type: IrType,
    parameterTypes: List<IrType> = emptyList(),
    value: IrBuilderWithScope.(List<IrValueParameter>) -> IrExpression
): IrExpression {
    val creator = context.irFactory.buildFun {
        name = SpecialNames.ANONYMOUS
        origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
        visibility = DescriptorVisibilities.LOCAL
        returnType = type
    }
    creator.parent = parent
    val parameters = parameterTypes.mapIndexed { index, parameterType ->
        return@mapIndexed creator.addValueParameter("p$index", parameterType)
    }
    val builder = DeclarationIrBuilder(context, creator.symbol)
    creator.body = builder.irBlockBody {
        +irReturn(value(parameters))
    }
    return IrFunctionExpressionImpl(
        startOffset,
        endOffset,
        context.irBuiltIns.functionN(parameterTypes.size).typeWith(parameterTypes + type),
        creator,
        IrStatementOrigin.LAMBDA
    )
}
