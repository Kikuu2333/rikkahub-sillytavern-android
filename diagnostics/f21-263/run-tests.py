"""Run only the verified isolated F21 pair on one authorized device."""
import hashlib
from pathlib import Path
import subprocess
import zipfile

BASE = Path(__file__).resolve().parent
TARGET = 'me.rerere.rikkahub.f21probe'
RUNNER = TARGET + '.test/androidx.test.runner.AndroidJUnitRunner'
CLASS = 'me.rerere.rikkahub.ui.components.richtext.PanelTouchTest'

def adb(*args):
    return subprocess.check_output(['adb', *args], encoding='utf-8', errors='replace')

def main():
    hashes = {name: digest for digest, name in
              (line.split() for line in (BASE / 'SHA256SUMS').read_text().splitlines())}
    for name in ('target.apk', 'tests.apk'):
        if hashlib.sha256((BASE / name).read_bytes()).hexdigest() != hashes[name]:
            raise SystemExit('APK verification failed')
    with zipfile.ZipFile(BASE / 'target.apk') as apk:
        script = apk.read('assets/st-runtime/panel-scroll.js')
        if hashlib.sha256(script).hexdigest() != (BASE / 'script.sha256').read_text().strip():
            raise SystemExit('Panel script mismatch')
    if adb('get-state').strip() != 'device':
        raise SystemExit('Connect one device')
    if adb('shell','pm','list','packages','-u',TARGET).strip():
        raise SystemExit('Probe ID already present. Stop and use a fresh test environment.')
    for name in ('target.apk','tests.apk'):
        if 'Success' not in adb('install','-t','--no-incremental',str(BASE / name)):
            raise SystemExit('Probe install failed')
    if f'instrumentation:{RUNNER} (target={TARGET})' not in adb('shell','pm','list','instrumentation'):
        raise SystemExit('Wrong runner or target')
    result = adb('shell','am','instrument','-w','-r','-e','class',CLASS,RUNNER)
    (BASE / 'results.txt').write_text(result, encoding='utf-8')
    print('Local results.txt')
    if 'OK (12 tests)' not in result:
        raise SystemExit('Review results locally')
    print('OK (12 tests)')

if __name__ == '__main__':
    main()
