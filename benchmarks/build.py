import argparse
import random
from pathlib import Path

from bench.changes import add_class, deep_parameter
from bench.gradle import errors, gradle, stop
from bench.load import busy, settle
from bench.model import DEPTH, SEED, SIZES, check_depth
from bench.results import Results
from bench.variants import ROOT, VARIANTS, label, render, write, write_project

ASSEMBLE = [":app:assembleDebug", "--init-script", str(ROOT / "bench" / "timings.gradle")]
CORE = ":core:a0:impl:compileKotlin"
CHECKS = {
    "clean": [":app:compileDebugKotlin", CORE],
    "no-change": [],
    "private-body": [CORE],
    "new-public-class": [CORE],
    "constructor-parameter": [CORE],
    "new-dependency": [":feature:f0:compileDebugKotlin"],
}
HELPER = "core/a0/impl/src/main/kotlin/bench/core/a0/impl/A0Helper0.kt"
EXTRA = "core/a0/impl/src/main/kotlin/bench/core/a0/impl"


def changed_files(before, after):
    return {path: text for path, text in after.items() if before.get(path) != text and "/test/" not in path}


class Untimed(Exception):
    pass


class Variant:
    def __init__(self, size, name, depth):
        self.name = name
        self.files = render(size, name, depth=depth)
        self.directory = write_project(label(size, depth), name, self.files)
        self.changes = {
            "constructor-parameter": changed_files(self.files, render(size, name, deep_parameter, depth)),
            "new-dependency": changed_files(self.files, render(size, name, add_class, depth)),
        }

    def apply(self, scenario, number):
        if scenario == "private-body":
            text = self.files[HELPER].replace("return 1\n", f"return {100 + number}\n")
            return {HELPER: text}
        if scenario == "new-public-class":
            lines = [
                "package bench.core.a0.impl",
                "",
                f"class Extra{number} {{",
                "    fun value(): Int {",
                f"        return {number}",
                "    }",
                "}",
            ]
            return {f"{EXTRA}/Extra{number}.kt": "\n".join(lines) + "\n"}
        return self.changes.get(scenario, {})

    def write(self, changes):
        for path, text in changes.items():
            write(self.directory, path, text)

    def revert(self, changes):
        for path in changes:
            if path in self.files:
                write(self.directory, path, self.files[path])
            else:
                (self.directory / path).unlink(missing_ok=True)


def timings(path):
    result = {}
    if path.exists():
        for line in path.read_text().splitlines():
            task, time = line.split()
            result[task] = int(time)
    return result


def problem(scenario, build):
    if build.code:
        return "failed: " + " | ".join(errors(build.output)[:3])
    if build.restarted():
        return "the Gradle daemon restarted"
    executed = build.executed()
    missing = [task for task in CHECKS[scenario] if task not in executed]
    if missing:
        return f"up to date by mistake: {missing}"
    if scenario == "clean" and "FROM-CACHE" in build.tasks.values():
        return "taken from the build cache"
    return None


def compiled(build):
    return [task for task in build.executed() if "compile" in task.rsplit(":", 1)[-1] or ":ksp" in task]


def configuration_cache(output):
    if "Reusing configuration cache" in output:
        return "reused"
    if "Configuration cache entry stored" in output:
        return "stored"
    return "none"


def untimed(variant, tasks, limit, workers=4):
    build = gradle(variant.directory, tasks, limit=limit, workers=workers)
    if build.code:
        print("\n".join(errors(build.output)[:15]))
        raise Untimed(f"{variant.name}: untimed build failed")
    return build


def warm(variant, limit, cold=False):
    if cold or untimed(variant, ASSEMBLE, limit, 1).restarted():
        untimed(variant, ["clean"] + ASSEMBLE, limit, 1)


def measure(variant, scenario, number, arguments, results):
    log = ROOT / "build" / "logs" / f"build-{label(arguments.size, arguments.depth)}-{variant.name}-{scenario}.log"
    if scenario == "clean" and untimed(variant, ["clean"], arguments.limit).restarted():
        warm(variant, arguments.limit, cold=True)
        untimed(variant, ["clean"], arguments.limit)
    changes = variant.apply(scenario, number)
    try:
        variant.write(changes)
        (variant.directory / "timings.txt").unlink(missing_ok=True)
        before = settle(arguments.max_busy, arguments.settle)
        build = gradle(variant.directory, ASSEMBLE, log, arguments.limit)
        after = busy()
    finally:
        variant.revert(changes)
    reason = problem(scenario, build)
    times = timings(variant.directory / "timings.txt")
    record = results.add(
        "build",
        size=arguments.size,
        depth=arguments.depth,
        variant=variant.name,
        scenario=scenario,
        round=number,
        seconds=round(build.seconds, 2),
        valid=reason is None,
        reason=reason,
        loaded=before > arguments.max_busy,
        busy=before,
        busy_after=after,
        configuration_cache=configuration_cache(build.output),
        compiled=compiled(build),
        tasks={task: times.get(task, 0) for task in build.executed()},
    )
    print(f"{number} {variant.name} {scenario}: {build.seconds:.1f}s {reason or ''}", flush=True)
    if build.restarted():
        warm(variant, arguments.limit, cold=True)
    elif changes and untimed(variant, ASSEMBLE, arguments.limit).restarted():
        warm(variant, arguments.limit, cold=True)
    return record


def counted(record):
    return record["valid"] and not record["loaded"]


def missing(records, names, arguments):
    done = {(record["variant"], record["scenario"], record["round"]) for record in records if counted(record)}
    return [
        (name, scenario, number)
        for number in range(arguments.rounds)
        for name in names
        for scenario in arguments.scenario or CHECKS
        if (name, scenario, number) not in done
    ]


def run_round(variant, number, scenarios, arguments, results, records):
    warm(variant, arguments.limit, cold=True)
    for scenario in scenarios:
        for _ in range(arguments.retries + 1):
            records.append(measure(variant, scenario, number, arguments, results))
            if counted(records[-1]):
                break


def run(arguments, results):
    records = []
    if arguments.resume:
        records = results.records("build", size=arguments.size, depth=arguments.depth)
    names = list(arguments.variant or VARIANTS)
    pending = {name for name, _, _ in missing(records, names, arguments)}
    variants = [Variant(arguments.size, name, arguments.depth) for name in names if name in pending]
    for variant in variants:
        print(f"warm-up {variant.name}", flush=True)
        try:
            warm(variant, arguments.limit)
        except Untimed as error:
            print(error, flush=True)
    for number in range(arguments.rounds):
        for variant in random.Random(f"{SEED}-{number}").sample(variants, len(variants)):
            scenarios = [
                scenario for name, scenario, round_number in missing(records, [variant.name], arguments)
                if round_number == number
            ]
            if not scenarios:
                continue
            try:
                run_round(variant, number, scenarios, arguments, results, records)
            except Exception as error:
                print(f"{number} {variant.name} skipped in this round: {error!r}", flush=True)
    return missing(records, names, arguments)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--size", choices=SIZES, default="medium")
    parser.add_argument("--variant", choices=VARIANTS, action="append")
    parser.add_argument("--scenario", choices=CHECKS, action="append")
    parser.add_argument("--depth", type=int, default=DEPTH)
    parser.add_argument("--rounds", type=int, default=10)
    parser.add_argument("--retries", type=int, default=3)
    parser.add_argument("--max-busy", type=float, default=15)
    parser.add_argument("--settle", type=int, default=120)
    parser.add_argument("--limit", type=int, default=1800)
    parser.add_argument("--allow-loaded", action="store_true")
    parser.add_argument("--resume", action="store_true")
    parser.add_argument("--output", type=Path)
    arguments = parser.parse_args()
    check_depth(arguments.size, arguments.depth)
    now = settle(arguments.max_busy, arguments.settle)
    if now > arguments.max_busy and not arguments.allow_loaded and not arguments.resume:
        raise SystemExit(f"CPU is {now}% busy, the limit is {arguments.max_busy}%. Close other work or pass --allow-loaded.")
    results = Results(arguments.output, arguments.rounds < 5 or arguments.allow_loaded)
    results.machine()
    try:
        left = run(arguments, results)
    finally:
        stop()
    if left:
        for name, scenario, number in left:
            print(f"no valid quiet run: {name} {scenario}, round {number}")
        raise SystemExit(1)
