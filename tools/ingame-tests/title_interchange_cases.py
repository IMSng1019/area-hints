"""以晨岬工程核对独立不透明度、批量改时、SVG 文件交换与真实 HUD。"""
from hashlib import sha256
import json
from shutil import copyfile
from xml.etree import ElementTree
from zipfile import ZipFile

from gameplay_checks import rectangle
from gui_cases import _open_title_editor, _title_control, session
from hud_cases import _capture
from targets import ROOT
from title_advanced_cases import _chinese, _page, _picture
from title_art_cases import _argb
from title_share_cases import _click, _enter, _library
from title_tool_cases import _export


EXAMPLES = ROOT / "docs/area-title-interchange"


def _shot(ui, label, control):
    return _picture(ui, label, control, "interchange")


def _title(ui):
    _page(ui, "content")
    _enter(ui, "color", "#76E8D4")
    _page(ui, "relative")
    _enter(ui, "max_width", "272")
    _page(ui, "appearance")
    _enter(ui, "padding", "17")
    _enter(ui, "gradient", "#FCA75D")
    _click(ui, "gradient_editor", "ramp_add")
    _enter(ui, "ramp_hex", "#FFF4C9")
    _click(ui, "ramp_curve", "ramp_opacity")
    _enter(ui, "ramp_alpha", "65")
    _enter(ui, "ramp_midpoint", "35")
    _click(ui, "ramp_prev")
    _enter(ui, "ramp_alpha", "65")
    _click(ui, "ramp_add")
    _enter(ui, "ramp_alpha", "100")
    _click(ui, "ramp_curve")
    _shot(ui, "opacity", "ramp_alpha_graph")
    _click(ui, "ramp_ok")
    _page(ui, "transform")
    _enter(ui, "prop_y", "8")
    _animate(ui, "y", "8", "0")


def _animate(ui, prop, start, end):
    _enter(ui, "seek", "10")
    _click(ui, "key_" + prop)
    _enter(ui, "key_value", start)
    _enter(ui, "seek", "30")
    _click(ui, "key_add")
    _enter(ui, "key_value", end)


def _drawing(ui, *, receiving):
    filename = "晨岬-导出.svg" if receiving else "晨岬.svg"
    source = copyfile(EXAMPLES / filename, ui.ctx.channel / "title-sample.svg")
    assert ui.call("drop-title-svg")
    _title_control(ui, "paint_path_x+")
    if not receiving:
        _click(ui, "paint_path_x+", "paint_undo")
    _shot(ui, "reimport" if receiving else "vector", "paint_paths")
    _click(ui, "art_svg")
    name = "再导出" if receiving else "晨岬-导出"
    _enter(ui, "svg_name", name)
    _click(ui, "svg_export")
    _title_control(ui, "svg_copy")
    if not receiving:
        _shot(ui, "export", "svg_done")
    target = ui.game.folder / "title-exports" / (name + ".svg")
    ui.ctx.wait(target.is_file, "导出当前帧的矢量原稿")
    data = target.read_bytes()
    root = ElementTree.fromstring(data)
    assert root.get("viewBox") == "0 0 72 40"
    assert len(root.findall(".//{*}path")) == 13 and root.find(".//{*}mask") is not None
    assert root.find(".//{*}linearGradient") is not None
    assert all(k not in data for k in (b"<script", b"<image", b"file:", b"title-sample", b"QaDawn"))
    if receiving:
        assert data == source.read_bytes(), "原生 SVG 往返改变了几何或样式数据"
    ui.evidence["vectorFile"] = str(target)
    ui.evidence["vectorSha256"] = sha256(data).hexdigest()
    _click(ui, "svg_done", "art_cancel" if receiving else "art_insert")


def _batch(ui):
    _page(ui, "relative")
    _click(ui, "anchor", "anchor")
    _title_control(ui, "relative_layer")
    _enter(ui, "pivot_y", "0")
    _page(ui, "transform")
    _enter(ui, "prop_y", "-5")
    _enter(ui, "prop_scale", "0.8")
    _animate(ui, "scale", "0.55", "1")
    _click(ui, "view_batch")
    first = _title_control(ui, "batch_lane_V2_0_SCALE")
    second = _title_control(ui, "batch_lane_V0_0_Y")
    assert ui.call("drag-title-head", start=first["x"] + first["width"] * .05,
                   end=first["x"] + first["width"] * .52, y=first["clickY"], endY=second["clickY"])
    _enter(ui, "batch_span", "24")
    assert ui.call("title-key", key="F9")
    _shot(ui, "batch", "batch_time")


def _check(doc, shift):
    project = doc["project"]
    assert project["version"] == 17
    assert len(project["artworks"]) == 1 and not doc["images"]
    art = project["artworks"][0]
    assert (art["width"], art["height"]) == (72, 40)
    # 两颗星和两个圆点、五条景物路径加圆形蒙版、三条前景线。
    count = [len(layer["paths"]) for layer in art["layers"]]
    assert count == [4, 6, 3], count
    assert art["layers"][1]["paths"][-1]["mode"] == "MASK"
    assert any("axis" in path for path in art["layers"][1]["paths"])
    main, sub, emblem = project["styles"][0]["layers"]
    assert (main["source"], sub["source"], emblem["source"]) == ("TITLE", "SUBTITLE", "IMAGE")
    assert emblem["format"]["relative"] == 0 and emblem["format"]["pivotY"] == 0
    assert emblem["scale"] == .8 and emblem["y"] == -5
    gradient = main["format"]["ramp"]
    assert gradient["opacity"] == dict(start=65, end=65, curve="SMOOTH", midpoint=35, stops=[dict(at=5000, value=100)])
    assert gradient["stops"] == [dict(at=5000, color="#FFF4C9")]
    for layer, channel, values in ((main, "Y", (8, 0)), (emblem, "SCALE", (.55, 1))):
        keys = layer["clips"][0]["animation"][channel]
        assert [(k["ms"], k["curve"], k["value"]) for k in keys] == [
            (500 + shift, "EASE", values[0]), (1700 + shift, "EASE", values[1])]
    assert all(s not in str(doc) for s in ("QaDawn", "日照云帆港", "青岚渡口观景台", "title-sample", "<svg"))


def _measure(ctx, filename):
    view = ctx.viewport
    scale = round(view["guiScale"])
    x, y = (view["width"] // 2 - 86) * scale, (view["height"] // 4 - 34) * scale
    raw = _argb(ctx, x, y, 172 * scale, 70 * scale, frame=filename.removesuffix(".png"))
    return _measure_rgb(raw[:, :, 1:].astype(int), scale)


def _measure_rgb(rgb, scale):
    import numpy as np
    # 标题中央是完全不透明的浅金色，左右文字与背景混色。只比对中心字与图标的不透明部分。
    gold = (rgb == (255, 211, 106)).all(axis=2)
    teal = (rgb == (83, 243, 215)).all(axis=2)
    # 1.20.4 游戏字体的实测浅金色为 (252, 241, 199)，与色标每通道相差至多 3。
    center = (np.abs(rgb - (255, 244, 201)) <= 3).all(axis=2)
    gold[40 * scale:] = teal[40 * scale:] = False
    center[:40 * scale] = False
    result = dict(sun=int(gold.sum()), sea=int(teal.sum()), glyph=int(center.sum()),
                  mask=sha256(np.packbits([gold, teal, center]).tobytes()).hexdigest())
    assert min(result[k] for k in ("sun", "sea", "glyph")) > 4 * scale * scale, result
    return result


def _begin(ui, area, title, x):
    game = ui.game
    assert not game.config().get("titleProject") and not _library(game.folder)
    game.place(x - 4.5, 16.5)
    game.add(rectangle(area, x, 12, 8, surfacename=title, color="#FFFFFF"))
    game.place(x + 3.5, 16.5)
    game.wait(lambda: game.state().get("area") == area, "进入晨岬标题测试域名")
    _open_title_editor(ui)


def _finish(ui, area, x, doc, preview, label):
    game, ctx = ui.game, ui.ctx
    assert not game.config().get("titleProject")
    _click(ui, "apply")
    ui.screen("AreasHintConfigScreen")
    ui.leave()
    assert game.config()["titleProject"] == doc["project"]
    game.place(x - 4.5, 16.5)
    game.wait(lambda: game.state().get("area") is None, "离开晨岬测试域名")
    game.place(x + 3.5, 16.5)
    game.wait(lambda: game.state().get("area") == area, "重新进入晨岬测试域名")
    game.call("hud", action="clear-chat")
    game.ticks(46)
    frame = _capture(ctx, label)
    ctx.record_player_state("interchange." + label, frame + ".png")
    ui.evidence["previewPixels"] = preview
    ui.evidence["hudPixels"] = _measure(ctx, frame)
    assert preview == ui.evidence["hudPixels"], "标题或 SVG 图案与预览位置不同"
    ui.evidence["checks"].extend(["静态 SVG 导入、节点和裁剪蒙版", "独立透明度与颜色中点",
                                  "跨片段联合调整、保存和重新进入域名后的实际像素"])


def title_interchange(ctx):
    _chinese(ctx)
    with session(ctx) as ui:
        _begin(ui, "QaDawn", "日照云帆港", 510)
        _enter(ui, "main", "2")
        _click(ui, "tab_create")
        _title(ui)
        _drawing(ui, receiving=False)
        _batch(ui)
        _enter(ui, "seek", "45")
        _click(ui, "expand")
        preview = _measure(ctx, _shot(ui, "preview", "collapse"))
        _click(ui, "collapse")
        doc = _export(ui, "晨岬")
        _check(doc, 0)
        _finish(ui, "QaDawn", 510, doc, preview, "hud")


def title_interchange_import(ctx):
    _chinese(ctx)
    with session(ctx) as ui:
        _begin(ui, "QaDawnReceiver", "青岚渡口观景台", 530)
        _drawing(ui, receiving=True)
        incoming = copyfile(EXAMPLES / "晨岬.areahints", ctx.channel / "title-sample.areahints")
        assert ui.call("drop-title-project")
        _click(ui, "tab_create", "view_batch", "batch_selection")
        _enter(ui, "batch_time", "14")
        _click(ui, "undo", "redo")
        _shot(ui, "retime", "batch_span")
        _enter(ui, "seek", "45")
        _click(ui, "expand")
        preview = _measure(ctx, _shot(ui, "open", "collapse"))
        _click(ui, "collapse")
        doc = _export(ui, "新岬")
        _check(doc, 200)
        with ZipFile(incoming) as archive:
            expected = json.loads(archive.read("project.json"))
        expected["name"] = "新岬"
        for layer in expected["project"]["styles"][0]["layers"]:
            animation = layer["clips"][0]["animation"]
            for channel in ("Y", "SCALE"):
                for k in animation.get(channel, []):
                    k["ms"] += 200
        assert doc == expected, "重编仅应更改四个点的时间和工程名"
        ui.evidence["importedSha256"] = sha256(incoming.read_bytes()).hexdigest()
        _finish(ui, "QaDawnReceiver", 530, doc, preview, "playback")
