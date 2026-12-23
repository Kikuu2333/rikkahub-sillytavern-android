"""Run from repo root with the f05 classpath. Compare two archived trees, no production edits."""
from pathlib import Path
import subprocess as sp
import tempfile
import sys

base = '2a2c9324324a930dd2ed750335e55761f2677e4a'
candidate = 'f6b19198c1891d3917c1a866ba8cca075f4b8eb9'

# Compile once per tree. Add observations in the temporary probe only. The second
# case keeps the SSE stream open until the collector observes/cancels the raw frame.
instrument = r"""
def instrument(file, old, new):
    source = read(out/file)
    assert source.count(old)==1, old
    put(file,source.replace(old,new))
instrument('F08.kt','    val response=', '''    val controlled=System.getProperty("controlled")=="true"
    // A provider may emit identical final text repeatedly. Acknowledge each request once.
    val done=java.util.concurrent.Semaphore(0)
    val seen=mutableSetOf<String>()
    val response=''')
instrument('F08.kt','exchange.responseBody.use { it.write(bytes) }','''exchange.responseBody.use {
            if(controlled && stream) {
                val n=bytes.size-"data: [DONE]\\n\\n".length
                it.write(bytes,0,n)
                it.flush()
                check(done.tryAcquire(10,java.util.concurrent.TimeUnit.SECONDS))
                it.write(bytes,n,bytes.size-n)
            } else it.write(bytes)
        }''')
for expression, field, target in [('stream()', 'delta','"AAA"'), ('stream(native)','EXP','update')]:
    frame='it.messages.last().toText()'
    observe='println("collector $'+ '{System.nanoTime()} $'+ '{'+frame+'} '+field+'=$'+ '{read("'+field+'")}")'
    predicate=frame+'=='+target
    instrument('F08.kt',expression+'.first { '+predicate+' }',
        expression+'.first { '+observe+'; '+predicate+' }.also { log("cancelled $'+'{System.nanoTime()}"); done.release() }')
    capture=frame+' to read("'+field+'")'
    instrument('F08.kt',expression+'.map { '+capture+' }',
        expression+'.map { ('+capture+').also { pair -> if(pair.first=='+target+' && seen.add(pair.first)) done.release() } }')
instrument('GenerationLoop.kt','messages = messages.onGenerationFinish(','''println("finish enter ${System.nanoTime()}")
                messages = messages.onGenerationFinish(''')
instrument('GenerationLoop.kt','messages = messages.slice(0 until messages.lastIndex) + messages.last().copy(\n                    finishedAt','''println("finish returned ${System.nanoTime()}")
                messages = messages.slice(0 until messages.lastIndex) + messages.last().copy(
                    finishedAt''')
"""
runner = """
failed=False
for controlled in ['false','true']:
    directory=out/controlled
    directory.mkdir()
    for phase in ['save','restart','interrupt','recover']:
        if phase=='recover': assert (directory/'f08.json.partial').exists()
        result=sp.run(run+['-Dcontrolled='+controlled,'fixture.F08Kt',str(directory),phase,'false'])
        print('controlled',controlled,phase,'exit',result.returncode,flush=True)
        if phase=='save' and controlled=='false' and result.returncode:
            failed=True
            break
        assert result.returncode==(73 if phase=='interrupt' else 0)
        if phase=='save': saved=(directory/'f08.json').read_bytes()
        if phase=='restart': (directory/'f08.json').write_bytes(saved)
if failed: sys.exit(2)
"""
failures=[]
for revision in [base, candidate]:
    print(revision, flush=True)
    with tempfile.TemporaryDirectory() as tmp:
        with sp.Popen(['git','archive',revision,'app/src/main/java','app/src/test/java',
                       'ai/src/main/java','tools/st-runtime'],stdout=sp.PIPE) as archive:
            sp.run(['tar','-x','-C',tmp],stdin=archive.stdout,check=True)
            assert archive.wait()==0
        script=Path(tmp)/'tools/st-runtime/f06/macros.py'
        source=script.read_text().split("run=['java'")[0]
        script.write_text(source.replace('jar=Path(os.environ',instrument+'\njar=Path(os.environ')+
                          "run=['java','-cp',f'{out}/probe.jar:{cp}']\n"+runner)
        result=sp.run([sys.executable,script,'--f08','--f10'],cwd=tmp)
        if result.returncode: failures.append((revision,result.returncode))
if failures: sys.exit(f'Failures (2 = unpaced save): {failures}')
