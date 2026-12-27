"""从模组内置库试播、载入、另存、应用。用实机回读区分空洞骑士的首次进入和回访。"""
import json
from zipfile import ZipFile

from gameplay_checks import rectangle
from gui_cases import _open_title_editor, _title_control, session
from hud_cases import _capture, _set_option
from integrations import exclusions
from suite import Scenario
from title_advanced_cases import _chinese
from title_art_cases import _argb
from title_gallery_cases import BACKENDS, _arrive
from title_share_cases import _click, _library


# 取样点为屏幕百分比，以主行附近的不透明笔画验证 HUD 与编辑器的实际坐标。
CENTERS = {"genshin": (50, 21), "star_rail": (50, 12), "zenless": (50, 28),
           "hollow_knight": (50, 26), "endfield": (50, 45), "elden_ring": (50, 50),
           "breath_of_the_wild": (14, 85), "nier": (84, 74), "sekiro": (50, 45),
           "tsushima": (50, 24), "genshin_danger": (50, 21)}


def _ink(ctx, file, pos, danger=False):
    import numpy as np
    w, h = ctx.viewport["framebufferWidth"], ctx.viewport["framebufferHeight"]
    a, b = min(300, w // 8), min(185, h // 8)
    x, y = round(pos[0] * w / 100) - a, max(0, round(pos[1] * h / 100) - b)
    raw = _argb(ctx, x, y, 2 * a, 2 * b, frame=file.removesuffix(".png"))[:, :, 1:].astype(int)
    ink = (np.abs(raw - (255, 97, 61)) < 19).all(axis=2) if danger else (raw > 206).all(axis=2)
    assert ink.sum() > 45, f"{file} 的主行位置未读到足够笔画"
    return ink


def _choose(ui, key):
    _click(ui, "project_presets")
    _title_control(ui, "preset_next")
    for _ in range(4):
        if any(item.get("editorId") == "preset_" + key for item in ui.snapshot()["widgets"]):
            _click(ui, "preset_" + key)
            _title_control(ui, "preset_use")
            return
        _click(ui, "preset_next")
    raise AssertionError("缺少内置预设 " + key)


def _record(ui, name, file):
    ui.ctx.record_player_state("presets." + name, file)


def _play(ctx, backend):
    game = _chinese(ctx)
    # 测试期间工作区可能生成下一版工程，以本次实际安装的成品为准。
    with ZipFile(ctx.release) as jar:
        documents = {key: json.loads(jar.read(f"assets/areas-hint/title-presets/{key}.json")) for key in CENTERS}
    with session(ctx) as ui:
        assert not game.config().get("titleProject") and not _library(game.folder)
        _set_option(game, "hintrender", "hintRender", backend)
        game.close()
        ui.evidence["presetRenderer"] = backend
        game.place(348.5, 16.5)
        for i, name in enumerate(("云帆渡口", "望川古城北门", "白鹭长堤")):
            sub = dict(subtitle="山海之间") if i != 1 else {}
            game.add(rectangle("QaGallery" + str(i), 352 + 12 * i, 12, 8, surfacename=name, **sub))
        _arrive(game, 0)
        ui.evidence["presets"] = {}
        for key, pos in CENTERS.items():
            print("    " + key, flush=True)
            before = game.config()
            saved = _library(game.folder)
            _open_title_editor(ui)
            _choose(ui, key)
            ui.validate(ui.snapshot())
            if key == "zenless":
                _click(ui, "preset_sample", "preset_sample", "preset_expand")
                _title_control(ui, "preset_collapse")
                _record(ui, "street_long", ui.capture("street-long", ui.snapshot()))
                _click(ui, "preset_collapse", "preset_sample", "preset_expand")
                _title_control(ui, "preset_collapse")
                _record(ui, "street_empty", ui.capture("street-empty", ui.snapshot()))
                _click(ui, "preset_collapse", "preset_sample", "preset_sample", "preset_sample")
            if key == "hollow_knight":
                _record(ui, "gallery", ui.capture("gallery", ui.snapshot()))
                _click(ui, "preset_visit", "preset_preview")
                _title_control(ui, "preset_collapse")
                repeat = ui.capture("repeat", ui.snapshot())
                _ink(ctx, repeat, (18, 83))
                _click(ui, "preset_collapse", "preset_visit")
            _click(ui, "preset_use")
            _title_control(ui, "apply")
            expected = documents[key]
            view = ui.snapshot()
            assert view["titleStyleIndex"] == 0 and view["holdMs"] == expected["project"]["styles"][0]["timing"]["holdMs"]
            assert game.config() == before and _library(game.folder) == saved
            _click(ui, "expand", "scene_clean")
            _title_control(ui, "scene_restore")
            shot = ui.capture(key, ui.snapshot())
            preview = _ink(ctx, shot, pos, key == "genshin_danger")
            info = ui.evidence["presets"][key] = dict(preview=shot, pixels=int(preview.sum()))
            _click(ui, "scene_restore", "collapse", "projects", "project_save", "project_confirm", "project_back")
            _title_control(ui, "apply")
            assert _library(game.folder) == {**saved, expected["name"]: expected}, f"{key} 另存工程和内置工程不符"
            assert game.config() == before
            _click(ui, "apply")
            ui.screen("AreasHintConfigScreen")
            ui.leave()
            assert game.config()["titleProject"] == expected["project"], f"{key} 预设应用后的 HUD 工程不符"
            if key == "hollow_knight":
                _arrive(game, 2)
                game.ticks(58)
                first = _capture(ctx, key + "-first") + ".png"
                _ink(ctx, first, pos)
                _record(ui, key, first)
            _arrive(game, 1)
            game.ticks(18)
            _arrive(game, 0)
            game.ticks(22)
            assert ctx.call("integration", check="renderer")["active"] == BACKENDS[backend], f"{key} 渲染后端不符"
            actual = _capture(ctx, key + "-live") + ".png"
            info["hud"] = actual
            if key == "hollow_knight":
                _ink(ctx, actual, (18, 83))
                _record(ui, key + "_return", actual)
            else:
                ink = _ink(ctx, actual, pos, key == "genshin_danger")
                # 允许游戏背景与抗锯齿改变半透明边缘，检查完全发亮的笔画仍出现在相同位置。
                info["match"] = float((ink & preview).sum() / preview.sum())
                assert info["match"] > .77, f"{key} 实播与预览文字位置或字形不符 {info}"
                _record(ui, key, actual)
        ui.evidence["checks"].append("全部内置预设逐一试播、另存、应用和跨域名，核对本机工程、首访与回访、预览和实播字形")


def preset_scenarios(target):
    states = tuple("presets." + key for key in ("gallery", "street_long", "street_empty", *CENTERS, "hollow_knight_return"))
    backend = "CPU" if target.loader == "forge" else "OpenGL"
    yield Scenario("gui.title-gallery-presets", "内置跳字预设的试播、另存及实播 · " + backend,
                   lambda ctx: _play(ctx, backend), visual=True, fresh_client=True, player_states=states)
    if "integration.vulkan" not in exclusions(target):
        yield Scenario("gui.title-gallery-presets-vulkan", "内置跳字预设的试播、另存及实播 · Vulkan",
                       lambda ctx: _play(ctx, "Vulkan"), ("vulkanmod",), visual=True, fresh_client=True, player_states=states)
