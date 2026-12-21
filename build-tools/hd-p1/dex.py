"""Read DEX definitions (not just constant pools) and runtime method annotations."""
import re
import struct
from pathlib import Path


def instructions(body):
    """Walk DEX instruction boundaries, including switch and array payloads."""
    pc = 0
    while pc < len(body):
        op, hi = body[pc:pc + 2]
        yield pc
        if op == 0 and hi:
            size, = struct.unpack_from("<H", body, pc + 2)
            if hi == 3:
                count, = struct.unpack_from("<I", body, pc + 4)
                width = 4 + (size * count + 1) // 2
            else:
                assert hi in (1, 2)
                width = 4 + size * 2 if hi == 1 else 2 + size * 4
        elif op == 0x18:
            width = 5
        elif op in (0xfa, 0xfb):
            width = 4
        elif (op in (3, 6, 9, 0x14, 0x17, 0x1b, 0x2a, 0x2b, 0x2c, 0xfc, 0xfd)
              or 0x24 <= op <= 0x26 or 0x6e <= op <= 0x72 or 0x74 <= op <= 0x78):
            width = 3
        elif (op in (2, 5, 8, 0x13, 0x15, 0x16, 0x19, 0x1a, 0x1c, 0x1f, 0x20,
                     0x22, 0x23, 0x29, 0xfe, 0xff) or 0x2d <= op <= 0x3d
              or 0x44 <= op <= 0x6d or 0x90 <= op <= 0xaf or 0xd0 <= op <= 0xe2):
            width = 2
        else:
            width = 1
        pc += 2 * width
    assert pc == len(body)


def definitions(data, wanted, edge):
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
                    if code and cls == edge["caller"] and name in edge["from"]:
                        # DEX invoke-{virtual,direct,static,...} and /range have a
                        # 16-bit method index in their second code unit.
                        start = code + 16
                        body = memoryview(data)[start:start + uint(code + 12) * 2]
                        for pc in instructions(body):
                            if body[pc] not in (0x6e, 0x70, 0x71, 0x74, 0x76, 0x77):
                                continue
                            target, = struct.unpack_from("<H", body, pc + 2)
                            if target >= uint(88):
                                continue
                            ref = uint(92) + 8 * target
                            owner, = struct.unpack_from("<H", data, ref)
                            if descriptor(owner) != edge["owner"]:
                                continue
                            called = string(uint(ref + 4))
                            if called in edge["to"]:
                                print("F05 DEX invoke", cls, name, "pc", pc // 2, edge["owner"], called)
                                edge["found"] = True
        exposed = set()
        protos = {}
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
                            proto, = struct.unpack_from("<H", data, uint(92) + 8 * index + 2)
                            base = uint(76) + 12 * proto
                            params = uint(base + 8)
                            args = "".join(descriptor(struct.unpack_from("<H", data, params + 4 + i*2)[0])
                                           for i in range(uint(params) if params else 0))
                            protos.setdefault(name, set()).add("(" + args + ")" + descriptor(uint(base + 4)))
        yield cls, (list(methods.values()), exposed, protos)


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
    loop = prefix + "data.ai.GenerationLoop"
    hooks = prefix + "data.st.runtime.GenerationHooks"
    projection = prefix + "data.st.runtime.GenerationHookProjection"
    classes = {room, guard, *serializers, *bridges, loop, hooks, projection}
    edge = {"from": set(), "to": set(), "found": False}
    # Include inline frames and merged classes, but require executable DEX targets.
    evidence = {key: set() for key in (
        "DynamicPrompts", "InjectionDocument", "InjectedPromptStore", "PendingInjections",
        "GenerationHooks", "GenerationLoop", "PromptInjectionTransformer", "PlaceholderTransformer")}
    original = None
    names = {k: k for k in classes}
    with mapping.open() as file:
        for line in file:
            if not line.startswith((" ", "#")) and " -> " in line:
                original, final = line.strip().split(" -> ", 1)
                owner = final.rstrip(":")
                if original in classes:
                    names[original] = final.rstrip(":")
            elif " -> " in line and "(" in line and not line.lstrip().startswith("#"):
                signature, target = line.strip().rsplit(" -> ", 1)
                origin = signature.split("(")[0].split()[-1]
                source = origin.rsplit(".", 1)[0] if "." in origin else original
                if source and source.startswith(prefix + "data."):
                    key = source.split(".")[-1].split("$")[0]
                    if key in evidence:
                        evidence[key].add((owner, target, origin.split(".")[-1]))
                if original not in (loop, hooks):
                    continue
                signature, final = line.strip().rsplit(" -> ", 1)
                method = signature.split("(")[0].split()[-1].split(".")[-1].split("$")[0]
                if original == loop and method == "generateInternal":
                    edge["from"].add(final)
                if original == hooks and method == "runGenerationHooks":
                    edge["to"].add(final)
    edge.update(caller=names[loop], owner="L" + names[hooks].replace(".", "/") + ";")
    print("F05 R8 GenerationLoop.generateInternal -> GenerationHooks.runGenerationHooks", edge)
    found = {}
    wanted = set(names.values()) | {o for group in evidence.values() for o, _, _ in group}
    for file in apk.namelist():
        if re.fullmatch(r"classes\d*\.dex", file):
            found.update(definitions(apk.read(file), wanted, edge))
    for key, records in evidence.items():
        live = sorted({src for o, t, src in records if o in found and
                       any(n == t and c for n, _, c in found[o][0])})
        print("F06 R8 -> DEX", key, live)
        assert live, key
    for original, final in sorted(names.items()):
        assert final in found, f"Missing definition {original} -> {final}"
        methods, exposed, protos = found[final]
        print(original, "->", final, len(methods), "methods")
        if original in bridges:
            source, = Path("app/src/main/java").rglob(bridges[original])
            text = source.read_text().split("class " + original.split(".")[-1].split("$")[-1], 1)[1]
            required = set(re.findall(r"@JavascriptInterface\s+fun\s+(\w+)", text))
            print("runtime-visible public JS methods:", len(exposed), sorted(exposed))
            assert required and required <= exposed, (original, required - exposed)
        if original.endswith("$TavernJsBridge"):
            assert {"generationListeners", "releaseGenerationHooks", "readGenerationHook",
                    "generationHookActive", "onGenerationHooksResult"} <= exposed
            string = "Ljava/lang/String;"
            expected = {
                "openInjectionFrame": f"({string}){string}",
                "detachInjectionFrame": f"({string}{string})V",
                "editInjections": f"({string}{string})Z",
                "injectionListeners": f"({string}Z)V",
                "readInjection": f"({string}{string}){string}",
                "completeInjection": f"({string}{string}{string})Z",
            }
            for key, signature in expected.items():
                assert key in required and protos.get(key) == {signature}, (key, protos.get(key))
                print("F06 JS", key, signature)
        if original == guard:
            assert original == final and any(n == "hdKdfFactor" and f & 256 for n, f, _ in methods)
        if original == room:
            assert any(n == "<init>" and c for n, _, c in methods)
        if original in serializers:
            assert {"serialize", "deserialize"} <= {n for n, _, c in methods if c}
    assert edge["found"], "Missing optimized generation hook call"
