"""Replay actual 1.12.1 interop bodies. Android events, layout and the parent drag are JVM doubles."""
import os
from pathlib import Path
import subprocess
import tempfile

here = Path(__file__).parent
layout = here.parent.parent / "p2d/layout.py"
exec(layout.read_text().split("ui = (rich")[0], env := {})
part, holder, cp = (env[key] for key in ("part", "holder", "cp"))
interop, = env["read"]("ui/ui", "8ddde80690da97cd840c6f8f59c608701f9e42c245f12f0eabc1434db57e0273",
                       "PointerInteropFilter.android")
drag, = env["read"]("foundation/foundation", "5b58cea5db2583142e4b4b39dce10cbd75722bd06ab35161f06f987be90a53f1",
                    "Draggable")
probe = (here / "Interop.kt.in").read_text()
probe = probe.replace("// STATES", part(interop, "internal var disallowIntercept", "@OptIn"))
probe = probe.replace("// FILTER", part(interop, "private var state = DispatchToViewState.", "\n        }\n}"))
probe = probe.replace("// PICKUP", part(drag, "private fun processAwaitGesturePickup(", "private fun processDraggingState("))
probe = probe.replace("// HOLDER", part(holder, "override fun onNestedScroll(", "\n    }") + "\n    }")
probe = probe.replace("// SIGN", part(holder, "private fun Int.toComposeOffset", "\n"))
with tempfile.TemporaryDirectory() as tmp:
    kt = Path(tmp) / "Interop.kt"
    kt.write_text(probe)
    jar = str(Path(tmp) / "probe.jar")
    subprocess.run(["java", "-XX:TieredStopAtLevel=1", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
                    "-no-stdlib", "-no-reflect", "-nowarn", "-cp", cp, "-d", jar, kt], check=True)
    subprocess.run(["java", "-cp", jar + os.pathsep + cp, "InteropKt"], check=True)
