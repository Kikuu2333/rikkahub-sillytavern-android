"""Run actual pre/post merge repository methods against file SQLite. No Android/Room emulation."""
import os
import subprocess as sp
import tempfile
import sys
from pathlib import Path

j = Path("app/src/main/java/me/rerere/rikkahub/data")
path = j / "repository/ConversationRepository.kt"
before = sp.check_output(["git", "show", f"50f4428c037510fad6dea9c01c518fe9553f5db8:{path}"], text=True)
here = Path(__file__).parent
src = (here / "Database.kt.in").read_text()
src += (here / "Benchmark.kt.in").read_text()
# Reuse the exact production projection, including BLOB affinity and storage type checks.
dao = (j / "db/dao/MessageNodeDAO.kt").read_text()
sql = dao[dao.index('"SELECT id, conversation_id AS owner'):dao.index('    suspend fun historyPage')]
import re
sql = "".join(re.findall(r'"([^"]*)"', sql))
src = src.replace("HISTORY_PROJECTION", sql.replace(":chat", "'$id'").replace(":limit", "$limit").replace(":offset", "$offset"))



def between(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i)]


def revision(ref, file):
    return sp.check_output(["git", "show", f"{ref}:{file}"], text=True)


p2h = "13b315e61c533502fc975d476d227d34030471ef"
u2 = "2da12e3bbf6702e0c7d4b4eae736966678da89b8"
rescue = revision(p2h, j.parent / "ui/pages/rescue/RescueVM.kt")
u22 = "a540b2b8729322b461e8970d68a93dd95b2b3fa9"
for name, body in [("U22", revision(u22, path)), ("Old", before), ("P2H", revision(p2h, path)), ("U2", revision(u2, path)),
                   ("Candidate", path.read_text())]:
    # Use the exact filtering expression of conversationEntityToConversation.
    expr = between(body, "messageNodes = messageNodes", ",\n").split(" = ")[1]
    methods = between(body, "    suspend fun getConversationById", "    suspend fun existsConversationById")
    start = "    private val rescueEpochs" if name in ("U22", "Candidate") else "    internal suspend fun saveBranchData"
    methods += between(body, start, "    suspend fun deleteConversation(")
    methods += between(body, "    private suspend fun loadMessageNodes", "\n}\n")
    if name == "P2H":
        methods += between(rescue, "    private suspend fun dropMessageFromNode", "    fun clearConversation").replace(
            "private suspend", "suspend")
    src += f"""
class {name}(val database: Db, val base: Conversation) {{
    val messageNodeDAO = database
    val favoriteDAO = database
    val conversationDAO = database
    val messageFtsManager = database
    fun conversationToConversationEntity(c: Conversation) = c
    fun conversationEntityToConversation(entity: Entity, messageNodes: List<MessageNode>) =
        base.copy(messageNodes = {expr})
{methods}
}}
"""
legacy_service = revision(u2, j.parent / "service/ChatService.kt")
legacy_vm = revision(u2, j.parent / "ui/pages/rescue/RescueVM.kt")
src += """
class MissingInSession {
    class NotFoundException(message: String) : Exception(message)
    fun getConversationFlow(id: Uuid) = kotlinx.coroutines.flow.MutableStateFlow(Conversation.ofId(id))
    fun changeMessages(id: Uuid, nodes: Set<Uuid>, block: (Conversation) -> Conversation): Unit =
        error("placeholder has no message")
    val chatService = this
    fun dropMessageFromNode(id: Uuid, message: RescueMessage): Boolean = error("unexpected fallback")
"""
first = legacy_service.index("    suspend fun deleteMessage(")
src += legacy_service[first:legacy_service.index("    suspend fun deleteMessage(", first + 1)]
src += "    suspend fun oldResult(conversationId: Uuid, message: RescueMessage): Boolean {\n"
src += between(legacy_vm, "                val removedInSession =", "\n            }").replace(
    "removedInSession.isSuccess ||", "return removedInSession.isSuccess ||")
src += "\n    }\n}\n"
service = (j.parent / "service/ChatService.kt").read_text()
trigger = (j / "service/ProactiveMessageTriggerService.kt").read_text()
src += """
internal class AndroidCalls(val conversationRepo: Candidate, val sessionManager: ConversationSessionManager) {
    val conversationRepository = conversationRepo
    var loadedConversation: Conversation? = null
    val localNodesLock = Any()
    var localNodes = emptyList<MessageNode>()
    val appContext = Unit
    object ProactiveMessageLog {
        enum class Outcome { SKIPPED }
        fun log(vararg ignored: Any) = Unit
    }
    val chatService = this
    var published = 0
    fun publishConversationUpdate(value: Conversation) { published++ }
"""
src += between(service, "    internal suspend fun rescueHistory", "    suspend fun deleteMessage(")
src += between(trigger, "    private suspend fun saveProactiveMessage", "    private fun showProactiveNotification").replace(
    "private suspend", "suspend")
src += "}\n"
fts = (j / "db/fts/MessageFtsManager.kt").read_text()
src += "\n" + between(fts, "    internal fun indexOnCurrentThread", "    suspend fun updateTitle").replace(
    "fun indexOnCurrentThread", "fun Db.indexOnCurrentThread").replace("db.execSQL(", "this.execSQL(")
src += fts[fts.index("private fun UIMessage.extractFtsText"):]
compat = (j / "sync/ForeignBackupCompat.kt").read_text()
src += "object ForeignBackupCompat {\n" + compat[compat.index("    fun sanitizeMessagesJson"):]
backup = (j / "sync/DatabaseBackup.kt").read_text()
src += "\n" + between(backup, "    private fun legacyInventory", "    private fun tableExists")
with tempfile.TemporaryDirectory() as tmp:
    source = Path(tmp) / "Database.kt"
    source.write_text(src)
    jar = Path(tmp) / "db.jar"
    prod = os.environ["F05_OUT"]
    cp = ":".join([prod] + list(map(str, Path(os.environ["F05_LIB"]).glob("*.jar"))))
    sp.run(["java", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib",
            "-no-reflect", "-nowarn", "-cp", cp, "-Xfriend-paths=" + prod, "-d", jar, source], check=True)
    sp.run(["java", "-Xmx1536m", "-cp", f"{jar}:{cp}", "me.rerere.rikkahub.data.repository.DatabaseKt", tmp, *sys.argv[1:]], check=True)
