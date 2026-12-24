"""分享两端使用独立的游戏进程和配置。客户端之间只交接 .areahints 文件。"""
from hashlib import sha256
import json
import os
from pathlib import Path
from shutil import copyfile
import time
from zipfile import ZipFile

from gameplay_checks import rectangle
from gui_cases import (_audio_trim_ms, _check_audio_project, _check_title_sample, _mix_title_audio,
                       _open_title_editor, _title_control, session)
from hud_cases import _capture
from player_text import _match, _unpack
from suite import NotRun
from targets import ROOT


def _handoff(ctx):
    # 不同窗口应验证各自刚导出的包，避免从上轮测试残留文件取样。
    return ctx.game_dir.parents[1] / ("title-share-" + ctx.requested_display.key + ".areahints")


def _click(ui, *names):
    for name in names:
        ui.click(_title_control(ui, name))


def _enter(ui, name, text):
    _click(ui, name)
    ui.call("text", text=text)
    ui.call("enter")


def _name(ui, action, text):
    _click(ui, action)
    _title_control(ui, "project_confirm")
    ui.call("text", text=text)
    _click(ui, "project_confirm")


def _library(folder):
    files = list((folder / "title-projects").glob("*.json"))
    documents = [json.loads(path.read_bytes()) for path in files]
    saved = {doc["name"]: doc for doc in documents}
    assert len(saved) == len(files), "同名工程覆盖或重复写入"
    return saved


def _archive(path):
    # 只在游戏成功导入或导出后进行独立核对，测试代码不负责解包入库。
    with ZipFile(path) as package:
        manifest = json.loads(package.read("manifest.json"))
        raw = package.read("project.json")
        assert manifest["version"] == 1 and manifest["projectSha256"] == sha256(raw).hexdigest()
        assert manifest["events"] == ["minecraft:block.note_block.harp"]
        resources = manifest["resources"]
        assert set(resources) == {"title-sample." + ext for ext in ("wav", "ttf", "png")}, resources
        expected = ["manifest.json", "project.json", *resources.values()]
        assert sorted(package.namelist()) == sorted(expected), "存在冗余、重复或丢失文件"
        for name, entry in resources.items():
            digest = sha256(package.read(entry)).hexdigest()
            assert entry == "media/" + digest + Path(name).suffix, "包内素材校验失败 " + name
    doc = json.loads(raw)
    assert doc["images"] == ["title-sample.png"] and doc["volume"] == .8
    project = doc["project"]
    assert len(project["styles"]) == 2 and len(project["rules"]) == 1
    rule = project["rules"][0]
    assert rule["level"] == rule["style"] == 1
    layers = project["styles"][1]["layers"]
    assert [layer["source"] for layer in layers] == ["CURRENT", "SUBTITLE"]
    assert layers[0]["format"]["font"] == "title-sample.ttf"
    animation = layers[0]["clips"][0]["animation"]
    assert animation["units"]["target"] == "CHARACTER"
    assert project["components"] == [[layers[0]]] and project["animations"] == [animation]
    for marker in (b"QaSender", b"SenderOnly", b"localhost_IngameTest", b"singleplayerDimensionNames", b"recordKey"):
        assert marker not in raw, "工程夹带世界内容或无关配置"
    return doc, resources


def _export(ui, name, state):
    ctx = ui.ctx
    destination = ui.game.folder / "title-exports" / (name + ".areahints")
    assert not destination.exists()
    _click(ui, "project_export")
    _title_control(ui, "project_confirm")
    ui.validate(ui.snapshot())
    shot = ui.capture("review", ui.snapshot())
    assert not destination.exists(), "未确认素材授权就写出了文件"
    _click(ui, "project_confirm")
    ctx.wait(destination.is_file, "写入 " + destination.name)
    doc, resources = _archive(destination)
    assert doc == _library(ui.game.folder)[name], "导出内容与对应已保存工程不同"
    ctx.record_player_state(state, shot)
    ui.evidence.update(exported=str(destination), archiveSha256=sha256(destination.read_bytes()).hexdigest(),
                       resources=resources)
    return destination, doc


def _relink(ui, exported, doc):
    # 明确不随包分发 WAV，接收时即使已有同名文件，也必须等待玩家主动重新链接。
    ctx = ui.ctx
    _click(ui, "project_export", "project_file_1", "project_toggle", "project_confirm")
    omitted = exported.with_name(exported.stem + "-2.areahints")
    ctx.wait(omitted.is_file, "同名导出自动编号")
    assert sha256(exported.read_bytes()).hexdigest() == ui.evidence["archiveSha256"]
    with ZipFile(omitted) as package:
        assert json.loads(package.read("manifest.json"))["resources"]["title-sample.wav"] == ""
        assert not any(name.endswith(".wav") for name in package.namelist())
    copyfile(omitted, ctx.channel / "title-sample.areahints")
    assert ui.call("drop-title-project")
    _title_control(ui, "project_relink")
    missing = ui.capture("missing", ui.snapshot())
    assert ui.call("drop-title-audio")
    _title_control(ui, "project_toggle")
    linked = ui.capture("relinked", ui.snapshot())
    _click(ui, "project_back", "project_save", "project_confirm")
    saved = _library(ui.game.folder)
    assert saved["渡口分享"] == doc and saved["渡口分享 2"] == dict(doc, name="渡口分享 2")
    assert len(list((ui.game.folder / "title-media").glob("*.wav"))) == 1
    ctx.record_player_state("title.missing", missing)
    ctx.record_player_state("title.relinked", linked)
    ui.evidence["checks"].append("同名导出保留原包，缺件不借用同名文件，重新链接后保留片段与曲线")


def title_export(ctx):
    fixtures = {}
    for extension in ("wav", "ttf"):
        key = "AREA_HINT_TEST_" + extension.upper()
        source = Path(os.environ.get(key, ""))
        if not source.is_file():
            raise NotRun(f"请用 {key} 指定可用于本地分享复测的素材")
        fixtures["title-sample." + extension] = source
    fixtures["title-sample.png"] = ROOT / "src/main/resources/assets/areas-hint/icon.png"
    trim = _audio_trim_ms(fixtures["title-sample.wav"])
    for name, source in fixtures.items():
        copyfile(source, (ctx.game_dir if name.endswith(".wav") else ctx.channel) / name)
    with session(ctx) as ui:
        game = ui.game
        original = game.config()
        assert not original.get("titleProject") and not _library(game.folder)
        game.place(348.5, 16.5)
        game.add(rectangle("QaSender", 352, 12, 8, subtitle="SenderOnly"))
        game.place(355.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaSender", "发送端命中自己的域名")
        compact = _open_title_editor(ui)["width"] < 550
        _click(ui, "projects")
        _name(ui, "project_new", "渡口")
        _enter(ui, "main", "1")
        _enter(ui, "sub", "1")
        _click(ui, "tab_rules", "add_rule", "tab_layers", "layer_source+", "motion-")
        _enter(ui, "color", "55FFFF")
        _click(ui, "layer+")
        _enter(ui, "color", "FF55FF")
        _click(ui, "layer-", "tab_quick", "quick_units", "enable_units", "tab_audio")
        _mix_title_audio(ui, compact, trim)
        assert ui.call("drop-title-image")
        _click(ui, "asset_insert")
        assert ui.call("drop-title-layer-font")
        _click(ui, "asset_insert", *["prop_prev"] * 4, "save_component", "save_motion", "projects")
        assert not _library(game.folder), "新建草稿提前入库"
        _name(ui, "project_save_as", "渡口原稿")
        _title_control(ui, "project_row_0")
        original_doc = _library(game.folder)["渡口原稿"]
        _check_audio_project(original_doc["project"], trim)
        ctx.record_player_state("title.saved", ui.capture("saved", ui.snapshot()))
        _name(ui, "project_copy", "渡口原稿")
        _title_control(ui, "project_name")
        assert _library(game.folder) == {"渡口原稿": original_doc}, "复制时覆盖了同名工程"
        _name(ui, "project_name", "副本")
        _name(ui, "project_rename", "渡口分享")
        saved = _library(game.folder)
        assert set(saved) == {"渡口原稿", "渡口分享"}
        assert saved["渡口分享"] == dict(original_doc, name="渡口分享")
        _click(ui, "project_open", "tab_rules", "tab_quick")
        _enter(ui, "hold", "80")
        _click(ui, "cancel")
        _title_control(ui, "project_discard")
        pending = ui.capture("unsaved", ui.snapshot())
        _click(ui, "project_back")
        assert ui.snapshot()["holdMs"] == 4000 and _library(game.folder) == saved
        ctx.record_player_state("title.unsaved", pending)
        _click(ui, "projects", "project_save")
        updated = _library(game.folder)
        assert updated["渡口原稿"] == original_doc
        assert updated["渡口分享"]["project"]["styles"][1]["timing"]["holdMs"] == 4000
        exported, doc = _export(ui, "渡口分享", "title.export")
        _check_audio_project(doc["project"], trim)
        for name, source in fixtures.items():
            assert sha256(source.read_bytes()).hexdigest() in ui.evidence["resources"][name]
        _relink(ui, exported, doc)
        assert game.config() == original, "未应用的工程改变了发送端 HUD"
        copyfile(exported, _handoff(ctx))
        ui.evidence["checks"].extend(["新建、另存、复制、重命名、切换，取消时返回编辑并保存副本",
                                      "样式、组件、动效、音轨、字体及图片入包，发送端原稿和 HUD 不变"])


def _preview(ui):
    # 主层使用外部字体，预览时切换到游戏字体对照，再选择同一份 TTF。
    _click(ui, "tab_rules", "tab_quick", "expand")
    _title_control(ui, "track")
    view = ui.snapshot()
    assert view["holdMs"] == 4000 and view["positionMs"] == 500
    actual = [ui.capture("imported-" + str(i), view)[:-4] for i in (1, 2)]
    track = _title_control(ui, "track")
    assert ui.call("drag-title-head", start=track["x"], end=track["x"] + track["width"] - 1, y=track["clickY"])
    ended = [ui.capture("ended-" + str(i), ui.snapshot())[:-4] for i in (1, 2)]
    _click(ui, "collapse", "quick_units", "prop_next", "layer_font-", "tab_rules", "tab_quick", "expand")
    _title_control(ui, "track")
    native = [ui.capture("minecraft-" + str(i), ui.snapshot())[:-4] for i in (1, 2)]
    preview = ui.ctx.call("hud", action="measure", frames=actual + ended)
    other = ui.ctx.call("hud", action="measure", frames=native + ended)
    assert preview["title"] and other["title"] and preview["title"] != other["title"], "导入字体与原版字形未区分"
    assert len(preview["subtitle"]) == 1, preview
    ui.ctx.record_player_state("title.import-preview", actual[0] + ".png")
    ui.evidence["preview"] = preview
    _click(ui, "collapse", "quick_units", "prop_next", "layer_font", "tab_quick")
    return preview


def _play(ui, places, preview):
    ctx, game = ui.ctx, ui.game
    game.place(348.5, 16.5)
    game.wait(lambda: game.state().get("area") is None, "离开测试域名")
    frames = {}
    for label, x, _, _ in places:
        game.place(x + 3.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaReceiver" + label, "真实命中 " + label)
        mix = game.wait(lambda: (v if (v := ui.call("title-audio"))["voices"] == v["pcm"] == 2 else None),
                        "真实 HUD 同步播放游戏事件与 WAV")
        ui.evidence.setdefault("hudMix", {})[label] = mix
        # 传送回包可能重置朝向。每次实际命中后避开亮天空，避免抗锯齿边缘跨过取色阈值。
        game.call("look", yaw=0.0, pitch=85.0)
        game.call("hud", action="clear-chat")
        game.ticks(14)
        frames[label] = [_capture(ctx, f"share-{label}-{i}") for i in (1, 2)]
    deadline = time.monotonic() + 5.5
    game.wait(lambda: time.monotonic() >= deadline, "等待接收端修改后的跳字结束")
    faded = [_capture(ctx, f"share-ended-{i}") for i in (1, 2)]
    observed = ui.evidence["hud"] = {}
    for label, _, name, subtitle in places:
        shots = frames[label] + faded
        masks = ctx.call("hud", action="measure", frames=shots)
        row = observed[label] = _check_title_sample(label, masks, ctx.viewport["framebufferWidth"])
        row.update(frames=shots, name=name)
        if label == "short":
            assert masks["title"] == preview["title"], (masks["title"], preview["title"])
        if subtitle:
            game.call("hud", action="text-reference", text=subtitle)
            game.ticks(3)
            reference = _capture(ctx, "share-sub-" + label)
            ink = ctx.call("hud", action="text-ink", frames=shots, references=[reference],
                           scale=round(ctx.viewport["guiScale"]))
            assert len(ink["subtitle"]) == len(ink["references"][0]) == 1
            score = _match(_unpack(ink["subtitle"][0]), _unpack(ink["references"][0][0]), 1)[0]
            assert score >= .88, f"接收端副字幕 {subtitle} 与原版参考字形交并比仅 {score:.3f}"
            row.update(subtitleText=subtitle, reference=reference, score=round(score, 4))
        ctx.record_player_state("title.hud-" + label, shots[0] + ".png")
    assert observed["long"]["title"] != observed["short"]["title"], "长短域名未改变主行"


def title_import(ctx):
    source = _handoff(ctx)
    if not source.is_file():
        source = Path(os.environ.get("AREA_HINT_TEST_PACKAGE", ""))
    if not source.is_file():
        raise NotRun("请同跑 gui.title-export 或用 AREA_HINT_TEST_PACKAGE 指定该用例导出的包")
    incoming = copyfile(source, ctx.channel / "title-sample.areahints")
    places = [("short", 352, "H", "江船候渡"),
              ("long", 364, "South Pier and the Old Lighthouse", "下一班在明晨"),
              ("no_sub", 376, "West Bank", None)]
    with session(ctx) as ui:
        game = ui.game
        original = game.config()
        assert not original.get("titleProject") and not _library(game.folder)
        for folder in ("title-media", "title-fonts"):
            assert not list((game.folder / folder).glob("*")), "接收端已有本机素材 " + folder
        assert not (game.folder / "title-font.ttf").exists()
        game.place(348.5, 16.5)
        game.call("look", yaw=0.0, pitch=85.0)
        for label, x, name, subtitle in places:
            sub = {"subtitle": subtitle, "subtitlecolor": "#FF55FF"} if subtitle else {}
            game.add(rectangle("QaReceiver" + label, x, 12, 8, surfacename=name, **sub))
        game.place(355.5, 16.5)
        game.wait(lambda: game.state().get("area") == "QaReceivershort", "接收端自己的短域名")
        _open_title_editor(ui)
        assert ui.call("drop-title-project")
        preview = _preview(ui)
        doc, resources = _archive(incoming)
        ui.evidence["importedSha256"] = sha256(incoming.read_bytes()).hexdigest()
        assert not _library(game.folder) and game.config() == original, "导入后未保存就改变了工程库或 HUD"
        _enter(ui, "hold", "90")
        _click(ui, "projects")
        _name(ui, "project_save_as", "西岸")
        _, exported = _export(ui, "西岸", "title.reexport")
        assert resources == ui.evidence["resources"], "再次导出的素材内容或 ID 已改变"
        doc["project"]["styles"][1]["timing"]["holdMs"] = 4500
        assert exported == dict(doc, name="西岸"), "除工程名称、停留时长外有其他字段改变"
        assert game.config() == original
        _click(ui, "project_back", "apply")
        ui.screen("AreasHintConfigScreen")
        ui.leave()
        applied = game.config()
        assert applied["titleProject"] == exported["project"] and applied["soundLevel"] == .8
        assert applied["titleSize"] == applied["subtitlesize"] == "custom:1"
        ui.evidence["checks"].append("空工程库和空素材库中导入，切换字体试播，修改停留 90 刻并再次逐字段核对导出")
        _play(ui, places, preview)
        ui.evidence["checks"].append("接收端短名、长名、无副字幕实播，主行与预览一致，独立比对副行与双轨解码")
