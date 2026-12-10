"""启动指定加载器的本地真实客户端，启动器的存档与配置只读。"""
import hashlib
from http.client import IncompleteRead
import json
import locale
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from zipfile import BadZipFile, ZipFile, is_zipfile

from fixtures import WORLD, create_world
from mods import install_mods
from targets import ROOT, version_tuple


def game_java(major, explicit=None):
    exe = "java.exe" if os.name == "nt" else "java"
    candidates = []
    for value in (explicit, os.getenv(f"INGAME_JAVA_{major}"), os.getenv(f"JAVA_{major}_HOME"),
                  os.getenv("JAVA_HOME"), shutil.which("java")):
        if value:
            p = Path(value)
            candidates.append(p / "bin" / exe if p.is_dir() else p)
    folders = [ROOT.parent, Path.home() / ".jdks", Path.home() / ".gradle" / "jdks",
               Path("/usr/lib/jvm"), Path("/Library/Java/JavaVirtualMachines")]
    if os.name == "nt":
        pf = Path(os.environ.get("ProgramFiles", "C:/Program Files"))
        folders.extend([pf / "Java", pf / "Eclipse Adoptium", pf / "Microsoft"])
    for folder in folders:
        if folder.is_dir():
            candidates.extend(sorted(folder.glob("*/bin/" + exe)))
            candidates.extend(sorted(folder.glob("*/Contents/Home/bin/" + exe)))
    for path in dict.fromkeys(candidates):
        if not path.is_file():
            continue
        output = subprocess.run([str(path), "-version"], capture_output=True, timeout=10)
        match = re.search(rb'version "(?:1\.)?(\d+)', output.stderr + output.stdout)
        if match and int(match[1]) == major:
            return path.resolve()
        if explicit and path == candidates[0]:
            raise ValueError(f"指定的 Java 不是所需的 Java {major}: {path}")
    raise FileNotFoundError(f"缺少游戏 Java {major}，设置 INGAME_JAVA_{major} 指向对应 JDK")


def find_profile(root, target, selected=None):
    """优先已安装的独立实例，也识别标准启动器的继承配置。"""
    root = Path(root)
    profiles = root / "versions"
    preferred = [selected] if selected else [
        f"{target.mc}-{target.loader.capitalize()}", f"{target.mc}-NeoForge" if target.loader == "neoforge" else "",
        f"fabric-loader-{target.loader_version}-{target.mc}" if target.loader == "fabric" else "",
        f"{target.mc}-forge-{target.loader_version}" if target.loader == "forge" else "",
        f"neoforge-{target.loader_version}" if target.loader == "neoforge" else ""]
    available = {p.name.casefold(): p for p in profiles.iterdir() if p.is_dir()} if profiles.is_dir() else {}
    ordered = [available[key.casefold()] for key in preferred if key and key.casefold() in available]
    if not selected:
        ordered += list(available.values())
    fallback = None
    for path in dict.fromkeys(ordered):
        file = path / (path.name + ".json")
        if not file.is_file():
            continue
        try:
            meta = json.loads(file.read_text("utf-8-sig"))
            libraries = [lib["name"] for lib in meta.get("libraries", [])]
        except (OSError, ValueError, KeyError, TypeError, AttributeError) as exc:
            if selected:
                raise ValueError(f"启动清单无法读取：{file}（{exc}）") from exc
            continue
        tokens = {"fabric": ("net.fabricmc:fabric-loader:",),
                  "forge": ("net.minecraftforge:forge:", "net.minecraftforge:fmlloader:"),
                  "neoforge": ("net.neoforged:neoforge:", "net.neoforged:forge:",
                               "net.neoforged.fancymodloader:loader:")}[target.loader]
        libraries = [lib for lib in libraries if isinstance(lib, str) and lib.startswith(tokens)]
        if not libraries:
            continue
        mc = meta.get("inheritsFrom") or meta.get("clientVersion")
        # 合并后的启动器配置从原版客户端包读取真正版本，以免实例名误导筛选。
        if not mc:
            jar_name = meta.get("jar", path.name)
            client = profiles / jar_name / (jar_name + ".jar")
            if client.is_file():
                try:
                    with ZipFile(client) as archive:
                        if "version.json" in archive.namelist():
                            mc = json.loads(archive.read("version.json"))["id"]
                except (OSError, BadZipFile, ValueError, KeyError) as exc:
                    if selected and target.mc not in path.name:
                        raise ValueError(f"无法从客户端确认游戏版本：{client}（{exc}）") from exc
        if not mc and re.search(rf"(?<![\d.]){re.escape(target.mc)}(?![\d.])", path.name):
            mc = target.mc
        if mc == target.mc:
            if selected or any(target.loader_version in lib.split(":")[2].split("-")
                               or lib.split(":")[2] == target.loader_version for lib in libraries):
                return path.name
            fallback = fallback or path.name
    return fallback


def valid_client(path, digest=None, size=None):
    try:
        if (size and path.stat().st_size != size) or not is_zipfile(path):
            return False
        with path.open("rb") as stream:
            return not digest or hashlib.file_digest(stream, "sha1").hexdigest() == digest
    except OSError:
        return False


def ensure_client(root, profile, *, repair=False, source=None):
    """校验实际进入 classpath 的原版客户端，只在本工具缓存中恢复文件。"""
    from mods import fetch

    versions = root / "versions"

    def read_profile(name):
        path = versions / name / (name + ".json")
        return json.loads(path.read_text("utf-8-sig"))

    meta = read_profile(profile)
    parent = read_profile(meta["inheritsFrom"]) if "inheritsFrom" in meta else {}
    name = meta.get("jar") or parent.get("jar") or meta.get("id", profile)
    client = versions / name / (name + ".jar")
    downloads = meta.get("downloads", {}).get("client") or parent.get("downloads", {}).get("client", {})
    digest, size = downloads.get("sha1"), downloads.get("size")
    if valid_client(client, digest, size):
        return
    detail = f"客户端文件缺失、损坏或 SHA-1 不符：{client}"
    if not (repair and digest and downloads.get("url") and client.resolve().is_relative_to(root.resolve() / "versions")):
        raise ValueError(detail)
    # 临时文件校验后才替换目的文件，下载中断和并发修复都不会留下半个 JAR。
    client.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=client.parent) as temp:
        pending = Path(temp) / "client.jar"
        # 继承实例通常共用原版 JAR，可从只读启动器目录复用与清单哈希匹配的副本。
        for directory in dict.fromkeys(p for p in (root, source) if p):
            for candidate in (directory / "versions").glob("*/*.jar"):
                if candidate != client and valid_client(candidate, digest, size):
                    shutil.copyfile(candidate, pending)
                    if valid_client(pending, digest, size):
                        pending.replace(client)
                        return
        for attempt in range(2):
            try:
                pending.write_bytes(fetch(downloads["url"]))
                if not valid_client(pending, digest, size):
                    raise ValueError("下载内容的 SHA-1 不符")
                pending.replace(client)
                return
            except (OSError, IncompleteRead, ValueError) as exc:
                if attempt:
                    raise ValueError(f"{detail}，两次下载均失败（{exc}）") from exc


def installation(target, args, java):
    from server_install import installer_url, loader_coordinate
    cache = args.cache / "minecraft"
    roots = ([args.minecraft_dir] if args.minecraft_dir else []) + [cache]
    damaged = None
    for root in dict.fromkeys(roots):
        try:
            profile = find_profile(root, target, args.instance)
            if profile:
                ensure_client(root, profile, repair=root == cache and args.provision, source=args.minecraft_dir)
                return root, profile
        except (OSError, ValueError) as exc:
            if root == cache:
                raise
            damaged = exc
    if not args.provision or args.instance:
        if damaged:
            raise damaged
        raise FileNotFoundError(f"找不到 {target.key} 的本地加载器实例，可指定 --minecraft-dir 或 --provision")
    cache.mkdir(parents=True, exist_ok=True)
    if (cache / "versions" / target.mc / (target.mc + ".json")).is_file():
        ensure_client(cache, target.mc, repair=True, source=args.minecraft_dir)
    if target.loader == "neoforge":
        # 官方安装器同时支持早期 forge 坐标和 26.x 年份版本号，按项目清单指定其精确版本。
        from minecraft_launcher_lib.install import install_minecraft_version
        from mods import fetch
        install_minecraft_version(target.mc, cache)
        profiles = cache / "launcher_profiles.json"
        if not profiles.exists():
            profiles.write_text('{"profiles":{}}', encoding="utf-8")
        with tempfile.TemporaryDirectory(dir=cache) as tmp:
            installer = Path(tmp) / "installer.jar"
            installer.write_bytes(fetch(installer_url(target)))
            option = "--installClient" if target.mc == "1.20.1" else "--install-client"
            log_path = cache / (target.key + "-install.log")
            with log_path.open("wb") as log:
                try:
                    subprocess.run([str(java), "-jar", str(installer), option, str(cache)],
                                   cwd=tmp, stdout=log, stderr=subprocess.STDOUT, check=True, timeout=600)
                except subprocess.SubprocessError as exc:
                    raise RuntimeError(f"{target.key} 安装失败，详见 {log_path}") from exc
        profile = find_profile(cache, target)
        if not profile:
            raise RuntimeError(f"NeoForge 安装完成后未找到 {target.key} 的启动清单")
        ensure_client(cache, profile, repair=True, source=args.minecraft_dir)
        return cache, profile
    from minecraft_launcher_lib import mod_loader
    modloader = mod_loader.get_mod_loader(target.loader)
    return cache, modloader.install(target.mc, cache, loader_version=loader_coordinate(target), java=str(java))


def java_command(java, arguments, game, major):
    # 较老 Windows JVM 没有参数文件支持；用清单 classpath JAR 缩短命令行。
    if major >= 9:
        def quote(value):
            return '"' + value.replace("\\", "\\\\").replace('"', '\\"') + '"'
        path = game / "client.args"
        # Windows 的 java.exe 读取参数文件使用系统 ANSI 代码页，和 Python 的 UTF-8 文件系统编码不同。
        encoding = locale.getencoding() if os.name == "nt" else sys.getfilesystemencoding()
        path.write_text("\n".join(map(quote, arguments)) + "\n", encoding=encoding)
        return [str(java), "@" + str(path)]
    if "-cp" in arguments:
        i = arguments.index("-cp") + 1
        urls = " ".join(Path(p).resolve().as_uri() for p in arguments[i].split(os.pathsep) if p)
        raw = ("Class-Path: " + urls).encode("ascii")
        lines = [raw[:70]] + [b" " + raw[i:i+69] for i in range(70, len(raw), 69)]
        helper = game / "classpath.jar"
        with ZipFile(helper, "w") as jar:
            jar.writestr("META-INF/MANIFEST.MF", b"Manifest-Version: 1.0\r\n" + b"\r\n".join(lines) + b"\r\n\r\n")
        arguments[i] = str(helper)
    return [str(java), *arguments]


def multiplayer_options(target, address):
    if version_tuple(target.mc) >= (1, 20):
        return {"quickPlayMultiplayer": address}
    host, port = address.split(":")
    return {"server": host, "port": port}


def prepare(target, args, game, requested, release, server_address=None, *, display=None, allow_commands=True):
    from minecraft_launcher_lib.command import get_minecraft_command
    from minecraft_launcher_lib.natives import extract_natives
    from driver_build import build_driver
    from visual_profiles import DEFAULT_DISPLAYS
    display = display or DEFAULT_DISPLAYS[0]

    java = game_java(target.java, args.java)
    root, profile = installation(target, args, java)
    profile_path = root / "versions" / profile
    sources = [directory / target.key if (directory / target.key).is_dir() else directory
               for directory in args.mods]
    sources.append(profile_path / "mods")
    installed, notes = install_mods(target, release, game, sources, requested,
                                    args.cache / "mods" / target.key, args.provision)
    if target.loader == "fabric" and "fabric-api" not in installed:
        raise FileNotFoundError(f"缺少 {target.key} 的 Fabric API。{notes.get('fabric-api', '')}")
    natives = game / "natives"
    natives.mkdir()
    extract_natives(profile, root, natives)
    (game / "ingame-test").mkdir(exist_ok=True)
    options = {"username": "IngameTester", "uuid": "dd2cbd6dfd053d1b920a827e6588f65d", "token": "0",
               "launcherName": "areas-hint-ingame-tests", "gameDirectory": str(game),
               "nativesDirectory": str(natives), "executablePath": str(java),
               "customResolution": True, "resolutionWidth": str(display.width), "resolutionHeight": str(display.height),
               "jvmArguments": ["-Xmx2G", "-Dfml.earlyprogresswindow=false",
                                f"-Dareahint.test.dir={game / 'ingame-test'}"]}
    if "vulkanmod" in installed:
        # 枚举显卡扩展时需要超过 LWJGL 默认的 64 KiB 线程栈，这个设置仅作用于 Vulkan 实例。
        options["jvmArguments"].append("-Dorg.lwjgl.system.stackSize=1024")
    if server_address:
        options.update(multiplayer_options(target, server_address))
    else:
        options["jvmArguments"].append("-Dareahint.test.world=" + WORLD)
        if version_tuple(target.mc) >= (1,20) and target.loader != "forge":
            options["quickPlaySingleplayer"] = WORLD
    command = get_minecraft_command(profile, root, options)
    cpflag = next(i for i, arg in enumerate(command) if arg in ("-cp", "-classpath", "--class-path"))
    classpath = [Path(item) for item in command[cpflag + 1].split(os.pathsep) if item]
    client_jar = classpath[-1]
    if not client_jar.is_file():
        raise FileNotFoundError(f"缺少客户端文件 {client_jar}")
    if {"xaerominimap", "xaeroworldmap"} & set(installed):
        # Forge 的模组类加载器不公开原版资源，直接从实际启动的客户端提取字形。
        with ZipFile(client_jar) as archive:
            (game / "ingame-test" / "map-test-ascii.png").write_bytes(archive.read("assets/minecraft/textures/font/ascii.png"))
    if "bluemap" in installed:
        from integrations import prepare_bluemap
        prepare_bluemap(game.parent / "server" if server_address else game, target.mc, client_jar)
    if server_address:
        create_world(game.parent / "server", target, client_jar, dedicated=True)
    else:
        create_world(game, target, client_jar, allow_commands=allow_commands)
    (game / "options.txt").write_text(f"lang:en_us\nguiScale:{display.scale}\nrenderDistance:4\nsimulationDistance:4\n"
                                      "pauseOnLostFocus:false\nskipMultiplayerWarning:true\n"
                                      "onboardAccessibility:false\nmaxFps:40\n", encoding="utf-8")
    # 游戏 JDK 可以是 Java 8，测试包用支持 --release 的 javac 生成该版本可读的字节码。
    javac = args.javac or shutil.which("javac") or java.with_name("javac" + java.suffix)
    build_driver(target.loader, target.mc, game / "mods" / "areahint-test-driver.jar",
                 classpath=classpath, javac=javac, client_jar=client_jar)
    return java_command(java, command[1:], game, target.java), installed, notes, profile


def start_guest(target, args, primary, port):
    """让同版本、同加载器的独立访客通过正常登录流程连接本轮回环专服。"""
    from minecraft_launcher_lib.command import get_minecraft_command
    from mods import mod_info
    from server import offline_player_id

    guest = primary.parent / "guest"
    guest.mkdir()
    (guest / "mods").mkdir()
    for jar in (primary / "mods").glob("*.jar"):
        if "fabric-api" in mod_info(jar)[0]:
            shutil.copy2(jar, guest / "mods" / jar.name)
    shutil.copy2(primary / "options.txt", guest / "options.txt")
    java = game_java(target.java, args.java)
    root, profile = installation(target, args, java)
    identity = offline_player_id("IngameGuest")
    options = {"username": "IngameGuest", "uuid": identity.hex, "token": "0",
               "launcherName": "areas-hint-ingame-tests", "gameDirectory": str(guest),
               "executablePath": str(java), "nativesDirectory": str(primary / "natives"),
               "jvmArguments": ["-Xmx1500M", "-Dfml.earlyprogresswindow=false"],
               **multiplayer_options(target, f"127.0.0.1:{port}")}
    argv = get_minecraft_command(profile, root, options)
    logfile = guest / "guest.log"
    with logfile.open("wb") as log:
        process = subprocess.Popen(java_command(java, argv[1:], guest, target.java), cwd=guest,
                                   stdout=log, stderr=subprocess.STDOUT)
    return process, logfile
