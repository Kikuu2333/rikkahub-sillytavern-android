"""Run actual pre/post merge repository methods against file SQLite. No Android/Room emulation."""
import os
import subprocess as sp
import tempfile
from pathlib import Path

j = Path("app/src/main/java/me/rerere/rikkahub/data")
path = j / "repository/ConversationRepository.kt"
before = sp.check_output(["git", "show", f"50f4428c037510fad6dea9c01c518fe9553f5db8:{path}"], text=True)
here = Path(__file__).parent
src = (here / "Database.kt.in").read_text()


def between(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i)]


for name, body in [("Old", before), ("Candidate", path.read_text())]:
    # Use the exact filtering expression of conversationEntityToConversation.
    expr = between(body, "messageNodes = messageNodes", ",\n").split(" = ")[1]
    methods = between(body, "    suspend fun getConversationById", "    suspend fun existsConversationById")
    methods += between(body, "    internal suspend fun saveBranchData", "    suspend fun deleteConversation(")
    methods += between(body, "    private suspend fun loadMessageNodes", "\n}\n")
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
    sp.run(["java", "-cp", f"{jar}:{cp}", "me.rerere.rikkahub.data.repository.DatabaseKt", tmp], check=True)
