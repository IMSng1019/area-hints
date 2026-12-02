"""使用一个主标题、两行副字幕和游戏实际输出的 PNG 验证屏幕位置与字形。"""
from pathlib import Path
import time
import uuid

from gameplay_checks import Game, plain, rectangle
from integrations import exclusions
from suite import NotRun, Scenario


TITLE = "HHHHHH"
SUBTITLE = ("HHHH", "HH")


def layout_errors(viewport, measurement):
    """按参考客户端的上方 1/4 布局验收各移植版本，包含经典 Forge。"""
    w, h = measurement["width"], measurement["height"]
    gw, gh = viewport["guiWidth"], viewport["guiHeight"]
    sx, sy = w / gw, h / gh
    center = (gw // 2) * sx
    anchor = gh // 4
    sub_y = anchor + int(viewport["fontHeight"] * 1.5 + .5) + 4
    requested = (("title", [(TITLE, 1.5, anchor)]),
                 ("subtitle", [(SUBTITLE[0], 1, sub_y), (SUBTITLE[1], 1, sub_y + viewport["fontHeight"] + 2)]))
    errors = []
    last_bottom = None
    for part, expected in requested:
        bands = measurement[part]
        if len(bands) != len(expected):
            errors.append(f"{part} 应见 {len(expected)} 行，实测 {len(bands)} 行")
        for line, (text, scale, gui_y) in zip(bands, expected):
            x0, y0, x1, y1 = line["bounds"]
            label = f"{part} {text}"
            expected_top = (gui_y + viewport.get("inkTop", 0) * scale) * sy
            expected_height = viewport.get("inkHeight", 7) * scale * sy
            if min(x0, y0, w - x1, h - y1) <= 0:
                errors.append(f"{label} 接触画面边缘")
            if abs((x0 + x1) / 2 - center) > 2 * sx:
                errors.append(f"{label} 水平中心 {(x0 + x1) / 2:.1f}，预期 {center:.1f}")
            # 字形墨迹顶部与字体行原点允许两个逻辑像素的留白和取整。
            if abs(y0 - expected_top) > 2 * sy + .5:
                errors.append(f"{label} 顶边 {y0}，预期 {expected_top:.1f} 附近")
            if last_bottom is not None and y0 <= last_bottom:
                errors.append(f"{label} 与前一行重叠")
            last_bottom = y1
            expected_width = (len(text) * viewport["advance"] - 1) * scale * sx
            if abs(x1 - x0 - expected_width) > max(2, 2 * sx):
                errors.append(f"{label} 宽度 {x1 - x0}，预期 {expected_width:.1f} 附近")
            if abs(y1 - y0 - expected_height) > max(1.5, 1.3 * sy):
                errors.append(f"{label} 高度 {y1 - y0}，预期 {expected_height:.1f} 附近")
            if (len(line["glyphs"]) != len(text) or
                    any(not glyph["crossbar"] or abs(glyph["height"] - expected_height) > max(1.5, 1.3 * sy)
                        for glyph in line["glyphs"])):
                errors.append(f"{label} 的完整 H 字形数量或笔画不符")
            if line["residualPixels"] > max(2, line["pixels"] * .05):
                errors.append(f"{label} 淡出后仍有 {line['residualPixels']} 个同色像素")
    return errors


class _PausedFrame(Exception):
    """游戏在采集过程中被暂停菜单遮挡，可从域外重新触发同一场景。"""


def _capture(ctx, label):
    name = f"hud-{label}-{uuid.uuid4().hex[:10]}"
    saved = ctx.call("hud", action="capture", name=name)
    if saved is None:
        raise _PausedFrame()
    path = Path(ctx.game_dir) / "ingame-test" / "evidence" / (name + ".png")

    def written():
        error = path.with_suffix(".png.error")
        if error.is_file():
            raise AssertionError(error.read_text("utf-8"))
        return path.is_file() and path.stat().st_size > 8

    ctx.wait(written, f"读回 {label} 的游戏截图")
    ctx.visual_evidence["screenshots"].append(path.name)
    return name


def _set_option(game, command, key, value):
    if game.config().get(key) == value:
        return
    if command == "hintrender":
        game.cmd("hintrender " + value.lower())
    else:
        game.step(command)
        game.cmd(command + " select " + value)
    game.wait(lambda: game.config().get(key) == value, f"等待个人选项 {key}={value}")


def _hold(game, mode, label):
    game.wait(lambda: plain(game.state().get("title") or "") == label, "跨越边界出现测试域名主标题 " + label)
    if game.classic:
        game.ticks(12)
    else:
        expected = {"cpu": "CPURender", "opengl": "GLRender", "vulkan": "VulkanRender"}[mode]

        def stable():
            renderer = game.call("integration", check="renderer")
            return renderer["active"] == expected and plain(renderer["title"]) == label and renderer["alpha"] >= .97

        game.wait(stable, f"{expected} 实际绘制不透明主标题")


def _after_fade(game, mode):
    if game.classic:
        # 经典客户端保留上一段文本，动画计时 3.5 或 4.25 秒后停止绘制。
        deadline = time.monotonic() + 4.4
        game.wait(lambda: time.monotonic() >= deadline, "经典标题显示时段结束", timeout=8)
    else:
        game.wait(lambda: not game.call("integration", check="renderer")["title"], "主标题动画自然淡出")
    game.ticks(3)
    late = _capture(game.ctx, mode + "-idle1")
    game.ticks(4)
    return [late, _capture(game.ctx, mode + "-idle2")]


def _frames(ctx, game, mode, x):
    game.close()
    game.place(x - 3.5, 16.5)
    game.call("look", yaw=0.0, pitch=85.0)
    game.wait(lambda: TITLE not in plain(game.state().get("title") or ""), "域外位置已退出测试域名")
    # 各后端都有独立的动画时钟；只测稳定布局时先让域外标题和上一后端的动画走完。
    clear_by = time.monotonic() + 4.4
    game.wait(lambda: time.monotonic() >= clear_by, "上一段域名动画结束", timeout=9)
    game.place(x + 3.5, 16.5)
    _hold(game, mode, TITLE)
    game.call("hud", action="clear-chat")
    first = _capture(ctx, mode + "-hold1")
    game.ticks(4)
    second = _capture(ctx, mode + "-hold2")
    return [first, second, *_after_fade(game, mode)]


def _run(ctx, mode):
    game = Game(ctx)
    game.close()
    config = game.config()
    settings = (
        ("titlesize", "titleSize", "medium", config.get("titleSize", "medium")),
        ("replacesubtitlesize", "subtitlesize", "small", config.get("subtitlesize", "auto")),
        ("titlestyle", "titleStyle", "simple", config.get("titleStyle", "mixed")),
        ("hintrender", "hintRender", {"cpu": "CPU", "opengl": "OpenGL", "vulkan": "Vulkan"}[mode],
         config.get("hintRender", "OpenGL")),
    )
    evidence = ctx.visual_evidence = {"checks": [], "screenshots": [], "backend": mode}
    x = {"cpu": 104, "opengl": 120, "vulkan": 136}[mode]
    try:
        for command, key, value, old in settings:
            _set_option(game, command, key, value)
        game.close()
        viewport = ctx.call("hud", action="font", classicCpu=game.classic and mode == "cpu")
        viewport.update(guiWidth=ctx.viewport["width"], guiHeight=ctx.viewport["height"],
                        guiScale=ctx.viewport["guiScale"])
        evidence["viewport"] = viewport
        record = rectangle("QaHud" + mode, x, 12, 8, surfacename=TITLE, color="#55FFFF",
                           subtitle="\n".join(SUBTITLE), subtitlecolor="#FF55FF")
        game.add(record)
        for attempt in range(2):
            try:
                frames = _frames(ctx, game, mode, x)
                break
            except _PausedFrame:
                if attempt:
                    raise AssertionError("暂停菜单连续遮挡 HUD，当前显示设置缺少有效画面")
        measurement = ctx.call("hud", action="measure", frames=frames)
        evidence["expectedAnchor"] = {
            "x": (viewport["guiWidth"] // 2) * measurement["width"] / viewport["guiWidth"],
            "y": (viewport["guiHeight"] // 4) * measurement["height"] / viewport["guiHeight"]}
        evidence.update(measurement=measurement, checks=["水平居中", "屏幕高度的四分之一", "字号",
                        "副字幕两行的相对位置", "完整字形与裁切", "两次稳定绘制", "两次淡出后画面"])
        errors = layout_errors(viewport, measurement)
        if errors:
            evidence["errors"] = errors
            raise AssertionError(" / ".join(errors))
        return f"{mode} 在 {measurement['width']}×{measurement['height']} 的主标题和两行副字幕位置正确"
    finally:
        for command, key, value, old in reversed(settings):
            _set_option(game, command, key, old)
        game.close()


def _switch(ctx):
    game = Game(ctx)
    game.close()
    previous = game.config().get("hintRender", "OpenGL")
    evidence = ctx.visual_evidence = {"checks": [], "screenshots": []}
    try:
        _set_option(game, "hintrender", "hintRender", "OpenGL")
        game.add(rectangle("QaHudBeforeSwitch", 164, 12, 8, surfacename=TITLE, color="#55FFFF"))
        # 两种形状和颜色都不同，即使旧字盖在新字上，残留和新绘制也有独立的可见笔画。
        game.add(rectangle("QaHudAfterSwitch", 180, 12, 8, surfacename="MMMM", color="#FF55FF"))
        game.close()
        game.place(160.5, 16.5)
        game.call("look", yaw=0.0, pitch=85.0)
        game.place(167.5, 16.5)
        _hold(game, "opengl", TITLE)
        game.call("hud", action="clear-chat")
        old = _capture(ctx, "switch-old")
        start = time.monotonic()
        remaining = game.call("hud", action="remaining")
        # 依次提交切换和正常的传送命令，中间不插入额外截图或帧等待。
        game.cmd("hintrender cpu")
        game.server(f"tp {ctx.player_name} 183.5 80 16.5")
        _hold(game, "cpu", "MMMM")
        assert game.config().get("hintRender") == "CPU", "客户端未切换到 CPU"
        game.call("hud", action="clear-chat")
        first = _capture(ctx, "switch-new1")
        elapsed = time.monotonic() - start
        game.ticks(2)
        second = _capture(ctx, "switch-new2")
        faded = _after_fade(game, "switch")
        before = ctx.call("hud", action="measure", frames=[old, old, *faded])
        # 首帧单独检查，使“旧域名已消失”的时间不包含第二次采集和落盘所花的时间。
        early = ctx.call("hud", action="measure", frames=[first, first, *faded])
        current = ctx.call("hud", action="measure", frames=[first, second, *faded])
        evidence.update(before=before, first=early, current=current, remainingMs=remaining, elapsedSeconds=round(elapsed, 3),
                        checks=["切换前显示旧域名", "切换后新域名字形存在", "旧域名字形消失"])
        old_ink = sum(line["pixels"] for line in before["title"])
        new_ink = sum(line["pixels"] for line in current["subtitle"])
        leftover = sum(line["pixels"] for line in early["title"])
        if old_ink < 12:
            raise AssertionError(f"切换前未见稳定旧域名，实测青色 {old_ink} 像素")
        if leftover > max(2, old_ink * .025):
            raise AssertionError(f"切换到 CPU 并进入新域名后，稳定画面仍有旧域名青色 {leftover} 像素，新域名粉色 {new_ink} 像素")
        if new_ink < 12:
            raise AssertionError(f"切换后未见新域名，实测粉色 {new_ink} 像素")
        if elapsed * 1000 >= remaining:
            raise NotRun(f"切换采样耗时 {elapsed:.2f} 秒超过旧动画剩余 {remaining} ms，无法验证立即清理")
        return "切换后只出现新域名"
    finally:
        _set_option(game, "hintrender", "hintRender", previous)
        game.close()


def scenarios(target):
    modes = ["cpu", "opengl"]
    if "integration.vulkan" not in exclusions(target):
        modes.append("vulkan")
    displays = [Scenario("hud.position." + mode, f"{mode} 域名弹出位置与副字幕布局",
                         lambda ctx, mode=mode: _run(ctx, mode),
                         ("vulkanmod",) if mode == "vulkan" else (), visual=True) for mode in modes]
    return [*displays, Scenario("hud.renderer-switch", "后端切换时旧域名及时消失", _switch, visual=True)]
