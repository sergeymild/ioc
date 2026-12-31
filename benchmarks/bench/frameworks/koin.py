import re

from bench.model import BASE_URL
from bench.render import Framework, block, call, lower, prefix

KOIN = "4.2.2"


def qualified(name):
    return f'named("{lower(name)}")'


class Koin(Framework):
    name = "koin"
    imports = {
        "androidContext": "org.koin.android.ext.koin.androidContext",
        "factoryOf": "org.koin.core.module.dsl.factoryOf",
        "singleOf": "org.koin.core.module.dsl.singleOf",
        "viewModel": "org.koin.core.module.dsl.viewModel",
        "viewModelOf": "org.koin.core.module.dsl.viewModelOf",
        "bind": "org.koin.core.module.dsl.bind",
        "named": "org.koin.core.qualifier.named",
        "module": "org.koin.dsl.module",
        "startKoin": "org.koin.core.context.startKoin",
        "loadKoinModules": "org.koin.core.context.loadKoinModules",
        "koinViewModel": "org.koin.compose.viewmodel.koinViewModel",
        "parametersOf": "org.koin.core.parameter.parametersOf",
    }

    def extra_imports(self, body):
        if re.search(r'(^ +|Of\(::\w+\) \{ )named\("', body, re.M):
            return ["import org.koin.core.module.dsl.named"]
        return []

    def screen_model(self, screen):
        if screen.value is None:
            return [f"val model = koinViewModel<{screen.model}>()"]
        return [f"val model = koinViewModel<{screen.model}> {{ parametersOf(id) }}"]

    def get(self, dep):
        if dep.type == "Context":
            return "androidContext()"
        return f"get({qualified(dep.qualifier)})" if dep.qualifier else "get()"

    def by_lambda(self, deps):
        return any(dep.qualifier for dep in deps)

    def lambda_form(self, head, name, arguments):
        line = f"{head} {{ {name}({', '.join(arguments)}) }}"
        if len(line) <= self.width - 4:
            return [line]
        return [f"{head} {{"] + block(call(name, arguments)) + ["}"]

    def definition(self, cls):
        keyword = "single" if cls.singleton else "factory"
        if cls.kind != "plain":
            keyword = "viewModel"
        if self.by_lambda(cls.deps):
            arguments = [self.get(dep) for dep in cls.deps]
            type_name = f"<{cls.interface}>" if cls.interface else ""
            qualifier = f"({qualified(cls.qualifier)})" if cls.qualifier else ""
            return self.lambda_form(f"{keyword}{type_name}{qualifier}", cls.name, arguments)
        options = []
        if cls.qualifier:
            options.append(qualified(cls.qualifier))
        if cls.interface:
            options.append(f"bind<{cls.interface}>()")
        head = f"{keyword}Of(::{cls.name})"
        if not options:
            return [head]
        if len(options) == 1:
            return [f"{head} {{ {options[0]} }}"]
        return [f"{head} {{"] + block(options) + ["}"]

    def provider(self, provider):
        keyword = "single" if provider.singleton else "factory"
        qualifier = f"({qualified(provider.qualifier)})" if provider.qualifier else ""
        type_name = f"<{provider.type}>" if provider.type != "String" else ""
        head = f"{keyword}{type_name}{qualifier}"
        if provider.type == "String":
            return [f'{head} {{ "{BASE_URL}" }}']
        return self.lambda_form(head, provider.type, [self.get(dep) for dep in provider.deps])

    def module_name(self, module):
        return f"{lower(prefix(module))}Module"

    def has_module(self, module):
        return bool(self.project.classes_of(module.path) or self.project.providers_of(module.path))

    def modules(self):
        return [module for module in self.project.modules.values() if self.has_module(module)]

    def module_files(self, module):
        if not self.has_module(module):
            return []
        definitions = []
        for provider in self.project.providers_of(module.path):
            definitions += self.provider(provider)
        for cls in self.project.classes_of(module.path):
            definitions += self.definition(cls)
        lines = [f"val {self.module_name(module)} = module {{"] + block(definitions) + ["}"]
        return [(f"{prefix(module)}Module", lines)]

    def app_start(self):
        names = []
        for module in self.modules():
            name = self.module_name(module)
            self.registry[name] = f"{module.package}.{name}"
            self.values.add(name)
            names.append(name)
        return ["startKoin {", "    androidContext(this@App)"] + block(call("modules", names)) + ["}"]

    def dependencies(self, module):
        if module.kind == "app":
            return [
                f'implementation("io.insert-koin:koin-android:{KOIN}")',
                f'implementation("io.insert-koin:koin-androidx-compose:{KOIN}")',
            ]
        if not self.has_module(module):
            return []
        if module.kind == "feature":
            return [
                f'implementation("io.insert-koin:koin-android:{KOIN}")',
                f'implementation("io.insert-koin:koin-androidx-compose:{KOIN}")',
            ]
        return [f'implementation("io.insert-koin:koin-core:{KOIN}")']

    def fake_test(self, annotations, setup):
        name = self.project.fake
        real = next(cls for cls in self.project.classes.values() if cls.interface == name)
        keyword = "single" if real.singleton else "factory"
        load = [
            "RuntimeEnvironment.getApplication()",
            "loadKoinModules(",
            "    module {",
            f"        {keyword}<{name}> {{ Fake{name}() }}",
            "    }",
            ")",
        ]
        return super().fake_test(annotations, load)
