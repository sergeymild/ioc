import argparse
import os
import random
import re
import subprocess
import time
from pathlib import Path

from bench.gradle import stop
from bench.model import DEPTH, SEED, SIZES
from bench.render import application_id
from bench.results import Results
from bench.variants import VARIANTS, sdk
from size import release

MARKS = {
    "graph": "graph_us",
    "activity": "activity_us",
    "factory": "factory_us",
    "viewModel": "view_model_us",
    "screen": "screen_us",
}
ADB_ERRORS = (subprocess.CalledProcessError, subprocess.TimeoutExpired)
MARK = re.compile(rf"DiBench\s*:\s*({'|'.join(MARKS)})=(\d+)")


def parse_marks(log):
    return {MARKS[name]: int(time) for name, time in MARK.findall(log)}


def parse_start(launch, log):
    values = parse_marks(log)
    total = re.search(r"TotalTime: (\d+)", launch)
    state = re.search(r"LaunchState: (\w+)", launch)
    if total:
        values["total_ms"] = int(total.group(1))
    values["state"] = state.group(1) if state else None
    missing = [name for name in list(MARKS.values()) + ["total_ms"] if name not in values]
    if values["state"] != "COLD":
        return values, f"launch state {values['state']}"
    if missing:
        return values, f"missing {', '.join(missing)}"
    return values, None


class Device:
    def __init__(self, serial):
        self.serial = serial

    def adb(self, *arguments):
        command = [os.path.join(sdk(), "platform-tools", "adb"), "-s", self.serial] + list(arguments)
        return subprocess.run(command, capture_output=True, text=True, check=True, timeout=300).stdout

    def start(self, package):
        self.adb("shell", "am", "force-stop", package)
        time.sleep(2)
        self.adb("logcat", "-c")
        launch = self.adb("shell", "am", "start", "-W", "-n", f"{package}/bench.app.MainActivity")
        for _ in range(50):
            log = self.adb("logcat", "-d", "-s", "DiBench")
            if len(parse_marks(log)) == len(MARKS):
                break
            time.sleep(0.2)
        self.adb("shell", "am", "force-stop", package)
        return parse_start(launch, log)


def missing(records, variants, runs):
    done = {(record["variant"], record["round"]) for record in records if record["valid"]}
    return [(variant, number) for number in range(1, runs + 1) for variant in variants if (variant, number) not in done]


def attempt(device, variant):
    try:
        return device.start(application_id(variant))
    except ADB_ERRORS as error:
        return {}, f"adb failed: {type(error).__name__}"


def measure(device, variants, arguments, results, records):
    for number in range(arguments.runs + 1):
        for variant in random.Random(f"{SEED}-{number}").sample(variants, len(variants)):
            if number and (variant, number) not in missing(records, variants, arguments.runs):
                continue
            for _ in range(arguments.retries + 1):
                values, reason = attempt(device, variant)
                if number:
                    records.append(results.add(
                        "startup",
                        size=arguments.size,
                        depth=arguments.depth,
                        compile=arguments.compile,
                        variant=variant,
                        round=number,
                        valid=reason is None,
                        reason=reason,
                        **values,
                    ))
                    print(number, variant, values, reason or "", flush=True)
                if reason is None:
                    break


def install(device, variant, apk, mode):
    try:
        device.adb("install", "-r", str(apk))
        if mode != "install":
            device.adb("shell", "cmd", "package", "compile", "-f", "-m", mode, application_id(variant))
    except ADB_ERRORS as error:
        print(f"{variant}: not installed, adb failed: {type(error).__name__}", flush=True)
        return False
    return True


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--serial", required=True)
    parser.add_argument("--size", choices=SIZES, default="medium")
    parser.add_argument("--variant", choices=VARIANTS, action="append")
    parser.add_argument("--depth", type=int, default=DEPTH)
    parser.add_argument("--runs", type=int, default=30)
    parser.add_argument("--retries", type=int, default=3)
    parser.add_argument("--resume", action="store_true")
    parser.add_argument("--compile", choices=["speed", "speed-profile", "verify", "install"], default="speed")
    parser.add_argument("--output", type=Path)
    arguments = parser.parse_args()
    device = Device(arguments.serial)
    results = Results(arguments.output, arguments.runs < 20 or arguments.serial.startswith("emulator-"))
    results.machine()
    results.add(
        "device",
        model=device.adb("shell", "getprop", "ro.product.model").strip(),
        sdk=device.adb("shell", "getprop", "ro.build.version.sdk").strip(),
        compile=arguments.compile,
    )
    records = []
    if arguments.resume:
        records = results.records("startup", size=arguments.size, depth=arguments.depth, compile=arguments.compile)
    variants = list(arguments.variant or VARIANTS)
    pending = [name for name in variants if missing(records, [name], arguments.runs)]
    try:
        apks = {variant: release(arguments.size, variant, arguments.depth) for variant in pending}
    finally:
        stop()
    built = {variant: apk for variant, apk in apks.items() if apk}
    try:
        installed = [name for name, apk in built.items() if install(device, name, apk, arguments.compile)]
        measure(device, installed, arguments, results, records)
    finally:
        for variant in built:
            subprocess.run(
                [os.path.join(sdk(), "platform-tools", "adb"), "-s", arguments.serial, "uninstall", application_id(variant)],
                capture_output=True,
            )
    left = missing(records, variants, arguments.runs)
    if left:
        for variant, number in left:
            print(f"no valid run: {variant}, round {number}")
        raise SystemExit(1)
