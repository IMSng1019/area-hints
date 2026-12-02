"""验证高度过滤、域名活动记录、专服数据同步与强制客户端握手。"""
import subprocess
import time

from gameplay_checks import Game, plain, rectangle
from suite import Scenario


def altitude(ctx):
    game = Game(ctx)
    name = "QaAltitudeLog"
    record = rectangle(name, 48, 12, 8, altitude={"min": 80, "max": 81})
    game.add(record)
    game.place(52.5, 16.5)
    game.wait(lambda: name in plain(game.state().get("title") or ""), "进入指定高度后出现域名标题")
    game.server("setblock 52 83 16 minecraft:stone")
    try:
        game.place(52.5, 16.5, 84)
        game.wait(lambda: "IngameOverworld" in plain(game.state().get("title") or ""),
                  "越出域名高度后显示维度域名")
        if not game.classic:
            logs = game.folder / "client_log"
            def entered_and_left():
                messages = [line for file in logs.glob("*.log") for line in
                            file.read_text("utf-8", errors="replace").splitlines() if name in line]
                return (any("进入" in s or "enter" in s.lower() for s in messages) and
                        any("离开" in s or "left" in s.lower() or "leave" in s.lower() for s in messages))
            game.wait(entered_and_left, "本轮客户端日志包含同一域名的进入和离开")
    finally:
        game.server("setblock 52 83 16 minecraft:air")


def network_sync(ctx):
    game = Game(ctx)
    game.place(-3.5, 16.5)
    name = "QaServerSync"
    game.add(rectangle(name, 64, 12, 8))
    game.place(68.5, 16.5)
    game.wait(lambda: name in plain(game.state().get("title") or ""), "客户端显示刚从专服新增并同步的域名")
    game.server("areahint reload")
    game.assert_area(name, lambda data: data["name"] == name, "专服重新读取正式域名文件")
    game.place(-3.5, 16.5)
    game.wait(lambda: "IngameOverworld" in plain(game.state().get("title") or ""), "离开同步域名")


def missing_mod(ctx):
    # 使用另一份真实 MC，独立身份和游戏目录；只在本轮已验证可登录的回环专服上验证拒绝路径。
    guest = ctx.guest
    server_log = ctx.server.logfile
    with server_log.open("rb") as server:
        server.seek(0, 2)
        process, logfile = guest()
        try:
            deadline = time.monotonic() + 75
            seen = b""
            while time.monotonic() < deadline:
                seen += server.read()
                guest_log = logfile.read_bytes()[-65536:] if logfile.is_file() else b""
                reason = rejection(seen, guest_log)
                if reason:
                    return reason
                if process.poll() is not None:
                    raise AssertionError(f"访客客户端退出 {process.returncode}，没有收到域名模组的拒绝说明")
                time.sleep(0.15)
            raise AssertionError(f"访客未得到可核实的模组拒绝说明，详见 {logfile}")
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=8)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


def rejection(server_log, guest_log):
    # 仅接受本次访客断连上下文内模组自身的拒绝理由，普通模组列表或 Realms 错误不作为证据。
    for log, source in ((server_log, "专服"), (guest_log, "访客")):
        lines = log.lower().splitlines()
        for index, line in enumerate(lines):
            if not any(word in line for word in (b"disconnect", b"lost connection", b"failed to connect")):
                continue
            if source == "专服" and b"ingameguest" not in line:
                continue
            context = b" ".join(lines[index:index + 3])
            for marker in (b"message.handshake.required", b"requires the areas hint mod",
                           b"modrinth.com/mod/area-hints", b"modrinth.com/mod/areas-hint"):
                if marker in context:
                    return f"{source}记录拒绝访客，{marker.decode()}"
    return None


def scenarios(target):
    return (Scenario("gameplay.altitude-log", "高度过滤、维度标题与进出日志", altitude),
            Scenario("network.sync", "专服域名修改、重载及客户端标题同步", network_sync, dedicated=True),
            Scenario("network.required-client", "独立测试客户端缺少模组时收到握手拒绝", missing_mod, dedicated=True))
