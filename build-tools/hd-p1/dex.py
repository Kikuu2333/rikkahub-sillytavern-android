"""Read DEX definitions (not just constant pools) and runtime method annotations."""
import re
import struct
from pathlib import Path


def definitions(data, wanted):
    def uint(offset):
        return struct.unpack_from("<I", data, offset)[0]

    def leb(offset):
        value = shift = 0
        while True:
            byte = data[offset]
            offset += 1
            value |= (byte & 127) << shift
            if byte < 128:
                return value, offset
            shift += 7

    def string(index):
        _, start = leb(uint(uint(60) + 4 * index))
        return data[start:data.index(0, start)].decode("utf8", "replace")

    def descriptor(index):
        return string(uint(uint(68) + 4 * index))

    for i in range(uint(96)):
        pos = uint(100) + 32 * i
        cls = descriptor(uint(pos))[1:-1].replace("/", ".")
        if cls not in wanted:
            continue
        annotations = uint(pos + 20)
        methods = {}
        offset = uint(pos + 24)
        if offset:
            fields, offset = leb(offset)
            instances, offset = leb(offset)
            direct, offset = leb(offset)
            virtual, offset = leb(offset)
            for _ in range(2 * (fields + instances)):
                _, offset = leb(offset)
            for count in (direct, virtual):
                index = 0
                for _ in range(count):
                    diff, offset = leb(offset)
                    index += diff
                    flags, offset = leb(offset)
                    code, offset = leb(offset)
                    name = string(uint(uint(92) + 8 * index + 4))
                    methods[index] = (name, flags, code)
        exposed = set()
        if annotations:
            start = annotations + 16 + 8 * uint(annotations + 4)
            for j in range(uint(annotations + 8)):
                index, aset = struct.unpack_from("<II", data, start + j * 8)
                for k in range(uint(aset)):
                    item = uint(aset + 4 + k * 4)
                    kind, _ = leb(item + 1)
                    if data[item] == 1 and descriptor(kind) == "Landroid/webkit/JavascriptInterface;":
                        name, flags, code = methods[index]
                        if flags & 1 and code:
                            exposed.add(name)
        yield cls, (list(methods.values()), exposed)


def verify_dex(apk, mapping):
    prefix = "me.rerere.rikkahub."
    bridges = {
        prefix + "data.st.runtime.TavernRuntimeManager$TavernJsBridge": "TavernRuntimeManager.kt",
        prefix + "ui.components.richtext.PanelBridge": "PanelMountState.kt",
        prefix + "ui.pages.chat.RikkaNativeBridge": "WebCardShared.kt",
        prefix + "plugin.ui.PluginMiniAppBridge": "PluginMiniAppPage.kt",
        prefix + "ui.components.richtext.MermaidInterface": "Mermaid.kt",
    }
    room = prefix + "data.db.AppDatabase_Impl"
    guard = "com.soreverse.mcp.nativecore.HdGuard"
    serializers = [prefix + "data.model.Conversation$$serializer",
                   "me.rerere.ai.ui.UIMessage$$serializer"]
    classes = {room, guard, *serializers, *bridges}
    names = {k: k for k in classes}
    with mapping.open() as file:
        for line in file:
            if not line.startswith((" ", "#")) and " -> " in line:
                original, final = line.strip().split(" -> ", 1)
                if original in classes:
                    names[original] = final.rstrip(":")
    found = {}
    for file in apk.namelist():
        if re.fullmatch(r"classes\d*\.dex", file):
            found.update(definitions(apk.read(file), set(names.values())))
    for original, final in sorted(names.items()):
        assert final in found, f"Missing definition {original} -> {final}"
        methods, exposed = found[final]
        print(original, "->", final, len(methods), "methods")
        if original in bridges:
            source, = Path("app/src/main/java").rglob(bridges[original])
            text = source.read_text().split("class " + original.split(".")[-1].split("$")[-1], 1)[1]
            required = set(re.findall(r"@JavascriptInterface\s+fun\s+(\w+)", text))
            print("runtime-visible public JS methods:", len(exposed), sorted(exposed))
            assert required and required <= exposed, (original, required - exposed)
        if original == guard:
            assert original == final and any(n == "hdKdfFactor" and f & 256 for n, f, _ in methods)
        if original == room:
            assert any(n == "<init>" and c for n, _, c in methods)
        if original in serializers:
            assert {"serialize", "deserialize"} <= {n for n, _, c in methods if c}
