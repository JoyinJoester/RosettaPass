"""Generate public synthetic Ente vectors using PyNaCl/libsodium, never RosettaPass crypto.

Install PyNaCl in an isolated Python environment; optional --library-path points to that environment.
"""
import argparse
import base64
import json
from pathlib import Path
import sys

parser = argparse.ArgumentParser()
parser.add_argument('--library-path')
parser.add_argument('--output', default='app/src/test/resources/ente-vectors.json')
args = parser.parse_args()
if args.library_path:
    sys.path.insert(0, args.library_path)
import nacl.bindings as sodium
from nacl.pwhash import argon2id

b64 = lambda value: base64.b64encode(value).decode('ascii')
password = ' synthetic password Ω '
salt = bytes(range(16))
key = argon2id.kdf(32, password.encode(), salt, opslimit=2, memlimit=8192)
vectors = []
for length in [0, 1, 15, 16, 17, 63, 64, 65, 255]:
    for tag in [0, 3]:
        plain = bytes(i % 256 for i in range(length))
        state = sodium.crypto_secretstream_xchacha20poly1305_state()
        header = sodium.crypto_secretstream_xchacha20poly1305_init_push(state, key)
        cipher = sodium.crypto_secretstream_xchacha20poly1305_push(state, plain, tag=tag)
        vectors.append({'plaintext': b64(plain), 'backup': {
            'version': 1, 'kdfParams': {'memLimit': 8192, 'opsLimit': 2, 'salt': b64(salt)},
            'encryptedData': b64(cipher), 'encryptionNonce': b64(header)}})
result = {'generator': 'PyNaCl ' + __import__('nacl').__version__, 'password': password, 'vectors': vectors}
output = Path(args.output)
output.parent.mkdir(parents=True, exist_ok=True)
output.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
print(f'Generated {len(vectors)} public synthetic vectors in {output}')
