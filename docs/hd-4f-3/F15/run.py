"""Run in baseline checkout. Use F05_LIB, F05_OUT; keep generated code outside repository."""
from pathlib import Path
import os,sys
target=Path(__file__).resolve().parent
f=Path('tools/st-runtime/f06/macros.py')
driver=f.read_text()
setup=driver[:driver.index('jar=Path(os.environ')]
compile=driver[driver.index('jar=Path(os.environ'):driver.index("if '--f20' in sys.argv:",driver.index("run=['java'"))]
sys.argv=[str(f),'--f08']
env={'__file__':str(f)}
exec(setup,env)
o=env['out']
d=env['data']
# Production archive import (no Android URI reader) plus data-class copy on the Settings fixture.
src=(d/'st/import/StImportCompat.kt').read_text()
src=src[src.index('/** 参考 data.export'):src.index('/** 参考 ui.pages.assistant')]
(o/'Archive.kt').write_text('''package fixture
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.datastore.*
import me.rerere.rikkahub.data.st.preset.*
import me.rerere.rikkahub.data.model.*
'''+src)
p=o/'Config.kt'
p.write_text(p.read_text().replace('class Huadeng(', 'data class Huadeng('))
p=o/'F08.kt'
code=p.read_text()
p.write_text(code[:code.index('        val original=listOf')]+(target/'cases.kt.in').read_text()+code[code.index('        val original=listOf'):])
exec((target/"slash.py").read_text())
exec(compile.replace("['java','-cp',cp","['java','-XX:TieredStopAtLevel=1','-cp',cp"),env)
import subprocess as sp
if os.environ.get("PROBE_OUT"): Path(os.environ["PROBE_OUT"]).write_bytes((o/"probe.jar").read_bytes())
sp.run(env['run']+['fixture.F08Kt',str(o)],check=True,timeout=100)
sp.run(env['run']+['org.junit.runner.JUnitCore',*['me.rerere.rikkahub.data.'+n+'Test' for n in ('model.AssistantRegex','model.CardRegexScript','ai.transformers.RegexStreamingTail','ai.transformers.RegexDisplayLayer')]],check=True)
