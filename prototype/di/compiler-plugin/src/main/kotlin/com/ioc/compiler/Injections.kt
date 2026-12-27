package com.ioc.compiler

import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.IrBuilderWithScope
import org.jetbrains.kotlin.ir.builders.declarations.addFunction
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildClass
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irAs
import org.jetbrains.kotlin.ir.builders.irGetObject
import org.jetbrains.kotlin.platform.jvm.isJvm
import org.jetbrains.kotlin.ir.builders.irEqualsNull
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irGetField
import org.jetbrains.kotlin.ir.builders.irIfThen
import org.jetbrains.kotlin.ir.builders.irNotEquals
import org.jetbrains.kotlin.ir.builders.irNull
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.builders.irSetField
import org.jetbrains.kotlin.ir.builders.irString
import org.jetbrains.kotlin.ir.builders.irVararg
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.impl.IrExternalPackageFragmentImpl
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrRichPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrClassReferenceImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrPropertySymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.symbols.impl.DescriptorlessExternalPackageFragmentSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrAnonymousInitializerSymbolImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.createThisReceiverParameter
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.getAllSuperclasses
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isLocal
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.properties
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.ir.builders.IrBlockBodyBuilder
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.builders.irTemporary
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.util.superClass
import org.jetbrains.kotlin.ir.util.copyTo
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.builders.irCallConstructor
import org.jetbrains.kotlin.ir.builders.irImplicitCast
import org.jetbrains.kotlin.ir.builders.irBlock
import org.jetbrains.kotlin.ir.builders.declarations.addField

@OptIn(UnsafeDuringIrConstructionAPI::class)
fun injectedFields(type: IrClass): List<IrField> {
    return type.properties
        .mapNotNull { it.backingField }
        .filter { it.hasAnnotation(INJECT) }
        .toList()
}

internal val IrPluginContext.callsGraph: Boolean
    get() = checkNotNull(platform).isJvm()

fun isConcrete(type: IrClass): Boolean {
    return type.kind == ClassKind.CLASS &&
        type.modality != Modality.ABSTRACT &&
        type.modality != Modality.SEALED
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
fun plainClass(type: IrType): IrClass? {
    if (type !is IrSimpleType || type.arguments.isNotEmpty()) {
        return null
    }
    return type.classOrNull?.owner
}

fun isLazy(type: IrType): Boolean {
    return type.classFqName == LAZY
}

fun unsupportedType(type: IrType, place: String, injection: String): String {
    if (isLazy(type)) {
        return "${unsupportedLazy(type.render())} Requested by $place."
    }
    return "$injection does not support the type of $place."
}

fun requestedClass(type: IrType): IrClass? {
    if (!isLazy(type)) {
        return plainClass(type)
    }
    val argument = (type as IrSimpleType).arguments.single() as? IrTypeProjection
    return argument?.let { plainClass(it.type) }
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
fun isSubclass(type: IrClass, name: FqName): Boolean {
    return (type.getAllSuperclasses() + type).any { it.kotlinFqName == name }
}

fun isViewModel(type: IrClass): Boolean {
    return isSubclass(type, VIEW_MODEL)
}

fun isViewWithoutStore(type: IrClass): Boolean {
    return isSubclass(type, VIEW) && !isSubclass(type, VIEW_MODEL_STORE_OWNER)
}

fun isScreenClass(type: IrClass): Boolean {
    return isSubclass(type, ACTIVITY) || isSubclass(type, FRAGMENT) || isSubclass(type, VIEW)
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
class Injections(
    private val moduleFragment: IrModuleFragment,
    private val context: IrPluginContext,
    private val test: Boolean,
    private val error: (String) -> Unit
) : IrVisitorVoid() {
    private val onDemand = mutableMapOf<IrProperty, Holder?>()

    var rejectedProviders = false
        private set

    private val graph by lazy {
        val graph = context.irFactory.buildClass {
            name = GRAPH.shortClassName
            origin = IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB
        }
        graph.parent = IrExternalPackageFragmentImpl(
            DescriptorlessExternalPackageFragmentSymbol(),
            GRAPH.packageFqName,
            moduleFragment
        )
        graph.createThisReceiverParameter()
        return@lazy graph
    }

    fun apply() {
        moduleFragment.acceptChildrenVoid(this)
        moduleFragment.transformChildrenVoid(InitializedChecks(onDemand, context))
        onDemand.keys.forEach { it.isLateinit = false }
    }

    override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
    }

    override fun visitClass(declaration: IrClass) {
        if (declaration.hasAnnotation(SINGLETON) && !isConcrete(declaration)) {
            error("@Singleton needs a concrete class, ${declaration.kotlinFqName} is not one.")
        }
        if (isConcrete(declaration)) {
            qualifier(checkNotNull(declaration.fqNameWhenAvailable).asString(), error, qualifiers(declaration))
        }
        storeClassQualifiers(declaration)
        if (declaration.hasAnnotation(SINGLETON) && isViewModel(declaration)) {
            error(
                "@Singleton is not allowed on the ViewModel ${declaration.kotlinFqName}, " +
                    "it lives as long as its screen."
            )
        }
        checkRoute(declaration)
        checkQualifierClass(declaration)
        storeParameterQualifiers(declaration)
        inject(declaration)
        declaration.acceptChildrenVoid(this)
    }

    override fun visitSimpleFunction(declaration: IrSimpleFunction) {
        if (declaration.correspondingPropertySymbol == null) {
            checkProvider(declaration)
            checkScreen(declaration)
        }
        declaration.acceptChildrenVoid(this)
    }

    override fun visitProperty(declaration: IrProperty) {
        checkProvider(declaration)
        val field = declaration.backingField
        if (field != null && field.hasAnnotation(INJECT)) {
            if (!declaration.isLateinit || declaration.parent !is IrClass) {
                error("@Inject needs a lateinit var in a class: ${declaration.name}.")
            }
        }
        declaration.acceptChildrenVoid(this)
    }

    private fun checkRoute(type: IrClass) {
        if (isRoute(type)) {
            routeError(type)?.let(::rejectProvider)
        }
    }

    private fun checkScreen(function: IrSimpleFunction) {
        if (function.hasAnnotation(SCREEN)) {
            screenError(function)?.let(::rejectProvider)
        }
    }

    private fun checkProvider(declaration: IrDeclarationWithName) {
        val parent = declaration.parent
        val written = if (parent is IrFile || parent is IrClass) {
            checkNotNull(declaration.fqNameWhenAvailable).asString()
        } else {
            declaration.name.asString()
        }
        val name = titled(written, declaration)
        if (!declaration.hasAnnotation(DEPENDENCY)) {
            checkIgnored(declaration, name)
            return
        }
        if (parent !is IrFile) {
            val place = if (parent is IrClass) "a member" else "local"
            rejectProvider("@Dependency needs a top-level function or property, $name is $place.")
            return
        }
        val message = providerError(declaration)
        if (message != null) {
            rejectProvider(message)
            return
        }
        qualifier(name, ::rejectProvider, providerQualifiers(declaration))
    }

    private fun checkIgnored(declaration: IrDeclarationWithName, name: String) {
        val qualifier = providerQualifiers(declaration).firstOrNull()?.let { label(it) }
        val singleton = declaration.hasAnnotation(SINGLETON)
        if (declaration.parent is IrFile) {
            if (qualifier != null) {
                rejectProvider("$name has the qualifier $qualifier, a qualifier needs @Dependency.")
            }
            if (singleton) {
                rejectProvider("$name has @Singleton, it needs @Dependency.")
            }
            return
        }
        if (declaration !is IrSimpleFunction || declaration.isFakeOverride) {
            return
        }
        if (qualifier != null) {
            rejectProvider("$name has the qualifier $qualifier, a function can have it only as a top-level @Dependency.")
        }
        if (singleton) {
            rejectProvider("$name has @Singleton, only a class or a top-level @Dependency function can have it.")
        }
    }

    private fun rejectProvider(message: String) {
        rejectedProviders = true
        error(message)
    }

    private fun checkQualifierClass(type: IrClass) {
        if (type.kind != ClassKind.ANNOTATION_CLASS || !type.hasAnnotation(QUALIFIER)) {
            return
        }
        val retention = type.getAnnotation(RETENTION)?.arguments?.get(0) as? IrGetEnumValue
        if (retention?.symbol?.owner?.name?.asString() == "SOURCE") {
            error(
                "Qualifier ${type.kotlinFqName} needs BINARY or RUNTIME retention, " +
                    "SOURCE is lost in other modules."
            )
        }
        for (parameter in type.primaryConstructor?.parameters.orEmpty()) {
            val default = parameter.defaultValue?.expression ?: continue
            if (isLostInOtherModules(default)) {
                error(
                    "The default of ${type.kotlinFqName}.${parameter.name} is lost in other modules. " +
                        "Remove it and pass the value explicitly."
                )
            }
        }
    }

    private fun storeClassQualifiers(type: IrClass) {
        if (type.kind == ClassKind.ANNOTATION_CLASS || type.isLocal) {
            return
        }
        val found = qualifiers(type)
        if (found.isNotEmpty()) {
            store(type, found, type)
        }
    }

    private fun storeParameterQualifiers(type: IrClass) {
        val constructor = type.primaryConstructor ?: return
        val properties = type.properties
            .mapNotNull { property ->
                val value = property.backingField?.initializer?.expression as? IrGetValue
                if (value?.origin != IrStatementOrigin.INITIALIZE_PROPERTY_FROM_PARAMETER) {
                    return@mapNotNull null
                }
                return@mapNotNull value.symbol to property
            }
            .toMap()
        for (parameter in constructor.parameters) {
            val property = properties[parameter.symbol]
            val found = qualifiers(parameter, property, property?.backingField)
            if (found.isNotEmpty()) {
                store(parameter, found, type)
            }
        }
    }

    private fun store(declaration: IrDeclaration, found: List<String>, type: IrClass) {
        val finder = context.finderForSource(type.file)
        val annotationClass = checkNotNull(finder.findClass(STORED_QUALIFIERS)).owner
        val annotation = IrAnnotationImpl.fromSymbolOwner(
            annotationClass.defaultType,
            annotationClass.constructors.single().symbol
        )
        val builder = DeclarationIrBuilder(context, declaration.symbol)
        annotation.arguments[0] = builder.irVararg(context.irBuiltIns.stringType, found.map { builder.irString(it) })
        context.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement(declaration, annotation)
    }

    private fun inject(type: IrClass) {
        val fields = injectedFields(type).filter { it.correspondingPropertySymbol?.owner?.isLateinit == true }
        if (fields.isEmpty()) {
            return
        }
        if (type.isLocal) {
            error("@Inject is not supported in the local class ${type.name}.")
            return
        }
        val (models, others) = fields.partition { field ->
            return@partition plainClass(field.type)?.let { isViewModel(it) } == true
        }
        models.forEach { fillOnFirstAccess(type, it) }
        if (others.isEmpty()) {
            return
        }
        if (isSubclass(type, APPLICATION)) {
            fillInOnCreate(type, others)
            return
        }
        if (isScreenClass(type) && context.finderForSource(type.file).findClass(CONTEXT) != null) {
            fillOnScreen(type, others)
            return
        }
        addInitializer(type) {
            for (field in others) {
                val function = graphCall(type, field) ?: continue
                +irSetField(
                    irGet(checkNotNull(type.thisReceiver)),
                    field,
                    fieldValue(type, field, function)
                )
            }
        }
    }

    private fun IrBuilderWithScope.fieldValue(type: IrClass, field: IrField, function: IrSimpleFunction): IrExpression {
        return graphValue(
            type.file,
            function,
            field.type,
            checkNotNull(requestedClass(field.type)).kotlinFqName.asString(),
            "${type.name}.${field.name}"
        )
    }

    private fun fillOnScreen(type: IrClass, fields: List<IrField>) {
        val eager = mutableListOf<Pair<IrField, IrSimpleFunction>>()
        for (field in fields) {
            val requested = requestedClass(field.type)
            if (requested == null) {
                error(unsupportedType(field.type, "${type.name}.${field.name}", "@Inject"))
                continue
            }
            val qualifier = fieldQualifier(type, field)
            val valueType = field.type
            val lazy = isLazy(valueType)
            val given = if (lazy) ((valueType as IrSimpleType).arguments.single() as IrTypeProjection).type else valueType
            val now = screenStub(valueType, requested, qualifier)
            val later = if (lazy) screenStub(given, requested, qualifier) else now
            val holder = screenHolder(type, field, given)
            fillOnRead(field, Holder(holder, IS_SCREEN_VALUE_SET)) { owner ->
                val assigned = irTemporary(irGetField(irGet(owner), field))
                +irIfThen(
                    this@Injections.context.irBuiltIns.unitType,
                    irNotEquals(irGet(assigned), irNull()),
                    irReturn(irGet(assigned))
                )
                +irIfThen(
                    this@Injections.context.irBuiltIns.unitType,
                    irEqualsNull(irGetField(irGet(owner), holder)),
                    irSetField(irGet(owner), holder, newScreenValue(type, field, holder, given, owner, later))
                )
                val value = irGetField(irGet(owner), holder)
                +irReturn(if (lazy) value else lazyValue(value, valueType))
            }
            eager.add(field to now)
        }
        addInitializer(type) {
            for ((field, function) in eager) {
                val call = irCall(function)
                call.arguments[0] = irNull()
                +irSetField(irGet(checkNotNull(type.thisReceiver)), field, call)
            }
        }
    }

    private fun screenHolder(owner: IrClass, field: IrField, type: IrType): IrField {
        val holderClass = checkNotNull(context.finderForSource(owner.file).findClass(SCREEN_VALUE))
        return owner.addField {
            name = Name.identifier("${field.name}\$ioc")
            this.type = holderClass.typeWith(type).makeNullable()
            visibility = DescriptorVisibilities.PRIVATE
        }
    }

    private fun IrBuilderWithScope.newScreenValue(
        type: IrClass,
        field: IrField,
        holder: IrField,
        given: IrType,
        owner: IrValueParameter,
        function: IrSimpleFunction
    ): IrExpression {
        val constructor = checkNotNull(holder.type.classOrNull).owner.constructors.single()
        val call = irCallConstructor(constructor.symbol, listOf(given))
        val anyNType = this@Injections.context.irBuiltIns.anyNType
        call.arguments[0] = irString("${type.name}.${field.name}")
        call.arguments[1] = lambda(this@Injections.context, owner.parent, anyNType) { screenOf(type, owner) }
        val anyType = this@Injections.context.irBuiltIns.anyType
        call.arguments[2] = lambda(this@Injections.context, owner.parent, given, listOf(anyType)) { parameters ->
            val create = irCall(function)
            create.arguments[0] = irGet(parameters.single())
            return@lambda irImplicitCast(create, given)
        }
        return call
    }

    private fun IrBuilderWithScope.screenOf(type: IrClass, owner: IrValueParameter): IrExpression {
        if (isSubclass(type, ACTIVITY)) {
            return irGet(owner)
        }
        val getContext = type.functions.single { it.name.asString() == "getContext" && it.parameters.size == 1 }
        val call = irCall(getContext)
        call.arguments[0] = irGet(owner)
        return call
    }

    internal fun screenStub(type: IrType, requested: IrClass, qualifier: String?): IrSimpleFunction {
        val lazy = isLazy(type)
        val key = Key(checkNotNull(requested.classId), qualifier)
        val function = graph.addFunction {
            name = screenGraphFunction(key, lazy)
            returnType = (if (lazy) type else requested.defaultType).makeNullable()
            origin = IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB
        }
        function.addValueParameter("screen", context.irBuiltIns.anyNType)
        return function
    }

    private fun fieldQualifier(owner: IrClass, field: IrField): String? {
        return qualifier(
            "${owner.name}.${field.name}",
            error,
            qualifiers(field.correspondingPropertySymbol?.owner, field)
        )
    }

    private fun fillInOnCreate(type: IrClass, fields: List<IrField>) {
        val getters = fields.mapNotNull { field ->
            val function = graphCall(type, field) ?: return@mapNotNull null
            val valueType = field.type
            val once = lazyField(type, field)
            val getter = fillOnRead(field, null) { owner ->
                +createLazy(once, type, field, valueType, owner, function)
                fillAndReturn(owner, field, lazyValue(irGetField(irGet(owner), once), valueType))
            }
            addInitializer(type) {
                +createLazy(once, type, field, valueType, checkNotNull(type.thisReceiver), function)
            }
            return@mapNotNull getter
        }
        val onCreate = type.functions.single { it.name.asString() == "onCreate" && it.parameters.size == 1 }
        if (onCreate.isFakeOverride && !declare(type, onCreate)) {
            return
        }
        val body = onCreate.body as? IrBlockBody ?: return
        val filled = DeclarationIrBuilder(context, onCreate.symbol).irBlockBody {
            for (getter in getters) {
                val call = irCall(getter)
                call.arguments[0] = irGet(checkNotNull(onCreate.dispatchReceiverParameter))
                +call
            }
        }
        body.statements.addAll(0, filled.statements)
    }

    private fun lazyField(type: IrClass, field: IrField): IrField {
        val finder = context.finderForSource(type.file)
        val lazyClass = checkNotNull(finder.findClass(ClassId.topLevel(LAZY)))
        val volatile = checkNotNull(finder.findClass(VOLATILE)).owner
        field.annotations += IrAnnotationImpl.fromSymbolOwner(
            volatile.defaultType,
            volatile.constructors.single().symbol
        )
        val valueType = field.type
        return type.addField {
            name = Name.identifier("${field.name}\$ioc")
            this.type = lazyClass.typeWith(valueType).makeNullable()
            visibility = DescriptorVisibilities.PRIVATE
        }
    }

    private fun IrBuilderWithScope.createLazy(
        once: IrField,
        type: IrClass,
        field: IrField,
        valueType: IrType,
        owner: IrValueParameter,
        function: IrSimpleFunction
    ): IrExpression {
        val finder = this@Injections.context.finderForSource(type.file)
        val value = lazyOf(this@Injections.context, finder, owner.parent, valueType) {
            fieldValue(type, field, function)
        }
        return irIfThen(
            this@Injections.context.irBuiltIns.unitType,
            irEqualsNull(irGetField(irGet(owner), once)),
            irSetField(irGet(owner), once, value)
        )
    }

    private fun declare(type: IrClass, onCreate: IrSimpleFunction): Boolean {
        if (onCreate.modality == Modality.FINAL) {
            error("@Inject in ${type.kotlinFqName} needs to override onCreate(), a superclass made it final.")
            return false
        }
        val superClass = checkNotNull(type.superClass)
        val inherited = superClass.functions.single { it.name == onCreate.name && it.parameters.size == 1 }
        onCreate.isFakeOverride = false
        onCreate.origin = IrDeclarationOrigin.DEFINED
        val receiver = checkNotNull(type.thisReceiver)
            .copyTo(onCreate, type = type.defaultType, kind = IrParameterKind.DispatchReceiver)
        onCreate.parameters = listOf(receiver)
        onCreate.body = DeclarationIrBuilder(context, onCreate.symbol).irBlockBody {
            val call = irCall(inherited) as IrCall
            call.superQualifierSymbol = superClass.symbol
            call.arguments[0] = irGet(receiver)
            +call
        }
        return true
    }

    private fun fillOnRead(
        field: IrField,
        holder: Holder?,
        body: IrBlockBodyBuilder.(IrValueParameter) -> Unit
    ): IrSimpleFunction {
        val property = checkNotNull(field.correspondingPropertySymbol).owner
        val getter = checkNotNull(property.getter)
        field.type = field.type.makeNullable()
        getter.origin = IrDeclarationOrigin.DEFINED
        getter.body = DeclarationIrBuilder(context, getter.symbol).irBlockBody {
            body(checkNotNull(getter.dispatchReceiverParameter))
        }
        onDemand[property] = holder
        return getter
    }

    private fun IrBlockBodyBuilder.fillAndReturn(owner: IrValueParameter, field: IrField, value: IrExpression) {
        +irIfThen(
            this@Injections.context.irBuiltIns.unitType,
            irEqualsNull(irGetField(irGet(owner), field)),
            irSetField(irGet(owner), field, value)
        )
        +irReturn(irGetField(irGet(owner), field))
    }

    private fun fillOnFirstAccess(type: IrClass, field: IrField) {
        val model = checkNotNull(plainClass(field.type))
        val view = isViewWithoutStore(type)
        if (!context.callsGraph) {
            rejectProvider(
                "Cannot inject the ViewModel ${model.kotlinFqName} into ${type.name}.${field.name}. " +
                    "ViewModel fields work only on Android and the JVM so far."
            )
            return
        }
        if (!test && !view && !isSubclass(type, VIEW_MODEL_STORE_OWNER)) {
            error(
                "Cannot inject the ViewModel ${model.kotlinFqName} into ${type.name}.${field.name}: " +
                    "${type.kotlinFqName} is not a ViewModelStoreOwner, such as ComponentActivity."
            )
            return
        }
        val function = graphCall(type, field) ?: return
        val holder = if (view) viewModelHolder(type, field, model) else null
        fillOnRead(field, holder?.let { Holder(it, IS_VIEW_MODEL_SET) }) { owner ->
            if (holder != null) {
                +createHolder(holder, model, owner.parent, owner, function)
                val read = irCall(holderFunction(holder, "get").symbol, model.defaultType)
                read.arguments[0] = irGetField(irGet(owner), holder)
                read.arguments[1] = irGetField(irGet(owner), field)
                +irReturn(read)
            } else {
                val call = irCall(function)
                call.arguments[0] = irGet(owner)
                fillAndReturn(owner, field, call)
            }
        }
        if (holder != null) {
            addInitializer(type) { +createHolder(holder, model, type, checkNotNull(type.thisReceiver), function) }
        }
    }

    internal fun IrBuilderWithScope.graphValue(
        file: IrFile,
        function: IrSimpleFunction,
        type: IrType,
        requested: String,
        place: String,
        owner: IrExpression? = null,
        values: IrExpression? = null
    ): IrExpression {
        if (this@Injections.context.callsGraph) {
            val call = irCall(function)
            owner?.let { call.arguments[0] = it }
            values?.let { call.arguments[1] = it }
            return call
        }
        val finder = this@Injections.context.finderForSource(file)
        val registry = checkNotNull(finder.findClass(REGISTRY))
        val call = irCall(registry.owner.functions.single { it.name.asString() == "get" })
        call.arguments[0] = irGetObject(registry)
        call.arguments[1] = irString(function.name.asString())
        call.arguments[2] = irString(requested)
        call.arguments[3] = irString(place)
        call.arguments[4] = owner ?: irNull()
        call.arguments[5] = values ?: irNull()
        return irAs(call, type)
    }

    private fun addInitializer(type: IrClass, statements: IrBlockBodyBuilder.() -> Unit) {
        val initializer = context.irFactory.createAnonymousInitializer(
            UNDEFINED_OFFSET,
            UNDEFINED_OFFSET,
            IrDeclarationOrigin.DEFINED,
            IrAnonymousInitializerSymbolImpl()
        )
        initializer.parent = type
        initializer.body = DeclarationIrBuilder(context, initializer.symbol).irBlockBody(body = statements)
        type.declarations.add(0, initializer)
    }

    private fun IrBuilderWithScope.createHolder(
        holder: IrField,
        model: IrClass,
        parent: IrDeclarationParent,
        owner: IrValueParameter,
        function: IrSimpleFunction
    ): IrExpression {
        return irIfThen(
            this@Injections.context.irBuiltIns.unitType,
            irEqualsNull(irGetField(irGet(owner), holder)),
            irSetField(irGet(owner), holder, newHolder(holder, model, parent, irGet(owner), function))
        )
    }

    private fun viewModelHolder(owner: IrClass, field: IrField, model: IrClass): IrField {
        val holderClass = checkNotNull(context.finderForSource(owner.file).findClass(VIEW_MODEL_OF_VIEW))
        return owner.addField {
            name = Name.identifier("${field.name}\$ioc")
            type = holderClass.typeWith(model.defaultType).makeNullable()
            visibility = DescriptorVisibilities.PRIVATE
        }
    }

    private fun holderFunction(holder: IrField, name: String): IrSimpleFunction {
        val holderClass = checkNotNull(holder.type.classOrNull).owner
        return holderClass.functions.single { it.name.asString() == name }
    }

    private fun IrBuilderWithScope.newHolder(
        holder: IrField,
        model: IrClass,
        parent: IrDeclarationParent,
        view: IrExpression,
        function: IrSimpleFunction
    ): IrExpression {
        val type = model.defaultType
        val constructor = checkNotNull(holder.type.classOrNull).owner.constructors.single()
        val call = irCallConstructor(constructor.symbol, listOf(type))
        call.arguments[0] = view
        call.arguments[1] = IrClassReferenceImpl(
            startOffset,
            endOffset,
            this@Injections.context.irBuiltIns.kClassClass.typeWith(type),
            model.symbol,
            type
        )
        val anyType = this@Injections.context.irBuiltIns.anyType
        call.arguments[2] = lambda(this@Injections.context, parent, type, listOf(anyType)) { parameters ->
            val create = irCall(function)
            create.arguments[0] = irGet(parameters.single())
            return@lambda create
        }
        return call
    }

    private fun graphCall(owner: IrClass, field: IrField): IrSimpleFunction? {
        val requested = requestedClass(field.type)
        if (requested == null) {
            error(unsupportedType(field.type, "${owner.name}.${field.name}", "@Inject"))
            return null
        }
        return stub(field.type, requested, fieldQualifier(owner, field))
    }

    internal fun screens(): IrSimpleFunction {
        return graph.addFunction {
            name = SCREENS
            returnType = screenList(context, moduleFragment.files.first())
            origin = IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB
        }
    }

    internal fun stub(type: IrType, requested: IrClass, qualifier: String?, values: Int = 0): IrSimpleFunction {
        val lazy = isLazy(type)
        val key = Key(checkNotNull(requested.classId), qualifier, values)
        val function = graph.addFunction {
            name = if (lazy) lazyGraphFunction(key) else graphFunction(key)
            returnType = if (lazy) type else requested.defaultType
            origin = IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB
        }
        if (!lazy && isViewModel(requested)) {
            function.addValueParameter("owner", context.irBuiltIns.anyType)
        }
        if (values > 0) {
            function.addValueParameter("values", valuesType(context))
        }
        return function
    }
}

private class Holder(
    val field: IrField,
    val isSet: CallableId
)

@OptIn(UnsafeDuringIrConstructionAPI::class)
private class InitializedChecks(
    private val holders: Map<IrProperty, Holder?>,
    private val context: IrPluginContext
) : IrElementTransformerVoid() {
    override fun visitCall(expression: IrCall): IrExpression {
        expression.transformChildrenVoid()
        val called = expression.symbol.owner.correspondingPropertySymbol?.owner
        if (called?.fqNameWhenAvailable != IS_INITIALIZED) {
            return expression
        }
        val reference = expression.arguments[0] as? IrRichPropertyReference ?: return expression
        val property = (reference.reflectionTargetSymbol as? IrPropertySymbol)?.owner
        if (property == null || property !in holders) {
            return expression
        }
        val builder = DeclarationIrBuilder(context, property.symbol)
        val field = checkNotNull(property.backingField)
        val bound = reference.boundValues.single()
        val holder = holders[property]
            ?: return builder.irNotEquals(builder.irGetField(bound, field), builder.irNull())
        val isSet = context.finderForSource(property.file).findFunctions(holder.isSet).single()
        return builder.irBlock {
            val owner = irTemporary(bound)
            val call = irCall(isSet)
            call.arguments[0] = irGetField(irGet(owner), field)
            call.arguments[1] = irGetField(irGet(owner), holder.field)
            +call
        }
    }
}
