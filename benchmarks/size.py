import argparse
import struct
import zipfile
from pathlib import Path

from bench.gradle import errors, gradle, stop
from bench.model import DEPTH, SIZES
from bench.results import Results
from bench.variants import ROOT, VARIANTS, label, render, write_project

APK = "app/build/outputs/apk/release/app-release.apk"


def measure(path):
    methods = 0
    classes = 0
    size = 0
    with zipfile.ZipFile(path) as archive:
        for entry in archive.infolist():
            if entry.filename.endswith(".dex"):
                header = archive.read(entry)[:112]
                methods += struct.unpack_from("<I", header, 88)[0]
                classes += struct.unpack_from("<I", header, 96)[0]
                size += entry.file_size
    return {"apk": path.stat().st_size, "dex": size, "methods": methods, "classes": classes}


def release(size, variant, depth=DEPTH):
    name = label(size, depth)
    directory = write_project(name, variant, render(size, variant, depth=depth))
    log = ROOT / "build" / "logs" / f"release-{name}-{variant}.log"
    build = gradle(directory, [":app:assembleRelease"], log, workers=1)
    if build.code:
        print("\n".join(errors(build.output)[:15]))
        return None
    return directory / APK


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--size", choices=SIZES, default="medium")
    parser.add_argument("--variant", choices=VARIANTS, action="append")
    parser.add_argument("--smoke", action="store_true")
    parser.add_argument("--resume", action="store_true")
    parser.add_argument("--output", type=Path)
    arguments = parser.parse_args()
    results = Results(arguments.output, arguments.smoke)
    results.machine()
    failed = []
    try:
        for variant in arguments.variant or VARIANTS:
            if arguments.resume and results.records("size", size=arguments.size, variant=variant):
                continue
            apk = release(arguments.size, variant)
            if apk:
                values = measure(apk)
                results.add("size", size=arguments.size, variant=variant, **values)
                print(variant, values, flush=True)
            else:
                failed.append(variant)
                print(variant, "FAILED", flush=True)
    finally:
        stop()
    if failed:
        raise SystemExit(f"no size for: {', '.join(failed)}")
