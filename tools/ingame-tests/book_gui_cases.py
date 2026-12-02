"""通过玩家可用的选择、书写、翻页及阅读入口核对域名描述。"""
import sys

from command_coverage import is_classic
from gameplay_checks import fresh_chat, plain, read_document, rectangle
from gui_cases import _actionable, session
from suite import Scenario


NAME = "QaGuiBook"
FIRST = "北城区交通指南 Guide 07，请在河岸东站换乘地铁。"
SECOND = "第二页 West Gate 42，终点站设在南门广场。"
READER = ("DescriptionBookScreen", "GuiScreenBook", "ReadBookScreen")
EDIT_STATES = ("empty-rejected", "second-page", "first-page-restored", "saved-and-reopened", "cancel-preserved",
               "delete-cancelled", "delete-confirmed")


def _description(game):
    for path in (game.world / "database").rglob("*.json"):
        document = read_document(path) or {}
        if document.get("targetName") == NAME:
            return document.get("description")
    return None


def _footer(ui, view, text):
    # 隔离客户端使用 en_us；这个按钮的标签来自 Minecraft 自己的语言资源。
    matches = [w for w in _actionable(view, "button") if plain(w["text"]).casefold() == text.casefold()]
    assert len(matches) == 1, f"书本应当有一个可点击的 {text}，实际为 {[w['text'] for w in view['widgets']]}"
    return matches[0]


def _choose_area(ui, command):
    ui.route(command)
    view = ui.screen("WizardSelectionListScreen")
    for _ in range(30):
        rows = [w for w in _actionable(view, "row") if plain(w["text"]) == NAME and w["fullyVisible"]]
        if rows:
            assert len(rows) == 1, "描述候选列表有重复域名"
            ui.click(rows[0])
            return
        advanced = ui.page_next(view)
        if [w["id"] for w in _actionable(advanced, "row")] == [w["id"] for w in _actionable(view, "row")]:
            break
        view = advanced
    raise AssertionError(f"{command} 选择器中未找到可完整点击的 {NAME}")


def _page_button(ui, view, forward):
    # 原版翻页箭头位于纸面下方两侧；页码前进与返回由后续页面内容交叉确认。
    buttons = [w for w in _actionable(view, "button") if w["height"] < 20
               and (w["clickX"] > view["width"] / 2) == forward]
    assert len(buttons) == 1, f"书本翻页箭头不唯一或不可点击：{buttons}"
    ui.click(buttons[0])


def _check_page(ui, label, text, index, *, editing):
    view = ui.screen("DescriptionBookEditScreen") if editing else ui.screen(*READER)
    ui.validate(view)
    shot = ui.capture(label, view)
    page = ui.ctx.call("book-view", frame=shot, width=view["width"], scale=view["guiScale"])
    assert page["index"] == index and page["text"] == text, f"实际书页与玩家输入不符：{page}"
    if text:
        assert page["inkColumns"] >= 20 and page["inkRows"] >= 6 and page["inkPixels"] >= 45, f"纸面缺少正文笔画：{page}"
    else:
        assert page["inkColumns"] <= 2, f"空白书页正文区出现多余笔画：{page}"
    ui.evidence.setdefault("bookPages", {})[label] = page
    return shot


def _edit_pages(ui):
    ctx, game = ui.ctx, ui.game
    _choose_area(ui, "adddescription")
    view = ui.screen("DescriptionBookEditScreen")
    assert _description(game) is None, "本轮开始时域名应当没有描述"
    history = game.state()["chat"]
    ui.click(_footer(ui, view, "Done"))
    message = ui.labels["description.book.error.empty"]
    ctx.wait(lambda: any(message in plain(line) for line in fresh_chat(history, game.state()["chat"])),
             "空白书提交后，聊天栏出现本次错误提示")
    assert _description(game) is None, "空白描述被写入存档"
    ctx.record_player_state("empty-rejected", _check_page(ui, "empty", "", 0, editing=True))
    ui.call("text", text=FIRST)
    _page_button(ui, ui.snapshot(), True)
    ui.call("text", text=SECOND)
    ctx.record_player_state("second-page", _check_page(ui, "second", SECOND, 1, editing=True))
    _page_button(ui, ui.snapshot(), False)
    ctx.record_player_state("first-page-restored", _check_page(ui, "first", FIRST, 0, editing=True))
    ui.click(_footer(ui, ui.snapshot(), "Done"))
    body = FIRST + "\n\n" + SECOND
    ctx.wait(lambda: _description(game) == body, "域名描述两页按原顺序完整写入存档")
    # 在原稿上编辑的入口是 adddescription，replacedescription 会提供空白书重新撰写。
    _choose_area(ui, "adddescription")
    ui.screen("DescriptionBookEditScreen")
    _page_button(ui, ui.snapshot(), True)
    ctx.record_player_state("saved-and-reopened", _check_page(ui, "reopened", SECOND, 1, editing=True))
    ui.call("text", text="草稿 Draft")
    draft = _check_page(ui, "draft", SECOND + "草稿 Draft", 1, editing=True)
    ui.click(_footer(ui, ui.snapshot(), "Cancel"))
    ui.screen("")
    assert _description(game) == body, "取消编辑改变了存档正文"
    session_state = ctx.call("book-view", session=True)["state"]
    assert session_state == "IDLE", f"点击取消后描述向导仍在 {session_state}，玩家无法继续查询"
    ctx.record_player_state("cancel-preserved", draft)
    return body


def _delete_book(ui, body):
    for key, state in (("commandui.button.cancel", "delete-cancelled"), ("commandui.button.delete", "delete-confirmed")):
        _choose_area(ui, "deletedescription")
        first = ui.screen("WizardConfirmScreen")
        ui.click(ui.label_button(first, "commandui.button.continue"))
        second = ui.wait_view(lambda v: any(plain(w["text"]) == ui.labels["commandui.button.delete"]
                                            for w in _actionable(v, "button")), "出现删除描述的二次确认")
        assert _description(ui.game) == body, "二次确认前原描述应可读取"
        ui.validate(second)
        shot = ui.capture(state, second)
        ui.click(ui.label_button(second, key))
        ui.screen("")
        expected = body if state == "delete-cancelled" else None
        ui.ctx.wait(lambda: _description(ui.game) == expected, "删除或取消后核对磁盘上目标描述")
        ui.ctx.record_player_state(state, shot)


def _book_case(ctx):
    with session(ctx) as ui:
        game = ui.game
        game.add(rectangle(NAME, 112, 72, 8))
        try:
            if ui.classic:
                # 经典 Forge 的书本是只读界面，玩家在公开指令中录入正文。
                game.step("adddescription")
                game.step("adddescription select " + NAME)
                game.step("adddescription text " + FIRST)
                game.step("adddescription confirm")
                ctx.wait(lambda: _description(game) == FIRST, "保存域名的混排描述")
                body = FIRST
            else:
                body = _edit_pages(ui)
            game.place(115.5, 75.5)
            if ui.classic:
                game.cmd("description")
            else:
                game.wait(lambda: NAME in plain(game.state().get("title") or ""), "当前位置检测到书本所属域名")
                game.key("bound")
            shot = _check_page(ui, "reader", body, 0, editing=False)
            ctx.record_player_state("read-current-area", shot)
            ui.click(_footer(ui, ui.snapshot(), "Done"))
            ui.screen("")
            ui.evidence["checks"].append("真实玩家阅读界面显示对应域名保存的混排正文，并可正常返回游戏")
            if not ui.classic:
                _delete_book(ui, body)
        finally:
            original = sys.exception()
            try:
                ui.leave()
                if _description(game) is not None:
                    for root in ("adddescription", "deletedescription"):
                        game.step(root + " cancel")
                    for suffix in ("", " select " + NAME, " confirm", " confirm2"):
                        game.step("deletedescription" + suffix)
                for command in ("delete", "delete select " + NAME, "delete confirm"):
                    game.step(command)
                ctx.wait(lambda: game.area(NAME) is None and _description(game) is None, "清理本次描述和域名")
            except Exception as cleanup:
                if original is None:
                    raise
                original.add_note("清理描述测试夹具失败：" + str(cleanup))


def scenarios(target):
    states = () if is_classic(target) else EDIT_STATES
    return [Scenario("gui.description-book", "域名描述的空提交、翻页、保存、取消和原版书本阅读" if states else
                     "从当前域名打开书本阅读混排描述", _book_case, visual=True, player_states=(*states, "read-current-area"))]
