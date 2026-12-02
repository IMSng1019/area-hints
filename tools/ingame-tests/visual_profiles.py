"""按实测窗口记录视觉用例范围及证据。"""
import argparse
from collections import Counter
from dataclasses import dataclass
import math
from pathlib import Path
import re
import struct


@dataclass(frozen=True)
class Display:
    width: int
    height: int
    scale: int

    @classmethod
    def parse(cls, text):
        match = re.fullmatch(r"([1-9]\d*)[xX]([1-9]\d*)@(\d+)", text.strip())
        if not match:
            raise argparse.ArgumentTypeError("显示配置格式为 宽x高@GUI缩放，例如 960x540@2")
        return cls(*map(int, match.groups()))

    @property
    def key(self):
        return f"{self.width}x{self.height}@{self.scale}"


# 分别覆盖原基线、4:3 和可用 GUI 高度仅 240 像素的常见窗口。
DEFAULT_DISPLAYS = (Display(960, 540, 2), Display(1280, 960, 3), Display(1280, 720, 3))
METRICS = ("windowWidth", "windowHeight", "framebufferWidth", "framebufferHeight", "width", "height", "guiScale")


def check_viewport(requested, observed):
    if not isinstance(observed, dict) or any(not isinstance(observed.get(k), (int, float)) or
                                             observed[k] <= 0 for k in METRICS):
        return "驱动未返回完整的实际窗口、帧缓冲和 GUI 尺寸"
    w, h, scale = (observed[k] for k in ("windowWidth", "windowHeight", "guiScale"))
    if (w, h) != (requested.width, requested.height) or (requested.scale and scale != requested.scale):
        return f"请求 {requested.key}，游戏实际窗口为 {w}x{h}，GUI 缩放为 {scale}"
    for physical, logical in (("framebufferWidth", "width"), ("framebufferHeight", "height")):
        if abs(observed[logical] - math.ceil(observed[physical] / scale)) > 1:
            return "实际逻辑 GUI 尺寸与帧缓冲、GUI 缩放不一致"
    return None


def check_screenshots(directory, previous, evidence, viewport):
    if not isinstance(evidence.get("checks"), list) or not evidence["checks"]:
        raise AssertionError("视觉用例没有记录其验证项目")
    shots = evidence.get("screenshots")
    if not isinstance(shots, list) or not shots:
        raise AssertionError("视觉用例未保存本轮截图")
    expected = (viewport["framebufferWidth"], viewport["framebufferHeight"])
    for shot in shots:
        if not isinstance(shot, str) or not shot or Path(shot).name != shot:
            raise AssertionError(f"证据须为本实例 evidence 目录中的截图文件名：{shot}")
        name = shot if shot.endswith(".png") else shot + ".png"
        if name in previous:
            raise AssertionError(f"截图不属于当前用例：{name}")
        with (directory / name).open("rb") as data:
            header = data.read(24)
            if len(header) != 24 or not header.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR"):
                raise AssertionError(f"无法读取截图：{name}")
            size = struct.unpack(">II", header[16:])
            if size != expected:
                raise AssertionError(f"{name} 的实际尺寸 {size} 与游戏帧缓冲 {expected} 不一致")
            data.seek(-12, 2)
            if data.read() != b"\x00\x00\x00\x00IEND\xaeB\x60\x82":
                raise AssertionError(f"截图写入不完整：{name}")


def gui_evidence(directory, previous, evidence, viewport, passed):
    """按截图和已完成的布局断言计数，单个失败页面不掩盖其他逐项验证过的入口。"""
    if not viewport:
        return {}, []
    screens = set(evidence.get("layoutScreens", ()))
    captures = evidence.get("pageCaptures", {})
    proofs = {}
    if passed:
        proofs.update({screen: name for name, screen in captures.items()
                       if screen in screens and name in evidence.get("screenshots", [])})
    entries = []
    observed_routes = evidence.get("observedRoutes", {})
    names = Counter(entry.get("screenshot") for entry in observed_routes.values() if entry.get("screenshot"))
    for route, entry in observed_routes.items():
        name, screen = entry.get("screenshot"), entry.get("screen")
        if (entry.get("status") != "passed" or names[name] != 1 or name not in evidence.get("screenshots", [])
                or name not in captures or captures[name] != screen):
            continue
        if not passed:
            try:
                check_screenshots(directory, previous, {"checks": ["entry"], "screenshots": [name]}, viewport)
            except (OSError, AssertionError):
                continue
        entries.append(route)
        if screen in screens and captures.get(name) == screen:
            proofs[screen] = name
    return proofs, sorted(entries)


def visual_summary(declared, selected, displays, profiles):
    """以声明的全部视觉用例为分母；筛选用例、安装失败或错误的窗口都不能变成通过。"""
    selected_ids = {case.id for case in selected}
    results = {}
    for profile in profiles:
        display = profile.get("display", {})
        for result in profile["cases"]:
            key = (display.get("requested"), result["id"])
            status = result["status"]
            if status == "passed":
                evidence = result.get("visual", {})
                if (not display.get("matched") or not result.get("display_verified")
                        or not evidence.get("checks") or not evidence.get("screenshots")):
                    status = "not_run"
            results[key] = status
    counters = Counter()
    groups = {}
    gaps = []
    for case in declared:
        if not case.visual:
            continue
        group = groups.setdefault(case.id.split(".", 1)[0], Counter())
        for display in displays:
            status = results.get((display.key, case.id), "not_run" if case.id in selected_ids else "not_selected")
            counters[status] += 1
            group[status] += 1
            if status != "passed":
                gaps.append({"id": case.id, "display": display.key, "status": status})
    expected = sum(counters.values())
    def scope_status(count):
        if counters["failed"]:
            return "failed"
        return "passed_for_tested_scope" if count and counters["passed"] == count else "incomplete"
    selected_count = expected - counters["not_selected"]
    return {"status": scope_status(expected), "selected_status": scope_status(selected_count) if selected_count else "not_selected",
            "expected": expected, "selected": selected_count,
            "passed": counters["passed"], "failed": counters["failed"],
            "not_run": counters["not_run"], "not_selected": counters["not_selected"], "by_group": groups,
            "gaps": gaps}


def player_state_evidence(case, directory, previous, evidence, viewport):
    """只认可本轮此窗口中新生成且尺寸正确、由结果断言关联的那一帧。"""
    claimed = evidence.get("playerStates", {})
    verified = {}
    for state, shot in claimed.items():
        if state not in case.player_states:
            raise AssertionError(f"{case.id} 记录了未声明的玩家状态 {state}")
        if shot in verified.values() or shot not in evidence.get("screenshots", ()):
            raise AssertionError(f"{state} 缺少专属截图 {shot}")
        actual = evidence.get("stateViewports", {}).get(state, viewport)
        window = Display(viewport["windowWidth"], viewport["windowHeight"], 0)
        error = check_viewport(window, actual)
        if error:
            raise AssertionError(f"{state} 的取证视口无效：{error}")
        check_screenshots(directory, previous, {"checks": [state], "screenshots": [shot]}, actual)
        verified[state] = shot
    return verified


def player_state_summary(declared, selected, displays, profiles):
    """按实际目标、显示配置和用例核对玩家状态，保留失败前已经独立验到的结果。"""
    selected_ids = {case.id for case in selected}
    rows = {(p["display"]["requested"], row["id"]): row for p in profiles
            if p.get("display", {}).get("matched") for row in p["cases"]}
    by_display = {}
    expected_count = verified_count = 0
    for display in displays:
        cases = {}
        for case in declared:
            if not case.player_states:
                continue
            row = rows.get((display.key, case.id), {})
            status = row.get("status", "not_run" if case.id in selected_ids else "not_selected")
            verified = row.get("player_states", {}) if row.get("display_verified") else {}
            verified = {key: verified[key] for key in case.player_states if key in verified}
            missing = [key for key in case.player_states if key not in verified]
            cases[case.id] = {"case_status": status, "verified": verified, "unverified": missing}
            overrides = row.get("visual", {}).get("stateViewports", {})
            cases[case.id]["observed_viewports"] = {key: overrides[key] for key in verified if key in overrides}
            verified_count += len(verified)
            expected_count += len(case.player_states)
        by_display[display.key] = cases
    return {"expected": expected_count, "verified": verified_count, "by_display": by_display}


def ui_hud_result(visual, screens, player_states=None):
    if visual["failed"]:
        return "failed"
    if visual["status"] != "passed_for_tested_scope" or screens.get("status") != "known_layouts_checked":
        return "coverage_gaps"
    if player_states is not None and player_states["expected"] != player_states["verified"]:
        return "coverage_gaps"
    return "passed_for_configured_checks"
