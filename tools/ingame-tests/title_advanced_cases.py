"""从空白界面创作《星港》，核对时间轴、原稿、源组件与实播图案。"""
from hashlib import sha256
import json
from shutil import copyfile
from zipfile import ZipFile

from gameplay_checks import Game, rectangle
from gui_cases import _open_title_editor, _title_control, session
from hud_cases import _capture
from targets import ROOT
from title_art_cases import _argb, _drag
from title_share_cases import _click, _enter, _library
from title_tool_cases import _export, _press


_HALF_WIDTH, _TOP = 104, 12


def _page(ui, name):
    _click(ui, "prop_page", "jump_" + name)


def _picture(ui, label, wait, group="advanced"):
    _title_control(ui, wait)
    view = ui.snapshot()
    ui.validate(view)
    file = ui.capture(label, view)
    ui.ctx.record_player_state(group + "." + label, file)
    return file


def _gradient(ui):
    _page(ui, "content")
    _enter(ui, "color", "FF9955")
    # 320 像素宽时也要给两侧花饰、首帧位移和加长后的副字幕留足空间。
    _page(ui, "relative")
    _enter(ui, "max_width", "196")
    _page(ui, "appearance")
    _enter(ui, "padding", "14")
    _enter(ui, "gradient", "#62DAFF")
    _click(ui, "gradient_editor", "ramp_add")
    _enter(ui, "ramp_hex", "#FFF3AC")
    _click(ui, "ramp_curve")
    _picture(ui, "gradient", "ramp_position")
    _click(ui, "ramp_gallery", "ramp_star")
    _picture(ui, "gallery", "ramp_choice_0")
    library = json.loads((ui.game.folder / "title-gradients.json").read_text(encoding="utf-8"))
    assert len(library["gradients"]) == 1
    gradient = library["gradients"][0]
    assert gradient["start"] == "#FFFF9955" and gradient["end"] == "#FF62DAFF"
    assert gradient["ramp"]["stops"] == [{"at": 5000, "color": "#FFFFF3AC"}]
    _click(ui, "ramp_choice_1", "ramp_undo", "ramp_redo",
           "ramp_gallery", "ramp_favorites", "ramp_choice_0", "ramp_ok")


def _keyframes(ui):
    _page(ui, "transform")
    for prop, value in (("x", "-14"), ("y", "4")):
        _enter(ui, "seek", "10")
        _click(ui, "key_" + prop)
        _enter(ui, "key_value", value)
        _enter(ui, "seek", "30")
        _click(ui, "key_add")
        _enter(ui, "key_value", "0")
    assert ui.call("title-key", key="U")
    a, b = _title_control(ui, "key_lane_X"), _title_control(ui, "key_lane_Y")
    # 只在当前两条可见属性行拉框。框住四点后修改整组跨度，同时保留起点和各自的值。
    assert ui.call("drag-title-head", start=a["x"] + a["width"] * .06, end=a["x"] + a["width"] * .53,
                   y=min(a["clickY"], b["clickY"]) - 3, endY=max(a["clickY"], b["clickY"]) + 3)
    _enter(ui, "key_span", "24")
    assert ui.call("title-key", key="F9")
    _picture(ui, "keys", "key_selection")
    _click(ui, "view_tracks")
    _enter(ui, "seek", "40")


def _emblem(ui):
    _click(ui, "tab_paint", "art_vector", "paint_path_ellipse")
    _enter(ui, "paint_color_0", "#FFFFDD80")
    _enter(ui, "paint_color_1", "#FF56CAD9")
    canvas = _title_control(ui, "paint_canvas")
    _drag(ui, canvas, (2.5, 2.5), (29.5, 29.5), 32)
    _click(ui, "paint_path_ramp", "ramp_add")
    _enter(ui, "ramp_hex", "#FFFFF4C0")
    _click(ui, "ramp_ok", "paint_paths", "paint_path_new", "paint_path_rect")
    _drag(ui, canvas, (9.5, 9.5), (22.5, 22.5), 32)
    _click(ui, "paint_path_fill", "paint_paths", "paint_path_operation", "paint_path_new",
           "paint_palette_6", "paint_path_pen")
    for x, y in ((15, 11), (20, 15), (15, 20), (11, 15)):
        _drag(ui, canvas, (x + .5, y + .5), (x + .5, y + .5), 32)
    _click(ui, "paint_path_closed", "paint_path_fill", "paint_paths")
    _picture(ui, "paths", "paint_path_operation")
    _click(ui, "art_insert")


def _place(ui, right):
    _page(ui, "relative")
    _click(ui, "anchor", "anchor")
    _title_control(ui, "relative_layer")
    _enter(ui, "pivot_x", "100" if right else "0")
    _page(ui, "transform")
    _enter(ui, "prop_x", "5" if right else "-5")
    _enter(ui, "prop_y", "0")


def _components(ui):
    # A 保存矢量图，B 保存指向 A 的实例。两边只放 B，调整一次 B 的源即可同步。
    _page(ui, "component")
    _click(ui, "save_component", "remove", "link_component")
    _page(ui, "transform")
    _enter(ui, "prop_scale", "0.68")
    _page(ui, "component")
    _click(ui, "save_component", "remove", "link_component")
    _place(ui, False)
    _page(ui, "component")
    _click(ui, "link_component")
    _place(ui, True)
    _page(ui, "content")
    _click(ui, "component_open")
    _enter(ui, "prop_rotation", "45")
    _picture(ui, "component", "component_done")
    _click(ui, "component_done")
    _enter(ui, "seek", "40")


def _check_document(data):
    project = data["project"]
    assert project["version"] == 15
    assert all(s not in str(data) for s in ("云帆星港湾", "QaStar", "title-swatches", "title-gradients"))
    assert len(project["components"]) == 2
    assert project["components"][0][0]["source"] == "IMAGE"
    link = project["components"][1][0]
    assert (link["source"], link["n"], link["rotation"]) == ("COMPONENT", 1, 45)
    main, sub, left, right = project["styles"][0]["layers"]
    assert main["source"] == "TITLE" and sub["source"] == "SUBTITLE"
    assert (main["format"]["maxWidth"], main["format"]["padding"]) == (196, 14)
    assert main["format"]["ramp"]["stops"] == [{"at": 5000, "color": "#FFF3AC"}]
    animation = main["clips"][0]["animation"]
    for prop in ("X", "Y"):
        assert [(point["ms"], point["curve"]) for point in animation[prop]] == [(500, "EASE"), (1700, "EASE")]
    assert len(project["artworks"]) == 1
    shapes = project["artworks"][0]["layers"][0]["paths"]
    assert len(shapes) == 3 and shapes[1]["operation"] == "SUBTRACT"
    assert shapes[0]["ramp"]["stops"][0]["color"] == "#FFFFF4C0"
    for layer, x, pivot in ((left, -5, 0), (right, 5, 100)):
        assert (layer["source"], layer["n"], layer["x"]) == ("COMPONENT", 2, x)
        assert layer["format"]["relative"] == 0 and layer["format"]["pivotX"] == pivot
    assert all(not item["text"] for item in (main, sub, left, right))


def _measure(ctx, filename):
    view = ctx.viewport
    scale = round(view["guiScale"])
    x, y = (view["width"] // 2 - _HALF_WIDTH) * scale, (view["height"] // 4 - _TOP) * scale
    data = _argb(ctx, x, y, 2 * _HALF_WIDTH * scale, 48 * scale, frame=filename.removesuffix(".png"))
    return _measure_rgb(data[:, :, 1:].astype(int), scale)


def _measure_rgb(rgb, scale):
    import numpy as np

    def mask(color, tolerance=5):
        return (np.abs(rgb - color) <= tolerance).all(axis=2)

    first, last = mask((255, 153, 85)), mask((98, 218, 255))
    # 金色星芯的半透明边缘会混入天空或预览底色，仅对不透明内核做逐像素比对。
    hot = mask((255, 206, 87), 1)
    assert first.sum() > scale * scale * 5 and last.sum() > scale * scale * 5
    l = int(np.nonzero(first)[1].min())
    r = int(np.nonzero(last)[1].max())
    middle = mask((255, 243, 172))
    middle[:, :l] = middle[:, r + 1:] = False
    assert middle.sum() > scale * scale * 5, "标题中央缺少浅金色笔画"
    a, b = int(hot[:, :l].sum()), int(hot[:, r + 1:].sum())
    assert l < r and min(a, b) >= 4 * scale ** 2, f"缺少主行两侧的金色星芯 {l=} {r=} {a=} {b=}"
    cy, cx = np.nonzero(hot[:, :l])
    center = [float(v.min() + v.max() + 1) / (2 * scale) for v in (cx, cy)]
    pixels = sha256(np.packbits([first, middle, last, hot]).tobytes()).hexdigest()
    return dict(start=int(first.sum()), middle=int(middle.sum()), end=int(last.sum()),
                left=a, right=b, leftCenter=center, titleWidth=r - l + 1, maskSha256=pixels)


def _inspect_ornament(ui, original):
    # 从左侧星芯反算工作区坐标。32×32 的画稿缩到 0.68 倍并旋转 45° 后，空角仍在外接矩形内。
    view = ui.ctx.viewport
    cx, cy = original["leftCenter"]
    cx += view["width"] // 2 - _HALF_WIDTH
    cy += view["height"] // 4 - _TOP
    for offset, wanted in ((-11, "guides"), (0, "component_open")):
        canvas = _title_control(ui, "canvas")
        x = canvas["x"] + round((cx + offset) * canvas["width"] / view["width"])
        y = canvas["y"] + round((cy + offset) * canvas["height"] / view["height"])
        _press(ui, x, y, 1)
        _title_control(ui, wanted)
    _picture(ui, "selected", "component_library", "linked")


def _chinese(ctx):
    game = Game(ctx)
    if game.config().get("language") != "zh_cn":
        game.step("language")
        game.call_after("language select zh_cn", lambda: game.config().get("language") == "zh_cn", "切换模组语言")
    return game


def _playback(ui, game, prefix, area, outside, inside):
    _click(ui, "apply")
    ui.screen("AreasHintConfigScreen")
    ui.leave()
    game.place(outside, 16.5)
    game.wait(lambda: game.state().get("area") is None, "离开示例域名")
    game.place(inside, 16.5)
    game.wait(lambda: game.state().get("area") == area, "重新进入示例域名")
    game.call("hud", action="clear-chat")
    game.ticks(43)
    frame = _capture(ui.ctx, prefix)
    ui.ctx.record_player_state(prefix + ".hud", frame + ".png")
    ui.evidence["hud"] = _measure(ui.ctx, frame)


def title_advanced(ctx):
    game = _chinese(ctx)
    with session(ctx) as ui:
        assert not game.config().get("titleProject")
        game.place(466.5, 16.5)
        game.add(rectangle("QaStar", 470, 12, 8, surfacename="云帆星港湾", color="#55FFFF"))
        game.place(472.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaStar", "命中动态标题测试域名")
        _open_title_editor(ui)
        _enter(ui, "main", "2")
        _click(ui, "tab_create")
        _gradient(ui)
        _keyframes(ui)
        _emblem(ui)
        _components(ui)
        _click(ui, "expand")
        preview = _picture(ui, "preview", "collapse")
        ui.evidence["sample"] = _measure(ctx, preview)
        _click(ui, "collapse")
        doc = _export(ui, "星港")
        _check_document(doc)
        assert not game.config().get("titleProject")
        _playback(ui, game, "advanced", "QaStar", 466.5, 472.5)
        assert game.config()["titleProject"] == doc["project"]
        assert ui.evidence["sample"] == ui.evidence["hud"], "标题或星芯像素与创作预览不同"
        ui.evidence["checks"].extend(["三色标题与跨行框选四个点，等比拉伸并批量缓动",
                                      "同层三条矢量路径、挖空、色标填充与两级源组件",
                                      "保存、导出、应用和真实域名跳字的标题及两侧饰物像素"])


def title_advanced_import(ctx):
    """直接在独立目录接收仓库示例，修改一次源组件并在父时间轴撤销和重做。"""
    incoming = copyfile(ROOT / "docs/area-title-advanced/星港.areahints", ctx.channel / "title-sample.areahints")
    with ZipFile(incoming) as archive:
        expected = json.loads(archive.read("project.json"))
    _check_document(expected)
    game = _chinese(ctx)
    with session(ctx) as ui:
        assert not _library(game.folder) and not game.config().get("titleProject")
        game.place(486.5, 16.5)
        game.add(rectangle("QaStarReceiver", 490, 12, 8, surfacename="青石渡", color="#44CCFF"))
        game.place(493.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaStarReceiver", "命中导入端的新域名")
        _open_title_editor(ui)
        assert ui.call("drop-title-project")
        assert not (game.folder / "title-gradients.json").exists(), "接收方不应导入发送方的私人渐变库"
        _click(ui, "tab_create")

        def sample(label):
            _enter(ui, "seek", "40")
            _click(ui, "expand")
            _title_control(ui, "collapse")
            view = ui.snapshot()
            ui.validate(view)
            file = ui.capture(label, view)
            if label in ("original", "edited"):
                ctx.record_player_state("linked." + label, file)
            pixels = _measure(ctx, file)
            _click(ui, "collapse")
            ui.evidence[label] = pixels
            return pixels

        before = sample("original")
        _inspect_ornament(ui, before)
        _click(ui, "component_library", "edit_component")
        _enter(ui, "prop_scale", "0.90")
        _click(ui, "component_done")
        after = sample("edited")
        assert all(after[k] == before[k] for k in ("start", "middle", "end", "titleWidth"))
        assert all(after[k] > before[k] for k in ("left", "right")), "修改嵌套组件没有同时放大两侧星芯"
        _click(ui, "undo")
        assert sample("undone") == before
        _click(ui, "redo")
        assert sample("redone") == after
        assert not _library(game.folder) and not game.config().get("titleProject")
        expected["name"] = "潮汐"
        expected["project"]["components"][1][0]["scale"] = .9
        assert _export(ui, "潮汐") == expected, "重编时除名称和第二层组件的缩放外还有字段改变"
        ui.evidence["importedSha256"] = sha256(incoming.read_bytes()).hexdigest()
        _playback(ui, game, "linked", "QaStarReceiver", 486.5, 493.5)
        assert game.config()["titleProject"] == expected["project"]
        assert ui.evidence["hud"] == after, "标题或星芯像素与重编后的预览不同"
        ui.evidence["checks"].extend(["全新实例导入星港并显示本机域名", "空角打开视图，星芯打开组件属性",
                                      "源组件联动，父时间轴撤销、重做",
                                      "重导出仅改名称及一处缩放，实播与编辑后预览的笔画和星芯位置一致"])
