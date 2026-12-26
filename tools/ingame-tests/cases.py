"""从玩家实际入口执行的功能场景，以存档、界面或客户端状态验收。"""

import json
import re

from command_coverage import compare_commands, expected_paths, is_classic
from gameplay_checks import Game, fresh_chat, plain, rectangle


def _inventory(game):
    missing, unexpected = compare_commands(game.target, game.call("commands"))
    if missing or unexpected:
        raise AssertionError(f"缺少可执行命令 {sorted(missing)}，未编写用例的新命令 {sorted(unexpected)}")


def _help(game):
    game.feedback("help", r"areahint|域名|area hints?")
    # 使用自己的联合域名，避免依赖本机原有的地图或语言。
    game.add(rectangle("QaSurvey", 2, 3, 2, surfacename="QaUnion"))
    game.feedback("check", r"QaUnion")
    game.feedback("check QaUnion", r"QaSurvey")


def _persist(game):
    # 顶点和二级顶点显式提供，缩短名称使现代客户端真实走玩家的 add 指令。
    record = rectangle("QaSave", 2, 1, 2)
    for key in ("color", "surfacename"):
        record.pop(key)
    record["vertices"].pop()
    if game.classic:
        # ClassicAreas 在服务器端自行生成二级顶点，三点域名可通过旧版 100 字符的聊天入口。
        record.pop("second-vertices")
    payload = json.dumps(record, separators=(",", ":"))
    game.cmd("add " + payload)
    game.assert_area("QaSave", lambda a: a.get("vertices") == record["vertices"], "正式域名文件已写入三个顶点")
    game.feedback("reload", r"(reload|加载|重载|重读|dimension)")
    game.feedback("delete", r"(QaSave|delet|删除)")
    game.step("delete select QaSave")
    game.step("delete cancel")
    assert game.area("QaSave"), "取消删除后域名仍应存在"
    game.step("delete")
    game.step("delete select QaSave")
    game.cmd("delete confirm")
    game.wait(lambda: game.area("QaSave") is None, "确认删除后 QaSave 从存档移除")


def _toggles(game):
    for root, value in (("off", False), ("on", True)):
        if game.classic:
            game.feedback(root, r"(enabl|disabl|on|off|启用|关闭|开启|禁用)")
        else:
            game.call_after(root, lambda: game.config().get("enabled") is value, f"{root} 已写入个人配置")
    before = game.state()["boundviz"]
    game.call_after("boundviz", lambda: game.state()["boundviz"] != before, "边界可视化已切换")
    game.call_after("boundviz", lambda: game.state()["boundviz"] == before, "边界可视化已恢复")


def _debug(game):
    errors = []
    try:
        game.step("debug off")
        for setting, enabled in (("debug on", True), ("debug", False)):
            game.step(setting)
            before = game.state()["chat"]
            game.cmd("debug status")
            def status_line():
                lines = [plain(line) for line in fresh_chat(before, game.state()["chat"])]
                # 按状态回复的前缀筛选，持续刷新的位置/射线调试消息与本条命令无关。
                pattern = r"(?:debug mode|调试模式)" if game.classic else r"(?:debug mode|调试模式)\s*[:：]"
                return next((line for line in reversed(lines) if re.search(pattern, line, re.I)), None)
            try:
                response = game.wait(status_line, "debug status 的新回复")
            except AssertionError:
                errors.append(f"{setting} 后没有收到状态回复")
                continue
            negative = re.search(r"disabled|not enabled|\boff\b|关闭|禁用|未启用|false", response, re.I)
            positive = re.search(r"enabled|\bon\b|开启|已启用|打开|true", response, re.I)
            if not (positive and not negative if enabled else negative):
                errors.append(f"{setting} 后的状态回复：{response}")
    finally:
        game.step("debug off")
    if errors:
        raise AssertionError(" / ".join(errors))


def _setting(game, root, name, values):
    if root == "settp" and not game.classic:
        # 无参入口会拦截下一条聊天/指令作为输入。先通过聊天提交，再测直接给出命令头的分支。
        game.step("settp")
        try:
            game.chat("minecraft:tp")
            game.wait(lambda: game.config().get(name) == "minecraft:tp", "交互输入已保存传送前缀")
        except Exception:
            game.chat("cancel")
            raise
        game.call_after("settp tp", lambda: game.config().get(name) == "tp", "直接设置传送前缀")
        return
    choices = {"language", "titlesize", "titlestyle", "replacesubtitlesize"}
    game.step(root)
    if root in choices:
        original = game.config().get(name)
        game.step(root + " cancel")
        assert game.config().get(name) == original, f"{root} cancel 修改了个人配置"
    for argument, expected in values:
        game.step(root)
        tail = " select " if root in choices else " "
        game.call_after(root + tail + argument, lambda: game.config().get(name) == expected,
                        f"{root} 已保存 {name}={expected}")


_SETTINGS = {
    "frequency": ("frequency", (("7.5", 7.5), ("4", 4))),
    "hintrender": ("hintRender", (("cpu", "CPU"), ("opengl", "OpenGL"))),
    "titlestyle": ("titleStyle", (("full", "full"), ("simple", "simple"))),
    "titlesize": ("titleSize", (("small", "small"), ("custom:1.25", "custom:1.25"), ("large", "large"))),
    "replacesubtitlesize": ("subtitlesize", (("small", "small"), ("custom:1.25", "custom:1.25"), ("auto", "auto"))),
    "language": ("language", (("zh_cn", "zh_cn"), ("en_us", "en_us"))),
    "soundlevel": ("soundLevel", (("0.25", 0.25), ("0.75", 0.75))),
    "settp": ("teleportFormat", (("minecraft:tp", "minecraft:tp"), ("tp", "tp"))),
}


def _sounds(game):
    root = "replacesoundevent"
    sound = "minecraft:block.note_block.harp"
    if game.classic and game.target.mc in {"1.7.10", "1.8.9"}:
        sound = "minecraft:note.harp"
    game.step(root)
    game.step(root + " cancel")
    game.step(root)
    for page in ("", " 1"):
        game.step(root + " category note_block" + page)
        game.step(root + " instrument " + sound + page)
    if game.classic:
        game.step(root + " select " + sound)
    # 音符盒按半音量化音高，用高八度检验所有版本共同支持的准确值。
    game.call_after(root + " select " + sound + " 2",
                    lambda: game.config().get("soundEvent") == sound and game.config().get("soundPitch") == 2,
                    "客户端保存指定音效及音高")
    game.call_after(root + " none", lambda: game.config().get("soundEvent") == "none", "关闭切换音效")


def _server_language(game):
    # 两代服务端都将语言保存在运行内存中；切换后的回复使用新语言，测试世界以简体中文启动。
    try:
        game.feedback("serverlanguage en_us", r"\bserver language\b.*\ben_us\b")
    finally:
        game.feedback("serverlanguage zh_cn", r"(?:服务器|服务端).*语言.*zh_cn")


def _travel(game):
    for name in ("tcp", "udp"):
        game.feedback(name, r"(IngameTown|IngameMarket|传送|teleport)")
        game.place(-3.5, 16.5)
        game.cmd(name + " IngameMarket")
        def arrived():
            x, _, z = game.state()["position"]
            return 12 <= x <= 20 and 12 <= z <= 20
        game.wait(arrived, f"{name} 到达二级域名内部")


def _cross_boundary(game):
    game.place(-3.5, 16.5)
    game.call("look", yaw=-90.0, pitch=0.0)
    for name, low, high in (("IngameTown", 1, 10), ("IngameMarket", 13, 19), ("IngameTown", 21, 29)):
        game.call("key", name="forward", down=True)
        try:
            game.wait(lambda: game.state()["position"][0] >= low, f"玩家步行跨过 {name} 边界")
        finally:
            game.call("key", name="forward", down=False)
        x, _, z = game.state()["position"]
        assert low <= x < high and abs(z - 16.5) < 2.0, f"玩家位置偏离测试路线 {(x, z)}"
        def title_matches():
            state = game.state()
            title = plain(state.get("title") or "")
            return name in title and (name == "IngameMarket" or "IngameMarket" not in title)
        game.wait(title_matches, f"标题显示当前域名 {name}")


def _editor(game):
    for name in (("editviz", "vizedit") if game.classic else ("editviz",)):
        game.cmd(name)
        game.wait(lambda: re.search(r"(edit|select|management)", game.state().get("screen") or "", re.I),
                  "可视化编辑入口打开编辑器或选区界面")
        if game.classic:
            game.close()
        else:
            game.call("editor-action", action="exit")
            game.wait(lambda: not game.state().get("screen"), "编辑器正常关闭会话")


def _keys(game, repeat=False):
    game.close()
    game.call("key", name="bound", down=True, repeat=repeat)
    try:
        game.wait(lambda: bool(game.state().get("screen")), "空闲时长按绑定键打开指令面板")
    finally:
        released = game.call("key", name="bound", down=False)
    if repeat:
        assert released["repeats"] > 0, "长按期间没有收到模拟的键盘连发事件"
    assert re.search(r"(command|menu|panel)", game.state()["screen"], re.I), "长按打开的界面不是指令面板"
    game.close()


def _default_binding(game):
    game.close()
    receipt = game.call("key", name="bound", down=True)
    try:
        if receipt.get("queued") == 0:
            raise AssertionError("默认绑定键事件没有到达模组，原版实际接收者：" + str(receipt.get("keyOwner")))
        if not isinstance(receipt.get("queued"), int):
            raise AssertionError("驱动没有读到默认绑定键的实际事件计数")
    finally:
        game.call("key", name="bound", down=False)
        game.close()


def _binding(game):
    previous = game.bound_letter()
    if not game.classic:
        original_code = game.config().get("recordKey")
        game.step("replacebutton")
        game.step("replacebutton cancel")
        assert game.config().get("recordKey") == original_code and game.bound_letter() == previous, "取消更换后按键应保持原值"
    try:
        game.bind("v" if previous != "v" else "b")
    finally:
        if game.bound_letter() != previous:
            game.bind(previous)


def _classic_menu(game):
    if game.target.mc in {"1.14.4", "1.16.5"}:
        game.feedback("", r"/areahint\b")
    else:
        game.cmd("")
        game.wait(lambda: re.search(r"(menu|command)", game.state().get("screen") or "", re.I), "根指令打开命令菜单")
    game.close()
    game.place(16.5, 16.5)
    game.cmd("description")
    game.wait(lambda: re.search(r"book", game.state().get("screen") or "", re.I), "描述指令打开书本")
    game.close()


def scenarios(target):
    from suite import Scenario
    from editing_cases import editing_scenarios

    all_paths = expected_paths(target)
    definitions = [
        ("commands.inventory", "对账实际可执行命令", _inventory, ()),
        ("gameplay.default-binding", "默认绑定键实际分派到模组", _default_binding, ()),
        ("commands.help", "帮助与联合域名查询", _help, ("help", "check")),
        ("commands.persistence", "添加、重载与删除域名", _persist, ("add", "delete", "reload")),
        ("commands.toggles", "启停模组与边界可视化", _toggles, ("on", "off", "boundviz")),
        ("commands.debug", "调试开关和状态查询", _debug, ("debug",)),
        ("commands.travel", "实际传送到域名", _travel, ("tcp", "udp")),
        ("commands.editor", "可视化域名编辑器", _editor, ("editviz", "vizedit")),
        ("commands.sound", "域名切换音效选择", _sounds, ("replacesoundevent",)),
        ("commands.server-language", "服务端语言切换", _server_language, ("serverlanguage",)),
        ("commands.binding", "更改实际绑定键", _binding, ("replacebutton",)),
        ("gameplay.boundary", "步行进出一级与二级域名并读取标题", _cross_boundary, ()),
        ("gameplay.bound-key", "长按绑定键打开面板", _keys, ()),
        ("gameplay.bound-key-repeat", "键盘连发时长按绑定键打开面板", lambda game: _keys(game, repeat=True), ()),
    ]
    for root, (key, values) in _SETTINGS.items():
        def run_setting(game, root=root, key=key, values=values):
            _setting(game, root, key, values)
        definitions.append(("commands." + root, "验证个人配置 " + root, run_setting, (root,)))
    definitions.extend(editing_scenarios(target))
    if is_classic(target):
        definitions.append(("commands.classic-menu", "经典根指令与描述书", _classic_menu, ("", "description")))

    claimed = set()
    for ident, title, run, roots in definitions:
        required = {path for path in all_paths if path.partition(" ")[0] in roots}
        # 预览子命令必须有正在审批的请求，交由审批场景执行与核对。
        if ident != "commands.approval":
            required = {path for path in required if " approval " not in path}
        else:
            required |= {path for path in all_paths if " approval " in path}
        if ident.endswith("-direct"):
            required = {root + " <>" for root in roots}
        elif ident in {"commands.expandarea", "commands.shrinkarea"}:
            required -= {root + " <>" for root in roots}
        claimed.update(required)

        def execute(ctx, run=run, required=required, ident=ident):
            game = Game(ctx)
            coverage = {"expected": sorted(required), "executed": [], "verified": []}
            ctx.command_coverage = coverage
            needs_record_key = ident in {"gameplay.bound-key", "gameplay.bound-key-repeat",
                                         "commands.easyadd", "commands.addarea", "commands.crosshairadd",
                                         "commands.expandarea", "commands.shrinkarea", "commands.dividearea", "commands.addhint"}
            previous = game.bound_letter() if needs_record_key else None
            try:
                if needs_record_key and previous != "v":
                    # 使用游戏正式改键入口给录点场景一个独占测试键，默认键路由另有独立验收。
                    game.bind("v")
                run(game)
                game.audit(required)
                if needs_record_key and previous != "v":
                    game.bind(previous)
                coverage["executed"] = sorted(required & game.exercised)
                coverage["verified"] = coverage["expected"].copy()
            except Exception as error:
                coverage["executed"] = sorted(required & game.exercised)
                # 关掉失败场景打开的书本/面板并取消自己的向导，防止误吞后续场景的输入。
                try:
                    if game.state().get("screen"):
                        game.call("screenshot", name="before-cleanup-" + ident)
                    game.close()
                    active_roots = {path.partition(" ")[0] for path in game.exercised}
                    for root in active_roots:
                        if root + " cancel" in game.paths:
                            game.step(root + " cancel")
                    if needs_record_key and previous != "v":
                        game.bind(previous)
                except Exception as cleanup:
                    if hasattr(error, "add_note"):
                        error.add_note("该实例清理场景时失败：" + str(cleanup))
                raise
        yield Scenario(ident, title, execute, dedicated=ident == "commands.approval")
    if claimed != all_paths:
        raise ValueError("以下指令缺少游戏用例：" + ", ".join(sorted(all_paths - claimed)))
