"""Synthetic public OTP fixtures. Requires qrcode + Pillow; not used by the app build."""
from pathlib import Path
from urllib.parse import quote
import base64
import json
import qrcode
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]

def varint(n):
    n &= (1 << 64) - 1
    out = bytearray()
    while n >= 128:
        out.append((n & 127) | 128)
        n >>= 7
    return bytes(out + bytes([n]))

def number(field, n):
    return varint(field << 3) + varint(n)

def blob(field, data):
    return varint((field << 3) | 2) + varint(len(data)) + data

def token(name, algorithm=1, digits=1, kind=2, counter=0):
    return (blob(1, b'12345678901234567890') + blob(2, name.encode()) + blob(3, 'Example'.encode())
            + number(4, algorithm) + number(5, digits) + number(6, kind) + number(7, counter))

def migration(tokens, size=1, index=0, batch_id=-123):
    payload = b''.join(blob(1, t) for t in tokens) + number(2, 1) + number(3, size) + number(4, index) + number(5, batch_id)
    return 'otpauth-migration://offline?data=' + quote(base64.b64encode(payload).decode(), safe='')

fixtures = {
    'standard': 'otpauth://totp/Example:alice%2Btest%40example.com?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=Example&algorithm=SHA256&digits=8&period=60',
    'migration': migration([token('Example:alice@example.com'), token('Example:测试用户', 3, 2), token('Example:counter', 2, 2, 1, 123456789)]),
    'part0': migration([token('Example:first')], 2, 0),
    'part1': migration([token('Example:second')], 2, 1),
    'conflict': migration([token('Example:different')], 2, 0),
    'unsupported': migration([token('Example:md5', 4)]),
}
dest = ROOT / 'app/src/test/resources/otp-qr-fixtures.json'
dest.write_text(json.dumps(fixtures, ensure_ascii=False, indent=2), encoding='utf-8')
assets = ROOT / 'app/src/androidTest/assets/otp-qr'
assets.mkdir(parents=True, exist_ok=True)
(assets / 'fixtures.json').write_bytes(dest.read_bytes())
images = {}
for name in ('standard', 'migration', 'part0', 'part1'):
    img = qrcode.make(fixtures[name], box_size=8, border=4).convert('RGB')
    img.save(assets / (name + '.png'))
    images[name] = img
canvas = Image.new('RGB', (images['part0'].width + images['part1'].width + 64, max(images['part0'].height, images['part1'].height)), 'white')
canvas.paste(images['part0'], (0, 0))
canvas.paste(images['part1'], (images['part0'].width + 64, 0))
canvas.save(assets / 'two-codes.png')
images['standard'].rotate(90, expand=True).save(assets / 'rotated.jpg', quality=85)
Image.new('RGB', (320, 240), 'white').save(assets / 'blank.png')
e2e = ROOT / 'e2e/src/androidTest/assets'
e2e.mkdir(parents=True, exist_ok=True)
(e2e / 'otp-migration.png').write_bytes((assets / 'migration.png').read_bytes())
print('Wrote synthetic OTP fixtures and QR images.')
