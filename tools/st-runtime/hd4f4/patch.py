"""Apply once to the 42753fd asset, or verify the checked-in output with --check."""
import argparse
import hashlib
from pathlib import Path

BUNDLE = Path(__file__).resolve().parents[3] / 'app/src/main/assets/st-runtime/mvu/bundle.js'
INPUT = '14e34d03df13567b8d1f5a4fb80c0ebb6cac5fe2fab057b5164912b598407df3'
PATCHES = [
    ("import{GoogleGenAI as e}", "import*as thoughtGuard from'./thought-guard.js';import{GoogleGenAI as e}"),
    # Collect before the single original update, with independent macro and Ft inputs.
    ('async function $t(e,t){const n=', 'async function $t(e,t,row,swipe){const chunks=thoughtGuard.segments(e,row,swipe);e=chunks.join("\\n");const n='),
    ('a=Ft(substitudeMacros(e));let i,s;', 'a=chunks.map(chunk=>substitudeMacros(chunk)).flatMap(chunk=>Ft(chunk));let i,s;'),
    ('await $t(n,o);const a=getChatMessages', 'await $t(n,o,t);const a=getChatMessages'),
    ('await $t(n.mes,a)', 'await $t(n.mes,a,n)'),
    ('l=SillyTavern.chat[e].mes,await $t(l,c)', 'l=SillyTavern.chat[e],await $t(l.mes,c,l)'),
    # The independent InitVar macro reader must not span two body slices either.
    ('i=n.matchAll(/<(initvar)', 'i=thoughtGuard.segments(n,t,o).flatMap(chunk=>[...chunk.matchAll(/<(initvar)'),
    (r'<\/\1>/gim);let s=!1;const l={};for(const e of i)', r'<\/\1>/gim)]);let s=!1;const l={};for(const e of i)'),
    ('await $t(n,a),console.log', 'await $t(n,a,t,o),console.log'),
    # dr is the regular SETTINGS_READY listener. Pi clones at its own makeLast boundary.
    ('function dr({messages:e}){const t=(0,yt.D)(),n=e.filter',
     'function dr(event){const t=(0,yt.D)(),e=thoughtGuard.extraMessages(event,t.runtimes.is_during_extra_analysis),n=e.filter'),
    ('p.messages=structuredClone(e.messages)', 'p.messages=structuredClone(thoughtGuard.extraMessages(e,true))'),
    # Before structured parsing or last-UpdateVariable extraction can discard delimiters.
    ('function Ro(e,t,n=!1){if(', 'function Ro(e,t,n=!1){e=thoughtGuard.extraResponse(e);if('),
]


def transform(source, reverse=False):
    for old, new in PATCHES:
        target, replacement = (new, old) if reverse else (old, new)
        if source.count(target) != 1:
            raise ValueError(f'Missing or ambiguous MVU patch target {target!r}')
        source = source.replace(target, replacement)
    return source


def patch(original):
    if hashlib.sha256(original).hexdigest() != INPUT:
        raise ValueError('Wrong input or already patched')
    return transform(original.decode()).encode()


def verify(output):
    original = transform(output.decode(), reverse=True).encode()
    if patch(original) != output:
        raise ValueError('Non-reproducible bundle')
    return original


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--check', action='store_true')
    cli.add_argument('file', nargs='?', type=Path, default=BUNDLE)
    args = cli.parse_args()
    data = args.file.read_bytes()
    if args.check:
        verify(data)
    else:
        data = patch(data)
        verify(data)
        args.file.write_bytes(data)
    print(hashlib.sha256(data).hexdigest())
