"""检查发布 JAR 的加载元数据、入口、Mixin、语言资源及遗漏的平台依赖。"""

import argparse
import json
import re
from pathlib import Path
import tomllib
from zipfile import ZipFile


def verify(path, forge=False, expected_mc=None):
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
            assert "forge" in deps and "neoforge" not in deps, deps
            # 只有核对过游戏与 Forge 二进制接口的相邻补丁才可共用发布包。
            baseline = re.search(r"-forge-([\d.]+)-", path.name).group(1)
            shared = {"1.18.1": "1.18", "1.19.2": "1.19.1",
                      "1.20.1": "1.20", "1.20.4": "1.20.3", "1.21.1": "1.21",
                      "1.21.8": "1.21.6", "1.21.10": "1.21.9", "26.1.2": "26.1"}
            expected = f"[{shared[baseline]},{baseline}]" if baseline in shared else f"[{baseline}]"
            assert deps["minecraft"] == (expected_mc or expected), deps
            assert "areahint/forge/AreasHintForge.class" in names
            pack = json.loads(jar.read("pack.mcmeta"))["pack"]
            assert "pack_format" in pack or ("min_format" in pack and "max_format" in pack), pack
            if baseline == "1.20.4":
                assert pack["pack_format"] == 22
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
    parser.add_argument("--forge", action="store_true", help="检查 Minecraft Forge 成品")
    parser.add_argument("--minecraft", help="核对预期的 Minecraft 版本区间")
    parser.add_argument("jar", type=Path, nargs="+")
    args = parser.parse_args()
    for artifact in args.jar:
        verify(artifact, args.forge, args.minecraft)
