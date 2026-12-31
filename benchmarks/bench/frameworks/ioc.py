from bench.model import BASE_URL
from bench.render import REPOSITORY, Annotated, block, call, key_name


class Ioc(Annotated):
    name = "ioc"
    qualifier_annotation = ["@Qualifier"]
    imports = {
        "Dependency": "com.ioc.Dependency",
        "Qualifier": "com.ioc.Qualifier",
        "Singleton": "com.ioc.Singleton",
        "inject": "com.ioc.inject",
    }

    def annotations(self, cls):
        result = ["@Singleton"] if cls.singleton else []
        if cls.qualifier:
            result.append(f"@{cls.qualifier}")
        return result

    def screen_model(self, screen):
        call = f"inject{screen.model}(id)" if screen.value is not None else "inject()"
        return [f"val model: {screen.model} = {call}"]

    def provider(self, provider):
        annotations = ["@Dependency"]
        if provider.singleton:
            annotations.append("@Singleton")
        if provider.qualifier:
            annotations.append(f"@{provider.qualifier}")
        if provider.type == "String":
            return annotations + [f'val {provider.name} = "{BASE_URL}"']
        parameters = [f"{self.qualifier(dep)}{key_name(dep)}: {dep.type}" for dep in provider.deps]
        value = call(provider.type, [key_name(dep) for dep in provider.deps])
        head = call(f"fun {provider.name}", parameters, f": {provider.type} {{")
        return annotations + head + [f"    return {value[0]}"] + block(value[1:]) + ["}"]

    def module_files(self, module):
        providers = self.project.providers_of(module.path)
        if not providers:
            return []
        lines = []
        for index, provider in enumerate(providers):
            lines += ([""] if index else []) + self.provider(provider)
        return [("Dependencies", lines)]

    def uses_plugin(self, module):
        if module.path == ":base":
            return True
        return bool(self.project.classes_of(module.path) or self.project.providers_of(module.path))

    def plugins(self, module):
        return super().plugins(module) + (["com.ioc.di"] if self.uses_plugin(module) else [])

    def settings_includes(self):
        return [str(REPOSITORY / "prototype" / "di")]

    def root_plugins(self):
        return ["plugins {", '    id("com.ioc.di") apply false', "}"]
