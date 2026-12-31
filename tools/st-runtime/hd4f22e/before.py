"""Execute the original Kotlin bridge entry guard and rendered branch on the frozen source."""
from pathlib import Path
import os, subprocess as sp, tempfile
base = '5ddd1ab8e2ae1f9310b610d06dcdae52e2186304'
path = 'app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt'
src = sp.check_output(['git','show',base+':'+path],text=True)
entry = src.index('fun emitEvent(name: String, payloadJson: String)')
guard = src[entry:src.index('if (name == "mvu_ready"',entry)]
branch = src.index('"panel_rendered" ->')
call = src.index('handleJsLifecycleEvent(name, payloadJson)',entry)
code = r'''
import org.json.JSONObject
val webView = Any()
val calls = mutableListOf<String>()
fun fireEvent(name:String, payload:String) { calls.add(name + payload) }
fun handleJsLifecycleEvent(name:String, payloadJson:String) {
    when(name) {
''' + src[branch:src.index('\n        }\n    }',branch)] + r'''
    }
}
class Bridge(val host:Any?) {
''' + guard + src[call:src.index('\n',call)] + r'''
    }
}
fun main(){
    val payload = """{"messageId":3,"isUser":false}"""
    Bridge(Any()).emitEvent("panel_rendered",payload)
    println("R2.1 panel calls=$calls")
    check(calls.isEmpty())
    Bridge(webView).emitEvent("panel_rendered",payload)
    println("R2.1 main control=$calls")
    check(calls.single() == """character_message_rendered{"args":[3]}""")
}
'''
cp = os.pathsep.join(map(str,Path(os.environ['F05_LIB']).glob('*.jar')))
with tempfile.TemporaryDirectory() as folder:
    file = Path(folder)/'Before.kt'
    file.write_text(code)
    sp.run(['java','-cp',cp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-reflect','-no-stdlib','-cp',cp,'-d',folder,str(file)],check=True)
    sp.run(['java','-cp',folder+os.pathsep+cp,'BeforeKt'],check=True)
