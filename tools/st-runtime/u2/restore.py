"""Exercise RestoreSchema.verify on file SQLite. The Android suites cover migration and publication."""
import os
import sqlite3
import subprocess as sp
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path("tools").resolve()))
import verify_db_migrations as migrations

sync = Path("app/src/main/java/me/rerere/rikkahub/data/sync")
fixture = Path(__file__).with_name("Database.kt.in").read_text()
cursor = fixture[fixture.index("class Cursor("):fixture.index("    fun exec(sql:")]
src = """import java.security.MessageDigest
import java.sql.*
""" + cursor + """
}
fun main(args: Array<String>) {
    for (file in args) Db(file).use { db ->
        val version = db.query("PRAGMA user_version").use { check(it.moveToFirst()); it.getInt(0) }
        val error = runCatching { RestoreSchema.verify(db, version, 34) }.exceptionOrNull()
        if (file.endsWith(".bad")) check(error is IllegalStateException || error is IllegalArgumentException) { file }
        else check(error == null) { "$file: $error" }
    }
    println("PASS restore preflight: 34 local + 5 upstream layouts, " + args.count { it.endsWith(".bad") } + " refusals")
}
"""
src += (sync / "RestoreShapes.kt").read_text().split("\n", 1)[1]
src += "internal object RestoreSchema" + (sync / "RestoreSchema.kt").read_text().split(
    "internal object RestoreSchema")[1].replace("SupportSQLiteDatabase", "Db")
with tempfile.TemporaryDirectory() as tmp:
    source = Path(tmp) / "Verify.kt"
    source.write_text(src)
    jar = Path(tmp) / "check.jar"
    cp = ":".join(map(str, Path(os.environ["F05_LIB"]).glob("*.jar")))
    sp.run(["java", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib",
            "-no-reflect", "-nowarn", "-cp", cp, "-d", jar, source], check=True)
    cases = []

    def case(v, upstream=False, mutate=""):
        path = Path(tmp) / (str(len(cases)) + (".bad" if mutate else ".db"))
        db = sqlite3.connect(path)
        (migrations.create_upstream_base if upstream else migrations.create_base)(db, v)
        db.execute(f"PRAGMA user_version={v}")
        if not upstream:
            db.execute("INSERT INTO room_master_table VALUES(42,?)", (migrations.tools.load(v)["identityHash"],))
        else:
            db.execute("DROP TABLE room_master_table")
        db.executescript(mutate)
        db.commit()
        db.close()
        cases.append(path)

    for v in range(1, 35):
        case(v)
    for v in range(26, 31):
        case(v, True)
    for mutation in ("PRAGMA user_version=9999", "UPDATE room_master_table SET identity_hash='wrong'",
                     "CREATE TABLE unknown(payload TEXT)", "ALTER TABLE message_node ADD COLUMN payload TEXT",
                     "ALTER TABLE message_node ADD COLUMN more AS (messages)", "DROP TABLE favorites",
                     "CREATE TABLE message_fts_extra(id TEXT)", "DROP TABLE room_master_table"):
        case(34, mutate=mutation)
    case(33, mutate="ALTER TABLE message_node ADD COLUMN payload TEXT")
    case(25, mutate="INSERT INTO knowledge_sources(id) VALUES('keep')")
    sp.run(["java", "-cp", f"{jar}:{cp}", "VerifyKt", *cases], check=True)
