package com.ioc.compiler

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.ir.builders.irString
import org.jetbrains.kotlin.ir.builders.irVararg
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.platform.TargetPlatform

@OptIn(UnsafeDuringIrConstructionAPI::class)
class IndexIrExtension(
    private val report: String?,
    private val test: Boolean,
    private val multiplatform: Boolean,
    private val messages: MessageCollector,
    private val discovery: (TargetPlatform?) -> Discovery
) : IrGenerationExtension {
    override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
        val found = discovery(pluginContext.platform)
        for (file in moduleFragment.files) {
            file.declarations.filterIsInstance<IrSimpleFunction>()
                .forEach { describe(it, file, pluginContext) }
            if (test) {
                file.declarations.filter { it.hasAnnotation(DEPENDENCY) || it.hasAnnotation(SCREEN) }
                    .forEach { mark(it, file, pluginContext) }
            }
        }
        val injections = Injections(moduleFragment, pluginContext, test, ::error)
        injections.apply()
        injectCalls(moduleFragment, pluginContext, injections)
        if (report != null && !injections.rejectedProviders) {
            Graph(moduleFragment, pluginContext, test, ::error, found).generate(report)
        }
    }

    private fun mark(declaration: IrDeclaration, file: IrFile, context: IrPluginContext) {
        val annotation = annotation(TEST_CODE, file, context)
        context.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement(declaration, annotation)
    }

    private fun injectCalls(moduleFragment: IrModuleFragment, context: IrPluginContext, injections: Injections) {
        val indexed = mutableMapOf<String, IrSimpleFunction>()
        for (file in moduleFragment.files) {
            for (function in file.declarations.filterIsInstance<IrSimpleFunction>()) {
                val origin = function.origin as? IrDeclarationOrigin.GeneratedByPlugin ?: continue
                val key = origin.pluginKey as? FileKey ?: continue
                indexed[key.path] = function
            }
        }
        for (file in moduleFragment.files) {
            val function = indexed[file.fileEntry.name]
            val navigates = multiplatform || report != null || test
            val calls = InjectCalls(context, file, injections, function != null, navigates, ::error)
            file.transformChildrenVoid(calls)
            function?.let { describeCalls(calls.found, file, it, context) }
        }
    }

    private fun describeCalls(
        calls: List<InjectCall>,
        source: IrFile,
        function: IrSimpleFunction,
        context: IrPluginContext
    ) {
        val builder = DeclarationIrBuilder(context, function.symbol)
        val stringType = context.irBuiltIns.stringType
        val annotation = annotation(INDEX_CALLS, function.file, context)
        annotation.arguments[0] = builder.irString(source.packageFqName.asString())
        val texts = { values: List<String> -> builder.irVararg(stringType, values.map { builder.irString(it) }) }
        annotation.arguments[1] = texts(calls.map { it.owner })
        annotation.arguments[2] = texts(calls.map { it.member })
        annotation.arguments[3] = texts(calls.map { it.type })
        annotation.arguments[4] = texts(calls.map { it.qualifier.orEmpty() })
        annotation.arguments[5] = texts(calls.map { if (it.lazy) "lazy" else "" })
        annotation.arguments[6] = texts(calls.map { it.route.orEmpty() })
        annotation.arguments[7] = texts(calls.map { it.values.joinToString(",") })
        annotation.arguments[8] = texts(calls.map { if (it.withoutScreen) "withoutScreen" else "" })
        register(annotation, function, context)
    }

    private fun error(message: String) {
        messages.report(CompilerMessageSeverity.ERROR, message)
    }

    private fun describe(function: IrSimpleFunction, file: IrFile, context: IrPluginContext) {
        val origin = function.origin as? IrDeclarationOrigin.GeneratedByPlugin ?: return
        when (val key = origin.pluginKey) {
            is IndexKey -> describeClass(key, function, file, context)
            is ProviderKey -> describeProvider(key, function, file, context)
        }
    }

    private fun describeProvider(key: ProviderKey, function: IrSimpleFunction, file: IrFile, context: IrPluginContext) {
        val annotation = annotation(INDEX_PROVIDER, file, context)
        val builder = DeclarationIrBuilder(context, function.symbol)
        annotation.arguments[0] = builder.irString(key.name.asString())
        register(annotation, function, context)
    }

    private fun annotation(id: ClassId, file: IrFile, context: IrPluginContext): IrAnnotationImpl {
        val annotationClass = checkNotNull(context.finderForSource(file).findClass(id)).owner
        return IrAnnotationImpl.fromSymbolOwner(
            annotationClass.defaultType,
            annotationClass.constructors.single().symbol
        )
    }

    private fun register(annotation: IrAnnotationImpl, function: IrSimpleFunction, context: IrPluginContext) {
        context.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement(function, annotation)
        function.body = context.irFactory.createBlockBody(function.startOffset, function.endOffset)
    }

    private fun describeClass(key: IndexKey, function: IrSimpleFunction, file: IrFile, context: IrPluginContext) {
        val finder = context.finderForSource(file)
        val type = checkNotNull(finder.findClass(key.type)).owner
        if (injectedFields(type).isEmpty() && !isRoute(type)) {
            function.body = context.irFactory.createBlockBody(function.startOffset, function.endOffset)
            return
        }
        val fields = injectedFields(type).mapNotNull { field ->
            val fieldType = requestedClass(field.type) ?: return@mapNotNull null
            val qualifier = qualifiers(field.correspondingPropertySymbol?.owner, field).firstOrNull()
            return@mapNotNull Triple(
                field.name.asString(),
                checkNotNull(fieldType.classId).asString(),
                qualifier.orEmpty()
            )
        }

        val builder = DeclarationIrBuilder(context, function.symbol)
        val stringType = context.irBuiltIns.stringType
        val annotation = annotation(INDEX_ENTRY, file, context)
        annotation.arguments[0] = builder.irString(key.type.asString())
        annotation.arguments[1] = builder.irVararg(stringType, fields.map { builder.irString(it.first) })
        annotation.arguments[2] = builder.irVararg(stringType, fields.map { builder.irString(it.second) })
        annotation.arguments[3] = builder.irVararg(stringType, fields.map { builder.irString(it.third) })
        val lazyFields = injectedFields(type).filter { isLazy(it.type) }
        annotation.arguments[4] = builder.irVararg(stringType, lazyFields.map { builder.irString(it.name.asString()) })
        register(annotation, function, context)
    }
}
