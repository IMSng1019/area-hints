"""从原生鼠标与键盘入口调色。在隔离实例中同时核对界面、保存值和实播像素。"""
from hashlib import sha256
import json
from shutil import copyfile
from zipfile import ZipFile

from gameplay_checks import Game, rectangle
from gui_cases import _open_title_editor, _title_control, session
from hud_cases import _capture
from targets import ROOT
from title_art_cases import _argb, _drag
from title_share_cases import _click, _enter, _library, _name


def _press(ui, x, y, button, dx=0, dy=0):
    assert ui.call("drag-title-head", button=button, start=x, y=y, end=x + dx, endY=y + dy)


def title_workflow(ctx):
    """从快捷页改时长到重新打开工程，全程走游戏屏幕的输入回调。"""
    settings = Game(ctx)
    if settings.config().get("language") != "zh_cn":
        settings.step("language")
        settings.call_after("language select zh_cn", lambda: settings.config().get("language") == "zh_cn", "切换模组语言")
    with session(ctx) as ui:
        game = ui.game
        assert not game.config().get("titleProject")
        game.place(424.5, 16.5)
        game.add(rectangle("QaWorkflow", 428, 12, 8, surfacename="鸣泉渡", color="#7EDBFF"))
        game.place(431.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaWorkflow", "命中预览域名")
        _open_title_editor(ui)

        def capture(state, control):
            _title_control(ui, control)
            view = ui.snapshot()
            ui.validate(view)
            ctx.record_player_state("workflow." + state, ui.capture(state, view))

        _enter(ui, "main", "3")
        _click(ui, "enter")
        for value in ("8", "66"):
            ui.call("text", text=value)
            assert ui.call("title-key", key="TAB")
        ui.call("text", text="4")
        ui.call("enter")
        ready = ui.snapshot()
        assert [ready[k] for k in ("enterMs", "holdMs", "exitMs")] == [400, 3300, 200]
        _click(ui, "tab_create")
        track = _title_control(ui, "track_0")
        _press(ui, track["clickX"], track["clickY"], 1)
        _title_control(ui, "track_label")
        ui.call("text", text="主行光晕")
        _click(ui, "track_label_ok", "find_track")
        _title_control(ui, "track_search")
        ui.call("text", text="光晕")
        capture("tracks", "track_result_0")
        _click(ui, "track_go")

        _enter(ui, "seek", "10")
        assert ui.call("title-key", key="I")
        _enter(ui, "seek", "22")
        assert ui.call("title-key", key="O")
        _click(ui, "loop", "play")
        capture("range", "range_clear")
        # 等待跨越一整轮以上，检查回绕后仍在 500–1100 毫秒内播放。
        samples = []
        for _ in range(9):
            game.ticks(3)
            view = ui.snapshot()
            assert view["playing"] and 500 <= view["positionMs"] < 1100
            samples.append(view["positionMs"])
        assert any(a > b for a, b in zip(samples, samples[1:])), samples
        ui.evidence["rangeSamplesMs"] = samples
        _click(ui, "play", "range_clear", "loop")

        _name(ui, "save_project", "渡口清晨")
        _click(ui, "project_back")
        _enter(ui, "style_start", "2")
        _click(ui, "save_project")
        _title_control(ui, "find_track")
        saved = _library(game.folder)["渡口清晨"]["project"]
        style = saved["styles"][0]
        assert style["startMs"] == 100 and style["layers"][0]["label"] == "主行光晕"
        assert not style["markers"] and "鸣泉渡" not in json.dumps(saved, ensure_ascii=False)
        _click(ui, "projects")
        _name(ui, "project_copy", "渡口黄昏")
        _click(ui, "project_search")
        ui.call("text", text="清晨")
        capture("projects", "project_search_clear")
        assert not game.config().get("titleProject"), "保存工程不应提前改变跳字"
        ui.call("enter")
        _click(ui, "apply")
        ui.screen("AreasHintConfigScreen")
        ui.leave()
        config = game.config()
        assert config["titleProject"] == saved and config["titleProjectName"] == "渡口清晨"
        ui.evidence["checks"].append("三段时长、轨道备注、试播区间、原地保存、筛选重开并应用")


def title_pointer(ctx):
    """用原生鼠标入口剪出三段，选择后两段共同微移，再在其中一段上设置缓动。"""
    settings = Game(ctx)
    if settings.config().get("language") != "zh_cn":
        settings.step("language")
        settings.call_after("language select zh_cn", lambda: settings.config().get("language") == "zh_cn", "切换模组语言")
    with session(ctx) as ui:
        game = ui.game
        assert not game.config().get("titleProject")
        game.place(424.5, 16.5)
        game.add(rectangle("QaPointer", 428, 12, 8, surfacename="雾港", color="#8CF0DC"))
        game.place(431.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaPointer", "预览鼠标测试域名")
        _open_title_editor(ui)
        _enter(ui, "main", "3")
        _click(ui, "tab_create")
        ruler = _title_control(ui, "ruler")
        lane = _title_control(ui, "lane_0")
        # 标尺命中区两侧各有两像素余量，以下时刻均为默认 76 刻时间轴上的绝对毫秒。
        def x(ms):
            return ruler["x"] + 2 + round(ms * (ruler["width"] - 5) / 3800)

        def capture(state, control):
            _title_control(ui, control)
            view = ui.snapshot()
            ui.validate(view)
            ctx.record_player_state("pointer." + state, ui.capture(state, view))

        _press(ui, x(1000), ruler["clickY"], 1)
        _click(ui, "context_marker")
        ui.wait_view(lambda v: v["positionMs"] == 1000, "右键在标尺上设置标记")
        _press(ui, x(1000), ruler["y"] + 5, 0, x(1400) - x(1000))
        ui.wait_view(lambda v: v["positionMs"] == 1400, "拖动标记至第 28 刻")
        assert ui.call("title-key", key="C")
        _press(ui, x(1400), lane["clickY"], 0)
        assert ui.call("title-key", key="V")
        _press(ui, x(2200), lane["clickY"], 1)
        capture("menu", "context_split")
        _click(ui, "context_split")
        ui.wait_view(lambda v: v["positionMs"] == 2200, "右键按光标位置分割")
        _press(ui, x(600), lane["clickY"], 1)
        _click(ui, "context_remove")
        _title_control(ui, "lane_0")
        _press(ui, x(1100), lane["clickY"], 0, x(2500) - x(1100))
        _click(ui, "clips_back", "undo", "redo")
        _enter(ui, "seek", "32")
        capture("group", "clips_clear")
        _click(ui, "clips_clear")
        _title_control(ui, "lane_0")
        # 切换到尾段，再从空白处仅框中前一段，验证关键帧页接手的是金框所指的片段。
        _press(ui, x(2600), lane["clickY"], 0)
        _press(ui, x(1100), lane["clickY"], 0, x(1800) - x(1100))
        _title_control(ui, "clips_clear")
        assert ui.call("title-key", key="F1")
        _click(ui, "help_close")
        _click(ui, "view_keys")
        for at in (1600, 1900):
            row = _title_control(ui, "key_lane_X")
            _press(ui, x(at), row["clickY"], 1)
            _click(ui, "context_add_key")
        row = _title_control(ui, "key_lane_X")
        _press(ui, x(1600), row["clickY"], 1)
        capture("keys", "context_ease")
        _click(ui, "context_ease")
        assert not game.config().get("titleProject"), "鼠标编辑提前写入生效设置"
        _click(ui, "apply")
        ui.screen("AreasHintConfigScreen")
        ui.leave()
        style = game.config()["titleProject"]["styles"][0]
        assert style["markers"] == [1400], style["markers"]
        clips = style["layers"][0]["clips"]
        assert [(c["offsetMs"], c["durationMs"]) for c in clips] == [(1350, 800), (2150, 1600)], clips
        points = clips[0]["animation"]["X"]
        assert [(p["ms"], p["curve"]) for p in points] == [(1650, "EASE"), (1950, "LINEAR")], points
        assert len(style["layers"][1]["clips"]) == 1
        ui.evidence["checks"].append("鼠标分割、删除、跨片段微移及撤销重做，缓动点按原素材时刻保存")


def _color_count(ctx, frame, rgb):
    import numpy as np
    view = ctx.viewport
    factor = round(view["guiScale"])
    x = (view["width"] // 2 - 64) * factor
    y = (view["height"] // 4 - 5) * factor
    data = _argb(ctx, x, y, 128 * factor, 30 * factor, frame=frame.removesuffix(".png"))
    pixels = (np.abs(data[:, :, 1:].astype(int) - rgb) <= 5).all(axis=2)
    count = int(pixels.sum())
    assert count >= 16 * factor ** 2, f"标题区域没有形成目标颜色的字形 {rgb=} {count=}"
    return count


def _check_square(ui, file):
    # 纯色板的下沿应从左至右接近黑色，防止即时后端把底层页面的字叠到调色器上。
    import numpy as np
    square = _title_control(ui, "picker_sv")
    scale = round(ui.snapshot()["guiScale"])
    l = square["x"] + 4
    top = square["y"] + square["height"] * 2 // 3
    w = square["width"] - 8
    h = square["height"] // 3 - 4
    rgb = _argb(ui.ctx, l * scale, top * scale, w * scale, h * scale, frame=file)[:, :, 1:]
    leaked = int(np.count_nonzero(rgb.max(axis=2) > 130))
    assert leaked == 0, f"调色区有被底层文字遮盖的亮点 {leaked=}"


def _navigation(ui):
    assert ui.call("title-key", key="F1")
    _title_control(ui, "help_create")
    ui.validate(ui.snapshot())
    ui.ctx.record_player_state("tools.help", ui.capture("help", ui.snapshot()))
    _click(ui, "help_tracks", "help_close")
    canvas = _title_control(ui, "canvas")
    x, y = canvas["clickX"], canvas["clickY"]
    assert ui.call("scroll", x=x, y=y, amount=1)
    zoomed = ui.wait_view(lambda v: v["titleZoom"] > 1, "画布接收滚轮")
    _press(ui, x, y, 2, -8)
    moved = ui.wait_view(lambda v: v["titleViewX"] > zoomed["titleViewX"], "中键平移放大后的画布")
    assert ui.call("scroll", x=x, y=y, amount=-1)
    normal = ui.wait_view(lambda v: v["titleZoom"] == 1 and v["titleViewX"] == 0, "缩回完整画面")
    assert normal["positionMs"] == moved["positionMs"] == zoomed["positionMs"] == 500
    # 右键点标题，直接进入内容属性，无需按窗口宽度选择工具栏或抽屉。
    _press(ui, x, canvas["y"] + canvas["height"] * (.25 + 6 / normal["height"]), 1)
    _title_control(ui, "key_color")
    ui.evidence["navigation"] = [zoomed["titleZoom"], zoomed["titleViewX"], moved["titleViewX"]]


def _paint(ui):
    _click(ui, "tab_paint", "art_new", "paint_palette_6", "paint_symmetry_x", "paint_symmetry_y")
    canvas = _title_control(ui, "paint_canvas")
    # 用对称笔迹和中心方框检查透明边缘、色板及临时吸管不会改动图案。
    corners = [(15, 1), (13, 1), (8, 7), (4, 8), (1, 14), (1, 15)]
    for a, b in zip(corners, corners[1:]):
        _drag(ui, canvas, (a[0] + .5, a[1] + .5), (b[0] + .5, b[1] + .5), 32)
    _click(ui, "paint_palette_12", "paint_rect")
    _drag(ui, canvas, (8.5, 8.5), (15.5, 15.5), 32)
    _click(ui, "paint_pencil", "paint_canvas", "paint_palette_8")
    _press(ui, canvas["clickX"], canvas["clickY"], 1)
    _click(ui, "swatch_paint_color_0")
    new_color = _title_control(ui, "picker_original")
    view = ui.snapshot()
    ui.validate(view)
    photo = ui.capture("paint", view)
    factor = round(view["guiScale"])
    sample = _argb(ui.ctx, round(new_color["clickX"] * factor), round(new_color["clickY"] * factor),
                   1, 1, frame=photo)[0, 0, 1:]
    assert max(abs(int(x) - y) for x, y in zip(sample, (75, 184, 255))) <= 3, sample
    _check_square(ui, photo)
    ui.ctx.record_player_state("tools.paint", photo)
    _click(ui, "picker_cancel", "art_cancel", "art_resume", "art_cancel")
    _title_control(ui, "art_resume")
    _click(ui, "art_cancel")


def _export(ui, name="暮潮"):
    # 从真实界面导出一份可复用的动态颜色示例，核对包内没有试色原稿、示例域名或个人色板。
    _click(ui, "projects")
    _name(ui, "project_save", name)
    _click(ui, "project_export", "project_confirm")
    package = ui.game.folder / "title-exports" / (name + ".areahints")
    ui.ctx.wait(package.is_file, "导出颜色动画示例")
    with ZipFile(package) as archive:
        assert set(archive.namelist()) == {"manifest.json", "project.json"}
        raw = archive.read("project.json")
        manifest = json.loads(archive.read("manifest.json"))
        assert manifest["projectSha256"] == sha256(raw).hexdigest()
        assert not manifest["resources"] and not manifest["events"]
        assert json.loads(raw) == _library(ui.game.folder)[name]
        assert all(word not in raw.decode() for word in ("星河渡", "QaColors", "title-swatches"))
    ui.evidence["exported"] = str(package)
    ui.evidence["archiveSha256"] = sha256(package.read_bytes()).hexdigest()
    _click(ui, "project_back")
    return json.loads(raw)


def title_recolor(ctx):
    """全新实例只读取仓库中从游戏导出的示例，换用接收端的域名并重编末色。"""
    incoming = copyfile(ROOT / "docs/area-title-tools/暮潮.areahints", ctx.channel / "title-sample.areahints")
    with session(ctx) as ui:
        game = ui.game
        assert not _library(game.folder) and not game.config().get("titleProject")
        game.place(437.5, 16.5)
        game.add(rectangle("QaColorReceiver", 442, 12, 8, surfacename="青石渡口北岸", color="#FFCC33"))
        game.place(445.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaColorReceiver", "命中接收端的新域名")
        _open_title_editor(ui)
        assert ui.call("drop-title-project")
        _click(ui, "tab_create")
        _enter(ui, "seek", "30")
        _click(ui, "expand")
        _title_control(ui, "collapse")
        original = ui.capture("from-package", ui.snapshot())
        ui.evidence["initialPixels"] = _color_count(ctx, original, (51, 221, 255))
        ctx.record_player_state("recolor.from-package", original)
        _click(ui, "collapse", "prop_page", "jump_content", "swatch_color")
        _enter(ui, "picker_hex", "#67E5C4")
        _click(ui, "picker_star", "picker_preview")
        _title_control(ui, "picker_restore")
        edited = ui.capture("edited", ui.snapshot())
        ui.evidence["editedPixels"] = _color_count(ctx, edited, (103, 229, 196))
        ctx.record_player_state("recolor.edited", edited)
        _click(ui, "picker_restore", "picker_ok")
        assert not _library(game.folder) and not game.config().get("titleProject")
        assert (game.folder / "title-swatches.json").is_file()
        exported = _export(ui, "新岸")
        with ZipFile(incoming) as archive:
            expected = json.loads(archive.read("project.json"))
        expected["name"] = "新岸"
        expected["project"]["styles"][0]["layers"][0]["clips"][0]["animation"]["COLOR"][1]["value"] = "#67E5C4"
        assert exported == expected, "重编时除工程名及末色外还有其他字段改变"
        ui.evidence["importedSha256"] = sha256(incoming.read_bytes()).hexdigest()
        _click(ui, "apply")
        ui.screen("AreasHintConfigScreen")
        ui.leave()
        game.place(437.5, 16.5)
        game.wait(lambda: game.state().get("area") is None, "离开接收端域名")
        game.place(445.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaColorReceiver", "再次进入接收端域名")
        game.call("hud", action="clear-chat")
        game.ticks(39)
        final = _capture(ctx, "recolor")
        ctx.record_player_state("recolor.playback", final + ".png")
        ui.evidence["hudPixels"] = _color_count(ctx, final, (103, 229, 196))
        assert ui.evidence["initialPixels"] == ui.evidence["editedPixels"] == ui.evidence["hudPixels"]
        ui.evidence["checks"].extend(["空目录导入暮潮并使用本机域名", "颜色关键帧就地编辑、收藏及放大预览",
                                      "重新导出逐项比对、个人色板隔离、实际 HUD 末色与笔画像素数"])


def title_tools(ctx):
    # 独立客户端以中文检查域名术语和紧凑控件，保留默认主测试流程的英文覆盖。
    settings = Game(ctx)
    if settings.config().get("language") != "zh_cn":
        settings.step("language")
        settings.call_after("language select zh_cn", lambda: settings.config().get("language") == "zh_cn", "切换模组语言")
    with session(ctx) as ui:
        game = ui.game
        assert not game.config().get("titleProject")
        game.place(424.5, 16.5)
        game.add(rectangle("QaColors", 428, 12, 8, surfacename="星河渡", color="#55FFFF"))
        game.place(431.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaColors", "进入调色测试域名")
        _open_title_editor(ui)
        _enter(ui, "main", "2")
        _click(ui, "tab_create")
        _navigation(ui)
        ui.capture("workspace", ui.snapshot())
        _paint(ui)
        _click(ui, "key_color", "swatch_key_value")
        _enter(ui, "picker_hex", "#FF3355")
        _title_control(ui, "picker_ok")
        ui.validate(ui.snapshot())
        preview = ui.capture("picker", ui.snapshot())
        _check_square(ui, preview)
        ctx.record_player_state("tools.picker", preview)
        _click(ui, "picker_ok")
        _enter(ui, "seek", "30")
        _click(ui, "key_add", "swatch_key_value")
        _enter(ui, "picker_hex", "#33DDFF")
        _click(ui, "picker_ok")
        assert ui.call("title-key", key="J")
        ui.wait_view(lambda v: v["positionMs"] == 500, "J 跳回第一帧")
        assert ui.call("title-key", key="K")
        ui.wait_view(lambda v: v["positionMs"] == 1500, "K 跳到第二帧")
        _enter(ui, "seek", "20")
        _click(ui, "swatch_color", "picker_preset_0", "picker_cancel")
        _click(ui, "expand")
        _title_control(ui, "collapse")
        middle = ui.capture("mid-color", ui.snapshot())
        ctx.record_player_state("tools.mid", middle)
        ui.evidence["middlePixels"] = _color_count(ctx, middle, (153, 136, 170))
        assert not game.config().get("titleProject"), "试色提前写入生效配置"
        _click(ui, "collapse")
        _export(ui)
        _click(ui, "apply")
        ui.screen("AreasHintConfigScreen")
        ui.leave()
        project = game.config()["titleProject"]
        layer = project["styles"][0]["layers"][0]
        keys = layer["clips"][0]["animation"]["COLOR"]
        assert project["version"] == 12 and "color" not in layer and len(project["styles"][0]["layers"]) == 2
        assert [(k["ms"], k["value"]) for k in keys] == [(500, "#FF3355"), (1500, "#33DDFF")]
        game.place(424.5, 16.5)
        game.wait(lambda: game.state().get("area") is None, "离开调色测试域名")
        game.place(431.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaColors", "重新进入调色测试域名")
        game.call("hud", action="clear-chat")
        game.ticks(39)
        final = _capture(ctx, "color-key")
        ctx.record_player_state("tools.hud", final + ".png")
        ui.evidence["hudPixels"] = _color_count(ctx, final, (51, 221, 255))
        ui.evidence["checks"].extend(["F1、滚轮、中键平移和右键直接编辑", "画稿右键取色及未保存保护",
                                      "第 20 刻 RGB 插值、J/K 跳转、保存颜色通道和重入域名末色实播"])
