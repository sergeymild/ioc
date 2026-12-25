package com.ioc

import com.google.testing.compile.JavaFileObjects

import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import javax.tools.JavaFileObject

import com.google.common.truth.Truth.assertAbout
import com.google.testing.compile.JavaSourcesSubject
import com.google.testing.compile.JavaSourcesSubjectFactory.javaSources

/**
 * Created by sergeygolishnikov on 08/08/2017.
 */
@RunWith(JUnit4::class)
class ModuleTests {
    private val metadata = "@Metadata(mv = {1, 1, 15}, bv = {1, 0, 3}, k = 1, d1 = {\"\\u0000\\u0012\\n\\u0002\\u0018\\u0002\\n\\u0002\\u0010\\u0000\\n\\u0002\\b\\u0002\\n\\u0002\\u0018\\u0002\\n\\u0000\\bÆ\\u0002\\u0018\\u00002\\u00020\\u0001B\\u0007\\b\\u0002¢\\u0006\\u0002\\u0010\\u0002J\\b\\u0010\\u0003\\u001a\\u00020\\u0004H\\u0007¨\\u0006\\u0005\"}, d2 = {\"Ltest/Module;\", \"\", \"()V\", \"getCountryService\", \"Ltest/CountryService;\", \"sample_debug\"})"

    @Test
    @Throws(Exception::class)
    fun emptyParams() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public DependencyModel dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static DependencyModel getDependency() { return new DependencyModel(); }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = ModuleClass.getDependency();",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, dependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun emptyParamsMethodInjection() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   private DependencyModel dependency;",
            "   public void setDependency(DependencyModel dependency) {};",
            "   public DependencyModel getDependency() { return null; }",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static DependencyModel getDependency() { return new DependencyModel(); }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.setDependency(ModuleClass.getDependency());",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, dependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun targetAsParam() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public DependencyModel dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static DependencyModel getDependency(Activity activity) { return new DependencyModel(); }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = provideDependencyModel(target);",
            "   }",
            "",
            "   private static final DependencyModel provideDependencyModel(@NonNull final Activity target) {",
            "       DependencyModel dependencyModel = ModuleClass.getDependency(target);",
            "       return dependencyModel;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, dependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun targetAsParamMethodInjection() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   private DependencyModel dependency;",
            "   public void setDependency(DependencyModel dep) {};",
            "   public DependencyModel getDependency() { return null; }",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static DependencyModel getDependency(Activity activity) { return new DependencyModel(); }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.setDependency(provideDependencyModel(target));",
            "   }",
            "",
            "   private static final DependencyModel provideDependencyModel(@NonNull final Activity target) {",
            "       DependencyModel dependencyModel = ModuleClass.getDependency(target);",
            "       return dependencyModel;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, dependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun targetAndDependencyAsParam() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static ParentDependency getDependency(Activity activity, DependencyModel dependency) { return new ParentDependency(); }",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = provideParentDependency(target);",
            "   }",
            "",
            "   private static final ParentDependency provideParentDependency(@NonNull final Activity target) {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       ParentDependency parentDependency = ModuleClass.getDependency(target, dependencyModel);",
            "       return parentDependency;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, parentDependencyFile, dependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun targetAndDependencyAsParamMethodInjection() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   private ParentDependency dependency;",
            "   public void setDependency(ParentDependency dep) {};",
            "   public ParentDependency getDependency() { return null; }",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static ParentDependency getDependency(Activity activity, DependencyModel dependency) { return new ParentDependency(); }",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.setDependency(provideParentDependency(target));",
            "   }",
            "",
            "   private static final ParentDependency provideParentDependency(@NonNull final Activity target) {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       ParentDependency parentDependency = ModuleClass.getDependency(target, dependencyModel);",
            "       return parentDependency;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, parentDependencyFile, dependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun TargetInDependencyOfParentDependencyAsParam() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static ParentDependency getDependency(Activity activity, DependencyModel dependency) { return new ParentDependency(); }",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class DependencyModel {",
            "   @Inject",
            "   public DependencyModel(Activity activity) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = provideParentDependency(target);",
            "   }",
            "",
            "   private static final ParentDependency provideParentDependency(@NonNull final Activity target) {",
            "       DependencyModel dependencyModel = new DependencyModel(target);",
            "       ParentDependency parentDependency = ModuleClass.getDependency(target, dependencyModel);",
            "       return parentDependency;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, parentDependencyFile, dependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun TargetInDependencyOfParentDependencyAsParamMethodInjection() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   private ParentDependency dependency;",
            "   public void setDependency(ParentDependency dep) {};",
            "   public ParentDependency getDependency() { return null; }",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static ParentDependency getDependency(Activity activity, DependencyModel dependency) { return new ParentDependency(); }",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class DependencyModel {",
            "   @Inject",
            "   public DependencyModel(Activity activity) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.setDependency(provideParentDependency(target));",
            "   }",
            "",
            "   private static final ParentDependency provideParentDependency(@NonNull final Activity target) {",
            "       DependencyModel dependencyModel = new DependencyModel(target);",
            "       ParentDependency parentDependency = ModuleClass.getDependency(target, dependencyModel);",
            "       return parentDependency;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, parentDependencyFile, dependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonAsDependency() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency @Singleton",
            "   public static ParentDependency getDependency() { return new ParentDependency(); }",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = Ioc.getSingleton(ParentDependency.class);",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonAsDependencyMethodInjection() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   private ParentDependency dependency;",
            "   public void setDependency(ParentDependency dep) {};",
            "   public ParentDependency getDependency() { return null; }",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency @Singleton",
            "   public static ParentDependency getDependency() { return new ParentDependency(); }",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.setDependency(Ioc.getSingleton(ParentDependency.class));",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonWithArgumentsAsDependency() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency @Singleton",
            "   public static ParentDependency getDependency(DependencyModel dependency) { return new ParentDependency(); }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ParentDependencySingleton",
            "package test;",
            "",
            importKeepAnnotation,
            importProvider,
            "",
            "@Keep",
            "public final class ParentDependencySingleton implements Provider<ParentDependency> {",
            "",
            "   public final ParentDependency get() {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       return ModuleClass.getDependency(dependencyModel);",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, dependencyFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonWithArgumentsAsDependencyInActivity() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency @Singleton",
            "   public static ParentDependency getDependency(DependencyModel dependency) { return new ParentDependency(); }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = Ioc.getSingleton(ParentDependency.class);",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, dependencyFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonAndArgumentsAsDependencyInActivity() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static ParentDependency getParentDependency(DependencyModel dependency, Dependency2 dependency2) { return new ParentDependency(); }",
            "   @Dependency",
            "   public static DependencyModel getDependency() { return new DependencyModel(); }",
            "   @Dependency @Singleton",
            "   public static Dependency2 getDependency2() { return new Dependency2(); }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val dependencyFile2 = JavaFileObjects.forSourceLines("test.Dependency2",
            "package test;",
            "",
            "public class Dependency2 {",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = provideParentDependency();",
            "   }",
            "",
            "   public static final ParentDependency provideParentDependency() {",
            "       DependencyModel dependencyModel = ModuleClass.getDependency();",
            "       ParentDependency parentDependency = ModuleClass.getParentDependency(dependencyModel,Ioc.getSingleton(Dependency2.class));",
            "       return parentDependency;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, dependencyFile, dependencyFile2, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun preferMethodOverEmptyConstructor() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Dependency",
            "   public static ParentDependency getParentDependency() { return new ParentDependency(); }",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = ModuleClass.getParentDependency();",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun preferMethodOverEmptyConstructorInSingleton() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleClass",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            "",
            "public class ModuleClass {",
            "",
            "   @Singleton",
            "   @Dependency",
            "   public static ParentDependency getParentDependency(DependencyModel dependency) { return new ParentDependency(); }",
            "   @Dependency",
            "   public static DependencyModel dependency() { return null; }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            "public class ParentDependency {",
            "   public ParentDependency() {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ParentDependencySingleton",
            "package test;",
            "",
            importKeepAnnotation,
            importProvider,
            "",
            "@Keep",
            "public final class ParentDependencySingleton implements Provider<ParentDependency> {",
            "",
            "   public final ParentDependency get() {",
            "       DependencyModel dependencyModel = ModuleClass.dependency();",
            "       return ModuleClass.getParentDependency(dependencyModel);",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, dependencyFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonFromClass() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class ParentDependency {",
            "   @Inject",
            "   public ParentDependency(DependencyModel dependency) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ParentDependencySingleton",
            "package test;",
            "",
            importKeepAnnotation,
            importProvider,
            "",
            "@Keep",
            "public final class ParentDependencySingleton implements Provider<ParentDependency> {",
            "",
            "   public final ParentDependency get() {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       return new ParentDependency(dependencyModel);",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, dependencyFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonFromClass2() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class ParentDependency {",
            "   @Inject",
            "   public ParentDependency(DependencyModel dependency) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = Ioc.getSingleton(ParentDependency.class);",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, dependencyFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonFromClass2MethodInjectionSingleton() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   private ParentDependency dependency;",
            "   public void setDependency(ParentDependency dep) {};",
            "   public ParentDependency getDependency() { return null; }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class ParentDependency {",
            "   @Inject",
            "   public ParentDependency(DependencyModel dependency) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ParentDependencySingleton",
            "package test;",
            "",
            importKeepAnnotation,
            importProvider,
            "",
            "@Keep",
            "public final class ParentDependencySingleton implements Provider<ParentDependency> {",
            "",
            "   public final ParentDependency get() {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       return new ParentDependency(dependencyModel);",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, dependencyFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonFromClass2MethodInjection() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   private ParentDependency dependency;",
            "   public void setDependency(ParentDependency dep) {};",
            "   public ParentDependency getDependency() { return null; }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class ParentDependency {",
            "   @Inject",
            "   public ParentDependency(DependencyModel dependency) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.setDependency(Ioc.getSingleton(ParentDependency.class));",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, dependencyFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonFromClass3() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val singletonFile = JavaFileObjects.forSourceLines("test.Singleton2",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class Singleton2 {",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class ParentDependency {",
            "   @Inject",
            "   public ParentDependency(DependencyModel dependency, Singleton2 singleton2) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ParentDependencySingleton",
            "package test;",
            "",
            importKeepAnnotation,
            importIoc,
            importProvider,
            "",
            "@Keep",
            "public final class ParentDependencySingleton implements Provider<ParentDependency> {",
            "",
            "   public final ParentDependency get() {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       return new ParentDependency(dependencyModel,Ioc.getSingleton(Singleton2.class));",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, dependencyFile, singletonFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun onlyOneSingleton() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "   @Inject",
            "   public ParentDependency oneMoreDependency;",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val singletonFile = JavaFileObjects.forSourceLines("test.Singleton2",
            "package test;",
            "",
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class Singleton2 {",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class ParentDependency {",
            "   @Inject",
            "   public ParentDependency(DependencyModel dependency, Singleton2 singleton2) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ParentDependencySingleton",
            "package test;",
            "",
            importKeepAnnotation,
            importIoc,
            importProvider,
            "",
            "@Keep",
            "public final class ParentDependencySingleton implements Provider<ParentDependency> {",
            "",
            "   public final ParentDependency get() {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       return new ParentDependency(dependencyModel,Ioc.getSingleton(Singleton2.class));",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, dependencyFile, singletonFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonFromClass4() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public ParentDependency dependency;",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val singletonFile = JavaFileObjects.forSourceLines("test.Singleton2",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class Singleton2 {",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class ParentDependency {",
            "   @Inject",
            "   public ParentDependency(DependencyModel dependency, Singleton2 singleton2) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.dependency = provideParentDependency();",
            "   }",
            "",
            "   public static final ParentDependency provideParentDependency() {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       ParentDependency parentDependency = new ParentDependency(dependencyModel,Ioc.getSingleton(Singleton2.class));",
            "       return parentDependency;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, dependencyFile, singletonFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun singletonFromClass4MethodInjection() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   private ParentDependency dependency;",
            "   public void setDependency(ParentDependency dep) {};",
            "   public ParentDependency getDependency() { return null; }",
            "}")

        val dependencyFile = JavaFileObjects.forSourceLines("test.DependencyModel",
            "package test;",
            "",
            "public class DependencyModel {",
            "   public DependencyModel() {}",
            "}")

        val singletonFile = JavaFileObjects.forSourceLines("test.Singleton2",
            "package test;",
            "",
            importInjectAnnotation,
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class Singleton2 {",
            "}")

        val parentDependencyFile = JavaFileObjects.forSourceLines("test.ParentDependency",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class ParentDependency {",
            "   @Inject",
            "   public ParentDependency(DependencyModel dependency, Singleton2 singleton2) {}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.setDependency(provideParentDependency());",
            "   }",
            "",
            "   public static final ParentDependency provideParentDependency() {",
            "       DependencyModel dependencyModel = new DependencyModel();",
            "       ParentDependency parentDependency = new ParentDependency(dependencyModel,Ioc.getSingleton(Singleton2.class));",
            "       return parentDependency;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf<JavaFileObject>(activityFile, dependencyFile, singletonFile, parentDependencyFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun correctParamInjection() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public GetCountryService service;",
            "}")

        val retrofitFile = JavaFileObjects.forSourceLines("test.Retrofit",
            "package test;",
            "",
            "public class Retrofit {",
            "}")

        val countryServiceFile = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            "public interface CountryService {",
            "}")

        val getCountryServiceFile = JavaFileObjects.forSourceLines("test.GetCountryService",
            "package test;",
            "",
            importSingletonAnnotation,
            "",
            "@Singleton",
            "public class GetCountryService {",
            "   GetCountryService(CountryService countryService) {}",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public class ModuleFile {",
            "   @Dependency",
            "   public static CountryService getService(Retrofit retrofit) {return null;}",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.GetCountryServiceSingleton",
            "package test;",
            "",
            importKeepAnnotation,
            importProvider,
            "",
            "@Keep",
            "public final class GetCountryServiceSingleton implements Provider<GetCountryService> {",
            "",
            "   public final GetCountryService get() {",
            "       Retrofit retrofit = new Retrofit();",
            "       CountryService countryService = ModuleFile.getService(retrofit);",
            "       return new GetCountryService(countryService);",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf<JavaFileObject>(activityFile, retrofitFile, countryServiceFile, getCountryServiceFile, moduleFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun interfaceModules() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "}")

        val countryServiceFile = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            "public interface CountryService {",
            "}")

        val countryServiceImplementation = JavaFileObjects.forSourceLines("test.CountryServiceImplementation",
            "package test;",

            "public class CountryServiceImplementation implements CountryService {",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "interface ModuleFile {",
            "   @Dependency",
            "   public CountryService getService(CountryServiceImplementation implementation);",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = new CountryServiceImplementation();",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, countryServiceImplementation, countryServiceFile, moduleFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun abstractModules() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "   @Inject",
            "   public DependencyService dependencyService;",
            "}")

        val countryServiceFile = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            "public interface CountryService {",
            "}")

        val dependencyService = JavaFileObjects.forSourceLines("test.DependencyService",
            "package test;",
            "",
            "public class DependencyService {",
            "}")

        val countryServiceImplementation = JavaFileObjects.forSourceLines("test.CountryServiceImplementation",
            "package test;",

            "public class CountryServiceImplementation implements CountryService {",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            "",
            "public abstract class ModuleFile {",
            "   @Dependency",
            "   @Singleton",
            "   public abstract CountryService getService(CountryServiceImplementation implementation);",
            "   @Dependency",
            "   public abstract DependencyService getDependencyService();",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = Ioc.getSingleton(CountryServiceImplementation.class);",
            "       target.dependencyService = new DependencyService();",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, dependencyService, countryServiceImplementation, countryServiceFile, moduleFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun simpleAbstractModules() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "}")

        val countryServiceFile = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            "public interface CountryService {",
            "}")

        val countryServiceImplementation = JavaFileObjects.forSourceLines("test.CountryServiceImplementation",
            "package test;",

            "public class CountryServiceImplementation implements CountryService {",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public abstract class ModuleFile {",
            "   @Dependency",
            "   public abstract CountryService getService(CountryServiceImplementation implementation);",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = new CountryServiceImplementation();",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, countryServiceImplementation, countryServiceFile, moduleFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun failNotReturnImplementation() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "   @Inject",
            "   public DependencyService dependencyService;",
            "}")

        val countryServiceFile = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            "public interface CountryService {",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public abstract class ModuleFile {",
            "   @Dependency",
            "   public abstract CountryService getService();",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, countryServiceFile, moduleFile))
            .processedWith(IProcessor())
            .failsToCompile()
            .withErrorContaining("ModuleFile.getService() returns test.CountryService which is interface also must contain implementation as parameter")
            .`in`(moduleFile)
            .onLine(7)
    }

    @Test
    @Throws(Exception::class)
    fun abstractMethodWithReturnImplementation() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "}")

        val countryServiceFile = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            "public class CountryService {",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public interface ModuleFile {",
            "   @Dependency",
            "   public CountryService getService();",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = new CountryService();",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, countryServiceFile, moduleFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun failPassInterfaceAsParameter() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "   @Inject",
            "   public DependencyService dependencyService;",
            "}")

        val countryServiceFile = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            "public interface CountryService {",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public abstract class ModuleFile {",
            "   @Dependency",
            "   public abstract CountryService getService(CountryService service);",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, countryServiceFile, moduleFile))
            .processedWith(IProcessor())
            .failsToCompile()
            .withErrorContaining("ModuleFile.getService(test.CountryService) returns test.CountryService which is interface also contains interface as parameter must be implementation")
            .`in`(moduleFile)
            .onLine(7)
    }

    @Test
    @Throws(Exception::class)
    fun methodMustBeStatic() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            importQualifierAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   @Named(\"named\")",
            "   public String serviceName;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            importQualifierAnnotation,
            "",
            "public abstract class ModuleFile {",
            "   @Dependency",
            "   @Qualifier(\"named\")",
            "   public String getServiceName() { return \"some name\"; }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile))
            .processedWith(IProcessor())
            .failsToCompile()
            .withErrorContaining("ModuleFile.getServiceName() is annotated with @Dependency must be static and public")
            .`in`(moduleFile)
            .onLine(9)
    }

    @Test
    @Throws(Exception::class)
    fun injectStringFromModuleMethod() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            importQualifierAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   @Qualifier(\"named\")",
            "   public String serviceName;",
            "   @Inject",
            "   public Service service;",
            "}")

        val service = JavaFileObjects.forSourceLines("test.Service",
            "package test;",
            "",
            importInjectAnnotation,
            importQualifierAnnotation,
            "",
            "public class Service {",
            "   Service(@Qualifier(\"named\") String serviceName) {}",
            "",
            "   @Inject",
            "   @Qualifier(\"named\")",
            "   public String serviceName;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            importQualifierAnnotation,
            "",
            "public class ModuleFile {",
            "   @Dependency",
            "   @Qualifier(\"named\")",
            "   public static String getServiceName() { return \"some name\"; }",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "import java.lang.String;",
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.serviceName = ModuleFile.getServiceName();",
            "       target.service = provideService();",
            "   }",
            "",
            "   public static final Service provideService() {",
            "       String string = ModuleFile.getServiceName();",
            "       Service service = new Service(string);",
            "       return service;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, service, moduleFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun injectIntegerFromModuleMethod() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            importQualifierAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   @Qualifier(\"named\")",
            "   public Integer serviceNumber;",
            "   @Inject",
            "   public Service service;",
            "}")

        val service = JavaFileObjects.forSourceLines("test.Service",
            "package test;",
            "",
            importInjectAnnotation,
            importQualifierAnnotation,
            "",
            "public class Service {",
            "   Service(@Qualifier(\"named\") Integer serviceNumber) {}",
            "",
            "   @Inject",
            "   @Qualifier(\"named\")",
            "   public Integer serviceNumber;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            importQualifierAnnotation,
            "",
            "public class ModuleFile {",
            "   @Dependency",
            "   @Qualifier(\"named\")",
            "   public static Integer getServiceName() { return 10; }",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "import java.lang.Integer;",
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.serviceNumber = ModuleFile.getServiceName();",
            "       target.service = provideService();",
            "   }",
            "",
            "   public static final Service provideService() {",
            "       Integer integer = ModuleFile.getServiceName();",
            "       Service service = new Service(integer);",
            "       return service;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, service, moduleFile))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun nestedModule() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "",
            "   @Inject",
            "   public String someString;",
            "}")

        val countryService = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class CountryService {}")

        val moduleFile = JavaFileObjects.forSourceLines("test.ModuleFile",
            "package test;",
            "",
            importDependencyAnnotation,
            "",
            "public abstract class ModuleFile {",
            "   public abstract static class NestedModule {",
            "       @Dependency",
            "       public abstract CountryService getService();",
            "       @Dependency",
            "       public static String getString() { return null; };",
            "   }",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = new CountryService();",
            "       target.someString = ModuleFile.NestedModule.getString();",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, countryService))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun kotlinModuleInField() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "}")

        val countryService = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class CountryService {}")

        val moduleFile = JavaFileObjects.forSourceLines("test.Module",
            "package test;",
            "",
            importDependencyAnnotation,
            importKotlinMetadataAnnotation,
            "",
            metadata,
            "public final class Module {",
            "   public static final Module INSTANCE;",
            "   @Dependency",
            "   public final CountryService getCountryService() { return new CountryService(); }",
            "",
            "   static {",
            "     Module var0 = new Module();",
            "     INSTANCE = var0;",
            "   }",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = Module.INSTANCE.getCountryService();",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, countryService))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun namedStringModuleProviderWithMethod() {

        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            """
                package test;
                $importInjectAnnotation
                import $named;
                public class Activity {
                    @Inject
                    @Qualifier("share_with")
                    String shareLink;
                }
            """.trimIndent())

        val module = JavaFileObjects.forSourceLines("test.Module",
            """
                package test;
                import $dependency;
                import $named;
                $importKotlinMetadataAnnotation
                import strings.StringProvider;
                $metadata
                public final class Module {
                    public static final Module INSTANCE;
                
                    @Dependency
                    @Qualifier("share_with")
                    public final String shareLink(StringProvider provider) { return null; };
                    
                    static {
                        Module var0 = new Module();
                        INSTANCE = var0;
                    }
                }
            """.trimIndent())

        val stringProvider = JavaFileObjects.forSourceLines("strings.StringProvider",
            """
                package strings;
                public class StringProvider {}
            """.trimIndent())

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            """
                package test;

                $importKeepAnnotation
                $importNonNullAnnotation
                import java.lang.String;
                import strings.StringProvider;
                
                @Keep
                public final class ActivityInjector {
                  @Keep
                  public static final void inject(@NonNull final Activity target) {
                    target.shareLink = provideString();
                  }
                
                  public static final String provideString() {
                    StringProvider stringProvider = new StringProvider();
                    String string = Module.INSTANCE.shareLink(stringProvider);
                    return string;
                  }
                }
            """.trimIndent()
        )

        assertAbout(javaSources())
            .that(listOf(activityFile, module, stringProvider))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun kotlinModuleInFieldWithParameter() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryService service;",
            "}")

        val countryService = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class CountryService {}")

        val countryRepository = JavaFileObjects.forSourceLines("test.CountryRepository",
            "package test;",
            "",
            "public class CountryRepository {",
            "   CountryRepository() {}",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.Module",
            "package test;",
            "",
            importDependencyAnnotation,
            importKotlinMetadataAnnotation,
            "",
            "$metadata",
            "public final class Module {",
            "   public static final Module INSTANCE;",
            "   @Dependency",
            "   public final CountryService getCountryService(CountryRepository repository) { return new CountryService(); }",
            "",
            "   static {",
            "     Module var0 = new Module();",
            "     INSTANCE = var0;",
            "   }",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = provideCountryService();",
            "   }",
            "",
            "   public static final CountryService provideCountryService() {",
            "       CountryRepository countryRepository = new CountryRepository();",
            "       CountryService countryService = Module.INSTANCE.getCountryService(countryRepository);",
            "       return countryService;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, countryRepository, countryService))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun kotlinModuleInConstructor() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryProvider service;",
            "}")

        val countryService = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "public class CountryService {}")

        val countryProvider = JavaFileObjects.forSourceLines("test.CountryProvider",
            "package test;",
            "",
            "public class CountryProvider {",
            "   CountryProvider(CountryService service) {}",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.Module",
            "package test;",
            "",
            importDependencyAnnotation,
            importKotlinMetadataAnnotation,
            "",
            "$metadata",
            "public final class Module {",
            "   public static final Module INSTANCE;",
            "   @Dependency",
            "   public final CountryService getCountryService() { return new CountryService(); }",
            "",
            "   static {",
            "     Module var0 = new Module();",
            "     INSTANCE = var0;",
            "   }",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = provideCountryProvider();",
            "   }",
            "",
            "   public static final CountryProvider provideCountryProvider() {",
            "       CountryService countryService = Module.INSTANCE.getCountryService();",
            "       CountryProvider countryProvider = new CountryProvider(countryService);",
            "       return countryProvider;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, countryProvider, countryService))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun kotlinModuleInConstructorWithParameters() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public CountryProvider service;",
            "}")

        val countryService = JavaFileObjects.forSourceLines("test.CountryService",
            "package test;",
            "public class CountryService {}")

        val countryRepository = JavaFileObjects.forSourceLines("test.CountryRepository",
            "package test;",
            "",
            "public class CountryRepository {",
            "   CountryRepository() {}",
            "}")

        val countryProvider = JavaFileObjects.forSourceLines("test.CountryProvider",
            "package test;",
            "",
            "public class CountryProvider {",
            "   CountryProvider(CountryService service) {}",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.Module",
            "package test;",
            "",
            importDependencyAnnotation,
            importKotlinMetadataAnnotation,
            "",
            "$metadata",
            "public final class Module {",
            "   public static final Module INSTANCE;",
            "   @Dependency",
            "   public final CountryService getCountryService(CountryRepository arg0) { return new CountryService(); }",
            "",
            "   static {",
            "     Module var0 = new Module();",
            "     INSTANCE = var0;",
            "   }",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.service = provideCountryProvider();",
            "   }",
            "",
            "   public static final CountryProvider provideCountryProvider() {",
            "       CountryRepository countryRepository = new CountryRepository();",
            "       CountryService countryService = Module.INSTANCE.getCountryService(countryRepository);",
            "       CountryProvider countryProvider = new CountryProvider(countryService);",
            "       return countryProvider;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, countryProvider, countryRepository, countryService))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    @Throws(Exception::class)
    fun kotlinModuleSingletonParameter() {
        val activityFile = JavaFileObjects.forSourceLines("test.Activity",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public class Activity {",
            "",
            "   @Inject",
            "   public Factory fy;",
            "}")

        val singletonParameter = JavaFileObjects.forSourceLines("test.SingletonParameter",
            "package test;",
            importSingletonAnnotation,
            "@Singleton",
            "public class SingletonParameter {}")

        val countryProvider = JavaFileObjects.forSourceLines("test.CountryProvider",
            "package test;",
            "",
            "public class CountryProvider {",
            "   CountryProvider(SingletonParameter sp) {}",
            "}")

        val searchEngineService = JavaFileObjects.forSourceLines("test.SearchEngineService",
            "package test;",
            "",
            "public class SearchEngineService {",
            "}")

        val factory = JavaFileObjects.forSourceLines("test.Factory",
            "package test;",


            "public class Factory {",
            "   Factory(SearchEngineService s) {}",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.Module",
            "package test;",
            "",
            importDependencyAnnotation,
            importKotlinMetadataAnnotation,
            "",
            "$metadata",
            "public final class Module {",
            "   public static final Module INSTANCE;",
            "   @Dependency",
            "   public final CountryProvider getCountryService(SingletonParameter arg0) { return null; }",
            "",
            "   static {",
            "     Module var0 = new Module();",
            "     INSTANCE = var0;",
            "   }",
            "}")

        val suggestionModule = JavaFileObjects.forSourceLines("test.SuggestionModule",
            "package test;",
            "",
            importDependencyAnnotation,
            importKotlinMetadataAnnotation,
            "",
            "$metadata",
            "public final class SuggestionModule {",
            "   public static final SuggestionModule INSTANCE;",
            "   @Dependency",
            "   public final SearchEngineService getSearchEngineService(CountryProvider arg0) { return null; }",
            "",
            "   static {",
            "     SuggestionModule var0 = new SuggestionModule();",
            "     INSTANCE = var0;",
            "   }",
            "}")

        val injectedFile = JavaFileObjects.forSourceLines("test.ActivityInjector",
            "package test;",
            "",
            importKeepAnnotation,
            importNonNullAnnotation,
            importIoc,
            "",
            "@Keep",
            "public final class ActivityInjector {",
            "",
            "   @Keep",
            "   public static final void inject(@NonNull final Activity target) {",
            "       target.fy = provideFactory();",
            "   }",
            "",
            "   public static final Factory provideFactory() {",
            "       CountryProvider countryProvider = Module.INSTANCE.getCountryService(Ioc.getSingleton(SingletonParameter.class));",
            "       SearchEngineService searchEngineService = SuggestionModule.INSTANCE.getSearchEngineService(countryProvider);",
            "       Factory factory = new Factory(searchEngineService);",
            "       return factory;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(activityFile, moduleFile, factory, suggestionModule, searchEngineService, singletonParameter, countryProvider))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(injectedFile)
    }

    @Test
    fun genericTest() {
        val exampleInterface = JavaFileObjects.forSourceLines("test.ExampleInterface",
            "package test;",
            "",
            "interface ExampleInterface {",
            "}")

        val parentFile = JavaFileObjects.forSourceLines("test.Parent",
            "package test;",
            "",
            importInjectAnnotation,
            "",
            "public abstract class Parent <T extends ExampleInterface> {",
            "   @Inject",
            "   public String exampleString;",
            "}")

        val childFile = JavaFileObjects.forSourceLines("test.Child",
            "package test;",
            "",
            importInjectAnnotation,
            importList,
            "",
            "public abstract class Child <T extends ExampleInterface> extends Parent<T> {",
            "   @Inject",
            "   public List<String> exampleList;",
            "}")

        val moduleFile = JavaFileObjects.forSourceLines("test.Module",
            "package test;",
            "",
            importDependencyAnnotation,
            importSingletonAnnotation,
            importKotlinMetadataAnnotation,
            importList,
            "",
            "$metadata",
            "public final class Module {",
            "   public static final Module INSTANCE;",
            "   @Dependency",
            "   @Singleton",
            "   public final String provideExampleDependencyString() { return null; }",
            "   @Dependency",
            "   @Singleton",
            "   public final List<String> provideExampleDependencyList() { return null; }",
            "",
            "   static {",
            "     Module var0 = new Module();",
            "     INSTANCE = var0;",
            "   }",
            "}")

        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(moduleFile, exampleInterface, parentFile, childFile))
            .processedWith(IProcessor())
            .failsToCompile()
            .withErrorContaining("Singleton with generic types doesn't support")
            .`in`(childFile)
            .onLine(8)
    }

    @Test
    fun scanAnnotationWithoutDependencyOnModuleMethod() {
        val firstInterface = JavaFileObjects.forSourceLines("test.FirstInterface", """
            package test;
            public class FirstInterface {}
        """.trimIndent())

        val classForScan = JavaFileObjects.forSourceLines("test.ClassForScan", """
            package test;
            
            $importInjectAnnotation

            public class ClassForScan {
                @Inject
                public FirstInterface firstInterface;
            }
        """.trimIndent())

        val module = JavaFileObjects.forSourceLines("test.Module", """
            package test;
            
            $importScanAnnotation

            public interface Module {
                @Scan
                ClassForScan classForScan();
            }
        """.trimIndent())

        val injectFile = JavaFileObjects.forSourceLines("test.ClassForScanInjector", """
            package test;
            
            $importKeepAnnotation
            $importNonNullAnnotation

            @Keep
            public final class ClassForScanInjector {
                @Keep
                public static final void inject(@NonNull final ClassForScan target) {
                    target.firstInterface = new FirstInterface();
                }
            }
        """.trimIndent())


        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(firstInterface, classForScan, module))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and()
            .generatesSources(injectFile)
    }

    @Test
    fun failFindDependencyWithOnlyScanAnnotationWithoutDependencyOnModuleMethod() {
        val firstInterface = JavaFileObjects.forSourceLines("test.FirstInterface", """
            package test;
            public class FirstInterface {}
        """.trimIndent())

        val classForScan = JavaFileObjects.forSourceLines("test.ClassForScan", """
            package test;
            
            $importInjectAnnotation

            public class ClassForScan {
                private ClassForScan() {}
            
                @Inject
                public FirstInterface firstInterface;
            }
        """.trimIndent())

        val activity = JavaFileObjects.forSourceLines("test.Activity", """
            package test;
            
            $importInjectAnnotation
            
            public class Activity {
                @Inject
                public ClassForScan classForScan;
            }
        """.trimIndent())

        val module = JavaFileObjects.forSourceLines("test.Module", """
            package test;
            
            $importScanAnnotation

            public interface Module {
                @Scan
                ClassForScan classForScan();
            }
        """.trimIndent())


        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(firstInterface, classForScan, module, activity))
            .processedWith(IProcessor())
            .failsToCompile()
            .withErrorContaining("Cant find suitable constructors test.ClassForScan")
            .`in`(classForScan)
            .onLine(6)
    }

    @Test
    fun findDependencyWithOnlyScanAnnotationWithoutDependencyOnModuleMethod() {
        val firstInterface = JavaFileObjects.forSourceLines("test.FirstInterface", """
            package test;
            public class FirstInterface {}
        """.trimIndent())

        val classForScan = JavaFileObjects.forSourceLines("test.ClassForScan", """
            package test;
            
            $importInjectAnnotation

            public class ClassForScan {
                private ClassForScan() {}
            
                @Inject
                public FirstInterface firstInterface;
            }
        """.trimIndent())

        val activity = JavaFileObjects.forSourceLines("test.Activity", """
            package test;
            
            $importInjectAnnotation
            
            public class Activity {
                @Inject
                public ClassForScan classForScan;
            }
        """.trimIndent())

        val module = JavaFileObjects.forSourceLines("test.Module", """
            package test;
            
            $importScanAnnotation
            $importDependencyAnnotation

            public class Module {
                @Scan
                @Dependency
                static ClassForScan classForScan() { return null; };
            }
        """.trimIndent())


        val injectFile = JavaFileObjects.forSourceLines("test.ClassForScanInjector", """
            package test;
            
            $importKeepAnnotation
            $importNonNullAnnotation

            @Keep
            public final class ClassForScanInjector {
                @Keep
                public static final void inject(@NonNull final ClassForScan target) {
                    target.firstInterface = new FirstInterface();
                }
            }
        """.trimIndent())


        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(firstInterface, classForScan, activity, module))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and()
            .generatesSources(injectFile)
    }

    @Test
    fun findDependencyWithOnlyScanAnnotationWithoutDependencyOnModuleMethod2() {
        val firstInterface = JavaFileObjects.forSourceLines("test.FirstInterface", """
            package test;
            public class FirstInterface {}
        """.trimIndent())

        val classForScan = JavaFileObjects.forSourceLines("test.ClassForScan", """
            package test;
            
            $importInjectAnnotation

            public class ClassForScan {
                private ClassForScan() {}
            
                @Inject
                public FirstInterface firstInterface;
            }
        """.trimIndent())

        val activity = JavaFileObjects.forSourceLines("test.Activity", """
            package test;
            
            $importInjectAnnotation
            
            public class Activity {
                @Inject
                public ClassForScan classForScan;
            }
        """.trimIndent())

        val module = JavaFileObjects.forSourceLines("test.Module", """
            package test;
            
            $importScanAnnotation
            $importDependencyAnnotation

            public class Module {
                @Scan
                @Dependency
                static ClassForScan classForScan() { return null; };
            }
        """.trimIndent())


        val injectFile = JavaFileObjects.forSourceLines("test.ActivityInjector", """
            package test;
            
            $importKeepAnnotation
            $importNonNullAnnotation

            @Keep
            public final class ActivityInjector {
                @Keep
                public static final void inject(@NonNull final Activity target) {
                    target.classForScan = Module.classForScan();
                }
            }
        """.trimIndent())


        assertAbout<JavaSourcesSubject, Iterable<JavaFileObject>>(javaSources())
            .that(listOf(firstInterface, classForScan, activity, module))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and()
            .generatesSources(injectFile)
    }

    private val moOuterMetadata = "@Metadata(mv = {2, 5, 0}, k = 1, xi = 48, d1 = {\"\\u0000\\f\\n\\u0002\\u0018\\u0002\\n\\u0002\\u0010\\u0000\\n\\u0002\\b\\u0004\\b&\\u0018\\u0000 \\u00042\\u00020\\u0001:\\u0001\\u0004B\\u0007\\u00a2\\u0006\\u0004\\b\\u0002\\u0010\\u0003\\u00a8\\u0006\\u0005\"}, d2 = {\"Lcom/ioc/Mo;\", \"\", \"<init>\", \"()V\", \"Companion\", \"withtests\"})"
    private val moCompanionMetadata = "@Metadata(mv = {2, 5, 0}, k = 1, xi = 48, d1 = {\"\\u0000\\u001a\\n\\u0002\\u0018\\u0002\\n\\u0002\\u0010\\u0000\\n\\u0002\\b\\u0003\\n\\u0002\\u0018\\u0002\\n\\u0002\\u0018\\u0002\\n\\u0002\\u0018\\u0002\\n\\u0000\\b\\u0086\\u0003\\u0018\\u00002\\u00020\\u0001B\\t\\b\\u0002\\u00a2\\u0006\\u0004\\b\\u0002\\u0010\\u0003J\\u0010\\u0010\\u0004\\u001a\\u00020\\u0005H\\u0007b\\u0002\\b\\u0006b\\u0002\\b\\u0007\\u00a8\\u0006\\b\"}, d2 = {\"Lcom/ioc/Mo\$Companion;\", \"\", \"<init>\", \"()V\", \"pr\", \"Lcom/ioc/ApplicationConfigProvider;\", \"Lkotlin/jvm/JvmStatic;\", \"Lcom/ioc/Dependency;\", \"withtests\"})"

    private val moActivity = JavaFileObjects.forSourceLines("test.Activity", """
        package test;

        $importInjectAnnotation

        public class Activity {
            @Inject
            public DependencyModel dependency;
        }
    """.trimIndent())

    private val moDependency = JavaFileObjects.forSourceLines("test.DependencyModel", """
        package test;
        public class DependencyModel {}
    """.trimIndent())

    private fun moModule(outerProvider: String, companionProvider: String = "") = JavaFileObjects.forSourceLines("test.Mo", """
        package test;

        $importDependencyAnnotation
        $importKotlinMetadataAnnotation

        $moOuterMetadata
        public abstract class Mo {
            public static final Mo.Companion Companion = null;

            $outerProvider

            $moCompanionMetadata
            public static final class Companion {
                private Companion() {}

                @Dependency
                public final DependencyModel pr() { return null; }

                $companionProvider
            }
        }
    """.trimIndent())

    private val moInjector = JavaFileObjects.forSourceLines("test.ActivityInjector", """
        package test;

        $importKeepAnnotation
        $importNonNullAnnotation

        @Keep
        public final class ActivityInjector {
            @Keep
            public static final void inject(@NonNull final Activity target) {
                target.dependency = Mo.pr();
            }
        }
    """.trimIndent())

    @Test
    fun jvmStaticCompanionProvider() {
        assertAbout(javaSources())
            .that(listOf(moActivity, moModule("@Dependency public static final DependencyModel pr() { return null; }"), moDependency))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(moInjector)
    }

    @Test
    fun companionProviderWithoutJvmStatic() {
        assertAbout(javaSources())
            .that(listOf(moActivity, moModule(""), moDependency))
            .processedWith(IProcessor())
            .failsToCompile()
            .withErrorContaining("Companion.pr() is annotated with @Dependency must be static and public")
    }

    @Test
    fun companionProviderDuplicatingAnotherStaticProvider() {
        assertAbout(javaSources())
            .that(listOf(moActivity, moModule("@Dependency public static final DependencyModel other() { return null; }"), moDependency))
            .processedWith(IProcessor())
            .failsToCompile()
            .withErrorContaining("witch already added from")
    }

    @Test
    fun companionOverloadOfStaticProvider() {
        assertAbout(javaSources())
            .that(listOf(
                moActivity,
                moModule(
                    "@Dependency public static final DependencyModel pr() { return null; }",
                    "@Dependency public final DependencyModel pr(DependencyModel model) { return null; }"
                ),
                moDependency
            ))
            .processedWith(IProcessor())
            .failsToCompile()
            .withErrorContaining("Companion.pr() is annotated with @Dependency must be static and public")
    }

    @Test
    fun moduleWithMalformedMetadata() {
        assertModuleWithUnreadableMetadata("@Metadata(mv = {2, 5, 0}, k = 1, d1 = {\"broken\"})")
    }

    @Test
    fun moduleWithPreKotlin11Metadata() {
        assertModuleWithUnreadableMetadata("@Metadata(mv = {1, 0, 0}, k = 1)")
    }

    private fun assertModuleWithUnreadableMetadata(annotation: String) {
        val module = JavaFileObjects.forSourceLines("test.Mo", """
            package test;

            $importDependencyAnnotation
            $importKotlinMetadataAnnotation

            $annotation
            public class Mo {
                @Dependency
                public static DependencyModel pr() { return null; }
            }
        """.trimIndent())

        assertAbout(javaSources())
            .that(listOf(moActivity, module, moDependency))
            .processedWith(IProcessor())
            .compilesWithoutError()
            .and().generatesSources(moInjector)
    }
}
