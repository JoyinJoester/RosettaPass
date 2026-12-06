"""Synthetic native-schema files, generated independently of the Android codecs.

Schema references and pinned upstream versions: docs/format-coverage.md.
PyNaCl and PyCryptodome are test-only dependencies. No user credentials are read.
"""
import argparse
import base64
import csv
import io
import json
from pathlib import Path
import sys
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument('--library-path')
args = parser.parse_args()
if args.library_path:
    sys.path.insert(0, args.library_path)
from Crypto.Cipher import AES
from Crypto.Protocol.KDF import PBKDF2, scrypt
from Crypto.Hash import SHA256
import nacl.bindings as sodium
from nacl.pwhash import argon2id

out = Path('app/src/test/resources/native')
out.mkdir(parents=True, exist_ok=True)
password = '  synthetic,"secret"\r\nline2  '
secret = 'GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ'
uri = f'otpauth://totp/Rosetta%20Interop:synthetic%40example.invalid?secret={secret}&issuer=Rosetta%20Interop&algorithm=SHA256&digits=8&period=60'
b64 = lambda v: base64.b64encode(v).decode()
def js(name, obj):
    (out / name).write_text(json.dumps(obj, ensure_ascii=False), encoding='utf-8')
def csv_text(header, rows):
    target = io.StringIO(newline='')
    writer = csv.writer(target)
    writer.writerow(header)
    writer.writerows(rows)
    return target.getvalue()
def zip_bytes(files):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED) as z:
        for name, data in files.items():
            z.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), data)
    return buf.getvalue()

login = {'state': 1, 'pinned': True, 'createTime': 1700000000, 'modifyTime': 1700000001,
         'data': {'type': 'login', 'metadata': {'name': 'Synthetic Login', 'note': ' note '},
                  'extraFields': [], 'content': {'itemUsername': ' user ', 'itemEmail': '', 'password': password,
                                               'urls': ['https://example.invalid'], 'totpUri': uri, 'passkeys': []}}}
proton = {'version': '1.21.2', 'encrypted': False, 'vaults': {'synthetic': {'name': 'Work', 'items': [login]}}}
js('proton.json', proton)
(out / 'proton.zip').write_bytes(zip_bytes({'Proton Pass/data.json': json.dumps(proton)}))
(out / 'lastpass.csv').write_bytes(csv_text(
    ['url', 'username', 'password', 'extra', 'name', 'grouping', 'fav', 'totp'],
    [['https://example.invalid', ' user ', password, ' note ', 'Synthetic Login', 'Work', '1', uri]]).encode())
(out / 'nordpass.csv').write_bytes(csv_text(
    ['name', 'url', 'additional_urls', 'username', 'password', 'note', 'cardholdername', 'type', 'folder', 'custom_fields'],
    [['Synthetic Login', 'https://example.invalid', '[]', ' user ', password, ' note ', '', 'password', 'Work', '[]']]).encode())
dash = csv_text(['username', 'username2', 'username3', 'title', 'password', 'note', 'url', 'category', 'otpUrl'],
               [[' user ', '', '', 'Synthetic Login', password, ' note ', 'https://example.invalid', 'Work', uri]])
(out / 'dashlane.zip').write_bytes(zip_bytes({'credentials.csv': dash}))

service = {'name': 'Synthetic Login', 'secret': secret, 'updatedAt': 1700000000000,
           'serviceTypeID': None, 'groupId': None, 'icon': None, 'badge': None, 'order': {'position': 0},
           'otp': {'link': uri, 'label': 'synthetic@example.invalid', 'account': 'synthetic@example.invalid',
                   'issuer': 'Rosetta Interop', 'digits': 8, 'period': 60, 'algorithm': 'SHA256',
                   'counter': 0, 'tokenType': 'TOTP', 'source': 'Manual'}}
root = {'schemaVersion': 4, 'appOrigin': 'android', 'appVersionName': '6.1.0', 'appVersionCode': 41,
        'updatedAt': 1700000000000, 'groups': [], 'services': [service]}
js('twofas.2fas', root)
# Native 2FAS reference string. Two different deterministic nonces, synthetic password only.
reference = 'tRViSsLKzd86Hprh4ceC2OP7xazn4rrt4xhfEUbOjxLX8Rc3mkISXE0lWbmnWfggogbBJhtYgpK6fMl1D6mtsy92R3HkdGfwuXbzLebqVFJsR7IZ2w58t938iymwG4824igYy1wi6n2WDpO1Q1P69zwJGs2F5a1qP4MyIiDSD7NCV2OvidXQCBnDlGfmz0f1BQySRkkt4ryiJeCjD2o4QsveJ9uDBUn8ELyOrESv5R5DMDkD4iAF8TXU7KyoJujd'
salt = bytes(range(256))
key = PBKDF2(b'test-master-password', salt, 32, count=10000, hmac_hash_module=SHA256)
def twofas_cipher(text, nonce):
    cipher = AES.new(key, AES.MODE_GCM, nonce=nonce)
    ct, tag = cipher.encrypt_and_digest(text.encode())
    return ':'.join(map(b64, (ct + tag, salt, nonce)))
js('twofas-encrypted.2fas', dict(root, services=[],
    servicesEncrypted=twofas_cipher(json.dumps([service]), bytes(range(12))),
    reference=twofas_cipher(reference, bytes(range(12, 24)))))

from urllib.parse import quote
display = {'tags': ['Work'], 'note': ' synthetic note ', 'pinned': True, 'trashed': False}
ente = uri + '&codeDisplay=' + quote(json.dumps(display), safe='') + '\n'
(out / 'ente.txt').write_text(ente, encoding='utf-8')
ente_salt = bytes(range(16))
ente_key = argon2id.kdf(32, b'test-master-password', ente_salt, opslimit=2, memlimit=67108864)
state = sodium.crypto_secretstream_xchacha20poly1305_state()
header = sodium.crypto_secretstream_xchacha20poly1305_init_push(state, ente_key)
cipher = sodium.crypto_secretstream_xchacha20poly1305_push(state, ente.encode(), tag=0)
js('ente-encrypted.json', {'version': 1, 'kdfParams': {'memLimit': 67108864, 'opsLimit': 2, 'salt': b64(ente_salt)},
                           'encryptionNonce': b64(header), 'encryptedData': b64(cipher)})

aegis_salt, vault_key = bytes(range(32)), bytes(range(32, 64))
derived = scrypt(b'test-master-password', aegis_salt, 32, N=32768, r=8, p=1)
slot_nonce, db_nonce = bytes(range(12)), bytes(range(12, 24))
slot_cipher = AES.new(derived, AES.MODE_GCM, nonce=slot_nonce)
wrapped, slot_tag = slot_cipher.encrypt_and_digest(vault_key)
db = {'version': 3, 'groups': [], 'entries': [{'type': 'totp', 'uuid': '00000000-0000-4000-8000-000000000001',
      'name': 'synthetic@example.invalid', 'issuer': 'Rosetta Interop', 'note': '', 'favorite': False,
      'info': {'secret': secret, 'algo': 'SHA256', 'digits': 8, 'period': 60}}]}
db_cipher = AES.new(vault_key, AES.MODE_GCM, nonce=db_nonce)
encrypted_db, db_tag = db_cipher.encrypt_and_digest(json.dumps(db).encode())
js('aegis-encrypted.json', {'version': 1, 'header': {
    'slots': [{'type': 1, 'salt': aegis_salt.hex(), 'n': 32768, 'r': 8, 'p': 1, 'key': wrapped.hex(),
               'key_params': {'nonce': slot_nonce.hex(), 'tag': slot_tag.hex()}}],
    'params': {'nonce': db_nonce.hex(), 'tag': db_tag.hex()}}, 'db': b64(encrypted_db)})
print(f'Wrote {len(list(out.iterdir()))} synthetic native files')
