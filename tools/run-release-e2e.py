"""Run independent UI tests against an installed R8 APK on a dedicated device.

The explicit serial prevents accidentally selecting a personal device. Instrumentation
may exit zero on assertion failures, so its test result is checked as well.
"""
import argparse
from pathlib import Path
import re
import subprocess


COMMON = [
    "downloadsAndAnonymousReportThroughReleaseUi",
    "editorUndoWizardAndOtpWorkspaceThroughReleaseUi",
    "customCsvMappingTemplateThroughReleaseUi",
    "selectiveMergeKeepsUncheckedFieldsThroughReleaseUi",
    "workflowSettingsAndLanguageSurviveRestart",
    "repeatedSharesRemainReadableUntilExplicitWipe",
    "appearanceSurvivesProcessRestart",
    "incomingEncryptedShareAndRecipientRead",
    "googleQrImageImportAndAegisExport",
    "browserCsvShareConvertAndPreserveFields",
    "qrCameraPreviewSurvivesBackgroundAndRotation",
    "slowReadCancellationAndDuplicateReviewThroughShare",
    "tenThousandCredentialsImportAndShare",
    "expandedNativeBackupsImportAndShare",
]
SAF = [
    "nativeDownloadsPickerImportsAndSavesExactCredentials",
    "realPickerSaveAppendErrorsEncryptionAndShare",
    "selectionIncomingShareRotationAndWipe",
    "duplicateReviewSurvivesRotationAndExportsChoice",
    "cancelSlowReadAndProviderFailuresKeepExistingCredentials",
]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("--suite", choices=["all", "share"], default="all")
    parser.add_argument("--output", type=Path, default=Path("build/release-e2e"))
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    methods = COMMON + (SAF if args.suite == "all" else [])
    prefix = [args.adb, "-s", args.serial]
    log_path = args.output / "instrumentation.log"
    with log_path.open("wb") as log:
        result = subprocess.run(prefix + [
            "shell", "am", "instrument", "-w", "-e", "class",
            ",".join("takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#" + method for method in methods),
            "takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner",
        ], stdout=log, stderr=subprocess.STDOUT, timeout=1800)
    text = log_path.read_text(encoding="utf-8", errors="replace")
    print(text)
    crashes = subprocess.run(prefix + ["logcat", "-b", "crash", "-d"], capture_output=True, timeout=30)
    (args.output / "crashes.log").write_bytes(crashes.stdout)
    listing = subprocess.run(prefix + ["shell", "run-as", "takagi.ru.rosettapass.e2e", "ls", "files"], capture_output=True, timeout=30)
    for name in listing.stdout.decode("utf-8", errors="replace").splitlines():
        if re.fullmatch(r"failure-[A-Za-z0-9_]+\.xml", name):
            dump = subprocess.run(prefix + ["shell", "run-as", "takagi.ru.rosettapass.e2e", "cat", "files/" + name], capture_output=True, timeout=30)
            if dump.returncode == 0:
                (args.output / name).write_bytes(dump.stdout)
    if result.returncode != 0 or not re.search(r"OK \(" + str(len(methods)) + r" tests\)", text):
        raise SystemExit("Release UI verification failed; inspect instrumentation.log and the synthetic UI evidence.")


if __name__ == "__main__":
    main()
