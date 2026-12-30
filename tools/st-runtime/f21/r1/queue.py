"""Run from repo root with F05_LIB, Chromium and Playwright. No APK."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile

here = Path(__file__).parent
rev = '870a08f4133d3b385ed6e16435ec49b490fafbaa' if '--before' in sys.argv else 'worktree'
exec((here.parent.parent / 'p2b-viewport.py').read_text().split('# Compile both')[0], env := {})
stubs = env['stubs']
stubs['android.os'] = stubs['android.os'].replace('class Handler(l:Looper) {', '''class Handler(l:Looper) {
    companion object {
        var timer: Runnable? = null
        val tasks = ArrayDeque<Runnable>()
        fun drain() { while (tasks.isNotEmpty()) tasks.removeFirst().run() }
    }''').replace('error("unexpected delayed work")', 'timer = r').replace('r.run()', 'tasks.add(r)')
stubs['android.webkit'] = stubs['android.webkit'].replace('val js =', 'var loads = 0; val js =').replace(
    'error("unexpected navigation")', 'loads++')
path = env['root'] / 'PanelMountState.kt'
with tempfile.TemporaryDirectory() as work:
    tmp = Path(work)
    for pkg, code in stubs.items():
        (tmp / (pkg + '.kt')).write_text('package ' + pkg + '\n' + code)
    (tmp / path.name).write_text(path.read_text() if rev == 'worktree' else
                                 sp.check_output(['git', 'show', f'{rev}:{path}'], text=True))
    jar = str(tmp / 'bridge.jar')
    cp = env['cp']
    sp.run(['java', '-XX:TieredStopAtLevel=1', '-cp', cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-no-stdlib', '-no-reflect', '-nowarn', '-cp', cp, '-d', jar, tmp, here / 'Queue.kt'], check=True)
    sp.run(['node', here / 'queue.cjs', rev, jar + os.pathsep + cp], check=True)
