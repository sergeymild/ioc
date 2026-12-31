import os
import shutil
import sys

from bench.frameworks.dagger import Dagger
from bench.frameworks.hilt import Hilt
from bench.frameworks.ioc import Ioc
from bench.frameworks.koin import Koin
from bench.frameworks.koin_annotations import KoinAnnotations
from bench.frameworks.kotlin_inject import KotlinInject
from bench.frameworks.metro import Metro
from bench.frameworks.none import Manual
from bench.model import DEPTH, generate
from bench.render import ROOT, WIDTH

VARIANTS = {
    framework.name: framework
    for framework in (Manual, Ioc, Dagger, Hilt, Koin, KoinAnnotations, Metro, KotlinInject)
}


def sdk():
    path = os.environ.get("ANDROID_HOME")
    if not path:
        sys.exit("ANDROID_HOME is not set")
    return path


def label(size, depth=DEPTH):
    return size if depth == DEPTH else f"{size}-d{depth}"


def project_directory(name, variant):
    return ROOT / "build" / "projects" / name / variant


def write(directory, relative, text):
    path = directory / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)


def render(size, variant, change=None, depth=DEPTH, width=WIDTH):
    project = generate(size, depth)
    if change:
        change(project)
    return VARIANTS[variant](project, width).files()


def write_project(name, variant, files):
    directory = project_directory(name, variant)
    if directory.exists():
        shutil.rmtree(directory)
    for relative, text in files.items():
        write(directory, relative, text)
    write(directory, "local.properties", f"sdk.dir={sdk()}\n")
    return directory


def write_change(directory, before, after):
    for relative in set(before) - set(after):
        (directory / relative).unlink()
    for relative, text in after.items():
        if before.get(relative) != text:
            write(directory, relative, text)
