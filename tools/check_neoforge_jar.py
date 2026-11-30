"""检查发布 JAR 的加载元数据、入口、Mixin、语言资源及遗漏的平台依赖。"""

import argparse
import json
from pathlib import Path
import tomllib
from zipfile import ZipFile


def verify(path, forge=False):
    root = Path(__file__).resolve().parents[1]
    with ZipFile(path) as jar:
        names = set(jar.namelist())
        descriptors = names & {"META-INF/neoforge.mods.toml", "META-INF/mods.toml"}
        assert len(descriptors) == 1 and "fabric.mod.json" not in names, path
        descriptor = descriptors.pop()
        metadata = tomllib.loads(jar.read(descriptor).decode("utf-8"))
        mod, = metadata["mods"]
        assert mod["modId"] == "areas_hint" and "${" not in mod["version"], mod
        deps = {dep["modId"]: dep["versionRange"] for dep in metadata["dependencies"]["areas_hint"]}
        assert "minecraft" in deps and ("forge" in deps or "neoforge" in deps), deps
        assert all("${" not in value for value in deps.values()), deps
        if forge:
            assert descriptor == "META-INF/mods.toml" and metadata["modLoader"] == "javafml"
            assert deps.get("minecraft") == "[1.20.4]" and "forge" in deps and "neoforge" not in deps, deps
            assert "areahint/forge/AreasHintForge.class" in names
            assert json.loads(jar.read("pack.mcmeta"))["pack"]["pack_format"] == 22
        else:
            assert "areahint/neoforge/AreasHintNeoForge.class" in names
        configs = {entry["config"] for entry in metadata.get("mixins", [])}
        # 旧加载器从清单读取 MixinConfigs，清单长行允许折行。
        manifest = jar.read("META-INF/MANIFEST.MF").decode().replace("\r\n", "\n").replace("\n ", "")
        for line in manifest.splitlines():
            if line.startswith("MixinConfigs: "):
                configs.update(name.strip() for name in line.split(": ", 1)[1].split(","))
        assert {"areas-hint.mixins.json", "areas-hint.client.mixins.json"} <= configs
        if forge:
            assert "areas-hint.forge-client.mixins.json" in configs
        for config in configs:
            mixins = json.loads(jar.read(config))
            if forge:
                assert mixins.get("minVersion"), config
            for section in ("mixins", "client", "server"):
                for name in mixins.get(section, []):
                    assert (mixins["package"] + "." + name).replace(".", "/") + ".class" in names, name
        for language in (root / "src/main/resources/assets/areas-hint/lang").glob("*.json"):
            assert jar.read("assets/areas-hint/lang/" + language.name) == language.read_bytes(), language
        classes = [name for name in names if name.startswith("areahint/") and name.endswith(".class")]
        for name in classes:
            bytecode = jar.read(name)
            assert b"net/fabricmc/" not in bytecode and b"net/minecraft/class_" not in bytecode, name
            if forge:
                assert b"net/neoforged/" not in bytecode and b"areahint/neoforge/" not in bytecode, name
        print(f"{path.name}  Minecraft {deps['minecraft']}  {len(classes)} classes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--forge", action="store_true", help="检查 Minecraft Forge 1.20.4 成品")
    parser.add_argument("jar", type=Path, nargs="+")
    args = parser.parse_args()
    for artifact in args.jar:
        verify(artifact, args.forge)
