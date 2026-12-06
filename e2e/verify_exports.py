"""Independently validate synthetic exports saved through Android's SAF picker.

Usage: python e2e/verify_exports.py --serial emulator-5580 --output build/practical-exports
Requires pykeepass and pycryptodome; no production codec is imported.
"""
import argparse
import csv
import hashlib
import io
import json
import subprocess
import zipfile
from pathlib import Path

from Crypto.Cipher import AES
from pykeepass import PyKeePass

parser = argparse.ArgumentParser()
parser.add_argument("--serial", required=True)
parser.add_argument("--adb", default="adb")
parser.add_argument("--output", type=Path, required=True)
args = parser.parse_args()
args.output.mkdir(parents=True, exist_ok=True)
password = '  synthetic,"secret"\r\nline2  '


def pull(name):
    data = subprocess.check_output([args.adb, "-s", args.serial, "exec-out", "run-as",
                                   "takagi.ru.rosettapass.e2e", "cat", "files/documents/" + name])
    (args.output / name).write_bytes(data)
    return data


bitwarden = json.loads(pull("01-bitwarden.json"))
assert len(bitwarden["items"]) == 2
assert bitwarden["items"][0]["login"]["password"] == password
rows = list(csv.DictReader(io.StringIO(pull("02-chrome.csv").decode(), newline="")))
assert len(rows) == 3
assert rows[0]["password"] == password
assert {r["name"] for r in rows} == {"Edge Login", "Second Login", "Monica Login"}

pull("03-keepass.kdbx")
db = PyKeePass(str(args.output / "03-keepass.kdbx"), password="test-master-password")
assert len(db.entries) == 4
assert db.find_entries(title="Edge Login", first=True).password == password
assert db.find_entries(title="Monica Login", first=True).password == " monica secret "

envelope = pull("04-monica.enc")
assert envelope.startswith(b"MONICA_ENC_V1")
offset = len(b"MONICA_ENC_V1")
salt = envelope[offset:offset + 32]
nonce = envelope[offset + 32:offset + 44]
key = hashlib.pbkdf2_hmac("sha256", b"test-master-password", salt, 100_000, 32)
cipher = AES.new(key, AES.MODE_GCM, nonce=nonce)
plaintext = cipher.decrypt_and_verify(envelope[offset + 44:-16], envelope[-16:])
with zipfile.ZipFile(io.BytesIO(plaintext)) as archive:
    records = {name: json.loads(archive.read(name)) for name in archive.namelist() if name.endswith(".json")}
assert records["database_export.json"]["version"] == 1
logins = [record for name, record in records.items() if name.startswith("passwords/")]
assert len(logins) == 3
assert next(record for record in logins if record["title"] == "Edge Login")["password"] == password
print("PASS: Python CSV / JSON, PyKeePass KDBX4, independently decrypted Monica AES-GCM ZIP")
