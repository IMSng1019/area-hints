"""经典 Forge 在同一个 Screen 内复用页面；按实际绘制的行核对审批角色与结果。"""
import json

from approval_cases import _records
from command_coverage import is_classic
from gameplay_checks import plain, rectangle
from gui_cases import Gui, label_ink_errors
from suite import NotRun, Scenario


STATES = ("classic-approval.empty-list", "classic-approval.own-pending", "classic-approval.read-only",
          "classic-approval.change-preview", "classic-approval.returned", "classic-approval.resubmitted",
          "classic-approval.approved", "classic-approval.rejected", "classic-approval.personal-history")
BASE_COLOR = "#527C9E"
REQUEST_COLOR = "#AB5428"


def transition(old, new, status, result, actor, note):
    if not new or any(new.get(key) != old.get(key) for key in ("id", "owner", "subject")):
        return False
    history = new.get("history", [])
    return (new.get("status") == status and new.get("revision") == old["revision"] + 1 and bool(history)
            and history[:-1] == old["history"] and history[-1].get("result") == result
            and history[-1].get("author") == actor and history[-1].get("comment") == note)


def pending_request(previous, records, name, applicant):
    return next((record for key, record in records.items()
                 if key not in previous and record.get("id") == key and record.get("subject") == name
                 and record.get("applicant") == applicant and record.get("operation") == "recolor"
                 and record.get("status") == "pending"), None)


def preview_source(rows, name, color):
    # 一个 JSON 正文会被绘制成多行，同一域名及颜色必须出现在同一条域名记录中。
    for source in dict.fromkeys(rows):
        data = json.loads(source)
        if isinstance(data, list) and any(isinstance(area, dict) and area.get("name") == name
                                          and area.get("color", "").upper() == color for area in data):
            return source
    raise AssertionError(f"审批变更预览缺少 {name} 的颜色 {color}")


class ReviewMenu:
    def __init__(self, ctx):
        self.ui = Gui(ctx)
        self.game = self.ui.game
        self.ctx = ctx
        self.labels = self.ui.labels
        self.ui.evidence["unverifiedStates"] = ["多账号相互不可见的回复", "审批页内增删顶点", "编辑后重新生成的可视化草稿"]

    def ready(self, key=None):
        title = self.labels[key] if key else None
        return self.ui.wait_view(lambda v: v.get("classicReady") and (title is None or v.get("title") == title),
                                 f"经典审批页完成绘制：{title or ''}")

    def leave(self):
        for _ in range(12):
            if not self.game.state().get("screen"):
                return
            self.ui.call("back")
            self.game.ticks(2)
        raise AssertionError("经典审批页连续返回后仍未退出")

    def home(self, operator):
        self.leave()
        self.ctx.call("role", operator=operator)
        # 使用绑定键打开客户端正式面板，再等待这次角色切换对应的专服权限回复。
        self.ctx.call("key", name="bound", down=True)
        try:
            self.ready("commandui.title")
        finally:
            self.ctx.call("key", name="bound", down=False)
        return self.ui.wait_view(lambda v: v.get("classicReady") and not v.get("classicPolicyPending")
                                 and v.get("title") == self.labels["commandui.title"], "经典面板收到当前账号的权限")

    def open(self, operator):
        self.home(operator)
        self.action_key("approval.ui.requests" if operator else "approval.ui.replies")
        return self.ready("approval.ui.requests" if operator else "approval.ui.replies")

    @staticmethod
    def row_text(item):
        return plain(item.get("fullText", item["text"]))

    def row(self, text, *, clickable, rendered=None):
        view = self.ready()
        def matches(item):
            return (item["enabled"] == clickable and self.row_text(item) == text
                    and (rendered is None or rendered in plain(item["text"])))
        index = next((i for i, row in enumerate(view["classicRows"]) if matches(row)), None)
        if index is None:
            raise AssertionError(f"页面 {view['title']} 缺少 {text!r}，实际 {[self.row_text(r) for r in view['classicRows']]}")
        for _ in range(len(view["classicRows"]) + 2):
            candidates = [w for w in view["widgets"] if w.get("inList") and w["visible"]
                          and matches(w) and (not clickable or w["hit"])]
            if candidates:
                return view, candidates[0]
            offset = view["classicOffset"]
            arrow = "‹" if index < offset else "›"
            buttons = [w for w in view["widgets"] if w["text"] == arrow and w["hit"]]
            if len(buttons) != 1:
                raise AssertionError(f"无法翻页查看 {text!r}")
            self.ui.click(buttons[0])
            view = self.ui.wait_view(lambda v: v.get("classicReady") and v["classicOffset"] != offset,
                                     "翻页后显示不同的审批行")
        raise AssertionError(f"未滚动到审批行 {text!r}")

    def action(self, text):
        view, item = self.row(text, clickable=True)
        self.ui.click(item)
        return self.ui.wait_view(lambda v: v.get("classicReady") and v.get("classicPage") != view["classicPage"],
                                 f"点击 {text!r} 后打开下一页")

    def action_key(self, key):
        self.action(self.labels[key])

    def request_label(self, record):
        return " · ".join((record["applicant"], record["subject"], self.labels["approval.ui.status." + record["status"]]))

    def detail(self, record):
        self.action(self.request_label(record))
        view = self.ready("approval.ui.detail")
        expected = " · ".join((record["applicant"], record["operation"],
                               self.labels["approval.ui.status." + record["status"]]))
        self.row(expected, clickable=False)
        self.row(record["dimension"] + "   " + record["subject"], clickable=False)
        return view

    def stamp(self, state, text, clickable, *, rendered=None):
        view, row = self.row(text, clickable=clickable, rendered=rendered)
        self.ui.validate(view)
        image = self.ui.capture(state, view)
        # 自绘列表的文字从左边加 6 开始。使用真正绘制行的字宽与矩形取样，区分纯色行和文字。
        width = row["textWidth"]
        box = {"id": row["id"], "x": row["x"] + 3, "y": row["y"] + 1,
               "width": width + 6, "height": row["height"], "textWidth": width}
        ink = self.ui.call("buttonInk", frame=image.removesuffix(".png"), guiWidth=view["width"],
                           guiHeight=view["height"], widgets=[box])["buttons"]
        errors = label_ink_errors([row], ink)
        assert not errors, "；".join(errors)
        self.ui.evidence.setdefault("reviewRows", {})[state] = {
            "screenTitle": view["title"], "text": row["text"], "sourceText": self.row_text(row), "ink": ink[0],
        }
        self.ui.evidence["checks"].append(state)
        self.ctx.record_player_state(state, image)

    def submit(self, name, x):
        self.leave()
        self.ctx.call("role", operator=True)
        assert self.game.area(name) is None, f"本轮审批域名 {name} 已存在"
        applicant = self.game.player()
        self.game.add(rectangle(name, x, 112, 5, signature=applicant))
        previous = set(_records(self.game))
        self.home(False)
        self.action_key("commandui.button.commands")
        view = self.ready("commandui.commands.title")
        self.ui.edit(view, "recolor")
        view = self.ready("commandui.commands.title")
        choices = [self.row_text(row) for row in view["classicRows"] if row.get("commandId") == "recolor"]
        assert len(choices) == 1, "变色命令应在当前玩家的筛选结果中唯一出现"
        # 较矮窗口可能只显示前六项，沿用真实翻页控件定位匹配的第七项。
        self.action(choices[0])
        self.ready("commandui.recolor.title")
        self.action(name)
        self.action(self.labels["vizedit.ui.color"] + "   color <#RRGGBB>")
        self.ui.edit(self.ready(), REQUEST_COLOR)
        # 输入确定、域名变更确认和最终提交是三个独立页面，同名按钮须逐页核对。
        self.action_key("commandui.button.confirm")
        self.row(name, clickable=False)
        self.action_key("commandui.button.confirm")
        self.row(self.labels["commandui.button.confirm"], clickable=False)
        self.action_key("commandui.button.confirm")
        record = self.game.wait(lambda: pending_request(previous, _records(self.game), name, applicant),
                                "普通玩家从变色面板提交后专服生成同名待审申请")
        assert self.game.area(name)["color"].upper() == BASE_COLOR
        return record

    def decide(self, record, action, status, note):
        self.action_key("approval.ui." + action)
        view = self.ready("approval.ui.comment")
        assert view["classicMultiline"], "审批意见应打开多行编辑器"
        self.ui.edit(view, note)
        self.ui.click(self.ui.label_button(self.ready(), "commandui.button.confirm"))
        self.ready("approval.ui." + action)
        self.row(note, clickable=False)
        self.action_key("commandui.button.confirm")
        actor = self.game.player()
        def persisted():
            latest = _records(self.game).get(record["id"])
            return latest if transition(record, latest, status, status, actor, note) else None
        result = self.game.wait(persisted, f"专服保存 {action} 的结果、修订号与原始意见")
        self.ready("approval.ui.replies" if action == "resubmit" else "approval.ui.requests")
        return result

    def no_admin_actions(self, view):
        labels = {self.row_text(row) for row in view["classicRows"] if row["enabled"]}
        admin = {self.labels["approval.ui."+k] for k in ("approve","return","reject")}
        assert not admin & labels, f"申请人详情仍可点击管理操作 {admin & labels}"

    def changes(self, record):
        self.action_key("approval.ui.changes")
        self.ready("approval.ui.changes")
        for key, color in (("approval.ui.before", BASE_COLOR), ("approval.ui.after", REQUEST_COLOR)):
            self.action_key(key)
            view = self.ready(key)
            actual = [self.row_text(row) for row in view["classicRows"] if not row["enabled"]]
            data = preview_source(actual, record["subject"], color)
            if color == REQUEST_COLOR:
                # 请求正文按显示宽度拆行，定位显示该颜色的行，而非只采到 JSON 第一行。
                self.stamp("classic-approval.change-preview", data, False, rendered=color)
            self.ui.call("back")
            self.ready("approval.ui.changes")
        self.ui.call("back")
        self.ready("approval.ui.detail")

def run(ctx):
    if ctx.server_dir is None:
        raise NotRun("经典审批角色切换需要独立回环测试服")
    menu = ReviewMenu(ctx)
    if not menu.ui.flow:
        raise NotRun("该经典发布包没有 ClassicMenuFlow 审批图形面板")
    try:
        # 经典客户端先接纳玩家再同步域名，收到维度快照后才能发出首次面板权限请求。
        menu.game.place(4.5, 16.5)
        ctx.wait(lambda: menu.game.state().get("area") == "IngameTown", "客户端读到测试服的域名快照", timeout=25)
        menu.open(True)
        # 经典列表默认也显示已处理的申请，通过正式筛选菜单核对待审空状态。
        menu.action_key("commandui.check.all")
        menu.action_key("approval.ui.status.pending")
        menu.ready("approval.ui.requests")
        if any(r["status"] == "pending" for r in _records(menu.game).values()):
            raise NotRun("本轮先行用例遗留待审申请，不能证明待审列表为空")
        menu.stamp(STATES[0], menu.labels["approval.ui.empty"], False)
        first = menu.submit("QaCApproval", 128)
        menu.open(False)
        menu.stamp(STATES[1], menu.request_label(first), True)
        menu.no_admin_actions(menu.detail(first))
        menu.stamp(STATES[2], first["dimension"] + "   " + first["subject"], False)
        menu.open(True)
        menu.detail(first)
        menu.changes(first)
        returned = menu.decide(first, "return", "returned", "QaClassicReturn")
        assert menu.game.area(first["subject"])["color"].upper() == BASE_COLOR
        menu.stamp(STATES[4], menu.request_label(returned), True)
        menu.open(False)
        menu.no_admin_actions(menu.detail(returned))
        pending = menu.decide(returned, "resubmit", "pending", "QaClassicAgain")
        menu.stamp(STATES[5], menu.request_label(pending), True)
        menu.open(True)
        menu.detail(pending)
        approved = menu.decide(pending, "approve", "approved", "QaClassicYes")
        menu.game.assert_area(first["subject"], lambda a: a["color"].upper() == REQUEST_COLOR, "同意后正式颜色已持久化")
        menu.stamp(STATES[6], menu.request_label(approved), True)
        second = menu.submit("QaCReject", 140)
        menu.open(True)
        menu.detail(second)
        rejected = menu.decide(second, "reject", "rejected", "QaClassicNo")
        assert menu.game.area(second["subject"])["color"].upper() == BASE_COLOR
        menu.stamp(STATES[7], menu.request_label(rejected), True)
        menu.open(False)
        menu.no_admin_actions(menu.detail(approved))
        menu.action_key("approval.ui.replies")
        history = menu.ready("approval.ui.replies")
        lines = [menu.row_text(row) for row in history["classicRows"] if not row["enabled"]]
        notes = [line for line in lines if line.startswith("QaClassic")]
        assert notes == ["QaClassicReturn", "QaClassicAgain", "QaClassicYes"], "本人历史中三轮意见顺序错误"
        menu.stamp(STATES[8], notes[-1], False)
    finally:
        try:
            menu.leave()
        finally:
            ctx.call("role", operator=True)


def scenarios(target):
    if not is_classic(target):
        return ()
    return (Scenario("gui.classic-approval", "经典审批实际页面、回复、修订与域名结果", run,
                     dedicated=True, visual=True, player_states=STATES),)
