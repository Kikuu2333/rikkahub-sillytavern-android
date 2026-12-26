"""Run with the F05 standalone classpath. --r3 checks B03/04/09, --before-r1 reproduces R4."""
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile

here = Path(__file__).parent
root = Path("app/src/main/java/me/rerere/rikkahub")
r3 = "--r3" in sys.argv
before = "--before-r1" in sys.argv
base = "9862394cc637d23f19b0dfdb46b9f1301a866e07" if before else "b162d3c86451a5cd223282972c7145008ffbaad9"


def source(name):
    path = root / (name + ".kt")
    return sp.check_output(["git", "show", f"{base}:{path}"], text=True) if r3 or before else path.read_text()


def part(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i)]


manager = source("data/st/runtime/TavernRuntimeManager")
page = source("ui/pages/chat/ChatPage")
host = source("ui/pages/chat/ChatSlashHost")
vm = source("ui/pages/chat/ChatVM")
service = source("service/ChatService")
# Keep both original admission queues, the actual runner wiring and the final transaction fence.
# Replace Android UI, regex/config preparation, SQL and network. Keep R3 and pre-R1 controls reproducible.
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
    "INSERT": part(host, "        override fun insertMessage(", "        override fun impersonate("),
    "INPUT": part(host, "        override fun setInput(", "        override fun getMessages(").replace(
        "kotlinx.coroutines.Dispatchers.Main.immediate", "Dispatchers.Unconfined"),
    "VM": part(vm, "    fun handleInsertMessage(", "    /**\n     * 生成系统旁白"),
    "SERVICE": part(service, "    fun insertMessage(", "    /** 后台子代理"),
    "TRANSACTION": part(service, "        if (edit != null) {\n            val owner", "\n        val stored = write()"),
}
candidate = not (r3 or before)
for marker in ("PERMISSIONS", "CALLBACKS", "ACTIONS", "FIXTURES", "CASES", "NARRATION", "GENERATION", "BOUND"):
    pieces[marker] = ""
if candidate:
    pieces["BOUND"] = part(manager, "        private fun bridgeSlashAccess", "        @JavascriptInterface").replace(
        "private fun bridgeSlashAccess", "fun bridgeSlashAccess")
    pieces["PERMISSIONS"] = part(host, "        override fun checkCommand(", "        override fun insertMessage(")
    pieces["CALLBACKS"] = part(host, "    suspend fun waitUntilNotGenerating", "    /**\n     * [P0")
    pieces["CALLBACKS"] += part(host, "    fun commitSettings(", "    fun currentAssistant()")
    pieces["ACTIONS"] = (
        part(host, "        override fun impersonate(", "        override fun persona(")
        + part(host, "        override fun hideMessages(", "        // ---- ST Checkpoints")
        + part(host, "        override fun deleteMessages(", "        override fun injectPrompt(")
        + part(host, "        override fun quickReply(", "        override fun quickReplyArg(")
        + part(host, "        override fun executeExtendedCommand(", "            val s = latestSettings()")
        + "            val s = workingSettings\n            return when (cmd) {\n"
        + part(host, '                "regenerate" ->', '                "message-name"')
        + part(host, '                "theme" ->', '                "context" ->')
        + "                else -> null\n            }\n        }"
    ).replace("kotlinx.coroutines.Dispatchers.Main.immediate", "Dispatchers.Unconfined")
    pieces["FIXTURES"] = (
        part(manager, "    internal fun nativeSlashAccess", "    /** 由 UI 层注入：静默生成直连通道")
        + part(page, "    fun guardSlashDraft(", "    // 输入框里未被 ChatInput")
        + part(host, "internal fun parseMessageRange(", "\n\n/**")
        + part(vm, "    fun stopGeneration(", "    /** 官方 /continue")
        + part(vm, "    fun deleteChatMessageIndices(", "    fun saveConversationAsync(")
        + part(vm, "    fun updateConversation(newConversation:", "    fun toggleMessageFavorite(")
        + part(service, "    suspend fun stopGeneration(", "    // ---- 后台触发源")
    )
    pieces["GENERATION"] = part(source("data/ai/GenerationLoop"), "internal class GenerationPermit", "class GenerationLoop(")
    pieces["NARRATION"] = part(service[service.index("    fun generateSystemNarration("):],
                               "                val node = UIMessage(", "            } catch (e: Exception)")
    pieces["CASES"] = (here / "permissions.kt.in").read_text()
probe = (here / "slash.kt.in").read_text()
for key, value in pieces.items():
    marker = "// " + key + "\n"
    assert probe.count(marker) == 1, key
    probe = probe.replace(marker, value + "\n")

with tempfile.TemporaryDirectory() as tmp:
    out = Path(tmp)
    cp = os.environ["MVU_TEST_CP"]
    sources = ["data/st/runtime/PanelDraft", "data/st/runtime/TavernEvents", "data/st/tokenizer/TikToken"]
    if candidate:
        sources.extend(["data/st/runtime/TavernMessageVisibility", "service/ConversationSession"])
    sources.extend("data/st/script/" + name for name in
                   ("StSlashParser", "StSlashExecutor", "StClosure", "StVectorCompat"))
    for name in sources:
        (out / (Path(name).name + ".kt")).write_text(source(name))
    (out / "Slash.kt").write_text(probe)
    sp.run(["java", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
            "-nowarn", "-Xfriend-paths=" + os.environ["F05_OUT"], "-cp", cp, "-d", out, *out.glob("*.kt")], check=True)
    reply = out / "reply.json"
    sp.run(["java", "-cp", f"{out}:{cp}", "fixture.SlashKt", str(r3).lower(), reply, str(before).lower()], check=True, timeout=60)
    if not r3 and not before:
        sp.run(["node", here / "slash.cjs", reply], check=True, timeout=30)
