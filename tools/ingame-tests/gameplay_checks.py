"""真实玩家操作、服务端存档与客户端反馈的共同断言。"""

import json
import math
import re
import time
from pathlib import Path

from command_coverage import expected_paths, is_classic, path_for


def read_document(path):
    for attempt in range(5):
        try:
            text = Path(path).read_text(encoding="utf-8-sig")
            # 配置会生成独占一行的 // 说明，保留字符串内的斜线与 URL。
            return json.loads("\n".join(line for line in text.splitlines() if not line.lstrip().startswith("//")))
        except FileNotFoundError:
            return None
        except (json.JSONDecodeError, UnicodeDecodeError, PermissionError):
            # 老版本会用直接写入的方式保存磁盘数据，允许正在进行的写入结束。
            if attempt == 4:
                raise
            time.sleep(0.03)


def fresh_chat(before, after):
    # HUD 只保留近期行，队首会在显示新消息时滚出。
    for overlap in range(min(len(before), len(after)), 0, -1):
        if before[-overlap:] == after[:overlap]:
            return after[overlap:]
    return after


def plain(text):
    return re.sub(r"§[0-9a-fk-orx]", "", str(text), flags=re.I)


def rectangle(name, x, z, width=12, **fields):
    vertices = [{"x": a, "z": b} for a, b in
                ((x, z), (x + width, z), (x + width, z + width), (x, z + width))]
    # 存量文件使用 y，成品 /add 的顶点适配器读取 z，夹具同时保留两种横向坐标名。
    bounds = [{"x": a, "y": b, "z": b} for a, b in
              ((x, z + width), (x + width, z + width), (x + width, z), (x, z))]
    return {"name": name, "vertices": vertices, "second-vertices": bounds, "level": 1,
            "color": "#527C9E", "surfacename": name, **fields}


class Game:
    def __init__(self, ctx):
        self.ctx = ctx
        self.state = ctx.state
        self.wait = ctx.wait
        self.call = ctx.call
        self.target = ctx.target
        self.classic = is_classic(ctx.target)
        self.paths = expected_paths(ctx.target)
        self.exercised = set()
        self.folder = Path(ctx.game_dir) / "areas-hint"
        server = getattr(ctx, "server_dir", None)
        self.server_folder = (Path(server) / "areas-hint") if server is not None else self.folder
        self.world = self.server_folder / "localhost_IngameTest"

    def cmd(self, command):
        path = path_for(self.paths, command)
        self.ctx.command(("areahint " + command).rstrip())
        self.exercised.add(path)

    def call_after(self, command, check, description):
        self.cmd(command)
        return self.wait(check, description)

    def ticks(self, count):
        start = self.state()["ticks"]
        self.wait(lambda: self.state()["ticks"] >= start + count, f"等待 {count} 个客户端 tick")

    def feedback(self, command, pattern, screen_pattern=None):
        before = self.state()
        self.cmd(command)
        def appeared():
            after = self.state()
            if screen_pattern and after.get("screen") and re.search(screen_pattern, after["screen"], re.I):
                return True
            lines = fresh_chat(before["chat"], after["chat"])
            return any(re.search(pattern, plain(line), re.I) for line in lines)
        self.wait(appeared, f"{command} 应显示 {pattern}")

    def config(self):
        return read_document(self.folder / "config.json") or {}

    def dimensions(self):
        return read_document(self.world / "dimensional_names.json") or []

    def areas(self):
        return read_document(self.world / "overworld.json") or []

    def area(self, name):
        return next((a for a in self.areas() if a["name"] == name), None)

    def add(self, record):
        if self.classic and self.target.mc in {"1.7.10", "1.8.9", "1.12.2"}:
            # 早期 Forge 只接受玩家执行 add，长夹具走模组支持的文件导入和完整重载流程。
            from suite import write_json
            rows = self.areas()
            if any(item["name"] == record["name"] for item in rows):
                raise AssertionError("重复测试域名 " + record["name"])
            write_json(self.world / "overworld.json", rows + [record])
            self.server("areahint reload")
            self.ticks(3)
            return
        data = json.dumps(record, ensure_ascii=False, separators=(",", ":"))
        self.server("areahint add " + data)
        self.wait(lambda: self.area(record["name"]), "已创建测试域名 " + record["name"])

    def server(self, text):
        return self.call("server-command", text=text)

    def player(self):
        return self.state()["player"]

    def place(self, x, z, y=80):
        # 使用明确的测试玩家名，兼容尚无 @s 选择器的旧版。
        # 显式浮点参数防止原版把整数 X/Z 自动对齐到方块中心，录点需要可重放的精确坐标。
        self.server(f"tp {self.player()} {x:.4f} {y:.4f} {z:.4f}")
        def arrived():
            px, py, pz = self.state()["position"]
            return math.hypot(px-x, pz-z) < 0.8 and abs(py-y) < 1.1
        self.wait(arrived, f"玩家到达 ({x}, {y}, {z})")

    def key(self, name, ticks=1):
        self.call("key", name=name, down=True)
        try:
            self.ticks(ticks)
        finally:
            self.call("key", name=name, down=False)

    def bound_letter(self):
        # 原版使用 GLFW、经典 LWJGL2 或新版 SDL 的物理键码。
        code = self.call("key", name="bound", down=False).get("code")
        return {88: "x", 86: "v", 66: "b", 45: "x", 47: "v", 48: "b",
                27: "x", 25: "v", 5: "b"}[code]

    def bind(self, letter):
        self.close()
        self.step("replacebutton")
        if self.classic:
            self.wait(lambda: bool(self.state().get("screen")), "原版控制界面打开")
        code = self.call("capture-key", name=letter)
        if self.classic:
            self.close()
            options = self.ctx.game_dir / "options.txt"
            pattern = rf"(?im)^key_key\.areahint\.unified\.record:(?:{code}|key\.keyboard\.{letter})\s*$"
            self.wait(lambda: options.is_file() and re.search(pattern, options.read_text(encoding="utf-8-sig")),
                      "原版控制设置已保存记录键 " + letter.upper())
        else:
            self.step("replacebutton confirm")
            self.wait(lambda: self.config().get("recordKey") == code, "换键已生效 " + letter.upper())
        assert self.bound_letter() == letter, "客户端实际录点键应为 " + letter.upper()

    def chat(self, text):
        self.call("chat", text=text)
        self.ticks(2)

    def close(self):
        if self.state().get("screen"):
            self.call("close")
            self.wait(lambda: not self.state().get("screen"), "返回游戏世界")

    def step(self, command):
        self.cmd(command)
        self.ticks(3)

    def assert_area(self, name, predicate, description):
        return self.wait(lambda: predicate(self.area(name) or {}), f"{name} {description}")

    def audit(self, required):
        missing = set(required) - self.exercised
        if missing:
            raise AssertionError("功能用例没有实际执行这些指令分支：" + ", ".join(sorted(missing)))
