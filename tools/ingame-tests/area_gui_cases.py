"""以玩家可点击的域名树、属性向导和地图管理页验证草稿、持久化及错误状态。"""
from collections import Counter
from contextlib import contextmanager
from uuid import uuid4

from command_coverage import is_classic
from gameplay_checks import plain, read_document, rectangle
from gui_cases import Gui, _actionable, _short
from integrations import _inspect, _open_map, _teleport, exclusions as integration_exclusions
from suite import Scenario


SEARCH = ("area.search-empty", "area.search-selected")
MODERN_PROPERTIES = ("area.properties-open", "area.duplicate-error", "area.unsaved-discard",
                     "area.long-input", "area.long-description", "area.save-review", "area.persisted")
CLASSIC_PROPERTIES = ("area.properties-open", "area.invalid-level", "area.cancelled",
                      "area.long-input", "area.save-review", "area.persisted")
MANAGEMENT = ("area.management-target", "area.management-rename", "area.management-cancelled")
DESCRIPTION = "城门实测记录 North Gate 42，每次装载后应完整保留中文和英文。" * 4


def only_row(tree, name):
    matches = [row for row in tree["rows"] if row["name"] == name]
    if len(matches) != 1:
        raise AssertionError(f"当前可见域名树中 {name!r} 出现了 {len(matches)} 次")
    row = matches[0]
    left, top, right, bottom = tree["rect"]
    if not (left <= row["x"] < right and top <= row["y"] < bottom):
        raise AssertionError(f"{name} 的点击中心超出可见树窗口")
    return row["x"], row["y"]


def check_saved(saved, before, name, surface):
    assert saved and saved.get("name") == name, "保存后的域名名称不符"
    assert saved.get("surfacename") == surface, "保存后的联合域名不符"
    for key in ("level", "base-name", "signature", "color", "altitude"):
        assert saved.get(key) == before.get(key), f"只编辑名称时意外改变 {key}"
    def points(data):
        return Counter((float(p["x"]), float(p["z"])) for p in data["vertices"])
    assert points(saved) == points(before), "属性保存意外改变了测试矩形的一级顶点"


def description_files(game, name, surface):
    rows = (read_document(path) for path in (game.world / "database").rglob("*.json"))
    return [row for row in rows if row and row.get("targetName") == name and row.get("surfaceName") == surface]


class AreaEditor(Gui):
    def read(self):
        return self.ctx.call("area-gui")

    def mark(self, state, view, explanation, *, before_record=None):
        if self.classic and _short(view) == "LegacyEditorScreen":
            # 这一代把按钮和树行直接画在 GuiScreen，使用实际已命中的行或字段验证此状态。
            assert view["width"] > 0 and view["height"] > 0
        else:
            self.validate(view)
        frame = self.capture(state.replace(".", "-"), view)
        if before_record:
            before_record(frame)
        self.evidence["checks"].append(explanation)
        self.ctx.record_player_state(state, frame)

    def open(self):
        self.ctx.command("areahint editviz")
        if self.classic:
            return self.wait_view(lambda view: _short(view) in {"LegacyEditorScreen", "EditorScreen"}, "打开经典域名编辑器")
        return self.screen("VizEditScreen")

    def button(self, key):
        self.click(self.label_button(self.snapshot(), key))

    def change_text(self, index, text):
        fields = sorted(_actionable(self.snapshot(), "text"), key=lambda w: (w["y"], w["x"]))
        assert 0 <= index < len(fields), "输入框数量不符"
        self.click(fields[index])
        self.call("clear")
        if text:
            self.call("text", text=text)
        def matches(view):
            inputs = sorted(_actionable(view, "text"), key=lambda w: (w["y"], w["x"]))
            return len(inputs) == len(fields) and inputs[index].get("value") == text
        return self.wait_view(matches, "输入框逐字保留完整文本")

    def ink(self, frame, view, rect, color, reference=None):
        request = {"frame": frame, "guiWidth": view["width"], "guiHeight": view["height"], "rect": rect, "color": color}
        if reference:
            request["reference"] = reference
        return self.ctx.call("area-gui", **request)

    def select(self, name):
        view = self.screen("VizEditScreen")
        self.edit(view, name)
        def matched():
            state = self.read()
            return state if any(r["name"] == name for r in state.get("rows", ())) else None
        model = self.ctx.wait(matched, f"搜索后树中出现 {name}")
        x, y = only_row(model, name)
        self.call("click", x=x, y=y)
        self.ctx.wait(lambda: self.read().get("target") == name and self.read().get("draftName") == name,
                      f"通过可见树行选中 {name}")
        return self.snapshot()

    def properties(self):
        self.button("vizedit.ui.properties")
        return self.screen("VizEditPropertiesScreen")

    def names(self):
        self.button("vizedit.properties.names")
        return self.screen("WizardTextInputScreen")

    def back_to_canvas(self):
        self.button("vizedit.ui.back")
        return self.screen("VizEditScreen")


@contextmanager
def player_editor(ctx):
    ui = AreaEditor(ctx)
    original_error = None
    try:
        yield ui
    except BaseException as error:
        original_error = error
        raise
    finally:
        # 优先使用产品的正常关闭流程，放弃本例未保存的测试草稿。
        try:
            for _ in range(7):
                screen = _short(ui.snapshot())
                if not screen:
                    break
                if screen == "VizEditDialog" and ui.read().get("unsaved"):
                    ui.button("vizedit.ui.discard")
                elif screen in {"EditorScreen", "LegacyEditorScreen"} and ui.read().get("page") == "DISCARD":
                    _classic_confirm(ui)
                else:
                    ui.call("back")
                ui.game.ticks(2)
            if ui.game.state().get("screen"):
                raise AssertionError("域名编辑或管理页面仍有未结束的会话")
        except Exception as cleanup:
            if original_error is None:
                raise
            ui.evidence["cleanup"] = str(cleanup)


def search(ctx):
    with player_editor(ctx) as ui:
        view = ui.open()
        original = ui.game.area("IngameTown")
        query = "不存在的域名-NoMatch-5Q"
        if ui.classic:
            _classic_filter(ui, query)
        else:
            ui.edit(view, query)
        tree = ctx.wait(lambda: (s if (s := ui.read())["query"] == query and s["totalRows"] == 0 else None),
                        "筛选后编辑器应没有任何树行")
        assert tree["rows"] == []
        view = ui.snapshot()
        def empty(frame):
            count = ui.ink(frame, view, tree["rect"], "tree")
            ui.evidence["emptyTreePixels"] = count
            assert count == 0, f"空结果的树区域仍有 {count} 个浅色字形像素"
        ui.mark(SEARCH[0], view, "输入无匹配条件后实际树和画面均无残留行", before_record=empty)
        if ui.classic:
            tree = _classic_filter(ui, "IngameTown")
            x, y = only_row(tree, "IngameTown")
            before_click = ui.snapshot()
            visible = ui.capture("matched-tree-row", before_click)
            count = ui.ink(visible, before_click, tree["rect"], "tree")
            assert count >= 8*before_click["guiScale"]**2, "恢复筛选后缺少域名行文字"
            ui.evidence["selectedTreePixels"] = count
            ui.call("click", x=x, y=y)
            ctx.wait(lambda: ui.read()["draft"].get("name") == "IngameTown", "点击筛选行后草稿绑定到指定正式域名")
            assert ui.game.area("IngameTown") == original
            ui.mark(SEARCH[1], ui.snapshot(), "恢复后的树行可见，点击后选中指定域名且正式文件未改变")
            return
        view = ui.select("IngameTown")
        tree = ui.read()
        def selected(frame):
            count = ui.ink(frame, view, tree["rect"], "tree")
            ui.evidence["selectedTreePixels"] = count
            assert count >= 8 * view["guiScale"]**2, "选中域名后树区域仍为空白"
        assert ui.game.area("IngameTown") == original
        ui.mark(SEARCH[1], view, "重新搜索并实际点击后命中 IngameTown，正式文件未改变", before_record=selected)


def _description(ui):
    ui.button("vizedit.properties.description")
    ui.screen("WizardOptionScreen")
    ui.button("vizedit.properties.edit_text")
    return ui.screen("WizardLongTextInputScreen")


def modern_properties(ui, before, long_name, surface):
    old = before["name"]
    ui.open()
    ui.select(old)
    props = ui.properties()
    assert ui.read()["target"] == old
    ui.mark(MODERN_PROPERTIES[0], props, "属性编辑器绑定到玩家在树中点选的域名")
    ui.names()
    ui.change_text(0, "IngameTown")
    ui.button("commandui.button.next")
    ui.ctx.wait(lambda: ui.read().get("error") == "vizedit.error.duplicate", "重复名称显示专门的校验错误")
    invalid = ui.screen("WizardTextInputScreen")
    assert [w.get("value") for w in _actionable(invalid, "text")][0] == "IngameTown"
    assert ui.game.area(old) == before
    def verify_error(frame):
        w = min(360, invalid["width"] - 40)
        left = (invalid["width"] - w) // 2
        ink = ui.ink(frame, invalid, [left, 51, left+w, 66], "error")
        ui.evidence["validationErrorPixels"] = ink
        assert ink > 4*invalid["guiScale"]**2, "重复名称的错误说明未在表单中以红字显示"
    ui.mark(MODERN_PROPERTIES[1], invalid, "校验错误可见、输入保留且服务端正式数据未改变", before_record=verify_error)
    ui.button("commandui.button.cancel")
    ui.screen("VizEditPropertiesScreen")
    ui.names()
    assert _actionable(ui.snapshot(), "text")[0].get("value") == old
    ui.change_text(0, "QaDiscardOnly")
    ui.button("commandui.button.next")
    ui.screen("VizEditPropertiesScreen")
    assert ui.read()["draftName"] == "QaDiscardOnly"
    ui.back_to_canvas()
    ui.button("vizedit.ui.close")
    dialog = ui.screen("VizEditDialog")
    assert ui.read()["unsaved"] and ui.game.area(old) == before
    proof = ui.capture("discard-prompt", dialog)
    ui.validate(dialog)
    ui.button("vizedit.ui.discard")
    ui.ctx.wait(lambda: not ui.game.state().get("screen"), "放弃草稿后关闭编辑器")
    assert ui.game.area(old) == before and ui.game.area("QaDiscardOnly") is None
    ui.ctx.record_player_state(MODERN_PROPERTIES[2], proof)
    ui.evidence["checks"].append("在未保存对话框选择放弃后，磁盘保留原域名")
    ui.open()
    ui.select(old)
    ui.properties()
    ui.names()
    ui.change_text(0, long_name)
    long_view = ui.change_text(1, surface)
    ui.mark(MODERN_PROPERTIES[3], long_view, "两个输入框完整保留长中文、数字与拉丁字符")
    ui.button("commandui.button.next")
    ui.screen("VizEditPropertiesScreen")
    assert ui.read()["draftName"] == long_name and ui.read()["surface"] == surface
    empty = _description(ui)
    assert ui.read()["text"] == ""
    reference = ui.capture("empty-description", empty)
    ui.call("text", text=DESCRIPTION)
    ui.ctx.wait(lambda: ui.read()["text"] == DESCRIPTION, "长描述逐字输入无丢失")
    def wrapped(frame):
        w = min(520, empty["width"] - 40)
        x = (empty["width"] - w)//2
        first = ui.ink(frame, empty, [x+4,80,x+w-4,89], "text", reference)
        rest = ui.ink(frame, empty, [x+4,89,x+w-4,empty["height"]-46], "text", reference)
        ui.evidence["wrappedDescriptionPixels"] = [first, rest]
        assert min(first, rest) > 8*empty["guiScale"]**2, "长描述首行或换行后的正文没有实际显示"
    ui.mark(MODERN_PROPERTIES[4], empty, "实际画面中的中英混排长描述有换行，字段完整保留", before_record=wrapped)
    ui.button("commandui.button.execute")
    ui.screen("VizEditPropertiesScreen")
    assert ui.read()["description"] == DESCRIPTION
    ui.back_to_canvas()
    ui.button("vizedit.ui.save")
    review = ui.screen("VizEditDialog")
    pending = ui.read()
    assert not pending["unsaved"] and pending["changes"]["name"] == long_name
    assert pending["changes"]["surfacename"] == surface and ui.game.area(old) == before
    assert pending["changes"]["description"] == DESCRIPTION and not description_files(ui.game, long_name, surface)
    ui.mark(MODERN_PROPERTIES[5], review, "点保存后先核对真实待提交差异，正式域名和描述尚未写入")
    ui.button("vizedit.ui.confirm")
    ui.ctx.wait(lambda: ui.game.area(long_name) and ui.game.area(old) is None, "确认后服务端原子更新域名")
    check_saved(ui.game.area(long_name), before, long_name, surface)
    ui.ctx.wait(lambda: not ui.game.state().get("screen"), "收到保存成功回执并关闭编辑器")
    ui.game.server("areahint reload")
    ui.open()
    ui.select(long_name)
    ui.properties()
    saved_view = ui.names()
    values = [w.get("value") for w in _actionable(saved_view, "text")]
    assert values == [long_name, surface], f"重载后表单读回的属性不符：{values}"
    check_saved(ui.game.area(long_name), before, long_name, surface)
    assert [row["description"] for row in description_files(ui.game, long_name, surface)] == [DESCRIPTION]
    ui.button("commandui.button.cancel")
    ui.screen("VizEditPropertiesScreen")
    desc = _description(ui)
    assert ui.read()["text"] == DESCRIPTION
    ui.mark(MODERN_PROPERTIES[6], desc, "重载后正式域名和独立描述文档均与重新打开的属性/描述页面一致")


def properties(ctx):
    with player_editor(ctx) as ui:
        token = uuid4().hex[:6]
        old = "QaUiArea" + token
        long_name = "东城-" + "北门档案A42西区" * 5 + token
        surface = "玩家地图-East-" + "河畔二号" * 5 + token
        ui.game.add(rectangle(old, 72, 10, 6, signature=ui.game.player(), surfacename=""))
        before = ui.game.area(old)
        assert before and before["name"] == old
        ui.evidence["fixture"] = {"source": old, "savedName": long_name, "surface": surface}
        if ui.classic:
            return classic_properties(ui, before, long_name, surface)
        return modern_properties(ui, before, long_name, surface)


def _classic_row_button(ui, row, count, index):
    view = ui.snapshot()
    assert 0 <= index < count and 0 <= row < view["height"]
    step = (view["width"] - 10) // count
    ui.call("click", x=5 + step*index + step//2, y=row + 8)


def _classic_filter(ui, text):
    state = ui.read()
    if not state.get("searchSupported"):
        from suite import NotRun
        raise NotRun("当前发布包的经典域名选择器尚无搜索树")
    if state["page"] != "AREAS":
        if ui.paged:
            ui.button("vizedit.ui.search")
        else:
            _classic_row_button(ui, 15, 4, 1)
    state = ui.ctx.wait(lambda: (s if (s := ui.read())["page"] == "AREAS" else None), "经典可输入搜索树已打开")
    if ui.paged:
        ui.edit(ui.snapshot(), text)
    else:
        field = state["searchInput"]
        ui.call("click", x=field["x"], y=field["y"])
        ui.ctx.call("area-gui", action="clear-search")
        ui.call("text", text=text)
    return ui.ctx.wait(lambda: (s if (s := ui.read()).get("query") == text else None), "搜索框与树显示完整查询")


def _classic_confirm(ui):
    if ui.paged:
        ui.button("vizedit.ui.confirm")
    else:
        _classic_row_button(ui, ui.snapshot()["height"]-22, 2, 0)


def _classic_open(ui, name):
    ui.open()
    state = ui.read()
    if state.get("searchSupported"):
        tree = _classic_filter(ui, name)
        x, y = only_row(tree, name)
        ui.call("click", x=x, y=y)
    elif ui.paged:
        # 中代 Forge 用左右按钮在当前真实域名列表中循环，读取每一步之后的选择。
        for _ in range(state["totalRows"] + 1):
            if state["draft"].get("name") == name:
                break
            arrows = [w for w in _actionable(ui.snapshot(), "button") if w["text"] == ">"]
            assert len(arrows) == 1, "切换域名的下一项按钮不可用"
            ui.click(arrows[0])
            state = ui.read()
    else:
        if state["page"] == "GRID":
            _classic_row_button(ui, 15, 4, 1)
        for _ in range(state["totalRows"] + 1):
            state = ui.read()
            assert state["page"] == "AREAS"
            if any(item["name"] == name for item in state["rows"]):
                x, y = only_row(state, name)
                ui.call("click", x=x, y=y)
                break
            ui.ctx.call("area-gui", action="scroll-list")
            ui.game.ticks(2)
    ui.ctx.wait(lambda: ui.read()["draft"].get("name") == name, "经典编辑器选择指定的正式域名")
    if ui.read()["page"] != "PROPERTIES":
        if ui.paged:
            ui.button("vizedit.ui.properties")
        else:
            _classic_row_button(ui, 15, 4, 2)
    ui.ctx.wait(lambda: ui.read()["page"] == "PROPERTIES", "经典编辑器打开属性表单")
    return ui.snapshot()


def _classic_type(ui, key, text):
    inputs = ui.read()["inputs"]
    index = next(i for i, field in enumerate(inputs) if field["name"] == key)
    field = inputs[index]
    ui.call("click", x=field["x"], y=field["y"])
    if ui.paged:
        ui.call("clear")
    else:
        ui.ctx.call("area-gui", action="clear-field", index=index)
    if text:
        ui.call("text", text=text)
    ui.ctx.wait(lambda: ui.read()["inputs"][index]["value"] == text, f"经典属性输入框 {key} 完整接收文本")


def classic_properties(ui, before, long_name, surface):
    old = before["name"]
    form = _classic_open(ui, old)
    fields = ui.read()["inputs"]
    assert len(fields) == 10 and len({f["name"] for f in fields}) == 10
    assert all(0 < f["x"] < form["width"] and 0 < f["y"] < form["height"] for f in fields)
    assert next(f["value"] for f in fields if f["name"] == "name") == old
    ui.mark(CLASSIC_PROPERTIES[0], form, "经典属性页十个字段可在窗口内定位，名称与选区及磁盘一致")
    _classic_type(ui, "level", "NotALevel")
    if ui.paged:
        ui.button("vizedit.ui.grid")
    else:
        _classic_row_button(ui, form["height"]-22, 2, 0)
    def blocked():
        state = ui.read()
        return state["page"] == "PROPERTIES" and state["error"] in {"vizedit.error.level","vizedit.client.invalid_fields"}
    ui.ctx.wait(blocked, "非法等级阻止离开表单且出现实际错误")
    assert ui.game.area(old) == before
    def warning(frame):
        w, h = form["width"], form["height"]
        count = ui.ink(frame, form, [4, h-39, w-5, h-22], "warning")
        assert count >= 3*form["guiScale"]**2, "错误提示虽然存在，屏幕上未找到警告文字"
    ui.mark(CLASSIC_PROPERTIES[1], ui.snapshot(), "非法等级显示警告并保留正式文件", before_record=warning)
    ui.leave()
    cancelled = _classic_open(ui, old)
    original_level = next(f["value"] for f in ui.read()["inputs"] if f["name"] == "level")
    assert int(original_level) == before["level"] and ui.game.area(old) == before
    ui.mark(CLASSIC_PROPERTIES[2], cancelled, "取消表单并重新选择域名后恢复原等级和草稿")
    _classic_type(ui, "name", long_name)
    _classic_type(ui, "surfacename", surface)
    assert ui.game.area(old) == before
    ui.mark(CLASSIC_PROPERTIES[3], ui.snapshot(), "确认前保留完整中英文混排名，正式数据仍使用旧名称")
    if ui.paged:
        ui.button("vizedit.ui.save")
    else:
        _classic_row_button(ui, form["height"]-22, 2, 0)
        ui.ctx.wait(lambda: ui.read()["page"] == "GRID", "经典属性确认后返回网格")
        _classic_row_button(ui, form["height"]-22, 3, 1)
    if ui.flow:
        ui.ctx.wait(lambda: ui.read()["page"] == "REVIEW", "经典保存核对页已打开")
        assert ui.game.area(old) == before and ui.game.area(long_name) is None, "确认保存前正式数据提前改变"
        ui.mark(CLASSIC_PROPERTIES[4], ui.snapshot(), "核对页显示期间正式存档仍为旧值")
        _classic_confirm(ui)
    ui.ctx.wait(lambda: ui.game.area(long_name) and not ui.game.area(old), "经典编辑器正式保存域名更名")
    check_saved(ui.game.area(long_name), before, long_name, surface)
    ui.leave()
    ui.game.server("areahint reload")
    reloaded = _classic_open(ui, long_name)
    values = {f["name"]: f["value"] for f in ui.read()["inputs"]}
    assert values["name"] == long_name and values["surfacename"] == surface
    ui.mark(CLASSIC_PROPERTIES[5], reloaded, "重新加载的经典属性页和正式 JSON 读回同一组完整长名称")


def management(ctx):
    with player_editor(ctx) as ui:
        original_area = ui.game.area("IngameTown")
        _teleport(ctx, 4.5, 16.5)
        original_overlay = _inspect(ctx, "overlay", minimap=False)
        _inspect(ctx, "overlay", minimap=False, enabled=True)
        try:
            _open_map(ctx)
            ctx.wait(lambda: _inspect(ctx, "map-pointer", x=24, z=8, area="IngameTown")["clicked"],
                     "在 Xaero 上命中 IngameTown 后双击")
            view = ui.screen("AreaManagementScreen")
            assert ui.read()["target"] == "IngameTown" and ui.read()["dimension"] == "minecraft:overworld"
            assert "IngameTown" in plain(view["title"])
            ui.mark(MANAGEMENT[0], view, "正式管理页来自 Xaero 所点击的 IngameTown")
            def find_rename():
                current = ui.snapshot()
                buttons = [w for w in _actionable(current, "button") if plain(w["text"]) == ui.labels["commandui.rename.title"]]
                if buttons:
                    return buttons[0]
                lists = [w for w in _actionable(current, "list")]
                assert lists, "管理操作列表无法滚动"
                ui.call("scroll", x=lists[0]["clickX"], y=lists[0]["clickY"], amount=-2)
                return None
            ui.click(ctx.wait(find_rename, "找到权限允许的重命名操作"))
            edit = ui.screen("WizardTextInputScreen")
            fields = _actionable(edit, "text")
            assert len(fields) == 1 and fields[0]["value"] == "IngameTown", "管理页没有向向导预填所点域名"
            ui.mark(MANAGEMENT[1], edit, "管理操作向导预填了点击的正式域名")
            candidate = "取消管理编辑-QA"
            cancel_view = ui.change_text(0, candidate)
            ui.validate(cancel_view)
            proof = ui.capture("pending-cancel", cancel_view)
            ui.button("commandui.button.cancel")
            ctx.wait(lambda: not ui.game.state().get("screen"), "取消管理重命名后返回游戏")
            assert ui.game.area("IngameTown") == original_area and not ui.game.area(candidate)
            ctx.record_player_state(MANAGEMENT[2], proof)
            ui.evidence["checks"].append("从管理页修改输入再取消，正式域名名称与字段完整保留")
        finally:
            _inspect(ctx, "overlay", minimap=False, enabled=original_overlay)


def scenarios(target, *, older_classic=False):
    classic = is_classic(target)
    states = CLASSIC_PROPERTIES if classic else MODERN_PROPERTIES
    if older_classic:
        # 旧版表单直接保存，保留写盘、取消和重新打开后的断言。
        states = tuple(state for state in states if state != "area.save-review")
    yield Scenario("gui.area-properties", "玩家编辑域名属性、取消草稿与确认正式保存", properties, visual=True,
                   player_states=states)
    if not older_classic:
        yield Scenario("gui.area-editor-search", "域名树空搜索、恢复选中与绘制", search, visual=True, player_states=SEARCH)
    if not classic:
        if "integration.xaero.interaction" not in integration_exclusions(target):
            yield Scenario("gui.area-management", "从 Xaero 所选域名进入管理操作并取消", management,
                           requires=("xaeroworldmap",), visual=True, player_states=MANAGEMENT)
