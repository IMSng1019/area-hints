"""检查当前 Fabric 成品对正式版的覆盖，防止漏包、重复覆盖及意外放宽版本范围。"""

from pathlib import Path
import json
import re
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
RELEASES = {
    "1.16.5",
    "1.18", "1.18.1", "1.18.2",
    "1.19", *(f"1.19.{patch}" for patch in range(1, 5)),
    "1.20", *(f"1.20.{patch}" for patch in range(1, 7)),
    "1.21", *(f"1.21.{patch}" for patch in range(1, 12)),
    "26.1", "26.1.1", "26.1.2", "26.2", "26.3",
}


def release_jars():
    props = dict(re.findall(r"^([^#\s=]+)=(.*)$", (ROOT / "gradle.properties").read_text("utf-8"), re.M))
    for config in sorted((ROOT / "versions").glob("*/gradle.properties")):
        props.update(re.findall(r"^(deps\.[^=]+)=(.*)$", config.read_text("utf-8"), re.M))
    for key, game in props.items():
        if key == f"deps.{game}.minecraft":
            nodes = "modern/versions" if game.startswith("26.") else "versions"
            name = f"{props['archives_base_name']}-fabric-{game}-{props['mod_version']}.jar"
            yield game, ROOT / nodes / game / "build/libs" / name


def main():
    owners = {}
    for baseline, artifact in release_jars():
        with ZipFile(artifact) as jar:
            metadata = json.loads(jar.read("fabric.mod.json"))
            # 检查声明的入口与注入类都随安装包发布，避免版本范围正确却遗漏客户端代码。
            classes = [entry for entries in metadata["entrypoints"].values() for entry in entries]
            for mixin in metadata["mixins"]:
                config = json.loads(jar.read(mixin["config"] if isinstance(mixin, dict) else mixin))
                classes.extend(f"{config['package']}.{name}" for side in ("mixins", "client", "server")
                               for name in config.get(side, []))
            for entry in classes:
                class_name = entry["value"] if isinstance(entry, dict) else entry
                jar.getinfo(class_name.split("::")[0].replace(".", "/") + ".class")
        games = metadata["depends"]["minecraft"]
        if not isinstance(games, list) or baseline not in games:
            raise ValueError(f"{artifact.name} 缺少基线版本 {baseline}")
        for game in games:
            if game in owners:
                raise ValueError(f"{game} 同时匹配 {owners[game]} 和 {artifact.name}")
            owners[game] = artifact.name
        print(f"{', '.join(games)} -> {artifact.name}")
    if owners.keys() != RELEASES:
        raise ValueError(f"缺少 {sorted(RELEASES - owners.keys())}，多出 {sorted(owners.keys() - RELEASES)}")
    print(f"{len(set(owners.values()))} Fabric JARs cover {len(owners)} Minecraft releases")


if __name__ == "__main__":
    main()
