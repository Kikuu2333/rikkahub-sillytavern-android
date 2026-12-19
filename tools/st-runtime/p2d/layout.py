"""Compile selected pinned AndroidX measure bodies with JVM doubles. No Android UI."""
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

rich = Path("app/src/main/java/me/rerere/rikkahub/ui/components/richtext")
base = "f2e25dd509d728ab562bc50d713f2425980c68aa"
cp = os.pathsep.join(map(str, Path(os.environ["F05_LIB"]).glob("*.jar")))
sources = Path(os.environ["COMPOSE_SOURCES"])


def read(module, sha, *names):
    artifact = module.split('/')[-1] + "-android"
    jar = sources / (artifact + ".jar")
    if not jar.exists():
        url = f"https://dl.google.com/dl/android/maven2/androidx/compose/{module}-android/1.12.1/{artifact}-1.12.1-sources.jar"
        subprocess.run(["curl", "-fsSL", url, "-o", jar], check=True)
    assert hashlib.sha256(jar.read_bytes()).hexdigest() == sha
    with zipfile.ZipFile(jar) as z:
        for name in names:
            path, = [p for p in z.namelist() if p.endswith("/" + name + ".kt")]
            yield z.read(path).decode()


def part(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i)]


def modifier(ui):
    body = part(ui, "key(rendererEpoch) {", "if (heightDp == 0)")
    match, = re.findall(r"modifier = Modifier\.(\w+)\(", body)
    assert match in ("fillMaxSize", "matchParentSize")
    assert "Modifier.heightIn(min = CARD_MIN_HEIGHT)" in ui and "Modifier.height(heightDp.dp)" in ui
    assert "CARD_MIN_HEIGHT = 80.dp" in ui and "propagateMinConstraints" not in ui
    return str(match == "matchParentSize").lower()


sources.mkdir(parents=True, exist_ok=True)
box, size = read("foundation/foundation-layout", "479c11250bf673510788d95e40b971134cdba19599f9d5775d8f14780cfe1b44",
                 "Box", "Size")
lazy, = read("foundation/foundation", "5b58cea5db2583142e4b4b39dce10cbd75722bd06ab35161f06f987be90a53f1",
             "LazyListMeasuredItemProvider")
holder, = read("ui/ui", "8ddde80690da97cd840c6f8f59c608701f9e42c245f12f0eabc1434db57e0273",
               "AndroidViewHolder.android")
ui = (rich / "HtmlWebViewBlock.kt").read_text()
old = subprocess.check_output(["git", "show", f"{base}:{rich}/HtmlWebViewBlock.kt"], text=True)
assert modifier(old) == "false" and modifier(ui) == "true"
for line in ("container.stopSampling()", "mountState.onPanelMount", "container.observeHeight(raw)",
             "heightOwner.requestedDp = bounded", "fullscreenGeometry.slot = it"):
    assert line in ui
code = Path(__file__).with_name("Layout.kt").read_text()
code = code.replace("// LAZY", part(lazy, "val childConstraints =", "override fun getAndMeasure"))
code = code.replace("// BOX", part(box, "if (measurables.isEmpty())", "\n    }\n}"))
code = code.replace("// FILL", part(size.split("private class FillNode(")[1], "val minWidth: Int", "\n    }\n}"))
code += part(holder, "private fun obtainMeasureSpec", "\n\n")
code += "\n" + part(ui, "private class PanelGeometry", '@SuppressLint("SetJavaScriptEnabled")')
code += (rich / "PanelWebViewPool.kt").read_text().split("/** GPU 纹理")[1].split("*/", 1)[1]
with tempfile.TemporaryDirectory() as d:
    kt = Path(d) / "Probe.kt"
    kt.write_text(code)
    jar = Path(d) / "probe.jar"
    subprocess.run(["java", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib",
                    "-no-reflect", "-nowarn", "-cp", cp, "-d", jar, kt], check=True)
    subprocess.run(["java", "-cp", str(jar) + os.pathsep + cp, "ProbeKt"], check=True)
