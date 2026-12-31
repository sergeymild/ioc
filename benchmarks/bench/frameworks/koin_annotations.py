from bench.frameworks.koin import KOIN, Koin, qualified
from bench.model import BASE_URL
from bench.render import Framework, block, call, join, key_name, listed_modules, lower, prefix

PLUGIN = "1.3.0-Beta1"


class KoinAnnotations(Koin):
    name = "koin-annotations"
    classpath = [f"io.insert-koin.compiler.plugin:io.insert-koin.compiler.plugin.gradle.plugin:{PLUGIN}"]
    imports = dict(Koin.imports, **{
        "ComponentScan": "org.koin.core.annotation.ComponentScan",
        "Factory": "org.koin.core.annotation.Factory",
        "InjectedParam": "org.koin.core.annotation.InjectedParam",
        "KoinApplication": "org.koin.core.annotation.KoinApplication",
        "KoinViewModel": "org.koin.core.annotation.KoinViewModel",
        "Module": "org.koin.core.annotation.Module",
        "Named": "org.koin.core.annotation.Named",
        "Singleton": "org.koin.core.annotation.Singleton",
        "startKoin": "org.koin.plugin.module.dsl.startKoin",
        "BenchApp": "bench.app.BenchApp",
    })

    def annotations(self, cls):
        if cls.kind != "plain":
            return ["@KoinViewModel"]
        result = ["@Singleton" if cls.singleton else "@Factory"]
        if cls.qualifier:
            result.append(f"@{qualified(cls.qualifier)[0].upper()}{qualified(cls.qualifier)[1:]}")
        return result

    def qualifier(self, dep):
        return f'@Named("{lower(dep.qualifier)}") ' if dep.qualifier else ""

    def assisted(self, cls):
        return "@InjectedParam " if cls.kind == "detail" else ""

    def provider(self, provider):
        result = ["@Singleton" if provider.singleton else "@Factory"]
        if provider.qualifier:
            result.append(f'@Named("{lower(provider.qualifier)}")')
        parameters = [f"{self.qualifier(dep)}{key_name(dep)}: {dep.type}" for dep in provider.deps]
        head = call(f"fun {provider.name}", parameters, f": {provider.type} {{")
        if provider.type == "String":
            return result + head + [f'    return "{BASE_URL}"', "}"]
        value = call(provider.type, [key_name(dep) for dep in provider.deps])
        return result + head + [f"    return {value[0]}"] + block(value[1:]) + ["}"]

    def module_name(self, module):
        return f"{prefix(module)}Module"

    def module_files(self, module):
        if not self.has_module(module):
            return []
        name = self.module_name(module)
        lines = ["@Module", f'@ComponentScan("{module.package}")']
        groups = [self.provider(provider) for provider in self.project.providers_of(module.path)]
        if groups:
            lines += [f"class {name} {{"] + block(join(groups)) + ["}"]
        else:
            lines.append(f"class {name}")
        return [(name, lines)]

    def app_start(self):
        return ["startKoin<BenchApp> {", "    androidContext(this@App)", "}"]

    def app_files(self, files):
        super().app_files(files)
        names = []
        for module in self.modules():
            name = self.module_name(module)
            self.registry[name] = f"{module.package}.{name}"
            names.append(name)
        lines = listed_modules("@KoinApplication", names, self.width) + ["object BenchApp"]
        self.source(files, self.project.modules[":app"], "BenchApp", lines)

    def plugins(self, module):
        extra = ["io.insert-koin.compiler.plugin"] if self.has_module(module) else []
        return Framework.plugins(self, module) + extra

    def dependencies(self, module):
        result = super().dependencies(module)
        if self.has_module(module):
            result.append(f'implementation("io.insert-koin:koin-annotations:{KOIN}")')
        return result
