import argparse

from bench.changes import CHANGES
from bench.gradle import errors, gradle
from bench.model import DEPTH, SIZES, check_depth
from bench.variants import ROOT, VARIANTS, label, render, write_change, write_project

BUILD = [":app:assembleDebug", ":app:testDebugUnitTest"]
FAKE = [":app:testDebugUnitTest", "--tests", "bench.app.FakeTest"]


def run(directory, tasks, name, workers, limit):
    log = ROOT / "build" / "logs" / f"check-{name}.log"
    build = gradle(directory, tasks, log, limit, workers)
    state = "ok" if build.code == 0 else "FAILED"
    print(f"{name}: {state} {build.seconds:.0f}s {log}", flush=True)
    if build.code:
        print("\n".join(errors(build.output)[:15]), flush=True)
    return build.code == 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--size", choices=SIZES, default="small")
    parser.add_argument("--variant", choices=VARIANTS, action="append")
    parser.add_argument("--changes", action="store_true")
    parser.add_argument("--change", choices=CHANGES, action="append")
    parser.add_argument("--task", action="append")
    parser.add_argument("--workers", type=int, default=4)
    parser.add_argument("--depth", type=int, default=DEPTH)
    parser.add_argument("--limit", type=int, default=2400)
    arguments = parser.parse_args()
    check_depth(arguments.size, arguments.depth)
    failed = []
    for variant in arguments.variant or VARIANTS:
        base = render(arguments.size, variant, depth=arguments.depth)
        directory = write_project(label(arguments.size, arguments.depth), variant, base)
        name = f"{label(arguments.size, arguments.depth)}-{variant}"
        if not run(directory, arguments.task or BUILD, name, arguments.workers, arguments.limit):
            failed.append(name)
            continue
        names = arguments.change or (CHANGES if arguments.changes else [])
        for change in names:
            changed = render(arguments.size, variant, CHANGES[change], arguments.depth)
            write_change(directory, base, changed)
            tasks = FAKE if change == "fake-in-test" else BUILD
            if not run(directory, tasks, f"{name}-{change}", arguments.workers, arguments.limit):
                failed.append(f"{name}-{change}")
            write_change(directory, changed, base)
    print(f"failed: {failed}" if failed else "all passed")
    raise SystemExit(1 if failed else 0)
