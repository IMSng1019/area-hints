"""检查旧 Forge 成品的加载入口、字节码版本、重混淆结果和语言资源。"""
import argparse
import json
import tomllib
from pathlib import Path
from zipfile import ZipFile


def verify(path, minecraft):
    root = Path(__file__).resolve().parents[1]
    props = dict(line.split("=", 1) for line in (root / "gradle.properties").read_text(encoding="utf-8").splitlines()
                 if "=" in line and not line.startswith("#"))
    version = props["mod_version"].strip()
    assert path.name == f"area-hints-forge-{minecraft}-{version}.jar", path
    legacy = minecraft in ("1.7.10", "1.8.9", "1.12.2")
    with ZipFile(path) as jar:
        names = set(jar.namelist())
        if legacy:
            mod, = json.loads(jar.read("mcmod.info"))
            assert (mod["modid"], mod["mcversion"], mod["version"]) == ("areas_hint", minecraft, version)
            entry = "areahint/classic/LegacyForge.class"
        else:
            metadata = tomllib.loads(jar.read("META-INF/mods.toml").decode())
            mod, = metadata["mods"]
            assert mod["modId"] == "areas_hint" and mod["version"] == version
            assert metadata["modLoader"] == "javafml"
            deps = {d["modId"]: d["versionRange"] for d in metadata["dependencies"]["areas_hint"]}
            assert deps["minecraft"] == f"[{minecraft}]" and "forge" in deps
            assert json.loads(jar.read("pack.mcmeta"))["pack"]["pack_format"] == {"1.14.4": 4, "1.16.5": 6}[minecraft]
            entry = "areahint/classic/fml/ClassicForgeMod.class"
        assert {entry, "areahint/classic/ClassicAreas.class", "assets/areas-hint/icon.png"} <= names
        screen = "LegacyEditorScreen" if legacy else "fml/EditorScreen"
        for component in (screen, "ClassicEditor", "ClassicCanvas", "ClassicChanges", "ClassicCommands", "ClassicDocuments",
                          "ClassicLanding", "ClassicEasyAdd", "ClassicServerSettings", "ClassicIntegrations",
                          "ClassicGeometryCommands", "ClassicMenu", "ClassicLanguage", "ClassicSounds", "xaero/ClassicXaero",
                          "ClassicAreaTree", "ClassicPen", "BoundaryBrush", "ClassicMenuFlow", "ClassicMenuServer",
                          "ClassicHud", "ClassicLocalWorld", "ClassicAreaLog", "xaero/ClassicMapTerrain",
                          "LegacyEasyAddScreen" if legacy else "fml/EasyAddScreen"):
            assert f"areahint/classic/{component}.class" in names, component
        assert ("areahint/classic/ClassicBlueMap.class" in names) == (not legacy)
        assert not any(name.startswith(("de/bluecolored/bluemap/", "net/luckperms/api/")) for name in names)
        assert not names.intersection({"fabric.mod.json", "META-INF/neoforge.mods.toml"})
        classes = [jar.read(name) for name in names if name.endswith(".class")]
        for bytecode in classes:
            assert bytecode[:4] == b"\xca\xfe\xba\xbe" and int.from_bytes(bytecode[6:8], "big") == 52
        # MCP 开发名若残留在调用点，在玩家的 SRG 环境中无法链接。
        assert not any(b"getUniqueID" in c or b"ticksExisted" in c for c in classes), "MCP bytecode"
        for source in (root / "src/main/resources/assets/areas-hint/lang").glob("*.json"):
            assert jar.read("assets/areas-hint/lang/" + source.name) == source.read_bytes(), source
            if legacy:
                parts = source.stem.split("_")
                if minecraft != "1.12.2":
                    parts[1] = parts[1].upper()
                contents = jar.read("assets/areas-hint/lang/" + "_".join(parts) + ".lang").decode()
                keys = {line.partition("=")[0] for line in contents.splitlines() if "=" in line}
                assert keys == set(json.loads(source.read_bytes())), source
        print(f"{path.name}  {len(classes)} Java 8 classes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("minecraft", choices=("1.7.10", "1.8.9", "1.12.2", "1.14.4", "1.16.5"))
    parser.add_argument("jar", type=Path)
    args = parser.parse_args()
    verify(args.jar, args.minecraft)
