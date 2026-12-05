"""为需要独立服务端行为的用例托管本地回环服务器。"""
import hashlib
import shutil
import socket
import subprocess
import time
import uuid

from fixtures import WORLD
from suite import GameUnavailable, write_json


def loopback_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def offline_player_id(name):
    return uuid.UUID(bytes=hashlib.md5(f"OfflinePlayer:{name}".encode("utf-8")).digest(), version=3)


class LocalServer:
    def __init__(self, template, command, directory, client_mods, java, port, accept_eula=False):
        self.directory = directory
        # 仅复制服务器程序、依赖和管理员明确准备的测试配置。
        directory.mkdir(exist_ok=True)
        excluded = {"logs", "crash-reports", "usercache.json", "ops.json", "whitelist.json",
                    "banned-players.json", "banned-ips.json", "world", WORLD, "areas-hint", "mods"}
        for src in template.iterdir():
            if src.name in excluded or src.is_symlink():
                continue
            if src.is_dir() and src.name in {"libraries", "config", "defaultconfigs", "versions"}:
                shutil.copytree(src, directory / src.name, dirs_exist_ok=True)
            elif src.is_file() and (src.suffix.lower() in {".jar", ".bat", ".cmd", ".sh", ".args"} or
                                    src.name in {"eula.txt", "user_jvm_args.txt", "server.properties"}):
                shutil.copy2(src, directory / src.name)
        if accept_eula:
            (directory / "eula.txt").write_text("eula=true\n", encoding="utf-8")
        mods = directory / "mods"
        mods.mkdir()
        from mods import copy_required_mods, mod_info, index_mods, DRIVER_IDS, RELEASE_IDS
        installed = copy_required_mods(index_mods([client_mods]), RELEASE_IDS | {"fabric-api", "luckperms", "bluemap"}, mods)
        for jar in (template / "mods").glob("*.jar"):
            ids, _ = mod_info(jar)
            if not ids & (installed | RELEASE_IDS | DRIVER_IDS):
                shutil.copy2(jar, mods / jar.name)
        if any("bluemap" in mod_info(jar)[0] for jar in mods.glob("*.jar")):
            from integrations import prepare_bluemap_web
            prepare_bluemap_web(directory)
        self.port = port
        settings = {"server-ip": "127.0.0.1", "server-port": str(self.port), "online-mode": "false",
                    "enable-rcon": "false", "enable-query": "false", "enable-status": "true",
                    "enforce-secure-profile": "false", "level-name": WORLD, "gamemode": "creative",
                    "spawn-protection": "0", "difficulty": "peaceful", "view-distance": "4",
                    "simulation-distance": "4", "enable-command-block": "false"}
        properties = directory / "server.properties"
        content = properties.read_text("utf-8", errors="replace").splitlines() if properties.exists() else []
        content = [line for line in content if line.partition("=")[0].strip() not in settings]
        content.extend(f"{key}={value}" for key, value in settings.items())
        properties.write_text("\n".join(content) + "\n", encoding="utf-8")
        # 允许两名离线测试玩家通过原版白名单，同时只授予主测试玩家管理权限。
        allowed = [{"uuid": str(offline_player_id(name)), "name": name} for name in ("IngameTester", "IngameGuest")]
        write_json(directory / "whitelist.json", allowed)
        write_json(directory / "ops.json", [{**allowed[0],
                                             "level": 4, "bypassesPlayerLimit": False}])
        self.logfile = directory / "console.log"
        self.log = self.logfile.open("wb")
        self.process = None
        try:
            argv = [arg.replace("{java}", str(java)).replace("{server}", str(directory))
                    for arg in command]
            self.process = subprocess.Popen(argv, cwd=directory, stdin=subprocess.PIPE,
                                            stdout=self.log, stderr=subprocess.STDOUT)
        except BaseException:
            self.log.close()
            raise

    def wait_text(self, text, offset=0, timeout=120):
        deadline = time.monotonic() + timeout
        with self.logfile.open("rb") as reader:
            reader.seek(offset)
            tail = b""
            while time.monotonic() < deadline:
                code = self.process.poll()
                if code is not None:
                    raise GameUnavailable(f"专服已退出，退出码 {code}，详见 {self.logfile}")
                tail += reader.read()
                if text.encode() in tail:
                    return
                tail = tail[-1024:]
                time.sleep(0.10)
        raise GameUnavailable(f"专服等待 {text} 超时，详见 {self.logfile}")

    def command(self, text):
        if "\n" in text or "\r" in text:
            raise ValueError("每次只能发送一条游戏命令")
        marker = "INGAME_DONE_" + uuid.uuid4().hex
        offset = self.logfile.stat().st_size
        self.process.stdin.write((text.lstrip("/") + "\nsay " + marker + "\n").encode())
        self.process.stdin.flush()
        self.wait_text(marker, offset, 15)

    def stop(self):
        try:
            if self.process.poll() is None:
                self.process.stdin.write(b"stop\n")
                self.process.stdin.flush()
                try:
                    self.process.wait(timeout=25)
                except subprocess.TimeoutExpired:
                    self.process.kill()
                    self.process.wait()
        finally:
            self.process.stdin.close()
            self.log.close()
