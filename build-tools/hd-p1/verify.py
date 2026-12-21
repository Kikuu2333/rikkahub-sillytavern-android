"""Fail closed before publication. Run from repo root on the signed Release APK."""
import hashlib
import io
import json
import os
import re
import runpy
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZipFile

from dex import verify_dex

if not __debug__:
    raise SystemExit("Assertions required")

env = os.environ
apk = Path("app-release.apk")
print("APK", apk.stat().st_size, "bytes", hashlib.file_digest(apk.open("rb"), "sha256").hexdigest())
sig = Path("signer.log").read_text()
cert = Path("gradle/mvu-debug-certificate.sha256").read_text().strip()
assert "Number of signers: 1" in sig.splitlines()
assert f"Signer #1 certificate SHA-256 digest: {cert}" in sig.splitlines()
for scheme in (2, 3):
    assert re.search(rf"^Verified using v{scheme} scheme .*: true$", sig, re.M)

android = "{http://schemas.android.com/apk/res/android}"
manifest = ET.parse("manifest.xml").getroot()
app = manifest.find("application")
sdk = manifest.find("uses-sdk")
assert manifest.get("package") == env["EXPECTED_ID"]
assert manifest.get(android + "versionCode") == "257"
assert manifest.get(android + "versionName") == "3.4.0"
assert sdk.get(android + "minSdkVersion") == "26"
assert sdk.get(android + "targetSdkVersion") == "37"
assert app.get(android + "debuggable", "false") == "false"
badging = Path("apk-badging.log").read_text()
assert "application-debuggable" not in badging
assert "native-code: 'arm64-v8a'" in badging.splitlines()
assert "application-label:'" + env["EXPECTED_LABEL"] + "'" in badging.splitlines()
print(env["EXPECTED_ID"], env["EXPECTED_LABEL"], "3.4.0 (257) min26 target37 arm64-v8a debuggable=false")

def authorities(application):
    return {a for provider in application.findall("provider")
            for a in provider.get(android + "authorities", "").split(";") if a}


expected = {env["EXPECTED_ID"] + suffix for suffix in (".fileprovider", ".documents", ".androidx-startup")}
print("Release authorities", sorted(authorities(app)))
assert expected <= authorities(app)
assert not manifest.get(android + "sharedUserId")
schema, = Path("app/schemas").glob("*/34.json")
db = json.loads(schema.read_text())["database"]
assert db["version"] == 34 and db["identityHash"] == "22de108f89f9fcd4880cc27f032991cf"
for scheme in (2, 3):
    assert re.search(rf"^Verified using v{scheme} scheme .*: true$", Path("previous-signer.log").read_text(), re.M)
previous = ET.parse("previous-manifest.xml").getroot()
assert previous.get(android + "versionCode") == "256"
assert previous.get(android + "versionName") == "3.4.0"
for field in ("package", android + "sharedUserId"):
    assert previous.get(field) == manifest.get(field), field
old_app = previous.find("application")
assert old_app.get(android + "debuggable", "false") == "false"
print("HD-U3B Release authorities", sorted(authorities(old_app)))
assert authorities(old_app) == authorities(app)
for field in ("defaultToDeviceProtectedStorage", "directBootAware", "allowBackup"):
    assert old_app.get(android + field, "false") == app.get(android + field, "false")
for path in ("previous/app-release.apk", "app-release.apk"):
    with ZipFile(path) as package:
        markers = {b"22de108f89f9fcd4880cc27f032991cf", b"rikka_hub", b"rikkahub_browser_login",
                   b"st_runtime/vars.json", b"plugin_settings", b"settings", b"browser_login_vault", b"AndroidKeyStore"}
        for name in package.namelist():
            if re.fullmatch(r"classes\d*\.dex", name):
                data = package.read(name)
                markers = {key for key in markers if key not in data}
        assert not markers, (path, markers)
        print(path, "Room v34 identity, DB name and LoginVault markers present")
print("PASS HD-U3B Release to Release static update checks")

build = Path("build.log").read_text()
for task in ("(?:minify|optimize)ReleaseWithR8", "stripChaquopyTests", "packageRelease"):
    match = re.search(rf"^> Task :app:{task}\s*$", build, re.M)
    assert match, task
    print(match[0].strip())
mapping = Path("app/build/outputs/mapping/release/mapping.txt")
with mapping.open() as f:
    assert "# compiler: R8" in f.read(2048)
print("R8 mapping bytes", mapping.stat().st_size)
for line in build.splitlines():
    if "rofile" in line and line.startswith("> Task :app:") or "Chaquopy 瘦身" in line:
        print(line)
assert re.search(r"requirements-common.imy: .*丢弃 [1-9]", build)
drop = runpy.run_path("build-tools/strip_chaquopy.py")["should_drop"]

with ZipFile(apk) as z:
    assert z.testzip() is None
    assert len(z.namelist()) == len(set(z.namelist()))
    resources = z.read("resources.arsc")
    for marker in ("HD-3B.4 Release", env["SOURCE_SHA"], env["GITHUB_SHA"], env["BUILD_UTC"]):
        assert any(marker.encode(codec) in resources for codec in ("utf8", "utf-16-le")), marker
    print("About stamp", env["SOURCE_SHA"], env["GITHUB_SHA"], env["BUILD_UTC"])
    for folder in ("web/src/main/resources/static", "app/src/main/assets/st-runtime", "app/src/main/assets/webui"):
        root = Path(folder)
        entries = set()
        for p in sorted(root.rglob("*")):
            if p.is_file():
                key = p.relative_to(root.parent if root.name == "static" else root.parent.parent).as_posix()
                assert z.read(key) == p.read_bytes(), key
                entries.add(key)
        assert entries
        print(folder, len(entries), "byte-identical")
    required = ["st-runtime/shims/inject-shims.js", "st-runtime/st-compat/script.js", "st-runtime/generation-hooks.js", "st-runtime/st-compat/openai.js", "st-runtime/runtime.js", "st-runtime/shims/event-shims.js", "st-runtime/shims/lorebook-shims.js",
                "st-runtime/mvu/bundle.js", "webui/app.js"]
    if env["EXPECTED_ID"].endswith(".debug"):
        required += ["st-runtime/shims/message-data.js", "st-runtime/shims/native-events.js"]
    for name in required:
        data = z.read("assets/" + name)
        assert data
        print(name, hashlib.sha256(data).hexdigest())

    libs = {n for n in z.namelist() if n.startswith("lib/") and not n.endswith("/")}
    print("JNI", len(libs), sorted(libs))
    for lib in libs:
        assert lib.startswith("lib/arm64-v8a/") and z.getinfo(lib).file_size, lib
    for source in Path(".").glob("*/src/main/jniLibs/arm64-v8a/*.so"):
        assert "lib/arm64-v8a/" + source.name in libs, source
    for lib in ("libsqlite3x.so", "libsimple.so"):
        assert "lib/arm64-v8a/" + lib in libs
    python_entries = set()
    guard = z.read("lib/arm64-v8a/libhdguard.so")
    assert b"Java_com_soreverse_mcp_nativecore_HdGuard_hdKdfFactor" in guard
    for abi in ("common", "arm64-v8a"):
        entry = f"assets/chaquopy/requirements-{abi}.imy"
        with ZipFile(io.BytesIO(z.read(entry))) as inner:
            python_entries.update(inner.namelist())
            remaining = sum(map(drop, inner.namelist()))
            print(entry, len(inner.namelist()), "remaining candidates", remaining)
            assert inner.testzip() is None
            # With a single target ABI Chaquopy can put all wheels in common.
            # Allow an empty ABI ZIP only if the upstream strip report confirms it.
            count = re.search(rf"requirements-{abi}\.imy: .*丢弃 (\d+), 保留 (\d+)", build)
            assert count, entry
            dropped, kept = map(int, count.groups())
            if abi == "common":
                assert kept > 0 and dropped > 0 and remaining == 0
                assert len(inner.namelist()) == kept
                assert any(n.startswith("numpy/") for n in inner.namelist())
                assert any(n.startswith("pandas/") for n in inner.namelist())
            elif not inner.namelist():
                assert (dropped, kept) == (0, 0)
            else:
                assert len(inner.namelist()) >= kept
    assert any(n.startswith("pypdfium2/") for n in python_entries)
    assert any(n.endswith("libpdfium.so") for n in python_entries)
    print("PASS pypdfium2 and libpdfium")
    for name, magic in (("baseline.prof", b"pro\0"), ("baseline.profm", b"prm\0")):
        path = "assets/dexopt/" + name
        if path in z.namelist():
            data = z.read(path)
            assert len(data) > 8 and data.startswith(magic)
            print(path, len(data), "bytes", data[:8], hashlib.sha256(data).hexdigest())
        else:
            raise AssertionError(path)
    verify_dex(z, mapping)
    checks = {"HistoryStamp", "HistoryScan", "requireSource", "updateNativeEdit", "StaleHistory"}
    with mapping.open(encoding="utf8") as stream:
        for line in stream:
            if "me.rerere.rikkahub.data.repository." in line or "requireSource(" in line or "updateNativeEdit(" in line:
                checks = {k for k in checks if k not in line}
                if not checks:
                    break
    assert not checks, checks
    print("PASS U2 HistoryStamp, scan, native edit and source guard in R8 mapping")
    # Verify the optimized APK has both the viewport writer and the bounded reader.
    panel_markers = {"无法确认会话完整性".encode(), "会话已被其他操作更新，已阻止覆盖".encode(), b"window.__rikkaViewportHeightPx=", b"--rikka-panel-vh", b"[P2B]",
                     b"[P2F] g=", b"slotGranted=", b"hibernated=", b"closing leases=",
                     b"[P2D]", b"framePx=", b"webPx=", b"slotPx=", b"rectPx=",
                     b"ownerMatch=", b"injectedCss,vhCss,dpr,inner,root", b"screenHeightDp"}
    for name in z.namelist():
        if re.fullmatch(r"classes\d*\.dex", name):
            data = z.read(name)
            panel_markers = {m for m in panel_markers if m not in data}
    assert not panel_markers, panel_markers
    print("PASS HD-P2B viewport and HD-P2D geometry, HD-P2F session DEX markers")
print("PASS static APK checks. Device smoke test still required.")
