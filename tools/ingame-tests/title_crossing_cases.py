"""从编辑器切换五种连续模式，跨入真实域名后同时核验播放快照和屏幕笔画。"""
from shutil import copyfile

from gameplay_checks import rectangle
from gui_cases import _open_title_editor, _title_control, session
from hud_cases import _capture
from player_text import _unpack
from suite import Scenario
from targets import ROOT
from title_art_cases import _argb
from title_gallery_cases import _archive, _arrive, _compare, _ink
from title_share_cases import _click, _enter


MODES = {"REPLACE": "replace", "CROSSFADE": "smooth", "QUEUE": "queue", "TEXT": "text_only", "PARALLEL": "parallel"}
FIRST, NEXT = "HHHHHHH", "H"
OVERLAP = 1800


def _transition(mode, first, state):
    # 上方短标题不带声音，HUD 与驱动共用单调时钟，不能用脚本的墙钟测量是否复用了原时刻。
    entries, now = state["entries"], state["now"]
    assert state["mode"] == mode and first["start"] < now < first["start"] + first["duration"], state
    single = mode in ("TEXT", "REPLACE")
    assert [item["current"] for item in entries] == ([NEXT] if single else [FIRST, NEXT]), state
    last = entries[-1]
    assert last["duration"] == first["duration"] and last["fadeMs"] == 0
    if mode == "TEXT":
        assert last["start"] == first["start"], "仅换字时错误重启了播放时钟"
        return
    if mode == "QUEUE":
        assert entries[0] == first and last["start"] == first["start"] + first["duration"] > now, state
        return
    assert first["start"] < last["start"] <= now, state
    if mode == "CROSSFADE":
        assert entries[0] == dict(first, fadeAt=last["start"], fadeMs=OVERLAP), state
        assert now < last["start"] + OVERLAP
    elif mode == "PARALLEL":
        assert entries[0] == first, "并行显示不应提前淡出前一段"


def _letters(masks, first=False, second=False):
    # 此用例没有副字幕，按现有取色探针的青色、粉色两个通道分别核对前后地点。
    import numpy as np
    assert set(masks) == ({"title"} if first else set()) | ({"subtitle"} if second else set()), list(masks)
    for key, ink in masks.items():
        mask = _unpack(ink)
        edges = np.flatnonzero(np.diff(np.r_[False, mask.any(axis=0), False]))
        assert len(edges) == (14 if key == "title" else 2), f"{key} 的 H 数量不符 {edges}"
        for left, right in edges.reshape(-1, 2):
            glyph = mask[:, left:right]
            assert glyph[:, 0].all() and glyph[:, -1].all() and glyph.all(axis=1).any() and not glyph.all()


def _observe(ctx, labels, minimum=0):
    def ready():
        state = ctx.call("title-sequence")
        entries = state["entries"]
        if [item.get("current") for item in entries] != labels:
            return None
        return state if not entries or state["now"] - entries[-1]["start"] >= minimum else None
    return ctx.wait(ready, f"观察 HUD 队列 {labels}，末项经过至少 {minimum} 毫秒", timeout=7)


def _exercise(ui, mode, path):
    ctx = ui.ctx
    _open_title_editor(ui)
    assert ui.call("drop-title-project")
    _click(ui, "tab_crossing", "mode_" + MODES[mode])
    project = _archive(path)[0]["project"]
    project["mode"] = mode
    if mode == "CROSSFADE":
        _enter(ui, "overlap", str(OVERLAP))
        project["overlapMs"] = OVERLAP
    _title_control(ui, "apply")
    result = ui.evidence["modes"][mode] = dict(editor=ui.capture(mode + "-editor", ui.snapshot()))
    _click(ui, "apply")
    ui.screen("AreasHintConfigScreen")
    ui.leave()
    assert ui.game.config()["titleProject"] == project, f"{mode} 应用后工程字段不符"
    assert not ctx.call("title-sequence")["entries"], "切换工程后仍留有上一模式的队列"

    def picture(stage):
        name = result[stage] = _capture(ctx, mode + "-" + stage) + ".png"
        return _ink(ui, name)

    _arrive(ui.game, 0)
    before = result["before"] = _observe(ctx, [FIRST], 580)
    first = before["entries"][0]
    assert first["duration"] == 3800 and first["fadeMs"] == 0
    original = picture("first")
    _letters(original, first=True)
    _arrive(ui.game, 1)
    after = result["after"] = ctx.call("title-sequence")
    _transition(mode, first, after)
    if mode == "QUEUE":
        result["queueScores"] = _compare(original, picture("waiting"))
        ctx.record_player_state("cross.waiting", result["waiting"])
    if mode in ("PARALLEL", "CROSSFADE"):
        overlap = result["overlap"] = _observe(ctx, [FIRST, NEXT], 570)
        _transition(mode, first, overlap)
        mixed = picture("mixed")
        _letters(mixed, first=mode == "PARALLEL", second=True)
        if mode == "PARALLEL":
            a, b = mixed["title"]["bounds"], mixed["subtitle"]["bounds"]
            assert b[1] > a[3], f"并行域名未分行 {a}, {b}"
            result["stackBounds"] = [a, b]
        else:
            # 中间的 H 可能盖住前一地点。只用最左侧笔画确认旧字已变暗但仍有青色残影。
            ink = original["title"]
            x, y, right, bottom = ink["bounds"]
            width = (right - x) // 4
            pixels = _argb(ctx, x, y, width, bottom - y, frame=result["mixed"]).astype(int)
            contrast = pixels[:, :, 2:].min(axis=2) - pixels[:, :, 1]
            glow = contrast[_unpack(ink)[:, :width]]
            result["residualPixels"] = int(((glow > 18) & (glow < 160)).sum())
            assert result["residualPixels"] > len(glow) * .7, "旧字未呈现过渡中的青色笔画"
        ctx.record_player_state("cross.mixed-" + mode, result["mixed"])
    final = result["settled"] = _observe(ctx, [NEXT], 580)
    assert final["entries"][0] == after["entries"][-1], "过渡后新地点时钟或内容被改动"
    _letters(picture("second"), second=True)
    ctx.record_player_state("cross." + mode, result["second"])


def title_crossing(ctx):
    source = ROOT / "docs" / "area-title-examples" / "01-upper.areahints"
    path = copyfile(source, ctx.channel / "title-sample.areahints")
    with session(ctx) as ui:
        ui.evidence["modes"] = {}
        game = ui.game
        game.place(348.5, 16.5)
        for i, (name, color) in enumerate(((FIRST, "#55FFFF"), (NEXT, "#FF55FF"))):
            game.add(rectangle("QaGallery" + str(i), 352 + 12 * i, 12, 8, surfacename=name, color=color))
        for mode in MODES:
            print("    " + mode, flush=True)
            _exercise(ui, mode, path)
        _observe(ctx, [])
        assert not _ink(ui, _capture(ctx, "natural-end")), "自然结束后仍残留上一轮笔画"
        ui.evidence["checks"].append("五种模式分别从正式编辑器应用，核对真实跨域名后的时钟、顺序、内容、淡化与分行")


def crossing_scenario():
    return Scenario("gui.title-gallery-crossing", "上方短标题连续跨域名的五种模式", title_crossing,
                    visual=True, fresh_client=True, player_states=tuple("cross." + mode for mode in MODES)
                    + ("cross.waiting", "cross.mixed-PARALLEL", "cross.mixed-CROSSFADE"))
