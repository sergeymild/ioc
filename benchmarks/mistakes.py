import argparse
import re
import xml.etree.ElementTree as ElementTree
from pathlib import Path

from bench.changes import MISTAKES
from bench.frameworks.koin import KOIN, Koin
from bench.gradle import gradle, stop
from bench.results import Results
from bench.variants import ROOT, VARIANTS, render, write, write_project

SIZE = "small"
TEST = [":app:testDebugUnitTest", "--continue"]
VERIFY = "app/src/test/kotlin/bench/app/VerifyTest.kt"
APP = "app/src/main/kotlin/bench/app/App.kt"
ERROR = re.compile(r"^(e: |error: |.*: error: )(?!.*[Dd]aemon)")
NO_OVERRIDE = ", allowOverride(false)"


def verify_files(files):
    app = files[APP].splitlines()
    imports = [line for line in app if line.startswith("import bench.") and line.endswith("Module")]
    code = "\n".join(line for line in app if not line.startswith("import "))
    modules = list(dict.fromkeys(re.findall(r"\b[a-z]\w*Module\b", code)))
    lines = ["package bench.app", ""] + sorted(imports + [
        "import android.content.Context",
        "import androidx.lifecycle.SavedStateHandle",
        "import org.junit.Test",
        "import org.koin.dsl.module",
        "import org.koin.test.verify.verify",
    ]) + ["", "class VerifyTest {", "    @Test", "    fun `verifies the modules`() {", "        module {"]
    lines += ["            includes("] + [f"                {name}," for name in modules[:-1]]
    lines += [f"                {modules[-1]}", "            )", "        }.verify("]
    lines += [
        "            extraTypes = listOf(Context::class, SavedStateHandle::class, String::class, Long::class)",
        "        )",
        "    }",
        "}",
    ]
    build = files["app/build.gradle.kts"].replace(
        "dependencies {\n",
        f'dependencies {{\n    testImplementation("io.insert-koin:koin-test:{KOIN}")\n',
    )
    return {VERIFY: "\n".join(lines) + "\n", "app/build.gradle.kts": build}


def test_failures(directory):
    result = {}
    for report in (directory / "app" / "build" / "test-results" / "testDebugUnitTest").glob("*.xml"):
        root = ElementTree.parse(report).getroot()
        failure = root.find("testcase/failure")
        name = root.get("name").split(".")[-1]
        if failure is None:
            result[name] = None
            continue
        lines = failure.text.splitlines()
        causes = [line for line in lines if line.startswith("Caused by:")]
        result[name] = "\n".join([lines[0]] + causes)
    return result


def compile_message(output, directory):
    lines = output.replace(f"file://{directory}/", "").replace(f"{directory}/", "").splitlines()
    for index, line in enumerate(lines):
        if ERROR.match(line):
            found = []
            for text in lines[index:index + 14]:
                if text.startswith(("> Task", "FAILURE", "BUILD", "[Incubating]")):
                    break
                if text.strip():
                    found.append(text)
            return "\n".join(found)
    return None


def check(directory, log):
    build = gradle(directory, ["clean"] + TEST, log)
    tests = test_failures(directory)
    if not tests:
        if build.code == 0:
            raise SystemExit(f"no test results, see {log}")
        message = compile_message(build.output, directory)
        if build.code == -1 or message is None:
            return "no result", build.output[-1500:], None
        return "compile", message, None
    verify = (tests["VerifyTest"] or "") if "VerifyTest" in tests else None
    graph = tests["GraphTest"]
    if graph is None or "mistake was not detected" in graph.splitlines()[0]:
        return "not detected", "", verify
    return "run time", graph, verify


def forbid_override(files):
    changed = re.sub(r"(startKoin(<BenchApp>)? \{\n)( +)", r"\1\3allowOverride(false)\n\3", files[APP])
    assert changed != files[APP]
    return {APP: changed}


def run(variant, name, results):
    files = render(SIZE, variant, MISTAKES[name.split(",")[0]])
    if name.endswith(NO_OVERRIDE):
        files.update(forbid_override(files))
    directory = write_project("mistakes", variant, files)
    if VARIANTS[variant] is Koin:
        for path, text in verify_files(files).items():
            write(directory, path, text)
    log = ROOT / "build" / "logs" / f"mistake-{variant}-{re.sub(r'[^a-z]+', '-', name.lower())}.log"
    found, message, verify = check(directory, log)
    results.add("mistake", variant=variant, mistake=name, found=found, message=message, verify=verify)
    print(variant, name, found, flush=True)
    print("\n".join(message.splitlines()[:6]), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--variant", choices=VARIANTS, action="append")
    parser.add_argument("--mistake", choices=MISTAKES, action="append")
    parser.add_argument("--output", type=Path, default=ROOT / "results" / "mistakes.jsonl")
    arguments = parser.parse_args()
    if not arguments.variant and not arguments.mistake:
        arguments.output.unlink(missing_ok=True)
    results = Results(arguments.output, False)
    try:
        for variant in arguments.variant or VARIANTS:
            for name in arguments.mistake or MISTAKES:
                if variant == "none" and (name == "activity-in-singleton" or name.startswith("duplicate")):
                    results.add("mistake", variant=variant, mistake=name, found="n/a", message="", verify=None)
                    continue
                run(variant, name, results)
                if name.startswith("duplicate") and issubclass(VARIANTS[variant], Koin):
                    run(variant, name + NO_OVERRIDE, results)
    finally:
        stop()
