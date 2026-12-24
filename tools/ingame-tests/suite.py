"""游戏 tick 与 Python 用例之间的本地文件协议及结果类型。"""
from dataclasses import dataclass
import json
import os
from pathlib import Path
import time
from typing import Callable


class GameUnavailable(RuntimeError):
    """游戏已退出或响应超时，本实例不能再安全复用。"""


class NotRun(RuntimeError):
    """当前实例缺少该用例所需的实际运行条件。"""


@dataclass(frozen=True)
class Scenario:
    id: str
    title: str
    run: Callable
    requires: tuple = ()
    dedicated: bool = False
    visual: bool = False
    player_states: tuple[str, ...] = ()
    private_world: bool = False
    fresh_client: bool = False

    def __post_init__(self):
        if self.player_states and (not self.visual or len(set(self.player_states)) != len(self.player_states)):
            raise ValueError(f"{self.id} 的玩家状态需要视觉用例和唯一名称")


def missing_requirements(case, installed):
    return [key for key in case.requires
            if (key[1:] in installed if key.startswith("!") else key not in installed)]


def write_json(path, data):
    path = Path(path)
    temp = path.with_suffix(path.suffix + ".tmp")
    temp.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    # Windows 上读文件的短暂共享锁可能和替换窗口重叠。
    for attempt in range(10):
        try:
            os.replace(temp, path)
            return
        except PermissionError:
            if attempt == 9:
                raise
            time.sleep(0.02)


class Context:
    def __init__(self, target, game_dir, poll, timeout=15):
        self.target = target
        self.game_dir = Path(game_dir)
        self.channel = self.game_dir / "ingame-test"
        self.channel.mkdir(parents=True, exist_ok=True)
        self.poll = poll
        self.timeout = timeout
        self.sequence = 0
        self.case_id = "startup"
        self.installed = set()
        self.server = None
        self.server_dir = None
        self.player_name = None
        self.viewport = {}
        self.requested_display = None
        self.visual_issue = None
        self.visual_evidence = {}
        self.screens_observed = set()
        self.case_screens = set()

    def record_player_state(self, state, screenshot, *, viewport=None):
        """由用例在操作结果断言完成后调用，报告还会核对图片所属用例及实际尺寸。"""
        if screenshot not in self.visual_evidence.get("screenshots", ()):
            raise AssertionError(f"{state} 缺少当前用例的截图 {screenshot}")
        states = self.visual_evidence.setdefault("playerStates", {})
        if state in states or screenshot in states.values():
            raise AssertionError(f"玩家状态或截图重复使用：{state} / {screenshot}")
        states[state] = screenshot
        if viewport is not None:
            self.visual_evidence.setdefault("stateViewports", {})[state] = dict(viewport)

    def check_process(self):
        code = self.poll()
        if code is not None:
            raise GameUnavailable(f"MC 进程已退出，退出码 {code}")

    def call(self, op, **fields):
        self.check_process()
        if self.server and op in ("server-command", "server_command", "role"):
            if op == "role":
                if not self.player_name:
                    raise GameUnavailable("测试玩家尚未登录")
                text = ("op " if fields["operator"] else "deop ") + self.player_name
            else:
                text = fields["text"]
            value = self.server.command(text)
            self._record({"op": op, **fields}, {"ok": True, "dedicated": True, "value": value})
            return value
        self.sequence += 1
        request = dict(fields, id=self.sequence, op=op)
        write_json(self.channel / "request.json", request)
        deadline = time.monotonic() + self.timeout
        while time.monotonic() < deadline:
            try:
                reply = json.loads((self.channel / "response.json").read_text("utf-8"))
            except (FileNotFoundError, PermissionError):
                reply = {}
            if reply.get("id") == self.sequence:
                self._record(request, reply)
                if reply.get("ok") is not True:
                    raise RuntimeError(f"{op} 执行失败：{reply.get('error', reply)}")
                return reply.get("value")
            self.check_process()
            time.sleep(0.025)
        raise GameUnavailable(f"等待驱动响应超时：{op} #{self.sequence}")

    def _record(self, request, reply):
        if reply.get("ok"):
            value = reply.get("value")
            screen = value.get("screenClass") if isinstance(value, dict) else None
            if request.get("op") == "screen":
                screen = value
            if isinstance(screen, str) and screen.startswith("areahint."):
                self.screens_observed.add(screen)
                self.case_screens.add(screen)
        with (self.channel / "steps.jsonl").open("a", encoding="utf-8") as output:
            output.write(json.dumps(dict(case=self.case_id, request=request, response=reply),
                                    ensure_ascii=False) + "\n")

    def command(self, text):
        return self.call("command", text=text.lstrip("/"))

    def server_command(self, text):
        return self.call("server_command", text=text.lstrip("/"))

    def state(self):
        return self.call("state")

    def wait(self, predicate, description, timeout=12):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            self.check_process()
            value = predicate()
            if value:
                return value
            time.sleep(0.10)
        raise AssertionError(f"等待超时：{description}")
