"""从游戏窗口的真实控件进入域名面板，并核对可操作布局和玩家可观察的结果。"""
from collections import Counter
from contextlib import contextmanager
import json
from pathlib import Path
from zipfile import ZipFile

from command_coverage import is_classic
from gameplay_checks import Game, fresh_chat, plain, rectangle
from suite import GameUnavailable, Scenario
from targets import ROOT, version_tuple


# 冻结玩家应能访问的页面，运行时从实际列表取观察值，双向核对入口。
_SELECTION = "WizardSelectionListScreen"
_CONFIRM = "WizardConfirmScreen"
MODERN_ROUTES = {}
for names, classes in (
    ("help", ("HelpCommandScreen",)),
    ("boundviz", ("BoundVizScreen",)),
    ("debug", ("DebugScreen",)),
    ("language serverlanguage", (_SELECTION,)),
    ("on off reload firstdimname_skip", (_CONFIRM,)),
    ("frequency easyadd crosshairadd addarea firstdimname", ("WizardTextInputScreen",)),
    ("hintrender titlestyle titlesize replacesubtitlesize add settp check", ("WizardOptionScreen",)),
    ("replacesoundevent", ("SoundEventCategoryScreen",)),
    ("soundlevel", ("SoundLevelScreen",)),
    ("editviz", ("VizEditScreen",)),
    ("replacebutton", ("WaitingForKeyScreen",)),
    ("delete addsubtitle replacesubtitle deletesubtitle replacesubtitlecolor recolor rename "
     "replaceareagamemode applyurbanarea sethigh tcp udp dimensionalityname dimensionalitycolor "
     "expandarea shrinkarea dividearea addhint deletehint addsignature deletesignature", (_SELECTION, _CONFIRM)),
    # 夹具中有可选的域名和维度，收到服务端列表后才能验收该入口。
    ("adddescription replacedescription deletedescription adddimensionalitydescription "
     "replacedimensionalitydescription deletedimensionalitydescription", (_SELECTION,)),
):
    MODERN_ROUTES.update(dict.fromkeys(names.split(), classes))

_TITLE_KEYS = {"help": "commandui.help.title", "editviz": "vizedit.ui.title",
               "crosshairadd": "commandui.crosshairadd.name.title",
               "easyadd": "commandui.easyadd.name.title", "addarea": "commandui.easyadd.name.title"}
OLDER_CLASSIC_ROUTES = (set(MODERN_ROUTES) - {"addarea", "crosshairadd"}) | {"approval"}
CLASSIC_ROUTES = OLDER_CLASSIC_ROUTES | {"addarea", "description", "crosshairadd"}
_PANEL, _LIST = "CommandPanelScreen", "CommandListScreen"
_CLASSIC_MENUS = {"LegacyMenuScreen", "CommandMenu"}


def has_older_classic_menu(release):
    if release is None:
        return False
    with ZipFile(release) as jar:
        members = set(jar.namelist())
        return ("areahint/classic/ClassicMenu.class" in members
                and "areahint/classic/ClassicMenuFlow.class" not in members
                and "areahint/classic/ClassicAreaTree.class" not in members)


def expected_routes(target, release=None):
    if not is_classic(target):
        return set(MODERN_ROUTES)
    if has_older_classic_menu(release):
        return set(OLDER_CLASSIC_ROUTES)
    return set(CLASSIC_ROUTES)


def inventory_delta(expected, actual):
    counts = Counter(actual)
    return {"missing": sorted(expected - counts.keys()), "unexpected": sorted(counts.keys() - expected),
            "duplicate": sorted(key for key, count in counts.items() if count > 1)}


def layout_errors(view, complete_labels=False):
    """固定控件应在视口中可命中；滚动列表边缘可以出现尚未完全滚入的行。"""
    width, height = view["width"], view["height"]
    if min(width, height, view["framebufferWidth"], view["framebufferHeight"], view["guiScale"]) <= 0:
        return ["视口或 GUI 缩放无效"]
    errors = []
    for item in view["widgets"]:
        if item["kind"] not in {"button", "text"} or not item["visible"] or not item["enabled"] or item.get("inList"):
            continue
        x, y, w, h = (item[key] for key in ("x", "y", "width", "height"))
        name = item["text"] or item["id"]
        if w <= 0 or h <= 0 or min(x, y) < 0 or x + w > width or y + h > height:
            errors.append(f"{name} 的矩形 {(x,y,w,h)} 超出 {width}×{height}")
        elif not item["hit"]:
            errors.append(f"{name} 的中心不能命中该可用控件")
        if complete_labels and item["kind"] == "button" and item.get("textWidth", 0) > w - 2:
            errors.append(f"{name} 的文字宽 {item['textWidth']} 大于控件可用宽 {w-2}")
    return errors


def _short(view):
    return (view.get("screenClass") or "").rsplit(".", 1)[-1].rsplit("$", 1)[-1]


def _actionable(view, kind=None):
    return [w for w in view["widgets"] if w["visible"] and w["enabled"] and w["hit"]
            and (kind is None or w["kind"] == kind)]


def label_ink_errors(buttons, frames):
    expected = {w["id"]: w["text"] for w in buttons}
    observed = {w["id"]: w for w in frames}
    if expected.keys() != observed.keys():
        return ["截图中未量取全部固定按钮的标签笔画"]
    errors = []
    for ident, label in expected.items():
        ink = observed[ident]
        sx, sy = ink["scaleX"], ink["scaleY"]
        if (sx <= 0 or sy <= 0 or ink["inkPixels"] < 4 * sx * sy
                or ink["glyphRows"] < 3 * sy or ink["glyphColumns"] < 3 * sx
                or len(label.strip()) > 1 and ink["maxRuns"] < 2):
            errors.append(f"{label!r} 中央未画出可辨识的亮暗笔画：{ink}")
    return errors


class Gui:
    def __init__(self, ctx):
        self.ctx = ctx
        self.game = Game(ctx)
        self.classic = self.game.classic
        self.paged = self.classic and version_tuple(ctx.target.mc) >= (1, 14)
        self.expected_routes = expected_routes(ctx.target, getattr(ctx, "release", None))
        self.flow = self.classic and "description" in self.expected_routes
        self.evidence = ctx.visual_evidence
        self.evidence.update(screenshots=[], pageCaptures={}, layoutScreens=[], checks=[], observedRoutes={})
        lang = self.game.config().get("language", "zh_cn")
        directory = ROOT / "src/main/resources/assets/areas-hint/lang"
        self.labels = json.loads((directory / "en_us.json").read_text("utf-8"))
        if (directory / (lang + ".json")).is_file():
            self.labels.update(json.loads((directory / (lang + ".json")).read_text("utf-8")))

    def call(self, action, **fields):
        return self.ctx.call("ui", action=action, **fields)

    def snapshot(self):
        return self.call("snapshot")

    def wait_view(self, test, message, timeout=6):
        def matches():
            view = self.snapshot()
            if view.get("classicReady") is False:
                return None
            return view if test(view) else None
        return self.ctx.wait(matches, message, timeout)

    def screen(self, *classes):
        return self.wait_view(lambda v: _short(v) in classes, "等待界面 " + "/".join(classes))

    def validate(self, view, *, full_labels=False):
        errors = layout_errors(view, full_labels)
        if errors:
            raise AssertionError("；".join(errors[:8]))
        if not _actionable(view):
            raise AssertionError(f"{view['screenClass']} 没有可命中的控件")
        if view["screenClass"] not in self.evidence["layoutScreens"]:
            self.evidence["layoutScreens"].append(view["screenClass"])
        return {"screen": view["screenClass"], "title": plain(view["title"]),
                "width": view["width"], "height": view["height"],
                "visibleControls": len(_actionable(view))}

    def capture(self, label, view):
        name = self.ctx.case_id.replace(".", "-") + "-" + label
        def same_page(current):
            # 经典主面板的各个子页面共用同一 Screen 类，核对本页实例和筛选文字。
            return all(current.get(key) == view.get(key) for key in ("screenClass", "classicPage", "classicText"))
        self.game.ticks(2)
        assert same_page(self.snapshot()), "截图前界面或搜索条件发生变化"
        self.ctx.call("screenshot", name=name)
        path = self.ctx.channel / "evidence" / (name + ".png")
        self.ctx.wait(lambda: path.is_file() and path.stat().st_size > 32, "写入 " + name)
        if view.get("classicFlow"):
            assert same_page(self.snapshot()), "写入截图期间进入了其他经典子页面"
        self.evidence["screenshots"].append(name + ".png")
        self.evidence["pageCaptures"][name + ".png"] = view.get("screenClass")
        if _short(view) in {_PANEL, _CONFIRM, "WizardTextInputScreen"}:
            buttons = [w for w in _actionable(view, "button") if w["text"] and not w.get("inList")]
            if not buttons or any(w.get("textWidth", 0) <= 0 for w in buttons):
                raise AssertionError("无法测量该页面的固定按钮文字")
            sample = self.call("buttonInk", frame=name, guiWidth=view["width"], guiHeight=view["height"],
                               widgets=[{k: w[k] for k in ("id", "x", "y", "width", "height", "textWidth")}
                                        for w in buttons])
            if (sample["width"], sample["height"]) != (view["framebufferWidth"], view["framebufferHeight"]):
                raise AssertionError("量取按钮文字时视口尺寸已变")
            errors = label_ink_errors(buttons, sample["buttons"])
            names = {w["id"]: w["text"] for w in buttons}
            self.evidence.setdefault("buttonLabels", {})[name + ".png"] = [
                dict(item, text=names.get(item["id"], "")) for item in sample["buttons"]]
            if errors:
                raise AssertionError("；".join(errors))
            metric = "实际界面截图中固定按钮中央存在多行、多列对比笔画"
            if metric not in self.evidence["checks"]:
                self.evidence["checks"].append(metric)
        return name + ".png"

    def click(self, item):
        if not (item["enabled"] and item["visible"] and item["hit"]):
            raise AssertionError(f"控件不能从屏幕坐标操作：{item['text'] or item['id']}")
        self.call("click", widgetId=item["id"])

    def label_button(self, view, key):
        label = self.labels[key]
        matches = [w for w in _actionable(view, "button") if plain(w["text"]) == label]
        if len(matches) != 1:
            labels = [w["text"] for w in _actionable(view, "button")]
            raise AssertionError(f"需要一个可点击的 {label!r}，实际为 {labels}")
        return matches[0]

    def edit(self, view, text):
        fields = _actionable(view, "text")
        if len(fields) != 1:
            raise AssertionError(f"{view['title']} 应有一个可输入的文本框，实际 {len(fields)}")
        self.click(fields[0])
        self.call("clear")
        if text:
            self.call("text", text=str(text))
        self.wait_view(lambda v: any(w.get("value") == text for w in _actionable(v, "text")), f"文本框显示 {text!r}")

    def leave(self):
        # Esc 交还给业务界面，以便录点、描述编辑等会话执行自己的取消逻辑。
        for _ in range(5):
            if not self.game.state().get("screen"):
                return
            self.call("back")
            self.game.ticks(2)
        if self.game.state().get("screen"):
            raise AssertionError("从 GUI 逐层返回后仍未回到世界")

    def panel(self):
        if self.classic and not self.paged:
            self.ctx.command("areahint")
            return self.screen(*_CLASSIC_MENUS)
        # 经典 1.14/1.16 的无参指令输出帮助，双列图形面板由长按绑定键进入。
        panel = "CommandMenu" if self.paged else _PANEL
        self.ctx.call("key", name="bound", down=True)
        try:
            self.ctx.wait(lambda: self.game.state().get("screen") == panel, "从游戏中长按绑定键打开主面板")
        finally:
            self.ctx.call("key", name="bound", down=False)
        return self.screen(panel)

    def menu(self):
        self.leave()
        view = self.panel()
        if self.classic and not self.flow:
            return view
        self.click(self.label_button(view, "commandui.button.commands"))
        if self.flow:
            return self.wait_view(lambda v: v.get("inventoryComplete") and v.get("classicReady")
                                   and not v.get("classicPolicyPending")
                                   and v.get("title") == self.labels["commandui.commands.title"],
                                  "经典命令列表已完成绘制")
        return self.screen(_LIST)

    def page_next(self, view):
        if self.paged and not self.flow:
            candidates = [w for w in _actionable(view, "button") if w["text"] == ">"]
            if len(candidates) != 1:
                raise AssertionError("经典菜单的翻页按钮不可用")
            self.click(candidates[0])
        else:
            lists = [w for w in view["widgets"] if w["kind"] == "list" and w["visible"]]
            if lists:
                rect = lists[0]
                x = rect["x"] + rect["width"] // 2
                y = rect["y"] + rect["height"] // 2
            else:
                x, y = view["width"] // 2, view["height"] // 2
            self.call("scroll", x=x, y=y, amount=-4)
        self.game.ticks(3)
        return self.snapshot()

    def buttons(self, view):
        return {w["commandId"]: w for w in _actionable(view) if w.get("commandId")}

    def inventory(self, view, expected):
        if view.get("inventoryComplete"):
            if "commandIds" not in view:
                raise AssertionError("完整菜单快照缺少真实条目")
            return view["commandIds"]
        found, pages = set(), []
        for _ in range(len(expected) + 2):
            page = [w["commandId"] for w in _actionable(view) if w.get("commandId")]
            pages.extend(page)
            visible = set(page)
            found.update(visible)
            next_view = self.page_next(view)
            if set(self.buttons(next_view)) == visible:
                return pages if self.paged and not self.flow else sorted(found)
            view = next_view
        raise AssertionError("菜单翻页没有到达末尾")

    def route(self, name):
        view = self.menu()
        if self.paged and not self.flow:
            for _ in range(len(self.expected_routes)):
                if name in self.buttons(view):
                    break
                next_view = self.page_next(view)
                if set(self.buttons(next_view)) == set(self.buttons(view)):
                    break
                view = next_view
        else:
            self.edit(view, name)
            if self.flow:
                view = self.wait_view(lambda v: v.get("classicText") == name and name in v["commandIds"],
                                      f"经典搜索结果中包含 {name}")
                # 经典版按注册顺序做模糊过滤，完全匹配的命令也可能需要再翻页。
                for _ in range(len(view["commandIds"])):
                    if name in self.buttons(view):
                        break
                    offset = view["classicOffset"]
                    self.click(next(w for w in _actionable(view, "button") if w["text"] == "›"))
                    self.game.ticks(2)
                    view = self.snapshot()
                    if offset == view["classicOffset"]:
                        break
            else:
                view = self.wait_view(lambda v: name in self.buttons(v), f"搜索后显示 {name} 的可点击项")
        item = self.buttons(view).get(name)
        if item is None:
            raise AssertionError(f"列表中没有可点击的 {name}")
        trace = self.evidence["observedRoutes"].get(name)
        if trace is not None:
            trace["sourceButton"] = {field: item.get(field) for field in
                                     ("text", "x", "y", "width", "height", "textWidth", "fullyVisible")}
            if item.get("textWidth", 0) > item["width"] - 2:
                self.evidence.setdefault("labelsWiderThanButton", []).append(name)
        if item.get("fullyVisible") is False:
            raise AssertionError(f"{name} 的入口按钮在选中时没有完整进入视口")
        previous_chat = self.game.state().get("chat", []) if self.paged and not self.flow and name == "approval" else []
        old_page = view.get("classicPage")
        self.click(item)
        if self.flow:
            return self.flow_destination(name, old_page)
        if self.classic:
            if self.paged and name == "approval":
                # 这代面板直接请求审批列表，空列表时结果在聊天 HUD。
                self.screen("")
                self.ctx.wait(lambda: any(relevant in plain(s).lower() for s in
                              fresh_chat(previous_chat, self.game.state().get("chat", []))
                              for relevant in ("approval", "request", "审批", "申请")), "审批入口显示新的列表结果")
                return self.snapshot()
            return self.wait_view(lambda v: v.get("classicCommand") == name and bool(self.classic_options(v, name)),
                                  f"进入 {name} 的实际参数菜单")
        title = self.labels[_TITLE_KEYS.get(name, "commandui." + name + ".title")]
        return self.wait_view(lambda v: _short(v) in MODERN_ROUTES[name] and plain(v["title"]) == title,
                              f"{name} 应显示 {title}，页面类型 {MODERN_ROUTES[name]}")

    def flow_destination(self, name, old_page):
        if name in {"easyadd", "addarea", "crosshairadd"}:
            return self.wait_view(lambda v: _short(v) in {"LegacyEasyAddScreen", "EasyAddScreen"}
                                  and v.get("classicEasyAddStep") == "NAME"
                                  and _actionable(v, "text") and _actionable(v, "button"),
                                  f"{name} 进入能填写域名的第一个创建步骤")
        if name == "editviz":
            view = self.screen("LegacyEditorScreen", "EditorScreen")
            if _short(view) == "LegacyEditorScreen":
                if self.ctx.call("area-gui")["page"] == "GRID":
                    # 经典画布第一行的第二项打开域名树；实际搜索结果验证坐标命中。
                    cell = (view["width"] - 10) // 4
                    self.call("click", x=5 + cell + cell//2, y=24)
                view = self.wait_view(lambda v: _short(v) == "LegacyEditorScreen" and _actionable(v, "text"),
                                      "从经典编辑器画布打开域名树搜索框")
                self.edit(view, "IngameTown")
                self.ctx.wait(lambda: any(r["name"] == "IngameTown" for r in self.ctx.call("area-gui").get("rows", ())),
                              "通过编辑器入口检索到独立测试世界的 IngameTown")
                view = self.snapshot()
            return view
        if name == "description":
            return self.screen("GuiScreenBook", "ReadBookScreen", "BookViewScreen")
        keys = {
            "approval": "approval.ui.requests", "help": "commandui.help.title",
            "frequency": "screen.areahint.config.frequency", "settp": "screen.areahint.config.teleport_format",
            "hintrender": "screen.areahint.config.hint_render", "titlestyle": "screen.areahint.config.title_style",
            "titlesize": "screen.areahint.config.title_size", "replacesubtitlesize": "screen.areahint.config.subtitle_size",
            "replacebutton": "screen.areahint.config.record_key", "language": "screen.areahint.config.language",
            "soundlevel": "screen.areahint.config.sound_level", "replacesoundevent": "screen.areahint.config.sound_event",
        }
        key = keys.get(name, f"commandui.{name}.title")
        expected = plain(self.labels.get(key, name))
        return self.wait_view(lambda v: v.get("classicFlow") and v.get("classicPage") != old_page
                              and plain(v["title"]) == expected and bool(_actionable(v, "button")),
                              f"{name} 实际打开标题为 {expected!r} 的经典页面")

    def classic_options(self, view, name):
        prefix = "/areahint " + name
        return [w for w in _actionable(view) if plain(w.get("command", w["text"])) == prefix
                or plain(w.get("command", w["text"])).startswith(prefix + " ")]


@contextmanager
def session(ctx):
    ui = Gui(ctx)
    old = None
    error = None
    try:
        if not ui.classic:
            # 默认 X 在部分客户端与原版工具栏冲突，入口遍历使用正式改键流程绑定 V。
            old = ui.game.bound_letter()
            if old != "v":
                ui.game.bind("v")
        yield ui
    except Exception as exc:
        error = exc
        raise
    finally:
        try:
            try:
                ui.leave()
            finally:
                if old and old != "v":
                    ui.game.bind(old)
        except Exception as cleanup:
            if error is None:
                raise
            error.add_note(f"恢复 GUI 测试输入失败：{cleanup}")


@contextmanager
def subtitle_fixture(ui):
    # 删除副字幕与修改颜色的入口仅向有副字幕的域名提供候选项。
    name = "QaGuiSubtitle"
    game = ui.game
    if game.area(name):
        raise AssertionError(f"测试域名 {name} 在本轮开始前已存在")
    game.add(rectangle(name, 104, 104, 8, subtitle="UI fixture", subtitlecolor="#55FF55"))
    try:
        yield
    finally:
        ui.leave()
        game.step("delete")
        game.step("delete select " + name)
        game.cmd("delete confirm")
        game.wait(lambda: game.area(name) is None, "移除测试用副字幕域名")


def command_entries(ctx):
    with session(ctx) as ui, subtitle_fixture(ui):
        expected = ui.expected_routes
        view = ui.menu()
        rows = ui.evidence["observedRoutes"]
        ui.evidence["expectedRoutes"] = sorted(expected)
        ui.evidence["unverifiedStates"] = ["各入口后续的所有分支、文本排版与提示框美观度"]
        ui.capture("list", view)
        observed = ui.inventory(view, expected)
        diff = inventory_delta(expected, observed)
        ui.evidence["inventory"] = {"observed": sorted(observed), **diff}
        ui.evidence["checks"].append("实际菜单条目与独立预期双向对账")
        # 新一代编辑别名和读描述的独立窗口先验收，长列表后续失败时仍会保留这两个实际结果。
        for name in sorted(expected, key=lambda n: (n not in {"addarea", "description"}, n)):
            entry = rows[name] = {"level": "entry", "status": "not_run"}
            if name in diff["missing"]:
                continue
            try:
                view = ui.route(name)
                entry["screen"] = view.get("screenClass")
                entry["screenshot"] = ui.capture(name, view)
                if view.get("screenClass"):
                    entry.update(ui.validate(view))
                entry["status"] = "passed"
            except GameUnavailable:
                raise
            except Exception as exc:
                entry.update(status="failed", detail=str(exc))
                try:
                    failed = ui.snapshot()
                    entry["observedScreen"] = failed.get("screenClass")
                    entry["evidence"] = ui.capture(name + "-failure", failed)
                except Exception as evidence_error:
                    entry["evidenceError"] = str(evidence_error)
        ui.evidence["checks"].append("逐入口真实点击、目标页面或子选项、固定控件边界及命中")
        failures = [name for name, row in rows.items() if row["status"] != "passed"]
        if any(diff.values()) or failures:
            raise AssertionError(f"菜单差异 {diff}，未通过的图形入口 {failures}")


def _classic_select(ui, view, name, value=""):
    command = ("/areahint " + name + " " + value).strip()
    matches = [w for w in ui.classic_options(view, name) if plain(w.get("command", w["text"])) == command]
    if len(matches) != 1:
        raise AssertionError(f"需要一个菜单项 {command}，实际为 {[w['text'] for w in view['widgets']]}")
    ui.click(matches[0])
    if ui.paged:
        # 中代 Forge 先用所选参数预填聊天栏，由玩家按回车提交。
        ui.wait_view(lambda v: "Chat" in _short(v) or "chat" in _short(v).lower(), "进入预填的聊天界面")
        ui.call("enter")


def frequency(ctx):
    with session(ctx) as ui:
        old = ui.game.config().get("frequency", 1)
        new = 10 if old != 10 else 5
        def change(value, save):
            view = ui.route("frequency")
            ui.validate(view, full_labels=not ui.classic)
            if ui.flow:
                ui.edit(view, f"{value:g}")
                ui.click(ui.label_button(ui.snapshot(), "commandui.button.confirm" if save else "commandui.button.back"))
            elif ui.classic:
                if save:
                    _classic_select(ui, view, "frequency", f"{value:g}")
                else:
                    ui.call("back")
            else:
                ui.edit(view, str(value))
                ui.click(ui.label_button(ui.snapshot(), "commandui.button.next" if save else "commandui.button.cancel"))
        try:
            view = ui.route("frequency")
            ui.capture("input", view)
            if not ui.classic:
                ui.edit(view, "99")
                ui.click(ui.label_button(ui.snapshot(), "commandui.button.next"))
                view = ui.wait_view(lambda v: _short(v) == "WizardTextInputScreen" and
                                    any(w.get("value") != "99" for w in _actionable(v, "text")),
                                    "越界输入提交后向导重新显示有效频率")
                ui.capture("invalid", view)
                assert ui.game.config().get("frequency", 1) == old, "错误输入不应改变配置"
                ui.evidence["checks"].append("越界输入重新显示向导且原配置保留")
            change(new, False)
            ui.game.ticks(3)
            assert ui.game.config().get("frequency", 1) == old, "取消后原频率应保留"
            change(new, True)
            ui.ctx.wait(lambda: ui.game.config().get("frequency") == new, "从 GUI 保存的频率写入个人配置")
            ui.evidence["checks"].append("真实菜单修改频率、取消不写盘、提交后持久化")
        finally:
            if ui.game.config().get("frequency", 1) != old:
                if ui.classic and old not in (1, 5, 10, 20, 60):
                    ui.ctx.command(f"areahint frequency {old}")
                else:
                    change(old, True)
                ui.ctx.wait(lambda: ui.game.config().get("frequency", 1) == old, "恢复原频率")


def confirmation(ctx):
    with session(ctx) as ui:
        old = ui.game.config().get("enabled", True)
        change = "off" if old else "on"
        restore = "on" if old else "off"
        def submit(name, confirm):
            view = ui.route(name)
            if ui.flow:
                ui.click(ui.label_button(view, "commandui.button.confirm" if confirm else "commandui.button.cancel"))
            elif ui.classic:
                if confirm:
                    _classic_select(ui, view, name)
                else:
                    ui.call("back")
            else:
                ui.validate(view, full_labels=True)
                key = "commandui." + name + ".confirm" if confirm else "commandui.button.cancel"
                ui.click(ui.label_button(view, key))
        try:
            view = ui.route(change)
            ui.capture("before", view)
            submit(change, False)
            ui.game.ticks(3)
            assert ui.game.config().get("enabled", True) is old, "取消时域名显示状态被修改"
            submit(change, True)
            wanted = not old
            ui.ctx.wait(lambda: ui.game.config().get("enabled") is wanted, "图形确认后切换启用状态")
            ui.evidence["checks"].append("取消与确认两条图形路径的配置副作用")
        finally:
            if ui.game.config().get("enabled", True) is not old:
                submit(restore, True)
                ui.ctx.wait(lambda: ui.game.config().get("enabled") is old, "恢复本轮原状态")


def _settings_draft(ui, panel):
    old = ui.game.config().get("enabled", True)
    def change(view, save):
        before = ui.game.config().get("enabled", True)
        ui.click(ui.label_button(view, "commandui.button.settings"))
        page = ui.screen("AreasHintConfigScreen")
        ui.validate(page)
        label = ui.labels["screen.areahint.config.value." + ("on" if before else "off")]
        candidates = [w for w in _actionable(page, "button") if w.get("inList") and plain(w["text"]) == label]
        assert candidates, f"设置首页的启用开关 {label!r} 不可用"
        primary = min(candidates, key=lambda w: w["y"])
        ui.click(primary)
        changed_text = ui.labels["screen.areahint.config.value." + ("off" if before else "on")]
        page = ui.wait_view(lambda v: any(w["id"] == primary["id"] and plain(w["text"]) == changed_text
                                          for w in _actionable(v, "button")), "设置草稿中的开关显示已改变")
        assert ui.game.config().get("enabled", True) is before, "按完成前，设置草稿已经写入配置"
        if not save:
            ui.capture("settings-draft", page)
        footer = ui.label_button(page, "screen.areahint.config." + ("done" if save else "cancel"))
        ui.click(footer)
        try:
            view = ui.screen(_PANEL)
        except AssertionError as error:
            after = ui.snapshot()
            old_labels = {w["id"]: w["text"] for w in page["widgets"]}
            changed = [[old_labels[w["id"]], w["text"]] for w in after["widgets"]
                       if w["id"] in old_labels and old_labels[w["id"]] != w["text"]]
            ui.evidence["unexpectedClick"] = {"button": footer["text"], "x": footer["clickX"], "y": footer["clickY"],
                                              "screen": after.get("screenClass"), "changedLabels": changed}
            ui.capture("settings-unexpected-click", after)
            raise AssertionError(f"点击 {footer['text']} 中心 ({footer['clickX']}, {footer['clickY']}) "
                                 f"后未返回主面板，实际页面 {_short(after)}，其他控件变化 {changed}") from error
        expected = not before if save else before
        ui.ctx.wait(lambda: ui.game.config().get("enabled", True) is expected, "设置页离开后的正式启用值正确")
        return view
    try:
        panel = change(panel, False)
        panel = change(panel, True)
    finally:
        if ui.game.config().get("enabled", True) is not old:
            ui.leave()
            panel = change(ui.panel(), True)
    ui.evidence["checks"].append("设置页草稿切换、取消、保存及恢复后的持久化启用状态")
    return panel


def settings_draft(ctx):
    with session(ctx) as ui:
        panel = ui.panel()
        ui.capture("main", panel)
        _settings_draft(ui, panel)


def title_font(ctx):
    from hud_cases import _capture, _hold
    sample = next((Path(s) for s in ("C:/Windows/Fonts/georgiab.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf",
                                      "/System/Library/Fonts/Supplemental/Georgia Bold.ttf") if Path(s).is_file()), None)
    if sample is None:
        raise GameUnavailable("缺少本机测试用 TTF 字体")
    target = Path(ctx.game_dir) / "areas-hint" / "title-font.ttf"
    assert not target.exists(), "本用例只使用无预设字体的独立实例"
    (ctx.channel / "title-sample.ttf").write_bytes(sample.read_bytes())
    with session(ctx) as ui:
        def settings():
            ui.click(ui.label_button(ui.panel(), "commandui.button.settings"))
            screen = ui.screen("AreasHintConfigScreen")
            for _ in range(12):
                if any(w.get("inList") and plain(w["text"]) in {ui.labels["screen.areahint.config.font.drop"],
                       ui.labels["screen.areahint.config.font.reset"]} for w in _actionable(screen, "button")):
                    return screen
                screen = ui.page_next(screen)
            raise AssertionError("配置面板缺少标题字体按钮")

        def finish(screen, action):
            ui.click(ui.label_button(screen, "screen.areahint.config." + action))
            ui.screen(_PANEL)
            ui.leave()

        for action in ("cancel", "done"):
            screen = settings()
            ui.capture("default-" + action, screen)
            ui.call("drop-title-font")
            screen = ui.snapshot()
            assert not target.exists()
            ui.capture("preview-" + action, screen)
            finish(screen, action)
            assert target.exists() == (action == "done")
        assert target.read_bytes() == sample.read_bytes()
        game = ui.game
        game.place(201.5, 16.5)
        game.call("look", yaw=0.0, pitch=85.0)
        title = "Area 123 域名"
        game.add(rectangle("QaTitleFont", 206, 12, 8, surfacename=title, color="#55FFFF",
                           subtitle="North 北方/nSouth 南方", subtitlecolor="#FF55FF"))
        game.place(209.5, 16.5)
        _hold(game, game.config().get("hintRender", "OpenGL").lower(), title)
        game.call("hud", action="clear-chat")
        _capture(ctx, "mixed")
        screen = settings()
        ui.click(ui.label_button(screen, "screen.areahint.config.font.reset"))
        assert target.exists()
        finish(ui.snapshot(), "done")
        assert not target.exists()
        ui.evidence["checks"].extend(["拖入预览与取消", "保存 TTF", "显示中英混排标题和两行副字幕", "恢复默认字体"])


def _open_title_editor(ui):
    ui.click(ui.label_button(ui.panel(), "commandui.button.settings"))
    page = ui.screen("AreasHintConfigScreen")
    key = "areahint.title_editor.title"
    for _ in range(12):
        if any(plain(w["text"]) == ui.labels[key] for w in _actionable(page, "button")):
            ui.click(ui.label_button(page, key))
            view = ui.wait_view(lambda v: _short(v) == "TitleEditorScreen" and _actionable(v),
                                "从设置打开跳字编辑器并绘制第一帧")
            ui.validate(view)
            return view
        page = ui.page_next(page)
    raise AssertionError("配置面板缺少跳字编辑器入口")


def _title_control(ui, name):
    def find(view):
        return [w for w in _actionable(view) if w.get("editorId") == name]
    view = ui.wait_view(find, f"等待跳字编辑器控件 {name}")
    matches = find(view)
    assert len(matches) == 1, f"找不到唯一的跳字编辑器控件 {name}"
    return matches[0]


def _check_title_scene(ui, reference):
    """用控件切换全屏实景、隐藏工具栏，核对游戏原帧与可用的读回路径。"""
    from title_art_cases import _argb
    import numpy as np

    def click(name):
        ui.click(_title_control(ui, name))

    def ground(shot):
        # 左上角避开聊天栏、标题和新手提示，按帧缓冲比例取样。
        view = ui.snapshot()
        fw, fh = view["framebufferWidth"], view["framebufferHeight"]
        block = _argb(ui.ctx, fw // 32, fh // 8, min(144, fw // 8), min(100, fh // 7),
                      frame=shot)[:, :, 1:].astype(float)
        assert np.ptp(block) > 10, f"{shot} 未呈现地面细节"
        return block.mean(axis=2)

    baseline = ground(reference)
    for background in ("scene_live", "scene_freeze"):
        click("scene_menu")
        click(background)
        if background == "scene_freeze" and version_tuple(ui.ctx.target.mc) >= (1, 21, 6):
            # 延迟提交的宿主没有同步取帧，选项应留在背景页，仍可改用棋盘格。
            click("scene_grid")
            ui.evidence["checks"].append("无法同步采集时仍可切换棋盘格")
            break
        click("scene_clean")
        clean = ui.wait_view(lambda v: any(w.get("editorId") == "scene_restore" for w in _actionable(v)),
                             "全屏隐藏控件")
        assert not any(w.get("editorId") == "collapse" for w in _actionable(clean))
        sample = ground(ui.capture(background, clean))
        click("scene_restore")
        difference = float(np.abs(sample - baseline).mean())
        ui.evidence.setdefault("sceneDifferences", {})[background] = difference
        assert difference < 20, f"{background} 地面亮度或朝向异常 {difference}"
    click("scene_menu")
    click("scene_solid")
    ui.evidence["checks"].append("示例文字与场景背景独立切换，隐藏控件后与游戏原帧核对地面")


def title_editor(ctx):
    import time
    from hud_cases import TITLE, SUBTITLE, _after_fade, _capture, _hold, _set_option, layout_errors as hud_errors

    with session(ctx) as ui:
        game = ui.game
        original = game.config()
        assert not original.get("titleProject"), "跳字编辑用例需要尚未启用工程的测试实例"
        initial = (original.get("titleSize", "medium"), original.get("subtitlesize", "auto"))
        timing = {"enterMs": 500, "holdMs": 5000, "exitMs": 300}

        def open_editor():
            return _open_title_editor(ui)

        def control(name):
            return _title_control(ui, name)

        def finish(name):
            ui.click(control(name))
            ui.screen("AreasHintConfigScreen")
            ui.leave()

        def check_draft(view, hold_ms, sizes):
            assert (view["enterMs"], view["holdMs"], view["exitMs"]) == (500, hold_ms, 300)
            assert (view["titleSize"], view["subtitleSize"]) == sizes

        def edit():
            for name, value in (("main", "1.75"), ("sub", "1.25"), ("hold", "100")):
                ui.click(control(name))
                ui.call("text", text=value)
                ui.call("enter")
            check_draft(ui.snapshot(), 5000, ("custom:1.75", "custom:1.25"))

        try:
            game.place(228.5, 16.5)
            game.call("look", yaw=0.0, pitch=85.0)
            game.add(rectangle("QaTitleEditor", 232, 12, 8, surfacename=TITLE, color="#55FFFF",
                               subtitle="\n".join(SUBTITLE), subtitlecolor="#FF55FF"))
            game.place(235.5, 16.5)
            mode = game.config().get("hintRender", "OpenGL").lower()
            _hold(game, mode, TITLE)
            check_scene = ctx.target.loader == "fabric" and ctx.target.mc in ("1.20.4", "26.3") and mode == "opengl"
            reference = _capture(ctx, "scene-reference") + ".png" if check_scene else None
            check_draft(open_editor(), 3000, initial)
            edit()
            ui.click(control("source"))
            ui.capture("canvas-sample", ui.snapshot())
            ui.click(control("expand"))
            expanded = ui.wait_view(lambda v: any(w.get("editorId") == "collapse" for w in _actionable(v)),
                                    "切换全屏示例预览")
            ui.validate(expanded)
            ui.capture("sample", expanded)
            if reference:
                _check_title_scene(ui, reference)
            ui.click(control("collapse"))
            ui.wait_view(lambda v: any(w.get("editorId") == "source" for w in _actionable(v)), "返回原画布")
            ui.click(control("source"))
            check_draft(ui.snapshot(), 5000, ("custom:1.75", "custom:1.25"))
            ui.click(control("enter+"))
            ui.click(control("exit-"))
            adjusted = ui.snapshot()
            assert (adjusted["enterMs"], adjusted["exitMs"]) == (550, 250)
            ui.click(control("enter-"))
            ui.click(control("exit+"))
            ui.click(control("play"))
            ui.wait_view(lambda v: v["playing"] and v["positionMs"] > 200, "试播时播放头前进")
            ui.click(control("play"))
            paused = ui.snapshot()
            assert not paused["playing"]
            ui.capture("pause", paused)
            assert ui.snapshot()["positionMs"] == paused["positionMs"], "暂停后播放头继续前进"
            track = control("track")
            frames = []
            for tick in (70, 110, 116):
                x = track["x"] + round((track["width"] - 1) * tick / 116)
                assert ui.call("drag-title-head", start=track["x"], end=x, y=track["clickY"])
                view = ui.snapshot()
                assert not view["playing"] and view["positionMs"] == tick * 50, f"无法定位第 {tick} 刻"
                frames.append(ui.capture(f"tick-{tick}", view))
            # 用结束后的两帧作背景，验证实际画布上当前域名的青色标题和两行粉色副字幕。
            frames.append(ui.capture("ended", ui.snapshot()))
            preview = ui.evidence["preview"] = ctx.call("hud", action="measure", frames=frames)
            assert len(preview["title"]) == 1 and len(preview["subtitle"]) == 2, f"画布跳字不完整：{preview}"
            for tick, shot in zip((70, 110, 116), frames):
                ctx.record_player_state(f"title.tick-{tick}", shot)
            ui.click(control("cancel"))
            finish("project_discard")
            assert game.config() == original, "试播或取消改写了个人配置"
            cancelled = open_editor()
            check_draft(cancelled, 3000, initial)
            ctx.record_player_state("title.cancelled", ui.capture("cancelled", cancelled))
            ui.evidence["checks"].append("主副字号、三段时长、试播暂停、拖动至第 70/110/116 刻、取消不写盘")
            edit()
            finish("apply")
            assert game.config()["titleProject"]["timing"] == timing
            reopened = open_editor()
            check_draft(reopened, 5000, ("custom:1.75", "custom:1.25"))
            ctx.record_player_state("title.applied", ui.capture("reopened", reopened))
            finish("cancel")
            # 旧指令修改公共字号后，使用和 HUD 基线相同的独立字形断言。
            _set_option(game, "titlesize", "titleSize", "medium")
            _set_option(game, "replacesubtitlesize", "subtitlesize", "small")
            assert game.config()["titleProject"]["timing"] == timing
            ui.evidence["checks"].append("应用并重开后仍有新字号和时长，原字号指令保留工程")
            game.place(228.5, 16.5)
            game.wait(lambda: (name := game.state().get("title")) and plain(name) != TITLE, "离开测试域名后出现维度标题")
            game.call("look", yaw=0.0, pitch=85.0)
            game.place(235.5, 16.5)
            _hold(game, mode, TITLE)
            stable = time.monotonic()
            game.call("hud", action="clear-chat")
            first = _capture(ctx, "editor-stable")
            # 原动画总计仅 3.8 秒，延长后的两行副字幕应在 4 秒后仍完整可见。
            game.wait(lambda: time.monotonic() - stable >= 4, "越过原跳字结束时刻")
            second = _capture(ctx, "editor-extended")
            faded = _after_fade(game, mode)
            measurement = ctx.call("hud", action="measure", frames=[first, second, *faded])
            viewport = ctx.call("hud", action="font")
            viewport.update(guiWidth=ctx.viewport["width"], guiHeight=ctx.viewport["height"])
            ui.evidence.update(measurement=measurement, viewport=viewport)
            errors = hud_errors(viewport, measurement)
            assert not errors, " / ".join(errors)
            ctx.record_player_state("title.extended-hud", second + ".png")
            ui.evidence["checks"].append("进入域名 4 秒后仍有主标题和两行副字幕，随后自然淡出")
        finally:
            ui.leave()
            if game.config().get("titleProject"):
                open_editor()
                ui.click(control("reset"))
                finish("apply")
                assert not game.config().get("titleProject"), "恢复默认时长后仍在使用跳字工程"
            _set_option(game, "titlesize", "titleSize", initial[0])
            _set_option(game, "replacesubtitlesize", "subtitlesize", initial[1])


def _check_rule_ink(masks, expected, scale):
    """上下顺序、颜色和行数均独立于编辑器工程，文字用原版动作栏的实际字形核对。"""
    from player_text import _match, _unpack

    observed = sorted([(line["bounds"][1], kind, line) for kind in ("title", "subtitle")
                       for line in masks[kind]], key=lambda item: item[0])
    assert len(observed) == len(expected), f"预期 {len(expected)} 行，实际 {len(observed)} 行"
    rows = []
    for (top, kind, line), text, samples in zip(observed, expected, masks["references"], strict=True):
        assert kind == ("subtitle" if text in ("往来皆是客", "桥东小径") else "title"), f"{text} 的图层颜色不符"
        assert not rows or top > rows[-1]["bounds"][3], f"{text} 与上一行重叠"
        assert len(samples) == 1, f"未分离出 {text} 的唯一原版参考"
        score = _match(_unpack(samples[0]), _unpack(line), 1 if scale <= 3 else 2)[0]
        assert score >= .88, f"{text} 与原版动作栏笔画的交并比只有 {score:.3f}"
        rows.append(dict(text=text, bounds=line["bounds"], score=round(score, 4)))
    return rows


def title_editor_rules(ctx):
    import time
    from hud_cases import _capture, _set_option

    with session(ctx) as ui:
        game = ui.game
        original = game.config()
        assert not original.get("titleProject"), "跳字规则用例需要无工程的独立测试实例"
        settings = (("titlesize", "titleSize", original.get("titleSize", "medium")),
                    ("replacesubtitlesize", "subtitlesize", original.get("subtitlesize", "auto")))
        gate = ["白鹭渡", "北门", "往来皆是客", "望川郡"]
        bridge = ["白鹭渡", "石桥", "望川郡"]
        east = ["白鹭渡", "石桥", "桥东小径", "望川郡"]

        def click(*names):
            for name in names:
                ui.click(_title_control(ui, name))

        def apply():
            click("apply")
            ui.screen("AreasHintConfigScreen")
            ui.leave()

        def arrive(name, x):
            game.place(x, 16.5)
            game.wait(lambda: game.state().get("area") == name, "客户端实际命中" + name)
            game.call("hud", action="clear-chat")
            game.ticks(12)

        def after_animation():
            deadline = time.monotonic() + 4
            game.wait(lambda: time.monotonic() >= deadline, "等待默认 76 刻跳字动画结束")

        def check(label, frames, expected, references):
            scale = round(ctx.viewport["guiScale"])
            masks = ctx.call("hud", action="text-ink", frames=frames,
                             references=[references[text] for text in expected], scale=scale)
            rows = _check_rule_ink(masks, expected, scale)
            ui.evidence[label] = dict(rows=rows, frames=frames)
            return [line["bounds"] for line in rows]

        try:
            # 对齐原版动作栏的 1 倍字号。上级也有副字幕，故意用于验证绝不补位。
            for command, key, _ in settings:
                _set_option(game, command, key, "small")
            game.close()
            game.place(248.5, 16.5)
            game.call("look", yaw=0.0, pitch=85.0)
            for name, parent, level, x, z, size, surface, sub in (
                    ("望川郡", None, 1, 252, 0, 32, None, None),
                    ("白鹭渡", "望川郡", 2, 254, 2, 28, None, None),
                    ("旧码头", "白鹭渡", 3, 256, 4, 24, None, "上级字幕"),
                    ("北门", "旧码头", 4, 258, 12, 8, None, "往来皆是客"),
                    ("石桥西", "旧码头", 4, 268, 14, 4, "石桥", None),
                    ("石桥东", "旧码头", 4, 274, 14, 4, "石桥", "桥东小径")):
                extra = dict(subtitle=sub, subtitlecolor="#FF55FF") if sub else {}
                game.add(rectangle(name, x, z, size, level=level, surfacename=surface, color="#55FFFF",
                                   **{"base-name": parent}, **extra))
            arrive("北门", 262.5)
            _open_title_editor(ui)
            click("tab_rules", "add_rule", "rule_level")
            ui.call("text", text="4")
            ui.call("enter")
            click("tab_layers", "layer_source+", "add_layer", "layer_n+", "layer_up", "layer_up",
                  "add_layer", "layer_source+")
            _title_control(ui, "layer_n")
            ui.validate(ui.snapshot())
            ui.capture("layers", ui.snapshot())
            # 用当前真实域名试播；从全屏预览的稳定帧和退场帧提取字形，不读取渲染器的目标值。
            click("tab_simulate", "trigger", "expand")
            _title_control(ui, "collapse")
            game.ticks(12)
            preview = [ui.capture("preview-" + str(i), ui.snapshot())[:-4] for i in (1, 2)]
            # 模拟结束会返回静帧，主动定位末尾才能取得空画布。
            track = _title_control(ui, "track")
            assert ui.call("drag-title-head", start=track["x"], end=track["x"] + track["width"] - 1,
                           y=track["clickY"])
            assert ui.snapshot()["positionMs"] == 3800
            preview.extend(ui.capture("ended-" + str(i), ui.snapshot())[:-4] for i in (1, 2))
            click("collapse")
            assert not game.config().get("titleProject"), "编辑或试播提前保存了工程"
            apply()
            project = game.config()["titleProject"]
            assert project["version"] == 2 and len(project["rules"]) == 1
            rule = project["rules"][0]
            assert (rule["level"], rule["visit"], rule["style"]) == (4, "ANY", 1), rule
            layers = project["styles"][rule["style"]]["layers"]
            assert [item["source"] for item in layers] == ["UP", "CURRENT", "SUBTITLE", "LEVEL"], layers
            assert layers[0]["n"] == 2 and layers[-1]["n"] == 1
            assert [item["source"] for item in project["styles"][0]["layers"]] == ["TITLE", "SUBTITLE"]
            assert all(not item["text"] for item in layers), "工程错误保存了本次试播文字"
            ui.evidence["checks"].append("从设置创建四级规则，默认样式独立，模拟进入未写盘，应用后数据绑定已保存")

            game.place(248.5, 16.5)
            game.wait(lambda: game.state().get("area") is None, "离开四级域名后重新进入")
            arrive("北门", 262.5)
            north = [_capture(ctx, "gate-1"), _capture(ctx, "gate-2")]
            arrive("石桥西", 270.5)
            stone = [_capture(ctx, "bridge-1"), _capture(ctx, "bridge-2")]
            arrive("石桥东", 276.5)
            union = [_capture(ctx, "union-1"), _capture(ctx, "union-2")]
            after_animation()
            faded = [_capture(ctx, "rules-idle-1"), _capture(ctx, "rules-idle-2")]
            references = {}
            for text in dict.fromkeys(gate + bridge + east):
                game.call("hud", action="text-reference", text=text)
                game.ticks(3)
                references[text] = _capture(ctx, "rule-ref-" + str(len(references)))
            ui.evidence["references"] = references
            shown = check("rule-preview", preview, gate, references)
            ctx.record_player_state("title.rule-preview", preview[0] + ".png")
            actual = check("rule-gate", north + faded, gate, references)
            assert shown == actual, f"全屏预览与实播的四行位置不同 {shown} / {actual}"
            ctx.record_player_state("title.rule-gate", north[0] + ".png")
            empty = check("rule-bridge", stone + faded, bridge, references)
            assert empty[-1][1] < actual[-1][1], "无副字幕时落款没有收起空行"
            ctx.record_player_state("title.rule-bridge", stone[0] + ".png")
            check("rule-union", union + faded, east, references)
            ctx.record_player_state("title.rule-union", union[0] + ".png")
            ui.evidence["checks"].extend(["试播与实播按原版动作栏字形逐行核对，石桥西没有副字幕或上级补位",
                                          "同为石桥，进入石桥东后出现自己的副字幕"])
        finally:
            ui.leave()
            game.call("hud", action="text-reference", text="")
            if game.config().get("titleProject"):
                _open_title_editor(ui)
                click("tab_rules", "delete_rule", "tab_layers", "style+", "delete_style", "tab_quick", "reset")
                apply()
                assert not game.config().get("titleProject"), "删除规则和样式后未能恢复初始配置"
            for command, key, old in settings:
                _set_option(game, command, key, old)


def title_workspace(ctx):
    import time
    from hud_cases import TITLE, _capture

    with session(ctx) as ui:
        game = ui.game
        assert not game.config().get("titleProject"), "创作测试需使用无工程的隔离实例"

        def click(*names):
            for name in names:
                ui.click(_title_control(ui, name))

        def enter(name, text):
            click(name)
            ui.call("text", text=text)
            ui.call("enter")

        def apply():
            click("apply")
            ui.screen("AreasHintConfigScreen")
            ui.leave()

        error = None
        try:
            game.place(288.5, 16.5)
            game.call("look", yaw=0.0, pitch=85.0)
            game.add(rectangle("QaStudio", 292, 12, 8, surfacename=TITLE, color="#55FFFF"))
            game.place(295.5, 16.5)
            game.wait(lambda: game.state().get("area") == "QaStudio", "命中创作测试域名")
            _open_title_editor(ui)
            click("tab_rules", "add_rule", "tab_create")
            enter("style_hold", "100")
            view = ui.snapshot()
            ui.validate(view)
            assert view["holdMs"] == 5000
            canvas = _title_control(ui, "canvas")
            w, h = canvas["width"], canvas["height"]
            # 从默认主标题的中心拖到画面偏左、偏下的位置，按实际缩放反算逻辑像素。
            sx, sy = canvas["x"] + w / 2, canvas["y"] + h * (.25 + 6 / view["height"])
            # 让下边缘远离中线的三像素吸附区，这一步只验证缩放与拖移映射。
            dx, dy = -round(w / 8), round(h / 10)
            assert ui.call("drag-title-head", start=sx, y=sy, end=sx + dx, endY=sy + dy)
            click("undo", "redo")
            lane = _title_control(ui, "lane_0")
            assert ui.call("drag-title-head", start=lane["clickX"], end=lane["clickX"] + 18, y=lane["clickY"])
            click("undo")
            ctx.record_player_state("title.canvas", ui.capture("canvas", ui.snapshot()))
            click("key_x")
            enter("key_value", "-8")
            click("key_curve", "key_curve", "key_curve")
            enter("seek", "40")
            click("key_add")
            enter("key_value", "8")
            click("view_curve")
            _title_control(ui, "handle_0")
            ui.validate(ui.snapshot())
            ctx.record_player_state("title.curve", ui.capture("curve", ui.snapshot()))
            assert not game.config().get("titleProject")
            apply()
            project = game.config()["titleProject"]
            assert project["version"] == 3
            layer = project["styles"][1]["layers"][0]
            clip = layer["clips"][0]
            assert abs(layer["x"] - dx * view["width"] / w) <= 1, (layer["x"], dx, view["width"], w)
            assert abs(layer["y"] - dy * view["height"] / h) <= 1, (layer["y"], dy, view["height"], h)
            assert clip["offsetMs"] == 0, clip
            keys = clip["animation"]["X"]
            assert [(key["ms"], key["value"]) for key in keys] == [(500, -8), (2000, 8)], keys
            assert keys[0]["curve"] == "BEZIER"
            ui.evidence["checks"].append("实际画布拖移、撤销重做、片段拖动撤销、两点贝塞尔及 S3 工程保存")
            game.place(288.5, 16.5)
            game.wait(lambda: game.state().get("area") is None, "离开测试域名")
            game.place(295.5, 16.5)
            game.wait(lambda: game.state().get("area") == "QaStudio", "重新进入测试域名")
            game.call("hud", action="clear-chat")
            start = time.monotonic()
            game.wait(lambda: time.monotonic() - start >= 2.2, "等待末关键帧生效")
            frames = [_capture(ctx, "studio-moved"), _capture(ctx, "studio-hold")]
            game.wait(lambda: time.monotonic() - start >= 6, "等待 116 刻结束")
            frames.extend([_capture(ctx, "studio-last"), _capture(ctx, "studio-ended")])
            measured = ctx.call("hud", action="measure", frames=frames)
            ui.evidence["studio"] = measured
            assert len(measured["title"]) == 1, measured
            l, top, r, bottom = measured["title"][0]["bounds"]
            scale = view["guiScale"]
            assert abs((l+r) / (2*scale) - (view["width"] // 2 + layer["x"] + 8)) <= 2, measured
            assert abs(top / scale - (view["height"] // 4 + layer["y"])) <= 3, measured
            ctx.record_player_state("title.transformed", frames[0] + ".png")
            ui.evidence["checks"].append("真实 HUD 字形位置包含画布位移和末关键帧偏移")
        except Exception as exc:
            error = exc
            raise
        finally:
            # 未保存确认页会挡住清理时的 Esc，保留实际失败的控件或画面断言。
            try:
                ui.leave()
                if game.config().get("titleProject"):
                    _open_title_editor(ui)
                    click("tab_rules", "delete_rule", "tab_layers", "style+", "delete_style", "tab_quick", "reset")
                    apply()
                    assert not game.config().get("titleProject")
            except Exception as cleanup:
                if error is None:
                    raise
                error.add_note(f"恢复创作工作区失败：{cleanup}")


def _check_title_reveal(first, complete):
    """用两个相同的 H 检查第一批、第二批及首字最终位置，全程只读取截图笔画。"""
    a, b = first["title"], complete["title"]
    assert len(a) == len(b) == 1, "逐字试播未得到唯一主行"
    assert len(a[0]["glyphs"]) == 1 and len(b[0]["glyphs"]) == 2, "第 5 刻应仅显示左边的 H，第 10 刻显示两个 H"
    assert all(g["crossbar"] for line in (a[0], b[0]) for g in line["glyphs"]), "H 缺少横画"
    assert a[0]["bounds"][:2] == b[0]["bounds"][:2], "逐字出现时第一个字发生了位移"
    assert a[0]["glyphs"][0] == b[0]["glyphs"][0], "首字完成入场后仍在变形"
    assert not first["subtitle"] and not complete["subtitle"], "未绑定副字幕的域名出现了副行"


def _check_title_sample(sample, masks, width):
    title = [line["bounds"] for line in masks["title"]]
    sub = [line["bounds"] for line in masks["subtitle"]]
    assert title and all(0 < left < right < width for left, _, right, _ in title), f"{sample} 主行缺失或越界 {title}"
    if sample == "no_sub":
        assert not sub, f"无副字幕样本出现副行 {sub}"
    elif sample == "multiline":
        assert len(sub) == 2 and sub[0][3] < sub[1][1], f"多行副字幕行数不符或重叠 {sub}"
    else:
        assert sub, f"{sample} 副字幕未绘制"
    assert not sub or title[-1][3] < sub[0][1], f"{sample} 主副行重叠"
    return dict(title=title, subtitle=sub)


def title_typography(ctx):
    import time
    from hud_cases import _capture, _set_option
    from player_text import MISSING, _match, _unpack

    with session(ctx) as ui:
        game = ui.game
        original = game.config()
        assert not original.get("titleProject"), "逐字测试需要无工程的隔离实例"
        settings = (("titlesize", "titleSize", original.get("titleSize", "medium")),
                    ("replacesubtitlesize", "subtitlesize", original.get("subtitlesize", "auto")))
        scale = round(ctx.viewport["guiScale"])
        missing = "H" + MISSING + "H"

        def click(*names):
            for name in names:
                ui.click(_title_control(ui, name))

        def enter(name, text):
            click(name)
            ui.call("text", text=text)
            ui.call("enter")

        def finish(name):
            click(name)
            ui.screen("AreasHintConfigScreen")
            ui.leave()

        def enter_area(area, x):
            game.place(x, 16.5)
            game.wait(lambda: game.state().get("area") == area, "实际命中 " + area)
            game.call("hud", action="clear-chat")
            game.ticks(14)

        def snapshot(label, tick):
            track = _title_control(ui, "track")
            x = track["x"] + round((track["width"] - 1) * tick / 76)
            assert ui.call("drag-title-head", start=track["x"], end=x, y=track["clickY"])
            view = ui.snapshot()
            assert not view["playing"] and view["positionMs"] == tick * 50, f"试播未停在第 {tick} 刻"
            return [ui.capture(f"{label}-{i}", view)[:-4] for i in (1, 2)]

        def measure(label, frames):
            ink = ctx.call("hud", action="measure", frames=frames)
            ui.evidence[label] = ink
            return ink

        try:
            for command, key, _ in settings:
                _set_option(game, command, key, "small")
            game.close()
            game.place(304.5, 16.5)
            game.call("look", yaw=0.0, pitch=85.0)
            game.add(rectangle("QaTypography", 308, 12, 8, surfacename="HH"))
            game.add(rectangle("QaMissing", 320, 12, 8, surfacename=missing))
            enter_area("QaTypography", 311.5)
            _open_title_editor(ui)
            # 固定主层不额外渐显，颜色用来独立分离主副字幕。每个字仍由同一个选择器控制。
            click("tab_rules", "add_rule", "tab_layers", "motion-")
            enter("color", "55FFFF")
            click("layer+")
            enter("color", "FF55FF")
            click("layer-", "tab_quick", "quick_units", "enable_units")
            _title_control(ui, "unit_order")
            ui.validate(ui.snapshot())
            ui.capture("selector", ui.snapshot())
            click("prop_next", "layer_font", "prop_next")
            enter("outline", "1")
            click("expand")
            early = snapshot("first", 5)
            full = snapshot("complete", 10)
            ended = snapshot("ended", 76)
            first = measure("first", early + ended)
            complete = measure("complete", full + ended)
            _check_title_reveal(first, complete)
            ctx.record_player_state("title.first-unit", early[0] + ".png")
            ctx.record_player_state("title.all-units", full[0] + ".png")
            ui.evidence["checks"].append("同一逐字片段在第 5、10 刻显示一字、两字，首字位置不变")

            # 联跑字体用例时，公共字体已恢复原版。只更改主层，核对入库字体实际改变字形。
            library = Path(ctx.game_dir) / "areas-hint" / "title-fonts"
            if (library / "title-sample.ttf").is_file():
                click("collapse", "prop_prev", "layer_font", "expand")
                ttf = snapshot("layer-font", 10)
                drawn = measure("layer-font", ttf + ended)
                assert drawn["title"] and drawn["title"] != complete["title"], "切换独立图层 TTF 后字形未变化"
                click("collapse", "layer_font-", "expand")
                ui.evidence["checks"].append("仅切换主层为已入库 TTF，验证字形变化后切回原版")

            click("collapse", "tab_simulate")
            enter("sample_level", "1")
            samples = ui.evidence["samples"] = {}
            for sample in ("one", "two", "three", "seven", "wide", "languages", "combining", "codes", "glyph",
                           "no_sub", "multiline"):
                click("sample_" + sample, "expand")
                frames = snapshot(sample, 10)
                masks = ctx.call("hud", action="text-ink", frames=frames + ended, references=[], scale=scale)
                samples[sample] = _check_title_sample(sample, masks, ctx.viewport["framebufferWidth"])
                samples[sample]["frames"] = frames
                click("collapse")
            assert samples["one"]["title"] != samples["seven"]["title"], "切换单字和七字示例后主行边界不变"
            ctx.record_player_state("title.combining", samples["combining"]["frames"][0] + ".png")
            ui.evidence["checks"].append("同一工程切换 11 种文字样本，检查主行边界、空副行与多行副字幕")
            assert not game.config().get("titleProject"), "试播提前写盘"
            finish("apply")
            project = game.config()["titleProject"]
            assert project["version"] == 4
            layers = project["styles"][1]["layers"]
            assert [layer["source"] for layer in layers] == ["TITLE", "SUBTITLE"]
            assert all(not layer["text"] and len(layer["clips"]) == 1 for layer in layers)
            units = layers[0]["clips"][0]["animation"]["units"]
            assert (units["target"], units["pace"], units["durationMs"]) == ("CHARACTER", "TOTAL", 200), units
            assert layers[0]["format"]["font"] == "minecraft" and layers[0]["format"]["outline"] == 1
            _open_title_editor(ui)
            click("quick_units")
            _title_control(ui, "unit_order")
            click("expand")
            reopened = snapshot("reopened", 5)
            assert measure("reopened", reopened + ended)["title"] == first["title"], "重开后首字笔画或位置不同"
            ctx.record_player_state("title.reopened-unit", reopened[0] + ".png")
            click("collapse")
            finish("cancel")

            game.place(304.5, 16.5)
            game.wait(lambda: game.state().get("area") is None, "离开逐字测试域名")
            enter_area("QaTypography", 311.5)
            actual = [_capture(ctx, f"typography-{i}") for i in (1, 2)]
            enter_area("QaMissing", 323.5)
            fallback = [_capture(ctx, f"missing-{i}") for i in (1, 2)]
            deadline = time.monotonic() + 4
            game.wait(lambda: time.monotonic() >= deadline, "等待逐字标题结束")
            faded = [_capture(ctx, f"typography-idle-{i}") for i in (1, 2)]
            hud = measure("hud", actual + faded)
            assert hud["title"] == complete["title"] and not hud["subtitle"], "实播与完整预览的字形或位置不一致"
            ctx.record_player_state("title.units-hud", actual[0] + ".png")
            game.call("hud", action="text-reference", text=missing)
            game.ticks(3)
            reference = _capture(ctx, "missing-reference")
            masks = ctx.call("hud", action="text-ink", frames=fallback + faded, references=[reference], scale=scale)
            assert len(masks["title"]) == len(masks["references"][0]) == 1
            score = _match(_unpack(masks["references"][0][0]), _unpack(masks["title"][0]), 1)[0]
            ui.evidence["missingGlyphScore"] = score
            assert score >= .88, f"缺字及两侧定位字与原版动作栏笔画交并比仅为 {score:.3f}"
            ctx.record_player_state("title.missing-hud", fallback[0] + ".png")
            ui.evidence["checks"].append("逐字设置应用并重开，实播与全屏试播一致，缺字位置与原版动作栏比较")
        finally:
            ui.leave()
            game.call("hud", action="text-reference", text="")
            if game.config().get("titleProject"):
                _open_title_editor(ui)
                click("tab_rules", "delete_rule", "tab_layers", "style+", "delete_style", "tab_quick", "reset")
                finish("apply")
                assert not game.config().get("titleProject"), "删除逐字样式和规则后未能恢复初始配置"
            for command, key, old in settings:
                _set_option(game, command, key, old)


def _audio_trim_ms(source):
    """定位玩家提供素材的首个有效声音，留 20 ms 余量，不改写文件。"""
    import wave
    with wave.open(str(source), "rb") as audio:
        rate, width, channels = audio.getframerate(), audio.getsampwidth(), audio.getnchannels()
        duration = audio.getnframes() * 1000 // rate
        if not 1000 <= duration <= 60000 or not 8000 <= rate <= 96000 or channels not in (1, 2):
            raise GameUnavailable("混音实测需要 1–60 秒、8–96 kHz 的单声道或双声道 PCM WAV")
        # 8 位 PCM 以 128 为零，其他位深用有符号小端；过滤底噪，同时支持整体偏轻的样本。
        threshold = max(1, (1 << (width * 8 - 1)) // 256)
        first = None
        while data := audio.readframes(max(1, rate // 100)):
            start = (audio.tell() - len(data) // (channels * width)) * 1000 // rate
            for i in range(0, len(data), width):
                n = data[i] - 128 if width == 1 else int.from_bytes(data[i:i + width], "little", signed=True)
                if n and first is None:
                    first = start
                if abs(n) >= threshold:
                    return max(0, min(start - 20, duration - 500))
        if first is None:
            raise GameUnavailable("全静音 WAV 无法验证两路声音重叠")
        return max(0, min(first - 20, duration - 500))


def _check_audio_project(project, trim_ms):
    assert project["version"] == 5 and not project["legacySound"], "音轨没有接管旧提示音"
    tracks = project["styles"][1]["audio"]
    assert len(tracks) == 2 and all(len(track["clips"]) == 1 for track in tracks), tracks
    note, sample = (track["clips"][0] for track in tracks)
    assert note["id"] == "minecraft:block.note_block.harp" and note["pitch"] == .5, note
    assert sample["id"] == "title-sample.wav" and note["offsetMs"] == sample["offsetMs"] == 0, sample
    assert sample["headMs"] == 2 * trim_ms, sample
    assert tracks[1]["volume"] == .75 and sample["volume"] == .6, sample
    assert sample["fadeInMs"] == 50 and sample["fadeOutMs"] == 100, sample
    keys = sample["animation"]["OPACITY"]
    assert [(k["ms"], k["value"]) for k in keys] == [(trim_ms, .25), (trim_ms + 100, .8)], keys
    assert keys[0]["curve"] == "EASE", keys


def _mix_title_audio(ui, compact, trim_ms):
    """从同一套音轨操作验证 S5 实播与 S6 跨客户端分享。"""
    def click(*names):
        for name in names:
            ui.click(_title_control(ui, name))

    def enter(name, value):
        click(name)
        ui.call("text", text=value)
        ui.call("enter")

    def drag_asset():
        item = _title_control(ui, "asset_0")
        lane = _title_control(ui, "audio_empty")
        assert ui.call("drag-title-head", start=item["clickX"], y=item["clickY"],
                       end=lane["x"] + 2, endY=lane["clickY"])

    enter("audio_search", "harp")
    drag_asset()
    _title_control(ui, "audio_lane_0")
    if compact:
        click("audio_drawer")
    enter("audio_rate", "0.25")
    assert ui.call("drop-title-audio")
    click("audio_audition")
    ui.wait_view(lambda v: v.get("audioVoices") == v.get("audioPcm") == 1, "独立试听一路 WAV")
    drag_asset()
    _title_control(ui, "audio_lane_1")
    if compact:
        click("audio_drawer")
    enter("audio_rate", "0.5")
    # 半速下 1 刻对应 25 ms 源素材。没有前导静音时先试剪再还原，保护最初的瞬态。
    if not trim_ms:
        enter("audio_trim_left", "1")
    enter("audio_trim_left", f"{trim_ms / 25:.2f}")
    enter("audio_start", "0")
    ui.evidence["sourceTrimMs"] = trim_ms
    enter("track_volume", "75")
    enter("audio_volume", "60")
    enter("fade_in", "50")
    enter("fade_out", "100")
    enter("seek", "0")
    click("audio_key_add")
    enter("audio_key_value", "25")
    click("audio_key_curve", "audio_key_curve")
    enter("seek", "4")
    click("audio_key_add")
    enter("audio_key_value", "80")
    enter("master", "80")


def title_audio(ctx):
    import os
    from shutil import copyfile

    sample = Path(os.environ.get("AREA_HINT_TEST_WAV", ""))
    if not sample.is_file():
        raise GameUnavailable("未运行混音实测。请用 AREA_HINT_TEST_WAV 指定至少 1 秒的本地 PCM WAV")
    trim_ms = _audio_trim_ms(sample)
    fixture = Path(ctx.game_dir) / "title-sample.wav"
    assert not fixture.exists(), "实测只使用没有同名音频的隔离实例"
    copyfile(sample, fixture)
    with session(ctx) as ui:
        game = ui.game
        original = game.config()
        assert not original.get("titleProject"), "音轨测试需要无工程的隔离实例"
        level = original.get("soundLevel", 1.0)

        def click(*names):
            for name in names:
                ui.click(_title_control(ui, name))

        def enter(name, value):
            click(name)
            ui.call("text", text=value)
            ui.call("enter")

        def finish(action):
            click(action)
            ui.screen("AreasHintConfigScreen")
            ui.leave()

        def volume(value):
            game.call_after(f"soundlevel {value}", lambda: game.config().get("soundLevel") == value,
                            "旧指令写入总音量")

        def voices(n, after_ms=0):
            return ui.wait_view(lambda v: v.get("audioVoices") == v.get("audioPcm") == n
                                and v["positionMs"] >= after_ms,
                                f"预览 {after_ms} ms 后恰好有 {n} 个解码片段")

        try:
            game.place(332.5, 16.5)
            game.add(rectangle("QaAudio", 336, 12, 8, color="#55FFFF"))
            game.place(339.5, 16.5)
            game.wait(lambda: game.state().get("area") == "QaAudio", "首次进入实测域名")
            compact = _open_title_editor(ui)["width"] < 550
            click("tab_rules", "add_rule", "tab_audio")
            _mix_title_audio(ui, compact, trim_ms)
            ready = voices(0)
            ui.validate(ready)
            ctx.record_player_state("title.audio-keys", ui.capture("audio-keys", ready))
            click("view_tracks", "speed", "restart")
            # 越过两枚关键帧和起音余量，检查两路声音仍在同一条视觉时间轴上播放。
            mixed = voices(2, 350)
            assert mixed["playing"]
            ui.evidence["previewMix"] = {k: mixed[k] for k in ("positionMs", "audioVoices", "audioPcm")}
            click("play")
            paused = voices(0)
            assert not paused["playing"]
            enter("seek", "5")
            located = voices(0)
            assert located["positionMs"] == 250 and not located["playing"]
            ctx.record_player_state("title.audio-paused", ui.capture("audio-paused", located))
            assert not game.config().get("titleProject")
            ui.evidence["checks"].append("拖入音符盒和 WAV，修剪起点并移回第 0 刻，试听、双轨混合、暂停与定位")
            finish("apply")
            project = game.config()["titleProject"]
            _check_audio_project(project, trim_ms)
            assert game.config()["soundLevel"] == .8
            volume(.35)
            assert game.config()["titleProject"] == project, "总音量改写了片段参数或曲线"
            _open_title_editor(ui)
            click("tab_audio", "restart")
            voices(2)
            finish("cancel")
            game.place(332.5, 16.5)
            game.wait(lambda: game.state().get("area") is None, "离开音频实测域名")
            game.call("hud", action="clear-chat")
            game.place(339.5, 16.5)
            game.wait(lambda: game.state().get("area") == "QaAudio", "再次进入实测域名")
            hud = game.wait(lambda: (v if (v := ui.call("title-audio"))["voices"] == v["pcm"] == 2 else None),
                            "真实 HUD 同时调度两个解码片段")
            ui.evidence["hudMix"] = hud
            ctx.record_player_state("title.audio-hud", ui.capture("audio-hud", ui.snapshot()))
            ui.evidence["checks"].append("应用、旧指令调整总音量、重开及真实 HUD 两路解码")
        finally:
            ui.leave()
            if game.config().get("titleProject"):
                _open_title_editor(ui)
                click("tab_rules", "delete_rule", "tab_layers", "style+", "delete_style", "tab_quick", "reset")
                finish("apply")
                assert not game.config().get("titleProject")
            if game.config().get("soundLevel", 1.0) != level:
                volume(level)


def panel_navigation(ctx):
    with session(ctx) as ui:
        view = ui.menu() if ui.classic else ui.panel()
        ui.capture("main", view)
        ui.validate(view, full_labels=not ui.classic)
        if ui.classic:
            ui.evidence["unverifiedStates"] = ["经典面板使用当前版本的旧版选择器"]
        else:
            for label, screen, back_key in (
                ("commandui.button.settings", "AreasHintConfigScreen", "screen.areahint.config.cancel"),
                ("commandui.button.boundviz", "BoundVizScreen", "commandui.button.back"),
                ("commandui.button.language", _SELECTION, "commandui.button.cancel"),
                ("commandui.button.help", "HelpCommandScreen", "commandui.button.back"),
                ("approval.ui.requests", "ApprovalListScreen", "approval.ui.back"),
            ):
                ui.click(ui.label_button(view, label))
                page = ui.screen(screen)
                ui.capture(screen, page)
                ui.validate(page)
                ui.click(ui.label_button(page, back_key))
                if label == "commandui.button.language":
                    ui.screen("")
                    view = ui.panel()
                else:
                    view = ui.screen(_PANEL)
            ui.click(ui.label_button(view, "commandui.button.commands"))
            view = ui.screen(_LIST)
        original = set(ui.buttons(view))
        next_view = ui.page_next(view)
        if original == set(ui.buttons(next_view)) and len(original) < len(ui.expected_routes):
            raise AssertionError("当前视口仅显示部分命令，实际滚动或翻页未改变可点击条目")
        ui.capture("scrolled", next_view)
        if not ui.paged or ui.flow:
            ui.edit(next_view, "notacommandzzzz")
            ui.wait_view(lambda v: not ui.buttons(v), "无匹配搜索清空可点击命令")
            ui.edit(ui.snapshot(), "frequency")
            ui.wait_view(lambda v: "frequency" in ui.buttons(v), "精确搜索恢复频率入口")
        ui.evidence["checks"].append("从正式面板点击、滚动或翻页，并通过实际输入筛选命令")


def scenarios(target):
    cases = [Scenario("gui.panel-navigation", "主面板导航、设置、帮助及命令查找", panel_navigation, visual=True),
             Scenario("gui.command-entries", "逐项点击并核对所有可视指令入口", command_entries, visual=True),
             Scenario("gui.frequency", "通过图形控件输入、取消及保存频率", frequency, visual=True),
             Scenario("gui.confirmation", "从真实菜单取消、执行并恢复显示开关", confirmation, visual=True)]
    if not is_classic(target):
        cases.append(Scenario("gui.settings-draft", "设置草稿、取消及点击完成后写入配置", settings_draft, visual=True))
        cases.append(Scenario("gui.title-font", "拖入标题字体、预览、保存和恢复默认", title_font, visual=True))
        cases.append(Scenario("gui.title-editor", "跳字试播、定位、取消、应用与真实域名延时淡出", title_editor, visual=True,
                              player_states=("title.tick-70", "title.tick-110", "title.tick-116",
                                             "title.cancelled", "title.applied", "title.extended-hud")))
        cases.append(Scenario("gui.title-editor-rules", "四级域名规则、跨级图层、动态副字幕与无副字幕实播",
                              title_editor_rules, visual=True,
                              player_states=("title.rule-preview", "title.rule-gate", "title.rule-bridge",
                                             "title.rule-union")))
        from title_interchange_cases import title_interchange, title_interchange_import
        cases.append(Scenario("gui.title-interchange", "晨岬 SVG 转路径、独立透明度、视觉跨片段联合编辑与实播",
                              title_interchange, visual=True, fresh_client=True,
                              player_states=("interchange.opacity", "interchange.vector", "interchange.export",
                                             "interchange.batch", "interchange.preview", "interchange.hud")))
        cases.append(Scenario("gui.title-interchange-import", "复读 SVG 和晨岬工程、联合改时与重播",
                              title_interchange_import, visual=True, fresh_client=True,
                              player_states=("interchange.open", "interchange.retime",
                                             "interchange.reimport", "interchange.playback")))
        from title_advanced_cases import title_advanced, title_advanced_import
        cases.append(Scenario("gui.title-advanced", "色标、关键帧框选、多路径和嵌套组件组合创作与实播",
                              title_advanced, visual=True, fresh_client=True,
                              player_states=("advanced.gradient", "advanced.gallery", "advanced.keys", "advanced.paths",
                                             "advanced.component", "advanced.preview", "advanced.hud")))
        cases.append(Scenario("gui.title-advanced-import", "全新客户端导入星港、同步编辑两侧嵌套组件与实播",
                              title_advanced_import, visual=True, fresh_client=True,
                              player_states=("linked.original", "linked.selected", "linked.edited", "linked.hud")))
        from title_tool_cases import title_pointer, title_recolor, title_tools, title_workflow
        cases.append(Scenario("gui.title-workflow", "跳字区间试播、连续输入、轨道命名查找与工程快速保存",
                              title_workflow, visual=True, fresh_client=True,
                              player_states=("workflow.tracks", "workflow.range", "workflow.projects")))
        cases.append(Scenario("gui.title-pointer", "跳字标记拖移、剃刀、右键菜单、片段框选与关键帧插值",
                              title_pointer, visual=True, fresh_client=True,
                              player_states=("pointer.menu", "pointer.group", "pointer.keys")))
        cases.append(Scenario("gui.title-recolor", "干净客户端导入暮潮、改色、重新导出与实播",
                              title_recolor, visual=True, fresh_client=True,
                              player_states=("recolor.from-package", "recolor.edited", "recolor.playback")))
        cases.append(Scenario("gui.title-tools", "调色、鼠标导航、绘画取色与颜色关键帧实播",
                              title_tools, visual=True, fresh_client=True,
                              player_states=("tools.help", "tools.picker", "tools.paint", "tools.mid", "tools.hud")))
        cases.append(Scenario("gui.title-workspace", "创作画布拖移、编排、关键帧曲线及 HUD 位移",
                              title_workspace, visual=True,
                              player_states=("title.canvas", "title.curve", "title.transformed")))
        cases.append(Scenario("gui.title-typography", "逐字动画、字体外观、动态样本及真实 HUD 缺字对照",
                              title_typography, visual=True,
                              player_states=("title.first-unit", "title.all-units", "title.combining",
                                             "title.reopened-unit", "title.units-hud", "title.missing-hud")))
        cases.append(Scenario("gui.title-audio", "拖入音符盒和 WAV、音量线、试听、混音与 HUD 同步",
                              title_audio, visual=True,
                              player_states=("title.audio-keys", "title.audio-paused", "title.audio-hud")))
        from title_share_cases import title_export, title_import
        cases.append(Scenario("gui.title-export", "建立含组件与多轨音频的工程并导出", title_export,
                              visual=True, fresh_client=True,
                              player_states=("title.saved", "title.unsaved", "title.export", "title.missing",
                                             "title.relinked")))
        cases.append(Scenario("gui.title-import", "干净客户端导入、编辑、重新导出与三种域名实播", title_import,
                              visual=True, fresh_client=True,
                              player_states=("title.import-preview", "title.reexport", "title.hud-short",
                                             "title.hud-long", "title.hud-no_sub")))
        from title_art_cases import title_art_export, title_art_import
        cases.append(Scenario("gui.title-art-export", "截图校正、动态文字剪贴、对称花饰与蒙版原稿分享", title_art_export,
                              visual=True, fresh_client=True,
                              player_states=("art.segmented", "art.rebound", "art.symmetry", "art.mask",
                                             "art.timeline", "art.export")))
        cases.append(Scenario("gui.title-art-import", "干净客户端重绘、再次分享与金箔域名实播", title_art_import,
                              visual=True, fresh_client=True,
                              player_states=("art.layers", "art.history", "art.reedited", "art.reexport", "art.preview",
                                             "art.hud-short", "art.hud-long", "art.hud-chinese")))
        from title_gallery_cases import gallery_scenarios
        cases.extend(gallery_scenarios(target))
        from title_preset_cases import preset_scenarios
        cases.extend(preset_scenarios(target))
        from title_crossing_cases import crossing_scenario
        cases.append(crossing_scenario())
    return cases
