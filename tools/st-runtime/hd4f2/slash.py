"""F14.1. Run at repository root with the F05 standalone classpath. --r3 checks the negative controls."""
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile

here = Path(__file__).parent
root = Path("app/src/main/java/me/rerere/rikkahub")
r3 = "--r3" in sys.argv
base = "b162d3c86451a5cd223282972c7145008ffbaad9"


def source(name):
    path = root / (name + ".kt")
    return sp.check_output(["git", "show", f"{base}:{path}"], text=True) if r3 else path.read_text()


def part(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i)]


manager = source("data/st/runtime/TavernRuntimeManager")
page = source("ui/pages/chat/ChatPage")
host = source("ui/pages/chat/ChatSlashHost")
vm = source("ui/pages/chat/ChatVM")
service = source("service/ChatService")
# Keep both original admission queues, the actual runner wiring and the final transaction fence.
# Other commands, Android UI, regex/config preparation, SQL and network are outside this probe.
pieces = {
    "ACCESS": "" if r3 else part(manager, "internal class SlashAccess(", "\n/**"),
    "CURRENT": "" if r3 else part(vm, "    internal fun isSlashSessionCurrent", "\n    /**") +
        part(service, "    internal fun ownsSession", "\n    /**"),
    "RUNNER": next(line for line in manager.splitlines() if "var slashRunner:" in line),
    "BIND": part(page, "TavernRuntimeManager.slashRunner =", "TavernRuntimeManager.quietGenerator ="),
    "COMMAND": part(manager, "fun panelCommand(payloadJson:", "\n        /**").replace(
        "android.os.SystemClock.elapsedRealtime()", "now"),
    "DOCUMENT": part(manager, "private val panelOwner =", "\n        @JavascriptInterface\n        fun readAllVariables").replace(
        "@JavascriptInterface", ""),
    "ACCEPTS": part(manager, "private fun accepts(source:", "\n        @JavascriptInterface"),
    "DISPATCH": part(manager, "private fun dispatchPanelCommand(", '            "send_as_assistant"') +
        part(manager, '            "trigger_slash" ->', '            "emit_event" ->') + "\n        }\n        return true\n    }",
    "HOST": part(host, "internal fun buildChatSlashHost(", "    fun worker()"),
    "INSERT": part(host, "        override fun insertMessage(", "        override fun continueGen("),
    "INPUT": part(host, "        override fun setInput(", "        override fun getMessages(").replace(
        "kotlinx.coroutines.Dispatchers.Main.immediate", "Dispatchers.Unconfined"),
    "VM": part(vm, "    fun handleInsertMessage(", "    /**\n     * 生成系统旁白"),
    "SERVICE": part(service, "    fun insertMessage(", "    /** 后台子代理"),
    "TRANSACTION": part(service, "        if (edit != null) {\n            val owner", "\n        val stored = write()"),
}
probe = (here / "slash.kt.in").read_text()
for key, value in pieces.items():
    marker = "// " + key + "\n"
    assert probe.count(marker) == 1, key
    probe = probe.replace(marker, value + "\n")

with tempfile.TemporaryDirectory() as tmp:
    out = Path(tmp)
    cp = os.environ["MVU_TEST_CP"]
    sources = ["data/st/runtime/PanelDraft", "data/st/runtime/TavernEvents", "data/st/tokenizer/TikToken"]
    sources.extend("data/st/script/" + name for name in
                   ("StSlashParser", "StSlashExecutor", "StClosure", "StVectorCompat"))
    for name in sources:
        (out / (Path(name).name + ".kt")).write_text(source(name))
    (out / "Slash.kt").write_text(probe)
    sp.run(["java", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
            "-nowarn", "-Xfriend-paths=" + os.environ["F05_OUT"], "-cp", cp, "-d", out, *out.glob("*.kt")], check=True)
    reply = out / "reply.json"
    sp.run(["java", "-cp", f"{out}:{cp}", "fixture.SlashKt", str(r3).lower(), reply], check=True, timeout=60)
    if not r3:
        sp.run(["node", here / "slash.cjs", reply], check=True, timeout=30)
