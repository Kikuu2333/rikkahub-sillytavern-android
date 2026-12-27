# This runner creates a temporary transport key. Only the public half leaves the job.
import hashlib, json, secrets, subprocess, time
from pathlib import Path
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey, X25519PublicKey
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

sk = X25519PrivateKey.generate()
pub = sk.public_key().public_bytes(serialization.Encoding.Raw, serialization.PublicFormat.Raw)
folder = secrets.token_hex(24)
obj = dict(body=json.dumps(dict(folder=folder, pub=pub.hex())))
subprocess.run(['gh','api','-X','PATCH','repos/Kikuu2333/rikkahub-sillytavern-android/releases/499109676',
                '--input','-','--silent'],input=json.dumps(obj).encode(),check=True)
print('Waiting for encrypted input',flush=True)
deadline = time.monotonic()+780
with open('input.apk','wb') as out:
    for i in range(23):
        tag = f'{i:02d}'.encode()
        while time.monotonic()<deadline:
            result = subprocess.run(['curl','-fsL','--max-time','45','-H','Accept: application/octet-stream',
                                     f'https://filebin.net/{folder}/{i:02d}.bin'],capture_output=True)
            if result.returncode == 0:
                data = result.stdout
                secret = sk.exchange(X25519PublicKey.from_public_bytes(data[:32]))
                cipher = AESGCM(hashlib.sha256(b'R2-transport'+secret).digest())
                out.write(cipher.decrypt(data[32:44],data[44:],tag))
                print('Received chunk',i,flush=True)
                break
            time.sleep(4)
        else:
            raise TimeoutError(i)
assert Path('input.apk').stat().st_size == 188169134
