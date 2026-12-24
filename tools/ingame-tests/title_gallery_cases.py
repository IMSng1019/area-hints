"""两端只交接十二份编辑器导出的 .areahints，域名、字形和截图均来自各自独立的游戏实例。"""
from copy import deepcopy
from hashlib import sha256
import json
import math
import os
from pathlib import Path
from shutil import copyfile
import time
from zipfile import ZipFile

from gameplay_checks import rectangle
from gui_cases import _open_title_editor, _title_control, session
from hud_cases import _capture, _set_option
from integrations import exclusions
from player_text import _match, _unpack
from suite import NotRun, Scenario
from targets import ROOT
from title_share_cases import _click, _library


FAMILIES = ("upper", "pin", "crest", "line", "block", "band", "discover", "corner", "side", "foot", "hud", "chapter")
BACKENDS = {"OpenGL": "GLRender", "CPU": "CPURender", "Vulkan": "VulkanRender"}
VARIANTS = ("H", "South Pier and the Old Lighthouse", "川港 · Côte · 나루 · Север · 港町",
            "云栖古城北门向东穿过白石桥抵达临江湖畔观景长廊", "Cafe\u0301 · Ångström", "观潮台东岸候船处")


def _handoff(ctx):
    return ctx.game_dir.parents[1] / ("title-gallery-" + ctx.requested_display.key)


def _canonical(doc, resources):
    # 相同 PNG 可以被客户端去重为另一个文件名。只替换资源引用，保留同名的工程名和固定文字。
    result = deepcopy(doc)
    for art in result["project"].get("artworks", []):
        for version in [art, *art.get("history", [])]:
            for layer in version["layers"]:
                for key in ("source", "ink", "mask"):
                    if layer.get(key):
                        layer[key] = resources[layer[key]]
    return result


def _archive(path):
    # 只解析编辑器已校验并接受的包，绝不把成员文件名用作解压路径。
    with ZipFile(path) as archive:
        index = json.loads(archive.read("manifest.json"))
        raw = archive.read("project.json")
        assert index["version"] == 1 and index["projectSha256"] == sha256(raw).hexdigest()
        assert b"QaGallery" not in raw and b"localhost_IngameTest" not in raw, "分享包携带了测试世界信息"
        files = index["resources"]
        assert sorted(archive.namelist()) == sorted({"manifest.json", "project.json", *files.values()})
        for key, entry in files.items():
            assert key.endswith(".png") and entry == "media/" + sha256(archive.read(entry)).hexdigest() + ".png"
    doc = json.loads(raw)
    assert not doc["legacy"] and not doc["images"] and doc["font"] == "minecraft"
    layers = doc["project"]["styles"][0]["layers"]
    assert any(layer["source"] == "CURRENT" and not layer["real"] and not layer.get("color") for layer in layers)
    return doc, files


def _measure(ink, viewport, subtitle):
    assert set(ink) == ({"title", "subtitle"} if subtitle else {"title"}), f"实测文字层不符 {list(ink)}"
    result = {}
    for label, row in ink.items():
        left, top, right, bottom = row["bounds"]
        assert 0 < left < right < viewport["framebufferWidth"] and 0 < top < bottom < viewport["framebufferHeight"], (
            f"{label} 碰到屏幕边缘 {row['bounds']}")
        mask = _unpack(row)
        pixels = int(mask.sum())
        assert 6 <= pixels < mask.size, f"{label} 缺少笔画或文字呈实心色块 {row['bounds']}"
        result[label] = dict(bounds=row["bounds"], pixels=pixels, mask=sha256(mask.tobytes()).hexdigest())
    return result


def _compare(reference, observed):
    # 先对齐绝对位置，再比较字形，防止裁掉空白后把错位的同一串字算作通过。
    assert set(reference) == set(observed), "实播与预览的行数不符"
    scores = {}
    for label, row in reference.items():
        actual = observed[label]
        assert max(abs(a - b) for a, b in zip(row["bounds"], actual["bounds"])) <= 1, (
            f"{label} 边界不符 {row['bounds']} / {actual['bounds']}")
        score = _match(_unpack(row), _unpack(actual), 1)[0]
        assert score >= .94, f"{label} 笔画交并比仅 {score:.3f}"
        scores[label] = round(score, 4)
    return scores


def _metrics(ui, phase, delay):
    # 采样窗口内不做截图、PNG 解码和脚本轮询，报告的是游戏帧间隔，包含客户端自身的 40 FPS 上限。
    before = ui.ctx.call("title-frames", start=True)
    time.sleep(delay)
    after = ui.ctx.call("title-frames", start=False)
    intervals = sorted(after["intervalsNs"])
    assert not after["atCapacity"] and intervals, "没有取得完整的 HUD 回调间隔"
    ui.evidence.setdefault("frameSamples", {}).setdefault(phase, []).extend(intervals)
    return dict(frames=len(intervals) + 1, beforeBytes=before["usedBytes"], afterBytes=after["usedBytes"],
                committedBytes=after["committedBytes"], maxBytes=after["maxBytes"])


def _summary(ui):
    values = ui.evidence.pop("frameSamples")
    summary = ui.evidence["frameIntervals"] = {}
    for phase, samples in values.items():
        ordered = sorted(samples)
        summary[phase] = dict(count=len(samples), meanMs=round(sum(samples) / len(samples) / 1e6, 3),
                              p50Ms=round(ordered[math.ceil(len(ordered) * .5) - 1] / 1e6, 3),
                              p95Ms=round(ordered[math.ceil(len(ordered) * .95) - 1] / 1e6, 3),
                              maxMs=round(ordered[-1] / 1e6, 3))


def _ink(ui, name):
    return ui.ctx.call("hud", action="text-gallery", frame=name)


def _preview(ui, family, sub, row, sender):
    _click(ui, "expand", "play")
    row["previewMetrics"] = _metrics(ui, "preview", .4)
    playing = ui.snapshot()
    assert playing["playing"] and playing["positionMs"] > 0, "播放头未前进"
    track = _title_control(ui, "track")

    def seek(ratio):
        at = track["x"] + round(ratio * (track["width"] - 1))
        assert ui.call("drag-title-head", start=track["x"], end=at, y=track["clickY"])
        view = ui.snapshot()
        assert not view["playing"], "定位后仍在播放"
        return view

    end = seek(1)
    row["durationMs"] = end["positionMs"]
    if sender:
        row["ended"] = ui.capture(family + "-ended", end)
        assert not _ink(ui, row["ended"]), "到达末刻后动态文字仍在"
        entering = seek(playing["enterMs"] * .35 / end["positionMs"])
        row["entering"] = ui.capture(family + "-entering", entering)
        row["enteringMs"] = entering["positionMs"]
    view = seek(1000 / end["positionMs"])
    assert view["positionMs"] == 1000, "无法定位到第 20 刻"
    shot = ui.capture(family + "-preview", view)
    masks = _ink(ui, shot)
    row["previewAtlas"] = ui.ctx.call("title-atlas")
    if row["usesImage"]:
        assert row["previewAtlas"]["preview"] > 0, "独立图片未上传到预览图集"
    row.update(preview=shot, previewInk=_measure(masks, ui.ctx.viewport, sub))
    _click(ui, "collapse")
    return masks


def _rule_style(project, area, visit):
    # 只看本地命中的域名记录。多套样式可以有相同的时长，因此按首条匹配规则独立求出目标下标。
    def present(key):
        return "YES" if (area.get(key) or "").strip() else "NO"
    for rule in project["rules"]:
        if (rule["level"] in (-1, area["level"]) and rule["visit"] in ("ANY", visit)
                and rule["subtitle"] in ("ANY", present("subtitle"))
                and rule["surface"] in ("ANY", present("surfacename"))):
            return rule["style"]
    return 0


def _install(ui, path, family, sender):
    game = ui.game
    before = game.config()
    installed = _library(game.folder)
    row = ui.evidence["projects"][family] = {}
    incoming = copyfile(path, ui.ctx.channel / "title-sample.areahints")
    row["importedSha256"] = sha256(incoming.read_bytes()).hexdigest()
    assert ui.call("drop-title-project")
    _title_control(ui, "tab_quick")
    doc, files = _archive(incoming)
    name = row["name"] = doc["name"]
    assert name not in installed and _library(game.folder) == installed, "导入时覆盖了本机工程"
    # 新导入的草稿默认模拟首访；HUD 则沿用连接内的真实到访记录。
    current = game.state()["area"]
    assert current == "QaGallery0", f"打开编辑器时没有命中预期域名 {current}"
    index = row["previewStyle"] = _rule_style(doc["project"], game.area(current), "FIRST")
    style = doc["project"]["styles"][index]
    row["layers"] = len(style["layers"])
    row["usesImage"] = any(layer["source"] == "IMAGE" for layer in style["layers"])
    row["hasSubtitle"] = any(layer["source"] == "SUBTITLE" for layer in style["layers"])
    view = ui.snapshot()
    assert view["titleStyleIndex"] == index and view["holdMs"] == style["timing"]["holdMs"]
    if not sender:
        _click(ui, "hold+")
        style["timing"]["holdMs"] += 50
        assert ui.snapshot()["holdMs"] == style["timing"]["holdMs"], "未增加一刻停留"
    preview = _preview(ui, family, row["hasSubtitle"], row, sender)
    _click(ui, "projects", "project_save", "project_confirm", "project_export", "project_confirm")
    exported = game.folder / "title-exports" / (name + ".areahints")
    ui.ctx.wait(exported.is_file, "导出 " + name)
    output, actual_files = _archive(exported)
    assert set(files.values()) == set(actual_files.values()), "原稿丢失或增加"
    assert _canonical(output, actual_files) == _canonical(doc, files), "导出后图层、素材、时长或关键帧不符"
    assert _library(game.folder) == {**installed, name: output}, "本机保存与导出不一致或旧工程被覆盖"
    assert before == game.config(), "预览或导出意外更改了游戏设置"
    row.update(exported=str(exported), archiveSha256=sha256(exported.read_bytes()).hexdigest(),
               mediaCount=len(set(actual_files.values())), holdMs=style["timing"]["holdMs"])
    _click(ui, "project_back")
    return exported, output, row, preview


def _arrive(game, index):
    game.place(355.5 + 12 * index, 16.5)
    game.wait(lambda: game.state().get("area") == "QaGallery" + str(index), "实际进入图册测试域名")
    game.call("look", yaw=0.0, pitch=85.0)
    game.call("hud", action="clear-chat")


def _hud(ui, family, row, variant, expected, backend):
    game = ui.game
    _set_option(game, "hintrender", "hintRender", backend)
    game.close()
    renderer = game.call("integration", check="renderer")
    assert renderer["active"] == BACKENDS[backend], f"未使用预期的渲染后端 {renderer}"
    result = row.setdefault("hud", {})[backend] = {}
    observed = {}
    for index, label in ((variant, "variant"), (0, "local")):
        _arrive(game, index)
        stats = _metrics(ui, backend, .77)
        shot = _capture(ui.ctx, family + "-" + backend + "-" + label) + ".png"
        stats["atlas"] = ui.ctx.call("title-atlas")
        assert not stats["atlas"]["preview"], "离开编辑器后预览图集仍占用槽位"
        if row["usesImage"]:
            assert stats["atlas"]["hud"] > 0, "独立图片未上传到真实 HUD 图集"
        masks = _ink(ui, shot)
        stats.update(frame=shot, ink=_measure(masks, ui.ctx.viewport, index == 0 and row["hasSubtitle"]))
        result[label] = stats
        if index == 0:
            stats["previewScores"] = _compare(expected, masks)
        observed[label] = masks
        ui.ctx.record_player_state("gallery." + backend + "." + family + "-" + label, shot)
    assert result["local"]["ink"]["title"]["mask"] != result["variant"]["ink"]["title"]["mask"], (
        "跨域名后仍在显示相同的标题字形")
    return observed


def _gallery(ctx, sender=False, vulkan=False):
    source = ROOT / "docs" / "area-title-examples" if sender else _handoff(ctx)
    if not sender and not source.is_dir():
        folder = os.environ.get("AREA_HINT_TEST_GALLERY")
        if not folder or not Path(folder).is_dir():
            raise NotRun("请同跑 gui.title-gallery-export 或用 AREA_HINT_TEST_GALLERY 指定其导出的交接目录")
        source = Path(folder)
    files = {family: source / f"{i:02d}-{family}.areahints" for i, family in enumerate(FAMILIES, 1)}
    missing = [file.name for file in files.values() if not file.is_file()]
    assert not missing, f"图册缺少示例 {missing}"
    with session(ctx) as ui:
        game = ui.game
        assert not game.config().get("titleProject") and not _library(game.folder)
        for folder in ("title-media", "title-fonts"):
            assert not list((game.folder / folder).glob("*")), "初始素材目录非空"
        assert not (game.folder / "title-font.ttf").exists()
        sites = ["南渡" if sender else "栖霞港"]
        if sender:
            _handoff(ctx).mkdir()
            ui.evidence["exported"] = str(_handoff(ctx))
        else:
            sites.extend(VARIANTS)
        ui.evidence.update(imported=str(source), sites=sites, projects={})
        game.place(348.5, 16.5)
        for index, name in enumerate(sites):
            sub = dict(subtitle="雾起" if sender else "江船候渡", subtitlecolor="#FF55FF") if index == 0 else {}
            game.add(rectangle("QaGallery" + str(index), 352 + index * 12, 12, 8,
                               surfacename=name, color="#55FFFF", **sub))
        _arrive(game, 0)
        for i, (family, path) in enumerate(files.items()):
            print("    " + path.name, flush=True)
            if not sender or i == 0:
                _open_title_editor(ui)
            exported, doc, row, preview = _install(ui, path, family, sender)
            if sender:
                copyfile(exported, _handoff(ctx) / path.name)
                ctx.record_player_state("gallery.preview." + family, row["preview"])
                continue
            _click(ui, "apply")
            ui.screen("AreasHintConfigScreen")
            atlas = row["afterApplyAtlas"] = ctx.call("title-atlas")
            assert not atlas["preview"] and not atlas["hud"], "切换工程后旧纹理槽未释放"
            ui.leave()
            assert game.config()["titleProject"] == doc["project"], "应用后的 HUD 快照与再导出的版本不同"
            variant = i % len(VARIANTS) + 1
            row["variant"] = sites[variant]
            reference = None
            for backend in (("Vulkan",) if vulkan else ("OpenGL", "CPU")):
                actual = _hud(ui, family, row, variant, preview, backend)
                if reference is not None:
                    row["backendScores"] = {k: _compare(reference[k], actual[k]) for k in reference}
                reference = actual
        _summary(ui)
        ui.evidence["checks"].append("逐包拖入、试播、全屏定位、保存和重新导出，核对完整工程与素材摘要")
        if not sender:
            ui.evidence["checks"].append("本机编辑延长一刻后应用，真实跨入无副字幕域名并返回，对照预览与实播的绝对位置和字形")


def gallery_scenarios(target):
    def receive(vulkan):
        engines = ("Vulkan",) if vulkan else ("OpenGL", "CPU")
        return Scenario("gui.title-gallery-" + ("vulkan" if vulkan else "import"),
                        "十二套示例接收、再编辑和实播 · " + " / ".join(engines),
                        lambda ctx: _gallery(ctx, vulkan=vulkan), ("vulkanmod",) if vulkan else (),
                        visual=True, fresh_client=True, player_states=tuple(
                            "gallery." + backend + "." + family + "-" + label
                            for family in FAMILIES for backend in engines for label in ("variant", "local")))

    cases = [Scenario("gui.title-gallery-export", "十二套原创示例的编辑器试播、保存和分享",
                      lambda ctx: _gallery(ctx, sender=True), visual=True, fresh_client=True,
                      player_states=tuple("gallery.preview." + f for f in FAMILIES)), receive(False)]
    if "integration.vulkan" not in exclusions(target):
        cases.append(receive(True))
    return cases
