"""Replay first and subsequent measurements with pinned AndroidX bodies and real cache keys."""
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile

here = Path(__file__).parent
layout = here.parent.parent / 'p2d/layout.py'
exec(layout.read_text().split('ui = (rich')[0], env := {})
part, rich, cp = (env[k] for k in ('part', 'rich', 'cp'))
before = '--before' in sys.argv
base = '870a08f4133d3b385ed6e16435ec49b490fafbaa'

def source(name):
    path = rich / (name + '.kt')
    return sp.check_output(['git', 'show', f'{base}:{path}'], text=True) if before else path.read_text()

ui = source('HtmlWebViewBlock')
assert env['modifier'](ui) == 'true'
code = layout.with_name('Layout.kt').read_text().split('private fun measure(match')[0]
code = code.replace('// BOX', part(env['box'], 'if (measurables.isEmpty())', '\n    }\n}'))
code = code.replace('// FILL', part(env['size'].split('private class FillNode(')[1], 'val minWidth: Int', '\n    }\n}'))
code = code.replace('Direction.Both', 'Direction.Horizontal')
code += part(env['holder'], 'private fun obtainMeasureSpec', '\n\n') + '\n'
pool = source('PanelWebViewPool')
code += pool[pool.index('internal data class PanelHeightKey'):]
probe = (here / 'Width.kt.in').read_text()
probe = probe.replace('// LAZY', part(env['lazy'], 'val childConstraints =', 'override fun getAndMeasure'))
measure, = env['read']('foundation/foundation', '5b58cea5db2583142e4b4b39dce10cbd75722bd06ab35161f06f987be90a53f1',
                       'LazyListMeasure')
probe = probe.replace('// POSITION', 'var ' + part(measure, 'currentMainAxis = itemsScrollOffset\n        items.fastForEach', 'extraItemsAfter.fastForEach'))
if not before:
    assert 'BoxWithConstraints(modifier.fillMaxWidth()) {' in ui
    assert 'BoundPanel(session, html, availableWidthPx,' in ui
    assert 'Column(modifier = Modifier.fillMaxWidth()) {' in ui
    probe = probe.replace('// CONSTRAINTS', part(ui, 'val availableWidthPx =', '\n'))
probe = probe.replace('// STATE', part(ui, 'var widthPx by', 'val heightOwner ='))
probe = probe.replace('// HEIGHT', part(ui, 'if (heightDp > 0) Modifier', '\n                )'))
probe = probe.replace('// SIZE', part(ui, 'heightOwner.box = it', '\n                }'))
code += probe.replace('BEFORE', str(before).lower()).replace('by remember(', 'by remember<Cell>(')
with tempfile.TemporaryDirectory() as work:
    kt = Path(work) / 'Width.kt'
    kt.write_text(code)
    jar = str(Path(work) / 'width.jar')
    sp.run(['java', '-XX:TieredStopAtLevel=1', '-cp', cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-no-stdlib', '-no-reflect', '-nowarn', '-cp', cp, '-d', jar, kt], check=True)
    sp.run(['java', '-cp', jar + os.pathsep + cp, 'WidthKt'], check=True)
