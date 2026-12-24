"""由游戏窗口绘制和导出，接收端只取得 .areahints 及自己世界里的域名。"""
from base64 import b64decode
from hashlib import sha256
import json
import os
from pathlib import Path
from shutil import copyfile
from zipfile import ZipFile

from gameplay_checks import rectangle
from gui_cases import _open_title_editor, _title_control, session
from hud_cases import _capture, _set_option
from player_text import _match
from suite import NotRun
from title_share_cases import _click, _enter, _library, _name


def _art_handoff(ctx):
    return ctx.game_dir.parents[1] / ("title-art-" + ctx.requested_display.key + ".areahints")


def _argb(ctx, x, y, width, height, **source):
    import numpy as np
    data = ctx.call("hud", action="text-argb", x=x, y=y, width=width, height=height, **source)
    return np.frombuffer(b64decode(data, validate=True), np.uint8).reshape(height, width, 4)


def _flower(ink, mask):
    """用未合成的笔迹和灰阶蒙版独立计算成品，检查被隐藏的笔迹仍可恢复。"""
    import numpy as np
    assert ink.shape == mask.shape == (32, 32, 4)
    for layer in (ink, mask):
        assert np.array_equal(layer, layer[::-1]) and np.array_equal(layer, layer[:, ::-1]), "横纵对称被破坏"
    painted = ink[:, :, 0] == 255
    visible = painted & (mask[:, :, 3] == 255) & (mask[:, :, 0] == 255)
    assert 32 < visible.sum() < painted.sum() < 1024, "蒙版没有隐藏笔迹，或改写了原始像素"
    assert (ink[painted, 1:] == (255, 206, 87)).all(), "花饰用色不符"
    return visible


def _gold(frame):
    r, g, b = frame[:, :, 1:].transpose(2, 0, 1)
    return (r >= 175) & (g >= 95) & (b <= 125) & (r > g) & (g > b)


def _ink(frame, rgb):
    import numpy as np
    return (np.abs(frame[:, :, 1:].astype(int) - rgb) <= 8).all(axis=2)


def _check_letters(frame, count):
    """只在金箔色域里分隔字形，检查 H 两竖一横和中间留白，拒绝整块金色贴图。"""
    import numpy as np
    gold = _gold(frame)
    assert not _ink(frame, (255, 85, 255)).any(), "未配置副字幕的域名出现了粉色副行"
    colors = np.unique(frame[gold, 1:], axis=0)
    assert len(colors) > 1, "没有画出金箔或整行只有单色"
    rows, columns = np.nonzero(gold)
    edges = np.flatnonzero(np.diff(np.r_[False, gold.any(axis=0), False]))
    assert len(edges) == 2 * count, f"需要 {count} 个独立字形，实际列分界 {edges}"
    y0, y1 = int(rows.min()), int(rows.max()) + 1
    for left, right in edges.reshape(-1, 2):
        letter = gold[y0:y1, left:right]
        assert letter[:, 0].all() and letter[:, -1].all(), "H 缺少竖画"
        assert letter.all(axis=1).any(), "H 缺少横画"
        assert not letter[0, letter.shape[1] // 2] and not letter[-1, letter.shape[1] // 2], "H 内侧没有留白"
    return dict(bounds=[int(columns.min()), y0, int(columns.max()) + 1, y1], mask=sha256(gold.tobytes()).hexdigest(),
                glyphs=count, colors=len(colors), pixels=len(rows), texture=sha256(frame[gold].tobytes()).hexdigest())


def _compare_native(frame, native):
    """同一域名应用前后的真实 HUD 对照，分别匹配“北门”和“江船候渡”的笔画。"""
    import numpy as np
    actual = _gold(frame)
    title = _match(_ink(native, (85, 255, 255)), actual, 2)[0]
    sub = _match(_ink(native, (255, 85, 255)), _ink(frame, (255, 85, 255)), 2)[0]
    colors = len(np.unique(frame[actual, 1:], axis=0))
    assert title >= .88 and sub >= .88 and colors > 1, f"本机中文字形与剪贴后的笔画不符 {title=:.3f} {sub=:.3f}"
    return dict(titleScore=round(title, 4), subtitleScore=round(sub, 4), colors=colors, pixels=int(actual.sum()))


def _sample(ctx, frame, count, flower, reference=None):
    """截图原点在左上角。标题位于四分之一屏高，图片层 Y 为 32，X 关键帧为 3。"""
    import numpy as np
    view = ctx.viewport
    scale = round(view["guiScale"])
    center, top = view["width"] // 2 * scale, view["height"] // 4 * scale
    x, y = center - 54 * scale, top - 4 * scale
    actual = _argb(ctx, x, y, 108 * scale, 36 * scale, frame=frame)
    if reference:
        native = _argb(ctx, x, y, 108 * scale, 36 * scale, frame=reference)
        letters = _compare_native(actual, native)
    else:
        letters = _check_letters(actual, count)
        letters["bounds"] = [int(a + b) for a, b in zip(letters["bounds"], [x, y, x, y])]
    pixels = _argb(ctx, center - 13 * scale, top + 32 * scale, 32 * scale, 32 * scale, frame=frame)
    observed = (np.abs(pixels[:, :, 1:].astype(int) - (255, 206, 87)) <= 2).all(axis=2)
    expected = flower.repeat(scale, axis=0).repeat(scale, axis=1)
    score = _match(expected, observed, 1)[0]
    assert score >= .95, f"实播花饰与原稿笔迹叠加蒙版后的交并比只有 {score:.3f}"
    return dict(frame=frame, title=letters, flowerScore=round(score, 4))


def _art_archive(ui, path):
    """除当前图层还要核对历史版本中的全部引用，私有截图不可作为未引用的附件导出。"""
    with ZipFile(path) as archive:
        raw = archive.read("project.json")
        document = json.loads(raw)
        manifest = json.loads(archive.read("manifest.json"))
        assert manifest["projectSha256"] == sha256(raw).hexdigest()
        assert not document["images"] and b"QaShot" not in raw and b"PrivateSubtitle" not in raw
        project = document["project"]
        assert project["version"] == 6 and len(project["artworks"]) == 2
        layers = project["styles"][0]["layers"]
        assert [layer["source"] for layer in layers] == ["CURRENT", "SUBTITLE", "IMAGE"]
        main, _, image = layers
        assert main["textureSpeed"] and main["art"] != image["art"] and not main["text"]
        keys = image["clips"][0]["animation"]["X"]
        assert [(k["ms"], k["value"]) for k in keys] == [(1200, 3)]
        art = project["artworks"][image["art"]]
        assert art["width"] == art["height"] == 32 and art["history"]
        resources = manifest["resources"]
        planes = [p for a in project["artworks"] for version in [a, *a.get("history", [])] for p in version["layers"]]
        refs = {p[k] for p in planes for k in ("source", "ink", "mask") if p[k]}
        assert refs == set(resources) and "title-sample.png" not in refs
        assert sorted(archive.namelist()) == sorted({"manifest.json", "project.json", *resources.values()})
        for entry in resources.values():
            digest = sha256(archive.read(entry)).hexdigest()
            assert entry == "media/" + digest + ".png" and digest != ui.evidence.get("privateSha256")
        pixels = []
        for key in ("ink", "mask"):
            png = archive.read(resources[art["layers"][0][key]])
            (ui.ctx.channel / "title-plane.png").write_bytes(png)
            pixels.append(_argb(ui.ctx, 0, 0, 32, 32))
    return document, _flower(*pixels)


def _save(ui, name, state):
    _click(ui, "projects")
    _name(ui, "project_save_as", name)
    _click(ui, "project_export")
    _title_control(ui, "project_confirm")
    review = ui.capture("review", ui.snapshot())
    _click(ui, "project_confirm")
    path = ui.game.folder / "title-exports" / (name + ".areahints")
    ui.ctx.wait(path.is_file, "导出 " + path.name)
    document, flower = _art_archive(ui, path)
    assert document == _library(ui.game.folder)[name]
    ui.ctx.record_player_state(state, review)
    ui.evidence.update(exported=str(path), archiveSha256=sha256(path.read_bytes()).hexdigest(),
                       visiblePixels=int(flower.sum()))
    return path, document, flower


def _arrive(game, x, name):
    game.place(x + 3.5, 16.5)
    game.wait(lambda: game.state().get("area") == name, "实际进入 " + name)
    game.call("look", yaw=0.0, pitch=85.0)
    game.call("hud", action="clear-chat")
    game.ticks(16)


def _drag(ui, canvas, a, b, size):
    def point(x, y):
        return (canvas["x"] + x * canvas["width"] / size, canvas["y"] + y * canvas["height"] / size)
    sx, sy = point(*a)
    ex, ey = point(*b)
    assert ui.call("drag-title-head", start=sx, y=sy, end=ex, endY=ey)


def _timeline(ui):
    _title_control(ui, "seek")
    view = ui.snapshot()
    assert view["positionMs"] == 1200 and not view["playing"], "返回时间轴丢失了第 24 刻的暂停位置"
    return view


def _segment(ui, private):
    import numpy as np
    ctx = ui.ctx
    _click(ui, "tab_paint", "art_screenshot")
    copyfile(private, ctx.channel / "title-sample.png")
    ui.evidence["privateSha256"] = sha256(private.read_bytes()).hexdigest()
    assert ui.call("drop-title-image")
    canvas = _title_control(ui, "shot_canvas")
    view = ui.snapshot()
    ui.validate(view)
    # 候选项可能还包括原版提示窗，用玩家可见的估色样本检查青、粉两行是否被独立提取。
    swatch = _title_control(ui, "shot_row_0")["x"] + 4
    split = _title_control(ui, "shot_split_x")
    row = _title_control(ui, "shot_current")["y"] - split["y"]
    y = split["y"] - 2 * row + row // 2
    scale = round(view["guiScale"])
    samples = ui.evidence["candidateColors"] = []
    original = _argb(ctx, (view["width"] // 2 - 60) * scale, view["height"] // 4 * scale,
                     120 * scale, 38 * scale, frame=private.name)[:, :, 1:]
    found = {}
    for i in range(6):
        shot = ui.capture("auto-" + str(i), ui.snapshot())
        rgb = _argb(ctx, swatch * scale, y * scale, 1, 1, frame=shot)[0, 0, 1:]
        samples.append(bytes(rgb).hex())
        # 游戏着色后的实际颜色与配置值有取整差异。要求候选色真实存在于输入截图的多处笔画中。
        for color in ((85, 255, 255), (255, 85, 255)):
            if np.max(np.abs(rgb.astype(int) - color)) <= 8 and (original == rgb).all(axis=2).sum() >= 12:
                found[color] = shot
        if len(found) == 2:
            break
        _click(ui, "shot_next")
    assert len(found) == 2, f"未独立识别青色主行和粉色副行 {samples}"
    ctx.record_player_state("art.segmented", found[(85, 255, 255)])
    # 只框选主行，关闭原图对照，拆分、合并后再绑定到实际命中的域名。
    _drag(ui, canvas, (.33, .24), (.67, .25 + 14 / view["height"]), 1)
    _click(ui, "shot_original", "shot_row_0", "shot_split_x", "shot_merge", "shot_current")
    rebound = ui.capture("current", ui.snapshot())
    _click(ui, "shot_apply")
    _timeline(ui)
    assert not list((ui.game.folder / "title-media").glob("*.png")), "重绑文字时原始截图进入素材库"
    ctx.record_player_state("art.rebound", rebound)
    ui.evidence["checks"].append("本次双行 HUD 截图自动分层、重新框选主行、拆分合并并改绑为当前域名，未将截图入库")


def _paint(ui):
    _click(ui, "tab_paint", "art_gold", "art_clip")
    _timeline(ui)
    _click(ui, "tab_paint", "art_new", "paint_symmetry_x", "paint_symmetry_y")
    canvas = _title_control(ui, "paint_canvas")
    ui.validate(ui.snapshot())
    # 只绘左上象限，客户端将花瓣、花蕊和叶脉映射到其余三个象限。
    petal = [(15, 15), (9, 14), (4, 10), (3, 3), (10, 4), (14, 9), (15, 15), (7, 7)]
    for (x, y), (u, v) in zip(petal, petal[1:]):
        _drag(ui, canvas, (x + .5, y + .5), (u + .5, v + .5), 32)
    _click(ui, "paint_undo", "paint_redo")
    symmetry = ui.capture("petals", ui.snapshot())
    _click(ui, "art_insert")
    _timeline(ui)
    _click(ui, "tab_paint", "art_edit", "paint_symmetry_x", "paint_symmetry_y", "paint_mask")
    _drag(ui, _title_control(ui, "paint_canvas"), (9.5, 9.5), (11.5, 11.5), 32)
    mask = ui.capture("mask", ui.snapshot())
    _click(ui, "art_save")
    _timeline(ui)
    _click(ui, "key_x")
    _enter(ui, "key_value", "3")
    timeline = ui.capture("timeline", _timeline(ui))
    return symmetry, mask, timeline


def title_art_export(ctx):
    with session(ctx) as ui:
        game = ui.game
        original = game.config()
        assert not original.get("titleProject") and not _library(game.folder)
        game.place(348.5, 16.5)
        game.add(rectangle("QaShot", 352, 12, 8, color="#55FFFF", subtitle="PrivateSubtitle", subtitlecolor="#FF55FF"))
        _arrive(game, 352, "QaShot")
        private = ctx.channel / "evidence" / (_capture(ctx, "source") + ".png")
        _open_title_editor(ui)
        _enter(ui, "main", "2")
        _enter(ui, "sub", "1")
        _click(ui, "tab_create")
        _enter(ui, "seek", "24")
        _segment(ui, private)
        shots = _paint(ui)
        path, _, _ = _save(ui, "金叶", "art.export")
        for state, shot in zip(("art.symmetry", "art.mask", "art.timeline"), shots, strict=True):
            ctx.record_player_state(state, shot)
        assert game.config() == original, "发送方未应用的草稿改变了 HUD"
        copyfile(path, _art_handoff(ctx))
        ui.evidence["checks"].append("绘制对称花瓣、蒙版隐藏局部，返回原播放头为图片层设置关键帧，核对所有 PNG 和历史")


def _edit_import(ui, original):
    _click(ui, "tab_create")
    _enter(ui, "seek", "24")
    # 让时间轴仍选中主行，从图层页直接选择图片并进入绘画，防止误打开文字的金箔原稿。
    _click(ui, "tab_layers", "layer+", "layer+")
    _title_control(ui, "image_edit")
    layers = ui.capture("layers", ui.snapshot())
    _click(ui, "image_edit")
    canvas = _title_control(ui, "paint_canvas")
    assert canvas["width"] == canvas["height"], "打开的不是所选 32×32 图片层"
    ui.ctx.record_player_state("art.layers", layers)
    scale = round(ui.ctx.viewport["guiScale"])
    x, y = [int((canvas[k] + 10.5 * canvas[d] / 32) * scale) for k, d in (("x", "width"), ("y", "height"))]
    colors = ui.evidence["historyPixel"] = []
    # 第 10 行、第 10 列在发送端的最后一笔蒙版之下。撤销后必须重新露出金色笔迹。
    for label, action in (("before", None), ("history", "paint_undo"), ("redo", "paint_redo")):
        if action:
            _click(ui, action)
        shot = ui.capture(label, ui.snapshot())
        colors.append(bytes(_argb(ui.ctx, x, y, 1, 1, frame=shot)[0, 0, 1:]).hex())
        if label == "history":
            history = shot
    assert colors[0] == colors[2] != colors[1] == "ffce57", f"跨客户端撤销或重做没有恢复原像素 {colors}"
    _click(ui, "paint_symmetry_x", "paint_symmetry_y")
    _drag(ui, canvas, (1.5, 15.5), (5.5, 15.5), 32)
    _click(ui, "paint_mask")
    _drag(ui, canvas, (12.5, 12.5), (13.5, 13.5), 32)
    edited = ui.capture("repainted", ui.snapshot())
    _click(ui, "art_save")
    _timeline(ui)
    _, doc, flower = _save(ui, "金叶改", "art.reexport")
    first, second = original["project"], doc["project"]
    assert first["styles"] == second["styles"], "重绘不应改动文字绑定、图层位置或关键帧"
    old, new = [p["artworks"][p["styles"][0]["layers"][2]["art"]]["layers"][0] for p in (first, second)]
    assert old["ink"] != new["ink"] and old["mask"] != new["mask"]
    ui.ctx.record_player_state("art.history", history)
    ui.ctx.record_player_state("art.reedited", edited)
    ui.evidence["checks"].append("空工程和素材目录导入，撤销发送端最后一次蒙版修改、重做、补画和修改蒙版，另存并再次导出")
    return doc, flower


def _preview(ui, flower):
    _click(ui, "project_back", "expand")
    track = _title_control(ui, "track")
    frame = ui.capture("short", ui.snapshot())
    preview = _sample(ui.ctx, frame, 1, flower)
    end = track["x"] + round((track["width"] - 1) * 39 / 76)
    assert ui.call("drag-title-head", start=track["x"], end=end, y=track["clickY"])
    moved = _sample(ui.ctx, ui.capture("moved", ui.snapshot()), 1, flower)
    assert preview["title"]["mask"] == moved["title"]["mask"], "金箔移动改变了字形轮廓或位置"
    assert preview["title"]["texture"] != moved["title"]["texture"], "纹理没有随播放头运动"
    ui.evidence.update(preview=preview, moved=moved)
    ui.ctx.record_player_state("art.preview", frame)
    _click(ui, "collapse")
    return preview


def title_art_import(ctx):
    source = _art_handoff(ctx)
    if not source.is_file():
        source = Path(os.environ.get("AREA_HINT_TEST_ART_PACKAGE", ""))
    if not source.is_file():
        raise NotRun("请同跑 gui.title-art-export 或用 AREA_HINT_TEST_ART_PACKAGE 指定其导出的包")
    incoming = copyfile(source, ctx.channel / "title-sample.areahints")
    with session(ctx) as ui:
        game = ui.game
        original = game.config()
        assert not original.get("titleProject") and not _library(game.folder)
        for folder in ("title-media", "title-fonts"):
            assert not list((game.folder / folder).glob("*")), "接收端素材目录非空"
        # 导入前以原设置支持的倍率绘制参照行，此时工程库、字体库和素材库仍为空。
        _set_option(game, "titlesize", "titleSize", "medium_large")
        _set_option(game, "replacesubtitlesize", "subtitlesize", "small")
        game.close()
        original = game.config()
        places = [("short", 352, "H"), ("long", 364, "HHHHHHH"), ("chinese", 376, "北门")]
        game.place(348.5, 16.5)
        for label, x, name in places:
            subtitle = dict(subtitle="江船候渡", subtitlecolor="#FF55FF") if label == "chinese" else {}
            game.add(rectangle("QaArt" + label, x, 12, 8, surfacename=name, color="#55FFFF", **subtitle))
        _arrive(game, 376, "QaArtchinese")
        reference = ui.evidence["nativeChinese"] = _capture(ctx, "native-chinese")
        _arrive(game, 352, "QaArtshort")
        _open_title_editor(ui)
        assert ui.call("drop-title-project")
        _title_control(ui, "tab_create")
        doc, before = _art_archive(ui, incoming)
        ui.evidence.update(importedSha256=sha256(incoming.read_bytes()).hexdigest(), importedPixels=int(before.sum()))
        exported, flower = _edit_import(ui, doc)
        assert (before & ~flower).any() and (flower & ~before).any(), "接收端补画或蒙版未生效"
        assert game.config() == original
        preview = _preview(ui, flower)
        _click(ui, "apply")
        ui.screen("AreasHintConfigScreen")
        ui.leave()
        assert game.config()["titleProject"] == exported["project"]
        game.place(348.5, 16.5)
        game.wait(lambda: game.state().get("area") is None, "离开接收端短域名")
        for label, x, name in places:
            _arrive(game, x, "QaArt" + label)
            frame = _capture(ctx, "foil-" + label)
            actual = _sample(ctx, frame, len(name), flower, reference if label == "chinese" else None)
            ui.evidence.setdefault("hud", {})[label] = actual
            if label == "short":
                assert actual["title"]["mask"] == preview["title"]["mask"], "实际 HUD 与预览的字形或位置不同"
            ctx.record_player_state("art.hud-" + label, frame + ".png")
        ui.evidence["checks"].append("全屏预览纹理独立运动，实际 HUD 按接收端短名和七字长名剪贴，花饰逐像素对照原稿")
        ui.evidence["checks"].append("同一中文域名应用前后实播，金箔标题和当前副字幕均与本机原始字形对照")
