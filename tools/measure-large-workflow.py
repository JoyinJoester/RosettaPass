"""Run the synthetic 10k-record device workflow and sample its process memory.

Use only an isolated emulator: the test cold-starts RosettaPass and clears staging.
UI timings include automation and document-picker waits. PSS is sampled, not an
exact peak. The e2e application and its instrumentation APK must be installed.
"""
import argparse
import json
import pathlib
import re
import subprocess
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("--output", type=pathlib.Path, required=True)
    args = parser.parse_args()
    if not re.fullmatch(r"emulator-\d+", args.serial):
        parser.error("Use an isolated emulator serial, never a personal device.")
    args.output.mkdir(parents=True, exist_ok=True)
    adb = [args.adb, "-s", args.serial]
    samples = []
    started = time.monotonic()
    with (args.output / "instrumentation.log").open("w", encoding="utf-8") as log:
        process = subprocess.Popen(adb + ["shell", "am", "instrument", "-w", "-r", "-e", "class",
            "takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#tenThousandCredentialsImportReviewAndExport",
            "takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner"], stdout=log, stderr=subprocess.STDOUT)
        while process.poll() is None:
            try:
                result = subprocess.run(adb + ["shell", "dumpsys", "meminfo", "takagi.ru.rosettapass"],
                    capture_output=True, text=True, timeout=10)
                match = re.search(r"TOTAL PSS:\s*(\d+)", result.stdout)
                if match:
                    samples.append({"elapsedSeconds": round(time.monotonic() - started, 2), "pssKiB": int(match[1])})
            except subprocess.TimeoutExpired:
                pass
            time.sleep(1)
    output = (args.output / "instrumentation.log").read_text(encoding="utf-8")
    if process.returncode != 0 or not re.search(r"OK \(1 tests?\)", output):
        raise SystemExit("Workflow failed; inspect instrumentation.log")
    result = subprocess.run(adb + ["exec-out", "run-as", "takagi.ru.rosettapass.e2e", "cat",
        "files/documents/performance.json"], capture_output=True, text=True, check=True)
    report = json.loads(result.stdout)
    report.update({"serial": args.serial, "sampleIntervalSeconds": 1, "sampleCount": len(samples),
        "maxObservedPssKiB": max((sample["pssKiB"] for sample in samples), default=None), "samples": samples})
    (args.output / "performance.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({key: value for key, value in report.items() if key != "samples"}, indent=2))


if __name__ == "__main__":
    main()
