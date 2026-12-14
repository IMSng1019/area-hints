"""域名编辑、录点、审批和权限的真实玩家流程。"""

from math import dist

from gameplay_checks import read_document, rectangle
from targets import version_tuple


DIMENSION = "minecraft:overworld"


def _start(game, root, area):
    game.step(root)
    game.step(root + " select " + area)


def _cancel(game, root, area):
    before = game.area(area)
    _start(game, root, area)
    game.step(root + " cancel")
    assert game.area(area) == before, root + " 取消后改变了正式域名"


def _metadata(game):
    name = "QaIdentity"
    game.add(rectangle(name, 1, 2, 2))
    for root in ("recolor", "rename", "addsignature", "deletesignature"):
        _cancel(game, root, name)
    _start(game, "recolor", name)
    game.step("recolor color #51A4B9")
    game.cmd("recolor confirm")
    game.assert_area(name, lambda a: str(a.get("color")).upper() == "#51A4B9", "颜色实际改变")
    for root, should_contain in (("addsignature", True), ("deletesignature", False)):
        _start(game, root, name)
        game.step(root + " name QaSigner")
        game.step(root + " confirm")
        if not should_contain:
            assert "QaSigner" in (game.area(name).get("signatures") or []), "二次确认前已删除签名"
            game.step(root + " confirm2")
        game.assert_area(name, lambda a: ("QaSigner" in (a.get("signatures") or [])) == should_contain,
                         root + " 的扩展签名结果")
    _start(game, "rename", name)
    if game.classic:
        game.step("rename name QaRenamed")
        game.step("rename surface QaDisplay")
    else:
        game.chat("QaRenamed")
        game.chat("QaDisplay")
    game.cmd("rename confirm")
    game.assert_area("QaRenamed", lambda a: a.get("surfacename") == "QaDisplay", "新名称及联合域名持久化")
    assert not game.area(name), "重命名保留了旧记录"


def _subtitles(game):
    name = "QaSubtitle"
    game.add(rectangle(name, 1, 3, 2, subtitle="Old", subtitlecolor="#ffffff"))
    for root in ("addsubtitle", "replacesubtitle", "replacesubtitlecolor", "deletesubtitle"):
        _cancel(game, root, name)
        _start(game, root, name)
        if root in {"addsubtitle", "replacesubtitle"}:
            value = "Subtitle_" + root
            if game.classic:
                game.step(root + " text " + value)
            else:
                game.chat(value)
            # 添加副字幕注册的是 word 参数，现代客户端使用模组支持的无井号六位颜色。
            game.step(root + " color " + ("#429BC7" if game.classic else "429BC7"))
            game.cmd(root + " confirm")
            game.assert_area(name, lambda a: a.get("subtitle") == value and
                             str(a.get("subtitlecolor")).upper() == "#429BC7", "副字幕内容与颜色写入")
        elif root == "replacesubtitlecolor":
            game.step(root + " color #EFC062")
            game.cmd(root + " confirm")
            game.assert_area(name, lambda a: str(a.get("subtitlecolor")).upper() == "#EFC062", "副字幕换色")
        else:
            game.cmd(root + " confirm")
            game.assert_area(name, lambda a: a.get("name") == name and not a.get("subtitle"), "副字幕删除")


def _dimension(game):
    def current():
        return next((r for r in game.dimensions() if r["dimensionId"] == DIMENSION), {})

    def rename(value):
        _start(game, "dimensionalityname", DIMENSION)
        game.step("dimensionalityname name " + value)
        game.cmd("dimensionalityname confirm")
        game.wait(lambda: current().get("displayName") == value, "保存维度域名 " + value)

    def recolor(value):
        _start(game, "dimensionalitycolor", DIMENSION)
        game.step("dimensionalitycolor color " + value)
        game.cmd("dimensionalitycolor confirm")
        game.wait(lambda: str(current().get("color")).upper() == value.upper(), "保存维度域名颜色 " + value)

    original = game.wait(current, "读取主世界的原始域名和颜色")
    try:
        for root in ("dimensionalityname", "dimensionalitycolor"):
            _start(game, root, DIMENSION)
            game.step(root + " cancel")
            assert current() == original, root + " 取消后改变了维度域名"
        rename(DIMENSION)
        game.call_after("firstdimname QaFirstWorld", lambda: current().get("displayName") == "QaFirstWorld",
                        "首次命名写入当前维度")
        rename(DIMENSION)
        game.call_after("firstdimname_skip", lambda: current().get("displayName") == "overworld",
                        "跳过命名后使用维度路径")
        rename("QaOverworld")
        recolor("#E66C54")
    finally:
        # 改名和改色共用交互会话；先取消可能中断的输入，再用正式指令恢复后续场景共用的主世界。
        game.step("dimensionalityname cancel")
        if current().get("displayName") != original["displayName"]:
            rename(original["displayName"])
        if current().get("color") != original["color"]:
            recolor(original["color"])


def _height(game):
    name = "QaHeight"
    game.add(rectangle(name, 2, 4, 2, altitude={"min": 40, "max": 100}))
    game.step("sethigh")
    game.step("sethigh " + name)
    game.step("sethigh cancel")
    assert game.area(name)["altitude"] == {"min": 40, "max": 100}
    game.step("sethigh")
    game.step("sethigh custom " + name)
    if game.classic:
        game.step("sethigh custom 67 89")
        game.step("sethigh confirm")
    else:
        game.chat("89")
        game.chat("67")
    game.assert_area(name, lambda a: a.get("altitude") == {"min": 67, "max": 89}, "自定义高度区间")
    game.step("sethigh")
    game.step("sethigh unlimited " + name)
    game.assert_area(name, lambda a: "name" in a and not any((a.get("altitude") or {}).get(k) is not None
                                                            for k in ("min", "max")), "取消高度限制")


def _modes(game):
    area = "QaMode"
    game.add(rectangle(area, 3, 4, 2))
    dim = '"' + DIMENSION + '"'
    for branch, mode in (("", "adventure"), (" gui", "creative")):
        prefix = "replaceareagamemode" + branch
        game.step(prefix)
        game.step(f"{prefix} select {dim} {area}")
        game.step(f"{prefix} mode {dim} {mode} {area}")
        game.assert_area(area, lambda a: a.get("gamemode") == mode, "保存域名游戏模式 " + mode)
        game.close()
    for index, branch in enumerate(("", " gui")):
        name = "QaUrban" + str(index)
        game.add(rectangle(name, 4, 5, 2))
        prefix = "applyurbanarea" + branch
        game.step(prefix)
        game.step(f"{prefix} select {dim} {name}")
        game.assert_area(name, lambda a: a.get("type") == "urban", "批准城市化并保存")
        game.close()


def _descriptions(game, dimension):
    name = DIMENSION if dimension else "QaBook"
    if not dimension:
        game.add(rectangle(name, 3, 5, 2))

    def docs():
        directory = game.world / "database"
        return [p for p in directory.rglob("*.json") if (read_document(p) or {}).get("targetName") == name]

    kind = "dimensionalitydescription" if dimension else "description"
    for verb in ("add", "replace", "delete"):
        root = verb + kind
        game.step(root)
        game.step(root + " cancel")
        game.step(root)
        game.step(root + " search")
        game.step(root + " search " + name)
        if verb != "delete" and not game.classic:
            # 旧聊天入口在未选择目标时不应提交正文，选择目标后由真正的书本界面保存。
            previous = [(p, read_document(p)) for p in docs()]
            game.step(root + " text")
            game.step(root + " text compatibility")
            game.step(root + " confirm")
            assert previous == [(p, read_document(p)) for p in docs()], "未选中目标时描述文档出现变更"
        game.step(root + " select " + name)
        if verb == "delete":
            game.step(root + " confirm")
            assert docs(), "描述在二次确认前已被移除"
            game.cmd(root + " confirm2")
            game.wait(lambda: not docs(), "删除对应书本描述")
        else:
            value = "QaBook-" + verb
            if game.classic:
                # 旧版可通过命令参数编辑描述，空参数的验证会拒绝空文本。
                game.step(root + " text")
                game.step(root + " text " + value)
                game.step(root + " confirm")
            else:
                game.wait(lambda: "BookEditScreen" in (game.state().get("screen") or ""), "打开正式书本编辑器")
                game.call("book-input", text=value)
            game.wait(lambda: any((read_document(path) or {}).get("description") == value for path in docs()),
                      "书本正文写入当前域名的描述文件")


def _points(game, root, coords, classic_commands=True):
    for x, z in coords:
        if game.classic and classic_commands:
            game.step(f"{root} point {x} {z}")
        else:
            game.place(x, z)
            game.key("bound")


def _crosshair_points(game, points):
    # 从比地面高 23 格、往北偏移 24 格的平台瞄准，水面及岩浆表面略低于石块顶面。
    for i, (x, z) in enumerate(points):
        game.server(f"setblock {x} 102 {z - 24} minecraft:stone")
        try:
            game.place(x + 0.5, z - 23.5, 103)
            material = ("stone", "water", "lava", "stone")[i]
            if material != "stone":
                game.server(f"setblock {x} 79 {z} minecraft:{material}")
            if i == 0:
                game.call("look", yaw=0.0, pitch=-90.0)
                game.ticks(5)
                game.key("bound")
                game.ticks(3)
                if not game.classic:
                    assert game.state()["points"] == 0, "瞄准天空不应添加顶点"
            game.call("look", yaw=0.0, pitch=46.0)
            game.ticks(5)
            game.key("bound")
            game.ticks(3)
            if i == 0:
                game.step("crosshairadd undo")
                game.key("bound")
                game.ticks(3)
        finally:
            game.server(f"setblock {x} 102 {z - 24} minecraft:air")
            if i in (1, 2):
                game.server(f"setblock {x} 79 {z} minecraft:stone")


def _easyadd(game, root):
    # 三种高度独立建域；真实录点后按各自的存档结果验收。
    game.step(root)
    game.step(root + " cancel")
    for index, altitude in enumerate(("unlimited", "custom", "auto")):
        name = "Qa" + root + str(index)
        game.step(root)
        if game.classic:
            game.step(root + " name " + name)
            game.step(root + " surface " + name + "Surface")
        else:
            game.wait(lambda: game.state().get("easyadd") == "INPUT_NAME", "创建流程等待域名")
            game.chat(name)
            game.wait(lambda: game.state().get("easyadd") == "INPUT_SURFACE_NAME", "创建流程等待联合域名")
            game.chat(name + "Surface")
        game.step(root + " level 2")
        crosshair = root == "crosshairadd"
        parent = "QaRemovedParent" if index == 0 and not game.classic and not crosshair else "IngameTown"
        game.step(root + " base " + parent)
        game.step(root + " continue")
        if crosshair:
            x = 2 + index * 5
            points = [(x, 3), (x + 3, 3), (x + 3, 7), (x, 7)]
            expected = set(points)
        elif index == 0:
            # 完全圈进市场后仍可逐点撤回，再绘制同时跨出城界、压进市场的新轮廓。
            occupied = [(13, 13), (15, 13), (15, 15)]
            _points(game, root, occupied, classic_commands=False)
            if not game.classic:
                game.step(root + " finish")
                game.wait(lambda: game.state().get("easyadd") == "SELECT_BASE"
                          and game.state().get("points") == 3, "上级不存在时保留录点并重新选择")
                game.step(root + " base IngameTown")
            game.step(root + " finish")
            if not game.classic:
                game.wait(lambda: game.state().get("easyadd") == "RECORDING_POINTS"
                          and game.state().get("points") == 3, "裁剪为空时保留全部录点")
            for _ in occupied:
                game.step(root + " undo")
            z = 13 if root == "easyadd" else 17
            points = [(-2, z), (14, z), (14, z + 2), (-2, z + 2)]
            expected = {(0, z), (12, z), (12, z + 2), (0, z + 2)}
        else:
            x = (2 if root == "easyadd" else 16) + index * 3
            points = [(x, 25), (x + 2, 25), (x + 2, 28), (x, 28)]
            expected = set(points)
        if crosshair:
            _crosshair_points(game, points)
        else:
            _points(game, root, points, classic_commands=False)
        game.step(root + " finish")
        game.step(root + " altitude " + altitude)
        if altitude == "custom" and game.classic:
            game.step(root + " altitude custom 72 86")
        if altitude == "custom" and not game.classic:
            game.chat("72")
            game.chat("86")
        game.step(root + " color #62A4C3")
        game.cmd(root + " save")
        def saved(a):
            vertices = {(p["x"], p["z"]) for p in a.get("vertices", [])}
            if vertices != expected or a.get("base-name") != "IngameTown" or a.get("level") != 2:
                return False
            if str(a.get("color")).upper() != "#62A4C3" or len(a.get("second-vertices", [])) != 4:
                return False
            height = a.get("altitude") or {}
            if altitude == "unlimited":
                return not any(height.get(k) is not None for k in ("min", "max"))
            if altitude == "custom":
                return height.get("min") == 72 and height.get("max") == 86
            if altitude == "auto" and crosshair:
                return height.get("min") == 74 and height.get("max") == 89
            if altitude == "auto":
                return height.get("min", 81) <= 80 <= height.get("max", 79)
            return True
        game.assert_area(name, saved, "顶点、父级、颜色和高度实际写入")
        game.close()


def _surface_size(record):
    points = record.get("vertices", [])
    if len(points) < 3:
        return 0
    return abs(sum(a["x"] * b["z"] - b["x"] * a["z"] for a, b in zip(points, points[1:] + points[:1]))) / 2


def _contains(vertices, x, z):
    crossings = 0
    for a, b in zip(vertices, vertices[1:] + vertices[:1]):
        if (a["z"] > z) != (b["z"] > z):
            intersection = a["x"] + (z - a["z"]) * (b["x"] - a["x"]) / (b["z"] - a["z"])
            if x < intersection:
                crossings += 1
    return crossings % 2 == 1


def _open_canvas(game, name):
    game.add(rectangle(name, 2, 2, 12))
    game.cmd("editviz")
    game.wait(lambda: "Edit" in (game.state().get("screen") or ""), "打开真实编辑器")
    game.wait(lambda: game.call("editor-action", action="select", name=name), "编辑器收到含测试域名的最新快照")
    game.ticks(4)


def _canvas(game):
    name = "QaCanvas"
    _open_canvas(game, name)
    def edit(action):
        return game.call("editor-action", action=action)
    assert edit("contains") is False, "画笔起始区域应在原多边形外"
    assert edit("draw") is True, "矩形笔画没有覆盖目标位置"
    assert edit("undo") is False, "撤销未移除最后一笔"
    assert edit("redo") is True, "重做未恢复最后一笔"
    assert _surface_size(game.area(name)) == 144, "确认前编辑器草稿已修改正式域名"
    edit("review")
    if not game.classic:
        game.wait(lambda: game.state().get("screen") == "VizEditDialog", "显示实际的保存核对页")
    edit("confirm")
    game.assert_area(name, lambda a: _surface_size(a) > 145, "通过编辑器保存扩大后的轮廓")
    game.close()


def _pen(game):
    _open_canvas(game, "QaPen")

    def edit(action):
        return game.call("editor-action", action=action)

    gesture = edit("pen-drag")
    dragged = gesture["dragged"]
    assert dragged["dragging"] and dragged["anchors"] == 1, "钢笔拖动期间未保持单个锚点的手势"
    assert dist(dragged["handle"], (15, 8)) < 1e-6, "拖动事件未绘制钢笔方向柄"
    released = gesture["released"]
    assert not released["dragging"], "左键松开后钢笔仍处于拖动状态"
    assert released["anchors"] == 1 and dist(released["handle"], (16, 10)) < 1e-6, "钢笔松开时未采样最后落点"
    edit("undo")
    assert edit("pen-state") == {"dragging": False, "anchors": 0}, "撤销没有移除钢笔锚点"
    edit("redo")
    assert edit("pen-state") == released, "重做没有恢复锚点与方向柄"
    game.close()


def _shortcut(game, root):
    name = "QaDirect" + root
    game.add(rectangle(name, 2, 2, 12, signature=game.player(), altitude={"min": 40, "max": 120}))
    # 直接写域名的快捷入口必须能从空闲状态进入录点，不能先打开无参数向导来填充缓存。
    if game.classic:
        game.feedback(root + " " + name, r"continue|point|toggle|record|录点")
    else:
        game.feedback(root + " " + name, r"(?:selected area|selected domain|已选择域名|选中域名|选择的域名)\s*[:：]?\s*" + name)
    game.step(root + " cancel")


def _geometry(game, root):
    name = "Qa" + root
    # 编辑路径落在测试石台上；待测域名单独占一个坐标段。
    # 扩区以脚下高度上下各十格为录点高度带，原始域名需严格包含该区间。
    game.add(rectangle(name, 2, 2, 12, signature=game.player(), altitude={"min": 40, "max": 120}))
    _cancel(game, root, name)
    _start(game, root, name)
    if root == "deletehint":
        game.step(root + " toggle 0")
        game.cmd(root + " submit")
        game.assert_area(name, lambda a: len(a.get("vertices", [])) == 3 and
                         all((p["x"], p["z"]) != (2, 2) for p in a["vertices"]), "删除选中的单个顶点")
        return
    game.step(root + " continue")
    if root == "addhint":
        _points(game, root, [(8, 1)])
        game.cmd(root + " submit")
        game.assert_area(name, lambda a: len(a.get("vertices", [])) == 5 and
                         any((p["x"], p["z"]) == (8, 1) for p in a["vertices"]), "新增指定顶点")
        return
    if root in {"expandarea", "shrinkarea"}:
        _points(game, root, [(10, 6), (18, 6), (18, 10), (10, 10)])
        game.cmd(root + " save")
        expanding = root == "expandarea"
        def changed(record):
            ring = record.get("vertices", [])
            if len(ring) < 3 or len(record.get("second-vertices", [])) != 4:
                return False
            # 现代实现按相邻边界点修整轮廓；检验区域实际覆盖的地点和面积变化。
            return (_contains(ring, 17, 8) == expanding and _contains(ring, 12, 8) == expanding
                    and _contains(ring, 5, 5) and not _contains(ring, 19, 8)
                    and (_surface_size(record) > 144 if expanding else 0 < _surface_size(record) < 144))
        game.assert_area(name, changed, "编辑后原区域、笔画内部和外部的三个位置命中正确")
        return
    _points(game, root, [(8, 2), (8, 8), (8, 14)])
    if not game.classic:
        game.step(root + " save")
    for part in ("North", "South"):
        game.step(root + " name Qa" + part)
        if game.classic:
            game.step(root + " surface QaLabel" + part)
        else:
            game.chat("QaLabel" + part)
        game.step(root + " level 2")
        game.step(root + " base IngameTown")
        game.step(root + " color #EFC061")
    if game.classic:
        game.cmd(root + " save")
    game.wait(lambda: game.area("QaNorth") and game.area("QaSouth") and not game.area(name), "形成两个新域名")
    combined = _surface_size(game.area("QaNorth")) + _surface_size(game.area("QaSouth"))
    assert abs(combined - 144) < .1, "分割前后面积之和不一致"


def editing_scenarios(target):
    from approval_cases import approvals
    groups = [
        ("gameplay.editor-canvas", "网格画笔、撤销重做与正式保存", _canvas, ()),
        ("commands.metadata", "颜色、扩展签名与重命名", _metadata, ("recolor", "rename", "addsignature", "deletesignature")),
        ("commands.subtitles", "副字幕增删、改色与别名", _subtitles,
         ("addsubtitle", "replacesubtitle", "deletesubtitle", "replacesubtitlecolor")),
        ("commands.dimensions", "维度命名、跳过、改名和改色", _dimension,
         ("dimensionalityname", "dimensionalitycolor", "firstdimname", "firstdimname_skip")),
        ("commands.height", "高度区间与取消限制", _height, ("sethigh",)),
        ("commands.mode", "聊天和界面入口设置游戏模式与城市化", _modes, ("replaceareagamemode", "applyurbanarea")),
        ("commands.area-book", "添加、替换和删除域名描述", lambda g: _descriptions(g, False),
         ("adddescription", "replacedescription", "deletedescription")),
        ("commands.dimension-book", "添加、替换和删除维度描述", lambda g: _descriptions(g, True),
         ("adddimensionalitydescription", "replacedimensionalitydescription", "deletedimensionalitydescription")),
        ("commands.approval", "普通玩家申请、管理员审批和临时域名预览", approvals, ("approval",)),
    ]
    if version_tuple(target.mc) >= (26, 3):
        groups.append(("gameplay.editor-pen", "钢笔拖动、松手采样与撤销重做", _pen, ()))
    for root in ("easyadd", "addarea", "crosshairadd"):
        groups.append(("commands." + root, "使用绑定键录点创建域名 " + root, lambda g, r=root: _easyadd(g, r), (root,)))
    for root in ("expandarea", "shrinkarea", "addhint", "deletehint", "dividearea"):
        groups.append(("commands." + root, "几何编辑后核对顶点和面积 " + root, lambda g, r=root: _geometry(g, r), (root,)))
    for root in ("expandarea", "shrinkarea"):
        groups.append(("commands." + root + "-direct", "从空闲状态直接指定域名 " + root,
                       lambda g, r=root: _shortcut(g, r), (root,)))
    return groups
