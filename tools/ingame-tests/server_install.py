"""创建可重复使用的测试专服程序模板，世界、权限和运行日志由每轮实例持有。"""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile

from mods import fetch
from suite import NotRun, write_json


def loader_coordinate(target):
    if target.loader == "forge" and target.mc in ("1.7.10", "1.8.9"):
        return f"{target.loader_version}-{target.mc}"
    return target.loader_version


def early_neo_installer(target):
    version = f"{target.mc}-{target.loader_version}"
    return f"https://maven.neoforged.net/releases/net/neoforged/forge/{version}/forge-{version}-installer.jar"


def installer_url(target):
    if target.loader == "forge":
        version = f"{target.mc}-{loader_coordinate(target)}"
        return f"https://maven.minecraftforge.net/net/minecraftforge/forge/{version}/forge-{version}-installer.jar"
    if target.mc == "1.20.1":
        return early_neo_installer(target)
    return (f"https://maven.neoforged.net/releases/net/neoforged/neoforge/{target.loader_version}"
            f"/neoforge-{target.loader_version}-installer.jar")


def template_command(directory):
    manifest = directory / "server-command.json"
    if manifest.is_file():
        command = json.loads(manifest.read_text("utf-8"))
        if not isinstance(command, list) or not command or not all(isinstance(s, str) for s in command):
            raise ValueError(f"{manifest} 应为启动参数数组")
        return command
    if (directory / "server.args").is_file():
        return ["{java}", "@server.args"]
    platform = "win_args.txt" if os.name == "nt" else "unix_args.txt"
    configs = sorted((directory / "libraries").glob(f"net/*/*/*/{platform}"))
    if len(configs) == 1:
        return ["{java}", "-Xmx2G", "@" + configs[0].relative_to(directory).as_posix(), "nogui"]
    for jar in sorted(directory.glob("*.jar")):
        if "installer" in jar.name or jar.name.startswith("minecraft_server"):
            continue
        with ZipFile(jar) as archive:
            if ("META-INF/MANIFEST.MF" in archive.namelist() and
                    b"Main-Class:" in archive.read("META-INF/MANIFEST.MF")):
                return ["{java}", "-Xmx2G", "-jar", jar.name, "nogui"]
    raise ValueError(f"找不到专服启动入口，可在 {directory} 放置 server-command.json")


def materialize(target, directory, java):
    if target.loader == "fabric":
        versions = json.loads(fetch("https://meta.fabricmc.net/v2/versions/installer"))
        installer = next(item["version"] for item in versions if item["stable"])
        url = f"https://meta.fabricmc.net/v2/versions/loader/{target.mc}/{target.loader_version}/{installer}/server/jar"
        (directory / "fabric-server-launch.jar").write_bytes(fetch(url))
        manifest = json.loads(fetch("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))
        version = next(item for item in manifest["versions"] if item["id"] == target.mc)
        metadata = json.loads(fetch(version["url"]))
        artifact = metadata["downloads"]["server"]
        server = fetch(artifact["url"])
        if hashlib.sha1(server).hexdigest() != artifact["sha1"]:
            raise ValueError("官方服务端 SHA-1 校验未通过")
        (directory / "server.jar").write_bytes(server)
        return ["{java}", "-Xmx2G", "-jar", "fabric-server-launch.jar", "nogui"]
    installer = directory / "installer.jar"
    installer.write_bytes(fetch(installer_url(target)))
    with (directory / "install.log").open("wb") as log:
        subprocess.run([str(java), "-jar", str(installer), "--installServer"], cwd=directory,
                       stdout=log, stderr=subprocess.STDOUT, check=True, timeout=600)
    return template_command(directory)


def server_template(target, args, java):
    if args.server_template:
        return args.server_template, args.server_command or template_command(args.server_template)
    destination = args.servers_dir / target.key
    if destination.is_dir():
        return destination, template_command(destination)
    if not args.provision:
        raise NotRun(f"缺少 {target.key} 的独立测试服模板：{destination}")
    if not args.accept_eula:
        raise NotRun("创建本地测试服需要已接受 Minecraft EULA 后使用 --accept-eula，或指定已准备的服务器模板")
    args.servers_dir.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=args.servers_dir) as temp:
        staging = Path(temp) / target.key
        staging.mkdir()
        command = materialize(target, staging, java)
        write_json(staging / "server-command.json", command)
        try:
            staging.rename(destination)
        except OSError:
            if not destination.is_dir():
                raise
    return destination, template_command(destination)
