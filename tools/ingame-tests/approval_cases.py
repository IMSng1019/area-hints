"""验证管理员和普通玩家通过正式审批流程得到的存档和预览结果。"""

from gameplay_checks import read_document, rectangle


def _records(game):
    roots = [game.server_folder / "approval-requests", game.world / "approval-requests"]
    rows = {}
    for root in roots:
        for path in root.rglob("*.json"):
            row = read_document(path)
            if isinstance(row, dict) and "id" in row and "revision" in row and "status" in row:
                rows[row["id"]] = row
    return rows


def _submit(game, name):
    before = _records(game)
    game.step("recolor")
    game.step("recolor select " + name)
    game.step("recolor color #AB5428")
    game.cmd("recolor confirm")
    def pending():
        for key, row in _records(game).items():
            if key not in before and row["status"] == "pending" and row.get("operation") == "recolor":
                return row
        return None
    request = game.wait(pending, "普通玩家产生独立的待审记录")
    assert game.area(name)["color"].upper() != "#AB5428", "待审变更提前写入了正式域名"
    return request


def _show(game, record):
    ident = record["id"]
    if game.classic:
        game.feedback("approval list", ident)
        game.feedback("approval show " + ident, r"status|recolor")
    else:
        game.call("approval-action", action="list")
        game.wait(lambda: game.call("approval-action", action="open", requestId=ident), "客户端取得这条申请的快照")


def _review(game, record, action, wanted, with_comment=True):
    ident = record["id"]
    revision = record["revision"]
    _show(game, record)
    comment = "QaReview" if with_comment else ""
    if game.classic:
        game.cmd(f"approval {action} {ident} {revision}" + (" " + comment if comment else ""))
    else:
        game.call("approval-action", action=action, requestId=ident, revision=revision, comment=comment)
    def transitioned():
        latest = _records(game).get(ident, {})
        if latest.get("revision", 0) > revision and latest.get("status") == wanted:
            return latest
    result = game.wait(transitioned, f"审批 {action} 后状态为 {wanted}，版本号增加")
    game.close()
    return result


def _previews(game, record):
    ident = record["id"]
    for extra in ("", " 0"):
        game.place(-3.5, 16.5)
        _show(game, record)
        game.cmd("tcp approval " + ident + extra)
        game.wait(lambda: all(2 <= value <= 9 for value in game.state()["position"][::2]), "定位到申请中的域名")
        for root in ("addhint", "deletehint"):
            _show(game, record)
            before = game.area("QaApproval0")
            game.step(f"{root} approval {ident}{extra}")
            if game.classic:
                game.step(root + (" point 7 7" if root == "addhint" else " toggle 0"))
            elif root == "deletehint":
                game.wait(lambda: "DeleteHint" in (game.state().get("screen") or ""), "临时删除顶点编辑器已打开")
            else:
                game.wait(lambda: not game.state().get("screen"), "临时录点回到游戏")
            game.step(root + " cancel")
            assert game.area("QaApproval0") == before, "预览修改了正式域名"
            game.close()


def approvals(game):
    from suite import NotRun

    for i in range(3 if game.classic else 2):
        game.add(rectangle("QaApproval" + str(i), 2, 2, 7, signature=game.player()))
    try:
        game.call("role", operator=False)
    except RuntimeError as error:
        if "主机权限覆盖" in str(error):
            raise NotRun("集成服务器始终授予主机管理员权限，本用例需用测试专服区分玩家与管理员") from error
        raise
    try:
        game.feedback("serverlanguage en_us",
                      r"(permission|not have|unknown|incorrect argument for command|权限|未知|不完整|参数不正确|not allowed)")
        first = _submit(game, "QaApproval0")
        game.call("role", operator=True)
        if game.classic:
            game.feedback("approval", first["id"])
            game.step("approval cancel")
        _previews(game, first)
        returned = _review(game, first, "return", "returned")
        game.call("role", operator=False)
        if game.classic:
            game.cmd(f"approval edit {returned['id']} {returned['revision']}")
            game.step("approval cancel")
        pending = _review(game, returned, "resubmit", "pending")
        game.call("role", operator=True)
        _review(game, pending, "approve", "approved")
        game.assert_area("QaApproval0", lambda a: a.get("color", "").upper() == "#AB5428", "同意后应用颜色")
        game.call("role", operator=False)
        other = _submit(game, "QaApproval1")
        game.call("role", operator=True)
        if game.classic:
            returned = _review(game, other, "return", "returned", False)
            game.call("role", operator=False)
            other = _review(game, returned, "resubmit", "pending", False)
            game.call("role", operator=True)
        _review(game, other, "reject", "rejected", False)
        assert game.area("QaApproval1")["color"].upper() != "#AB5428", "拒绝后不应应用颜色"
        if game.classic:
            game.call("role", operator=False)
            third = _submit(game, "QaApproval2")
            game.call("role", operator=True)
            _review(game, third, "reject", "rejected", True)
            game.call("role", operator=False)
            fourth = _submit(game, "QaApproval2")
            game.call("role", operator=True)
            _review(game, fourth, "approve", "approved", False)
    finally:
        game.call("role", operator=True)
        game.close()
