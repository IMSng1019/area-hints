"""用真实玩家的点击、输入与分页操作验证审批界面，并与独立服务器上的正式数据对照。"""
from contextlib import contextmanager

from approval_cases import _records
from command_coverage import is_classic
from gameplay_checks import plain, rectangle
from gui_cases import session, _short
from suite import NotRun, Scenario


EMPTY = ("approval.empty-requests",)
APPROVE = ("approval.applicant-pending", "approval.pending-detail", "approval.change-preview",
           "approval.returned", "approval.readonly-reply", "approval.personal-history",
           "approval.resubmitted", "approval.approved")
REJECT = ("approval.rejected", "approval.rejected-history")
LIST, DETAIL, HISTORY = "ApprovalListScreen", "ApprovalDetailScreen", "ApprovalHistoryScreen"
COLOR = "#FFFFFF"
ORIGINAL = "#527C9E"


def decided(prior, latest, status, reviewer, comment):
    if not latest or latest.get("id") != prior["id"] or latest.get("revision", 0) <= prior["revision"]:
        return False
    history = latest.get("reviews", [])
    return bool(latest.get("status") == status and history and history[-1].get("result") == status
                and history[-1].get("reviewerName") == reviewer and history[-1].get("comment") == comment)


def contains_in_order(pages, expected):
    # 显示层可在词内或词间换行；服务器上的原始意见另有逐字比较。
    text = "".join("".join(line.split()) for page in pages for line in page).casefold()
    start = 0
    for piece in expected:
        value = "".join(piece.split()).casefold()
        offset = text.find(value, start)
        if offset < 0:
            return False
        start = offset + len(value)
    return True


def _format(text, *values):
    if "%s" in text:
        return text % tuple(values)
    return text.format(*values)


def _probe(ui):
    return ui.ctx.call("approval-view")


def credible_ink(metrics):
    sx, sy = metrics["scaleX"], metrics["scaleY"]
    return (sx > 0 and sy > 0 and metrics["inkPixels"] >= 5*sx*sy and metrics["glyphRows"] >= 3*sy
            and metrics["glyphColumns"] >= 4*sx and metrics["maxRuns"] >= 2)


def _line_evidence(ui, shot, text, x, y, *, gray=255, center=False):
    measured = ui.ctx.call("approval-view", frame=shot.removesuffix(".png"), text=text, x=x, y=y,
                           gray=gray, center=center)
    ui.evidence.setdefault("approvalTextInk", {}).setdefault(shot, []).append(measured)
    if not credible_ink(measured):
        raise AssertionError(f"{shot} 的预期文字位置没有足够的正文笔画：{measured}")


def _stamp(ui, state, view):
    ui.validate(view)
    shot = ui.capture(state.replace(".", "-"), view)
    if _short(view) == LIST:
        empty = not _probe(ui)["rows"]
        _line_evidence(ui, shot, ui.labels["approval.ui.empty" if empty else "approval.ui.select"],
                       view["width"] // 2, 34, gray=170, center=True)
    else:
        shown = _probe(ui)
        text = _format(ui.labels["approval.ui.result"], ui.labels["approval.ui.status." + shown["status"]])
        _line_evidence(ui, shot, text, (view["width"] - min(520, view["width"] - 28))//2, 54)
    ui.ctx.record_player_state(state, shot)
    ui.evidence["checks"].append(state)
    return shot


def _close(ui):
    # 详情的 Esc 会暂存会话；显式点击“关闭”保证下一次从主面板重新进入。
    view = ui.snapshot()
    if _short(view) == HISTORY:
        ui.click(ui.label_button(view, "approval.ui.back"))
        view = ui.screen(DETAIL)
    if _short(view) == DETAIL:
        ui.click(ui.label_button(view, "approval.ui.close"))
        ui.screen("")
    ui.leave()


def _list(ui, operator):
    _close(ui)
    ui.game.call("role", operator=operator)
    wanted = "approval.ui.requests" if operator else "approval.ui.replies"
    # 角色变化与审批快照独立同步。先走面板刷新，再从正确角色的入口进入。
    for _ in range(2):
        ui.panel()
        keys = ("approval.ui.requests", "approval.ui.replies")
        button = ui.wait_view(lambda v: any(w.get("text") in {ui.labels[k] for k in keys} and w["hit"]
                                           for w in v["widgets"]), "等待主面板显示审批入口")
        available = [key for key in keys if any(w.get("text") == ui.labels[key] and w["hit"]
                                                 for w in button["widgets"])]
        ui.click(ui.label_button(button, available[0]))
        view = ui.screen(LIST)
        version = _probe(ui)["version"]
        ui.click(ui.label_button(view, "approval.ui.refresh"))
        ui.game.wait(lambda: (data if (data := _probe(ui))["version"] > version
                              and data["operator"] == operator else None), "审批列表取得当前身份的服务器快照")
        if view["title"] == ui.labels[wanted]:
            return view
        ui.click(ui.label_button(view, "approval.ui.back"))
        ui.screen("CommandPanelScreen")
        ui.leave()
    raise AssertionError(f"实际审批面板标题仍与角色不符，预期 {ui.labels[wanted]}")


def _open(ui, record):
    # 查找真实可见行并由屏幕的 mouseClicked 选择该行。读取项目 ID 只用于识别目标。
    for _ in range(len(_probe(ui)["rows"]) + 2):
        rows = _probe(ui)["rows"]
        target = next((r for r in rows if r["id"] == record["id"]), None)
        if target is None:
            raise AssertionError(f"审批列表未显示记录 {record['id']}")
        if "x" in target:
            ui.call("click", x=target["x"], y=target["y"])
            view = ui.screen(DETAIL)
            actual = _probe(ui)
            for key in ("id", "status", "revision", "applicantName", "operation"):
                assert actual[key] == record[key], f"点击申请行后详情 {key} 与服务器记录不同"
            return view
        ui.page_next(ui.snapshot())
    raise AssertionError(f"真实滚动未能到达申请 {record['id']}")


def _choice(ui, name):
    for _ in range(100):
        view = ui.screen("WizardSelectionListScreen")
        for w in view["widgets"]:
            if w["kind"] == "row" and plain(w["text"]) == name and w["hit"]:
                ui.click(w)
                return
        previous = [w["text"] for w in view["widgets"] if w["kind"] == "row" and w["hit"]]
        page = ui.page_next(view)
        now = [w["text"] for w in page["widgets"] if w["kind"] == "row" and w["hit"]]
        if now == previous:
            break
    raise AssertionError(f"在变色向导中无法点击本人可操作的域名 {name}")


def _submit(ui, name):
    ui.game.call("role", operator=True)
    assert ui.game.area(name) is None, f"测试域名 {name} 已在本轮世界中存在"
    ui.game.add(rectangle(name, 120, 120, 6, signature=ui.game.player()))
    before = _records(ui.game)
    ui.game.call("role", operator=False)
    ui.route("recolor")
    _choice(ui, name)
    page = ui.screen("WizardOptionScreen")
    ui.click(ui.label_button(page, "commandui.easyadd.color.white"))
    page = ui.screen("WizardConfirmScreen")
    ui.validate(page, full_labels=True)
    ui.capture("new-request", page)
    ui.click(ui.label_button(page, "commandui.button.confirm"))
    def pending():
        for key, record in _records(ui.game).items():
            if (key not in before and record["status"] == "pending" and record["operation"] == "recolor"
                    and record["applicantName"] == ui.game.player()
                    and any(a["name"] == name for a in record["previewAreas"])):
                return record
        return None
    record = ui.game.wait(pending, "普通玩家的图形提交在专服生成新待审记录")
    assert ui.game.area(name)["color"].upper() == ORIGINAL, "未审批的域名颜色已经改变"
    ui.evidence.setdefault("approvalRecords", []).append({"id": record["id"], "domain": name,
                                                        "submittedRevision": record["revision"]})
    return record


def _buttons(ui, view, *, applicant):
    actions = {ui.labels["approval.ui." + value] for value in ("approve", "reject", "return")}
    present = {w["text"] for w in view["widgets"] if w.get("visible")}
    active = {w["text"] for w in view["widgets"] if w["hit"] and w["enabled"]}
    if applicant:
        assert not actions & present, f"申请人看到了管理员按钮：{actions & present}"
        assert not any(w["kind"] == "text" and w["visible"] for w in view["widgets"]), "申请人可以编辑管理员意见"
    else:
        assert actions <= active, f"管理员缺少可点击的审批选项：{actions - active}"


def _history(ui, record, label, expected, *, changes=False, multiple=False):
    page = ui.screen(DETAIL)
    if changes:
        button = ui.label_button(page, "approval.ui.changes")
    else:
        count = len(record["reviews"])
        text = _format(ui.labels["approval.ui.history"], count, count)
        choices = [w for w in page["widgets"] if w["text"] == text and w["hit"]]
        assert len(choices) == 1, f"没有显示已持久化历史条数的操作 {text!r}"
        button = choices[0]
    ui.click(button)
    view = ui.screen(HISTORY)
    ui.validate(view, full_labels=True)
    first = _probe(ui)
    assert first["changes"] == changes and first["page"] == 0 and first["pages"] >= 1, "历史页模式/起始页异常"
    if multiple:
        assert first["pages"] > 1, "长意见应产生可实际翻动的多页历史"
    rendered, shots = [], []
    for index in range(first["pages"]):
        if index:
            ui.click(ui.label_button(ui.snapshot(), "approval.ui.next"))
        current = ui.game.wait(lambda: data if (data := _probe(ui))["page"] == index else None,
                               f"历史或变更视图翻到第 {index+1} 页")
        rendered.append(current["lines"])
        if index in {0, first["pages"] - 1}:
            view = ui.snapshot()
            shot = ui.capture(label + "-page-" + str(index+1), view)
            shots.append(shot)
            row = next((i for i,s in enumerate(current["lines"]) if len(s.strip()) >= 5), None)
            if row is not None:
                _line_evidence(ui, shot, current["lines"][row], (view["width"]-min(520, view["width"]-36))//2,
                               50 + 12*row)
    assert contains_in_order(rendered, expected), f"{label} 显示的分页内容与专服记录不同：{expected[0]!r}"
    ui.evidence.setdefault("approvalPages", {})[label] = {"pages": len(rendered), "screenshots": shots,
                                                         "visibleLines": rendered}
    if first["pages"] > 1:
        ui.click(ui.label_button(ui.snapshot(), "approval.ui.previous"))
        ui.game.wait(lambda: _probe(ui)["page"] == first["pages"] - 2, "历史上一页可回退")
    ui.click(ui.label_button(ui.snapshot(), "approval.ui.back"))
    ui.screen(DETAIL)
    return shots[-1]


def _decision(ui, old, status, comment):
    page = ui.screen(DETAIL)
    _buttons(ui, page, applicant=False)
    ui.edit(page, comment)
    choice = {"approved": "approve", "rejected": "reject", "returned": "return"}[status]
    ui.click(ui.label_button(ui.snapshot(), "approval.ui." + choice))
    reviewer = ui.game.player()
    def accepted():
        latest = _records(ui.game).get(old["id"])
        return latest if decided(old, latest, status, reviewer, comment) else None
    result = ui.game.wait(accepted, f"专服更新正确的 {status} 状态、版本、审批人及原始意见")
    ui.screen(LIST)
    ui.game.wait(lambda: all(row["id"] != old["id"] for row in _probe(ui)["rows"]), "已决定的记录退出待审列表")
    return result


@contextmanager
def _environment(ctx):
    if ctx.server_dir is None:
        raise NotRun("测试需要能够切换管理员与普通玩家的独立回环服务端")
    ctx.call("role", operator=True)
    with session(ctx) as ui:
        error = None
        try:
            yield ui
        except Exception as exc:
            error = exc
            raise
        finally:
            try:
                _close(ui)
            except Exception as cleanup:
                if error is None:
                    raise
                error.add_note(f"关闭审批界面失败：{cleanup}")
            finally:
                ctx.call("role", operator=True)


def empty_requests(ctx):
    with _environment(ctx) as ui:
        page = _list(ui, True)
        if any(row["status"] == "pending" for row in _records(ui.game).values()):
            raise NotRun("本轮承载的先行用例留有其他待审申请，未观察到空列表")
        assert _probe(ui)["rows"] == [], "服务器没有待审申请，刷新后客户端仍有审批行"
        _stamp(ui, "approval.empty-requests", page)


def applicant_approval(ctx):
    with _environment(ctx) as ui:
        name = "QaGuiApprove"
        record = _submit(ui, name)
        page = _list(ui, False)
        assert record["id"] not in {r["id"] for r in _probe(ui)["rows"]}, "普通玩家能从回复列表进入未经审核的新申请"
        _stamp(ui, "approval.applicant-pending", page)
        _list(ui, True)
        view = _open(ui, record)
        _buttons(ui, view, applicant=False)
        _stamp(ui, "approval.pending-detail", view)
        _history(ui, record, "no-reviews", [ui.labels["approval.ui.no_reviews"]])
        shot = _history(ui, record, "changes", [ui.labels["approval.ui.before"], name, ORIGINAL,
                                               ui.labels["approval.ui.after"], name, COLOR], changes=True)
        ctx.record_player_state("approval.change-preview", shot)
        ui.evidence["checks"].append("申请变更页逐页包含域名与前后两种颜色")
        long_comment = "QaBegin " + " ".join(f"WWWW{i:03d}" for i in range(225)) + " QaEnd"
        returned = _decision(ui, record, "returned", long_comment)
        assert ui.game.area(name)["color"].upper() == ORIGINAL, "打回意见错误写入了正式颜色"
        _stamp(ui, "approval.returned", ui.snapshot())
        _list(ui, False)
        view = _open(ui, returned)
        _buttons(ui, view, applicant=True)
        ui.label_button(view, "approval.ui.modify")
        _stamp(ui, "approval.readonly-reply", view)
        shot = _history(ui, returned, "personal-history", [ui.game.player(), ui.labels["approval.ui.status.returned"], long_comment],
                        multiple=True)
        ctx.record_player_state("approval.personal-history", shot)
        ui.evidence["checks"].append("本人回复的完整长意见经下一页和上一页逐页显示")
        ui.click(ui.label_button(ui.snapshot(), "approval.ui.modify"))
        view = ui.wait_view(lambda v: _short(v) == DETAIL and v["title"] == ui.labels["approval.ui.edit"],
                            "进入本人退回申请的修改页")
        assert _probe(ui)["editing"], "服务端退回的申请没有进入本人修改状态"
        _buttons(ui, view, applicant=True)
        ui.click(ui.label_button(view, "approval.ui.resubmit"))
        def resubmitted():
            new = _records(ui.game).get(record["id"], {})
            return new if (new.get("status") == "pending" and new["revision"] > returned["revision"]
                           and new["reviews"] == returned["reviews"]) else None
        pending = ui.game.wait(resubmitted, "重新提交增加版本并保留已有审批历史")
        assert ui.game.area(name)["color"].upper() == ORIGINAL
        ui.screen(LIST)
        _list(ui, True)
        view = _open(ui, pending)
        _stamp(ui, "approval.resubmitted", view)
        approval = _decision(ui, pending, "approved", "QaApproved")
        ui.game.assert_area(name, lambda a: a["color"].upper() == COLOR, "同意后正式域名使用申请颜色")
        _list(ui, False)
        _buttons(ui, _open(ui, approval), applicant=True)
        shot = _history(ui, approval, "accepted-history", [ui.labels["approval.ui.status.returned"], long_comment,
                                                            ui.labels["approval.ui.status.approved"], "QaApproved"])
        ctx.record_player_state("approval.approved", shot)
        ui.evidence["checks"].append("同意后正式颜色改变，本人的历史页按时间保留两轮意见")


def applicant_rejection(ctx):
    with _environment(ctx) as ui:
        name = "QaGuiReject"
        record = _submit(ui, name)
        _list(ui, True)
        _open(ui, record)
        rejected = _decision(ui, record, "rejected", "QaDenied")
        assert ui.game.area(name)["color"].upper() == ORIGINAL, "拒绝后正式域名颜色被改变"
        _stamp(ui, "approval.rejected", ui.snapshot())
        _list(ui, False)
        view = _open(ui, rejected)
        _buttons(ui, view, applicant=True)
        assert ui.labels["approval.ui.modify"] not in {w["text"] for w in view["widgets"]}, "已拒绝的申请仍提供修改操作"
        shot = _history(ui, rejected, "rejected-history", [ui.game.player(), ui.labels["approval.ui.status.rejected"], "QaDenied"])
        ctx.record_player_state("approval.rejected-history", shot)
        ui.evidence["checks"].append("拒绝不改正式域名，本人从只读详情看到实际拒绝意见")


def scenarios(target):
    if is_classic(target):
        return ()
    return (Scenario("gui.approval-empty", "管理员刷新后的空待审列表", empty_requests,
                     visual=True, dedicated=True, player_states=EMPTY),
            Scenario("gui.approval-player", "普通玩家申请、退回、再提交、批准及分页历史", applicant_approval,
                     visual=True, dedicated=True, player_states=APPROVE),
            Scenario("gui.approval-reject", "管理员拒绝申请与申请人只读回复", applicant_rejection,
                     visual=True, dedicated=True, player_states=REJECT))
