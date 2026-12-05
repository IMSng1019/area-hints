"""按游戏版本解析测试依赖，发布包和第三方模组只复制到本轮实例。"""
import hashlib
import json
import operator
from pathlib import Path
import re
import shutil
import tomllib
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from zipfile import BadZipFile, ZipFile


PROJECTS = {
    "fabric-api": "fabric-api", "xaerominimap": "xaeros-minimap", "xaeroworldmap": "xaeros-world-map",
    "modmenu": "modmenu", "luckperms": "luckperms", "bluemap": "bluemap",
    "sodium": "sodium", "vulkanmod": "vulkanmod",
}
USER_AGENT = "AreasHint/ingame-tests (https://github.com/IMSng1019/area-hints)"
DRIVER_IDS = {"areahint_testdriver", "areahint_test", "areahinttest"}
RELEASE_IDS = {"areas-hint", "areas_hint"}


def _numeric(version):
    return tuple(int(n) for n in (version.split(".") + ["0", "0"])[:3])


def supports_mc(spec, version):
    """筛掉明确不匹配的发行范围；预发布等复杂谓词留给游戏加载器裁决。"""
    if not spec or not version:
        return True
    if isinstance(spec, list):
        return any(supports_mc(alternative, version) for alternative in spec)
    numeric = r"\d+(?:\.\d+){0,2}"
    current = _numeric(version)
    exact = re.fullmatch(rf"\[({numeric})\]", spec)
    if exact:
        return current == _numeric(exact[1])
    if spec[0] in "[(" and "," in spec:
        limits = re.fullmatch(rf"(\[|\()({numeric})?\s*,\s*({numeric})?(\]|\))", spec)
        if not limits:
            return True
        low, high = limits[2], limits[3]
        if low and (current < _numeric(low) or current == _numeric(low) and limits[1] == "("):
            return False
        return not high or current < _numeric(high) or current == _numeric(high) and limits[4] == "]"
    if "||" in spec:
        return any(supports_mc(part.strip(), version) for part in spec.split("||"))
    ops = {"<": operator.lt, ">": operator.gt, "<=": operator.le, ">=": operator.ge, "=": operator.eq}
    for part in spec.split():
        term = re.fullmatch(rf"(<=|>=|=|<|>)?({numeric})", part)
        if term and not ops[term[1] or "="](current, _numeric(term[2])):
            return False
    return True


def mod_info(path, target=None):
    ids, dependencies = set(), set()
    loader = getattr(target, "loader", None)
    mc = getattr(target, "mc", None)
    try:
        with ZipFile(path) as archive:
            names = set(archive.namelist())
            if "fabric.mod.json" in names and loader in (None, "fabric"):
                meta = json.loads(archive.read("fabric.mod.json"))
                if not supports_mc(meta.get("depends", {}).get("minecraft"), mc):
                    return ids, dependencies
                ids.add(meta["id"])
                if meta["id"] == "fabric" and meta.get("name") == "Fabric API":
                    ids.add("fabric-api")
                ids.update(meta.get("provides", ()))
                dependencies.update(meta.get("depends", {}))
            for name in ("META-INF/mods.toml", "META-INF/neoforge.mods.toml"):
                if name not in names or loader == "fabric" or loader == "forge" and "neoforge." in name:
                    continue
                meta = tomllib.loads(archive.read(name).decode("utf-8-sig"))
                required = [entry for entries in meta.get("dependencies", {}).values() for entry in entries
                            if entry.get("mandatory", entry.get("type", "required") == "required")]
                if any(entry["modId"] == "minecraft" and not supports_mc(entry.get("versionRange"), mc)
                       for entry in required):
                    continue
                platforms = {entry["modId"] for entry in required} & {"neoforge", "forge"}
                if loader and platforms and loader not in platforms and not (loader == "neoforge" and mc == "1.20.1"):
                    continue
                ids.update(item["modId"] for item in meta.get("mods", []))
                dependencies.update(entry["modId"] for entry in required)
            if "mcmod.info" in names and loader in (None, "forge"):
                legacy = json.loads(archive.read("mcmod.info").decode("utf-8-sig"), strict=False)
                for item in legacy if isinstance(legacy, list) else legacy.get("modList", []):
                    if item.get("modid") and supports_mc(item.get("mcversion"), mc):
                        ids.add(item["modid"])
                # 旧版 Xaero 在 FML 入口的 @Mod.dependencies 中声明依赖，mcmod.info 的列表为空。
                for mod_id, entry in (("xaerominimap", "xaero/minimap/XaeroMinimapForge.class"),
                                      ("xaeroworldmap", "xaero/map/WorldMap.class")):
                    if mod_id in ids and entry in names:
                        dependencies.update(match.decode("ascii") for match in re.findall(
                            rb"required-(?:after|before):([a-zA-Z0-9_.-]+)", archive.read(entry)))
    except (OSError, BadZipFile, ValueError, KeyError, TypeError):
        pass
    return ids, dependencies


def fetch(url):
    request = Request(url, headers={"User-Agent": USER_AGENT})
    with urlopen(request, timeout=30) as response:
        return response.read()


def copy_required_mods(index, requested, destination):
    wanted = set(requested)
    installed = set()
    while wanted:
        id_ = wanted.pop()
        if id_ in installed or id_ not in index:
            continue
        choices = index[id_]
        if len(choices) != 1:
            raise ValueError(f"{id_} 有多个候选 JAR，请在目标子目录中只放本次要测的版本："
                             + ", ".join(item[0].name for item in choices))
        jar, ids, dependencies = choices[0]
        shutil.copy2(jar, destination / jar.name)
        installed.update(ids)
        wanted.update((dependencies & index.keys()) - installed)
    return installed


def index_mods(directories, target=None, ignored=()):
    index = {}
    for directory in directories:
        local = {}
        for jar in sorted(directory.glob("*.jar")):
            ids, deps = mod_info(jar, target)
            if ids.intersection(ignored):
                continue
            for id_ in ids:
                local.setdefault(id_, []).append((jar, ids, deps))
        for id_, choices in local.items():
            index.setdefault(id_, choices)
    return index


def provision_mod(project, target, cache, downloaded, *, exact=None):
    """递归解析 Modrinth 声明的必需依赖，按内容哈希复用文件。"""
    import uuid

    key = (project, exact)
    if key in downloaded:
        return
    downloaded.add(key)
    if exact:
        meta = json.loads(fetch("https://api.modrinth.com/v2/version/" + exact))
    else:
        query = urlencode({"loaders": json.dumps([target.loader]), "game_versions": json.dumps([target.mc])})
        matches = json.loads(fetch(f"https://api.modrinth.com/v2/project/{project}/version?{query}"))
        if not matches:
            raise ValueError(f"{project} 无适配 {target.key} 的发行文件")
        meta = next((item for item in matches if item["version_type"] == "release"), matches[0])
    if target.mc not in meta["game_versions"] or target.loader not in meta["loaders"]:
        raise ValueError(f"{project} 的版本 {meta['id']} 未声明支持 {target.key}")
    files = meta["files"]
    file = next((f for f in files if f["primary"]), files[0])
    filename = file["filename"]
    if Path(filename).name != filename or not filename.lower().endswith(".jar"):
        raise ValueError(f"无效的模组文件名 {filename}")
    digest = file["hashes"]["sha512"]
    if not re.fullmatch("[0-9a-f]{128}", digest):
        raise ValueError("发布元数据缺少 SHA-512")
    # 依赖下载成功后再发布主文件，网络中断后重试仍可补齐依赖。
    for dep in meta["dependencies"]:
        if dep["dependency_type"] == "required" and (dep["project_id"] or dep["version_id"]):
            provision_mod(dep["project_id"], target, cache, downloaded, exact=dep["version_id"])
    dest = cache / filename
    if not dest.is_file() or hashlib.sha512(dest.read_bytes()).hexdigest() != digest:
        block = fetch(file["url"])
        if hashlib.sha512(block).hexdigest() != digest:
            raise ValueError(f"{filename} 下载后哈希不符")
        temp = cache / (filename + "." + uuid.uuid4().hex + ".tmp")
        temp.write_bytes(block)
        temp.replace(dest)


def install_mods(target, release, game, sources, required_ids, cache, provision=False):
    dest = game / "mods"
    dest.mkdir(exist_ok=True)
    cache.mkdir(parents=True, exist_ok=True)
    wanted = set(required_ids)
    if target.loader == "fabric":
        wanted.add("fabric-api")
    notes = {}

    directories = [*sources, cache]
    available = index_mods(directories, target, RELEASE_IDS | DRIVER_IDS)
    if provision:
        visited = set()
        for id_ in sorted(wanted - available.keys()):
            if id_ not in PROJECTS:
                continue
            try:
                provision_mod(PROJECTS[id_], target, cache, visited)
            except (ValueError, OSError, KeyError) as exc:
                notes[id_] = str(exc)
        available = index_mods(directories, target, RELEASE_IDS | DRIVER_IDS)
    installed = copy_required_mods(available, wanted, dest)
    shutil.copy2(release, dest / release.name)
    return installed, notes
