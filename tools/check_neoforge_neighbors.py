"""核对生产命名 NeoForge 成品在相邻 Minecraft 版本实际引用的映射成员。

python tools/check_neoforge_neighbors.py mod.jar baseline-client.txt neighbor-client.txt
两个文本使用 Mojang 版本清单中 downloads.client_mappings 的原件。
此检查只覆盖 Minecraft 的类和直接成员引用。加载器补丁、注入位置和可选地图另行核对。
"""

import argparse
from collections import defaultdict
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile


PRIMITIVES = dict(zip("boolean byte char short int long float double void".split(), "ZBCSIJFDV"))


def descriptor(type_name):
    dimensions = type_name.count("[]")
    name = type_name.removesuffix("[]" * dimensions) if dimensions else type_name
    return "[" * dimensions + PRIMITIVES.get(name, "L" + name.replace(".", "/") + ";")


def mappings(path):
    classes = set()
    members = set()
    owner = None
    with path.open(encoding="utf-8") as source:
        for line in source:
            if not line.strip() or line.startswith("#"):
                continue
            signature = line.split(" -> ", 1)[0].strip()
            if not line.startswith(" "):
                owner = signature.replace(".", "/")
                classes.add(owner)
                continue
            signature = re.sub(r"^\d+:\d+:", "", signature)
            result, name = signature.split(" ", 1)
            if "(" in name:
                name, args = name.split("(", 1)
                args = args.split(")", 1)[0]
                desc = "(" + "".join(descriptor(t) for t in args.split(",") if t) + ")" + descriptor(result)
            else:
                desc = descriptor(result)
            members.add((owner, name, desc))
    return classes, members


def references(jar, javap):
    with ZipFile(jar) as archive:
        types = [n[:-6].replace("/", ".") for n in archive.namelist()
                 if n.startswith("areahint/") and n.endswith(".class")]
    if "areahint.neoforge.AreasHintNeoForge" not in types:
        raise ValueError("需要含 NeoForge 入口的生产 JAR")
    classes = set()
    members = defaultdict(set)
    pattern = re.compile(r"^\s*#\d+ = (Class|Fieldref|Methodref|InterfaceMethodref)\s+[^/]+// (\S+)")
    # 分批调用 JDK，自适应 Windows 命令行长度和 javap 常量池输出量。
    for start in range(0, len(types), 24):
        command = [javap, "-classpath", str(jar), "-verbose", *types[start:start + 24]]
        listing = subprocess.run(command, stdout=subprocess.PIPE, check=True).stdout.decode("utf-8", "replace")
        for line in listing.splitlines():
            entry = pattern.match(line)
            if not entry:
                continue
            kind, value = entry.groups()
            if kind == "Class":
                classes.add(value.strip('"'))
                continue
            if ":" not in value:
                continue
            target, desc = value.split(":", 1)
            if "." not in target:
                continue
            owner, name = target.rsplit(".", 1)
            classes.add(owner)
            classes.update(re.findall(r"L([^;]+);", desc))
            members[(name.strip('"'), desc)].add(owner)
    if any(c.startswith("net/minecraft/class_") for c in classes):
        raise ValueError("需要 Mojang 生产命名空间，发现 intermediary 引用")
    return classes, members


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("baseline", type=Path)
    parser.add_argument("neighbor", type=Path)
    parser.add_argument("--javap", default="javap")
    args = parser.parse_args()
    source_classes, source_members = mappings(args.baseline)
    target_classes, target_members = mappings(args.neighbor)
    used_classes, used_members = references(args.jar, args.javap)
    missing = sorted((source_classes - target_classes) & used_classes)
    for owner, name, desc in sorted(source_members - target_members):
        if owner in used_members.get((name, desc), set()):
            missing.append(f"{owner}.{name}:{desc}")
    for symbol in missing:
        print(symbol)
    print(f"{args.jar.name} -> {args.neighbor.name}: {len(used_classes & source_classes)} Minecraft classes, "
          f"{sum(owner in used_members.get((name, desc), set()) for owner, name, desc in source_members)} "
          f"direct members, {len(missing)} missing")
    return bool(missing)


if __name__ == "__main__":
    raise SystemExit(main())
