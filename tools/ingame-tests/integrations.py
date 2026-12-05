"""在已加载的地图、权限和渲染模组中核对真实产物。"""

import gzip
import json
from pathlib import Path
import re
import shutil
import uuid

from suite import NotRun, Scenario


def prepare_bluemap(directory, mc, client_jar):
    """向本次实例提供已安装的游戏资源，BlueMap 无需下载额外客户端。"""
    data = Path(directory) / "bluemap"
    data.mkdir(parents=True, exist_ok=True)
    destination = data / ("minecraft-client-" + mc + ".jar")
    shutil.copyfile(client_jar, destination)


def prepare_bluemap_web(directory):
    """让测试专服把动态标记持续发布到 HTTP 客户端也会使用的文件存储。"""
    path = Path(directory) / "config" / "bluemap" / "plugin.conf"
    path.parent.mkdir(parents=True, exist_ok=True)
    text = path.read_text("utf-8") if path.exists() else ""
    key = r"(?m)^\s*write-markers-interval\s*[:=].*$"
    if re.search(key, text):
        text = re.sub(key, "write-markers-interval: 2", text)
    else:
        text = text.rstrip() + "\nwrite-markers-interval: 2\n"
    path.write_text(text, encoding="utf-8")
    # 验证的是网页实际读取的标记文件，隔离实例无需开放额外的 HTTP 端口。
    (path.parent / "webserver.conf").write_text("enabled: false\n", encoding="utf-8")


def _classic(target):
    return target.loader == "forge" and target.mc in {"1.7.10", "1.8.9", "1.12.2", "1.14.4", "1.16.5"}


def exclusions(target):
    reasons = {}
    if target.mc in {"1.18", "1.18.1"} or (target.loader == "fabric" and target.mc == "1.21.2"):
        for name in ("minimap", "minimap-levels", "worldmap", "worldmap-levels", "interaction"):
            reasons["integration.xaero." + name] = "该游戏版本使用独立坐标网格，没有可用的 Xaero 覆盖层接口"
    if _classic(target):
        reasons["integration.config-menu"] = "经典 Forge 使用模组自己的设置面板"
        reasons["integration.vulkan.fallback"] = "经典 Forge 使用其专用 OpenGL/CPU 标题实现"
        if target.mc in {"1.7.10", "1.8.9", "1.12.2"}:
            reasons["integration.bluemap"] = "经典 BlueMap 适配从 Forge 1.14.4 开始"
    if target.loader != "fabric":
        reasons["integration.sodium"] = "Sodium 共存是 Fabric 发布包声明的兼容项"
    if target.loader != "fabric" or target.mc in {"1.16.5", "1.18", "1.18.1"}:
        reasons["integration.vulkan"] = "VulkanMod 目标为 Fabric 1.18.2 起的兼容发行版"
    return reasons


def _inspect(ctx, check, **fields):
    return ctx.call("integration", check=check, **fields)


def _ticks(ctx, count=6):
    end = ctx.state()["ticks"] + count
    ctx.wait(lambda: ctx.state()["ticks"] >= end, f"等待 {count} 个客户端 tick")


def _teleport(ctx, x, z):
    player = ctx.state()["player"]
    ctx.server_command(f"tp {player} {x} 80 {z}")

    def arrived():
        p = ctx.state()["position"]
        return len(p) == 3 and abs(p[0] - x) < .3 and abs(p[2] - z) < .3

    ctx.wait(arrived, f"测试玩家应到达 ({x},80,{z})")


def _capture(ctx, label, **conditions):
    name = f"{label}-{uuid.uuid4().hex[:10]}"
    if ctx.call("screenshot", name=name, **conditions) is None:
        return None
    path = Path(ctx.game_dir) / "ingame-test" / "evidence" / (name + ".png")

    def written():
        error = path.with_suffix(".png.error")
        if error.is_file():
            raise AssertionError(error.read_text("utf-8"))
        return path.is_file() and path.stat().st_size > 8

    ctx.wait(written, "游戏应输出非空 PNG 图像 " + name)
    return name


def _open_map(ctx):
    ctx.wait(lambda: _inspect(ctx, "open-map"), "等待 Xaero 世界地图会话")
    ctx.wait(lambda: ctx.state().get("screenClass") == "xaero.map.gui.GuiMap", "Xaero 应打开世界地图")


def _overlay_frames(ctx, minimap):
    kind = "minimap" if minimap else "worldmap"
    def capture_cycle():
        captures = []
        # 两次开、关循环排除地图新加载、玩家指针或小地图时钟引起的像素变化。
        for active in (False, True, False, True):
            if _inspect(ctx, "overlay", minimap=minimap, enabled=active) != active:
                raise AssertionError("Xaero 域名覆盖层开关未生效")
            _ticks(ctx)
            frame = _capture(ctx, "xaero-" + kind, mapView=kind)
            if frame is None:
                # 暂停菜单打断了同一视角的四帧对照，恢复到 HUD 后从第一帧重新采样。
                return None
            captures.append(frame)
        return captures
    return ctx.wait(capture_cycle, "等待连续四张可对照的 Xaero 地图画面")


def _xaero_pixels(ctx, minimap):
    ctx.call("close")
    # 玩家所在域名的填充会被挖空，观察整块主城须站在边界外面。
    _teleport(ctx, -3.5, 16.5)
    if not minimap:
        _open_map(ctx)
    original = _inspect(ctx, "overlay", minimap=minimap)
    kind = "minimap" if minimap else "worldmap"
    try:
        captures = _overlay_frames(ctx, minimap)
        result = _inspect(ctx, "compare", minimap=minimap, frames=captures, rgb=0x16B9F2)
        if result["fillPixels"] < 8 or result["edgePixels"] < 2:
            raise AssertionError(f"{kind} 应按 IngameTown 的颜色画出填充和边界，得到 {result}，截图 {captures}")
    finally:
        _inspect(ctx, "overlay", minimap=minimap, enabled=original)
        if not minimap:
            ctx.call("close")


def _level_domains(game, origin, widths):
    from gameplay_checks import rectangle
    assert any(row.get("displayName") == "IngameOverworld" and row.get("color") == "#FFFFFF"
               for row in game.dimensions()), "缺少用于识别维度名称的主世界夹具"
    colors = (0xF03028, 0x26E850, 0x3649FA)
    parent = None
    for level, (width, glyph, color) in enumerate(zip(widths, "WKZ", colors), 1):
        # 三层域名在地图中心相接，各自保留独立可见的填充和两条边。
        x = origin - width if level == 2 else origin
        z = origin - width if level == 3 else origin
        name = f"Zoom{origin}Level{level}"
        game.add(rectangle(name, x, z, width, level=level, surfacename=glyph,
                           color=f"#{color:06X}", **{"base-name": parent}))
        assert game.area(name)["level"] == level
        parent = name
    return colors


def _map_level_sample(ctx, minimap, colors, expected):
    frames = _overlay_frames(ctx, minimap)
    counts = [_inspect(ctx, "compare", minimap=minimap, frames=frames, rgb=color, glyph=glyph)
              for color, glyph in zip(colors, "WKZ")]
    levels = [i for i, r in enumerate(counts, 1) if r["glyphScore"] >= .90]
    assert levels == [expected], f"预期等级 {expected} 的名字，实际 {levels}，字形与区域像素 {counts}，截图 {frames}"
    assert all(r["fillPixels"] >= 2 and r["edgePixels"] >= 2 for r in counts), \
        f"缩放后各级域名仍应有填充与轮廓，像素 {counts}，截图 {frames}"
    # 维度名称 IngameOverworld 的首字母和颜色与三层域名不同，可单独识别。
    dimension = _inspect(ctx, "compare", minimap=minimap, frames=frames, rgb=0xFFFFFF, glyph="I")
    assert dimension["glyphScore"] < .90, f"地图显示了维度名称的白色字形，截图 {frames}"
    return dict(level=expected, frames=frames, pixels=counts, dimensionGlyphScore=dimension["glyphScore"])


def _xaero_levels(ctx):
    from gameplay_checks import Game
    game = Game(ctx)
    game.close()
    original = _inspect(ctx, "overlay", minimap=True)
    start_zoom = _inspect(ctx, "minimap-zoom")

    def advance(target):
        current = _inspect(ctx, "minimap-zoom")
        for _ in range(12):
            if current == target:
                return
            current = _inspect(ctx, "minimap-zoom", step=1)
        raise AssertionError(f"Xaero 没有到达目标缩放 {target}")

    try:
        zooms = {start_zoom}
        for _ in range(12):
            zoom = _inspect(ctx, "minimap-zoom", step=1)
            if zoom in zooms:
                break
            zooms.add(zoom)
        assert len(zooms) >= 3, f"Xaero 实际可用的倍率不足：{zooms}"
        far, near = min(zooms), max(zooms)
        middle = min(sorted(zooms - {far, near}), key=lambda zoom: abs(zoom - (near + far) / 2))
        advance(far)
        _ticks(ctx, 25)
        far_width = _inspect(ctx, "minimap-world-width")
        assert far_width > 8, f"Xaero 最远视野宽度异常：{far_width}"
        widths = [round(far_width * ratio) for ratio in (.45, .25 * far / middle, .25 * far / near)]
        colors = _level_domains(game, 1024, widths)
        _teleport(ctx, 1022.5, 1022.5)
        samples = []
        for zoom, expected in zip((far, middle, near, far), (1, 2, 3, 1)):
            advance(zoom)
            _ticks(ctx, 25)
            sample = _map_level_sample(ctx, True, colors, expected)
            samples.append(dict(sample, zoom=zoom, world_width=_inspect(ctx, "minimap-world-width"), widths=widths))
        return samples
    finally:
        advance(start_zoom)
        _inspect(ctx, "overlay", minimap=True, enabled=original)


def _worldmap_levels(ctx):
    from gameplay_checks import Game
    game = Game(ctx)
    game.close()
    _teleport(ctx, 4094.5, 4094.5)
    _open_map(ctx)
    original = _inspect(ctx, "overlay", minimap=False)
    view = ctx.call("ui", action="viewport")
    center = dict(x=view["width"] / 2, y=view["height"] / 2)
    initial = _inspect(ctx, "worldmap-scale")
    clicks = 0
    try:
        far_width = min(view["framebufferWidth"], view["framebufferHeight"]) / initial
        widths = [max(4, round(far_width * ratio)) for ratio in (.45, .08, .035)]
        # 经典 Forge 打开世界地图时会暂停单人服务器，回到 HUD 才能完成域名写入与同步。
        if _classic(ctx.target):
            game.close()
        colors = _level_domains(game, 4096, widths)
        if _classic(ctx.target):
            _open_map(ctx)
        samples = [_map_level_sample(ctx, False, colors, 1)]
        scale = initial
        while scale < initial * 7 and clicks < 20:
            ctx.call("ui", action="scroll", amount=1, **center)
            clicks += 1
            _ticks(ctx, 8)
            scale = _inspect(ctx, "worldmap-scale")
        assert scale >= initial * 7, f"世界地图未按实际滚轮操作放大：{initial} → {scale}"
        _ticks(ctx, 12)
        samples.append(_map_level_sample(ctx, False, colors, 3))
        hover = {}
        if not _classic(ctx.target):
            # 拉近后一级名称已隐藏，玩家仍应能把指针移到该多边形并命中它。
            hidden = "Zoom4096Level1"
            def hit_hidden_area():
                hover.update(_inspect(ctx, "map-pointer", x=4100, z=4100, area=hidden, click=False))
                return hover.get("hoveredArea") == hidden
            ctx.wait(hit_hidden_area, "全屏地图应能悬停到已隐藏名称的一级域名")
        world_widths = [far_width, far_width * initial / scale]
        return dict(scales=[initial, scale], world_widths=world_widths, widths=widths, samples=samples, hover=hover)
    finally:
        for _ in range(clicks):
            ctx.call("ui", action="scroll", amount=-1, **center)
            _ticks(ctx, 2)
        _inspect(ctx, "overlay", minimap=False, enabled=original)
        ctx.call("close")


def _xaero_interaction(ctx):
    ctx.call("close")
    _teleport(ctx, 4.5, 16.5)
    original = _inspect(ctx, "overlay", minimap=False)
    _inspect(ctx, "overlay", minimap=False, enabled=True)
    try:
        _open_map(ctx)
        if _classic(ctx.target):
            ctx.call("key", name="bound", down=True)
            try:
                _ticks(ctx, 2)
            finally:
                ctx.call("key", name="bound", down=False)
            ctx.wait(lambda: "Editor" in (ctx.state().get("screen") or ""), "Xaero 地图上的绑定键应打开编辑器")
        else:
            # 此点位于主城内，与玩家图标、出生点和次级域名均有间隔。
            ctx.wait(lambda: _inspect(ctx, "map-pointer", x=24, z=8, area="IngameTown")["clicked"],
                     "等待 Xaero 的地图光标在 (24,8) 命中 IngameTown 后双击右键")
            ctx.wait(lambda: ctx.state().get("screen") == "AreaManagementScreen",
                     "在只有 IngameTown 的位置双击右键，应由服务端返回该域名的管理面板")
        _capture(ctx, "xaero-interaction")
    except AssertionError:
        # 上层通用失败截图在清理之后，这里保留仍能看到指针、坐标和右键菜单的现场。
        _capture(ctx, "xaero-interaction-failed")
        raise
    finally:
        _inspect(ctx, "overlay", minimap=False, enabled=original)
        ctx.call("close")


def _config_menu(ctx):
    ctx.call("close")
    try:
        expected = "areahint.gui.AreasHintConfigScreen"
        opened = _inspect(ctx, "config-menu", loader=ctx.target.loader)
        if opened != expected or ctx.state().get("screenClass") != expected:
            raise AssertionError(f"加载器的模组设置入口打开了 {opened!r}，预期 {expected}")
        _capture(ctx, "mod-settings")
    finally:
        ctx.call("close")


def _render_title(ctx, mode):
    ctx.call("close")
    original = _inspect(ctx, "renderer")["config"]
    try:
        _teleport(ctx, -3.5, 16.5)
        ctx.command("areahint on")
        if mode == "fallback":
            ctx.command("areahint hintrender opengl")
            ctx.wait(lambda: _inspect(ctx, "renderer")["active"] == "GLRender", "启用 OpenGL")
            ctx.command("areahint hintrender vulkan")
            _ticks(ctx)
        elif mode == "sodium":
            ctx.command("areahint hintrender opengl")
        expected = "VulkanRender" if mode == "vulkan" else "GLRender"
        ctx.wait(lambda: _inspect(ctx, "renderer")["active"] == expected, "期望渲染后端 " + expected)
        _teleport(ctx, 4.5, 16.5)

        def drawn():
            picture = _inspect(ctx, "renderer")
            # alpha 由渲染回调更新；仅检测域名或实例化渲染器均不会满足此条件。
            return picture["active"] == expected and "IngameTown" in picture["title"] and picture["alpha"] > .45

        ctx.wait(drawn, "当前后端实际绘制 IngameTown 标题")
        active = _capture(ctx, "title-" + mode)
        ctx.wait(lambda: not _inspect(ctx, "renderer")["title"], "等待同一视角的域名标题淡出")
        idle = _capture(ctx, "title-idle-" + mode)
        glyph_pixels = _inspect(ctx, "title-pixels", active=active, idle=idle)
        if glyph_pixels < 12:
            raise AssertionError(f"{expected} 没有在屏幕标题区画出 IngameTown 的字形，差异像素 {glyph_pixels}")
    finally:
        if _inspect(ctx, "renderer")["config"] != original:
            ctx.command("areahint hintrender " + original.lower())


_BLUE_POINTS = [(60, 8), (66, 8), (63, 14)]


def marker_matches(record, color, label="IngameBlueMarker"):
    return (record.get("label") == label and record.get("extruded") is True and record.get("rgb") == color
            and record.get("bottom") == 81 and record.get("top") == 89
            and sorted(map(tuple, record.get("points", []))) == sorted(_BLUE_POINTS))


def _web_markers(root, label):
    # 专用服使用 BlueMap 自己输出的 web 地图数据，支持静态/反向代理发布的 gzip 文件。
    paths = set()
    for web in (root / "bluemap" / "web", root / "web"):
        paths.update(web.glob("maps/*/live/markers.json"))
        paths.update(web.glob("maps/*/live/markers.json.gz"))
        paths.update(web.glob("data/*/markers.json"))
    result = {"enabled": bool(paths), "maps": len(paths), "markers": []}
    for path in paths:
        try:
            raw = path.read_bytes()
            if raw[:2] == b"\x1f\x8b":
                raw = gzip.decompress(raw)
            data = json.loads(raw)
        except (OSError, EOFError, ValueError):
            # BlueMap 异步刷新文件，下一次轮询重新读取。
            continue
        for marker in data.get("areas-hint-domains", {}).get("markers", {}).values():
            if marker.get("label") == label:
                fill = marker.get("fillColor", {})
                result["markers"].append(dict(label=label, extruded=marker.get("type") == "extrude",
                    bottom=marker.get("shapeMinY"), top=marker.get("shapeMaxY"),
                    rgb=fill.get("r", 0) << 16 | fill.get("g", 0) << 8 | fill.get("b", 0),
                    points=[[p["x"], p.get("z", p.get("y"))] for p in marker.get("shape", [])]))
    return result


def _blue_map(ctx):
    server = getattr(ctx, "server_dir", None)
    label = "IngameBlue" + uuid.uuid4().hex[:8]

    def read(name):
        if server is not None:
            return _web_markers(Path(server), name)
        return _inspect(ctx, "bluemap", label=name)

    try:
        ctx.wait(lambda: read("IngameTown").get("maps", 0) > 0, "等待 BlueMap 实际发布的地图", timeout=30)
    except AssertionError as exc:
        raise NotRun("BlueMap 尚未提供活动地图，请检查测试服的地图配置、资源许可和文件存储输出") from exc
    # 检查来自本轮加载的夹具，随后验证新生成的唯一标记，防止旧网页缓存造成误判。
    ctx.wait(lambda: read("IngameTown")["markers"], "BlueMap 应包含本轮夹具 IngameTown")
    area = dict(name=label, vertices=[dict(x=x, z=z) for x, z in _BLUE_POINTS],
                **{"second-vertices": [dict(x=x, z=z, y=z) for x, z in ((60,14),(66,14),(66,8),(60,8))]},
                level=1, color="#24CA83", altitude={"min":81, "max":89})
    ctx.server_command("areahint add " + json.dumps(area, separators=(",", ":")))
    try:
        def check_stage(rgb, phase):
            last = {}

            def displayed():
                last.update(read(label))
                return any(marker_matches(m, rgb, label) for m in last["markers"])

            try:
                ctx.wait(displayed, "BlueMap 应发布测试三角形的颜色、顶点与高度", timeout=40)
            finally:
                evidence = ctx.channel / "evidence"
                evidence.mkdir(exist_ok=True)
                (evidence / ("bluemap-" + phase + ".json")).write_text(
                    json.dumps(last, ensure_ascii=False, indent=2), encoding="utf-8")

        check_stage(0x24CA83, "added")
        for cmd in ("recolor", "recolor select " + label, "recolor color #CF4068", "recolor confirm"):
            ctx.command("areahint " + cmd)
        check_stage(0xCF4068, "recolored")
    finally:
        for cmd in ("delete", "delete select " + label, "delete confirm"):
            ctx.command("areahint " + cmd)
        ctx.call("close")
    ctx.wait(lambda: not read(label)["markers"] and bool(read("IngameTown")["markers"]),
             "删除后仅测试标记消失，地图仍保留 IngameTown", timeout=40)


def _luckperms(ctx):
    player = ctx.state()["player"]
    node = "areahint.command.boundviz"
    prefix = f"lp user {player} permission "
    original = ctx.state()["boundviz"]

    def assign(value):
        ctx.server_command(prefix + ("unset " + node if value == "unset" else "set " + node + " " + value))

    def flip():
        before = ctx.state()["boundviz"]
        ctx.command("areahint boundviz")
        ctx.wait(lambda: ctx.state()["boundviz"] != before, "获准的玩家应能切换边界显示")

    try:
        assign("true")
        flip()
        assign("false")
        before = ctx.state()
        ctx.command("areahint boundviz")
        # 后发的真实测试玩家命令完成后再判定前一条被拒绝，防止把网络延迟认成权限生效。
        destination = 7.5 if abs(before["position"][0] - 7.5) > .2 else 8.5
        ctx.command(f"tp {player} {destination} 80 16.5")
        ctx.wait(lambda: abs(ctx.state()["position"][0] - destination) < .1, "等待同一玩家的后续命令到达")
        if ctx.state()["boundviz"] != before["boundviz"]:
            raise AssertionError("LuckPerms 显式拒绝时，玩家仍能切换边界显示")
        assign("unset")
        flip()
    finally:
        # 测试目录和测试玩家专用；清除分配的节点并恢复之前的边界开关。
        assign("unset")
        if ctx.state()["boundviz"] != original:
            flip()


def definitions(target):
    return (
        Scenario("integration.xaero.minimap", "Xaero 小地图的域名填充与边界",
                 lambda ctx: _xaero_pixels(ctx, True), ("xaerominimap",)),
        Scenario("integration.xaero.minimap-levels", "Xaero 小地图缩放时仅切换域名名称的等级",
                 _xaero_levels, ("xaerominimap",)),
        Scenario("integration.xaero.worldmap", "Xaero 世界地图的域名填充与边界",
                 lambda ctx: _xaero_pixels(ctx, False), ("xaeroworldmap",)),
        Scenario("integration.xaero.worldmap-levels", "Xaero 世界地图缩放时仅切换域名名称的等级",
                 _worldmap_levels, ("xaeroworldmap",)),
        Scenario("integration.xaero.interaction", "从 Xaero 世界地图进入域名管理或编辑",
                 _xaero_interaction, ("xaeroworldmap",)),
        Scenario("integration.bluemap", "BlueMap 立体标记的创建、颜色更新和删除", _blue_map,
                 ("bluemap",), dedicated=True),
        Scenario("integration.luckperms", "LuckPerms 显式允许、拒绝以及撤销后的默认权限", _luckperms,
                 ("luckperms",), dedicated=True),
        Scenario("integration.config-menu", "加载器模组菜单打开实际的域名设置界面", _config_menu,
                 ("modmenu",) if target.loader == "fabric" else ()),
        Scenario("integration.sodium", "Sodium 游戏中绘制域名标题", lambda ctx: _render_title(ctx, "sodium"), ("sodium",)),
        Scenario("integration.vulkan", "VulkanMod 活动后端绘制域名标题", lambda ctx: _render_title(ctx, "vulkan"),
                 ("vulkanmod",)),
        Scenario("integration.vulkan.fallback", "缺少 VulkanMod 时验证 OpenGL 继续绘制标题",
                 lambda ctx: _render_title(ctx, "fallback"), ("!vulkanmod",)),
    )


def scenarios(target):
    excluded = exclusions(target)
    return tuple(case for case in definitions(target) if case.id not in excluded)
