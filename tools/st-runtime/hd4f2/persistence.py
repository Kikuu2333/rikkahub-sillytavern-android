"""F05 JVM classpath. --r1 asserts the two pre-fix failures, without switching branches."""
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile

here = Path(__file__).parent
root = Path("app/src/main/java/me/rerere/rikkahub")
r1 = "--r1" in sys.argv
base = "2cd00bdd490c9d1b32109f551538ad0d8285fa19"


def read(name):
    path = root / (name + ".kt")
    return sp.check_output(["git", "show", f"{base}:{path}"], text=True) if r1 else path.read_text()


def part(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i)]


service = read("service/ChatService")
methods = [
    ("suspend fun forkConversationAtMessage(", "    suspend fun selectMessageNode("),
    ("private fun UIMessagePart.copyWithForkedFileUrl(", "    fun clearTranslationField("),
    ("suspend fun saveConversation(\n", "    internal suspend fun saveLatestConversation"),
    ("private suspend fun saveCurrent(", "    // ---- 翻译消息"),
    ("private suspend fun finishInterruptedPendingTools(", "    // ---- 跨窗口生活流"),
    ("private fun cancelToolByUser(", "    /**"),
]
# Keep actual job creation, permits, cleanup and first post-cleanup check.
# Stand in for all later setup and Provider code with a request counter.
entries = []
for name, end in [
    ("continueGeneration", "val conversation = getConversationFlow"),
    ("generateSystemNarration", "val currentConversation = session.state"),
    ("impersonateDraft", "val conversation = getConversationFlow"),
    ("triggerGeneration", "handleMessageComplete("),
]:
    entry = part(service, "fun " + name + "(", end)
    entry += "request()\n            } catch (e: Exception) { failure = e }\n        }\n"
    if "val job =" in entry:
        entry += "        session.setJob(job)\n"
    entries.append(entry + "    }")

host = read("ui/pages/chat/ChatSlashHost")
pieces = {
    "BRANCH": part(host, "override fun branchCreate(", "        override fun deleteMessages(")
        .replace("override fun", "fun")
        .replace("catch (e: Exception) {", "catch (e: Exception) { failure = e"),
    "UI": part(host, "fun runOnUiThread(", "    fun hasModel(")
        .replace("android.os.Looper.myLooper() == android.os.Looper.getMainLooper()", "true"),
    "VM": part(read("ui/pages/chat/ChatVM"), "suspend fun forkMessage(", "    // 新会话发出"),
    "COPY": part(read("data/files/FilesManager"), "    fun createChatFilesByContents(",
                 "    fun createChatFilesByByteArrays("),
    "HELPERS": part(service, "private val forkTitleSuffixRegex", "data class ChatError") +
        part(read("data/ai/GenerationLoop"), "internal class GenerationPermit", "class GenerationLoop("),
    "METHODS": "\n".join(part(service, start, end) for start, end in methods) + "\n".join(entries),
}
# Acquire the real target mutex immediately after the new UUID is known.
hook = "val forkConversation = createForkConversation(currentConversation, copiedNodes, existingTitles)"
assert pieces["METHODS"].count(hook) == 1
pieces["METHODS"] = pieces["METHODS"].replace(hook, hook + "\n        beforeSave(forkConversation.id)")
probe = (here / "persistence.kt.in").read_text()
for key, value in pieces.items():
    probe = probe.replace("// " + key + "\n", value + "\n")

with tempfile.TemporaryDirectory() as tmp:
    out = Path(tmp)
    cp = os.environ["MVU_TEST_CP"]
    for name in ["service/ConversationSession", "service/ConversationSessionManager",
                 "data/st/runtime/TavernEvents", "data/repository/NodeIntegrity"]:
        (out / (Path(name).name + ".kt")).write_text(read(name))
    config = read("data/model/ConversationConfig")
    (out / "Config.kt").write_text("package me.rerere.rikkahub.data.model\nimport kotlin.uuid.Uuid\n"
                                  "import me.rerere.ai.core.ReasoningLevel\n" +
                                  part(config, "data class ConversationConfig(", "// 内置搜索是模型"))
    (out / "Persistence.kt").write_text(probe)
    sp.run(["java", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
            "-nowarn", "-Xfriend-paths=" + os.environ["F05_OUT"], "-cp", cp, "-d", out, *out.glob("*.kt")], check=True)
    sp.run(["java", "-cp", f"{out}:{cp}", "fixture.PersistenceKt", str(r1).lower(), tmp], check=True, timeout=60)
