"""Release gate: no credentials involved. Signature verification is a separate apksigner step."""
import argparse
import hashlib
import json
import pathlib
import subprocess
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument('apk', type=pathlib.Path)
parser.add_argument('--aapt', required=True)
args = parser.parse_args()
assert args.apk.stat().st_size < 10 * 1024 * 1024, 'Release APK exceeds 10 MiB budget'
permissions = subprocess.check_output([args.aapt, 'dump', 'permissions', str(args.apk)], text=True)
for forbidden in ('android.permission.INTERNET', 'android.permission.MANAGE_EXTERNAL_STORAGE', 'android.permission.WRITE_EXTERNAL_STORAGE'):
    assert forbidden not in permissions, 'Unexpected permission: ' + forbidden
with zipfile.ZipFile(args.apk) as archive:
    abis = sorted({name.split('/')[1] for name in archive.namelist() if name.startswith('lib/')})
assert 'arm64-v8a' in abis and 'x86_64' in abis, 'Required ABI missing'
result = {'file': args.apk.name, 'bytes': args.apk.stat().st_size, 'sha256': hashlib.sha256(args.apk.read_bytes()).hexdigest(), 'abis': abis}
print(json.dumps(result, indent=2))
args.apk.with_suffix('.sha256').write_text(result['sha256'] + '  ' + args.apk.name + '\n', encoding='utf-8')
